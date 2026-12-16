//! Floating panel geometry and window state.
//!
//! OneV cannot move, resize or close windows that belong to other applications
//! without privileged access, so this manager owns the windows OneV itself puts
//! on screen: the detachable launcher panels (plus the shared edge-handle
//! geometry computed by the engine). All bounds are in physical pixels and are
//! kept inside the display work area (screen minus system insets).

use serde::{Deserialize, Serialize};

/// Maximum number of OneV floating panels alive at the same time.
pub const MAX_PANELS: usize = 3;

const MIN_W_DP: f32 = 232.0;
const MIN_H_DP: f32 = 280.0;
const MAX_W_DP: f32 = 440.0;
const MAX_H_DP: f32 = 680.0;
const PILL_W_DP: f32 = 176.0;
const PILL_H_DP: f32 = 52.0;
const DEFAULT_W_FRACTION: f32 = 0.80;
const DEFAULT_H_FRACTION: f32 = 0.55;
const CASCADE_DP: f32 = 16.0;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(default, rename_all = "camelCase")]
pub struct Rect {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
}

/// Display description supplied by the Android platform layer.
#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Display {
    pub width: i32,
    pub height: i32,
    pub inset_left: i32,
    pub inset_top: i32,
    pub inset_right: i32,
    pub inset_bottom: i32,
    /// Pixels per dp.
    pub density: f32,
}

impl Default for Display {
    fn default() -> Self {
        Self { width: 1080, height: 1920, inset_left: 0, inset_top: 0, inset_right: 0, inset_bottom: 0, density: 3.0 }
    }
}

impl Display {
    pub fn sanitize(&mut self) {
        self.width = self.width.clamp(240, 20_000);
        self.height = self.height.clamp(240, 20_000);
        if !self.density.is_finite() || self.density <= 0.0 {
            self.density = 1.0;
        } else {
            self.density = self.density.clamp(0.5, 8.0);
        }
        self.inset_left = self.inset_left.clamp(0, self.width - 1);
        self.inset_right = self.inset_right.clamp(0, self.width - 1 - self.inset_left);
        self.inset_top = self.inset_top.clamp(0, self.height - 1);
        self.inset_bottom = self.inset_bottom.clamp(0, self.height - 1 - self.inset_top);
    }

    pub fn sanitized(mut self) -> Self {
        self.sanitize();
        self
    }

    pub fn dp(&self, value: f32) -> i32 {
        (value * self.density).round() as i32
    }

