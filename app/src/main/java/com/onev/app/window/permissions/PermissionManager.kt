package com.onev.app.window.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

data class PermissionStatus(
    val overlayGranted: Boolean,
    val notificationsRequired: Boolean,
    val notificationsGranted: Boolean,
    val ignoringBatteryOptimizations: Boolean,
)

object PermissionManager {

    private const val TAG = "PermissionManager"

    fun notificationsRequired(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun canDrawOverlays(context: Context): Boolean = runCatching {
        Settings.canDrawOverlays(context.applicationContext ?: context)
    }.onFailure {
        Log.w(TAG, "Unable to query overlay permission", it)
    }.getOrDefault(false)

    fun notificationsGranted(context: Context): Boolean = runCatching {
        val appContext = context.applicationContext ?: context
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(appContext).areNotificationsEnabled()
        }
    }.onFailure {
        Log.w(TAG, "Unable to query notification permission", it)
    }.getOrDefault(false)

    fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
        val appContext = context.applicationContext ?: context
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) == true
    }.onFailure {
        Log.w(TAG, "Unable to query battery optimization status", it)
    }.getOrDefault(false)

    fun read(context: Context): PermissionStatus = PermissionStatus(
        overlayGranted = canDrawOverlays(context),
        notificationsRequired = notificationsRequired(),
        notificationsGranted = notificationsGranted(context),
        ignoringBatteryOptimizations = isIgnoringBatteryOptimizations(context),
    )

    fun overlaySettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    // ACTION_APP_NOTIFICATION_SETTINGS is available from API 26, which is our minSdk.
    fun appNotificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun batteryOptimizationSettingsIntent(): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    /** Public developer-settings screen; OEMs may hide freeform toggles or omit the screen. */
    fun developerSettingsIntent(): Intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)

    fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    fun settingsHomeIntent(): Intent = Intent(Settings.ACTION_SETTINGS)

    /**
     * Opens a system settings screen with a safe fallback chain:
     * primary intent -> app details -> system settings home.
     * Every step checks resolution and is wrapped against
     * ActivityNotFoundException / SecurityException / IllegalStateException /
     * any other runtime failure, so an unavailable OEM settings page can never
     * crash the app. Returns false only when no settings screen could be opened.
     */
    fun openSettings(context: Context, primary: Intent): Boolean {
        val appContext = context.applicationContext ?: context
        val candidates = listOf(
            primary,
            appDetailsIntent(context),
            settingsHomeIntent(),
        ).distinctBy { intent -> "${intent.action}|${intent.data}" }

        val index = SafeLaunch.openFirstAvailable(
            candidates = candidates,
            canResolve = { intent ->
                runCatching {
                    intent.resolveActivity(appContext.packageManager) != null
                }.onFailure {
                    Log.w(TAG, "Unable to resolve settings intent ${intent.action}", it)
                }.getOrDefault(false)
            },
            start = { intent ->
                appContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            onFailure = { intent, error ->
                Log.w(TAG, "Settings intent ${intent.action} failed, trying fallback", error)
            },
        )
        if (index < 0) {
            Log.e(TAG, "No settings screen available for intent ${primary.action}")
            return false
        }
        if (index > 0) {
            Log.i(TAG, "Opened fallback settings screen (index=$index) for ${primary.action}")
        }
        return true
    }
}
