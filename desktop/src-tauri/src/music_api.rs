use crate::{
    models::*,
    storage::{now_ms, Storage},
};
use reqwest::{
    header::{CONTENT_TYPE, COOKIE, REFERER, SET_COOKIE},
    Client, RequestBuilder, Response, Url,
};
use serde_json::Value;
use std::{
    collections::{HashMap, HashSet},
    time::Duration,
};
use urlencoding::encode;

const NET: &str = "https://music.163.com/api";
const AUDIUS: &str = "https://api.audius.co/v1/tracks";
const ARCHIVE: &str = "https://archive.org";
type ApiResult<T> = Result<T, String>;

pub struct MusicApi {
    public: Client,
    authenticated: Client,
    storage: Storage,
}

fn field(v: &Value, keys: &[&str]) -> String {
    for key in keys {
        let raw = &v[*key];
        let value = if raw.is_array() { &raw[0] } else { raw };
        match value {
            Value::String(s) if !s.trim().is_empty() => return s.trim().into(),
            Value::Number(n) => return n.to_string(),
            Value::Bool(b) => return b.to_string(),
            _ => {}
        }
    }
    String::new()
}
fn num(v: &Value, key: &str) -> i64 {
    let s = field(v, &[key]);
    s.parse()
        .unwrap_or_else(|_| s.parse::<f64>().unwrap_or_default() as i64)
}
fn array(v: &Value) -> &[Value] {
    v.as_array().map(Vec::as_slice).unwrap_or_default()
}
fn https(url: String) -> String {
    url.replacen("http://", "https://", 1)
}
fn web(url: &str) -> bool {
    Url::parse(url).is_ok_and(|u| {
        matches!(u.scheme(), "http" | "https")
            && u.has_host()
            && u.username().is_empty()
            && u.password().is_none()
    })
}
fn unique(mut songs: Vec<Song>) -> Vec<Song> {
    let mut seen = HashSet::new();
    songs.retain(|s| !s.id.is_empty() && seen.insert((s.source.clone(), s.id.clone())));
    songs
}
fn playlist(v: &Value) -> Option<OnlinePlaylist> {
    let id = field(v, &["id"]);
    if id.is_empty() || id == "0" {
        return None;
    }
    Some(OnlinePlaylist {
        id,
        name: field(v, &["name"]),
        cover_url: https(field(v, &["coverImgUrl", "picUrl"])),
        play_count: num(v, "playCount"),
        track_count: num(v, "trackCount") as i32,
        description: field(v, &["description"]),
        update_frequency: field(v, &["updateFrequency"]),
        special_type: num(v, "specialType") as i32,
    })
}
fn artists(v: &Value) -> (Vec<ArtistRef>, String) {
    let list: Vec<_> = array(v)
        .iter()
        .map(|a| ArtistRef {
            id: field(a, &["mid", "id"]),
            name: field(a, &["name"]),
        })
        .filter(|a| !a.name.is_empty())
        .collect();
    let names = list
        .iter()
        .map(|a| a.name.as_str())
        .collect::<Vec<_>>()
        .join("/");
    (list, names)
}
fn net_song(v: &Value) -> Option<Song> {
    let id = field(v, &["id"]);
    if id.is_empty() || id == "0" {
        return None;
    }
    let (artists, artist) = artists(if v["ar"].is_array() {
        &v["ar"]
    } else {
        &v["artists"]
    });
    let album = if v["al"].is_object() {
        &v["al"]
    } else {
        &v["album"]
    };
    let mv = field(v, &["mv", "mvid"]);
    Some(Song {
        id,
        title: field(v, &["name"]),
        artist,
        artists,
        album: field(album, &["name"]),
        album_id: field(album, &["id"]),
        cover_url: https(field(album, &["picUrl"])),
        duration_ms: num(v, "dt").max(num(v, "duration")),
        source: "netease".into(),
        mv_id: if mv == "0" { String::new() } else { mv },
        audio_url: None,
    })
}
fn net_songs(v: &Value) -> Vec<Song> {
    unique(array(v).iter().filter_map(net_song).collect())
}

fn normalize_kuwo(raw: &str) -> String {
    let mut output = String::with_capacity(raw.len());
    let mut delimiter = None;
    let mut escaped = false;
    for ch in raw.chars() {
        match delimiter {
            None if ch == '\'' || ch == '"' => {
                delimiter = Some(ch);
                output.push('"');
            }
            None => output.push(ch),
            Some(_) if escaped => {
                if ch != '\'' {
                    output.push('\\')
                }
                output.push(ch);
                escaped = false;
            }
            Some(_) if ch == '\\' => escaped = true,
            Some(q) if ch == q => {
                output.push('"');
                delimiter = None;
            }
            Some(_) if ch == '"' => output.push_str("\\\""),
            Some(_) if ch < ' ' => output.push_str(&format!("\\u{:04x}", ch as u32)),
            _ => output.push(ch),
        }
    }
    output
}
fn clean(s: String) -> String {
    let mut out = String::new();
    let mut tail = s.as_str();
    while let Some((before, after)) = tail.split_once('<') {
        let Some((_, rest)) = after.split_once('>') else {
            break;
        };
        out.push_str(before);
        tail = rest;
    }
    out.push_str(tail);
    out.replace("\\u0026", "&")
        .replace("&nbsp;", " ")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .trim()
        .into()
}

