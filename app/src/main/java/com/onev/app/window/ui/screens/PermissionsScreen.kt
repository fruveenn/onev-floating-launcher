package com.onev.app.window.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.onev.app.window.R
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.floating.DeviceDiagnosticsReader
import com.onev.app.window.floating.FreeformReport
import com.onev.app.window.floating.SplitScreenSupport
import com.onev.app.window.permissions.PermissionManager
import com.onev.app.window.permissions.PermissionStatus
import com.onev.app.window.permissions.SecureSettingsController
import com.onev.app.window.permissions.SecureSettingsPolicy
import com.onev.app.window.sidebar.SidebarController
import com.onev.app.window.ui.components.InfoRow
import com.onev.app.window.ui.components.NoticeStrip
import com.onev.app.window.ui.components.OnevButton
import com.onev.app.window.ui.components.OnevCard
import com.onev.app.window.ui.components.OnevDialog
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.components.SettingRow
import com.onev.app.window.ui.components.SwitchRow
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType
import org.json.JSONObject

@Composable
fun PermissionsScreen(
    snapshot: EngineSnapshot,
    permissionStatus: PermissionStatus,
    freeform: FreeformReport,
    sidebarRunning: Boolean,
    onRefreshPermissions: () -> Unit,
) {
    val colors = OnevDesign.colors
    val context = LocalContext.current
    val config = snapshot.config

    var message by remember { mutableStateOf<String?>(null) }
    var showOverlayDialog by remember { mutableStateOf(false) }
    var showNotificationDialog by remember { mutableStateOf(false) }
    var showBatteryDialog by remember { mutableStateOf(false) }
    var showSecureEnableDialog by remember { mutableStateOf(false) }
    var showSecureRestoreDialog by remember { mutableStateOf(false) }
    var pendingEnable by rememberSaveable { mutableStateOf(false) }
    var secureRefresh by remember { mutableIntStateOf(0) }

    val split = remember(freeform) {
        SplitScreenSupport.classify(Build.VERSION.SDK_INT, freeform.lowRam)
    }
    val secureStatus = remember(secureRefresh, permissionStatus) {
        SecureSettingsController.read(context)
    }
    val diagnostics = remember(freeform, split, permissionStatus, sidebarRunning, secureStatus.granted) {
        DeviceDiagnosticsReader.read(
            report = freeform,
            split = split,
            permissionStatus = permissionStatus,
            foregroundServiceRunning = sidebarRunning,
            writeSecureSettingsGranted = secureStatus.granted,
        )
    }

    // Diagnostic trail for future runtime reports (visible via `adb logcat -s OneV-Permissions`).
    LaunchedEffect(diagnostics, sidebarRunning, permissionStatus) {
        runCatching {
            Log.i(
                "OneV-Permissions",
                "device=${diagnostics.manufacturer}/${diagnostics.model} android=${diagnostics.androidVersion} " +
                    "api=${diagnostics.apiLevel} freeformFeature=${diagnostics.freeformFeature} " +
                    "pip=${diagnostics.pictureInPicture} lowRam=${diagnostics.lowRam} " +
                    "freeformDevOption=${diagnostics.freeformDeveloperOption} " +
                    "forceResizable=${diagnostics.forceResizableActivities} " +
                    "splitCapable=${diagnostics.splitScreenCapable} " +
                    "writeSecureSettings=${diagnostics.writeSecureSettingsGranted} " +
                    "overlay=${permissionStatus.overlayGranted} notif=${permissionStatus.notificationsGranted} " +
                    "fgsRunning=$sidebarRunning capability=${freeform.capability}",
            )
        }
    }

    // NOTE: this launcher resolves LocalActivityResultRegistryOwner through the
    // LocalContext wrapper chain; ProvideLocalizedContext keeps the activity as
    // baseContext so this call never throws "No ActivityResultRegistryOwner".
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onRefreshPermissions()
        message = if (granted) {
            context.getString(R.string.perm_msg_notif_granted)
        } else {
            context.getString(R.string.perm_msg_notif_denied)
        }
    }

    LaunchedEffect(permissionStatus.overlayGranted) {
        if (pendingEnable && permissionStatus.overlayGranted) {
            pendingEnable = false
            message = if (SidebarController.start(context)) {
                context.getString(R.string.dashboard_msg_overlay_started)
            } else {
                context.getString(R.string.dashboard_msg_overlay_failed)
            }
        }
    }

    fun applySecureSetting(enabling: Boolean) {
        val outcome = if (enabling) {
            SecureSettingsController.enable(context)
        } else {
            SecureSettingsController.restore(context)
        }
        secureRefresh++
        message = secureOutcomeMessage(context, outcome, enabling)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 18.dp, bottom = 28.dp),
    ) {
        if (message != null) {
            NoticeStrip(
                text = message!!,
                actionLabel = stringResource(R.string.action_dismiss),
                onAction = { message = null },
            )
            Spacer(Modifier.height(16.dp))
        }

        // ---- Overlay permission -----------------------------------------------
        SectionLabel(stringResource(R.string.perm_section_required))
        Spacer(Modifier.height(10.dp))
        OnevCard(padding = 0.dp) {
            SettingRow(
                title = stringResource(R.string.perm_overlay_title),
                onClick = { showOverlayDialog = true },
                subtitle = if (permissionStatus.overlayGranted) {
                    stringResource(R.string.perm_overlay_sub_granted)
                } else {
                    stringResource(R.string.perm_overlay_sub_denied)
                },
                trailingText = if (permissionStatus.overlayGranted) {
                    stringResource(R.string.perm_overlay_trailing_allowed)
                } else {
                    stringResource(R.string.perm_overlay_trailing_denied)
                },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                Text(
                    text = stringResource(R.string.perm_overlay_note),
                    style = OnevType.small,
                    color = colors.muted,
                )
                if (!permissionStatus.overlayGranted) {
                    Spacer(Modifier.height(10.dp))
                    OnevButton(
                        text = stringResource(R.string.dashboard_grant_overlay),
                        onClick = { showOverlayDialog = true },
                        fillWidth = false,
                    )
                } else if (!sidebarRunning) {
                    Spacer(Modifier.height(10.dp))
                    OnevButton(
                        text = stringResource(R.string.dashboard_enable),
                        onClick = {
                            message = if (SidebarController.start(context)) {
                                context.getString(R.string.dashboard_msg_starting)
                            } else {
                                context.getString(R.string.dashboard_msg_start_failed)
                            }
                        },
                        primary = false,
                        fillWidth = false,
                    )
                }
            }
        }

        // ---- Notification permission ------------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.perm_notif_section))
        Spacer(Modifier.height(10.dp))
        OnevCard(padding = 0.dp) {
            SettingRow(
                title = stringResource(R.string.perm_notif_title),
                onClick = { showNotificationDialog = true },
                subtitle = when {
                    permissionStatus.notificationsGranted && permissionStatus.notificationsRequired ->
                        stringResource(R.string.perm_notif_sub_allowed_req)
                    permissionStatus.notificationsGranted ->
                        stringResource(R.string.perm_notif_sub_allowed)
                    permissionStatus.notificationsRequired ->
                        stringResource(R.string.perm_notif_sub_denied_req)
                    else ->
                        stringResource(R.string.perm_notif_sub_not_required)
                },
                trailingText = when {
                    permissionStatus.notificationsGranted -> stringResource(R.string.perm_notif_trailing_on)
                    permissionStatus.notificationsRequired -> stringResource(R.string.perm_notif_trailing_off)
                    else -> stringResource(R.string.perm_notif_trailing_na)
                },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                Text(
                    text = stringResource(R.string.perm_notif_note),
                    style = OnevType.small,
                    color = colors.muted,
                )
                if (permissionStatus.notificationsRequired && !permissionStatus.notificationsGranted) {
                    Spacer(Modifier.height(10.dp))
                    OnevButton(
                        text = stringResource(R.string.perm_notif_allow_button),
                        onClick = { showNotificationDialog = true },
                        primary = false,
                        fillWidth = false,
                    )
                }
            }
        }

        // ---- Battery optimization ---------------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.perm_battery_section))
        Spacer(Modifier.height(10.dp))
        OnevCard(padding = 0.dp) {
            SettingRow(
                title = stringResource(R.string.perm_battery_title),
                onClick = { showBatteryDialog = true },
                subtitle = if (permissionStatus.ignoringBatteryOptimizations) {
                    stringResource(R.string.perm_battery_sub_exempt)
                } else {
                    stringResource(R.string.perm_battery_sub_optimized)
                },
                trailingText = if (permissionStatus.ignoringBatteryOptimizations) {
                    stringResource(R.string.perm_battery_trailing_exempt)
                } else {
                    stringResource(R.string.perm_battery_trailing_optimized)
                },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(2.dp))
        }

        // ---- Startup -----------------------------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.perm_startup_section))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            SwitchRow(
                title = stringResource(R.string.perm_boot_title),
                description = stringResource(R.string.perm_boot_desc),
                checked = config.launchOnBoot,
                onCheckedChange = {
                    EngineRepository.updateConfig(JSONObject().put("launchOnBoot", it))
                },
            )
        }

        // ---- Developer options setup guide ------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.perm_dev_guide_section))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            Text(
                text = stringResource(R.string.perm_dev_guide_title),
                style = OnevType.heading,
                color = colors.text,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.perm_dev_guide_desc),
                style = OnevType.small,
                color = colors.secondary,
            )
            Spacer(Modifier.height(10.dp))
            val steps = listOf(
                R.string.perm_dev_step_1,
                R.string.perm_dev_step_2,
                R.string.perm_dev_step_3,
                R.string.perm_dev_step_4,
                R.string.perm_dev_step_5,
            )
            steps.forEachIndexed { index, step ->
                GuideStep(index + 1, stringResource(step))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.perm_dev_guide_manual),
                style = OnevType.small,
                color = colors.muted,
            )
            Spacer(Modifier.height(10.dp))
            OnevButton(
                text = stringResource(R.string.perm_dev_open_developer_options),
                onClick = {
                    if (!PermissionManager.openSettings(context, PermissionManager.developerSettingsIntent())) {
                        message = context.getString(R.string.perm_dev_settings_failed)
                    }
                },
                primary = false,
            )
            Spacer(Modifier.height(8.dp))
            OnevButton(
                text = stringResource(R.string.perm_dev_open_app_details),
                onClick = {
                    if (!PermissionManager.openSettings(context, PermissionManager.appDetailsIntent(context))) {
                        message = context.getString(R.string.perm_dev_settings_failed)
                    }
                },
                primary = false,
            )
        }

        // ---- Device compatibility ---------------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.perm_compat_section))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            InfoRow(stringResource(R.string.perm_compat_freeform_status), freeformHeadline(freeform))
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_freeform_feature),
                stringResource(if (diagnostics.freeformFeature) R.string.perm_compat_yes else R.string.perm_compat_no),
            )
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_pip),
                stringResource(if (diagnostics.pictureInPicture) R.string.perm_compat_yes else R.string.perm_compat_no),
            )
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_low_ram),
                stringResource(if (diagnostics.lowRam) R.string.perm_compat_yes else R.string.perm_compat_no),
            )
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_split),
                stringResource(
                    if (diagnostics.splitScreenCapable) {
                        R.string.perm_compat_split_yes
                    } else {
                        R.string.perm_compat_split_no
                    },
                ),
            )
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_dev_freeform),
                optionalFlagLabel(diagnostics.freeformDeveloperOption),
            )
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_dev_force_resizable),
                optionalFlagLabel(diagnostics.forceResizableActivities),
            )
        }

        Spacer(Modifier.height(10.dp))
        OnevCard {
            InfoRow(stringResource(R.string.perm_compat_android_version), textOrUnknown(diagnostics.androidVersion))
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.perm_compat_manufacturer), textOrUnknown(diagnostics.manufacturer))
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.perm_compat_model), textOrUnknown(diagnostics.model))
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.perm_compat_api_level), diagnostics.apiLevel.toString())
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_overlay_now),
                stringResource(if (permissionStatus.overlayGranted) R.string.state_granted else R.string.state_not_granted),
            )
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_notif_perm),
                stringResource(
                    if (permissionStatus.notificationsGranted) R.string.perm_compat_notif_granted else R.string.perm_compat_notif_denied,
                ),
            )
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_fgs),
                stringResource(if (sidebarRunning) R.string.perm_compat_fgs_running else R.string.perm_compat_fgs_stopped),
            )
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.perm_compat_write_secure),
                stringResource(
                    if (diagnostics.writeSecureSettingsGranted) {
                        R.string.state_granted
                    } else {
                        R.string.state_not_granted
                    },
                ),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.perm_compat_note),
                style = OnevType.small,
                color = colors.muted,
            )
        }

        // ---- Optional ADB: WRITE_SECURE_SETTINGS ------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.perm_secure_section))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            InfoRow(
                stringResource(R.string.perm_secure_title),
                stringResource(
                    if (secureStatus.granted) R.string.state_granted else R.string.state_not_granted,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.perm_secure_desc),
                style = OnevType.small,
                color = colors.secondary,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = SecureSettingsController.ADB_COMMAND,
                style = OnevType.monoValue,
                color = colors.text,
            )
            Spacer(Modifier.height(8.dp))
            OnevButton(
                text = stringResource(R.string.perm_secure_copy),
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(
                        ClipData.newPlainText("OneV ADB", SecureSettingsController.ADB_COMMAND),
                    )
                    message = context.getString(R.string.perm_secure_copied)
                },
                primary = false,
                fillWidth = false,
            )

            if (!secureStatus.granted) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.perm_secure_not_granted_hint),
                    style = OnevType.small,
                    color = colors.muted,
                )
            } else {
                Spacer(Modifier.height(10.dp))
                if (!secureStatus.anyKeyExists) {
                    Text(
                        text = stringResource(R.string.perm_secure_no_keys),
                        style = OnevType.small,
                        color = colors.muted,
                    )
                } else {
                    val allEnabled = secureStatus.freeformValue == 1 && secureStatus.forceResizableValue == 1
                    OnevButton(
                        text = stringResource(R.string.perm_secure_enable),
                        onClick = { showSecureEnableDialog = true },
                        enabled = !allEnabled,
                        primary = false,
                    )
                    Spacer(Modifier.height(8.dp))
                    OnevButton(
                        text = stringResource(R.string.perm_secure_restore),
                        onClick = { showSecureRestoreDialog = true },
                        enabled = secureStatus.hasStoredOriginals,
                        primary = false,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.perm_secure_note),
                style = OnevType.small,
                color = colors.muted,
            )
        }
    }

    if (showOverlayDialog) {
        OnevDialog(
            title = stringResource(R.string.dashboard_dialog_overlay_title),
            message = stringResource(R.string.dashboard_dialog_overlay_message),
            confirmLabel = stringResource(R.string.action_open_settings),
            onConfirm = {
                showOverlayDialog = false
                pendingEnable = true
                if (!PermissionManager.openSettings(context, PermissionManager.overlaySettingsIntent(context))) {
                    pendingEnable = false
                    message = context.getString(R.string.dashboard_msg_overlay_settings_failed)
                }
            },
            onDismiss = { showOverlayDialog = false },
            dismissLabel = stringResource(R.string.action_not_now),
        )
    }

    if (showNotificationDialog) {
        val runtimeRequest = permissionStatus.notificationsRequired && !permissionStatus.notificationsGranted
        OnevDialog(
            title = stringResource(
                if (runtimeRequest) R.string.perm_dialog_notif_runtime_title else R.string.perm_dialog_notif_settings_title,
            ),
            message = stringResource(
                if (runtimeRequest) R.string.perm_dialog_notif_runtime_message else R.string.perm_dialog_notif_settings_message,
            ),
            confirmLabel = stringResource(
                if (runtimeRequest) R.string.action_continue else R.string.action_open_settings,
            ),
            onConfirm = {
                showNotificationDialog = false
                if (runtimeRequest && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else if (!PermissionManager.openSettings(context, PermissionManager.appNotificationSettingsIntent(context))) {
                    message = context.getString(R.string.perm_msg_notif_settings_failed)
                }
            },
            onDismiss = { showNotificationDialog = false },
            dismissLabel = stringResource(R.string.action_not_now),
        )
    }

    if (showBatteryDialog) {
        OnevDialog(
            title = stringResource(R.string.perm_battery_title),
            message = stringResource(R.string.perm_dialog_battery_message),
            confirmLabel = stringResource(R.string.action_open_settings),
            onConfirm = {
                showBatteryDialog = false
                if (!PermissionManager.openSettings(context, PermissionManager.batteryOptimizationSettingsIntent())) {
                    message = context.getString(R.string.perm_msg_battery_settings_failed)
                }
            },
            onDismiss = { showBatteryDialog = false },
            dismissLabel = stringResource(R.string.action_not_now),
        )
    }

    if (showSecureEnableDialog) {
        OnevDialog(
            title = stringResource(R.string.perm_secure_enable),
            message = stringResource(
                R.string.perm_secure_enable_confirm,
                SecureSettingsPolicy.KEY_ENABLE_FREEFORM,
                SecureSettingsPolicy.KEY_FORCE_RESIZABLE,
            ),
            confirmLabel = stringResource(R.string.perm_secure_enable),
            onConfirm = {
                showSecureEnableDialog = false
                applySecureSetting(enabling = true)
            },
            onDismiss = { showSecureEnableDialog = false },
            dismissLabel = stringResource(R.string.action_not_now),
        )
    }

    if (showSecureRestoreDialog) {
        OnevDialog(
            title = stringResource(R.string.perm_secure_restore),
            message = stringResource(R.string.perm_secure_restore_confirm),
            confirmLabel = stringResource(R.string.perm_secure_restore),
            onConfirm = {
                showSecureRestoreDialog = false
                applySecureSetting(enabling = false)
            },
            onDismiss = { showSecureRestoreDialog = false },
            dismissLabel = stringResource(R.string.action_not_now),
        )
    }
}

