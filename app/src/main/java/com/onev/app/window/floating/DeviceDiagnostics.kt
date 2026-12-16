package com.onev.app.window.floating

import android.os.Build
import com.onev.app.window.permissions.PermissionStatus

/**
 * Actual runtime device values shown on the Permissions & compatibility screen.
 * Every field comes from the platform at runtime; nothing is hardcoded for a
 * particular manufacturer or model. Blank build values stay blank so the UI can
 * render a localized "Tidak diketahui" / "Unknown" instead of inventing data.
 */
data class DeviceDiagnostics(
    val androidVersion: String,
    val manufacturer: String,
    val model: String,
    val apiLevel: Int,
    val freeformFeature: Boolean,
    val pictureInPicture: Boolean,
    val lowRam: Boolean,
    val freeformDeveloperOption: Boolean?,
    val forceResizableActivities: Boolean?,
    val splitScreenCapable: Boolean,
    val writeSecureSettingsGranted: Boolean,
    val overlayGranted: Boolean,
    val notificationsGranted: Boolean,
    val foregroundServiceRunning: Boolean,
)

object DeviceDiagnosticsReader {

    /** Build.* values are platform types and can theoretically be null/blank on odd ROMs. */
    fun sanitize(raw: String?): String = raw?.trim().orEmpty()

    fun from(
        report: FreeformReport,
        androidVersion: String?,
        manufacturer: String?,
        model: String?,
        apiLevel: Int,
        splitScreenCapable: Boolean = false,
        writeSecureSettingsGranted: Boolean = false,
        overlayGranted: Boolean = false,
        notificationsGranted: Boolean = false,
        foregroundServiceRunning: Boolean = false,
    ): DeviceDiagnostics = DeviceDiagnostics(
        androidVersion = sanitize(androidVersion),
        manufacturer = sanitize(manufacturer),
        model = sanitize(model),
        apiLevel = apiLevel,
        freeformFeature = report.featureReported,
        pictureInPicture = report.pictureInPicture,
        lowRam = report.lowRam,
        freeformDeveloperOption = report.freeformDeveloperOption,
        forceResizableActivities = report.forceResizableActivities,
        splitScreenCapable = splitScreenCapable,
        writeSecureSettingsGranted = writeSecureSettingsGranted,
        overlayGranted = overlayGranted,
        notificationsGranted = notificationsGranted,
        foregroundServiceRunning = foregroundServiceRunning,
    )

    fun read(
        report: FreeformReport,
        split: SplitScreenReport,
        permissionStatus: PermissionStatus,
        foregroundServiceRunning: Boolean,
        writeSecureSettingsGranted: Boolean,
    ): DeviceDiagnostics = from(
        report = report,
        androidVersion = Build.VERSION.RELEASE,
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        apiLevel = Build.VERSION.SDK_INT,
        splitScreenCapable = split.capable,
        writeSecureSettingsGranted = writeSecureSettingsGranted,
        overlayGranted = permissionStatus.overlayGranted,
        notificationsGranted = permissionStatus.notificationsGranted,
        foregroundServiceRunning = foregroundServiceRunning,
    )
}
