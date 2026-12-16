package com.onev.app.window.floating

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.util.Log
import com.onev.app.window.R
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.core.LaunchPlan
import com.onev.app.window.core.RectState

data class LaunchOutcome(
    val launched: Boolean,
    val target: LaunchTarget = LaunchTarget.NORMAL,
    /** True when a higher-priority mode was requested but the platform rejected it. */
    val fallbackUsed: Boolean,
    val message: String,
) {
    val requestedFreeform: Boolean get() = target == LaunchTarget.FREEFORM
    val requestedSplit: Boolean get() = target == LaunchTarget.SPLIT

    /** Show a transient notice only when a window mode was involved. */
    val showNotice: Boolean get() = launched && (target != LaunchTarget.NORMAL || fallbackUsed)
}

/**
 * Executes a [LaunchPlan] using only public platform APIs.
 *
 * The launch order is freeform -> split screen -> normal full screen, refined
 * by the user's [LaunchMode]. Every mode is a request to Android:
 * - `ActivityOptions.setLaunchBounds` (API 24+) can be ignored on displays
 *   without freeform windowing.
 * - `Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT` (API 24+) is only honoured when the
 *   caller already participates in multi-window; launched from an overlay
 *   service Android commonly ignores it and opens the app full screen.
 *
 * There is no public API to read another app's window mode, so OneV reports
 * what it requested, never a verified floating window.
 */
object AppLauncher {

    private const val TAG = "AppLauncher"

