package com.onev.app.window.floating

import android.annotation.SuppressLint

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.onev.app.window.R
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.core.PanelState
import com.onev.app.window.data.AppCatalog
import com.onev.app.window.i18n.ProvideLocalizedContext
import com.onev.app.window.launcher.LauncherPanel
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevTheme
import com.onev.app.window.ui.theme.resolveDarkTheme
import kotlin.math.roundToInt

/**
 * Hosts OneV's own floating launcher panels as `TYPE_APPLICATION_OVERLAY`
 * windows. These are the only windows OneV can move, resize, minimize and
 * close; windows owned by other applications are controlled by the system.
 *
 * All geometry comes from the Rust engine snapshot (pixels, already clamped
 * to the display work area). This class only mirrors the snapshot into
 * `WindowManager.LayoutParams` and removes views whose panel disappeared.
 */
class FloatingPanelHost(
    context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val savedStateRegistryOwner: SavedStateRegistryOwner,
    private val viewModelStoreOwner: ViewModelStoreOwner,
) {

    private val appContext: Context = context.applicationContext
    private val windowManager: WindowManager? = appContext.getSystemService(WindowManager::class.java)
    private val themedContext: Context = ContextThemeWrapper(appContext, R.style.Theme_OneV_Overlay)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windows = HashMap<Long, PanelWindow>()

    private class PanelWindow(
        val root: PanelRoot,
        val params: WindowManager.LayoutParams,
        var minimized: Boolean,
    )

    /** Root view that turns the back key and outside touches into panel actions. */
    private class PanelRoot(context: Context) : FrameLayout(context) {
        var onBackPressed: (() -> Unit)? = null
        var onOutsideTouch: (() -> Unit)? = null

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                onBackPressed?.invoke()
                return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_DOWN) {
                // Swallow the down event so no default handling reaches the system.
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                performClick()
                onOutsideTouch?.invoke()
                return true
            }
            return super.onTouchEvent(event)
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }

    /** Mirrors the engine's panel list into overlay windows. Must run on the main thread. */
    fun sync(snapshot: EngineSnapshot) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { sync(snapshot) }
            return
        }
        val panels = snapshot.windows.panels
        val alive = panels.map { it.id }.toSet()

        val iterator = windows.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in alive) {
                removeView(entry.value)
                iterator.remove()
            }
        }
        for (panel in panels) {
            val existing = windows[panel.id]
            if (existing == null) addPanel(panel) else updatePanel(existing, panel)
        }
    }

    fun removeAll() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { removeAll() }
            return
        }
        val values = windows.values.toList()
        windows.clear()
        for (window in values) removeView(window)
    }

    private fun flagsFor(minimized: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        if (minimized) flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        return flags
    }

    @Suppress("DEPRECATION") // adjustResize is still the supported way to resize overlay windows for the IME.
    @SuppressLint("RtlHardcoded") // Engine geometry is in physical pixels from the top-left corner.
    private fun addPanel(panel: PanelState) {
        val wm = windowManager ?: return
        val root = PanelRoot(themedContext)
        val params = WindowManager.LayoutParams(
            panel.w.coerceAtLeast(1),
            panel.h.coerceAtLeast(1),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flagsFor(panel.minimized),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = panel.x
            y = panel.y
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        root.onBackPressed = { EngineRepository.closePanel(panel.id) }
        root.onOutsideTouch = { hideIme(root) }

        // View-tree owners must be available before the ComposeView attaches.
        root.setViewTreeLifecycleOwner(lifecycleOwner)
        root.setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
        root.setViewTreeViewModelStoreOwner(viewModelStoreOwner)

        val composeView = ComposeView(themedContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { PanelComposeContent(panelId = panel.id) }
        }
        root.addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        try {
            wm.addView(root, params)
            windows[panel.id] = PanelWindow(root, params, panel.minimized)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to add panel window ${panel.id}", e)
        }
    }

    private fun updatePanel(window: PanelWindow, panel: PanelState) {
        val wm = windowManager ?: return
        val nextFlags = flagsFor(panel.minimized)
        val changed = window.params.flags != nextFlags ||
            window.params.x != panel.x ||
            window.params.y != panel.y ||
            window.params.width != panel.w ||
            window.params.height != panel.h
        if (!changed) return
        if (panel.minimized && !window.minimized) hideIme(window.root)
        window.params.flags = nextFlags
        window.params.x = panel.x
        window.params.y = panel.y
        window.params.width = panel.w
        window.params.height = panel.h
        window.minimized = panel.minimized
        try {
            wm.updateViewLayout(window.root, window.params)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to update panel window ${panel.id}", e)
        }
    }

    private fun removeView(window: PanelWindow) {
        try {
            windowManager?.removeView(window.root)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to remove panel window", e)
        }
    }

    private fun hideIme(root: View) {
        val imm = appContext.getSystemService(InputMethodManager::class.java) ?: return
        try {
            imm.hideSoftInputFromWindow(root.windowToken, 0)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to hide keyboard", e)
        }
        root.findFocus()?.clearFocus()
    }

    companion object {
        private const val TAG = "FloatingPanelHost"
    }
}

