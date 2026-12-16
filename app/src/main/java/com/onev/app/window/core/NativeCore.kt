package com.onev.app.window.core

/**
 * Thin JNI surface into `libonev_core.so` (crate `onev-core`).
 *
 * Symbol names match `rust/onev-core/src/jni_bridge.rs`:
 * `Java_com_onev_app_window_core_NativeCore_<function>`.
 */
internal object NativeCore {
    init {
        System.loadLibrary("onev_core")
    }

    external fun createEngine(stateJson: String): Long

    external fun destroyEngine(handle: Long)

    external fun dispatch(handle: Long, commandJson: String): String

    external fun persist(handle: Long): String
}