fn platform_songs(platform: &str, v: &Value) -> Vec<Song> {
    let list = match platform {
        "QQ" => &v["data"]["song"]["list"],
        "KUGOU" => &v["data"]["lists"],
        _ => &v["abslist"],
    };
    unique(array(list).iter().map(|track|{
        let get=|k:&str|clean(field(track,&[k]));
        let duration=|k:&str|num(track,k).saturating_mul(1000);
        let direct=field(track,&["audioUrl","playUrl","url"]);
        let mut song=match platform{
            "QQ"=>{
                let (artists,artist)=artists(&track["singer"]);
                let album=&track["album"];
                let cover_id=field(album,&["pmid","mid"]);
                Song{id:field(track,&["mid","id","songmid"]),title:field(track,&["title","name","songname"]),artists,artist,
                    album:field(album,&["name"]),album_id:field(album,&["mid"]),mv_id:field(&track["mv"],&["vid"]),
                    cover_url:if cover_id.is_empty(){String::new()}else{format!("https://y.gtimg.cn/music/photo_new/T002R300x300M000{cover_id}.jpg")},
                    duration_ms:duration("interval"),..Default::default()}
            }
            "KUGOU"=>Song{id:field(track,&["FileHash","HQFileHash","SQFileHash"]),title:get("SongName"),artist:get("SingerName").replace('、',"/"),
                album:get("AlbumName"),album_id:get("AlbumID"),cover_url:https(get("Image").replace("{size}","400")),
                duration_ms:duration("Duration"),..Default::default()},
            _=>{
                let cover=get("web_albumpic_short");
                Song{id:field(track,&["DC_TARGETID","MUSICRID"]).trim_start_matches("MUSIC_").into(),
                    title:get("NAME"),artist:get("ARTIST").replace('&',"/"),album:get("ALBUM"),album_id:get("ALBUMID"),
                    cover_url:if cover.is_empty()||web(&cover){https(cover)}else{format!("https://img4.kuwo.cn/star/albumcover/{}",cover.replacen("120/","300/",1))},
                    duration_ms:duration("DURATION"),..Default::default()}
            }
        };
        song.source=platform.to_ascii_lowercase();
        song.audio_url=web(&direct).then_some(direct);
        song
    }).collect())
}

fn audius_songs(v: &Value) -> Vec<Song> {
    unique(
        array(&v["data"])
            .iter()
            .map(|track| Song {
                id: field(track, &["id"]),
                title: field(track, &["title"]),
                artist: field(&track["user"], &["name"]),
                album: field(track, &["genre"]),
                cover_url: field(&track["artwork"], &["480x480", "150x150"]),
                duration_ms: num(track, "duration").saturating_mul(1000),
                source: "audius".into(),
                ..Default::default()
            })
            .collect(),
    )
}

fn archive_audio(id: &str, v: &Value) -> Option<String> {
    let license = Url::parse(&field(&v["metadata"], &["licenseurl"])).ok()?;
    if !matches!(license.scheme(), "https" | "http")
        || !matches!(
            license.host_str(),
            Some("creativecommons.org" | "www.creativecommons.org")
        )
        || !matches!(
            license.path_segments()?.next(),
            Some("licenses" | "publicdomain")
        )
    {
        return None;
    }
    let valid =
        |s: &str| !s.trim().is_empty() && !matches!(s, "." | "..") && !s.contains(['\\', '/']);
    if !valid(id) {
        return None;
    }
    let (_, path) = array(&v["files"])
        .iter()
        .filter_map(|f| {
            let name = field(f, &["name"]);
            if matches!(field(f, &["private"]).as_str(), "true" | "1")
                || !name.split('/').all(valid)
            {
                return None;
            }
            let lower = name.to_lowercase();
            let score = match lower.rsplit_once('.')?.1 {
                "mp3" if lower.ends_with("_64kb.mp3") => 4,
                "mp3" => 0,
                "m4a" => 1,
                "ogg" => 2,
                "flac" => 3,
                _ => return None,
            };
            Some((score, name))
        })
        .min_by_key(|(rank, _)| *rank)?;
    let file = path
        .split('/')
        .map(|s| encode(s).into_owned())
        .collect::<Vec<_>>()
        .join("/");
    Some(format!("{ARCHIVE}/download/{}/{file}", encode(id)))
}

fn normalized(s: &str) -> String {
    // Same display-preserving character folds as Android MusicRepository.
    const PAIRS:&str="倫伦髮发愛爱戰战殤殇蘭兰鐵铁廢废國国樂乐語语華华陳陈張张劉刘鄧邓黃黄許许孫孙鄭郑蘇苏謝谢楊杨趙赵葉叶盧卢蕭萧歐欧陽阳韋韦馬马馮冯龍龙鳳凤夢梦風风雲云無无時时間间東东為为與与這这說说來来會会對对開开關关聽听見见點点經经頭头書书畫画聲声響响飛飞紅红藍蓝綠绿遠远長长誰谁讓让給给從从進进過过還还裏里裡里邊边動动靜静歡欢傷伤淚泪寫写詩诗詞词調调彈弹舊旧歲岁櫻樱陰阴島岛橋桥車车門门燈灯煙烟記记憶忆戀恋緣缘願愿別别離离歸归護护問问嘆叹話话節节鐘钟鈴铃鳥鸟蟬蝉魚鱼鯨鲸貓猫鶴鹤發发傑杰臺台灣湾劍剑體体達达學学處处區区後后萬万雙双隻只簡简單单氣气園园親亲寶宝優优髙高澤泽齋斋廣广濱浜嶋岛";
    static FOLD: std::sync::OnceLock<HashMap<char, char>> = std::sync::OnceLock::new();
    let map = FOLD.get_or_init(|| {
        PAIRS
            .chars()
            .step_by(2)
            .zip(PAIRS.chars().skip(1).step_by(2))
            .collect()
    });
    s.to_lowercase()
        .chars()
        .filter(|c| c.is_alphanumeric())
        .map(|c| map.get(&c).copied().unwrap_or(c))
        .collect()
}

fn rank(songs: Vec<Song>, query: &str, strict: bool) -> Vec<Song> {
    let needle = normalized(query);
    if needle.is_empty() {
        return songs;
    }
    let cjk:Vec<_>=needle.chars().filter(|c|matches!(*c as u32,0x3040..=0x30ff|0x3400..=0x9fff|0xac00..=0xd7af|0xf900..=0xfaff|0x20000..=0x323af)).collect();
    let mut words: Vec<_> = query
        .split(|c: char| !c.is_alphanumeric())
        .filter(|s| !s.is_empty())
        .map(normalized)
        .collect();
    if words.iter().any(|s| s.chars().count() >= 2) {
        words.retain(|s| s.chars().count() >= 2)
    }
    let mut ranked = vec![];
    for song in songs {
        let title = normalized(&song.title);
        let artist = normalized(&song.artist);
        let score = if title.contains(&needle) || artist.contains(&needle) {
            3
        } else if cjk.len() >= 2 {
            if !strict
                && cjk
                    .iter()
                    .all(|c| title.contains(*c) || artist.contains(*c))
            {
                2
            } else {
                0
            }
        } else {
            let haystack = title + &artist + &normalized(&song.album);
            let count = words
                .iter()
                .filter(|w| haystack.contains(w.as_str()))
                .count();
            if count == words.len() {
                2
            } else if !strict && count * 10 >= words.len() * 7 {
                1
            } else {
                0
            }
        };
        if score > 0 {
            ranked.push((score, song))
        }
    }
    ranked.sort_by_key(|(score, _)| std::cmp::Reverse(*score));
    ranked.into_iter().map(|(_, song)| song).collect()
}