@Composable
private fun GuideStep(number: Int, text: String) {
    val colors = OnevDesign.colors
    Text(
        text = "$number. $text",
        style = OnevType.small,
        color = colors.text,
        modifier = Modifier.padding(vertical = 3.dp),
    )
}

@Composable
private fun optionalFlagLabel(value: Boolean?): String = when (value) {
    true -> stringResource(R.string.perm_compat_yes)
    false -> stringResource(R.string.perm_compat_no)
    null -> stringResource(R.string.perm_compat_dev_unknown)
}

@Composable
private fun textOrUnknown(value: String): String =
    if (value.isBlank()) stringResource(R.string.perm_compat_unknown) else value

private fun secureOutcomeMessage(
    context: Context,
    outcome: SecureSettingsController.Outcome,
    enabling: Boolean,
): String = when (outcome.error) {
    SecureSettingsController.Error.NOT_GRANTED -> context.getString(R.string.perm_secure_err_not_granted)
    SecureSettingsController.Error.NO_SUPPORTED_KEYS -> context.getString(R.string.perm_secure_err_no_keys)
    SecureSettingsController.Error.NO_STORED_ORIGINALS -> context.getString(R.string.perm_secure_err_no_originals)
    SecureSettingsController.Error.WRITE_FAILED -> context.getString(R.string.perm_secure_err_write)
    null -> when {
        outcome.changedKeys.isEmpty() -> context.getString(R.string.perm_secure_no_change)
        enabling -> context.getString(R.string.perm_secure_enabled)
        else -> context.getString(R.string.perm_secure_restored)
    }
}
