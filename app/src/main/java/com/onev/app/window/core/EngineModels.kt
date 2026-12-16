package com.onev.app.window.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Immutable snapshot of the Rust core engine. The UI renders these values and
 * never keeps its own copy of business state.
 */
data class OnevConfig(
    val theme: String = "dark",                 // dark | light | system
    val language: String = "id",                // id (default) | en
    val edge: String = "left",                  // left | right
    val handleWidthDp: Float = 5f,
    val handleHeightDp: Float = 96f,
    val handleOpacity: Float = 0.68f,
    val handlePosition: Float = 0.5f,
    val drawerWidthFraction: Float = 0.84f,
    val dockWidthDp: Float = 80f,
    val dimBackground: Boolean = true,
    val showLabels: Boolean = true,
    val haptics: Boolean = true,
    val reduceMotion: Boolean = false,
    val launchMode: String = "automatic",       // automatic | freeform | split | normal
    val freeformWidthFraction: Float = 0.62f,
    val freeformHeightFraction: Float = 0.5f,
    val launchOnBoot: Boolean = true,
    val openDrawerOnTap: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("theme", theme)
        .put("language", language)
        .put("edge", edge)
        .put("handleWidthDp", handleWidthDp.toDouble())
        .put("handleHeightDp", handleHeightDp.toDouble())
        .put("handleOpacity", handleOpacity.toDouble())
        .put("handlePosition", handlePosition.toDouble())
        .put("drawerWidthFraction", drawerWidthFraction.toDouble())
        .put("dockWidthDp", dockWidthDp.toDouble())
        .put("dimBackground", dimBackground)
        .put("showLabels", showLabels)
        .put("haptics", haptics)
        .put("reduceMotion", reduceMotion)
        .put("launchMode", launchMode)
        .put("freeformWidthFraction", freeformWidthFraction.toDouble())
        .put("freeformHeightFraction", freeformHeightFraction.toDouble())
        .put("launchOnBoot", launchOnBoot)
        .put("openDrawerOnTap", openDrawerOnTap)

    val isRightEdge: Boolean get() = edge == "right"
}

data class RectState(val x: Int = 0, val y: Int = 0, val w: Int = 0, val h: Int = 0)

data class SidebarState(
    val phase: String = "idle",                 // idle | dragging | open
    val progress: Float = 0f,
    val drawerOpen: Boolean = false,
    val handle: RectState = RectState(),
    val drawerWidthPx: Int = 0,
    val dockWidthPx: Int = 0,
) {
    val isDragging: Boolean get() = phase == "dragging"
}

data class AppSection(val id: String, val items: List<String>)

/** Search state owned by one floating launcher panel. */
data class PanelResult(
    val panelId: Long,
    val query: String,
    val isSearching: Boolean,
    val sections: List<AppSection>,
)

data class LauncherState(
    val query: String = "",
    val installedQuery: String = "",
    val isSearching: Boolean = false,
    val sections: List<AppSection> = emptyList(),
    val installedOrder: List<String> = emptyList(),
    val installedItems: List<String> = emptyList(),
    val favorites: List<String> = emptyList(),
    val catalogSize: Int = 0,
    val lastLaunched: String? = null,
    val panelResults: List<PanelResult> = emptyList(),
)

data class LaunchPlan(
    val packageName: String,
    val mode: String,
    val bounds: RectState,
    val workArea: RectState,
)

data class PanelState(
    val id: Long,
    val title: String,
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
    val minimized: Boolean,
)

data class DisplayState(
    val width: Int = 1080,
    val height: Int = 1920,
    val insetLeft: Int = 0,
    val insetTop: Int = 0,
    val insetRight: Int = 0,
    val insetBottom: Int = 0,
    val density: Float = 3f,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("width", width)
        .put("height", height)
        .put("insetLeft", insetLeft)
        .put("insetTop", insetTop)
        .put("insetRight", insetRight)
        .put("insetBottom", insetBottom)
        .put("density", density.toDouble())
}

data class WindowsState(
    val display: DisplayState = DisplayState(),
    val panels: List<PanelState> = emptyList(),
)

data class EngineSnapshot(
    val version: Int = 1,
    val engineVersion: String = "",
    val config: OnevConfig = OnevConfig(),
    val sidebar: SidebarState = SidebarState(),
    val launcher: LauncherState = LauncherState(),
    val windows: WindowsState = WindowsState(),
    /** Present only in the snapshot produced by a successful `selectApp`. */
    val launch: LaunchPlan? = null,
    val error: String? = null,
)

/** JSON decoding for snapshots produced by the Rust engine. */
object EngineJson {

    fun parseSnapshot(raw: String): EngineSnapshot {
        val root = JSONObject(raw)
        return EngineSnapshot(
            version = root.optInt("version", 1),
            engineVersion = root.optString("engineVersion", ""),
            config = root.optJSONObject("config")?.let(::parseConfig) ?: OnevConfig(),
            sidebar = parseSidebar(root.optJSONObject("sidebar")),
            launcher = parseLauncher(root.optJSONObject("launcher")),
            windows = parseWindows(root.optJSONObject("windows")),
            launch = root.optJSONObject("launch")?.let(::parseLaunch),
            error = optStringOrNull(root, "error"),
        )
    }

    private fun optStringOrNull(o: JSONObject, key: String): String? {
        if (!o.has(key) || o.isNull(key)) return null
        return o.optString(key, "").takeIf { it.isNotEmpty() }
    }

