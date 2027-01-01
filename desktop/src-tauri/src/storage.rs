use crate::models::{DesktopSettings, PlatformAccount, Song};
use serde::{Deserialize, Serialize};
use std::{
    collections::HashMap,
    fs,
    io::{self, Write},
    path::{Path, PathBuf},
    sync::{Arc, Mutex, MutexGuard},
    time::{SystemTime, UNIX_EPOCH},
};
use uuid::Uuid;
use walkdir::WalkDir;

pub fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as i64
}

#[derive(Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
struct Config {
    device_id: String,
    settings: DesktopSettings,
    accounts: HashMap<String, PlatformAccount>,
}

#[derive(Clone)]
pub struct Storage {
    file: PathBuf,
    config: Arc<Mutex<Config>>,
}

impl Storage {
    pub fn open(dir: PathBuf) -> io::Result<Self> {
        fs::create_dir_all(&dir)?;
        let file = dir.join("config.json");
        let config: Config = match fs::read(&file) {
            Ok(bytes) => serde_json::from_slice(&bytes)
                .map_err(|e| io::Error::new(io::ErrorKind::InvalidData, e))?,
            Err(e) if e.kind() == io::ErrorKind::NotFound => Config::default(),
            Err(e) => return Err(e),
        };
        let store = Self {
            file,
            config: Arc::new(Mutex::new(config)),
        };
        if store.device_id().is_empty() {
            store
                .update(|c| c.device_id = Uuid::new_v4().to_string())
                .map_err(io::Error::other)?;
        }
        Ok(store)
    }

    fn lock(&self) -> MutexGuard<'_, Config> {
        self.config.lock().unwrap_or_else(|e| e.into_inner())
    }

    // Serialize changes and publish only after replacing the complete file.
    fn update<T>(&self, change: impl FnOnce(&mut Config) -> T) -> Result<T, String> {
        let mut guard = self.lock();
        let mut next = guard.clone();
        let result = change(&mut next);
        let tmp = self.file.with_extension(format!("{}.tmp", Uuid::new_v4()));
        let mut file = fs::File::create_new(&tmp).map_err(|e| e.to_string())?;
        let write = (|| -> io::Result<()> {
            file.write_all(&serde_json::to_vec_pretty(&next)?)?;
            file.sync_all()?;
            drop(file);
            fs::rename(&tmp, &self.file)
        })();
        if let Err(e) = write {
            let _ = fs::remove_file(&tmp);
            return Err(e.to_string());
        }
        *guard = next;
        Ok(result)
    }

    pub fn device_id(&self) -> String {
        self.lock().device_id.clone()
    }
    pub fn settings(&self) -> DesktopSettings {
        self.lock().settings.clone()
    }
    pub fn priority(&self) -> String {
        self.lock().settings.playback_source_priority.clone()
    }
    pub fn accounts(&self) -> HashMap<String, PlatformAccount> {
        self.lock().accounts.clone()
    }
    pub fn account(&self, platform: &str) -> Option<PlatformAccount> {
        self.lock().accounts.get(platform).cloned()
    }
    pub fn save_account(&self, account: PlatformAccount) -> Result<(), String> {
        self.update(|c| {
            c.accounts.insert(account.platform.clone(), account);
        })
    }
    pub fn logout(&self, platform: &str) -> Result<(), String> {
        self.update(|c| {
            c.accounts.remove(&platform.trim().to_ascii_uppercase());
        })
    }
    pub fn set_priority(&self, priority: String) -> Result<(), String> {
        match priority.as_str() {
            "OFFICIAL_FIRST" | "CUSTOM_FIRST" | "OFFICIAL_ONLY" => {
                self.update(|c| c.settings.playback_source_priority = priority)
            }
            _ => Err("未知播放源优先级".into()),
        }
    }
    pub fn toggle(&self, song: Song) -> Result<Vec<Song>, String> {
        self.update(|c| {
            let favorites = &mut c.settings.favorites;
            if let Some(i) = favorites
                .iter()
                .position(|s| s.id == song.id && s.source == song.source)
            {
                favorites.remove(i);
            } else {
                favorites.insert(0, song);
            }
            favorites.clone()
        })
    }

    pub fn scan(&self, folder: String) -> Result<Vec<Song>, String> {
        let root = Path::new(&folder);
        if !root.is_dir() {
            return Err("请选择有效的音乐文件夹".into());
        }
        fs::read_dir(root).map_err(|e| e.to_string())?;
        let mut songs = vec![];
        for item in WalkDir::new(root).sort_by_file_name() {
            match item {
                Ok(entry) if entry.file_type().is_file() => {
                    if let Some(song) = local_song(entry.path()) {
                        songs.push(song)
                    }
                }
                Err(e) if e.depth() == 0 => return Err(e.to_string()),
                _ => {}
            }
        }
        self.update(|c| {
            if !c.settings.local_folders.contains(&folder) {
                c.settings.local_folders.push(folder)
            }
        })?;
        Ok(songs)
    }
}

fn local_song(path: &Path) -> Option<Song> {
    match path.extension()?.to_str()?.to_ascii_lowercase().as_str() {
        "mp3" | "flac" | "m4a" | "ogg" | "wav" => {}
        _ => return None,
    }
    let stem = path.file_stem()?.to_string_lossy();
    let (artist, title) = stem
        .split_once(" - ")
        .filter(|(a, t)| !a.trim().is_empty() && !t.trim().is_empty())
        .unwrap_or(("", &stem));
    let file = path.to_str()?.to_owned();
    Some(Song {
        id: file.clone(),
        title: title.trim().into(),
        artist: artist.trim().into(),
        album: "本地音乐".into(),
        source: "local".into(),
        audio_url: Some(file),
        ..Song::default()
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn filename_and_extension() {
        let song = local_song(Path::new("歌手 - 曲名 - Live.FLAC")).unwrap();
        assert_eq!(song.artist, "歌手");
        assert_eq!(song.title, "曲名 - Live");
        assert!(local_song(Path::new("cover.jpg")).is_none());
    }

    #[test]
    fn config_round_trip() {
        let dir = std::env::temp_dir().join(Uuid::new_v4().to_string());
        let storage = Storage::open(dir.clone()).unwrap();
        let song = local_song(Path::new("曲名.mp3")).unwrap();
        storage.toggle(song.clone()).unwrap();
        let reopened = Storage::open(dir.clone()).unwrap();
        assert_eq!(storage.device_id(), reopened.device_id());
        assert_eq!(reopened.settings().favorites.len(), 1);
        assert!(reopened.toggle(song).unwrap().is_empty());
        fs::remove_file(dir.join("config.json")).unwrap();
        fs::remove_dir(dir).unwrap();
    }
}
