//! Configuration owned by the Rust core engine.
//!
//! Kotlin never stores or interprets configuration rules: it sends JSON patches
//! and renders the normalized values that come back in the engine snapshot.

use serde::{Deserialize, Deserializer, Serialize};
use serde_json::Value;

pub const SCHEMA_VERSION: u32 = 1;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum ThemeMode {
    Dark,
    Light,
    System,
}

impl<'de> Deserialize<'de> for ThemeMode {
    fn deserialize<D: Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        let raw = String::deserialize(deserializer)?;
        Ok(match raw.as_str() {
            "light" => ThemeMode::Light,
            "system" => ThemeMode::System,
            _ => ThemeMode::Dark,
        })
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Language {
    Id,
    En,
}

impl<'de> Deserialize<'de> for Language {
    fn deserialize<D: Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        let raw = String::deserialize(deserializer)?;
        Ok(match raw.as_str() {
            "en" => Language::En,
            _ => Language::Id,
        })
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Edge {
    Left,
    Right,
}

/// How OneV asks Android to present an external application.
///
/// The mode is a user preference only: the platform layer still verifies the
/// actual device capability and falls back (freeform -> split -> normal).
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum LaunchMode {
    /// Best available: freeform when the system reports it, then split screen, then normal.
    Automatic,
    /// Prefer a freeform window request (still a request, never a guarantee).
    Freeform,
    /// Prefer an adjacent split-screen launch when the device supports multi-window.
    Split,
    /// Always open the app normally.
    Normal,
}

impl<'de> Deserialize<'de> for LaunchMode {
    fn deserialize<D: Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        let raw = String::deserialize(deserializer)?;
        Ok(match raw.as_str() {
            "freeform" => LaunchMode::Freeform,
            "split" => LaunchMode::Split,
            "normal" => LaunchMode::Normal,
            _ => LaunchMode::Automatic,
        })
    }
}

impl<'de> Deserialize<'de> for Edge {
    fn deserialize<D: Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        let raw = String::deserialize(deserializer)?;
        Ok(match raw.as_str() {
            "right" => Edge::Right,
            _ => Edge::Left,
        })
    }
}

/// User-facing configuration. Every numeric field is clamped by [`Config::sanitize`].
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Config {
    pub theme: ThemeMode,
    /// UI language. Indonesian is the installation default; English is selectable.
    pub language: Language,
    pub edge: Edge,
    /// Width of the edge handle touch target, in dp.
    pub handle_width_dp: f32,
    /// Height of the edge handle, in dp.
    pub handle_height_dp: f32,
    /// Opacity of the handle (0..1).
    pub handle_opacity: f32,
    /// Vertical position of the handle as a fraction (0 = top, 1 = bottom).
    pub handle_position: f32,
    /// Expanded application browser width as a fraction of the screen width.
    pub drawer_width_fraction: f32,
    /// Width of the compact vertical application dock, in dp.
    pub dock_width_dp: f32,
    pub dim_background: bool,
    pub show_labels: bool,
    pub haptics: bool,
    pub reduce_motion: bool,
    /// Preferred window mode for launched external applications.
    pub launch_mode: LaunchMode,
    pub freeform_width_fraction: f32,
    pub freeform_height_fraction: f32,
    /// Restore the sidebar after the device reboots (when permitted by Android).
    pub launch_on_boot: bool,
    /// Tapping the handle (without dragging) opens the drawer.
    pub open_drawer_on_tap: bool,
}

impl Default for Config {
    fn default() -> Self {
        Self {
            theme: ThemeMode::Dark,
            language: Language::Id,
            edge: Edge::Left,
            handle_width_dp: 5.0,
            handle_height_dp: 96.0,
            handle_opacity: 0.68,
            handle_position: 0.5,
            drawer_width_fraction: 0.84,
            dock_width_dp: 80.0,
            dim_background: true,
            show_labels: true,
            haptics: true,
            reduce_motion: false,
            launch_mode: LaunchMode::Automatic,
            freeform_width_fraction: 0.62,
            freeform_height_fraction: 0.5,
            launch_on_boot: true,
            open_drawer_on_tap: true,
        }
    }
}

