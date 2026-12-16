//! The OneV core engine.
//!
//! A single `Engine` owns all business state and is driven by JSON commands from
//! the Kotlin platform layer. Every mutation produces an immutable snapshot that
//! the UI renders; persistence is a separate, smaller JSON document.

use crate::config::{Config, Edge, LaunchMode, SCHEMA_VERSION};
use crate::launcher::{Launcher, LauncherPrefs, LauncherSnapshot};
use crate::sidebar::{SidebarEvent, SidebarMachine, SidebarPhase};
use crate::windows::{Display, Rect, WindowManager, WindowsSnapshot};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::BTreeMap;

#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SidebarSnapshot {
    pub phase: SidebarPhase,
    pub progress: f32,
    pub drawer_open: bool,
    /// Edge-handle window rectangle in physical pixels (including the touch area).
    pub handle: Rect,
    /// Expanded application browser width in physical pixels for the current display.
    pub drawer_width_px: i32,
    /// Compact vertical dock width in physical pixels for the current display.
    pub dock_width_px: i32,
}

/// One-shot launch plan produced by `selectApp`. The Android platform layer
/// executes it with PackageManager / ActivityOptions; all decision-making
/// (which app, whether to prefer freeform, initial bounds) lives here.
#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LaunchPlan {
    pub package: String,
    /// User preference; the platform layer verifies capability before using it.
    pub mode: LaunchMode,
    /// Initial window bounds in screen pixels, clamped to the display work area.
    pub bounds: Rect,
    /// Usable display area (screen minus system-bar insets) for bounds validation.
    pub work_area: Rect,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Snapshot {
    pub version: u32,
    pub engine_version: &'static str,
    pub config: Config,
    pub sidebar: SidebarSnapshot,
    pub launcher: LauncherSnapshot,
    pub windows: WindowsSnapshot,
    /// Present only in the snapshot returned by a successful `selectApp`;
    /// cleared by the next command.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub launch: Option<LaunchPlan>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<String>,
}