async fn send(request: RequestBuilder) -> ApiResult<Response> {
    let response = request
        .send()
        .await
        .map_err(|e| e.without_url().to_string())?;
    if !response.status().is_success() {
        return Err(format!("音乐服务返回 HTTP {}", response.status()));
    }
    Ok(response)
}
async fn bytes(mut response: Response, limit: usize) -> ApiResult<Vec<u8>> {
    let mut output = Vec::new();
    while let Some(part) = response.chunk().await.map_err(|_| "读取音乐服务响应失败")? {
        if output.len() + part.len() > limit {
            return Err("音乐服务响应过大".into());
        }
        output.extend_from_slice(&part)
    }
    Ok(output)
}
async fn json(request: RequestBuilder) -> ApiResult<Value> {
    let body = bytes(send(request).await?, 16 * 1024 * 1024).await?;
    serde_json::from_slice(&body).map_err(|_| "音乐服务响应格式错误".into())
}

impl MusicApi {
    pub fn new(storage: Storage) -> Result<Self, reqwest::Error> {
        let builder = || {
            Client::builder()
                .user_agent("Mozilla/5.0 AppleWebKit/537.36 UtsusemiEcho/1.1")
                .connect_timeout(Duration::from_secs(4))
                .timeout(Duration::from_secs(10))
        };
        Ok(Self {
            public: builder().build()?,
            authenticated: builder()
                .redirect(reqwest::redirect::Policy::none())
                .build()?,
            storage,
        })
    }
    fn cookie(&self, platform: &str) -> String {
        self.storage
            .account(platform)
            .map(|a| a.cookie)
            .unwrap_or_default()
    }
    fn net_request(
        &self,
        path: &str,
        cookie: &str,
        form: Option<&[(&str, &str)]>,
    ) -> RequestBuilder {
        let url = format!("{NET}/{path}");
        let mut r = match form {
            Some(pairs) => self.authenticated.post(url).form(pairs),
            None => self.authenticated.get(url),
        }
        .header(REFERER, "https://music.163.com/");
        if !cookie.is_empty() {
            r = r.header(COOKIE, cookie);
        }
        r
    }
    async fn net(&self, path: &str) -> ApiResult<Value> {
        json(self.net_request(path, &self.cookie("NETEASE"), None)).await
    }

    async fn enrich(&self, songs: &mut [Song]) {
        let ids: Vec<_> = songs
            .iter()
            .filter(|s| s.source == "netease" && s.cover_url.is_empty())
            .filter_map(|s| s.id.parse::<u64>().ok())
            .collect();
        for chunk in ids.chunks(50) {
            let c = chunk
                .iter()
                .map(|id| serde_json::json!({"id":id}))
                .collect::<Vec<_>>();
            let path = format!("v3/song/detail?c={}", encode(&Value::Array(c).to_string()));
            let mut data = self.net(&path).await.unwrap_or_default();
            if array(&data["songs"]).is_empty() {
                let path = format!(
                    "song/detail/?ids={}",
                    encode(&serde_json::json!(chunk).to_string())
                );
                data = self.net(&path).await.unwrap_or_default();
            }
            for item in net_songs(&data["songs"]) {
                if let Some(song) = songs
                    .iter_mut()
                    .find(|s| s.source == "netease" && s.id == item.id)
                {
                    song.cover_url = item.cover_url;
                    if song.mv_id.is_empty() {
                        song.mv_id = item.mv_id
                    }
                }
            }
        }
    }

    pub async fn detail(&self, id: &str) -> ApiResult<PlaylistDetailPayload> {
        let root = self
            .net(&format!("v6/playlist/detail?id={}&n=60", encode(id)))
            .await?;
        let p = &root["playlist"];
        let playlist = playlist(p).ok_or("无法读取歌单")?;
        let mut songs = net_songs(&p["tracks"]);
        self.enrich(&mut songs).await;
        Ok(PlaylistDetailPayload { playlist, songs })
    }
    async fn chart(&self, id: &str) -> Vec<Song> {
        self.detail(id).await.map(|p| p.songs).unwrap_or_default()
    }
    async fn radio(&self, filter: &str, limit: usize) -> Vec<Song> {
        for mirror in ["de1", "fi1", "at1"] {
            let url=format!("https://{mirror}.api.radio-browser.info/json/stations/search?{filter}&hidebroken=true&order=clickcount&reverse=true&limit={limit}");
            let Ok(data) = json(self.public.get(url)).await else {
                continue;
            };
            if !data.is_array() {
                continue;
            }
            return unique(
                array(&data)
                    .iter()
                    .filter_map(|station| {
                        let url = field(station, &["url_resolved"]);
                        if !web(&url) {
                            return None;
                        }
                        let tags = field(station, &["tags"])
                            .split(',')
                            .take(2)
                            .map(str::trim)
                            .collect::<Vec<_>>()
                            .join(" · ");
                        let artist = [field(station, &["country"]), tags]
                            .into_iter()
                            .filter(|s| !s.is_empty())
                            .collect::<Vec<_>>()
                            .join(" · ");
                        Some(Song {
                            id: field(station, &["stationuuid"]),
                            title: field(station, &["name"]),
                            artist,
                            album: "音乐电台".into(),
                            cover_url: https(field(station, &["favicon"])),
                            source: "radio".into(),
                            audio_url: Some(url),
                            ..Default::default()
                        })
                    })
                    .collect(),
            );
        }
        vec![]
    }
    async fn curated(&self) -> Vec<Song> {
        let (mut cn, jp) = tokio::join!(
            self.radio("countrycode=CN&tag=music", 6),
            self.radio("countrycode=JP&tag=music", 4)
        );
        cn.extend(jp);
        unique(cn)
    }
    pub async fn home(&self) -> HomeFeed {
        let (featured, mut daily, mut quick, radios) = tokio::join!(
            self.net("personalized/playlist?limit=12"),
            self.chart("3778678"),
            self.chart("3779629"),
            self.curated()
        );
        if daily.is_empty() || quick.is_empty() {
            let mut fallback = self.chart("19723756").await;
            if fallback.is_empty() {
                fallback = self.audius("trending?time=week&limit=12").await;
            }
            if daily.is_empty() {
                daily = fallback.clone()
            }
            if quick.is_empty() {
                quick = fallback
            }
        }
        HomeFeed {
            daily_picks: daily,
            quick_listen_songs: quick,
            open_radio_stations: radios,
            featured_playlists: array(&featured.unwrap_or_default()["result"])
                .iter()
                .filter_map(playlist)
                .collect(),
        }
    }