pub const HANDLE_WIDTH_RANGE: (f32, f32) = (4.0, 6.0);
pub const HANDLE_HEIGHT_RANGE: (f32, f32) = (80.0, 110.0);
pub const HANDLE_OPACITY_RANGE: (f32, f32) = (0.2, 1.0);
pub const DRAWER_WIDTH_RANGE: (f32, f32) = (0.62, 0.94);
pub const DOCK_WIDTH_RANGE: (f32, f32) = (76.0, 88.0);
pub const FREEFORM_WIDTH_RANGE: (f32, f32) = (0.35, 0.95);
pub const FREEFORM_HEIGHT_RANGE: (f32, f32) = (0.25, 0.95);

fn clamp_finite(value: f32, min: f32, max: f32, fallback: f32) -> f32 {
    if !value.is_finite() {
        return fallback;
    }
    value.clamp(min, max)
}

impl Config {
    /// Clamp every field into its supported range and repair non-finite values.
    pub fn sanitize(&mut self) {
        let d = Config::default();
        self.handle_width_dp = clamp_finite(self.handle_width_dp, HANDLE_WIDTH_RANGE.0, HANDLE_WIDTH_RANGE.1, d.handle_width_dp);
        self.handle_height_dp = clamp_finite(self.handle_height_dp, HANDLE_HEIGHT_RANGE.0, HANDLE_HEIGHT_RANGE.1, d.handle_height_dp);
        self.handle_opacity = clamp_finite(self.handle_opacity, HANDLE_OPACITY_RANGE.0, HANDLE_OPACITY_RANGE.1, d.handle_opacity);
        self.handle_position = clamp_finite(self.handle_position, 0.0, 1.0, d.handle_position);
        self.drawer_width_fraction = clamp_finite(self.drawer_width_fraction, DRAWER_WIDTH_RANGE.0, DRAWER_WIDTH_RANGE.1, d.drawer_width_fraction);
        self.dock_width_dp = clamp_finite(self.dock_width_dp, DOCK_WIDTH_RANGE.0, DOCK_WIDTH_RANGE.1, d.dock_width_dp);
        self.freeform_width_fraction = clamp_finite(self.freeform_width_fraction, FREEFORM_WIDTH_RANGE.0, FREEFORM_WIDTH_RANGE.1, d.freeform_width_fraction);
        self.freeform_height_fraction = clamp_finite(self.freeform_height_fraction, FREEFORM_HEIGHT_RANGE.0, FREEFORM_HEIGHT_RANGE.1, d.freeform_height_fraction);
    }

    /// Apply a partial JSON patch. Returns an error (and leaves the config untouched)
    /// when the patch is not an object or contains a field of the wrong type.
    pub fn apply_patch(&mut self, patch: &Value) -> Result<(), String> {
        let patch_obj = patch.as_object().ok_or_else(|| "config patch must be an object".to_string())?;
        if patch_obj.is_empty() {
            return Ok(());
        }
        let mut merged = serde_json::to_value(&*self).map_err(|e| format!("serialize config: {e}"))?;
        merge_json(&mut merged, patch);
        let mut candidate: Config = serde_json::from_value(merged).map_err(|e| format!("invalid config: {e}"))?;
        candidate.sanitize();
        *self = candidate;
        Ok(())
    }

    pub fn to_patch_json(&self) -> String {
        serde_json::to_string(self).unwrap_or_else(|_| "{}".to_string())
    }
}

