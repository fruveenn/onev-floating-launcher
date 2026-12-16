package com.onev.app.window.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies the Kotlin decoder against the JSON shapes produced by the Rust engine. */
class EngineJsonTest {

    @Test
    fun parsesFullSnapshotWithCamelCaseFields() {
        val raw = """
            {
              "version": 1,
              "engineVersion": "0.1.0",
              "config": {
                "theme": "light", "language": "en", "edge": "right",
                "handleWidthDp": 5.5, "handleHeightDp": 96.0, "handleOpacity": 0.75,
                "handlePosition": 0.25, "drawerWidthFraction": 0.9, "dockWidthDp": 84.0,
                "dimBackground": false, "showLabels": false, "haptics": false,
                "reduceMotion": true, "launchMode": "split",
                "freeformWidthFraction": 0.5, "freeformHeightFraction": 0.6,
                "launchOnBoot": false, "openDrawerOnTap": false
              },
              "sidebar": {
                "phase": "dragging", "progress": 0.4, "drawerOpen": false,
                "handle": {"x": 12, "y": 300, "w": 120, "h": 240},
                "drawerWidthPx": 972, "dockWidthPx": 252
              },
              "launcher": {
                "query": "ca", "installedQuery": "no", "isSearching": true,
                "sections": [{"id": "results", "items": ["com.example.calc"]}],
                "installedOrder": ["com.example.notes", "com.example.clock"],
                "installedItems": ["com.example.notes"],
                "favorites": ["com.example.clock"],
                "catalogSize": 2, "lastLaunched": "com.example.clock",
                "panelResults": [
                  {
                    "panelId": 3, "query": "cl", "isSearching": true,
                    "sections": [{"id": "results", "items": ["com.example.clock"]}]
                  }
                ]
              },
              "windows": {
                "display": {
                  "width": 1080, "height": 2400,
                  "insetLeft": 0, "insetTop": 84, "insetRight": 0, "insetBottom": 120,
                  "density": 3.0
                },
                "panels": [
                  {"id": 3, "title": "OneV 2", "x": 100, "y": 200, "w": 700, "h": 900, "minimized": false}
                ]
              },
              "launch": {
                "package": "com.example.calc", "mode": "freeform",
                "bounds": {"x": 205, "y": 649, "w": 670, "h": 1098},
                "workArea": {"x": 0, "y": 84, "w": 1080, "h": 2196}
              }
            }
        """.trimIndent()

        val snap = EngineJson.parseSnapshot(raw)

        assertEquals(1, snap.version)
        assertEquals("0.1.0", snap.engineVersion)
        assertNull(snap.error)

        val config = snap.config
        assertEquals("light", config.theme)
        assertEquals("en", config.language)
        assertTrue(config.isRightEdge)
        assertEquals(5.5f, config.handleWidthDp, 0.001f)
        assertEquals(96f, config.handleHeightDp, 0.001f)
        assertEquals(84f, config.dockWidthDp, 0.001f)
        assertEquals(0.75f, config.handleOpacity, 0.001f)
        assertEquals(0.25f, config.handlePosition, 0.001f)
        assertEquals(0.9f, config.drawerWidthFraction, 0.001f)
        assertFalse(config.dimBackground)
        assertFalse(config.showLabels)
        assertFalse(config.haptics)
        assertTrue(config.reduceMotion)
        assertEquals("split", config.launchMode)
        assertEquals(0.5f, config.freeformWidthFraction, 0.001f)
        assertEquals(0.6f, config.freeformHeightFraction, 0.001f)
        assertFalse(config.launchOnBoot)
        assertFalse(config.openDrawerOnTap)

        val sidebar = snap.sidebar
        assertEquals("dragging", sidebar.phase)
        assertTrue(sidebar.isDragging)
        assertEquals(0.4f, sidebar.progress, 0.001f)
        assertFalse(sidebar.drawerOpen)
        assertEquals(RectState(12, 300, 120, 240), sidebar.handle)
        assertEquals(972, sidebar.drawerWidthPx)
        assertEquals(252, sidebar.dockWidthPx)

        val launcher = snap.launcher
        assertEquals("ca", launcher.query)
        assertEquals("no", launcher.installedQuery)
        assertTrue(launcher.isSearching)
        assertEquals(listOf(AppSection("results", listOf("com.example.calc"))), launcher.sections)
        assertEquals(listOf("com.example.notes", "com.example.clock"), launcher.installedOrder)
        assertEquals(listOf("com.example.notes"), launcher.installedItems)
        assertEquals(listOf("com.example.clock"), launcher.favorites)
        assertEquals(2, launcher.catalogSize)
        assertEquals("com.example.clock", launcher.lastLaunched)
        assertEquals(1, launcher.panelResults.size)
        val panelResult = launcher.panelResults[0]
        assertEquals(3L, panelResult.panelId)
        assertEquals("cl", panelResult.query)
        assertTrue(panelResult.isSearching)
        assertEquals(listOf("com.example.clock"), panelResult.sections[0].items)

        val windows = snap.windows
        assertEquals(1080, windows.display.width)
        assertEquals(2400, windows.display.height)
        assertEquals(84, windows.display.insetTop)
        assertEquals(120, windows.display.insetBottom)
        assertEquals(3f, windows.display.density, 0.001f)
        assertEquals(1, windows.panels.size)
        val panel = windows.panels[0]
        assertEquals(3L, panel.id)
        assertEquals("OneV 2", panel.title)
        assertEquals(100, panel.x)
        assertEquals(200, panel.y)
        assertEquals(700, panel.w)
        assertEquals(900, panel.h)
        assertFalse(panel.minimized)

        val plan = snap.launch
        assertNotNull(plan)
        plan!!
        assertEquals("com.example.calc", plan.packageName)
        assertEquals("freeform", plan.mode)
        assertEquals(RectState(205, 649, 670, 1098), plan.bounds)
        assertEquals(RectState(0, 84, 1080, 2196), plan.workArea)
    }

