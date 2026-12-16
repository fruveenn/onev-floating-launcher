package com.onev.app.window.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onev.app.window.R
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.data.AppEntry
import com.onev.app.window.floating.FreeformReport
import com.onev.app.window.permissions.PermissionManager
import com.onev.app.window.permissions.PermissionStatus
import com.onev.app.window.sidebar.SidebarController
import com.onev.app.window.ui.components.Hairline
import com.onev.app.window.ui.components.InfoRow
import com.onev.app.window.ui.components.NoticeStrip
import com.onev.app.window.ui.components.OnevButton
import com.onev.app.window.ui.components.OnevCard
import com.onev.app.window.ui.components.OnevDialog
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.components.SettingRow
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType

@Composable
fun DashboardScreen(
    snapshot: EngineSnapshot,
    appsByPackage: Map<String, AppEntry>,
    permissionStatus: PermissionStatus,
    freeform: FreeformReport,
    sidebarRunning: Boolean,
    onOpenSub: (String) -> Unit,
) {
    val colors = OnevDesign.colors
    val context = LocalContext.current
    var showOverlayDialog by remember { mutableStateOf(false) }
    var pendingEnable by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    // If the user left for system settings to grant overlay access, start the
    // sidebar as soon as they return with the permission granted.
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 18.dp, bottom = 28.dp),
    ) {
        // ---- Sidebar status ----------------------------------------------------
        SectionLabel(stringResource(R.string.dashboard_section_status))
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (sidebarRunning) colors.text else colors.muted.copy(alpha = 0.5f)),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(if (sidebarRunning) R.string.dashboard_running else R.string.dashboard_off),
                style = OnevType.title,
                color = colors.text,
            )
        }
        Spacer(Modifier.height(6.dp))
        val edgeName = stringResource(if (snapshot.config.isRightEdge) R.string.edge_right else R.string.edge_left)
        Text(
            text = when {
                !permissionStatus.overlayGranted ->
                    stringResource(R.string.dashboard_need_overlay)
                sidebarRunning ->
                    stringResource(R.string.dashboard_running_desc, edgeName)
                else ->
                    stringResource(R.string.dashboard_overlay_granted_off)
            },
            style = OnevType.body,
            color = colors.secondary,
        )
        Spacer(Modifier.height(16.dp))

        when {
            !permissionStatus.overlayGranted -> {
                OnevButton(
                    text = stringResource(R.string.dashboard_grant_overlay),
                    onClick = { showOverlayDialog = true },
                )
            }

            !sidebarRunning -> {
                OnevButton(
                    text = stringResource(R.string.dashboard_enable),
                    onClick = {
                        message = if (SidebarController.start(context)) {
                            context.getString(R.string.dashboard_msg_starting)
                        } else {
                            context.getString(R.string.dashboard_msg_start_failed)
                        }
                    },
                    icon = Icons.Filled.PlayArrow,
                )
            }

            else -> {
                Row(Modifier.fillMaxWidth()) {
                    OnevButton(
                        text = stringResource(R.string.dashboard_open_drawer),
                        onClick = {
                            if (!SidebarController.openDrawer(context)) {
                                message = context.getString(R.string.dashboard_msg_open_failed)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    OnevButton(
                        text = stringResource(R.string.dashboard_stop),
                        onClick = {
                            SidebarController.stop(context)
                            message = context.getString(R.string.dashboard_msg_stopping)
                        },
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (message != null) {
            Spacer(Modifier.height(12.dp))
            NoticeStrip(
                text = message!!,
                actionLabel = stringResource(R.string.action_dismiss),
                onAction = { message = null },
            )
        }

        // ---- Live counters -----------------------------------------------------
        Spacer(Modifier.height(20.dp))
        OnevCard {
            Row(Modifier.fillMaxWidth()) {
                StatCell(stringResource(R.string.dashboard_stat_apps), snapshot.launcher.catalogSize.toString(), Modifier.weight(1f))
                StatCell(stringResource(R.string.dashboard_stat_pinned), snapshot.launcher.favorites.size.toString(), Modifier.weight(1f))
                StatCell(stringResource(R.string.dashboard_stat_panels), "${snapshot.windows.panels.size}/3", Modifier.weight(1f))
            }
        }

        // ---- Compatibility -----------------------------------------------------
        Spacer(Modifier.height(12.dp))
        OnevCard(padding = 0.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                SectionLabel(stringResource(R.string.dashboard_compatibility))
                Spacer(Modifier.height(12.dp))
                InfoRow(stringResource(R.string.dashboard_info_freeform), freeformHeadline(freeform))
                Spacer(Modifier.height(8.dp))
                InfoRow(
                    stringResource(R.string.dashboard_info_notifications),
                    when {
                        !permissionStatus.notificationsGranted -> stringResource(R.string.state_not_allowed)
                        permissionStatus.notificationsRequired -> stringResource(R.string.state_allowed)
                        else -> stringResource(R.string.dashboard_notif_on)
                    },
                )
                Spacer(Modifier.height(8.dp))
                InfoRow(
                    stringResource(R.string.dashboard_overlay_access),
                    stringResource(
                        if (permissionStatus.overlayGranted) R.string.dashboard_granted else R.string.dashboard_not_granted,
                    ),
                )
            }
            Hairline()
            SettingRow(
                title = stringResource(R.string.dashboard_permissions_title),
                onClick = { onOpenSub("permissions") },
                subtitle = stringResource(R.string.dashboard_permissions_sub),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        // ---- How it works ------------------------------------------------------
        Spacer(Modifier.height(12.dp))
        OnevCard {
            SectionLabel(stringResource(R.string.dashboard_how_title))
            Spacer(Modifier.height(12.dp))
            StepRow("01", stringResource(R.string.dashboard_step1))
            StepRow("02", stringResource(R.string.dashboard_step2))
            StepRow("03", stringResource(R.string.dashboard_step3))
            StepRow("04", stringResource(R.string.dashboard_step4))
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.dashboard_disclaimer),
            style = OnevType.small,
            color = colors.muted,
        )
    }

    if (showOverlayDialog) {
        OnevDialog(
            title = stringResource(R.string.dashboard_dialog_overlay_title),
            message = stringResource(R.string.dashboard_dialog_overlay_message),
            confirmLabel = stringResource(R.string.action_open_settings),
            onConfirm = {
                showOverlayDialog = false
                pendingEnable = true
                val opened = PermissionManager.openSettings(context, PermissionManager.overlaySettingsIntent(context))
                if (!opened) {
                    pendingEnable = false
                    message = context.getString(R.string.dashboard_msg_overlay_settings_failed)
                }
            },
            onDismiss = { showOverlayDialog = false },
            dismissLabel = stringResource(R.string.action_not_now),
        )
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = OnevDesign.colors
    Column(modifier) {
        SectionLabel(label)
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = OnevType.wordmarkLarge.copy(fontSize = 24.sp, lineHeight = 28.sp),
            color = colors.text,
        )
    }
}

@Composable
private fun StepRow(number: String, text: String) {
    val colors = OnevDesign.colors
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        SectionLabel(number, modifier = Modifier.width(30.dp).padding(top = 3.dp))
        Text(text, style = OnevType.body, color = colors.secondary, modifier = Modifier.weight(1f))
    }
}
