package com.onev.app.window.data

import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowInsets
import android.view.WindowManager
import com.onev.app.window.core.DisplayState

/**
 * Reads the display geometry and system insets so the Rust engine can lay out
 * the edge handle and floating panels without overlapping system bars.
 *
 * API 30+ uses `maximumWindowMetrics`, which is valid from any context
 * (activity or service) and describes the full display an overlay window can
 * occupy. Older versions fall back to `getRealMetrics` plus framework dimens.
 */
object DisplayMetricsReader {

    fun read(context: Context): DisplayState {
        val windowManager = context.getSystemService(WindowManager::class.java)
            ?: return DisplayState()
        val density = context.resources.displayMetrics.density
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val state = runCatching {
                val metrics = windowManager.maximumWindowMetrics
                val bounds = metrics.bounds
                val insets = metrics.windowInsets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
                )
                DisplayState(
                    width = bounds.width(),
                    height = bounds.height(),
                    insetLeft = insets.left,
                    insetTop = insets.top,
                    insetRight = insets.right,
                    insetBottom = insets.bottom,
                    density = density,
                )
            }.getOrNull()
            if (state != null && state.width > 0 && state.height > 0) return state
        }
        return readLegacy(windowManager, context.resources, density)
    }

    @Suppress("DEPRECATION")
    private fun readLegacy(windowManager: WindowManager, resources: Resources, density: Float): DisplayState {
        val dm = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(dm)
        val top = dimenPx(resources, "status_bar_height")
        val bottom = if (hasNavigationBar(resources)) dimenPx(resources, "navigation_bar_height") else 0
        return DisplayState(
            width = dm.widthPixels,
            height = dm.heightPixels,
            insetLeft = 0,
            insetTop = top,
            insetRight = 0,
            insetBottom = bottom,
            density = if (dm.density > 0f) dm.density else density,
        )
    }

    private fun dimenPx(resources: Resources, name: String): Int {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    private fun hasNavigationBar(resources: Resources): Boolean {
        val id = resources.getIdentifier("config_showNavigationBar", "bool", "android")
        if (id > 0) return resources.getBoolean(id)
        // Devices without the framework flag usually use gesture navigation.
        return false
    }
}
