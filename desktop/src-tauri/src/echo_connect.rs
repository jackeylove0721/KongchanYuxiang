use crate::{models::*, storage::now_ms};
use reqwest::{Client, Url};
use socket2::{Domain, Protocol, Socket, Type};
use std::{
    io,
    net::{Ipv4Addr, SocketAddr},
    sync::{Arc, Mutex, MutexGuard},
    time::Duration,
};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::{TcpListener, TcpStream, UdpSocket},
    sync::{watch, Notify},
    task::JoinSet,
    time::{interval, timeout, MissedTickBehavior},
};

const STATUS: &str = "/api/echo-connect/status";
const COMMAND: &str = "/api/echo-connect/command";
const MAX_BODY: usize = 1024 * 1024;
const MAX_HEADER: usize = 16 * 1024;
const TIMEOUT: Duration = Duration::from_secs(5);

fn parse_address(input: &str) -> Option<(String, u16)> {
    let input = input.trim();
    let raw = if let Some((scheme, rest)) = input.split_once("://") {
        if !scheme.eq_ignore_ascii_case("http") {
            return None;
        }
        rest
    } else {
        input
    };
    let authority = raw.strip_suffix('/').unwrap_or(raw);
    if authority.is_empty()
        || authority.ends_with(':')
        || authority.contains(['@', '/', '\\', '?', '#', '%'])
        || authority
            .chars()
            .any(|c| c.is_whitespace() || c.is_control())
    {
        return None;
    }
    let url = Url::parse(&format!("http://{authority}")).ok()?;
    let host = url.host_str()?;
    // URL canonicalization removes explicit :80. Preserve the user's actual port.
    let port = if authority.ends_with(']') || !authority.contains(':') {
        ECHO_CONNECT_HTTP_PORT
    } else {
        authority.rsplit_once(':')?.1.parse().ok()?
    };
    (port != 0).then(|| (host.into(), port))
}

fn local_ip() -> String {
    (|| -> io::Result<String> {
        let s = std::net::UdpSocket::bind("0.0.0.0:0")?;
        s.connect("8.8.8.8:80")?;
        Ok(s.local_addr()?.ip().to_string())
    })()
    .unwrap_or_default()
}

fn discovery_socket() -> io::Result<UdpSocket> {
    let socket = Socket::new(Domain::IPV4, Type::DGRAM, Some(Protocol::UDP))?;
    socket.set_reuse_address(true)?;
    socket.set_broadcast(true)?;
    socket.set_nonblocking(true)?;
    socket.bind(&SocketAddr::from((Ipv4Addr::UNSPECIFIED, ECHO_CONNECT_UDP_PORT)).into())?;
    UdpSocket::from_std(socket.into())
}

#[derive(Default)]
struct Session {
    ui: EchoConnectUiState,
    local: LocalPlaybackSnapshot,
    generation: u64,
    revision: u64,
}
impl Session {
    fn activate(&mut self, id: Option<String>) {
        self.revision += 1;
        self.ui.active_peer_id = id;
        self.ui.active_peer_status = None;
    }

    fn upsert(&mut self, mut peer: EchoConnectPeer) {
        if let Some(existing) = self
            .ui
            .peers
            .iter_mut()
            .find(|p| p.device_id == peer.device_id)
        {
            peer.is_manual |= existing.is_manual;
            *existing = peer;
        } else {
            self.ui.peers.push(peer)
        }
    }

    fn remember(&mut self, host: String, port: u16, manual: bool, status: &EchoConnectStatus) {
        let song = status.current_song.as_ref();
        self.upsert(EchoConnectPeer {
            device_id: status.device_id.clone(),
            device_name: status.device_name.clone(),
            device_type: status.device_type.clone(),
            base_url: format!("http://{host}:{port}"),
            host,
            http_port: port,
            is_manual: manual,
            is_playing: status.is_playing,
            now_playing_title: song.map(|s| s.title.clone()).unwrap_or_default(),
            now_playing_artist: song.map(|s| s.artist.clone()).unwrap_or_default(),
            last_seen_ms: now_ms(),
        });
        if self.ui.active_peer_id.as_ref() == Some(&status.device_id) {
            self.ui.active_peer_status = Some(status.clone());
        }
    }

