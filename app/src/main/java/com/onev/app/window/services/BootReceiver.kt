package com.onev.app.window.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.permissions.PermissionManager
import com.onev.app.window.sidebar.SidebarController

/**
 * Restores the sidebar after a reboot or app update, but only when the user
 * has enabled "Launch on boot" and overlay access is still granted. Starting a
 * foreground service from the background can be refused by the OS; failures
 * are swallowed so boot is never disrupted.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        runCatching {
            val config = EngineRepository.snapshot.value.config
            if (!config.launchOnBoot) return
            if (!PermissionManager.canDrawOverlays(context)) return
            SidebarController.start(context)
        }.onFailure { Log.w("BootReceiver", "Unable to restore sidebar", it) }
    }
}
