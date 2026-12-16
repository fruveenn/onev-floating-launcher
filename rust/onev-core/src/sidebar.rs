//! Sidebar state machine.
//!
//! Phases: `Idle` (handle resting) -> `Dragging` (swipe in progress) -> `Open`
//! (drawer visible, handle hidden). Closing always returns to `Idle`.

use serde::Serialize;

/// Fraction of the swipe distance that opens the drawer on slow release.
pub const OPEN_THRESHOLD: f32 = 0.34;
/// Fling velocity, expressed in "swipe fractions per second", that opens the
/// drawer even when the travelled distance is below `OPEN_THRESHOLD`.
pub const FLING_VELOCITY: f32 = 2.2;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum SidebarPhase {
    Idle,
    Dragging,
    Open,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum SidebarEvent {
    DragStart,
    DragUpdate { progress: f32 },
    /// `velocity` is the horizontal fling velocity in swipe fractions per second,
    /// positive in the opening direction.
    DragEnd { progress: f32, velocity: f32 },
    Cancel,
    Open,
    Close,
}

#[derive(Debug, Clone, PartialEq)]
pub struct SidebarMachine {
    phase: SidebarPhase,
    progress: f32,
}

impl Default for SidebarMachine {
    fn default() -> Self {
        Self::new()
    }
}

impl SidebarMachine {
    pub fn new() -> Self {
        Self { phase: SidebarPhase::Idle, progress: 0.0 }
    }

    pub fn phase(&self) -> SidebarPhase {
        self.phase
    }

    pub fn progress(&self) -> f32 {
        self.progress
    }

    pub fn is_open(&self) -> bool {
        self.phase == SidebarPhase::Open
    }

    pub fn handle(&mut self, event: SidebarEvent) {
        match event {
            SidebarEvent::DragStart => {
                // A drag can only begin when the handle is available.
                if self.phase == SidebarPhase::Idle {
                    self.phase = SidebarPhase::Dragging;
                    self.progress = 0.0;
                }
            }
            SidebarEvent::DragUpdate { progress } => {
                if self.phase == SidebarPhase::Dragging {
                    self.progress = sanitize_progress(progress);
                }
            }
            SidebarEvent::DragEnd { progress, velocity } => {
                if self.phase != SidebarPhase::Dragging {
                    return;
                }
                let progress = sanitize_progress(progress);
                let velocity = if velocity.is_finite() { velocity } else { 0.0 };
                if progress >= OPEN_THRESHOLD || velocity >= FLING_VELOCITY {
                    self.phase = SidebarPhase::Open;
                    self.progress = 1.0;
                } else {
                    self.phase = SidebarPhase::Idle;
                    self.progress = 0.0;
                }
            }
            SidebarEvent::Cancel => {
                self.phase = SidebarPhase::Idle;
                self.progress = 0.0;
            }
            SidebarEvent::Open => {
                self.phase = SidebarPhase::Open;
                self.progress = 1.0;
            }
            SidebarEvent::Close => {
                self.phase = SidebarPhase::Idle;
                self.progress = 0.0;
            }
        }
    }
}

fn sanitize_progress(value: f32) -> f32 {
    if value.is_finite() {
        value.clamp(0.0, 1.0)
    } else {
        0.0
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn starts_idle() {
        let m = SidebarMachine::new();
        assert_eq!(m.phase(), SidebarPhase::Idle);
        assert_eq!(m.progress(), 0.0);
        assert!(!m.is_open());
    }

    #[test]
    fn drag_past_threshold_opens() {
        let mut m = SidebarMachine::new();
        m.handle(SidebarEvent::DragStart);
        m.handle(SidebarEvent::DragUpdate { progress: 0.5 });
        assert_eq!(m.phase(), SidebarPhase::Dragging);
        assert_eq!(m.progress(), 0.5);
        m.handle(SidebarEvent::DragEnd { progress: 0.5, velocity: 0.0 });
        assert_eq!(m.phase(), SidebarPhase::Open);
        assert!(m.is_open());
        assert_eq!(m.progress(), 1.0);
    }

    #[test]
    fn drag_below_threshold_cancels() {
        let mut m = SidebarMachine::new();
        m.handle(SidebarEvent::DragStart);
        m.handle(SidebarEvent::DragUpdate { progress: 0.2 });
        m.handle(SidebarEvent::DragEnd { progress: 0.2, velocity: 0.5 });
        assert_eq!(m.phase(), SidebarPhase::Idle);
        assert_eq!(m.progress(), 0.0);
    }

    #[test]
    fn fast_fling_opens_even_with_short_distance() {
        let mut m = SidebarMachine::new();
        m.handle(SidebarEvent::DragStart);
        m.handle(SidebarEvent::DragUpdate { progress: 0.1 });
        m.handle(SidebarEvent::DragEnd { progress: 0.1, velocity: FLING_VELOCITY });
        assert!(m.is_open());
    }

    #[test]
    fn negative_fling_does_not_open() {
        let mut m = SidebarMachine::new();
        m.handle(SidebarEvent::DragStart);
        m.handle(SidebarEvent::DragEnd { progress: 0.2, velocity: -5.0 });
        assert!(!m.is_open());
    }

    #[test]
    fn nan_values_are_neutralised() {
        let mut m = SidebarMachine::new();
        m.handle(SidebarEvent::DragStart);
        m.handle(SidebarEvent::DragUpdate { progress: f32::NAN });
        assert_eq!(m.progress(), 0.0);
        m.handle(SidebarEvent::DragEnd { progress: 0.1, velocity: f32::NAN });
        assert_eq!(m.phase(), SidebarPhase::Idle);
    }

    #[test]
    fn close_returns_to_idle_and_drag_start_is_ignored_while_open() {
        let mut m = SidebarMachine::new();
        m.handle(SidebarEvent::Open);
        assert!(m.is_open());
        m.handle(SidebarEvent::DragStart);
        assert_eq!(m.phase(), SidebarPhase::Open);
        m.handle(SidebarEvent::Close);
        assert_eq!(m.phase(), SidebarPhase::Idle);
        assert_eq!(m.progress(), 0.0);
    }

    #[test]
    fn cancel_resets_drag() {
        let mut m = SidebarMachine::new();
        m.handle(SidebarEvent::DragStart);
        m.handle(SidebarEvent::DragUpdate { progress: 0.8 });
        m.handle(SidebarEvent::Cancel);
        assert_eq!(m.phase(), SidebarPhase::Idle);
        assert_eq!(m.progress(), 0.0);
    }

    #[test]
    fn drag_end_without_drag_start_is_ignored() {
        let mut m = SidebarMachine::new();
        m.handle(SidebarEvent::DragEnd { progress: 1.0, velocity: 10.0 });
        assert_eq!(m.phase(), SidebarPhase::Idle);
    }
}
