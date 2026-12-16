package com.onev.app.window.core

import org.json.JSONObject

/** Kotlin handle around one native Rust engine instance. */
class OnevEngine(initialPersistedJson: String) {

    private var handle: Long = NativeCore.createEngine(initialPersistedJson)

    val isValid: Boolean get() = handle != 0L

    fun dispatch(command: JSONObject): EngineSnapshot {
        check(handle != 0L) { "Engine has been destroyed" }
        val raw = NativeCore.dispatch(handle, command.toString())
        return EngineJson.parseSnapshot(raw)
    }

    fun persistJson(): String {
        if (handle == 0L) return ""
        return NativeCore.persist(handle)
    }

    fun close() {
        if (handle != 0L) {
            NativeCore.destroyEngine(handle)
            handle = 0L
        }
    }
}