    private fun launchIntent(context: Context, packageName: String, flags: Int): Intent? =
        runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }
            .onFailure { Log.w(TAG, "Unable to resolve launch intent for $packageName", it) }
            .getOrNull()
            ?.addFlags(flags)

    fun launch(
        context: Context,
        plan: LaunchPlan,
        report: FreeformReport,
        split: SplitScreenReport,
    ): LaunchOutcome {
        val appContext = context.applicationContext ?: context
        val mode = LaunchMode.fromWire(plan.mode)
        val target = LaunchPolicy.resolve(mode, report, split, plan.bounds, plan.workArea)
        val bounds = LaunchBounds.sanitize(plan.bounds, plan.workArea)
        Log.i(
            TAG,
            "Launch plan package=${plan.packageName} mode=$mode target=$target " +
                "bounds=${plan.bounds.w}x${plan.bounds.h}@${plan.bounds.x},${plan.bounds.y} " +
                "workArea=${plan.workArea} sanitized=$bounds freeform=${report.capability} " +
                "freeformFeature=${report.featureReported} lowRam=${report.lowRam} " +
                "pip=${report.pictureInPicture} split=${split.capable} api=${split.apiLevel}",
        )
        return when (target) {
            LaunchTarget.FREEFORM -> launchFreeform(
                appContext = appContext,
                context = context,
                packageName = plan.packageName,
                bounds = bounds,
                report = report,
                split = split,
                mode = mode,
            )

            LaunchTarget.SPLIT -> launchSplit(
                appContext = appContext,
                context = context,
                packageName = plan.packageName,
                split = split,
                mode = mode,
                fallbackUsed = false,
            )

            LaunchTarget.NORMAL -> launchNormal(
                appContext = appContext,
                context = context,
                packageName = plan.packageName,
                mode = mode,
                fallbackUsed = false,
            )
        }
    }

    private fun launchFreeform(
        appContext: Context,
        context: Context,
        packageName: String,
        bounds: RectState?,
        report: FreeformReport,
        split: SplitScreenReport,
        mode: LaunchMode,
    ): LaunchOutcome {
        val intent = launchIntent(appContext, packageName, LaunchIntentFlags.isolatedTask())
            ?: return noActivity(context, packageName)
        if (bounds == null) {
            // The policy only selects freeform with valid bounds; stay defensive.
            Log.w(TAG, "Freeform selected without usable bounds, using split/normal")
            return fallbackAfterFreeform(appContext, context, packageName, split, mode)
        }
        return try {
            val rect = Rect(bounds.x, bounds.y, bounds.x + bounds.w, bounds.y + bounds.h)
            val options = ActivityOptions.makeBasic().setLaunchBounds(rect)
            appContext.startActivity(intent, options.toBundle())
            Log.i(
                TAG,
                "Freeform request executed for $packageName bounds=$rect " +
                    "(request only; window mode cannot be verified with public APIs)",
            )
            LaunchOutcome(
                launched = true,
                target = LaunchTarget.FREEFORM,
                fallbackUsed = false,
                message = context.getString(
                    if (report.capability == FreeformCapability.NOT_REPORTED) {
                        R.string.launch_freeform_requested_unreported
                    } else {
                        R.string.launch_freeform_requested
                    },
                ),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Freeform request rejected for $packageName, trying fallback", e)
            fallbackAfterFreeform(appContext, context, packageName, split, mode)
        }
    }

    private fun fallbackAfterFreeform(
        appContext: Context,
        context: Context,
        packageName: String,
        split: SplitScreenReport,
        mode: LaunchMode,
    ): LaunchOutcome = if (split.capable) {
        launchSplit(
            appContext = appContext,
            context = context,
            packageName = packageName,
            split = split,
            mode = mode,
            fallbackUsed = true,
        )
    } else {
        launchNormal(
            appContext = appContext,
            context = context,
            packageName = packageName,
            mode = mode,
            fallbackUsed = true,
        )
    }

    private fun launchSplit(
        appContext: Context,
        context: Context,
        packageName: String,
        split: SplitScreenReport,
        mode: LaunchMode,
        fallbackUsed: Boolean,
    ): LaunchOutcome {
        if (!split.capable) {
            return launchNormal(appContext, context, packageName, mode, fallbackUsed = true)
        }
        // LAUNCH_ADJACENT is only a request. Android 11/XOS usually ignores it
        // when the caller is an overlay service rather than a multi-window task.
        val intent = launchIntent(
            appContext,
            packageName,
            LaunchIntentFlags.split(),
        ) ?: return noActivity(context, packageName)
        return try {
            appContext.startActivity(intent)
            Log.i(
                TAG,
                "Adjacent split-screen launch requested for $packageName " +
                    "(LAUNCH_ADJACENT request; the system may ignore it)",
            )
            LaunchOutcome(
                launched = true,
                target = LaunchTarget.SPLIT,
                fallbackUsed = fallbackUsed,
                message = context.getString(R.string.launch_split_requested),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Split-screen launch rejected for $packageName, opening normally", e)
            launchNormal(appContext, context, packageName, mode, fallbackUsed = true)
        }
    }

    private fun launchNormal(
        appContext: Context,
        context: Context,
        packageName: String,
        mode: LaunchMode,
        fallbackUsed: Boolean,
    ): LaunchOutcome {
        val intent = launchIntent(appContext, packageName, LaunchIntentFlags.normal())
            ?: return noActivity(context, packageName)
        return try {
            appContext.startActivity(intent)
            Log.i(
                TAG,
                "Normal full-screen launch for $packageName mode=$mode fallbackUsed=$fallbackUsed",
            )
            val message = if (mode == LaunchMode.NORMAL) {
                context.getString(R.string.launch_normal_direct)
            } else {
                // Automatic or a window-mode preference resolved to full screen.
                context.getString(R.string.launch_normal_fallback)
            }
            LaunchOutcome(
                launched = true,
                target = LaunchTarget.NORMAL,
                fallbackUsed = fallbackUsed,
                message = message,
            )
        } catch (e: Exception) {
            Log.w(TAG, "Launch failed for $packageName", e)
            LaunchOutcome(
                launched = false,
                target = LaunchTarget.NORMAL,
                fallbackUsed = fallbackUsed,
                message = context.getString(R.string.launch_error_failed),
            )
        }
    }

    private fun noActivity(context: Context, packageName: String): LaunchOutcome = LaunchOutcome(
        launched = false,
        target = LaunchTarget.NORMAL,
        fallbackUsed = false,
        message = context.getString(R.string.launch_error_no_activity, packageName),
    )
}

/** Single entry point used by the dock, browser, panels and the main app. */
object LaunchCoordinator {

    fun launch(context: Context, packageName: String): LaunchOutcome {
        val snapshot = try {
            EngineRepository.selectApp(packageName)
        } catch (e: Exception) {
            Log.w("LaunchCoordinator", "Engine selectApp failed for $packageName", e)
            return LaunchOutcome(
                launched = false,
                target = LaunchTarget.NORMAL,
                fallbackUsed = false,
                message = context.getString(R.string.engine_error_generic),
            )
        }
        val plan = snapshot.launch
        if (snapshot.error != null || plan == null) {
            return LaunchOutcome(
                launched = false,
                target = LaunchTarget.NORMAL,
                fallbackUsed = false,
                message = snapshot.error?.let { EngineErrorMessages.localize(context, it) }
                    ?: context.getString(R.string.launch_error_catalog),
            )
        }
        val report = FreeformSupport.detect(context)
        val split = SplitScreenSupport.detect(context)
        return AppLauncher.launch(context, plan, report, split)
    }
}

/** Maps internal engine error strings to localized, user-facing messages. */
object EngineErrorMessages {
    fun localize(context: Context, raw: String): String = when {
        raw.contains("limit", ignoreCase = true) -> context.getString(R.string.engine_error_panel_limit)
        raw.contains("unknown package", ignoreCase = true) -> context.getString(R.string.engine_error_unknown_package)
        else -> raw.ifBlank { context.getString(R.string.engine_error_generic) }
    }
}
