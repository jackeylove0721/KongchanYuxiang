use serde::{Deserialize, Serialize};

pub const ECHO_CONNECT_PROTO: &str = "echo-connect-v1";
pub const ECHO_CONNECT_UDP_PORT: u16 = 38921;
pub const ECHO_CONNECT_HTTP_PORT: u16 = 38922;

fn netease() -> String {
    "netease".into()
}
fn android() -> String {
    "android".into()
}
fn default_port() -> u16 {
    ECHO_CONNECT_HTTP_PORT
}
fn full_volume() -> f32 {
    1.0
}
fn order() -> String {
    "ORDER".into()
}
fn no_index() -> i32 {
    -1
}
fn auto_play() -> bool {
    true
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct ArtistRef {
    pub id: String,
    pub name: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Song {
    pub id: String,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub cover_url: String,
    pub duration_ms: i64,
    #[serde(default = "netease")]
    pub source: String,
    pub audio_url: Option<String>,
    pub artists: Vec<ArtistRef>,
    pub album_id: String,
    pub mv_id: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct LyricWord {
    pub start_ms: i64,
    pub duration_ms: i64,
    pub text: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct LyricLine {
    pub time_ms: i64,
    pub text: String,
    pub translation: Option<String>,
    pub romaji: Option<String>,
    pub words: Vec<LyricWord>,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct OnlinePlaylist {
    pub id: String,
    pub name: String,
    pub cover_url: String,
    pub play_count: i64,
    pub track_count: i32,
    pub description: String,
    pub update_frequency: String,
    pub special_type: i32,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct HomeFeed {
    pub daily_picks: Vec<Song>,
    pub featured_playlists: Vec<OnlinePlaylist>,
    pub quick_listen_songs: Vec<Song>,
    pub open_radio_stations: Vec<Song>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlaylistDetailPayload {
    pub playlist: OnlinePlaylist,
    pub songs: Vec<Song>,
}

#[derive(Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct PlatformAccount {
    pub platform: String,
    pub account_id: String,
    pub nickname: String,
    pub avatar_url: String,
    pub cookie: String,
    pub updated_at_ms: i64,
    pub status_note: String,
}

#[derive(Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct NetEaseQrStatus {
    pub code: i32,
    pub message: String,
    pub cookie: String,
    pub nickname: String,
    pub avatar_url: String,
}

#[derive(Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct DesktopSettings {
    pub playback_source_priority: String,
    pub local_folders: Vec<String>,
    pub favorites: Vec<Song>,
}

impl Default for DesktopSettings {
    fn default() -> Self {
        Self {
            playback_source_priority: "OFFICIAL_FIRST".into(),
            local_folders: vec![],
            favorites: vec![],
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EchoConnectBeacon {
    pub proto: String,
    pub device_id: String,
    pub device_name: String,
    #[serde(default = "android")]
    pub device_type: String,
    #[serde(default = "default_port")]
    pub http_port: u16,
    #[serde(default)]
    pub is_playing: bool,
    #[serde(default)]
    pub now_playing_title: String,
    #[serde(default)]
    pub now_playing_artist: String,
    #[serde(default)]
    pub updated_at_ms: i64,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EchoConnectStatus {
    pub proto: String,
    pub device_id: String,
    pub device_name: String,
    #[serde(default = "android")]
    pub device_type: String,
    #[serde(default = "default_port")]
    pub http_port: u16,
    #[serde(default)]
    pub is_playing: bool,
    #[serde(default)]
    pub position_ms: i64,
    #[serde(default)]
    pub duration_ms: i64,
    #[serde(default = "full_volume")]
    pub volume: f32,
    #[serde(default = "order")]
    pub play_mode: String,
    #[serde(default = "no_index")]
    pub current_index: i32,
    #[serde(default)]
    pub current_song: Option<Song>,
    #[serde(default)]
    pub queue: Vec<Song>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EchoConnectCommand {
    pub proto: String,
    pub action: String,
    #[serde(default)]
    pub position_ms: Option<i64>,
    #[serde(default)]
    pub volume: Option<f32>,
    #[serde(default)]
    pub queue: Vec<Song>,
    #[serde(default)]
    pub start_index: i32,
    #[serde(default = "auto_play")]
    pub auto_play: bool,
}

impl EchoConnectCommand {
    pub fn new(action: &str) -> Self {
        Self {
            proto: ECHO_CONNECT_PROTO.into(),
            action: action.into(),
            position_ms: None,
            volume: None,
            queue: vec![],
            start_index: 0,
            auto_play: true,
        }
    }
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EchoConnectPeer {
    pub device_id: String,
    pub device_name: String,
    pub device_type: String,
    pub host: String,
    pub http_port: u16,
    pub is_playing: bool,
    pub now_playing_title: String,
    pub now_playing_artist: String,
    pub last_seen_ms: i64,
    pub is_manual: bool,
    pub base_url: String,
}

#[derive(Clone, Debug, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EchoConnectUiState {
    pub enabled: bool,
    pub local_device_name: String,
    pub local_ip_address: String,
    pub local_http_port: u16,
    pub peers: Vec<EchoConnectPeer>,
    pub active_peer_id: Option<String>,
    pub active_peer_status: Option<EchoConnectStatus>,
    pub is_busy: bool,
    pub status_message: Option<String>,
}

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct LocalPlaybackSnapshot {
    pub is_playing: bool,
    pub position_ms: i64,
    pub duration_ms: i64,
    pub volume: f32,
    pub play_mode: String,
    pub current_index: i32,
    pub current_song: Option<Song>,
    pub queue: Vec<Song>,
}

impl Default for LocalPlaybackSnapshot {
    fn default() -> Self {
        Self {
            is_playing: false,
            position_ms: 0,
            duration_ms: 0,
            volume: full_volume(),
            play_mode: order(),
            current_index: no_index(),
            current_song: None,
            queue: vec![],
        }
    }
}