impl Snapshot {
    pub fn to_json(&self) -> String {
        serde_json::to_string(self).unwrap_or_else(|_| "{\"error\":\"snapshot serialization failed\"}".to_string())
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
struct PersistedState {
    version: u32,
    config: Config,
    launcher: LauncherPrefs,
}

impl Default for PersistedState {
    fn default() -> Self {
        Self { version: SCHEMA_VERSION, config: Config::default(), launcher: LauncherPrefs::default() }
    }
}

pub struct Engine {
    config: Config,
    sidebar: SidebarMachine,
    launcher: Launcher,
    windows: WindowManager,
    pending_launch: Option<LaunchPlan>,
}

impl Default for Engine {
    fn default() -> Self {
        Self::new()
    }
}

impl Engine {
    pub fn new() -> Self {
        Self {
            config: Config::default(),
            sidebar: SidebarMachine::new(),
            launcher: Launcher::new(LauncherPrefs::default()),
            windows: WindowManager::new(),
            pending_launch: None,
        }
    }

    /// Restore persisted state (config, favorites, custom order, usage counters).
    /// Invalid or partial documents fall back to defaults field by field.
    pub fn from_persisted(json: &str) -> Self {
        let state: PersistedState = if json.trim().is_empty() {
            PersistedState::default()
        } else {
            serde_json::from_str(json).unwrap_or_default()
        };
        let mut config = state.config;
        config.sanitize();
        Self {
            config,
            sidebar: SidebarMachine::new(),
            launcher: Launcher::new(state.launcher),
            windows: WindowManager::new(),
            pending_launch: None,
        }
    }

    /// The subset of state that must survive process death.
    pub fn persist_json(&self) -> String {
        let state = PersistedState { version: SCHEMA_VERSION, config: self.config.clone(), launcher: self.launcher.prefs().clone() };
        serde_json::to_string(&state).unwrap_or_default()
    }

    pub fn config(&self) -> &Config {
        &self.config
    }

    pub fn sidebar_state(&self) -> (SidebarPhase, f32) {
        (self.sidebar.phase(), self.sidebar.progress())
    }

    fn drawer_width_px(&self) -> i32 {
        let display = self.windows.display();
        let available = display.width.max(1);
        let min_w = display.dp(280.0).min(available);
        let max_w = display.dp(480.0).min(available).max(min_w);
        let raw = (available as f32 * self.config.drawer_width_fraction).round() as i32;
        raw.clamp(min_w, max_w)
    }

    /// Initial bounds requested for a freeform launch: centered in the work area
    /// and sized as fractions of it.
    fn freeform_bounds(&self) -> Rect {
        let display = self.windows.display();
        let wa = self.windows.work_area();
        let min_w = display.dp(220.0).min(wa.w).max(1);
        let min_h = display.dp(220.0).min(wa.h).max(1);
        let w = ((wa.w as f32 * self.config.freeform_width_fraction).round() as i32).clamp(min_w, wa.w);
        let h = ((wa.h as f32 * self.config.freeform_height_fraction).round() as i32).clamp(min_h, wa.h);
        Rect { x: wa.x + (wa.w - w) / 2, y: wa.y + (wa.h - h) / 2, w, h }
    }

    fn dock_width_px(&self) -> i32 {
        let display = self.windows.display();
        let available = display.width.max(1);
        display.dp(self.config.dock_width_dp).clamp(1, available)
    }

    fn handle_rect(&self) -> Rect {
        let display = self.windows.display();
        let wa = self.windows.work_area();
        let w = display.dp(self.config.handle_width_dp).clamp(1, wa.w);
        let h = display.dp(self.config.handle_height_dp).clamp(1, wa.h);
        let base_x = match self.config.edge {
            Edge::Left => wa.x,
            Edge::Right => wa.x + wa.w - w,
        };
        let free = (wa.h - h).max(0) as f32;
        let y = wa.y + (free * self.config.handle_position).round() as i32;
        let mut x = base_x;
        // While dragging, the handle follows the finger a fraction of the way.
        if self.sidebar.phase() == SidebarPhase::Dragging {
            let travel = (self.drawer_width_px() as f32 * 0.35 * self.sidebar.progress()).round() as i32;
            x = match self.config.edge {
                Edge::Left => (base_x + travel).min(wa.x + wa.w - w),
                Edge::Right => (base_x - travel).max(wa.x),
            };
        }
        Rect { x, y: y.clamp(wa.y, wa.y + wa.h - h), w, h }
    }

    pub fn snapshot(&self) -> Snapshot {
        self.snapshot_with_error(None)
    }

    #[cfg(test)]
    fn dispatch_for_test(&mut self, command: &Value) -> Snapshot {
        let error = self.execute(command).err();
        self.snapshot_with_error(error)
    }

    pub fn snapshot_with_error(&self, error: Option<String>) -> Snapshot {
        Snapshot {
            version: SCHEMA_VERSION,
            engine_version: env!("CARGO_PKG_VERSION"),
            config: self.config.clone(),
            sidebar: SidebarSnapshot {
                phase: self.sidebar.phase(),
                progress: self.sidebar.progress(),
                drawer_open: self.sidebar.is_open(),
                handle: self.handle_rect(),
                drawer_width_px: self.drawer_width_px(),
                dock_width_px: self.dock_width_px(),
            },
            launcher: self.launcher.snapshot(&self.windows.panel_ids()),
            windows: self.windows.snapshot(),
            launch: self.pending_launch.clone(),
            error,
        }
    }

    /// Execute a JSON command. Errors are returned to the caller and leave the
    /// engine in its previous state for that command.
    pub fn execute(&mut self, command: &Value) -> Result<(), String> {
        // Launch plans are one-shot: any command (including `selectApp` itself)
        // starts by clearing the previous plan.
        self.pending_launch = None;
        let op = command.get("op").and_then(Value::as_str).ok_or_else(|| "missing 'op'".to_string())?;
        match op {
            "snapshot" => Ok(()),
            "setDisplay" => {
                let display: Display = serde_json::from_value(
                    command.get("display").cloned().ok_or_else(|| "missing 'display'".to_string())?,
                )
                .map_err(|e| format!("invalid display: {e}"))?;
                self.windows.set_display(display);
                Ok(())
            }
            "setConfig" => {
                let patch = command.get("patch").ok_or_else(|| "missing 'patch'".to_string())?;
                self.config.apply_patch(patch)
            }
            "setCatalog" => {
                let apps = command.get("apps").and_then(Value::as_array).ok_or_else(|| "missing 'apps'".to_string())?;
                let mut catalog = Vec::with_capacity(apps.len());
                for app in apps {
                    let package = app.get("package").and_then(Value::as_str).ok_or_else(|| "app entry needs 'package'".to_string())?;
                    let label = app.get("label").and_then(Value::as_str).unwrap_or("");
                    catalog.push((package.to_string(), label.to_string()));
                }
                self.launcher.set_catalog(catalog);
                Ok(())
            }
            "setQuery" => {
                self.launcher.set_query(require_str(command, "query")?.to_string());
                Ok(())
            }
            "setInstalledQuery" => {
                self.launcher.set_installed_query(require_str(command, "installedQuery")?.to_string());
                Ok(())
            }
            "setPanelQuery" => {
                let panel_id = require_i64(command, "panelId")?;
                let panel_id = u32::try_from(panel_id).map_err(|_| format!("invalid panel id: {panel_id}"))?;
                if !self.windows.panel_ids().contains(&panel_id) {
                    return Err(format!("unknown panel id: {panel_id}"));
                }
                self.launcher.set_panel_query(panel_id, require_str(command, "query")?.to_string());
                Ok(())
            }
            "selectApp" => {
                let package = require_str(command, "package")?;
                let now_ms = command.get("nowMs").and_then(Value::as_i64).unwrap_or(0);
                self.launcher.select_app(package, now_ms)?;
                let work = self.windows.work_area();
                self.pending_launch = Some(LaunchPlan {
                    package: package.to_string(),
                    mode: self.config.launch_mode,
                    bounds: self.freeform_bounds(),
                    work_area: Rect { x: work.x, y: work.y, w: work.w, h: work.h },
                });
                Ok(())
            }
            "toggleFavorite" => self.launcher.toggle_favorite(require_str(command, "package")?),
            "moveFavorite" => {
                let delta = require_i64(command, "delta")?;
                self.launcher.move_favorite(require_str(command, "package")?, clamp_i32(delta))
            }
            "moveApp" => {
                let delta = require_i64(command, "delta")?;
                self.launcher.move_app(require_str(command, "package")?, clamp_i32(delta))
            }
            "resetOrder" => {
                self.launcher.reset_order();
                Ok(())
            }
            "clearRecents" => {
                self.launcher.clear_recents();
                Ok(())
            }
            "clearQuery" => {
                self.launcher.clear_query();
                Ok(())
            }
            "sidebar" => {
                let event = command.get("event").ok_or_else(|| "missing 'event'".to_string())?;
                let kind = require_str(event, "type")?;
                let progress = event.get("progress").and_then(Value::as_f64).unwrap_or(0.0) as f32;
                let velocity = event.get("velocity").and_then(Value::as_f64).unwrap_or(0.0) as f32;
                let parsed = match kind {
                    "dragStart" => SidebarEvent::DragStart,
                    "dragUpdate" => SidebarEvent::DragUpdate { progress },
                    "dragEnd" => SidebarEvent::DragEnd { progress, velocity },
                    "cancel" => SidebarEvent::Cancel,
                    "open" => SidebarEvent::Open,
                    "close" => SidebarEvent::Close,
                    other => return Err(format!("unknown sidebar event: {other}")),
                };
                self.sidebar.handle(parsed);
                Ok(())
            }
            "panel" => {
                let result = self.execute_panel(command);
                // Closing a panel drops its transient search query.
                self.launcher.retain_panel_queries(&self.windows.panel_ids());
                result
            }
            other => Err(format!("unknown op: {other}")),
        }
    }

    fn execute_panel(&mut self, command: &Value) -> Result<(), String> {
        let action = require_str(command, "action")?;
        let id = || -> Result<u32, String> {
            let raw = require_i64(command, "id")?;
            u32::try_from(raw).map_err(|_| format!("invalid panel id: {raw}"))
        };
        match action {
            "open" => {
                self.windows.open_panel()?;
                Ok(())
            }
            "move" => {
                let dx = clamp_i32(command.get("dx").and_then(Value::as_i64).unwrap_or(0));
                let dy = clamp_i32(command.get("dy").and_then(Value::as_i64).unwrap_or(0));
                self.windows.move_panel(id()?, dx, dy)
            }
            "endMove" => self.windows.end_move(id()?),
            "resize" => {
                let dw = clamp_i32(command.get("dw").and_then(Value::as_i64).unwrap_or(0));
                let dh = clamp_i32(command.get("dh").and_then(Value::as_i64).unwrap_or(0));
                self.windows.resize_panel(id()?, dw, dh)
            }
            "minimize" => self.windows.minimize_panel(id()?),
            "restore" => self.windows.restore_panel(id()?),
            "close" => self.windows.close_panel(id()?),
            "closeAll" => {
                self.windows.close_all();
                Ok(())
            }
            other => Err(format!("unknown panel action: {other}")),
        }
    }
}

/// Present installed apps to the engine. `apps` is an iterator of (package, label).
pub fn catalog_json(apps: impl IntoIterator<Item = (String, String)>) -> Value {
    let entries: Vec<Value> = apps
        .into_iter()
        .map(|(package, label)| {
            let mut map = BTreeMap::new();
            map.insert("package", Value::String(package));
            map.insert("label", Value::String(label));
            serde_json::to_value(map).unwrap_or(Value::Null)
        })
        .collect();
    let mut command = serde_json::Map::new();
    command.insert("op".to_string(), Value::String("setCatalog".to_string()));
    command.insert("apps".to_string(), Value::Array(entries));
    Value::Object(command)
}

fn require_str<'a>(value: &'a Value, key: &str) -> Result<&'a str, String> {
    value.get(key).and_then(Value::as_str).ok_or_else(|| format!("missing or invalid '{key}'"))
}