    async fn audius(&self, path: &str) -> Vec<Song> {
        let url = format!("{AUDIUS}/{path}&app_name=UtsusemiEcho");
        audius_songs(&json(self.public.get(url)).await.unwrap_or_default())
    }
    async fn archive(&self, query: &str, limit: usize) -> Vec<Song> {
        let terms = query
            .split(|c: char| !c.is_alphanumeric())
            .filter(|t| {
                !t.is_empty() && !matches!(t.to_ascii_uppercase().as_str(), "AND" | "OR" | "NOT")
            })
            .collect::<Vec<_>>()
            .join(" ");
        if terms.is_empty() {
            return vec![];
        }
        let search = format!("mediatype:audio AND licenseurl:* AND ({terms})");
        let url=format!("{ARCHIVE}/advancedsearch.php?q={}&fl[]=identifier&fl[]=title&fl[]=creator&rows={limit}&output=json",encode(&search));
        let data = json(self.public.get(url)).await.unwrap_or_default();
        unique(
            array(&data["response"]["docs"])
                .iter()
                .map(|v| {
                    let id = field(v, &["identifier"]);
                    Song {
                        cover_url: format!("{ARCHIVE}/services/img/{}", encode(&id)),
                        id,
                        title: field(v, &["title"]),
                        artist: field(v, &["creator"]),
                        album: "纯音乐".into(),
                        source: "archive".into(),
                        ..Default::default()
                    }
                })
                .collect(),
        )
    }

    async fn search_net(&self, query: &str) -> Vec<Song> {
        let data = self
            .net(&format!(
                "search/get/web?s={}&type=1&limit=30&offset=0",
                encode(query)
            ))
            .await
            .unwrap_or_default();
        net_songs(&data["result"]["songs"])
    }

    async fn search_platform(&self, query: &str, platform: &str) -> ApiResult<Vec<Song>> {
        let q = encode(query);
        let (url,referer)=match platform{
            "QQ"=>(format!("https://c.y.qq.com/soso/fcgi-bin/client_search_cp?p=1&n=25&w={q}&format=json&new_json=1"),"https://y.qq.com/"),
            "KUGOU"=>(format!("https://songsearch.kugou.com/song_search_v2?keyword={q}&page=1&pagesize=25&platform=WebFilter"),"https://www.kugou.com/"),
            "KUWO"=>(format!("https://search.kuwo.cn/r.s?all={q}&ft=music&itemset=web_2013&client=kt&pn=0&rn=25&rformat=json&encoding=utf8&vipver=1"),"https://www.kuwo.cn/"),
            _=>return Err("未知搜索分类".into())
        };
        let mut cookie = self.cookie(platform);
        if platform == "KUGOU" && cookie.is_empty() {
            cookie = self.cookie("KUGOU_CONCEPT")
        }
        let request = if cookie.is_empty() {
            self.public.get(url)
        } else {
            self.authenticated.get(url).header(COOKIE, cookie)
        }
        .header(REFERER, referer);
        let data = if platform == "KUWO" {
            let raw = bytes(send(request).await?, 4 * 1024 * 1024).await?;
            serde_json::from_str(&normalize_kuwo(&String::from_utf8_lossy(&raw)))
                .map_err(|_| "酷我响应格式错误")?
        } else {
            json(request).await?
        };
        Ok(platform_songs(platform, &data))
    }

    pub async fn search(&self, query: &str, category: &str) -> ApiResult<Vec<Song>> {
        let query = query.trim();
        if query.is_empty() {
            return Ok(if category == "RADIO" {
                self.curated().await
            } else {
                vec![]
            });
        }
        match category {
            "ALL" | "NETEASE" => {
                let mut songs = if category == "ALL" {
                    let path = format!("search?query={}&limit=20", encode(query));
                    let (aud, arc, net) = tokio::join!(
                        self.audius(&path),
                        self.archive(query, 8),
                        self.search_net(query)
                    );
                    let mut all = rank(aud, query, false);
                    all.extend(rank(arc, query, true));
                    all.extend(net);
                    unique(all)
                } else {
                    self.search_net(query).await
                };
                self.enrich(&mut songs).await;
                Ok(songs)
            }
            "RADIO" => Ok(self.radio(&format!("name={}", encode(query)), 20).await),
            "INSTRUMENTAL" => Ok(self.archive(query, 20).await),
            _ => self.search_platform(query, category).await,
        }
    }

    async fn audio_redirect(&self, url: &str) -> Option<String> {
        if !web(url) {
            return None;
        }
        let response = self
            .public
            .get(url)
            .header("Range", "bytes=0-1")
            .send()
            .await
            .ok()?;
        if !response.status().is_success() || response.url().path().contains("/404") {
            return None;
        }
        let mime = response.headers().get(CONTENT_TYPE)?.to_str().ok()?;
        if mime.starts_with("audio/") || mime.starts_with("application/octet-stream") {
            return Some(response.url().to_string());
        }
        None
    }

