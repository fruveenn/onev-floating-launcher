package com.onev.app.window.floating

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.onev.app.window.core.RectState

/** User-selected window mode, persisted by the Rust engine as `launchMode`. */
enum class LaunchMode(val wire: String) {
    AUTOMATIC("automatic"),
    FREEFORM("freeform"),
    SPLIT("split"),
    NORMAL("normal"),
    ;

    companion object {
        fun fromWire(raw: String?): LaunchMode =
            entries.firstOrNull { it.wire == raw } ?: AUTOMATIC
    }
}

/** Concrete launch strategy chosen for one launch after capability detection. */
enum class LaunchTarget {
    FREEFORM,
    SPLIT,
    NORMAL,
}

/**
 * Split-screen capability as far as public APIs allow. Android has no
 * `FEATURE_SPLIT_SCREEN` constant, so the documented signals are used:
 * multi-window exists from API 24 and low-RAM devices may disable it.
 * This is a best-effort heuristic, not a guarantee.
 */
data class SplitScreenReport(
    val apiLevel: Int,
    val lowRam: Boolean,
    val capable: Boolean,
)

object SplitScreenSupport {

    private const val TAG = "SplitScreenSupport"

    fun classify(apiLevel: Int, lowRam: Boolean): SplitScreenReport = SplitScreenReport(
        apiLevel = apiLevel,
        lowRam = lowRam,
        capable = apiLevel >= Build.VERSION_CODES.N && !lowRam,
    )

    fun detect(context: Context): SplitScreenReport {
        val appContext = context.applicationContext ?: context
        val lowRam = runCatching {
            val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            activityManager?.isLowRamDevice == true
        }.onFailure {
            Log.w(TAG, "Unable to query ActivityManager.isLowRamDevice", it)
        }.getOrDefault(false)
        val report = classify(Build.VERSION.SDK_INT, lowRam)
        Log.i(
            TAG,
            "Split-screen capability: api=${report.apiLevel} lowRam=${report.lowRam} capable=${report.capable}",
        )
        return report
    }
}

/** Public intent flags used for each launch strategy, kept pure for unit tests. */
object LaunchIntentFlags {

    /** Normal launch: a new task, resetting an existing task if needed. */
    fun normal(): Int =
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED

    /**
     * Freeform launch: a fresh isolated task so Android does not reuse an
     * existing full-screen task and discard the requested bounds.
     */
    fun isolatedTask(): Int =
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK

    /**
     * Split-screen request. LAUNCH_ADJACENT (API 24+) asks the system to place
     * the activity next to the current task; it only works from multi-window.
     */
    fun split(): Int =
        isolatedTask() or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
}

/**
 * Defensive validation of the launch bounds computed by the Rust engine.
 * The engine already clamps to the work area (display minus system-bar insets);
 * this layer rejects non-positive/oversized rectangles before they reach
 * `ActivityOptions.setLaunchBounds`, which requires positive bounds.
 */
object LaunchBounds {

    fun sanitize(bounds: RectState, workArea: RectState): RectState? {
        if (workArea.w <= 0 || workArea.h <= 0) return null
        if (bounds.w <= 0 || bounds.h <= 0) return null

        val waLeft = workArea.x.toLong()
        val waTop = workArea.y.toLong()
        val waRight = waLeft + workArea.w.toLong()
        val waBottom = waTop + workArea.h.toLong()

        val left = bounds.x.toLong().coerceIn(waLeft, waRight - 1)
        val top = bounds.y.toLong().coerceIn(waTop, waBottom - 1)
        val right = (bounds.x.toLong() + bounds.w.toLong()).coerceIn(left + 1, waRight)
        val bottom = (bounds.y.toLong() + bounds.h.toLong()).coerceIn(top + 1, waBottom)

        val w = (right - left).toInt()
        val h = (bottom - top).toInt()
        if (w <= 0 || h <= 0) return null
        return RectState(left.toInt(), top.toInt(), w, h)
    }

    fun isValid(bounds: RectState, workArea: RectState): Boolean = sanitize(bounds, workArea) != null
}

/**
 * Pure launch decision shared by runtime code and unit tests.
 *
 * Priority for [LaunchMode.AUTOMATIC] is freeform (only when the system
 * reports the feature) -> split screen -> normal. [LaunchMode.FREEFORM] still
 * sends documented launch bounds on builds that hide the feature flag (some
 * Android 11 OEM builds only enable freeform through Developer options), then
 * falls back to split screen and finally normal. A successful
 * `startActivity` call never proves that the requested window mode appeared.
 */
object LaunchPolicy {

    fun resolve(
        mode: LaunchMode,
        report: FreeformReport,
        split: SplitScreenReport,
        bounds: RectState,
        workArea: RectState,
    ): LaunchTarget {
        val boundsUsable = LaunchBounds.isValid(bounds, workArea)
        return when (mode) {
            LaunchMode.AUTOMATIC -> when {
                report.freeformReportedBySystem && report.canRequestFreeform && boundsUsable -> LaunchTarget.FREEFORM
                split.capable -> LaunchTarget.SPLIT
                else -> LaunchTarget.NORMAL
            }

            LaunchMode.FREEFORM -> when {
                report.canRequestFreeform && boundsUsable -> LaunchTarget.FREEFORM
                split.capable -> LaunchTarget.SPLIT
                else -> LaunchTarget.NORMAL
            }

            LaunchMode.SPLIT -> if (split.capable) LaunchTarget.SPLIT else LaunchTarget.NORMAL
            LaunchMode.NORMAL -> LaunchTarget.NORMAL
        }
    }
}
