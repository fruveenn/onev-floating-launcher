package com.onev.app.window.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat

/** One verified settings write: current value (unknown = null) -> target value. */
data class SecureSettingChange(val key: String, val from: Int?, val to: Int)

sealed interface SecureSettingsPlan {
    data class Apply(val changes: List<SecureSettingChange>) : SecureSettingsPlan
    data object NotGranted : SecureSettingsPlan
    data object NoSupportedKeys : SecureSettingsPlan
    data object NoStoredOriginals : SecureSettingsPlan
    data object AlreadyDesired : SecureSettingsPlan
}

/**
 * Pure planning for the optional WRITE_SECURE_SETTINGS integration.
 *
 * Only the two documented AOSP global keys are ever touched, and only when the
 * key already exists on the ROM (so OneV never invents settings on firmware
 * that does not implement them). Originals are captured before the first write
 * so the user can restore them explicitly.
 */
object SecureSettingsPolicy {

    const val KEY_ENABLE_FREEFORM = "enable_freeform_support"
    const val KEY_FORCE_RESIZABLE = "force_resizable_activities"

    val keys: List<String> = listOf(KEY_ENABLE_FREEFORM, KEY_FORCE_RESIZABLE)

    fun planEnable(granted: Boolean, originals: Map<String, Int?>): SecureSettingsPlan {
        if (!granted) return SecureSettingsPlan.NotGranted
        val existing = keys.mapNotNull { key -> originals[key]?.let { key to it } }
        if (existing.isEmpty()) return SecureSettingsPlan.NoSupportedKeys
        val changes = existing.mapNotNull { (key, value) ->
            if (value == 1) null else SecureSettingChange(key, value, 1)
        }
        return if (changes.isEmpty()) SecureSettingsPlan.AlreadyDesired else SecureSettingsPlan.Apply(changes)
    }

    fun planRestore(
        granted: Boolean,
        storedOriginals: Map<String, Int?>,
        current: Map<String, Int?>,
    ): SecureSettingsPlan {
        if (!granted) return SecureSettingsPlan.NotGranted
        val known = keys.mapNotNull { key -> storedOriginals[key]?.let { key to it } }
        if (known.isEmpty()) return SecureSettingsPlan.NoStoredOriginals
        val changes = known.mapNotNull { (key, original) ->
            if (current[key] == original) null else SecureSettingChange(key, current[key], original)
        }
        return if (changes.isEmpty()) SecureSettingsPlan.AlreadyDesired else SecureSettingsPlan.Apply(changes)
    }
}

/**
 * Optional advanced integration: Android only grants WRITE_SECURE_SETTINGS
 * through ADB (`pm grant`), never to a normal app itself. The permission does
 * NOT enable freeform; it only lets OneV toggle the documented AOSP developer
 * flags that already exist on the ROM. Every write is explicit, logged,
 * verified by re-reading, and reversible through [restore].
 */
object SecureSettingsController {

    const val ADB_COMMAND =
        "adb shell pm grant com.onev.app.window android.permission.WRITE_SECURE_SETTINGS"

    private const val TAG = "OneV-SecureSettings"
    private const val PREFS = "onev_secure_settings"
    private const val ORIGINAL_PREFIX = "original_"
    private const val MISSING = Int.MIN_VALUE

    data class Status(
        val granted: Boolean,
        val freeformValue: Int?,
        val forceResizableValue: Int?,
        val hasStoredOriginals: Boolean,
    ) {
        val freeformKeyExists: Boolean get() = freeformValue != null
        val forceResizableKeyExists: Boolean get() = forceResizableValue != null
        val anyKeyExists: Boolean get() = freeformKeyExists || forceResizableKeyExists
    }

    enum class Error {
        NOT_GRANTED,
        NO_SUPPORTED_KEYS,
        NO_STORED_ORIGINALS,
        WRITE_FAILED,
    }

    data class Outcome(val changedKeys: List<String> = emptyList(), val error: Error? = null) {
        val success: Boolean get() = error == null
    }

