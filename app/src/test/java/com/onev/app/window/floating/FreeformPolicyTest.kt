package com.onev.app.window.floating

import android.content.Intent
import com.onev.app.window.core.RectState
import com.onev.app.window.permissions.PermissionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeformPolicyTest {

    private val workArea = RectState(0, 84, 1080, 2196)
    private val bounds = RectState(205, 649, 670, 1098)
    private val splitCapable = SplitScreenSupport.classify(apiLevel = 30, lowRam = false)
    private val splitLowRam = SplitScreenSupport.classify(apiLevel = 30, lowRam = true)
    private val splitOldApi = SplitScreenSupport.classify(apiLevel = 23, lowRam = false)

    @Test
    fun classifiesReportedFeatureAsSupported() {
        val report = FreeformSupport.classify(featureReported = true, lowRam = false)
        assertEquals(FreeformCapability.SUPPORTED, report.capability)
        assertTrue(report.featureReported)
        assertFalse(report.lowRam)
        assertTrue(report.canRequestFreeform)
        assertTrue(report.freeformReportedBySystem)
    }

    @Test
    fun unreportedFeatureStillAllowsPublicBoundsRequest() {
        // Many Android 11 / OEM builds only expose freeform after a developer
        // option is enabled and never report the package feature flag.
        val report = FreeformSupport.classify(featureReported = false, lowRam = false)
        assertEquals(FreeformCapability.NOT_REPORTED, report.capability)
        assertTrue(report.canRequestFreeform)
        assertFalse(report.freeformReportedBySystem)
    }

    @Test
    fun lowRamDeviceNeverRequestsFreeform() {
        val report = FreeformSupport.classify(featureReported = true, lowRam = true)
        assertEquals(FreeformCapability.LOW_RAM, report.capability)
        assertFalse(report.canRequestFreeform)
        assertTrue(report.lowRam)
    }

    @Test
    fun automaticUsesFreeformOnlyWhenTheSystemReportsIt() {
        val supported = FreeformSupport.classify(true, false)
        val unreported = FreeformSupport.classify(false, false)
        assertEquals(
            LaunchTarget.FREEFORM,
            LaunchPolicy.resolve(LaunchMode.AUTOMATIC, supported, splitCapable, bounds, workArea),
        )
        // Unreported freeform is not trusted in automatic mode: split screen is next.
        assertEquals(
            LaunchTarget.SPLIT,
            LaunchPolicy.resolve(LaunchMode.AUTOMATIC, unreported, splitCapable, bounds, workArea),
        )
        assertEquals(
            LaunchTarget.NORMAL,
            LaunchPolicy.resolve(LaunchMode.AUTOMATIC, unreported, splitLowRam, bounds, workArea),
        )
    }

    @Test
    fun preferFreeformSendsBoundsOnUnreportedDevicesThenFallsBack() {
        val unreported = FreeformSupport.classify(false, false)
        assertEquals(
            LaunchTarget.FREEFORM,
            LaunchPolicy.resolve(LaunchMode.FREEFORM, unreported, splitCapable, bounds, workArea),
        )
        // Invalid bounds cannot be sent, so the next available mode is used.
        assertEquals(
            LaunchTarget.SPLIT,
            LaunchPolicy.resolve(
                LaunchMode.FREEFORM,
                unreported,
                splitCapable,
                RectState(0, 0, 0, 0),
                workArea,
            ),
        )
        assertEquals(
            LaunchTarget.NORMAL,
            LaunchPolicy.resolve(
                LaunchMode.FREEFORM,
                unreported,
                splitLowRam,
                RectState(0, 0, 0, 0),
                workArea,
            ),
        )
    }

    @Test
    fun lowRamNeverRequestsFreeformEvenInPreferMode() {
        val lowRam = FreeformSupport.classify(true, true)
        assertEquals(
            LaunchTarget.SPLIT,
            LaunchPolicy.resolve(LaunchMode.FREEFORM, lowRam, splitCapable, bounds, workArea),
        )
        assertEquals(
            LaunchTarget.NORMAL,
            LaunchPolicy.resolve(LaunchMode.FREEFORM, lowRam, splitLowRam, bounds, workArea),
        )
    }

    @Test
    fun splitModeUsesSplitOnlyWhenCapable() {
        val report = FreeformSupport.classify(false, false)
        assertEquals(
            LaunchTarget.SPLIT,
            LaunchPolicy.resolve(LaunchMode.SPLIT, report, splitCapable, bounds, workArea),
        )
        assertEquals(
            LaunchTarget.NORMAL,
            LaunchPolicy.resolve(LaunchMode.SPLIT, report, splitLowRam, bounds, workArea),
        )
        assertEquals(
            LaunchTarget.NORMAL,
            LaunchPolicy.resolve(LaunchMode.SPLIT, report, splitOldApi, bounds, workArea),
        )
    }

    @Test
    fun normalModeAlwaysOpensNormally() {
        val supported = FreeformSupport.classify(true, false)
        assertEquals(
            LaunchTarget.NORMAL,
            LaunchPolicy.resolve(LaunchMode.NORMAL, supported, splitCapable, bounds, workArea),
        )
    }

    @Test
    fun splitCapabilityRequiresMultiWindowApiAndEnoughMemory() {
        assertTrue(SplitScreenSupport.classify(24, false).capable)
        assertFalse(SplitScreenSupport.classify(24, true).capable)
        assertFalse(SplitScreenSupport.classify(23, false).capable)
    }

    @Test
    fun invalidBoundsAreRejectedOrClamped() {
        assertNull(LaunchBounds.sanitize(RectState(0, 0, 0, 100), workArea))
        assertNull(LaunchBounds.sanitize(RectState(0, 0, 100, 0), workArea))
        assertNull(LaunchBounds.sanitize(RectState(0, 0, -50, -50), workArea))
        assertNull(LaunchBounds.sanitize(bounds, RectState(0, 0, 0, 0)))
        assertNull(LaunchBounds.sanitize(bounds, RectState(0, 0, -10, 100)))

        // Oversized rectangle is clamped to the work area, never negative.
        val clamped = LaunchBounds.sanitize(RectState(-100, 0, 5000, 5000), workArea)
        assertEquals(RectState(0, 84, 1080, 2196), clamped)
        assertFalse(LaunchBounds.isValid(RectState(0, 0, 0, 0), workArea))
        assertTrue(LaunchBounds.isValid(bounds, workArea))
    }

    @Test
    fun launchFlagsUseNewTaskAndIsolateBoundsRequests() {
        val newTask = Intent.FLAG_ACTIVITY_NEW_TASK
        val multipleTask = Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        val adjacent = Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT

        val normal = LaunchIntentFlags.normal()
        assertEquals(newTask, normal and newTask)
        assertEquals(0, normal and multipleTask)
        assertEquals(0, normal and adjacent)

        val isolated = LaunchIntentFlags.isolatedTask()
        assertEquals(newTask, isolated and newTask)
        assertEquals(multipleTask, isolated and multipleTask)
        assertEquals(0, isolated and adjacent)

        val split = LaunchIntentFlags.split()
        assertEquals(newTask, split and newTask)
        assertEquals(multipleTask, split and multipleTask)
        assertEquals(adjacent, split and adjacent)
    }

    @Test
    fun reportCarriesIndependentDeviceSignals() {
        val report = FreeformSupport.classify(
            featureReported = false,
            lowRam = false,
            pictureInPicture = true,
            freeformDeveloperOption = null,
            forceResizableActivities = true,
        )
        assertFalse(report.freeformReportedBySystem)
        assertTrue(report.pictureInPicture)
        assertNull(report.freeformDeveloperOption)
        assertEquals(true, report.forceResizableActivities)
    }

    @Test
    fun deviceDiagnosticsUseLiveValuesWithoutHardcoding() {
        val report = FreeformSupport.classify(
            featureReported = false,
            lowRam = false,
            pictureInPicture = true,
            freeformDeveloperOption = false,
            forceResizableActivities = null,
        )
        val diagnostics = DeviceDiagnosticsReader.from(
            report = report,
            androidVersion = "11",
            manufacturer = "Infinix",
            model = "Hot 11 Play",
            apiLevel = 30,
            splitScreenCapable = true,
            writeSecureSettingsGranted = false,
            overlayGranted = true,
            notificationsGranted = true,
            foregroundServiceRunning = true,
        )
        assertEquals("11", diagnostics.androidVersion)
        assertEquals("Infinix", diagnostics.manufacturer)
        assertEquals("Hot 11 Play", diagnostics.model)
        assertEquals(30, diagnostics.apiLevel)
        assertFalse(diagnostics.freeformFeature)
        assertTrue(diagnostics.pictureInPicture)
        assertFalse(diagnostics.lowRam)
        assertEquals(false, diagnostics.freeformDeveloperOption)
        assertNull(diagnostics.forceResizableActivities)
        assertTrue(diagnostics.splitScreenCapable)
        assertFalse(diagnostics.writeSecureSettingsGranted)
        assertTrue(diagnostics.overlayGranted)
        assertTrue(diagnostics.notificationsGranted)
        assertTrue(diagnostics.foregroundServiceRunning)
    }

    @Test
    fun deviceDiagnosticsReadKeepsLivePermissionValues() {
        val report = FreeformSupport.classify(false, false)
        val diagnostics = DeviceDiagnosticsReader.read(
            report = report,
            split = splitCapable,
            permissionStatus = PermissionStatus(
                overlayGranted = false,
                notificationsRequired = true,
                notificationsGranted = false,
                ignoringBatteryOptimizations = false,
            ),
            foregroundServiceRunning = false,
            writeSecureSettingsGranted = false,
        )
        assertFalse(diagnostics.overlayGranted)
        assertFalse(diagnostics.notificationsGranted)
        assertFalse(diagnostics.foregroundServiceRunning)
        assertTrue(diagnostics.splitScreenCapable)
    }

    @Test
    fun deviceDiagnosticsSanitizeMissingBuildValues() {
        assertEquals("", DeviceDiagnosticsReader.sanitize(null))
        assertEquals("", DeviceDiagnosticsReader.sanitize("   "))
        assertEquals("Pixel", DeviceDiagnosticsReader.sanitize(" Pixel "))
    }
}