fn require_i64(value: &Value, key: &str) -> Result<i64, String> {
    value.get(key).and_then(Value::as_i64).ok_or_else(|| format!("missing or invalid '{key}'"))
}

fn clamp_i32(value: i64) -> i32 {
    value.clamp(i32::MIN as i64, i32::MAX as i64) as i32
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn phone_display() -> Value {
        json!({"width": 1080, "height": 2400, "insetLeft": 0, "insetTop": 84, "insetRight": 0, "insetBottom": 120, "density": 3.0})
    }

    fn engine_with_catalog() -> Engine {
        let mut engine = Engine::new();
        engine.execute(&json!({"op": "setDisplay", "display": phone_display()})).unwrap();
        engine.execute(&catalog_json([
            ("com.example.notes".to_string(), "Notes".to_string()),
            ("com.example.clock".to_string(), "Clock".to_string()),
            ("com.example.calc".to_string(), "Calculator".to_string()),
        ]))
        .unwrap();
        engine
    }

    #[test]
    fn fresh_engine_snapshot_has_expected_shape() {
        let snap = engine_with_catalog().snapshot();
        assert_eq!(snap.version, SCHEMA_VERSION);
        assert_eq!(snap.engine_version, env!("CARGO_PKG_VERSION"));
        assert_eq!(snap.config.theme, crate::config::ThemeMode::Dark);
        assert_eq!(snap.sidebar.phase, SidebarPhase::Idle);
        assert!(!snap.sidebar.drawer_open);
        assert_eq!(snap.launcher.catalog_size, 3);
        assert!(snap.windows.panels.is_empty());
        assert!(snap.error.is_none());
    }

    #[test]
    fn snapshot_json_uses_camel_case_and_omits_null_error() {
        let json = engine_with_catalog().snapshot().to_json();
        assert!(json.contains("\"drawerOpen\":false"));
        assert!(json.contains("\"drawerWidthPx\":"));
        assert!(json.contains("\"engineVersion\":\"0.1.0\""));
        assert!(!json.contains("\"error\""));
    }

    #[test]
    fn config_patch_updates_snapshot_and_survives_persistence() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "setConfig", "patch": {"theme": "light", "edge": "right", "handlePosition": 2.0}})).unwrap();
        let snap = engine.snapshot();
        assert_eq!(snap.config.theme, crate::config::ThemeMode::Light);
        assert_eq!(snap.config.edge, Edge::Right);
        assert_eq!(snap.config.handle_position, 1.0);

        let restored = Engine::from_persisted(&engine.persist_json());
        let snap = restored.snapshot();
        assert_eq!(snap.config.theme, crate::config::ThemeMode::Light);
        assert_eq!(snap.config.edge, Edge::Right);
        assert_eq!(snap.config.handle_position, 1.0);
    }

    #[test]
    fn invalid_command_reports_error_and_keeps_state() {
        let mut engine = engine_with_catalog();
        assert!(engine.execute(&json!({"op": "nope"})).is_err());
        assert!(engine.execute(&json!({"op": "setConfig", "patch": {"handleOpacity": []}})).is_err());
        assert!(engine.execute(&json!({"op": "setQuery"})).is_err());
        assert!(engine.execute(&json!({"op": "sidebar", "event": {"type": "explode"}})).is_err());
        assert_eq!(engine.snapshot().config, Config::default());
        let with_error = engine.snapshot_with_error(Some("boom".into()));
        assert!(with_error.to_json().contains("\"error\":\"boom\""));
    }

    #[test]
    fn handle_geometry_respects_edge_position_and_insets() {
        let mut engine = engine_with_catalog();
        // Default: left edge, vertical center, 5dp x 96dp at density 3.
        let snap = engine.snapshot();
        // Work height = 2400 - 84 - 120 = 2196; handle height = 96dp * 3 = 288.
        assert_eq!(snap.sidebar.handle, Rect { x: 0, y: 84 + ((2196 - 288) as f32 * 0.5).round() as i32, w: 15, h: 288 });
        // Compact dock default is 80dp wide -> 240px at density 3.
        assert_eq!(snap.sidebar.dock_width_px, 240);

        engine.execute(&json!({"op": "setConfig", "patch": {"edge": "right", "handlePosition": 0.0, "handleWidthDp": 6.0, "handleHeightDp": 80.0}})).unwrap();
        let snap = engine.snapshot();
        assert_eq!(snap.sidebar.handle.x, 1080 - 18);
        assert_eq!(snap.sidebar.handle.y, 84);
        assert_eq!((snap.sidebar.handle.w, snap.sidebar.handle.h), (18, 240));

        engine.execute(&json!({"op": "setConfig", "patch": {"handlePosition": 1.0}})).unwrap();
        let handle = engine.snapshot().sidebar.handle;
        assert_eq!(handle.y + handle.h, 2400 - 120);
    }

    #[test]
    fn drawer_width_is_clamped_and_responds_to_display() {
        let mut engine = engine_with_catalog();
        // 0.84 * 1080 = 907 px, clamped to 480dp * 3 = 1440 -> 907.
        assert_eq!(engine.snapshot().sidebar.drawer_width_px, 907);
        engine.execute(&json!({"op": "setConfig", "patch": {"drawerWidthFraction": 0.94}})).unwrap();
        assert_eq!(engine.snapshot().sidebar.drawer_width_px, 1015);
        // A very wide tablet screen caps the drawer at 480dp.
        engine.execute(&json!({"op": "setDisplay", "display": {"width": 3200, "height": 2000, "density": 2.0}})).unwrap();
        assert_eq!(engine.snapshot().sidebar.drawer_width_px, 960);
        assert_eq!(engine.snapshot().sidebar.dock_width_px, 160);
    }

    #[test]
    fn dock_width_and_language_persist() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "setConfig", "patch": {"dockWidthDp": 84.0, "language": "en"}})).unwrap();
        let snap = engine.snapshot();
        assert_eq!(snap.sidebar.dock_width_px, 252);
        assert_eq!(snap.config.language, crate::config::Language::En);
        let restored = Engine::from_persisted(&engine.persist_json());
        assert_eq!(restored.snapshot().config.language, crate::config::Language::En);
        assert_eq!(restored.snapshot().config.dock_width_dp, 84.0);
    }

    #[test]
    fn sidebar_drag_opens_drawer_and_close_resets() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "sidebar", "event": {"type": "dragStart"}})).unwrap();
        engine.execute(&json!({"op": "sidebar", "event": {"type": "dragUpdate", "progress": 0.5}})).unwrap();
        let snap = engine.snapshot();
        assert_eq!(snap.sidebar.phase, SidebarPhase::Dragging);
        assert!(!snap.sidebar.drawer_open);
        // The handle follows the finger while dragging.
        assert!(snap.sidebar.handle.x > 0);
        assert!(snap.sidebar.handle.x <= engine.drawer_width_px());

        engine.execute(&json!({"op": "sidebar", "event": {"type": "dragEnd", "progress": 0.5, "velocity": 0.2}})).unwrap();
        let snap = engine.snapshot();
        assert!(snap.sidebar.drawer_open);
        assert_eq!(snap.sidebar.phase, SidebarPhase::Open);
        assert_eq!(snap.sidebar.handle.x, 0);

        engine.execute(&json!({"op": "sidebar", "event": {"type": "close"}})).unwrap();
        assert!(!engine.snapshot().sidebar.drawer_open);
    }

    #[test]
    fn sidebar_drag_cancelled_returns_handle_to_original_position() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "sidebar", "event": {"type": "dragStart"}})).unwrap();
        engine.execute(&json!({"op": "sidebar", "event": {"type": "dragUpdate", "progress": 1.0}})).unwrap();
        engine.execute(&json!({"op": "sidebar", "event": {"type": "dragEnd", "progress": 0.2, "velocity": 0.0}})).unwrap();
        let snap = engine.snapshot();
        assert_eq!(snap.sidebar.phase, SidebarPhase::Idle);
        assert_eq!(snap.sidebar.handle.x, 0);
        assert_eq!(snap.sidebar.handle.w, 15);
    }

    #[test]
    fn query_commands_drive_launcher_sections() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "setQuery", "query": "cl"})).unwrap();
        let snap = engine.snapshot();
        assert!(snap.launcher.is_searching);
        assert_eq!(snap.launcher.sections[0].id, "results");
        assert_eq!(snap.launcher.sections[0].items, vec!["com.example.clock".to_string()]);
        engine.execute(&json!({"op": "setInstalledQuery", "installedQuery": "note"})).unwrap();
        let snap = engine.snapshot();
        assert_eq!(snap.launcher.installed_items, vec!["com.example.notes".to_string()]);
        engine.execute(&json!({"op": "setQuery", "query": ""})).unwrap();
        let snap = engine.snapshot();
        assert!(!snap.launcher.is_searching);
        assert_eq!(snap.launcher.sections.len(), 3);
    }

    #[test]
    fn favorites_order_and_usage_persist_across_restart() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "toggleFavorite", "package": "com.example.notes"})).unwrap();
        engine.execute(&json!({"op": "toggleFavorite", "package": "com.example.calc"})).unwrap();
        engine.execute(&json!({"op": "moveFavorite", "package": "com.example.calc", "delta": -1})).unwrap();
        engine.execute(&json!({"op": "moveApp", "package": "com.example.clock", "delta": -1})).unwrap();
        engine.execute(&json!({"op": "selectApp", "package": "com.example.notes", "nowMs": 12345})).unwrap();
        engine.execute(&json!({"op": "selectApp", "package": "com.example.clock", "nowMs": 12345})).unwrap();

        let mut restored = Engine::from_persisted(&engine.persist_json());
        restored.execute(&json!({"op": "setDisplay", "display": phone_display()})).unwrap();
        restored
            .execute(&catalog_json([
                ("com.example.notes".to_string(), "Notes".to_string()),
                ("com.example.clock".to_string(), "Clock".to_string()),
                ("com.example.calc".to_string(), "Calculator".to_string()),
            ]))
            .unwrap();
        let snap = restored.snapshot();
        assert_eq!(snap.launcher.favorites, vec!["com.example.calc".to_string(), "com.example.notes".to_string()]);
        assert_eq!(snap.launcher.installed_order, vec!["com.example.clock".to_string(), "com.example.calc".to_string(), "com.example.notes".to_string()]);
        // Pinned apps are not repeated in the "recent" section.
        let recent = snap.launcher.sections.iter().find(|s| s.id == "recent").unwrap();
        assert_eq!(recent.items, vec!["com.example.clock".to_string()]);
        // Transient state is not restored.
        assert!(!snap.sidebar.drawer_open);
        assert!(snap.windows.panels.is_empty());
    }

    #[test]
    fn corrupt_persisted_state_falls_back_to_defaults() {
        let engine = Engine::from_persisted("{not json");
        assert_eq!(engine.snapshot().config, Config::default());
        assert!(engine.snapshot().launcher.favorites.is_empty());

        let engine = Engine::from_persisted("{\"config\":{\"theme\":\"light\"}}");
        assert_eq!(engine.snapshot().config.theme, crate::config::ThemeMode::Light);
        assert_eq!(engine.snapshot().config.launch_mode, LaunchMode::Automatic);
    }

    #[test]
    fn panel_commands_are_forwarded_to_window_manager() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "panel", "action": "open"})).unwrap();
        engine.execute(&json!({"op": "panel", "action": "open"})).unwrap();
        let snap = engine.snapshot();
        assert_eq!(snap.windows.panels.len(), 2);

        let id = snap.windows.panels[0].id;
        let before = snap.windows.panels[0].bounds;
        engine.execute(&json!({"op": "panel", "action": "move", "id": id, "dx": 15, "dy": 25})).unwrap();
        let after = engine.snapshot().windows.panels[0].bounds;
        assert!(after.x != before.x || after.x == 0);
        assert_eq!((after.w, after.h), (before.w, before.h));

        engine.execute(&json!({"op": "panel", "action": "minimize", "id": id})).unwrap();
        assert!(engine.snapshot().windows.panels[0].minimized);
        assert!(engine.execute(&json!({"op": "panel", "action": "resize", "id": id, "dw": 10, "dh": 10})).is_err());
        engine.execute(&json!({"op": "panel", "action": "restore", "id": id})).unwrap();
        assert!(!engine.snapshot().windows.panels[0].minimized);
        engine.execute(&json!({"op": "panel", "action": "resize", "id": id, "dw": -50, "dh": -50})).unwrap();
        engine.execute(&json!({"op": "panel", "action": "close", "id": id})).unwrap();
        assert_eq!(engine.snapshot().windows.panels.len(), 1);
        assert!(engine.execute(&json!({"op": "panel", "action": "close", "id": 999})).is_err());
        assert!(engine.execute(&json!({"op": "panel", "action": "move"})).is_err());
        engine.execute(&json!({"op": "panel", "action": "closeAll"})).unwrap();
        assert!(engine.snapshot().windows.panels.is_empty());
    }

    #[test]
    fn panel_limit_error_is_surfaced() {
        let mut engine = engine_with_catalog();
        for _ in 0..crate::windows::MAX_PANELS {
            engine.execute(&json!({"op": "panel", "action": "open"})).unwrap();
        }
        let err = engine.execute(&json!({"op": "panel", "action": "open"})).unwrap_err();
        assert!(err.contains("limit"));
    }

    #[test]
    fn select_app_emits_one_shot_launch_plan_and_rejects_unknown_packages() {
        let mut engine = engine_with_catalog();
        let snap = engine.dispatch_for_test(&json!({"op": "selectApp", "package": "com.example.clock", "nowMs": 42}));
        let plan = snap.launch.clone().expect("launch plan");
        assert_eq!(plan.package, "com.example.clock");
        assert_eq!(plan.mode, LaunchMode::Automatic);
        let b = plan.bounds;
        // Work area: 1080 x (2400 - 84 - 120).
        assert!(b.x >= 0 && b.x + b.w <= 1080);
        assert!(b.y >= 84 && b.y + b.h <= 2280);
        assert_eq!(b.w, (1080.0 * 0.62f32).round() as i32);
        assert_eq!(b.h, ((2400 - 84 - 120) as f32 * 0.5).round() as i32);
        // JSON exposes camelCase key and omits it when absent.
        assert!(snap.to_json().contains("\"mode\":\"automatic\""));
        assert_eq!(plan.work_area, Rect { x: 0, y: 84, w: 1080, h: 2196 });
        let after = engine.dispatch_for_test(&json!({"op": "snapshot"}));
        assert!(after.launch.is_none());
        assert!(!after.to_json().contains("\"launch\""));
        assert!(engine.execute(&json!({"op": "selectApp", "package": "com.missing.app", "nowMs": 1})).is_err());
        assert!(engine.snapshot().launch.is_none());
    }

    #[test]
    fn launch_mode_preference_is_persisted_and_carried_in_the_plan() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "setConfig", "patch": {"launchMode": "split"}})).unwrap();
        assert_eq!(engine.snapshot().config.launch_mode, LaunchMode::Split);

        let plan = engine
            .dispatch_for_test(&json!({"op": "selectApp", "package": "com.example.clock", "nowMs": 1}))
            .launch
            .expect("launch plan");
        assert_eq!(plan.mode, LaunchMode::Split);

        let restored = Engine::from_persisted(&engine.persist_json());
        assert_eq!(restored.snapshot().config.launch_mode, LaunchMode::Split);
    }

    #[test]
    fn panel_queries_are_per_panel_and_cleared_on_close() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "panel", "action": "open"})).unwrap();
        engine.execute(&json!({"op": "panel", "action": "open"})).unwrap();
        let panels = engine.snapshot().windows.panels;
        let first = panels[0].id;
        let second = panels[1].id;

        engine.execute(&json!({"op": "setPanelQuery", "panelId": first, "query": "cal"})).unwrap();
        engine.execute(&json!({"op": "setPanelQuery", "panelId": second, "query": "clo"})).unwrap();
        engine.execute(&json!({"op": "setQuery", "query": "note"})).unwrap();

        let snap = engine.snapshot();
        // The drawer query is independent from the floating panels.
        assert_eq!(snap.launcher.sections[0].items, vec!["com.example.notes".to_string()]);
        let r1 = snap.launcher.panel_results.iter().find(|r| r.panel_id == first).unwrap();
        assert_eq!(r1.query, "cal");
        assert!(r1.is_searching);
        assert_eq!(r1.sections[0].items, vec!["com.example.calc".to_string()]);
        let r2 = snap.launcher.panel_results.iter().find(|r| r.panel_id == second).unwrap();
        assert_eq!(r2.query, "clo");
        // Fuzzy matching also lists Calculator, but the exact-prefix Clock ranks first.
        assert_eq!(r2.sections[0].items[0], "com.example.clock");
        assert!(r2.sections[0].items.contains(&"com.example.calc".to_string()));

        // Closing the first panel drops its query and stops reporting it.
        engine.execute(&json!({"op": "panel", "action": "close", "id": first})).unwrap();
        let snap = engine.snapshot();
        assert_eq!(snap.launcher.panel_results.len(), 1);
        assert_eq!(snap.launcher.panel_results[0].panel_id, second);
        // Unknown panels and invalid ids are rejected.
        assert!(engine.execute(&json!({"op": "setPanelQuery", "panelId": first, "query": "x"})).is_err());
        assert!(engine.execute(&json!({"op": "setPanelQuery", "panelId": -1, "query": "x"})).is_err());
        assert!(engine.execute(&json!({"op": "setPanelQuery", "panelId": second})).is_err());
    }

    #[test]
    fn display_update_moves_handle_and_keeps_panels_valid() {
        let mut engine = engine_with_catalog();
        engine.execute(&json!({"op": "panel", "action": "open"})).unwrap();
        engine.execute(&json!({"op": "setDisplay", "display": {"width": 2400, "height": 1080, "insetLeft": 100, "insetTop": 60, "insetRight": 0, "insetBottom": 40, "density": 3.0}})).unwrap();
        let snap = engine.snapshot();
        let handle = snap.sidebar.handle;
        assert!(handle.x >= 100 && handle.x + handle.w <= 2400);
        assert!(handle.y >= 60 && handle.y + handle.h <= 1040);
        for panel in &snap.windows.panels {
            assert!(panel.bounds.x >= 100 && panel.bounds.x + panel.bounds.w <= 2400);
            assert!(panel.bounds.y >= 60 && panel.bounds.y + panel.bounds.h <= 1040);
        }
    }
}