    pub fn work_area(&self) -> WorkArea {
        WorkArea {
            x: self.inset_left,
            y: self.inset_top,
            w: (self.width - self.inset_left - self.inset_right).max(1),
            h: (self.height - self.inset_top - self.inset_bottom).max(1),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct WorkArea {
    pub x: i32,
    pub y: i32,
    pub w: i32,
    pub h: i32,
}

impl WorkArea {
    fn right(&self) -> i32 {
        self.x + self.w
    }
    fn bottom(&self) -> i32 {
        self.y + self.h
    }
}

#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PanelView {
    pub id: u32,
    pub title: String,
    #[serde(flatten)]
    pub bounds: Rect,
    pub minimized: bool,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct WindowsSnapshot {
    pub display: Display,
    pub panels: Vec<PanelView>,
}

#[derive(Debug, Clone, PartialEq)]
struct Panel {
    id: u32,
    title: String,
    bounds: Rect,
    /// Bounds to restore when a minimized panel is expanded again.
    normal_bounds: Rect,
    minimized: bool,
}

pub struct WindowManager {
    display: Display,
    panels: Vec<Panel>,
    next_id: u32,
    title_counter: u32,
}

impl Default for WindowManager {
    fn default() -> Self {
        Self::new()
    }
}

impl WindowManager {
    pub fn new() -> Self {
        Self { display: Display::default(), panels: Vec::new(), next_id: 1, title_counter: 0 }
    }

    pub fn display(&self) -> &Display {
        &self.display
    }

    pub fn work_area(&self) -> WorkArea {
        self.display.work_area()
    }

    pub fn snapshot(&self) -> WindowsSnapshot {
        WindowsSnapshot { display: self.display, panels: self.panel_views() }
    }

    /// Ids of the panels that currently exist, in creation order.
    pub fn panel_ids(&self) -> Vec<u32> {
        self.panels.iter().map(|p| p.id).collect()
    }

    pub fn panel_views(&self) -> Vec<PanelView> {
        self.panels
            .iter()
            .map(|p| PanelView { id: p.id, title: p.title.clone(), bounds: p.bounds, minimized: p.minimized })
            .collect()
    }

    fn min_size(&self) -> (i32, i32) {
        let wa = self.work_area();
        (self.display.dp(MIN_W_DP).min(wa.w).max(1), self.display.dp(MIN_H_DP).min(wa.h).max(1))
    }

    fn pill_size(&self) -> (i32, i32) {
        let wa = self.work_area();
        (self.display.dp(PILL_W_DP).min(wa.w).max(1), self.display.dp(PILL_H_DP).min(wa.h).max(1))
    }

    /// Fit an expanded panel completely inside the work area and enforce its limits.
    fn clamp_expanded(&self, rect: Rect) -> Rect {
        let wa = self.work_area();
        let (min_w, min_h) = self.min_size();
        let w = rect.w.clamp(min_w, wa.w.max(min_w)).min(wa.w);
        let h = rect.h.clamp(min_h, wa.h.max(min_h)).min(wa.h);
        let x = rect.x.clamp(wa.x, (wa.right() - w).max(wa.x));
        let y = rect.y.clamp(wa.y, (wa.bottom() - h).max(wa.y));
        Rect { x, y, w, h }
    }

    fn clamp_pill(&self, rect: Rect) -> Rect {
        let wa = self.work_area();
        let (pw, ph) = self.pill_size();
        let x = rect.x.clamp(wa.x, (wa.right() - pw).max(wa.x));
        let y = rect.y.clamp(wa.y, (wa.bottom() - ph).max(wa.y));
        Rect { x, y, w: pw, h: ph }
    }

    /// Pill bounds anchored to the horizontal edge closest to `x_hint`.
    fn pill_bounds(&self, x_hint: i32, y_hint: i32) -> Rect {
        let wa = self.work_area();
        let (pw, ph) = self.pill_size();
        let center = x_hint as i64 + pw as i64 / 2;
        let work_center = wa.x as i64 + wa.w as i64 / 2;
        let x = if center < work_center { wa.x } else { (wa.right() - pw).max(wa.x) };
        let y = y_hint.clamp(wa.y, (wa.bottom() - ph).max(wa.y));
        Rect { x, y, w: pw, h: ph }
    }

    pub fn set_display(&mut self, mut display: Display) {
        display.sanitize();
        self.display = display;
        let panels = std::mem::take(&mut self.panels);
        self.panels = panels
            .into_iter()
            .map(|mut panel| {
                if panel.minimized {
                    panel.bounds = self.clamp_pill(panel.bounds);
                    panel.normal_bounds = self.clamp_expanded(panel.normal_bounds);
                } else {
                    panel.bounds = self.clamp_expanded(panel.bounds);
                    panel.normal_bounds = panel.bounds;
                }
                panel
            })
            .collect();
    }

    fn find(&self, id: u32) -> Result<&Panel, String> {
        self.panels.iter().find(|panel| panel.id == id).ok_or_else(|| format!("unknown panel id: {id}"))
    }

    fn find_mut(&mut self, id: u32) -> Result<&mut Panel, String> {
        self.panels.iter_mut().find(|panel| panel.id == id).ok_or_else(|| format!("unknown panel id: {id}"))
    }

    /// Create a new floating launcher panel with a sensible default size and
    /// cascading position. Returns the new panel id.
    pub fn open_panel(&mut self) -> Result<u32, String> {
        if self.panels.len() >= MAX_PANELS {
            return Err(format!("panel limit reached ({MAX_PANELS})"));
        }
        let wa = self.work_area();
        let (min_w, min_h) = self.min_size();
        let upper_w = self.display.dp(MAX_W_DP).min(wa.w).max(min_w);
        let upper_h = self.display.dp(MAX_H_DP).min(wa.h).max(min_h);
        let w = ((wa.w as f32 * DEFAULT_W_FRACTION).round() as i32).clamp(min_w, upper_w);
        let h = ((wa.h as f32 * DEFAULT_H_FRACTION).round() as i32).clamp(min_h, upper_h);
        let cascade = self.display.dp(CASCADE_DP) * self.panels.len() as i32;
        let rect = self.clamp_expanded(Rect {
            x: wa.x + (wa.w - w) / 2 + cascade,
            y: wa.y + (wa.h - h) / 2 + cascade,
            w,
            h,
        });

        self.title_counter = self.title_counter.saturating_add(1);
        let title = if self.title_counter == 1 { "OneV".to_string() } else { format!("OneV {}", self.title_counter) };
        let id = self.next_id;
        self.next_id = self.next_id.saturating_add(1);
        self.panels.push(Panel { id, title, bounds: rect, normal_bounds: rect, minimized: false });
        Ok(id)
    }

    /// Translate a panel by (dx, dy), clamped to the work area.
    pub fn move_panel(&mut self, id: u32, dx: i32, dy: i32) -> Result<(), String> {
        let wa = self.work_area();
        let panel = self.find_mut(id)?;
        let target_x = (panel.bounds.x as i64 + dx as i64).clamp(i32::MIN as i64, i32::MAX as i64) as i32;
        let target_y = (panel.bounds.y as i64 + dy as i64).clamp(i32::MIN as i64, i32::MAX as i64) as i32;
        panel.bounds.x = target_x.clamp(wa.x, (wa.right() - panel.bounds.w).max(wa.x));
        panel.bounds.y = target_y.clamp(wa.y, (wa.bottom() - panel.bounds.h).max(wa.y));
        Ok(())
    }

    /// Called when a drag ends. Minimized pills snap to the nearest horizontal edge.
    pub fn end_move(&mut self, id: u32) -> Result<(), String> {
        let panel = self.find(id)?;
        if !panel.minimized {
            return Ok(());
        }
        let snapped = self.pill_bounds(panel.bounds.x, panel.bounds.y);
        let panel = self.find_mut(id)?;
        panel.bounds = snapped;
        Ok(())
    }

    /// Resize an expanded panel by (dw, dh) from its bottom-right corner.
    pub fn resize_panel(&mut self, id: u32, dw: i32, dh: i32) -> Result<(), String> {
        let wa = self.work_area();
        let (min_w, min_h) = self.min_size();
        let _ = self.find(id)?;
        let panel = self.find_mut(id)?;
        if panel.minimized {
            return Err("a minimized panel cannot be resized".to_string());
        }
        let max_w = (wa.right() - panel.bounds.x).max(min_w);
        let max_h = (wa.bottom() - panel.bounds.y).max(min_h);
        panel.bounds.w = (panel.bounds.w as i64 + dw as i64).clamp(min_w as i64, max_w as i64) as i32;
        panel.bounds.h = (panel.bounds.h as i64 + dh as i64).clamp(min_h as i64, max_h as i64) as i32;
        panel.normal_bounds = panel.bounds;
        Ok(())
    }

    /// Collapse a panel into a compact pill docked to the closest side.
    pub fn minimize_panel(&mut self, id: u32) -> Result<(), String> {
        let current = {
            let panel = self.find(id)?;
            if panel.minimized {
                return Ok(());
            }
            panel.bounds
        };
        let pill = self.pill_bounds(current.x, current.y);
        let panel = self.find_mut(id)?;
        panel.normal_bounds = current;
        panel.bounds = pill;
        panel.minimized = true;
        Ok(())
    }

    /// Restore a minimized panel to its previous (clamped) bounds.
    pub fn restore_panel(&mut self, id: u32) -> Result<(), String> {
        let normal = {
            let panel = self.find(id)?;
            if !panel.minimized {
                return Ok(());
            }
            panel.normal_bounds
        };
        let restored = self.clamp_expanded(normal);
        let panel = self.find_mut(id)?;
        panel.bounds = restored;
        panel.normal_bounds = restored;
        panel.minimized = false;
        Ok(())
    }

    pub fn close_panel(&mut self, id: u32) -> Result<(), String> {
        let index = self.panels.iter().position(|panel| panel.id == id).ok_or_else(|| format!("unknown panel id: {id}"))?;
        self.panels.remove(index);
        Ok(())
    }

    pub fn close_all(&mut self) {
        self.panels.clear();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn phone() -> WindowManager {
        let mut wm = WindowManager::new();
        wm.set_display(Display { width: 1080, height: 2400, inset_left: 0, inset_top: 72, inset_right: 0, inset_bottom: 96, density: 3.0 });
        wm
    }

    fn bounds(wm: &WindowManager, id: u32) -> Rect {
        wm.panel_views().into_iter().find(|p| p.id == id).unwrap().bounds
    }

    #[test]
    fn open_panel_creates_centered_panel_inside_work_area() {
        let mut wm = phone();
        let id = wm.open_panel().unwrap();
        let b = bounds(&wm, id);
        assert!(b.w >= wm.min_size().0 && b.h >= wm.min_size().1);
        assert!(b.x >= 0 && b.x + b.w <= 1080);
        assert!(b.y >= 72 && b.y + b.h <= 2304);
        assert_eq!(wm.panel_views()[0].title, "OneV");
        assert!(!wm.panel_views()[0].minimized);
    }

    #[test]
    fn panel_limit_is_enforced() {
        let mut wm = phone();
        for _ in 0..MAX_PANELS {
            wm.open_panel().unwrap();
        }
        assert!(wm.open_panel().is_err());
        assert_eq!(wm.panel_views().len(), MAX_PANELS);
        // Titles are numbered in creation order: OneV, OneV 2, OneV 3.
        let titles: Vec<String> = wm.panel_views().into_iter().map(|p| p.title).collect();
        assert_eq!(titles, vec!["OneV", "OneV 2", "OneV 3"]);
    }

    #[test]
    fn closed_panel_frees_a_slot() {
        let mut wm = phone();
        let first = wm.open_panel().unwrap();
        wm.open_panel().unwrap();
        wm.open_panel().unwrap();
        wm.close_panel(first).unwrap();
        assert!(wm.open_panel().is_ok());
        assert!(wm.close_panel(first).is_err());
        assert!(wm.close_panel(999).is_err());
    }

    #[test]
    fn move_is_clamped_to_work_area() {
        let mut wm = phone();
        let id = wm.open_panel().unwrap();
        wm.move_panel(id, -100_000, -100_000).unwrap();
        let b = bounds(&wm, id);
        assert_eq!((b.x, b.y), (0, 72));
        wm.move_panel(id, 100_000, 100_000).unwrap();
        let b = bounds(&wm, id);
        assert_eq!((b.x + b.w, b.y + b.h), (1080, 2304));
    }

    #[test]
    fn move_is_relative_and_clamps_only_edges() {
        let mut wm = phone();
        let id = wm.open_panel().unwrap();
        let before = bounds(&wm, id);
        wm.move_panel(id, 30, 40).unwrap();
        let after = bounds(&wm, id);
        if before.x + 30 + before.w <= 1080 {
            assert_eq!(after.x, before.x + 30);
        }
        if before.y + 40 + before.h <= 2304 {
            assert_eq!(after.y, before.y + 40);
        }
        assert_eq!((after.w, after.h), (before.w, before.h));
    }

    #[test]
    fn resize_respects_minimum_and_display_edges() {
        let mut wm = phone();
        let id = wm.open_panel().unwrap();
        wm.resize_panel(id, -100_000, -100_000).unwrap();
        let b = bounds(&wm, id);
        assert_eq!((b.w, b.h), wm.min_size());
        wm.resize_panel(id, 100_000, 100_000).unwrap();
        let b = bounds(&wm, id);
        assert_eq!(b.x + b.w, 1080);
        assert_eq!(b.y + b.h, 2304);
        assert!(b.w <= 1080 && b.h <= 2232);
    }

    #[test]
    fn minimize_restore_roundtrip_preserves_normal_bounds() {
        let mut wm = phone();
        let id = wm.open_panel().unwrap();
        wm.move_panel(id, -200, -300).unwrap();
        wm.resize_panel(id, -90, -120).unwrap();
        let normal = bounds(&wm, id);

        wm.minimize_panel(id).unwrap();
        let pill = bounds(&wm, id);
        assert!(wm.panel_views()[0].minimized);
        assert_eq!((pill.w, pill.h), wm.pill_size());
        assert!(pill.x == 0 || pill.x + pill.w == 1080);
        assert!(pill.y >= 72 && pill.y + pill.h <= 2304);

        wm.restore_panel(id).unwrap();
        assert!(!wm.panel_views()[0].minimized);
        assert_eq!(bounds(&wm, id), normal);
    }

    #[test]
    fn minimized_panel_cannot_be_resized_but_can_move_and_snap() {
        let mut wm = phone();
        let id = wm.open_panel().unwrap();
        wm.minimize_panel(id).unwrap();
        assert!(wm.resize_panel(id, 50, 50).is_err());
        wm.move_panel(id, 300, 100).unwrap();
        let moved = bounds(&wm, id);
        let center = moved.x + moved.w / 2;
        wm.end_move(id).unwrap();
        let snapped = bounds(&wm, id);
        if center < 540 {
            assert_eq!(snapped.x, 0);
        } else {
            assert_eq!(snapped.x + snapped.w, 1080);
        }
        assert_eq!(snapped.y, moved.y);
    }

    #[test]
    fn display_change_clamps_panels_and_pills() {
        let mut wm = phone();
        let id = wm.open_panel().unwrap();
        wm.move_panel(id, 100_000, 100_000).unwrap();
        // Rotate to a shorter landscape work area.
        wm.set_display(Display { width: 2400, height: 1080, inset_left: 96, inset_top: 72, inset_right: 0, inset_bottom: 48, density: 3.0 });
        let b = bounds(&wm, id);
        assert!(b.x >= 96 && b.x + b.w <= 2400);
        assert!(b.y >= 72 && b.y + b.h <= 1032);

        wm.minimize_panel(id).unwrap();
        wm.move_panel(id, 100_000, 0).unwrap();
        wm.set_display(Display { width: 1080, height: 2400, inset_left: 0, inset_top: 72, inset_right: 0, inset_bottom: 96, density: 3.0 });
        let b = bounds(&wm, id);
        assert!(b.x >= 0 && b.x + b.w <= 1080);
        assert!(b.y + b.h <= 2304);
    }

    #[test]
    fn display_sanitize_repairs_invalid_values() {
        let d = Display { width: 100, height: -5, inset_left: 5000, inset_top: 9000, inset_right: 5000, inset_bottom: 9000, density: f32::NAN }.sanitized();
        assert!(d.width >= 240 && d.height >= 240);
        assert!(d.inset_left + d.inset_right < d.width);
        assert!(d.inset_top + d.inset_bottom < d.height);
        assert_eq!(d.density, 1.0);
        let wa = d.work_area();
        assert!(wa.w >= 1 && wa.h >= 1);
    }

    #[test]
    fn close_all_removes_everything() {
        let mut wm = phone();
        wm.open_panel().unwrap();
        wm.open_panel().unwrap();
        wm.close_all();
        assert!(wm.panel_views().is_empty());
        // A fresh panel after close_all gets a new id and a new title number.
        let id = wm.open_panel().unwrap();
        assert_eq!(id, 3);
        assert_eq!(wm.panel_views()[0].title, "OneV 3");
    }
}
