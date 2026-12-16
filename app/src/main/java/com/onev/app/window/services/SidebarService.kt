package com.onev.app.window.services

import android.annotation.SuppressLint

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.onev.app.window.DrawerActivity
import com.onev.app.window.MainActivity
import com.onev.app.window.R
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.data.DisplayMetricsReader
import com.onev.app.window.floating.FloatingPanelHost
import com.onev.app.window.i18n.LocaleManager
import com.onev.app.window.i18n.ProvideLocalizedContext
import com.onev.app.window.permissions.PermissionManager
import com.onev.app.window.sidebar.HandleContent
import com.onev.app.window.sidebar.SidebarRuntime
import com.onev.app.window.ui.theme.OnevTheme
import com.onev.app.window.ui.theme.resolveDarkTheme
import kotlin.math.roundToInt

/**
 * Foreground service that owns OneV's overlay windows: the edge handle and the
 * floating launcher panels. It observes [EngineRepository] snapshots on the
 * main thread and mirrors them into WindowManager layout parameters.
 *
 * The service is a best-effort background component: Android and device
 * vendors may stop it at any time (and the user can stop it from the ongoing
 * notification). OneV does not claim otherwise.
 */
class SidebarService :
    Service(),
    LifecycleOwner,
    SavedStateRegistryOwner,
    ViewModelStoreOwner {

    companion object {
        const val ACTION_START = "com.onev.app.window.action.START"
        const val ACTION_STOP = "com.onev.app.window.action.STOP"
        const val ACTION_SHOW_DRAWER = "com.onev.app.window.action.SHOW_DRAWER"

        private const val CHANNEL_ID = "onev_sidebar"
        private const val NOTIFICATION_ID = 1101
        private const val TAG = "SidebarService"
    }

    // ---- Lifecycle plumbing for ComposeView inside overlay windows ----------
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    private lateinit var windowManager: WindowManager
    private lateinit var overlayContext: Context
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var currentLanguage: String = LocaleManager.INDONESIAN

    private var handleView: ComposeView? = null
    private var handleParams: WindowManager.LayoutParams? = null
    private var panelHost: FloatingPanelHost? = null
    private var overlaysReady = false
    private var drawerLaunchPending = false
    private var stopping = false
    private var appOpsWatcher: AppOpsManager.OnOpChangedListener? = null

    private val engineListener: (EngineSnapshot) -> Unit = { snapshot -> applySnapshot(snapshot) }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        windowManager = getSystemService(WindowManager::class.java)
        overlayContext = ContextThemeWrapper(this, R.style.Theme_OneV_Overlay)
        currentLanguage = LocaleManager.normalize(EngineRepository.snapshot.value.config.language)
        createNotificationChannel(currentLanguage)
        // The service can start without any activity (boot receiver), so it
        // reads the display itself before any overlay geometry is computed.
        EngineRepository.setDisplay(DisplayMetricsReader.read(this))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopSidebar()
            return START_NOT_STICKY
        }
        if (!PermissionManager.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission missing; sidebar cannot start")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!ensureForeground()) {
            return START_NOT_STICKY
        }
        ensureOverlays()
        if (action == ACTION_SHOW_DRAWER) {
            EngineRepository.sidebarOpen()
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (overlaysReady) {
            EngineRepository.setDisplay(DisplayMetricsReader.read(this))
        }
    }

    override fun onDestroy() {
        if (overlaysReady) {
            stopping = true
            EngineRepository.removeListener(engineListener)
            stopWatchingOverlayPermission()
            handleView?.let { view ->
                try {
                    windowManager.removeView(view)
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to remove handle window", e)
                }
            }
            handleView = null
            handleParams = null
            panelHost?.removeAll()
            panelHost = null
            overlaysReady = false
            EngineRepository.closeAllPanels()
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        SidebarRuntime.setRunning(false)
        super.onDestroy()
    }

    // ---- Foreground notification -------------------------------------------

    private fun createNotificationChannel(language: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val localized = LocaleManager.localizedContext(this, language)
        val channel = NotificationChannel(
            CHANNEL_ID,
            localized.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = localized.getString(R.string.notification_channel_description)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(language: String): Notification {
        val localized = LocaleManager.localizedContext(this, language)
        val openIntent = Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP,
        )
        val openPending = PendingIntent.getActivity(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(this, SidebarService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_onev)
            .setContentTitle(localized.getString(R.string.notification_title))
            .setContentText(localized.getString(R.string.notification_text))
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, localized.getString(R.string.notification_action_stop), stopPending)
            .build()
    }

    private fun ensureForeground(): Boolean {
        val notification = buildNotification(currentLanguage)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to enter foreground; stopping sidebar", e)
            stopSelf()
            false
        }
    }

    private fun stopSidebar() {
        if (stopping) return
        stopping = true
        if (overlaysReady) {
            EngineRepository.closeAllPanels()
            if (EngineRepository.snapshot.value.sidebar.drawerOpen) {
                EngineRepository.sidebarClose()
            }
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    // ---- Overlay windows ----------------------------------------------------

    private fun ensureOverlays() {
        if (overlaysReady) return
        overlaysReady = true
        stopping = false
        SidebarRuntime.setRunning(true)
        panelHost = FloatingPanelHost(this, this, this, this)
        createHandleWindow()
        EngineRepository.addListener(engineListener)
        watchOverlayPermission()
    }

    /** Expands the narrow visible handle into a usable 28dp touch target. */
    private fun handleWindowRect(snapshot: EngineSnapshot): IntArray {
        val handle = snapshot.sidebar.handle
        val density = resources.displayMetrics.density
        val minTouch = (28f * density).roundToInt().coerceAtLeast(1)
        val screenWidth = snapshot.windows.display.width.coerceAtLeast(1)
        val touchWidth = maxOf(handle.w, minTouch).coerceAtMost(screenWidth)
        val x = if (snapshot.config.isRightEdge) {
            (handle.x + handle.w - touchWidth).coerceAtLeast(0)
        } else {
            handle.x.coerceAtMost((screenWidth - touchWidth).coerceAtLeast(0))
        }
        return intArrayOf(x, handle.y, touchWidth, handle.h.coerceAtLeast(1))
    }

    @SuppressLint("RtlHardcoded") // Engine geometry is in physical pixels from the top-left corner.
    private fun createHandleWindow() {
        val initial = EngineRepository.snapshot.value
        val rect = handleWindowRect(initial)
        val params = WindowManager.LayoutParams(
            rect[2],
            rect[3],
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = rect[0]
            y = rect[1]
            windowAnimations = 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val view = ComposeView(overlayContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(this@SidebarService)
            setViewTreeSavedStateRegistryOwner(this@SidebarService)
            setViewTreeViewModelStoreOwner(this@SidebarService)
            setContent {
                val snapshot by EngineRepository.snapshot.collectAsStateWithLifecycle()
                ProvideLocalizedContext(snapshot.config.language) {
                    val darkTheme = resolveDarkTheme(snapshot.config.theme)
                    OnevTheme(darkTheme = darkTheme) {
                        HandleContent(
                            config = snapshot.config,
                            dragging = snapshot.sidebar.isDragging,
                            drawerWidthPx = snapshot.sidebar.drawerWidthPx.coerceAtLeast(1),
                            handleX = snapshot.sidebar.handle.x,
                            onDragStart = { EngineRepository.sidebarDragStart() },
                            onDrag = { progress -> EngineRepository.sidebarDragUpdate(progress) },
                            onDragEnd = { progress, velocity ->
                                EngineRepository.sidebarDragEnd(progress, velocity)
                            },
                            onTap = { EngineRepository.sidebarOpen() },
                        )
                    }
                }
            }
        }

        try {
            windowManager.addView(view, params)
            handleView = view
            handleParams = params
        } catch (e: Exception) {
            Log.w(TAG, "Unable to add handle window", e)
        }
    }

    private fun applySnapshot(snapshot: EngineSnapshot) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { applySnapshot(snapshot) }
            return
        }
        if (stopping || !overlaysReady) return
        val language = LocaleManager.normalize(snapshot.config.language)
        if (language != currentLanguage) {
            currentLanguage = language
            createNotificationChannel(language)
            runCatching {
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification(language))
            }
        }
        updateHandle(snapshot)
        panelHost?.sync(snapshot)
        val drawerOpen = snapshot.sidebar.drawerOpen
        if (drawerOpen && !drawerLaunchPending) {
            drawerLaunchPending = true
            launchDrawer()
        } else if (!drawerOpen) {
            drawerLaunchPending = false
        }
    }

    private fun updateHandle(snapshot: EngineSnapshot) {
        val view = handleView ?: return
        val params = handleParams ?: return
        val rect = handleWindowRect(snapshot)
        val visibility = if (snapshot.sidebar.drawerOpen) View.INVISIBLE else View.VISIBLE
        val changed = view.visibility != visibility ||
            params.x != rect[0] ||
            params.y != rect[1] ||
            params.width != rect[2] ||
            params.height != rect[3]
        if (!changed) return
        view.visibility = visibility
        params.x = rect[0]
        params.y = rect[1]
        params.width = rect[2]
        params.height = rect[3]
        try {
            windowManager.updateViewLayout(view, params)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to update handle window", e)
        }
    }

    private fun launchDrawer() {
        @Suppress("DEPRECATION")
        val intent = Intent(this, DrawerActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to launch drawer activity", e)
            drawerLaunchPending = false
            mainHandler.post { EngineRepository.sidebarClose() }
        }
    }

    private fun watchOverlayPermission() {
        val appOps = getSystemService(AppOpsManager::class.java) ?: return
        val listener = AppOpsManager.OnOpChangedListener { _, _ ->
            val granted = runCatching { Settings.canDrawOverlays(this) }.getOrDefault(false)
            if (!granted) {
                Log.i(TAG, "Overlay permission revoked; stopping sidebar")
                stopSidebar()
            }
        }
        try {
            appOps.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, listener)
            appOpsWatcher = listener
        } catch (e: Exception) {
            Log.w(TAG, "Unable to watch overlay permission", e)
        }
    }

    private fun stopWatchingOverlayPermission() {
        val appOps = getSystemService(AppOpsManager::class.java) ?: return
        val watcher = appOpsWatcher ?: return
        appOpsWatcher = null
        runCatching { appOps.stopWatchingMode(watcher) }
    }
}