    fn prune(&mut self, now: i64) -> bool {
        let count = self.ui.peers.len();
        self.ui
            .peers
            .retain(|p| p.is_manual || now.saturating_sub(p.last_seen_ms) <= 10000);
        if self
            .ui
            .active_peer_id
            .as_ref()
            .is_some_and(|id| !self.ui.peers.iter().any(|p| &p.device_id == id))
        {
            self.activate(None);
        }
        count != self.ui.peers.len()
    }
}

pub enum Operation {
    Manual(String),
    Transfer(String, LocalPlaybackSnapshot),
    Pull(String),
    Send(String, EchoConnectCommand),
}

pub struct EchoConnectService {
    id: String,
    session: Mutex<Session>,
    client: Client,
    enabled: watch::Sender<bool>,
    refresh: Notify,
    poll: Notify,
    emit_state: Box<dyn Fn(EchoConnectUiState) + Send + Sync>,
    emit_command: Box<dyn Fn(EchoConnectCommand) -> bool + Send + Sync>,
}

impl EchoConnectService {
    pub fn new(
        id: String,
        emit_state: impl Fn(EchoConnectUiState) + Send + Sync + 'static,
        emit_command: impl Fn(EchoConnectCommand) -> bool + Send + Sync + 'static,
    ) -> Result<Arc<Self>, reqwest::Error> {
        let name = hostname::get()
            .ok()
            .and_then(|s| s.into_string().ok())
            .filter(|s| !s.trim().is_empty())
            .unwrap_or_else(|| "空蝉桌面端".into());
        let ui = EchoConnectUiState {
            enabled: true,
            local_device_name: name,
            ..Default::default()
        };
        Ok(Arc::new(Self {
            id,
            session: Mutex::new(Session {
                ui,
                ..Default::default()
            }),
            client: Client::builder()
                .no_proxy()
                .redirect(reqwest::redirect::Policy::none())
                .connect_timeout(Duration::from_secs(2))
                .timeout(TIMEOUT)
                .build()?,
            enabled: watch::channel(true).0,
            refresh: Notify::new(),
            poll: Notify::new(),
            emit_state: Box::new(emit_state),
            emit_command: Box::new(emit_command),
        }))
    }

