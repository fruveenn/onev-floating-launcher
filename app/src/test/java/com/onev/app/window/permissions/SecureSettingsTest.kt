package com.onev.app.window.permissions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureSettingsTest {

    private val freeform = SecureSettingsPolicy.KEY_ENABLE_FREEFORM
    private val resizable = SecureSettingsPolicy.KEY_FORCE_RESIZABLE

    @Test
    fun missingWriteSecureSettingsPermissionBlocksEveryWrite() {
        assertEquals(
            SecureSettingsPlan.NotGranted,
            SecureSettingsPolicy.planEnable(false, mapOf(freeform to 0, resizable to 0)),
        )
        assertEquals(
            SecureSettingsPlan.NotGranted,
            SecureSettingsPolicy.planRestore(false, mapOf(freeform to 0), mapOf(freeform to 1)),
        )
    }

    @Test
    fun absentRomKeysAreNeverCreated() {
        assertEquals(
            SecureSettingsPlan.NoSupportedKeys,
            SecureSettingsPolicy.planEnable(true, mapOf(freeform to null, resizable to null)),
        )
        assertEquals(
            SecureSettingsPlan.NoSupportedKeys,
            SecureSettingsPolicy.planEnable(true, emptyMap()),
        )
    }

    @Test
    fun enableOnlyChangesExistingKeysThatAreOff() {
        val plan = SecureSettingsPolicy.planEnable(
            granted = true,
            originals = mapOf(freeform to 0, resizable to 0),
        )
        assertTrue(plan is SecureSettingsPlan.Apply)
        val changes = (plan as SecureSettingsPlan.Apply).changes
        assertEquals(2, changes.size)
        assertEquals(SecureSettingChange(freeform, 0, 1), changes[0])
        assertEquals(SecureSettingChange(resizable, 0, 1), changes[1])
    }

    @Test
    fun enableSkipsAlreadyEnabledAndMissingKeys() {
        val plan = SecureSettingsPolicy.planEnable(
            granted = true,
            originals = mapOf(freeform to 1, resizable to null),
        )
        assertEquals(SecureSettingsPlan.AlreadyDesired, plan)
    }

    @Test
    fun enableWithNoStoredValueDoesNotInventASetting() {
        // null means the key does not exist in Settings.Global on this ROM.
        val plan = SecureSettingsPolicy.planEnable(
            granted = true,
            originals = mapOf(freeform to null, resizable to 0),
        )
        assertTrue(plan is SecureSettingsPlan.Apply)
        val changes = (plan as SecureSettingsPlan.Apply).changes
        assertEquals(listOf(SecureSettingChange(resizable, 0, 1)), changes)
    }

    @Test
    fun restoreReturnsTheStoredOriginalsOnly() {
        val plan = SecureSettingsPolicy.planRestore(
            granted = true,
            storedOriginals = mapOf(freeform to 0, resizable to null),
            current = mapOf(freeform to 1, resizable to 1),
        )
        assertTrue(plan is SecureSettingsPlan.Apply)
        val changes = (plan as SecureSettingsPlan.Apply).changes
        assertEquals(listOf(SecureSettingChange(freeform, 1, 0)), changes)
    }

    @Test
    fun restoreWithoutStoredOriginalsIsReported() {
        assertEquals(
            SecureSettingsPlan.NoStoredOriginals,
            SecureSettingsPolicy.planRestore(
                granted = true,
                storedOriginals = mapOf(freeform to null, resizable to null),
                current = mapOf(freeform to 1, resizable to 1),
            ),
        )
        assertEquals(
            SecureSettingsPlan.NoStoredOriginals,
            SecureSettingsPolicy.planRestore(true, emptyMap(), mapOf(freeform to 1)),
        )
    }

    @Test
    fun restoreIsANoOpWhenValuesAlreadyMatch() {
        assertEquals(
            SecureSettingsPlan.AlreadyDesired,
            SecureSettingsPolicy.planRestore(
                granted = true,
                storedOriginals = mapOf(freeform to 1),
                current = mapOf(freeform to 1),
            ),
        )
    }

    @Test
    fun restoreHandlesUnknownCurrentValue() {
        val plan = SecureSettingsPolicy.planRestore(
            granted = true,
            storedOriginals = mapOf(freeform to 0),
            current = mapOf(freeform to null),
        )
        assertTrue(plan is SecureSettingsPlan.Apply)
        val change = (plan as SecureSettingsPlan.Apply).changes.single()
        assertEquals(null, change.from)
        assertEquals(0, change.to)
    }

    @Test
    fun adbCommandTargetsTheInstalledPackage() {
        assertTrue(
            SecureSettingsController.ADB_COMMAND.contains(
                "pm grant com.onev.app.window android.permission.WRITE_SECURE_SETTINGS",
            ),
        )
        assertFalse(SecureSettingsController.ADB_COMMAND.contains("root"))
    }
}