fn merge_json(target: &mut Value, patch: &Value) {
    match (target, patch) {
        (Value::Object(target_map), Value::Object(patch_map)) => {
            for (key, value) in patch_map {
                match target_map.get_mut(key) {
                    Some(existing) if existing.is_object() && value.is_object() => merge_json(existing, value),
                    _ => {
                        target_map.insert(key.clone(), value.clone());
                    }
                }
            }
        }
        (target_slot, patch_value) => *target_slot = patch_value.clone(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn defaults_are_sane() {
        let c = Config::default();
        assert_eq!(c.theme, ThemeMode::Dark);
        assert_eq!(c.language, Language::Id);
        assert_eq!(c.edge, Edge::Left);
        assert_eq!(c.launch_mode, LaunchMode::Automatic);
        assert!(c.handle_position >= 0.0 && c.handle_position <= 1.0);
        // Compact edge handle: 80-110dp tall, 4-6dp wide, rounded neutral bar.
        assert!((80.0..=110.0).contains(&c.handle_height_dp));
        assert!((4.0..=6.0).contains(&c.handle_width_dp));
        // Compact dock target width is 76-88dp.
        assert!((76.0..=88.0).contains(&c.dock_width_dp));
    }

    #[test]
    fn language_patch_and_fallback() {
        let mut c = Config::default();
        c.apply_patch(&json!({"language": "en"})).unwrap();
        assert_eq!(c.language, Language::En);
        c.apply_patch(&json!({"language": "unknown"})).unwrap();
        assert_eq!(c.language, Language::Id);
        let serialized = serde_json::to_string(&c).unwrap();
        assert!(serialized.contains("\"language\":\"id\""));
    }

    #[test]
    fn patch_clamps_out_of_range_values() {
        let mut c = Config::default();
        c.apply_patch(&json!({
            "handleOpacity": 9.0,
            "handlePosition": -3.0,
            "handleWidthDp": 1.0,
            "handleHeightDp": 500.0,
            "drawerWidthFraction": 0.1,
            "dockWidthDp": 10.0,
            "freeformHeightFraction": 4.0
        }))
        .unwrap();
        assert_eq!(c.handle_opacity, 1.0);
        assert_eq!(c.handle_position, 0.0);
        assert_eq!(c.handle_width_dp, HANDLE_WIDTH_RANGE.0);
        assert_eq!(c.handle_height_dp, HANDLE_HEIGHT_RANGE.1);
        assert_eq!(c.drawer_width_fraction, DRAWER_WIDTH_RANGE.0);
        assert_eq!(c.dock_width_dp, DOCK_WIDTH_RANGE.0);
        assert_eq!(c.freeform_height_fraction, FREEFORM_HEIGHT_RANGE.1);
    }

    #[test]
    fn patch_ignores_unknown_fields_and_keeps_other_values() {
        let mut c = Config::default();
        c.edge = Edge::Right;
        c.apply_patch(&json!({"theme": "light", "unknownField": true})).unwrap();
        assert_eq!(c.theme, ThemeMode::Light);
        assert_eq!(c.edge, Edge::Right);
    }

    #[test]
    fn invalid_patch_type_is_rejected_without_mutation() {
        let mut c = Config::default();
        let before = c.clone();
        let err = c.apply_patch(&json!({"handleOpacity": "not-a-number"}));
        assert!(err.is_err());
        assert_eq!(c, before);
    }

    #[test]
    fn unknown_enum_values_fall_back_to_defaults() {
        let mut c = Config::default();
        c.apply_patch(&json!({"theme": "neon", "edge": "top", "launchMode": "hologram"})).unwrap();
        assert_eq!(c.theme, ThemeMode::Dark);
        assert_eq!(c.edge, Edge::Left);
        assert_eq!(c.launch_mode, LaunchMode::Automatic);
    }

    #[test]
    fn launch_mode_patch_round_trips_through_json() {
        let mut c = Config::default();
        for (raw, expected) in [
            ("freeform", LaunchMode::Freeform),
            ("split", LaunchMode::Split),
            ("normal", LaunchMode::Normal),
            ("automatic", LaunchMode::Automatic),
        ] {
            c.apply_patch(&json!({"launchMode": raw})).unwrap();
            assert_eq!(c.launch_mode, expected);
            let serialized = serde_json::to_string(&c).unwrap();
            assert!(serialized.contains(&format!("\"launchMode\":\"{raw}\"")));
        }
    }
}
