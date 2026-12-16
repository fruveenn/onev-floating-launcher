package com.onev.app.window.sidebar

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.permissions.PermissionManager
import com.onev.app.window.services.SidebarService

/**
 * Platform entry points for starting/stopping the foreground sidebar service.
 * Permission checks happen before any service is started; callers explain the
 * permission to the user before sending them to system settings.
 */
object SidebarController {

    private const val TAG = "SidebarController"

    /** Starts the foreground sidebar service. Returns false when overlay access is missing. */
    fun start(context: Context): Boolean {
        if (!PermissionManager.canDrawOverlays(context)) return false
        val intent = Intent(context, SidebarService::class.java).setAction(SidebarService.ACTION_START)
        return try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start sidebar service", e)
            false
        }
    }

    fun stop(context: Context) {
        runCatching {
            context.stopService(Intent(context, SidebarService::class.java))
        }
    }

    /**
     * Opens the drawer, starting the sidebar service first when needed. The
     * engine's sidebarOpen event is what the service observes to present the
     * drawer activity, so both fresh starts and already-running services work.
     */
    fun openDrawer(context: Context): Boolean {
        if (!PermissionManager.canDrawOverlays(context)) return false
        val wasRunning = SidebarRuntime.running.value
        EngineRepository.sidebarOpen()
        if (wasRunning) return true
        val intent = Intent(context, SidebarService::class.java).setAction(SidebarService.ACTION_SHOW_DRAWER)
        return try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start sidebar service for drawer", e)
            EngineRepository.sidebarClose()
            false
        }
    }
}
