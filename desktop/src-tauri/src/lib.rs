mod echo_connect;
mod models;
mod music_api;
mod storage;

use echo_connect::{EchoConnectService, Operation};
use models::*;
use music_api::MusicApi;
use std::{collections::HashMap, sync::Arc};
use storage::Storage;
use tauri::{
    menu::{Menu, MenuItem},
    tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent},
    Emitter, Manager, State,
};

struct AppState {
    storage: Storage,
    music: MusicApi,
    echo: Arc<EchoConnectService>,
}

#[tauri::command]
fn echo_connect_get_state(state: State<'_, AppState>) -> EchoConnectUiState {
    state.echo.state()
}

#[tauri::command]
fn echo_connect_set_enabled(state: State<'_, AppState>, enabled: bool) -> EchoConnectUiState {
    state.echo.set_enabled(enabled)
}

#[tauri::command]
fn echo_connect_refresh(state: State<'_, AppState>) -> EchoConnectUiState {
    state.echo.refresh()
}

#[tauri::command]
async fn echo_connect_manual_peer(
    state: State<'_, AppState>,
    address: String,
) -> Result<EchoConnectUiState, String> {
    state.echo.operate(Operation::Manual(address)).await?;
    Ok(state.echo.state())
}

#[tauri::command]
fn echo_connect_select_peer(
    state: State<'_, AppState>,
    peer_id: Option<String>,
) -> EchoConnectUiState {
    state.echo.select(peer_id)
}

#[tauri::command]
async fn echo_connect_transfer_to_peer(
    state: State<'_, AppState>,
    peer_id: String,
    snapshot: LocalPlaybackSnapshot,
) -> Result<EchoConnectUiState, String> {
    state
        .echo
        .operate(Operation::Transfer(peer_id, snapshot))
        .await?;
    Ok(state.echo.state())
}

#[tauri::command]
async fn echo_connect_pull_from_peer(
    state: State<'_, AppState>,
    peer_id: String,
) -> Result<EchoConnectStatus, String> {
    state.echo.operate(Operation::Pull(peer_id)).await
}

#[tauri::command]
async fn echo_connect_send_command(
    state: State<'_, AppState>,
    peer_id: String,
    action: String,
    position_ms: Option<i64>,
    volume: Option<f32>,
) -> Result<EchoConnectStatus, String> {
    let command = EchoConnectCommand {
        position_ms,
        volume,
        ..EchoConnectCommand::new(&action)
    };
    state.echo.operate(Operation::Send(peer_id, command)).await
}

#[tauri::command]
fn echo_connect_update_local_state(state: State<'_, AppState>, snapshot: LocalPlaybackSnapshot) {
    state.echo.update(snapshot)
}

#[tauri::command]
async fn load_home_feed(state: State<'_, AppState>) -> Result<HomeFeed, String> {
    Ok(state.music.home().await)
}

#[tauri::command]
async fn search_songs(
    state: State<'_, AppState>,
    query: String,
    category: String,
) -> Result<Vec<Song>, String> {
    state.music.search(&query, &category).await
}

#[tauri::command]
async fn load_playlist_detail(
    state: State<'_, AppState>,
    playlist_id: String,
) -> Result<PlaylistDetailPayload, String> {
    state.music.detail(&playlist_id).await
}

#[tauri::command]
async fn resolve_audio_url(state: State<'_, AppState>, song: Song) -> Result<String, String> {
    state.music.resolve(&song).await
}

#[tauri::command]
async fn fetch_lyrics(state: State<'_, AppState>, song: Song) -> Result<Vec<LyricLine>, String> {
    Ok(state.music.lyrics(&song).await)
}

#[tauri::command]
async fn load_heartbeat_songs(
    state: State<'_, AppState>,
    seed_song: Option<Song>,
) -> Result<Vec<Song>, String> {
    Ok(state.music.heartbeat(seed_song).await)
}

#[tauri::command]
async fn create_netease_qr_key(state: State<'_, AppState>) -> Result<String, String> {
    state.music.qr_key().await
}

#[tauri::command]
async fn poll_netease_qr_status(
    state: State<'_, AppState>,
    unikey: String,
) -> Result<NetEaseQrStatus, String> {
    state.music.qr_status(&unikey).await
}

