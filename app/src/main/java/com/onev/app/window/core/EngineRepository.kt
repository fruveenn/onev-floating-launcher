package com.onev.app.window.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.onev.app.window.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Process-wide gateway to the Rust engine.
 *
 * Every command goes through `Engine.dispatch` (JSON in, snapshot JSON out).
 * The latest snapshot is exposed as a [StateFlow] for Compose and synchronously
 * pushed to [listeners] (used by the sidebar service to update window layout
 * immediately after a command, including during drag gestures).
 */
object EngineRepository {

    private const val TAG = "OnevEngine"

    private var engine: OnevEngine? = null
    private var store: SettingsStore? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val saveRequests = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _snapshot = MutableStateFlow(EngineSnapshot())
    val snapshot: StateFlow<EngineSnapshot> = _snapshot.asStateFlow()

    private val listeners = CopyOnWriteArraySet<(EngineSnapshot) -> Unit>()
    private var initialized = false

    /** Loads persisted state and creates the native engine. Call once from Application.onCreate. */
    fun init(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        val settingsStore = SettingsStore(appContext)
        store = settingsStore
        val persisted = runBlocking { settingsStore.load() }
        val created = OnevEngine(persisted)
        engine = created
        if (!created.isValid) Log.e(TAG, "Native engine handle is null")
        _snapshot.value = created.dispatch(JSONObject().put("op", "snapshot"))
        initialized = true
        scope.launch {
            saveRequests.collectLatest { json ->
                runCatching { settingsStore.save(json) }.onFailure { Log.w(TAG, "Unable to persist state", it) }
            }
        }
    }

    fun addListener(listener: (EngineSnapshot) -> Unit) {
        listeners.add(listener)
        listener(_snapshot.value)
    }

    fun removeListener(listener: (EngineSnapshot) -> Unit) {
        listeners.remove(listener)
    }

    @Synchronized
    private fun dispatch(command: JSONObject, persist: Boolean = false): EngineSnapshot {
        val activeEngine = engine ?: return _snapshot.value
        val snap = activeEngine.dispatch(command)
        _snapshot.value = snap
        snap.error?.let { Log.w(TAG, "${command.optString("op")}: $it") }
        if (persist) saveRequests.tryEmit(activeEngine.persistJson())
        if (listeners.isNotEmpty()) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                listeners.forEach { it(snap) }
            } else {
                mainHandler.post { listeners.forEach { it(snap) } }
            }
        }
        return snap
    }

    // ---- Display ---------------------------------------------------------

    fun setDisplay(display: DisplayState): EngineSnapshot =
        dispatch(JSONObject().put("op", "setDisplay").put("display", display.toJson()))

    // ---- Configuration ----------------------------------------------------

    fun updateConfig(patch: JSONObject): EngineSnapshot =
        dispatch(JSONObject().put("op", "setConfig").put("patch", patch), persist = true)

    // ---- Catalog & launcher ------------------------------------------------

    fun setCatalog(apps: List<Pair<String, String>>): EngineSnapshot {
        val array = JSONArray()
        for ((packageName, label) in apps) {
            array.put(JSONObject().put("package", packageName).put("label", label))
        }
        // The catalog is derived from PackageManager, so it is not persisted.
        return dispatch(JSONObject().put("op", "setCatalog").put("apps", array))
    }

    fun setQuery(query: String): EngineSnapshot =
        dispatch(JSONObject().put("op", "setQuery").put("query", query))

    fun setInstalledQuery(query: String): EngineSnapshot =
        dispatch(JSONObject().put("op", "setInstalledQuery").put("installedQuery", query))

    fun clearQuery(): EngineSnapshot = dispatch(JSONObject().put("op", "clearQuery"))

    /** Each floating launcher panel owns an independent transient search query. */
    fun setPanelQuery(panelId: Long, query: String): EngineSnapshot =
        dispatch(JSONObject().put("op", "setPanelQuery").put("panelId", panelId).put("query", query))

    /** Records a launch and returns a snapshot that carries a one-shot [LaunchPlan]. */
    fun selectApp(packageName: String, nowMs: Long = System.currentTimeMillis()): EngineSnapshot =
        dispatch(JSONObject().put("op", "selectApp").put("package", packageName).put("nowMs", nowMs), persist = true)

    fun toggleFavorite(packageName: String): EngineSnapshot =
        dispatch(JSONObject().put("op", "toggleFavorite").put("package", packageName), persist = true)

    fun moveFavorite(packageName: String, delta: Int): EngineSnapshot =
        dispatch(JSONObject().put("op", "moveFavorite").put("package", packageName).put("delta", delta), persist = true)

    fun moveApp(packageName: String, delta: Int): EngineSnapshot =
        dispatch(JSONObject().put("op", "moveApp").put("package", packageName).put("delta", delta), persist = true)

    fun resetOrder(): EngineSnapshot = dispatch(JSONObject().put("op", "resetOrder"), persist = true)

    fun clearRecents(): EngineSnapshot = dispatch(JSONObject().put("op", "clearRecents"), persist = true)

    // ---- Sidebar state machine ---------------------------------------------

    private fun sidebarEvent(type: String, progress: Float? = null, velocity: Float? = null): EngineSnapshot {
        val event = JSONObject().put("type", type)
        if (progress != null) event.put("progress", progress.toDouble())
        if (velocity != null) event.put("velocity", velocity.toDouble())
        return dispatch(JSONObject().put("op", "sidebar").put("event", event))
    }

    fun sidebarDragStart(): EngineSnapshot = sidebarEvent("dragStart")
    fun sidebarDragUpdate(progress: Float): EngineSnapshot = sidebarEvent("dragUpdate", progress = progress)
    fun sidebarDragEnd(progress: Float, velocity: Float): EngineSnapshot = sidebarEvent("dragEnd", progress = progress, velocity = velocity)
    fun sidebarCancel(): EngineSnapshot = sidebarEvent("cancel")
    fun sidebarOpen(): EngineSnapshot = sidebarEvent("open")
    fun sidebarClose(): EngineSnapshot = sidebarEvent("close")

    // ---- OneV floating panels ----------------------------------------------

    private fun panelCommand(action: String, id: Long? = null, extra: JSONObject.() -> Unit = {}): EngineSnapshot {
        val command = JSONObject().put("op", "panel").put("action", action)
        if (id != null) command.put("id", id)
        command.extra()
        return dispatch(command)
    }

    fun openPanel(): EngineSnapshot = panelCommand("open")
    fun movePanel(id: Long, dx: Int, dy: Int): EngineSnapshot = panelCommand("move", id) { put("dx", dx); put("dy", dy) }
    fun endPanelMove(id: Long): EngineSnapshot = panelCommand("endMove", id)
    fun resizePanel(id: Long, dw: Int, dh: Int): EngineSnapshot = panelCommand("resize", id) { put("dw", dw); put("dh", dh) }
    fun minimizePanel(id: Long): EngineSnapshot = panelCommand("minimize", id)
    fun restorePanel(id: Long): EngineSnapshot = panelCommand("restore", id)
    fun closePanel(id: Long): EngineSnapshot = panelCommand("close", id)
    fun closeAllPanels(): EngineSnapshot = panelCommand("closeAll")
}