    async fn meting(&self, id: &str) -> Option<String> {
        let url = format!(
            "https://api.injahow.cn/meting/?server=netease&type=url&id={}",
            encode(id)
        );
        let response = send(self.public.get(url)).await.ok()?;
        if response
            .headers()
            .get(CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .is_some_and(|mime| mime.starts_with("audio/"))
        {
            return (!response.url().path().contains("/404")).then(|| response.url().to_string());
        }
        let body = bytes(response, 512 * 1024).await.ok()?;
        let raw = std::str::from_utf8(&body).ok()?.trim();
        if web(raw) {
            return self.audio_redirect(raw).await;
        }
        let data = serde_json::from_str::<Value>(raw).ok()?;
        let candidate = if data.is_array() {
            array(&data)
                .iter()
                .map(|v| field(v, &["url"]))
                .find(|s| web(s))?
        } else {
            field(&data, &["url"])
        };
        self.audio_redirect(&candidate).await
    }

    async fn account_audio(&self, id: &str) -> Option<String> {
        let cookie = self.cookie("NETEASE");
        if cookie.is_empty() || !id.bytes().all(|b| b.is_ascii_digit()) {
            return None;
        }
        let ids = format!("[{id}]");
        let form = [
            ("ids", ids.as_str()),
            ("level", "exhigh"),
            ("encodeType", "mp3"),
        ];
        let request = self.net_request("song/enhance/player/url/v1", &cookie, Some(&form));
        let mut root = json(request).await.unwrap_or_default();
        let mut url = field(&root["data"][0], &["url"]);
        if !web(&url) {
            root = self
                .net(&format!("song/enhance/player/url?ids=[{id}]&br=320000"))
                .await
                .ok()?;
            url = field(&root["data"][0], &["url"]);
        }
        web(&url).then_some(url)
    }

    async fn net_audio(&self, id: &str) -> Option<String> {
        let priority = self.storage.priority();
        if priority == "CUSTOM_FIRST" {
            if let Some(url) = self.meting(id).await {
                return Some(url);
            }
        }
        if let Some(url) = self.account_audio(id).await {
            return Some(url);
        }
        if priority == "OFFICIAL_FIRST" {
            if let Some(url) = self.meting(id).await {
                return Some(url);
            }
        }
        self.audio_redirect(&format!(
            "https://music.163.com/song/media/outer/url?id={}.mp3",
            encode(id)
        ))
        .await
    }

    pub async fn resolve(&self, song: &Song) -> ApiResult<String> {
        let direct = song.audio_url.clone().filter(|s| !s.trim().is_empty());
        let id = encode(&song.id);
        match song.source.as_str() {
            "local" => return direct.ok_or_else(|| "本地文件路径为空".into()),
            "radio" => {
                return direct
                    .filter(|s| web(s))
                    .ok_or_else(|| "无效电台地址".into())
            }
            "audius" => {
                let url = format!("{AUDIUS}/{id}/stream?app_name=UtsusemiEcho&no_redirect=true");
                let root = json(self.public.get(url)).await?;
                let stream = field(&root, &["data"]);
                return web(&stream)
                    .then_some(stream)
                    .ok_or_else(|| "Audius 音频不可用".into());
            }
            "archive" => {
                let data = json(self.public.get(format!("{ARCHIVE}/metadata/{id}"))).await?;
                return archive_audio(&song.id, &data)
                    .ok_or_else(|| "未找到可播放的 CC 或公有领域音频".into());
            }
            "netease" => {
                if let Some(url) = self.net_audio(&song.id).await {
                    return Ok(url);
                }
            }
            _ => {
                if let Some(url) = direct.filter(|s| web(s)) {
                    return Ok(url);
                }
            }
        }
        let term = format!("{} {}", song.title, song.artist);
        let root = json(self.public.get(format!(
            "https://itunes.apple.com/search?term={}&media=music&limit=1",
            encode(&term)
        )))
        .await?;
        let preview = field(&root["results"][0], &["previewUrl"]);
        web(&preview)
            .then_some(preview)
            .ok_or_else(|| "暂无可用音源".into())
    }

    async fn match_song(&self, song: &Song) -> Option<Song> {
        if song.source == "netease" && !song.id.is_empty() {
            return Some(song.clone());
        }
        let title = normalized(&song.title);
        if title.is_empty() {
            return None;
        }
        let artist = normalized(
            song.artist
                .split(['/', ',', '、'])
                .next()
                .unwrap_or_default(),
        );
        let query = format!("{} {}", song.title, song.artist);
        self.search_net(&query)
            .await
            .into_iter()
            .filter_map(|s| {
                let t = normalized(&s.title);
                let a = normalized(&s.artist);
                if t.is_empty()
                    || !(t.contains(&title) || title.contains(&t))
                    || (!artist.is_empty()
                        && (a.is_empty() || !(artist.contains(&a) || a.contains(&artist))))
                {
                    return None;
                }
                Some((
                    (
                        t == title,
                        a == artist,
                        std::cmp::Reverse(song.duration_ms.abs_diff(s.duration_ms)),
                    ),
                    s,
                ))
            })
            .max_by_key(|(score, _)| *score)
            .map(|(_, s)| s)
    }

    pub async fn lyrics(&self, song: &Song) -> Vec<LyricLine> {
        if let Some(track) = self.match_song(song).await {
            let path = format!(
                "song/lyric?id={}&lv=1&kv=1&tv=-1&rv=1&yv=1",
                encode(&track.id)
            );
            if let Ok(root) = self.net(&path).await {
                let lyric = |key: &str| field(&root[key], &["lyric"]);
                let lines = parse_lyrics(
                    &lyric("lrc"),
                    &lyric("tlyric"),
                    &lyric("romalrc"),
                    &lyric("yrc"),
                );
                if !lines.is_empty() {
                    return lines;
                }
            }
        }
        let q = format!("{} {}", song.title, song.artist);
        let data = json(
            self.public
                .get(format!("https://lrclib.net/api/search?q={}", encode(&q))),
        )
        .await
        .unwrap_or_default();
        let mut plain = None;
        for v in array(&data) {
            let synced = parse_lrc(&field(v, &["syncedLyrics"]));
            if !synced.is_empty() {
                return synced;
            }
            let text = field(v, &["plainLyrics"]);
            if plain.is_none() && !text.is_empty() {
                plain = Some(LyricLine {
                    text,
                    ..Default::default()
                })
            }
        }
        plain.into_iter().collect()
    }

    async fn artist_hot(&self, song: &Song) -> Vec<Song> {
        let mut id = song
            .artists
            .first()
            .map(|a| a.id.clone())
            .unwrap_or_default();
        if id.is_empty() {
            let artist = song.artist.split('/').next().unwrap_or_default();
            if artist.is_empty() {
                return vec![];
            }
            let data = self
                .net(&format!(
                    "search/get/web?s={}&type=100&limit=5",
                    encode(artist)
                ))
                .await
                .unwrap_or_default();
            id = field(&data["result"]["artists"][0], &["id"]);
        }
        if id.is_empty() {
            return vec![];
        }
        let root = self
            .net(&format!("v1/artist/{}", encode(&id)))
            .await
            .unwrap_or_default();
        net_songs(&root["hotSongs"])
    }

    pub async fn heartbeat(&self, seed_song: Option<Song>) -> Vec<Song> {
        let favorites = self.storage.settings().favorites;
        let lists = self.user_playlists().await.unwrap_or_default();
        let liked = lists
            .iter()
            .find(|p| p.special_type == 5)
            .or_else(|| lists.first());
        let mut seed = match &seed_song {
            Some(s) => self.match_song(s).await,
            None => None,
        };
        if seed.is_none() {
            seed = favorites.iter().find(|s| s.source == "netease").cloned()
        }
        if seed.is_none() {
            if let Some(list) = liked {
                seed = self.chart(&list.id).await.into_iter().next()
            }
        }
        if seed.is_none() {
            seed = self.chart("3778678").await.into_iter().next()
        }
        let Some(seed) = seed else {
            return unique(seed_song.into_iter().chain(favorites).collect());
        };
        let cookie = self.cookie("NETEASE");
        let mut fresh = vec![];
        let mut familiar = vec![];
        if let Some(list) = liked {
            let form = [
                ("songId", seed.id.as_str()),
                ("type", "fromPlayOne"),
                ("playlistId", list.id.as_str()),
                ("startMusicId", &seed.id),
                ("count", "30"),
            ];
            if let Ok(data) =
                json(self.net_request("playmode/intelligence/list", &cookie, Some(&form))).await
            {
                for item in array(&data["data"]) {
                    if let Some(track) = net_song(&item["songInfo"]) {
                        match item["recommended"].as_bool() {
                            Some(true) => fresh.push(track),
                            Some(false) => familiar.push(track),
                            _ => {}
                        }
                    }
                }
            }
        }
        if fresh.len() < 12 {
            let form = [
                ("songid", seed.id.as_str()),
                ("limit", "25"),
                ("offset", "0"),
            ];
            if let Ok(data) =
                json(self.net_request("v1/discovery/simiSong", &cookie, Some(&form))).await
            {
                fresh.extend(net_songs(&data["songs"]));
            }
        }
        if fresh.len() < 8 {
            fresh.extend(self.artist_hot(&seed).await)
        }
        let mut queue: Vec<Song> = seed_song.into_iter().collect();
        let mut known = familiar.into_iter().chain(favorites);
        for (i, track) in unique(fresh).into_iter().enumerate() {
            queue.push(track);
            if i % 3 == 2 {
                queue.extend(known.next())
            }
        }
        queue.extend(known);
        let mut queue = unique(queue);
        queue.truncate(50);
        self.enrich(&mut queue).await;
        queue
    }

    async fn profile(&self, cookie: &str) -> ApiResult<(String, String, String)> {
        let root = json(self.net_request("nuser/account/get", cookie, None)).await?;
        let profile = &root["profile"];
        let mut id = field(profile, &["userId"]);
        let mut name = field(profile, &["nickname"]);
        if id.is_empty() {
            id = field(&root["account"], &["id"])
        }
        if name.is_empty() {
            name = field(&root["account"], &["userName"])
        }
        if id.is_empty() || id == "0" {
            return Err("网易云登录已失效，请重新登录".into());
        }
        Ok((id, name, https(field(profile, &["avatarUrl"]))))
    }
    pub async fn login(
        &self,
        platform: &str,
        raw: &str,
        custom: &str,
    ) -> ApiResult<PlatformAccount> {
        let mut account = parse_account(platform, raw)?;
        if account.platform == "NETEASE" {
            let (id, name, avatar) = self.profile(&account.cookie).await?;
            account.account_id = id;
            if !name.is_empty() {
                account.nickname = name
            }
            account.avatar_url = avatar;
            account.status_note = "已验证网易云账号".into();
        }
        if !custom.trim().is_empty() {
            account.nickname = custom.trim().into()
        }
        self.storage.save_account(account.clone())?;
        Ok(account)
    }

    pub async fn qr_key(&self) -> ApiResult<String> {
        let data = json(self.net_request("login/qrcode/unikey?type=1", "", None)).await?;
        let key = field(&data, &["unikey"]);
        if key.is_empty() {
            Err("二维码 key 获取失败".into())
        } else {
            Ok(key)
        }
    }

    pub async fn qr_status(&self, key: &str) -> ApiResult<NetEaseQrStatus> {
        if key.trim().is_empty() {
            return Err("二维码 key 不能为空".into());
        }
        let path = format!(
            "login/qrcode/client/login?key={}&type=1",
            encode(key.trim())
        );
        let response = send(self.net_request(&path, "", None)).await?;
        let cookie = response
            .headers()
            .get_all(SET_COOKIE)
            .iter()
            .filter_map(|v| v.to_str().ok()?.split(';').next())
            .collect::<Vec<_>>()
            .join("; ");
        let data: Value = serde_json::from_slice(&bytes(response, 512 * 1024).await?)
            .map_err(|_| "二维码登录响应格式错误")?;
        let mut status = NetEaseQrStatus {
            code: num(&data, "code") as i32,
            message: field(&data, &["message", "msg"]),
            nickname: field(&data, &["nickname"]),
            avatar_url: https(field(&data, &["avatarUrl"])),
            cookie: String::new(),
        };
        if status.code == 803 {
            let mut account = parse_account("NETEASE", &cookie)?;
            if let Ok((id, name, avatar)) = self.profile(&account.cookie).await {
                account.account_id = id;
                if !name.is_empty() {
                    status.nickname = name
                }
                if !avatar.is_empty() {
                    status.avatar_url = avatar
                }
            }
            if !status.nickname.is_empty() {
                account.nickname = status.nickname.clone()
            }
            account.avatar_url = status.avatar_url.clone();
            status.cookie = account.cookie.clone();
            self.storage.save_account(account)?;
        }
        Ok(status)
    }

    pub async fn user_playlists(&self) -> ApiResult<Vec<OnlinePlaylist>> {
        let Some(account) = self.storage.account("NETEASE") else {
            return Ok(vec![]);
        };
        let id = if account.account_id.is_empty() {
            self.profile(&account.cookie).await?.0
        } else {
            account.account_id
        };
        let path = format!("user/playlist?uid={}&limit=50", encode(&id));
        let root = json(self.net_request(&path, &account.cookie, None)).await?;
        if !root["playlist"].is_array() {
            return Err("无法读取网易云个人歌单，请检查登录状态".into());
        }
        let mut seen = HashSet::new();
        Ok(array(&root["playlist"])
            .iter()
            .filter_map(playlist)
            .filter(|p| seen.insert(p.id.clone()))
            .collect())
    }
}

fn decode(s: &str) -> String {
    urlencoding::decode(&s.replace('+', " "))
        .map(|s| s.into_owned())
        .unwrap_or_else(|_| s.into())
}
fn cookie_pair(raw: &str) -> Option<(&str, &str)> {
    let (name, value) = raw.trim().split_once('=')?;
    let (name, value) = (name.trim(), value.trim());
    if name.is_empty()
        || !name
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || "!#$%&'*+.^_\x60|~-".contains(c))
        || value.chars().any(char::is_control)
    {
        return None;
    }
    Some((name, value))
}
fn lookup<'a>(map: &'a HashMap<String, String>, keys: &[&str]) -> &'a str {
    keys.iter()
        .filter_map(|k| map.get(*k))
        .map(String::as_str)
        .find(|v| !v.is_empty())
        .unwrap_or_default()
}
fn parse_account(platform: &str, raw: &str) -> ApiResult<PlatformAccount> {
    let platform = platform.trim().to_ascii_uppercase();
    let pairs: Vec<_> = raw
        .lines()
        .map(|line| match line.split_once(':') {
            Some((k, v)) if k.trim().eq_ignore_ascii_case("cookie") => v,
            _ => line,
        })
        .flat_map(|s| s.split(';'))
        .filter_map(cookie_pair)
        .collect();
    let cookie = pairs
        .iter()
        .map(|(k, v)| format!("{k}={v}"))
        .collect::<Vec<_>>()
        .join("; ");
    let map: HashMap<_, _> = pairs
        .iter()
        .map(|(k, v)| {
            (
                k.to_ascii_lowercase(),
                v.trim_matches('"').trim().to_string(),
            )
        })
        .collect();
    let get = |keys: &[&str]| lookup(&map, keys);
    let mut account = PlatformAccount {
        platform: platform.clone(),
        cookie,
        updated_at_ms: now_ms(),
        status_note: "已保存登录凭据".into(),
        ..Default::default()
    };
    let (label, valid) = match platform.as_str() {
        "NETEASE" => ("网易云音乐", !get(&["music_u"]).is_empty()),
        "QQ" => {
            account.account_id = ["uin", "o_cookie", "wxuin"]
                .iter()
                .map(|key| get(&[key]).trim_start_matches(['o', 'O', '0']))
                .find(|s| !s.is_empty() && s.bytes().all(|b| b.is_ascii_digit()))
                .unwrap_or_default()
                .into();
            account.nickname = decode(get(&["nickname", "nick"]));
            (
                "QQ 音乐",
                !get(&["qm_keyst", "qqmusic_key", "p_skey"]).is_empty(),
            )
        }
        "KUWO" => {
            account.account_id = get(&["userid"]).into();
            account.nickname = decode(get(&["uname3", "username"]));
            (
                "酷我音乐",
                !get(&["userid", "websid", "sid", "token"]).is_empty(),
            )
        }
        "KUGOU" | "KUGOU_CONCEPT" => {
            let value = get(&["kugoo"]);
            let query = if value.contains('=') {
                value.to_string()
            } else {
                decode(value)
            };
            let nested = query
                .split('&')
                .filter_map(cookie_pair)
                .map(|(k, v)| {
                    (
                        k.to_ascii_lowercase(),
                        decode(v).trim_matches('"').trim().into(),
                    )
                })
                .collect::<HashMap<String, String>>();
            account.account_id = lookup(&nested, &["kugooid"]).into();
            if account.account_id.is_empty() {
                account.account_id = get(&["userid"]).into()
            }
            account.nickname = lookup(&nested, &["nickname", "username"]).into();
            if account.nickname.is_empty() {
                account.nickname = decode(get(&["nickname", "username"]))
            }
            let avatar = lookup(&nested, &["pic"]);
            if web(avatar) {
                account.avatar_url = https(avatar.into())
            }
            (
                if platform == "KUGOU" {
                    "酷狗音乐"
                } else {
                    "酷狗概念版"
                },
                !get(&["userid", "token", "t"]).is_empty()
                    || !lookup(&nested, &["kugooid", "t"]).is_empty(),
            )
        }
        "QISHUI" => {
            account.account_id = get(&["uid_tt", "passport_uid", "uid"]).into();
            let session = get(&["sessionid"]);
            if account.account_id.is_empty() && !session.is_empty() {
                let prefix = if session.chars().count() > 4 {
                    session.chars().take(4).collect::<String>()
                } else {
                    String::new()
                };
                account.account_id = format!("{prefix}***");
            }
            (
                "汽水音乐",
                !get(&[
                    "sessionid",
                    "sessionid_ss",
                    "sid_tt",
                    "passport_auth_status",
                ])
                .is_empty(),
            )
        }
        _ => return Err("不支持的音乐平台".into()),
    };
    if !valid {
        return Err(format!("{label} Cookie 缺少有效的登录凭据"));
    }
    if account.nickname.is_empty() {
        account.nickname = if account.account_id.is_empty() || platform == "QISHUI" {
            format!("{label}用户")
        } else {
            format!("{label}用户 ({})", account.account_id)
        };
    }
    Ok(account)
}

