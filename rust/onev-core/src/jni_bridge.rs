//! JNI bridge for `com.onev.app.window.core.NativeCore`.
//!
//! The interface is intentionally tiny:
//! * `createEngine(stateJson)` -> opaque handle (0 on failure)
//! * `destroyEngine(handle)`
//! * `dispatch(handle, commandJson)` -> snapshot JSON (with an `error` field on failure)
//! * `persist(handle)` -> persisted-state JSON
//!
//! All errors are converted to data instead of crossing the FFI boundary as
//! panics or exceptions.

use crate::engine::Engine;
use jni::objects::{JObject, JString};
use jni::sys::{jlong, jstring};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::{Mutex, MutexGuard};

type EngineCell = Mutex<Engine>;

const FALLBACK_SNAPSHOT: &str = "{\"error\":\"engine unavailable\"}";

fn new_jstring(env: &mut JNIEnv, value: String) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// Recover the engine cell from a handle. Returns `None` for the null handle.
///
/// # Safety
/// `handle` must be either 0 or a pointer previously returned by `createEngine`
/// and not yet passed to `destroyEngine`.
unsafe fn cell_from_handle<'a>(handle: jlong) -> Option<&'a EngineCell> {
    if handle == 0 {
        None
    } else {
        Some(&*(handle as *const EngineCell))
    }
}

fn lock_cell(cell: &EngineCell) -> MutexGuard<'_, Engine> {
    // A panic while holding the lock must not brick the engine: recover the guard.
    cell.lock().unwrap_or_else(|poisoned| poisoned.into_inner())
}

#[no_mangle]
pub extern "system" fn Java_com_onev_app_window_core_NativeCore_createEngine(
    mut env: JNIEnv,
    _this: JObject,
    state: JString,
) -> jlong {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let input: String = env.get_string(&state).map(|s| s.into()).unwrap_or_default();
        let engine = Engine::from_persisted(&input);
        Box::into_raw(Box::new(Mutex::new(engine))) as jlong
    }));
    result.unwrap_or(0)
}

#[no_mangle]
pub extern "system" fn Java_com_onev_app_window_core_NativeCore_destroyEngine(_env: JNIEnv, _this: JObject, handle: jlong) {
    let _ = catch_unwind(AssertUnwindSafe(|| {
        if handle != 0 {
            unsafe {
                drop(Box::from_raw(handle as *mut EngineCell));
            }
        }
    }));
}

#[no_mangle]
pub extern "system" fn Java_com_onev_app_window_core_NativeCore_dispatch(
    mut env: JNIEnv,
    _this: JObject,
    handle: jlong,
    command: JString,
) -> jstring {
    let output = catch_unwind(AssertUnwindSafe(|| {
        let raw: String = match env.get_string(&command) {
            Ok(s) => s.into(),
            Err(_) => return FALLBACK_SNAPSHOT.to_string(),
        };
        let Some(cell) = (unsafe { cell_from_handle(handle) }) else {
            return FALLBACK_SNAPSHOT.to_string();
        };
        let mut engine = lock_cell(cell);
        match serde_json::from_str::<serde_json::Value>(&raw) {
            Ok(parsed) => {
                let error = engine.execute(&parsed).err();
                engine.snapshot_with_error(error).to_json()
            }
            Err(e) => engine.snapshot_with_error(Some(format!("invalid command JSON: {e}"))).to_json(),
        }
    }))
    .unwrap_or_else(|_| FALLBACK_SNAPSHOT.to_string());

    new_jstring(&mut env, output)
}

#[no_mangle]
pub extern "system" fn Java_com_onev_app_window_core_NativeCore_persist(mut env: JNIEnv, _this: JObject, handle: jlong) -> jstring {
    let output = catch_unwind(AssertUnwindSafe(|| {
        let Some(cell) = (unsafe { cell_from_handle(handle) }) else {
            return String::new();
        };
        lock_cell(cell).persist_json()
    }))
    .unwrap_or_default();

    new_jstring(&mut env, output)
}
