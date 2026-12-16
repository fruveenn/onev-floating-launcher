//! OneV core engine.
//!
//! Pure business logic for the OneV floating launcher, written in Rust and
//! exposed to the Android platform layer through a thin JNI bridge (see
//! `jni_bridge.rs`, compiled only for Android targets).

pub mod config;
pub mod engine;
pub mod launcher;
pub mod sidebar;
pub mod windows;

#[cfg(target_os = "android")]
mod jni_bridge;

/// Version of the core engine, also reported in every snapshot.
pub const ENGINE_VERSION: &str = env!("CARGO_PKG_VERSION");