fn timestamp(tag: &str) -> Option<i64> {
    let (minutes, rest) = tag.split_once(':')?;
    let (seconds, fraction) = rest.split_once(['.', ':']).unwrap_or((rest, ""));
    if minutes.len() > 3
        || seconds.len() > 2
        || fraction.len() > 3
        || ![minutes, seconds, fraction]
            .iter()
            .all(|s| s.bytes().all(|b| b.is_ascii_digit()))
    {
        return None;
    }
    let ms = format!("{fraction:0<3}").parse::<i64>().ok()?;
    Some((minutes.parse::<i64>().ok()? * 60 + seconds.parse::<i64>().ok()?) * 1000 + ms)
}

fn parse_lrc(raw: &str) -> Vec<LyricLine> {
    let mut lines = vec![];
    for line in raw.lines() {
        let mut tags = vec![];
        let mut text = String::new();
        let mut tail = line;
        while let Some((prefix, after)) = tail.split_once('[') {
            let Some((tag, rest)) = after.split_once(']') else {
                break;
            };
            if let Some(time) = timestamp(tag) {
                tags.push(time);
                text.clear();
            } else {
                text.push_str(prefix);
                if !tag.split_once(':').is_some_and(|(key, _)| {
                    !key.is_empty() && key.chars().all(|c| c.is_ascii_alphabetic())
                }) {
                    text.push('[');
                    text.push_str(tag);
                    text.push(']');
                }
            }
            tail = rest;
        }
        text.push_str(tail);
        for time_ms in tags {
            lines.push(LyricLine {
                time_ms,
                text: text.trim().into(),
                ..Default::default()
            })
        }
    }
    lines.sort_by_key(|line| line.time_ms);
    lines
}