    @Test
    fun parsesErrorOnlySnapshotWithDefaults() {
        val snap = EngineJson.parseSnapshot("{\"error\":\"engine unavailable\"}")
        assertEquals("engine unavailable", snap.error)
        assertNull(snap.launch)
        assertEquals("dark", snap.config.theme)
        assertEquals("id", snap.config.language)
        assertEquals("left", snap.config.edge)
        assertEquals(5f, snap.config.handleWidthDp, 0.001f)
        assertEquals(96f, snap.config.handleHeightDp, 0.001f)
        assertEquals(80f, snap.config.dockWidthDp, 0.001f)
        assertEquals("automatic", snap.config.launchMode)
        assertTrue(snap.launcher.sections.isEmpty())
        assertTrue(snap.windows.panels.isEmpty())
        assertEquals("idle", snap.sidebar.phase)
    }

    @Test
    fun emptyErrorStringIsTreatedAsNoError() {
        val snap = EngineJson.parseSnapshot("{\"error\":\"\"}")
        assertNull(snap.error)
    }

    @Test
    fun configAndDisplaySerializeWithEngineKeyNames() {
        val config = OnevConfig().toJson()
        assertTrue(config.has("handleWidthDp"))
        assertTrue(config.has("language"))
        assertTrue(config.has("dockWidthDp"))
        assertEquals("id", config.getString("language"))
        assertTrue(config.has("drawerWidthFraction"))
        assertTrue(config.has("freeformWidthFraction"))
        assertTrue(config.has("launchOnBoot"))
        assertTrue(config.has("openDrawerOnTap"))
        assertFalse(config.has("handle_width_dp"))

        // A config round-trip through the engine JSON shape stays stable.
        val parsed = EngineJson.parseSnapshot(
            JSONObject()
                .put("config", config)
                .put("engineVersion", "0.1.0")
                .toString(),
        )
        assertEquals(OnevConfig(), parsed.config)

        val display = DisplayState(
            width = 1080,
            height = 2400,
            insetLeft = 10,
            insetTop = 84,
            insetRight = 12,
            insetBottom = 120,
            density = 3f,
        ).toJson()
        assertEquals(1080, display.getInt("width"))
        assertEquals(2400, display.getInt("height"))
        assertEquals(10, display.getInt("insetLeft"))
        assertEquals(84, display.getInt("insetTop"))
        assertEquals(12, display.getInt("insetRight"))
        assertEquals(120, display.getInt("insetBottom"))
        assertEquals(3.0, display.getDouble("density"), 0.0001)
    }
}