#[tauri::command]
fn get_platform_accounts(state: State<'_, AppState>) -> HashMap<String, PlatformAccount> {
    state.storage.accounts()
}

#[tauri::command]
async fn login_platform_cookie(
    state: State<'_, AppState>,
    platform: String,
    raw_cookie: String,
    custom_nickname: String,
) -> Result<PlatformAccount, String> {
    state
        .music
        .login(&platform, &raw_cookie, &custom_nickname)
        .await
}

#[tauri::command]
fn logout_platform(state: State<'_, AppState>, platform: String) -> Result<(), String> {
    state.storage.logout(&platform)
}

#[tauri::command]
async fn load_netease_user_playlists(
    state: State<'_, AppState>,
) -> Result<Vec<OnlinePlaylist>, String> {
    state.music.user_playlists().await
}

#[tauri::command]
async fn scan_local_folder(
    state: State<'_, AppState>,
    folder_path: String,
) -> Result<Vec<Song>, String> {
    let storage = state.storage.clone();
    tokio::task::spawn_blocking(move || storage.scan(folder_path))
        .await
        .map_err(|e| e.to_string())?
}

#[tauri::command]
fn get_settings(state: State<'_, AppState>) -> DesktopSettings {
    state.storage.settings()
}

#[tauri::command]
fn set_playback_priority(state: State<'_, AppState>, priority: String) -> Result<(), String> {
    state.storage.set_priority(priority)
}

#[tauri::command]
fn toggle_favorite(state: State<'_, AppState>, song: Song) -> Result<Vec<Song>, String> {
    state.storage.toggle(song)
}

fn show_window(app: &tauri::AppHandle) {
    if let Some(window) = app.get_webview_window("main") {
        let _ = window.show();
        let _ = window.unminimize();
        let _ = window.set_focus();
    }
}

fn install_tray(app: &tauri::App) -> tauri::Result<()> {
    let show = MenuItem::with_id(app, "show", "显示主窗口", true, None::<&str>)?;
    let quit = MenuItem::with_id(app, "quit", "退出", true, None::<&str>)?;
    let menu = Menu::with_items(app, &[&show, &quit])?;
    let mut builder = TrayIconBuilder::new()
        .tooltip("空蝉余响 · Utsusemi Echo")
        .menu(&menu)
        .show_menu_on_left_click(false);
    if let Some(icon) = app.default_window_icon() {
        builder = builder.icon(icon.clone());
    }
    builder
        .on_menu_event(|app, event| match event.id.as_ref() {
            "show" => show_window(app),
            "quit" => app.exit(0),
            _ => {}
        })
        .on_tray_icon_event(|tray, event| {
            if matches!(
                event,
                TrayIconEvent::Click {
                    button: MouseButton::Left,
                    button_state: MouseButtonState::Up,
                    ..
                }
            ) {
                show_window(tray.app_handle());
            }
        })
        .build(app)?;
    Ok(())
}

pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .setup(|app| {
            let storage = Storage::open(app.path().app_data_dir()?)?;
            let music = MusicApi::new(storage.clone())?;
            let state_handle = app.handle().clone();
            let command_handle = app.handle().clone();
            let echo = EchoConnectService::new(
                storage.device_id(),
                move |ui| {
                    let _ = state_handle.emit("echo-connect-state", ui);
                },
                move |command| command_handle.emit("echo-connect-command", command).is_ok(),
            )?;
            app.manage(AppState {
                storage,
                music,
                echo: echo.clone(),
            });
            install_tray(app)?;
            tauri::async_runtime::spawn(echo.run());
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            echo_connect_get_state,
            echo_connect_set_enabled,
            echo_connect_refresh,
            echo_connect_manual_peer,
            echo_connect_select_peer,
            echo_connect_transfer_to_peer,
            echo_connect_pull_from_peer,
            echo_connect_send_command,
            echo_connect_update_local_state,
            load_home_feed,
            search_songs,
            load_playlist_detail,
            resolve_audio_url,
            fetch_lyrics,
            load_heartbeat_songs,
            create_netease_qr_key,
            poll_netease_qr_status,
            get_platform_accounts,
            login_platform_cookie,
            logout_platform,
            load_netease_user_playlists,
            scan_local_folder,
            get_settings,
            set_playback_priority,
            toggle_favorite
        ])
        .run(tauri::generate_context!())
        .expect("启动空蝉余响失败");
}