@Composable
private fun PanelComposeContent(panelId: Long) {
    val snapshot by EngineRepository.snapshot.collectAsStateWithLifecycle()
    val appsByPackage by AppCatalog.byPackage.collectAsStateWithLifecycle()
    ProvideLocalizedContext(snapshot.config.language) {
        val darkTheme = resolveDarkTheme(snapshot.config.theme)
        OnevTheme(darkTheme = darkTheme) {
            val panel = snapshot.windows.panels.firstOrNull { it.id == panelId } ?: return@OnevTheme
            val result = snapshot.launcher.panelResults.firstOrNull { it.panelId == panelId }
            val context = androidx.compose.ui.platform.LocalContext.current
            var errorMessage by remember { mutableStateOf<String?>(null) }
            val gripColor = OnevDesign.colors.muted

            Box(Modifier.fillMaxSize()) {
                LauncherPanel(
                    snapshot = snapshot,
                    appsByPackage = appsByPackage,
                    title = panel.title,
                    minimized = panel.minimized,
                    headerModifier = Modifier.pointerInput(panelId, panel.minimized) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                EngineRepository.movePanel(
                                    panelId,
                                    dragAmount.x.roundToInt(),
                                    dragAmount.y.roundToInt(),
                                )
                            },
                            onDragEnd = { EngineRepository.endPanelMove(panelId) },
                            onDragCancel = { EngineRepository.endPanelMove(panelId) },
                        )
                    },
                    onQueryChange = { query -> EngineRepository.setPanelQuery(panelId, query) },
                    onLaunch = { packageName ->
                        errorMessage = null
                        val outcome = LaunchCoordinator.launch(context, packageName)
                        if (!outcome.launched) {
                            errorMessage = outcome.message
                        } else if (outcome.showNotice) {
                            Toast.makeText(context, outcome.message, Toast.LENGTH_SHORT).show()
                        }
                    },
                    onMinimize = { EngineRepository.minimizePanel(panelId) },
                    onRestore = { EngineRepository.restorePanel(panelId) },
                    onClose = { EngineRepository.closePanel(panelId) },
                    errorMessage = errorMessage,
                    sections = result?.sections ?: emptyList(),
                    query = result?.query ?: "",
                    isSearching = result?.isSearching ?: false,
                )

                if (!panel.minimized) {
                    // Bottom-end resize grip: drag to resize via the engine.
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(30.dp)
                            .pointerInput(panelId) {
                                detectDragGestures(
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        EngineRepository.resizePanel(
                                            panelId,
                                            dragAmount.x.roundToInt(),
                                            dragAmount.y.roundToInt(),
                                        )
                                    },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(14.dp)) {
                            val stroke = 1.5.dp.toPx()
                            val w = size.width
                            drawLine(
                                color = gripColor,
                                start = Offset(w * 0.3f, w),
                                end = Offset(w, w * 0.3f),
                                strokeWidth = stroke,
                            )
                            drawLine(
                                color = gripColor,
                                start = Offset(w * 0.65f, w),
                                end = Offset(w, w * 0.65f),
                                strokeWidth = stroke,
                            )
                        }
                    }
                }
            }
        }
    }
}