    fn lock(&self) -> MutexGuard<'_, Session> {
        self.session.lock().unwrap_or_else(|e| e.into_inner())
    }
    pub fn state(&self) -> EchoConnectUiState {
        self.lock().ui.clone()
    }
    fn publish(&self) -> EchoConnectUiState {
        let state = self.state();
        (self.emit_state)(state.clone());
        state
    }
    pub fn set_enabled(&self, enabled: bool) -> EchoConnectUiState {
        let mut s = self.lock();
        if s.ui.enabled == enabled {
            return s.ui.clone();
        }
        s.generation += 1;
        s.revision += 1;
        s.ui = EchoConnectUiState {
            enabled,
            local_device_name: s.ui.local_device_name.clone(),
            ..Default::default()
        };
        self.enabled.send_replace(enabled);
        drop(s);
        self.publish()
    }
    pub fn refresh(&self) -> EchoConnectUiState {
        self.refresh.notify_one();
        self.poll.notify_one();
        self.state()
    }
    pub fn select(&self, id: Option<String>) -> EchoConnectUiState {
        let mut s = self.lock();
        if s.ui.enabled {
            let valid = id.filter(|i| s.ui.peers.iter().any(|p| &p.device_id == i));
            s.activate(valid);
        }
        drop(s);
        self.poll.notify_one();
        self.publish()
    }
    pub fn update(&self, snapshot: LocalPlaybackSnapshot) {
        self.lock().local = snapshot
    }

    fn status(&self) -> EchoConnectStatus {
        let s = self.lock();
        let p = &s.local;
        EchoConnectStatus {
            proto: ECHO_CONNECT_PROTO.into(),
            device_id: self.id.clone(),
            device_name: s.ui.local_device_name.clone(),
            device_type: "desktop".into(),
            http_port: s.ui.local_http_port,
            is_playing: p.is_playing,
            position_ms: p.position_ms,
            duration_ms: p.duration_ms,
            volume: p.volume,
            play_mode: p.play_mode.clone(),
            current_index: p.current_index,
            current_song: p.current_song.clone(),
            queue: p.queue.clone(),
        }
    }
    fn beacon(&self) -> EchoConnectBeacon {
        let s = self.lock();
        let song = s.local.current_song.as_ref();
        EchoConnectBeacon {
            proto: ECHO_CONNECT_PROTO.into(),
            device_id: self.id.clone(),
            device_name: s.ui.local_device_name.clone(),
            device_type: "desktop".into(),
            http_port: s.ui.local_http_port,
            is_playing: s.local.is_playing,
            now_playing_title: song.map(|s| s.title.clone()).unwrap_or_default(),
            now_playing_artist: song.map(|s| s.artist.clone()).unwrap_or_default(),
            updated_at_ms: now_ms(),
        }
    }

    // Dropping a network session also drops the sockets, poll and in-flight HTTP handlers.
    pub async fn run(self: Arc<Self>) {
        let mut enabled = self.enabled.subscribe();
        loop {
            let running = *enabled.borrow_and_update();
            if running {
                tokio::select! {
                    biased;
                    _=enabled.changed()=>{},
                    _=self.network()=>{},
                }
            } else if enabled.changed().await.is_err() {
                break;
            }
        }
    }

    async fn network(self: &Arc<Self>) {
        let generation = self.lock().generation;
        let mut server = None;
        let mut port = 0;
        for candidate in ECHO_CONNECT_HTTP_PORT..=38930 {
            if let Ok(listener) = TcpListener::bind((Ipv4Addr::UNSPECIFIED, candidate)).await {
                server = Some(listener);
                port = candidate;
                break;
            }
        }
        let socket = discovery_socket().ok();
        {
            let mut s = self.lock();
            if !s.ui.enabled || s.generation != generation {
                return;
            }
            s.ui.local_http_port = port;
            s.ui.status_message = if server.is_none() {
                Some("本机控制端口不可用，仍可连接其他设备".into())
            } else if socket.is_none() {
                Some("自动发现不可用，请手动输入设备地址".into())
            } else {
                None
            };
        }
        self.publish();
        tokio::join!(
            async {
                if let Some(listener) = server {
                    self.serve(listener, generation).await
                }
            },
            async {
                if let Some(udp) = &socket {
                    self.listen(udp, generation).await
                }
            },
            self.announce(socket.as_ref(), generation),
            self.poll_active(generation)
        );
    }

    async fn announce(&self, socket: Option<&UdpSocket>, generation: u64) {
        let mut tick = interval(Duration::from_millis(2500));
        tick.set_missed_tick_behavior(MissedTickBehavior::Skip);
        loop {
            tokio::select! {
                _ = tick.tick() => {},
                _ = self.refresh.notified() => {},
            }
            let ip = local_ip();
            let changed = {
                let mut s = self.lock();
                if s.generation != generation {
                    return;
                }
                let changed = s.prune(now_ms()) || s.ui.local_ip_address != ip;
                s.ui.local_ip_address = ip;
                changed
            };
            if changed {
                self.publish();
            }
            if let Some(udp) = socket {
                let beacon = self.beacon();
                if beacon.http_port != 0 {
                    if let Ok(bytes) = serde_json::to_vec(&beacon) {
                        let _ = udp
                            .send_to(&bytes, (Ipv4Addr::BROADCAST, ECHO_CONNECT_UDP_PORT))
                            .await;
                    }
                }
            }
        }
    }

    async fn listen(&self, udp: &UdpSocket, generation: u64) {
        let mut buf = vec![0; 65535];
        loop {
            let Ok((size, addr)) = udp.recv_from(&mut buf).await else {
                tokio::time::sleep(Duration::from_millis(100)).await;
                continue;
            };
            let Ok(b) = serde_json::from_slice::<EchoConnectBeacon>(&buf[..size]) else {
                continue;
            };
            if b.proto != ECHO_CONNECT_PROTO
                || b.device_id == self.id
                || b.device_id.trim().is_empty()
                || b.http_port == 0
            {
                continue;
            }
            let host = addr.ip().to_string();
            let mut s = self.lock();
            if s.generation != generation {
                return;
            }
            s.upsert(EchoConnectPeer {
                device_id: b.device_id,
                device_name: b.device_name,
                device_type: b.device_type,
                base_url: format!("http://{host}:{}", b.http_port),
                host,
                http_port: b.http_port,
                is_playing: b.is_playing,
                now_playing_title: b.now_playing_title,
                now_playing_artist: b.now_playing_artist,
                last_seen_ms: now_ms(),
                is_manual: false,
            });
            drop(s);
            self.publish();
        }
    }

    async fn request(
        &self,
        base: &str,
        expected: Option<&str>,
        command: Option<&EchoConnectCommand>,
    ) -> Result<EchoConnectStatus, String> {
        let request = if let Some(cmd) = command {
            let bytes = serde_json::to_vec(cmd).map_err(|e| e.to_string())?;
            if bytes.len() > MAX_BODY {
                return Err("播放队列超过 1 MiB".into());
            }
            self.client
                .post(format!("{base}{COMMAND}"))
                .header("Content-Type", "application/json; charset=utf-8")
                .body(bytes)
        } else {
            self.client.get(format!("{base}{STATUS}"))
        };
        let mut response = request
            .send()
            .await
            .map_err(|_| "无法连接设备，请检查地址和网络")?;
        if !response.status().is_success() {
            return Err(format!("设备返回 HTTP {}", response.status()));
        }
        let mut body = vec![];
        while let Some(chunk) = response.chunk().await.map_err(|_| "设备响应中断")? {
            if body.len() + chunk.len() > 2 * MAX_BODY {
                return Err("设备返回的数据过大".into());
            }
            body.extend_from_slice(&chunk);
        }
        let status: EchoConnectStatus =
            serde_json::from_slice(&body).map_err(|_| "设备响应格式错误")?;
        if status.proto != ECHO_CONNECT_PROTO || status.device_id.trim().is_empty() {
            return Err("设备协议不兼容".into());
        }
        if status.device_id == self.id {
            return Err("不能连接本机".into());
        }
        if expected.is_some_and(|id| id != status.device_id) {
            return Err("设备地址已变更，请重新连接".into());
        }
        Ok(status)
    }

    async fn poll_active(&self, generation: u64) {
        let mut tick = interval(Duration::from_millis(1200));
        tick.set_missed_tick_behavior(MissedTickBehavior::Skip);
        loop {
            tokio::select! {
                _ = tick.tick() => {},
                _ = self.poll.notified() => tick.reset(),
            }
            let (peer, revision) = {
                let s = self.lock();
                if s.generation != generation {
                    return;
                }
                if s.ui.is_busy {
                    continue;
                }
                let Some(p) =
                    s.ui.peers
                        .iter()
                        .find(|p| Some(&p.device_id) == s.ui.active_peer_id.as_ref())
                else {
                    continue;
                };
                (p.clone(), s.revision)
            };
            let result = self
                .request(&peer.base_url, Some(&peer.device_id), None)
                .await;
            {
                let mut s = self.lock();
                if s.revision != revision
                    || !s
                        .ui
                        .peers
                        .iter()
                        .any(|p| p.device_id == peer.device_id && p.base_url == peer.base_url)
                {
                    continue;
                }
                match result {
                    Ok(status) => s.remember(peer.host, peer.http_port, peer.is_manual, &status),
                    Err(_) => s.ui.active_peer_status = None,
                }
            }
            self.publish();
        }
    }

    pub async fn operate(&self, op: Operation) -> Result<EchoConnectStatus, String> {
        let mut enabled = self.enabled.subscribe();
        let generation = {
            let mut s = self.lock();
            if !s.ui.enabled {
                return Err("设备互联已关闭".into());
            }
            if s.ui.is_busy {
                return Err("正在操作，请稍后再试".into());
            }
            s.ui.is_busy = true;
            s.ui.status_message = None;
            s.revision += 1;
            s.generation
        };
        self.publish();
        let result = tokio::select! {
            biased;
            _=enabled.changed()=>Err("设备连接已重置".to_string()),
            result=self.perform(op,generation)=>result,
        };
        {
            let mut s = self.lock();
            if s.generation != generation {
                return Err("设备连接已重置".into());
            }
            s.ui.is_busy = false;
            if let Err(err) = &result {
                s.ui.status_message = Some(err.clone());
            }
        }
        self.publish();
        result
    }

    async fn perform(&self, op: Operation, generation: u64) -> Result<EchoConnectStatus, String> {
        let (id, cmd, activate, pull) = match op {
            Operation::Manual(address) => {
                let (host, port) = parse_address(&address).ok_or("请输入有效的设备地址和端口")?;
                let status = self
                    .request(&format!("http://{host}:{port}"), None, None)
                    .await?;
                let mut s = self.lock();
                if s.generation != generation {
                    return Err("设备连接已重置".into());
                }
                s.activate(Some(status.device_id.clone()));
                s.remember(host, port, true, &status);
                s.ui.status_message = Some(format!("已连接 {}", status.device_name));
                return Ok(status);
            }
            Operation::Transfer(id, p) => {
                if p.queue.is_empty() {
                    return Err("当前播放队列为空".into());
                }
                let cmd = EchoConnectCommand {
                    queue: p.queue,
                    start_index: p.current_index,
                    position_ms: Some(p.position_ms),
                    auto_play: p.is_playing,
                    ..EchoConnectCommand::new("handoff")
                };
                (id, Some(cmd), true, false)
            }
            Operation::Pull(id) => (id, None, false, true),
            Operation::Send(id, cmd) => (id, Some(cmd), false, false),
        };
        let peer = self
            .lock()
            .ui
            .peers
            .iter()
            .find(|p| p.device_id == id)
            .cloned()
            .ok_or("设备已离线")?;
        let status = self
            .request(&peer.base_url, Some(&id), cmd.as_ref())
            .await?;
        let paused = if pull {
            if status.queue.is_empty() && status.current_song.is_none() {
                return Err("对方播放队列为空".into());
            }
            Some(
                self.request(
                    &peer.base_url,
                    Some(&id),
                    Some(&EchoConnectCommand::new("pause")),
                )
                .await?,
            )
        } else {
            None
        };
        let mut s = self.lock();
        if s.generation != generation {
            return Err("设备连接已重置".into());
        }
        if pull {
            s.activate(None)
        } else if activate {
            s.activate(Some(id))
        }
        s.remember(
            peer.host,
            peer.http_port,
            peer.is_manual,
            paused.as_ref().unwrap_or(&status),
        );
        s.ui.status_message = Some(if pull {
            "已将播放转移到本机".into()
        } else if activate {
            format!("已将播放转移到 {}", status.device_name)
        } else {
            "已发送控制指令".into()
        });
        Ok(status)
    }

    async fn serve(self: &Arc<Self>, listener: TcpListener, generation: u64) {
        let mut handlers = JoinSet::new();
        loop {
            tokio::select! {
                _ = handlers.join_next(), if !handlers.is_empty() => {},
                accepted = listener.accept(), if handlers.len() < 8 => {
                    let Ok((stream, _)) = accepted else {
                        tokio::time::sleep(Duration::from_millis(100)).await;
                        continue;
                    };
                    let service = self.clone();
                    handlers.spawn(async move {
                        let _ = timeout(TIMEOUT, service.handle(stream, generation)).await;
                    });
                }
            }
        }
    }

    async fn handle(&self, mut stream: TcpStream, generation: u64) -> io::Result<()> {
        let response = match read_request(&mut stream).await {
            Ok((method, path, body)) => self.respond(&method, &path, &body, generation),
            Err(code) => Err(code),
        };
        let (code, body) = match response {
            Ok(body) => (200, body),
            Err(code) => (code, vec![]),
        };
        let reason = match code {
            200 => "OK",
            204 => "No Content",
            400 => "Bad Request",
            404 => "Not Found",
            413 => "Payload Too Large",
            _ => "Internal Server Error",
        };
        let entity = if code == 204 {
            String::new()
        } else {
            format!(
                "Content-Type: application/json; charset=utf-8\r\nContent-Length: {}\r\n",
                body.len()
            )
        };
        let header = format!(
            "HTTP/1.1 {code} {reason}\r\n\
             Access-Control-Allow-Origin: *\r\n\
             Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n\
             Access-Control-Allow-Headers: Content-Type\r\n\
             Cache-Control: no-store\r\n\
             {entity}Connection: close\r\n\r\n"
        );
        stream.write_all(header.as_bytes()).await?;
        stream.write_all(&body).await?;
        stream.shutdown().await
    }

    fn respond(
        &self,
        method: &str,
        path: &str,
        body: &[u8],
        generation: u64,
    ) -> Result<Vec<u8>, u16> {
        if self.lock().generation != generation {
            return Err(404);
        }
        match (method, path) {
            ("OPTIONS", _) => return Err(204),
            ("GET", STATUS) => {}
            ("POST", COMMAND) => {
                let cmd: EchoConnectCommand = serde_json::from_slice(body).map_err(|_| 400u16)?;
                if cmd.proto != ECHO_CONNECT_PROTO
                    || !matches!(
                        cmd.action.as_str(),
                        "toggle_play"
                            | "play"
                            | "pause"
                            | "next"
                            | "previous"
                            | "seek"
                            | "set_volume"
                            | "handoff"
                    )
                {
                    return Err(400);
                }
                if !(self.emit_command)(cmd) {
                    return Err(500);
                }
            }
            _ => return Err(404),
        }
        serde_json::to_vec(&self.status()).map_err(|_| 500)
    }
}