    fun isGranted(context: Context): Boolean {
        val appContext = context.applicationContext ?: context
        return runCatching {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.WRITE_SECURE_SETTINGS,
            ) == PackageManager.PERMISSION_GRANTED
        }.onFailure {
            Log.w(TAG, "Unable to query WRITE_SECURE_SETTINGS", it)
        }.getOrDefault(false)
    }

    fun read(context: Context): Status {
        val appContext = context.applicationContext ?: context
        val status = Status(
            granted = isGranted(appContext),
            freeformValue = readValue(appContext, SecureSettingsPolicy.KEY_ENABLE_FREEFORM),
            forceResizableValue = readValue(appContext, SecureSettingsPolicy.KEY_FORCE_RESIZABLE),
            hasStoredOriginals = storedOriginals(appContext).values.any { it != null },
        )
        Log.i(
            TAG,
            "granted=${status.granted} freeform=${status.freeformValue} " +
                "forceResizable=${status.forceResizableValue} storedOriginals=${status.hasStoredOriginals}",
        )
        return status
    }

    fun enable(context: Context): Outcome {
        val appContext = context.applicationContext ?: context
        if (!isGranted(appContext)) return Outcome(error = Error.NOT_GRANTED)

        val originals = SecureSettingsPolicy.keys.associateWith { readValue(appContext, it) }
        return when (val plan = SecureSettingsPolicy.planEnable(true, originals)) {
            SecureSettingsPlan.NotGranted -> Outcome(error = Error.NOT_GRANTED)
            SecureSettingsPlan.NoSupportedKeys -> {
                Log.i(TAG, "No documented freeform keys exist on this ROM; nothing written")
                Outcome(error = Error.NO_SUPPORTED_KEYS)
            }

            SecureSettingsPlan.NoStoredOriginals -> Outcome(error = Error.NO_STORED_ORIGINALS)
            SecureSettingsPlan.AlreadyDesired -> Outcome()
            is SecureSettingsPlan.Apply -> {
                // Preserve originals before the first modification; never overwrite
                // an earlier snapshot so restore always returns to the first value.
                originals.forEach { (key, value) ->
                    if (value != null) rememberOriginal(appContext, key, value)
                }
                applyChanges(appContext, plan.changes)
            }
        }
    }

    fun restore(context: Context): Outcome {
        val appContext = context.applicationContext ?: context
        if (!isGranted(appContext)) return Outcome(error = Error.NOT_GRANTED)

        val stored = storedOriginals(appContext)
        val current = SecureSettingsPolicy.keys.associateWith { readValue(appContext, it) }
        return when (val plan = SecureSettingsPolicy.planRestore(true, stored, current)) {
            SecureSettingsPlan.NotGranted -> Outcome(error = Error.NOT_GRANTED)
            SecureSettingsPlan.NoSupportedKeys -> Outcome(error = Error.NO_SUPPORTED_KEYS)
            SecureSettingsPlan.NoStoredOriginals -> Outcome(error = Error.NO_STORED_ORIGINALS)
            SecureSettingsPlan.AlreadyDesired -> {
                clearOriginals(appContext)
                Outcome()
            }

            is SecureSettingsPlan.Apply -> {
                val outcome = applyChanges(appContext, plan.changes)
                if (outcome.success) clearOriginals(appContext)
                outcome
            }
        }
    }

    private fun applyChanges(context: Context, changes: List<SecureSettingChange>): Outcome {
        val failed = changes.filterNot { change ->
            writeValue(context, change.key, change.to)
        }
        if (failed.isNotEmpty()) {
            Log.w(TAG, "Failed to write settings: ${failed.map { it.key }}")
            return Outcome(changedKeys = changes.map { it.key }, error = Error.WRITE_FAILED)
        }
        val mismatched = changes.filter { readValue(context, it.key) != it.to }
        if (mismatched.isNotEmpty()) {
            Log.w(TAG, "Settings write not reflected by read-back: ${mismatched.map { it.key }}")
            return Outcome(changedKeys = changes.map { it.key }, error = Error.WRITE_FAILED)
        }
        Log.i(
            TAG,
            "Applied settings: " + changes.joinToString { "${it.key}:${it.from}->${it.to}" },
        )
        return Outcome(changedKeys = changes.map { it.key })
    }

    private fun readValue(context: Context, key: String): Int? = runCatching {
        val value = Settings.Global.getInt(context.contentResolver, key, MISSING)
        if (value == MISSING) null else value
    }.onFailure {
        Log.w(TAG, "Unable to read Settings.Global.$key", it)
    }.getOrNull()

    private fun writeValue(context: Context, key: String, value: Int): Boolean = runCatching {
        Settings.Global.putInt(context.contentResolver, key, value)
    }.onFailure {
        Log.w(TAG, "Unable to write Settings.Global.$key", it)
    }.getOrDefault(false)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun rememberOriginal(context: Context, key: String, value: Int) {
        val prefs = prefs(context)
        val storageKey = ORIGINAL_PREFIX + key
        if (!prefs.contains(storageKey)) {
            prefs.edit().putInt(storageKey, value).apply()
            Log.i(TAG, "Preserved original $key=$value")
        }
    }

    private fun storedOriginals(context: Context): Map<String, Int?> {
        val prefs = prefs(context)
        return SecureSettingsPolicy.keys.associateWith { key ->
            val storageKey = ORIGINAL_PREFIX + key
            if (prefs.contains(storageKey)) prefs.getInt(storageKey, MISSING).takeIf { it != MISSING } else null
        }
    }

    private fun clearOriginals(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