// YRC word timestamps are absolute. Only numeric triplets delimit sung words.
fn parse_yrc(raw: &str) -> Vec<LyricLine> {
    let mut lines = vec![];
    for line in raw.lines() {
        let Some((header, body)) = line
            .trim()
            .strip_prefix('[')
            .and_then(|s| s.split_once(']'))
        else {
            continue;
        };
        let Some((start, duration)) = header.split_once(',') else {
            continue;
        };
        let (Ok(time_ms), Ok(_)) = (start.parse::<i64>(), duration.parse::<u64>()) else {
            continue;
        };
        let mut tags = vec![];
        for (offset, _) in body.match_indices('(') {
            let Some((tag, _)) = body[offset + 1..].split_once(')') else {
                break;
            };
            let mut nums = tag.split(',').map(|s| s.parse::<i64>());
            if let (Some(Ok(start)), Some(Ok(duration)), Some(Ok(_)), None) =
                (nums.next(), nums.next(), nums.next(), nums.next())
            {
                tags.push((offset, offset + tag.len() + 2, start, duration))
            }
        }
        let mut words = vec![];
        let mut text = String::new();
        for (i, &(_, begin, start_ms, duration_ms)) in tags.iter().enumerate() {
            let end = tags.get(i + 1).map_or(body.len(), |t| t.0);
            if begin >= end {
                continue;
            }
            let word = &body[begin..end];
            text.push_str(word);
            words.push(LyricWord {
                start_ms,
                duration_ms,
                text: word.into(),
            })
        }
        if !text.trim().is_empty() {
            lines.push(LyricLine {
                time_ms,
                text: text.trim().into(),
                words,
                ..Default::default()
            })
        }
    }
    lines.sort_by_key(|line| line.time_ms);
    lines
}
fn nearest(lines: &[LyricLine], time: i64) -> Option<&LyricLine> {
    let next = lines.partition_point(|l| l.time_ms < time);
    lines[next.saturating_sub(1)..(next + 1).min(lines.len())]
        .iter()
        .min_by_key(|l| l.time_ms.abs_diff(time))
        .filter(|l| l.time_ms.abs_diff(time) <= 350)
}
fn parse_lyrics(lrc: &str, translation: &str, romaji: &str, yrc: &str) -> Vec<LyricLine> {
    let words = parse_yrc(yrc);
    let mut lines = parse_lrc(lrc);
    if lines.is_empty() {
        lines = words.clone()
    }
    let mut translated = parse_lrc(translation);
    let mut romanized = parse_lrc(romaji);
    translated.retain(|l| !l.text.is_empty());
    romanized.retain(|l| !l.text.is_empty());
    for line in &mut lines {
        line.translation = nearest(&translated, line.time_ms).map(|l| l.text.clone());
        line.romaji = nearest(&romanized, line.time_ms).map(|l| l.text.clone());
        if line.words.is_empty() {
            if let Some(y) = nearest(&words, line.time_ms) {
                line.words = y.words.clone()
            }
        }
    }
    lines
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn aligns_lyrics_and_absolute_word_times() {
        let lines = parse_lyrics(
            "[ar:test]\n[00:02.10][00:01.1]one two",
            "[00:01.450]翻译",
            "[00:01.451]skip",
            "[1100,800](1100,500,0)one (1600,300,0)two",
        );
        assert_eq!(lines.len(), 2);
        assert_eq!(lines[0].time_ms, 1100);
        assert_eq!(lines[0].translation.as_deref(), Some("翻译"));
        assert!(lines[0].romaji.is_none());
        assert_eq!(lines[0].words[0].text, "one ");
        assert_eq!(lines[0].words[1].start_ms, 1600);
        assert!(lines[1].words.is_empty());
    }
    #[test]
    fn platform_cookie_keys() {
        assert!(parse_account("QQ", "uin=o0456; p_skey=").is_err());
        let qq = parse_account("QQ", "Cookie: uin=o0456; p_skey=x=y").unwrap();
        assert_eq!(qq.account_id, "456");
        assert!(parse_account("KUGOU", "KuGoo=NickName=test").is_err());
        let kg = parse_account("KUGOU_CONCEPT", "KuGoo=KugooID=3&NickName=A%26B").unwrap();
        assert_eq!(kg.nickname, "A&B");
        assert!(parse_account("NETEASE", "__csrf=x").is_err());
        assert!(parse_account("KUWO", "websid=x").is_ok());
        assert!(parse_account("QISHUI", "sessionid_ss=x").is_ok());
    }
    #[test]
    fn kuwo_quotes() {
        let raw = r#"{'abslist':[{'MUSICRID':'MUSIC_42','NAME':'A "quote" and it\'s','ARTIST':'A\u0026B'}]}"#;
        let data: Value = serde_json::from_str(&normalize_kuwo(raw)).unwrap();
        let songs = platform_songs("KUWO", &data);
        assert_eq!(songs[0].title, "A \"quote\" and it's");
        assert_eq!(songs[0].artist, "A/B");
        assert_eq!(songs[0].id, "42");
    }
    #[test]
    fn archive_requires_license_and_public_audio() {
        let mut v = json!({"files":[{"name":"../unsafe.mp3"},{"name":"private.mp3","private":true},{"name":"a_64kb.mp3"},{"name":"a b.ogg"}]});
        assert!(archive_audio("test", &v).is_none());
        v["metadata"] = json!({"licenseurl":"https://creativecommons.org/publicdomain/zero/1.0/"});
        assert_eq!(
            archive_audio("test", &v).as_deref(),
            Some("https://archive.org/download/test/a%20b.ogg")
        );
    }
    #[test]
    fn cjk_matching() {
        let songs = vec![
            Song {
                title: "空蟬余響".into(),
                ..Default::default()
            },
            Song {
                title: "空".into(),
                artist: "蝉".into(),
                ..Default::default()
            },
            Song::default(),
        ];
        assert_eq!(rank(songs.clone(), "空蝉", true).len(), 1);
        assert_eq!(rank(songs, "空蝉", false).len(), 2);
    }
}
