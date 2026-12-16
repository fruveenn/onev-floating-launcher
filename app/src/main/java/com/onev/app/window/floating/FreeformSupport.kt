package com.onev.app.window.floating

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log

enum class FreeformCapability {
    /** The system reports freeform window management and the device is not low-RAM. */
    SUPPORTED,
    /** The system does not report the freeform feature. OneV still sends public launch bounds, but the system may ignore them. */
    NOT_REPORTED,
    /** Low-RAM devices disable freeform multi-window even when the feature flag exists. */
    LOW_RAM,
}

data class FreeformReport(
    val capability: FreeformCapability,
    val featureReported: Boolean,
    val lowRam: Boolean,
    /** `PackageManager.FEATURE_PICTURE_IN_PICTURE`, reported independently of freeform. */
    val pictureInPicture: Boolean = false,
    /**
     * Value of the AOSP developer setting `enable_freeform_support` if it can
     * be read on this device, otherwise null (unknown/unreadable). This is a
     * diagnostic hint only: many OEM builds (e.g. XOS) ignore it.
     */
    val freeformDeveloperOption: Boolean? = null,
    /** Value of `force_resizable_activities` if readable, otherwise null. */
    val forceResizableActivities: Boolean? = null,
) {
    /**
     * A documented `ActivityOptions.setLaunchBounds` request is still sent for
     * [FreeformCapability.NOT_REPORTED]: some Android 11/OEM builds only expose
     * freeform after a developer option is enabled and never flip the package
     * feature flag. The system safely ignores bounds when freeform is absent.
     * Low-RAM devices disable multi-window entirely, so no request is sent.
     */
    val canRequestFreeform: Boolean get() = capability != FreeformCapability.LOW_RAM

    /**
     * Best-effort expectation, never a guarantee. False means the device does
     * not even advertise freeform support (or is low-RAM), so a public
     * launch-bounds request is very likely to be ignored and the app will open
     * full screen. Even when true, the OEM can still ignore the request.
     */
    val freeformReportedBySystem: Boolean get() = capability == FreeformCapability.SUPPORTED
}

/**
 * Device capability detection for freeform windows using only public Android
 * APIs. The report is diagnostic: the system remains the final authority on
 * whether `ActivityOptions.setLaunchBounds` produces a floating window.
 */
object FreeformSupport {

    private const val TAG = "FreeformSupport"
    private const val KEY_ENABLE_FREEFORM = "enable_freeform_support"
    private const val KEY_FORCE_RESIZABLE = "force_resizable_activities"

    fun classify(
        featureReported: Boolean,
        lowRam: Boolean,
        pictureInPicture: Boolean = false,
        freeformDeveloperOption: Boolean? = null,
        forceResizableActivities: Boolean? = null,
    ): FreeformReport {
        val capability = when {
            lowRam -> FreeformCapability.LOW_RAM
            featureReported -> FreeformCapability.SUPPORTED
            else -> FreeformCapability.NOT_REPORTED
        }
        return FreeformReport(
            capability = capability,
            featureReported = featureReported,
            lowRam = lowRam,
            pictureInPicture = pictureInPicture,
            freeformDeveloperOption = freeformDeveloperOption,
            forceResizableActivities = forceResizableActivities,
        )
    }

    fun detect(context: Context): FreeformReport {
        val appContext = context.applicationContext ?: context
        val packageManager = runCatching { appContext.packageManager }.getOrNull()

        val freeformFeature = runCatching {
            packageManager?.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT) == true
        }.onFailure {
            Log.w(TAG, "Unable to query FEATURE_FREEFORM_WINDOW_MANAGEMENT", it)
        }.getOrDefault(false)

        val pictureInPicture = runCatching {
            packageManager?.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) == true
        }.onFailure {
            Log.w(TAG, "Unable to query FEATURE_PICTURE_IN_PICTURE", it)
        }.getOrDefault(false)

        val lowRam = runCatching {
            val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            activityManager?.isLowRamDevice == true
        }.onFailure {
            Log.w(TAG, "Unable to query ActivityManager.isLowRamDevice", it)
        }.getOrDefault(false)

        val freeformDevOption = readGlobalFlag(appContext, KEY_ENABLE_FREEFORM)
        val forceResizable = readGlobalFlag(appContext, KEY_FORCE_RESIZABLE)

        val report = classify(
            featureReported = freeformFeature,
            lowRam = lowRam,
            pictureInPicture = pictureInPicture,
            freeformDeveloperOption = freeformDevOption,
            forceResizableActivities = forceResizable,
        )
        Log.i(
            TAG,
            "Capability: capability=${report.capability} freeformFeature=$freeformFeature " +
                "pip=$pictureInPicture lowRam=$lowRam freeformDevOption=$freeformDevOption " +
                "forceResizable=$forceResizable android=${Build.VERSION.RELEASE} api=${Build.VERSION.SDK_INT} " +
                "device=${Build.MANUFACTURER}/${Build.MODEL}",
        )
        return report
    }

    /**
     * Reads an AOSP global setting through the public `Settings.Global` API.
     * Some OEM builds hide or restrict these keys, so any failure maps to null
     * (unknown) and never propagates to the UI.
     */
    private fun readGlobalFlag(context: Context, key: String): Boolean? = runCatching {
        val value = Settings.Global.getInt(context.contentResolver, key, -1)
        if (value == -1) null else value != 0
    }.onFailure {
        Log.d(TAG, "Unable to read global setting $key", it)
    }.getOrNull()
}