    private fun parseConfig(o: JSONObject): OnevConfig = OnevConfig(
        theme = o.optString("theme", "dark"),
        language = o.optString("language", "id"),
        edge = o.optString("edge", "left"),
        handleWidthDp = o.optDouble("handleWidthDp", 5.0).toFloat(),
        handleHeightDp = o.optDouble("handleHeightDp", 96.0).toFloat(),
        handleOpacity = o.optDouble("handleOpacity", 0.68).toFloat(),
        handlePosition = o.optDouble("handlePosition", 0.5).toFloat(),
        drawerWidthFraction = o.optDouble("drawerWidthFraction", 0.84).toFloat(),
        dockWidthDp = o.optDouble("dockWidthDp", 80.0).toFloat(),
        dimBackground = o.optBoolean("dimBackground", true),
        showLabels = o.optBoolean("showLabels", true),
        haptics = o.optBoolean("haptics", true),
        reduceMotion = o.optBoolean("reduceMotion", false),
        launchMode = o.optString("launchMode", "automatic"),
        freeformWidthFraction = o.optDouble("freeformWidthFraction", 0.62).toFloat(),
        freeformHeightFraction = o.optDouble("freeformHeightFraction", 0.5).toFloat(),
        launchOnBoot = o.optBoolean("launchOnBoot", true),
        openDrawerOnTap = o.optBoolean("openDrawerOnTap", true),
    )

    private fun parseRect(o: JSONObject?): RectState {
        if (o == null) return RectState()
        return RectState(o.optInt("x", 0), o.optInt("y", 0), o.optInt("w", 0), o.optInt("h", 0))
    }

    private fun parseSidebar(o: JSONObject?): SidebarState {
        if (o == null) return SidebarState()
        return SidebarState(
            phase = o.optString("phase", "idle"),
            progress = o.optDouble("progress", 0.0).toFloat(),
            drawerOpen = o.optBoolean("drawerOpen", false),
            handle = parseRect(o.optJSONObject("handle")),
            drawerWidthPx = o.optInt("drawerWidthPx", 0),
            dockWidthPx = o.optInt("dockWidthPx", 0),
        )
    }

    private fun parseStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val result = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val value = array.optString(i, "")
            if (value.isNotEmpty()) result.add(value)
        }
        return result
    }

    private fun parseLauncher(o: JSONObject?): LauncherState {
        if (o == null) return LauncherState()
        val sections = ArrayList<AppSection>()
        val sectionsJson = o.optJSONArray("sections")
        if (sectionsJson != null) {
            for (i in 0 until sectionsJson.length()) {
                val section = sectionsJson.optJSONObject(i) ?: continue
                sections.add(AppSection(section.optString("id", ""), parseStringList(section.optJSONArray("items"))))
            }
        }
        val results = ArrayList<PanelResult>()
        val resultsJson = o.optJSONArray("panelResults")
        if (resultsJson != null) {
            for (i in 0 until resultsJson.length()) {
                val r = resultsJson.optJSONObject(i) ?: continue
                val resultSections = ArrayList<AppSection>()
                val resultSectionsJson = r.optJSONArray("sections")
                if (resultSectionsJson != null) {
                    for (j in 0 until resultSectionsJson.length()) {
                        val section = resultSectionsJson.optJSONObject(j) ?: continue
                        resultSections.add(
                            AppSection(section.optString("id", ""), parseStringList(section.optJSONArray("items")))
                        )
                    }
                }
                results.add(
                    PanelResult(
                        panelId = r.optLong("panelId", 0L),
                        query = r.optString("query", ""),
                        isSearching = r.optBoolean("isSearching", false),
                        sections = resultSections,
                    )
                )
            }
        }
        return LauncherState(
            query = o.optString("query", ""),
            installedQuery = o.optString("installedQuery", ""),
            isSearching = o.optBoolean("isSearching", false),
            sections = sections,
            installedOrder = parseStringList(o.optJSONArray("installedOrder")),
            installedItems = parseStringList(o.optJSONArray("installedItems")),
            favorites = parseStringList(o.optJSONArray("favorites")),
            catalogSize = o.optInt("catalogSize", 0),
            lastLaunched = optStringOrNull(o, "lastLaunched"),
            panelResults = results,
        )
    }

    private fun parseWindows(o: JSONObject?): WindowsState {
        if (o == null) return WindowsState()
        val displayJson = o.optJSONObject("display")
        val display = if (displayJson == null) DisplayState() else DisplayState(
            width = displayJson.optInt("width", 1080),
            height = displayJson.optInt("height", 1920),
            insetLeft = displayJson.optInt("insetLeft", 0),
            insetTop = displayJson.optInt("insetTop", 0),
            insetRight = displayJson.optInt("insetRight", 0),
            insetBottom = displayJson.optInt("insetBottom", 0),
            density = displayJson.optDouble("density", 3.0).toFloat(),
        )
        val panels = ArrayList<PanelState>()
        val panelsJson = o.optJSONArray("panels")
        if (panelsJson != null) {
            for (i in 0 until panelsJson.length()) {
                val p = panelsJson.optJSONObject(i) ?: continue
                panels.add(
                    PanelState(
                        id = p.optLong("id", 0L),
                        title = p.optString("title", "OneV"),
                        x = p.optInt("x", 0),
                        y = p.optInt("y", 0),
                        w = p.optInt("w", 0),
                        h = p.optInt("h", 0),
                        minimized = p.optBoolean("minimized", false),
                    )
                )
            }
        }
        return WindowsState(display, panels)
    }

    private fun parseLaunch(o: JSONObject): LaunchPlan = LaunchPlan(
        packageName = o.optString("package", ""),
        mode = o.optString("mode", "automatic"),
        bounds = parseRect(o.optJSONObject("bounds")),
        workArea = parseRect(o.optJSONObject("workArea")),
    )
}