// One bounded, byte-framed HTTP/1.x request per connection, as on Android.
async fn read_request(stream: &mut TcpStream) -> Result<(String, String, Vec<u8>), u16> {
    const BAD: u16 = 400;
    let mut data = Vec::with_capacity(2048);
    let mut block = [0u8; 2048];
    let end = loop {
        let start = data.len().saturating_sub(3);
        let n = stream.read(&mut block).await.map_err(|_| BAD)?;
        if n == 0 {
            return Err(BAD);
        }
        data.extend_from_slice(&block[..n]);
        if let Some(i) = data[start..].windows(4).position(|w| w == b"\r\n\r\n") {
            break start + i + 4;
        }
        if data.len() >= MAX_HEADER {
            return Err(BAD);
        }
    };
    if end > MAX_HEADER {
        return Err(BAD);
    }
    let mut lines = std::str::from_utf8(&data[..end - 4])
        .map_err(|_| BAD)?
        .split("\r\n");
    let mut parts = lines.next().ok_or(BAD)?.split(' ');
    let method = parts.next().ok_or(BAD)?.to_owned();
    let path = parts
        .next()
        .ok_or(BAD)?
        .split('?')
        .next()
        .ok_or(BAD)?
        .to_owned();
    if !matches!(parts.next(), Some("HTTP/1.1" | "HTTP/1.0")) || parts.next().is_some() {
        return Err(BAD);
    }
    let mut length = None;
    for header in lines {
        let (name, value) = header.split_once(':').ok_or(BAD)?;
        let value = value.trim();
        match name.trim().to_ascii_lowercase().as_str() {
            "transfer-encoding" => return Err(BAD),
            "content-length" => {
                if length.is_some()
                    || value.is_empty()
                    || !value.bytes().all(|b| b.is_ascii_digit())
                {
                    return Err(BAD);
                }
                let n = value.parse::<usize>().map_err(|_| 413u16)?;
                if n > MAX_BODY {
                    return Err(413);
                }
                length = Some(n)
            }
            _ => {}
        }
    }
    let mut body = vec![0; length.unwrap_or(0)];
    let buffered = body.len().min(data.len() - end);
    body[..buffered].copy_from_slice(&data[end..end + buffered]);
    stream
        .read_exact(&mut body[buffered..])
        .await
        .map_err(|_| BAD)?;
    Ok((method, path, body))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn android_wire() {
        let value = json!({"proto":"echo-connect-v1","deviceId":"phone","deviceName":"手机","deviceType":"android",
            "httpPort":38922,"isPlaying":true,"nowPlayingTitle":"余响","nowPlayingArtist":"歌手","updatedAtMs":1234567890123i64});
        let b: EchoConnectBeacon = serde_json::from_value(value.clone()).unwrap();
        assert_eq!(serde_json::to_value(b).unwrap(), value);
        let cmd: EchoConnectCommand =
            serde_json::from_value(json!({"proto":"echo-connect-v1","action":"handoff",
            "positionMs":123,"queue":[{"id":"1","title":"歌","durationMs":3000}]}))
            .unwrap();
        assert_eq!(
            serde_json::to_value(cmd).unwrap(),
            json!({"proto":"echo-connect-v1","action":"handoff",
            "positionMs":123,"volume":null,"queue":[{"id":"1","title":"歌","artist":"","album":"","coverUrl":"","durationMs":3000,
            "source":"netease","audioUrl":null,"artists":[],"albumId":"","mvId":""}],"startIndex":0,"autoPlay":true})
        );
    }

    #[test]
    fn manual_addresses() {
        assert_eq!(
            parse_address(" 192.168.1.9 "),
            Some(("192.168.1.9".into(), 38922))
        );
        assert_eq!(
            parse_address("http://phone.local:38930/"),
            Some(("phone.local".into(), 38930))
        );
        assert_eq!(
            parse_address("localhost:80"),
            Some(("localhost".into(), 80))
        );
        for bad in [
            "",
            "https://host",
            "host:",
            "host:0",
            "host:65536",
            "host:abc",
            "host/path",
            "user@host",
            "host?x",
            "host#x",
            "a b",
            "host/../",
        ] {
            assert!(parse_address(bad).is_none(), "{bad}")
        }
    }

    async fn exchange(addr: SocketAddr, request: &str) -> String {
        let mut stream = TcpStream::connect(addr).await.unwrap();
        stream.write_all(request.as_bytes()).await.unwrap();
        let mut response = String::new();
        stream.read_to_string(&mut response).await.unwrap();
        response
    }

    #[tokio::test]
    async fn manual_handoff_and_pull_preserve_playback() {
        let (tx, mut rx) = tokio::sync::mpsc::unbounded_channel();
        let remote =
            EchoConnectService::new("remote".into(), |_| {}, move |cmd| tx.send(cmd).is_ok())
                .unwrap();
        let local = EchoConnectService::new("local".into(), |_| {}, |_| true).unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        remote.lock().ui.local_http_port = addr.port();
        let server = remote.clone();
        let task = tokio::spawn(async move { server.serve(listener, 0).await });

        local
            .operate(Operation::Manual(addr.to_string()))
            .await
            .unwrap();
        assert!(local.state().peers[0].is_manual);
        local.select(None);
        let song = Song {
            id: "9".into(),
            title: "测试".into(),
            source: "netease".into(),
            ..Default::default()
        };
        let snapshot = LocalPlaybackSnapshot {
            is_playing: true,
            current_index: 0,
            position_ms: 4321,
            current_song: Some(song.clone()),
            queue: vec![song],
            ..Default::default()
        };
        local
            .operate(Operation::Transfer("remote".into(), snapshot.clone()))
            .await
            .unwrap();
        let handoff = rx.try_recv().unwrap();
        assert_eq!(handoff.action, "handoff");
        assert_eq!(handoff.position_ms, Some(4321));
        assert!(handoff.auto_play);
        assert_eq!(handoff.queue[0].title, "测试");
        assert_eq!(local.state().active_peer_id.as_deref(), Some("remote"));

        remote.update(snapshot);
        let status = local
            .operate(Operation::Pull("remote".into()))
            .await
            .unwrap();
        assert!(status.is_playing);
        assert_eq!(status.position_ms, 4321);
        assert_eq!(rx.try_recv().unwrap().action, "pause");
        assert!(local.state().active_peer_id.is_none());
        assert!(local.state().active_peer_status.is_none());
        assert!(!local.lock().prune(now_ms() + 20_000));
        local.set_enabled(false);
        assert!(local.state().peers.is_empty());
        assert!(local
            .operate(Operation::Manual(addr.to_string()))
            .await
            .is_err());
        task.abort();
    }

    #[tokio::test]
    async fn loopback_http() {
        let (tx, mut rx) = tokio::sync::mpsc::unbounded_channel();
        let service =
            EchoConnectService::new("desktop-id".into(), |_| {}, move |cmd| tx.send(cmd).is_ok())
                .unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        service.lock().ui.local_http_port = addr.port();
        service.update(LocalPlaybackSnapshot {
            current_song: Some(Song {
                title: "空蝉の余响".into(),
                ..Default::default()
            }),
            ..Default::default()
        });
        let task = tokio::spawn(async move { service.serve(listener, 0).await });
        let get = exchange(addr, &format!("GET {STATUS} HTTP/1.1\r\n\r\n")).await;
        let (head, body) = get.split_once("\r\n\r\n").unwrap();
        assert!(head.starts_with("HTTP/1.1 200 OK"));
        assert!(head.contains(&format!("Content-Length: {}\r\n", body.len())));
        let status: EchoConnectStatus = serde_json::from_str(body).unwrap();
        assert_eq!(status.current_song.unwrap().title, "空蝉の余响");
        assert_eq!(status.device_type, "desktop");
        let post = |body: &str| {
            format!(
                "POST {COMMAND} HTTP/1.1\r\nContent-Length: {}\r\n\r\n{body}",
                body.len()
            )
        };
        let valid =
            post(r#"{"proto":"echo-connect-v1","action":"handoff","queue":[{"title":"手机"}]}"#);
        assert!(exchange(addr, &valid).await.starts_with("HTTP/1.1 200"));
        assert_eq!(rx.try_recv().unwrap().queue[0].title, "手机");
        for invalid in [
            "{",
            r#"{"action":"pause"}"#,
            r#"{"proto":"v2","action":"play"}"#,
        ] {
            assert!(exchange(addr, &post(invalid))
                .await
                .starts_with("HTTP/1.1 400"));
        }
        assert!(rx.try_recv().is_err());
        for (request, code) in [
            ("GET /other HTTP/1.1\r\n\r\n", 404),
            ("POST / HTTP/1.1\r\nContent-Length: 1048577\r\n\r\n", 413),
            (
                "POST / HTTP/1.1\r\nContent-Length: 0\r\nContent-Length: 0\r\n\r\n",
                400,
            ),
            ("POST / HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n", 400),
        ] {
            assert!(exchange(addr, request)
                .await
                .starts_with(&format!("HTTP/1.1 {code}")));
        }
        let options = exchange(addr, "OPTIONS * HTTP/1.1\r\n\r\n").await;
        assert!(options.starts_with("HTTP/1.1 204 No Content"));
        assert!(options.contains("Access-Control-Allow-Origin: *"));
        assert!(options.contains("Access-Control-Allow-Methods: GET, POST, OPTIONS"));
        assert!(options.contains("Access-Control-Allow-Headers: Content-Type"));
        task.abort();
    }
}
