package com.onev.app.window.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.onev.app.window.R
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.floating.EngineErrorMessages
import com.onev.app.window.floating.FreeformReport
import com.onev.app.window.floating.LaunchMode
import com.onev.app.window.permissions.PermissionManager
import com.onev.app.window.permissions.PermissionStatus
import com.onev.app.window.sidebar.SidebarController
import com.onev.app.window.ui.components.Hairline
import com.onev.app.window.ui.components.IconAction
import com.onev.app.window.ui.components.NoticeStrip
import com.onev.app.window.ui.components.OnevButton
import com.onev.app.window.ui.components.OnevCard
import com.onev.app.window.ui.components.OnevSlider
import com.onev.app.window.ui.components.QuietButton
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType
import org.json.JSONObject
import kotlin.math.roundToInt

@Composable
fun FloatingWindowsScreen(
    snapshot: EngineSnapshot,
    permissionStatus: PermissionStatus,
    freeform: FreeformReport,
    sidebarRunning: Boolean,
    onOpenSub: (String) -> Unit,
) {
    val colors = OnevDesign.colors
    val context = LocalContext.current
    val config = snapshot.config
    var message by remember { mutableStateOf<String?>(null) }

    fun patch(key: String, value: Any) {
        EngineRepository.updateConfig(JSONObject().put(key, value))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 18.dp, bottom = 28.dp),
    ) {
        // ---- Freeform for launched apps ---------------------------------------
        SectionLabel(stringResource(R.string.floating_section_freeform))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (freeform.canRequestFreeform) colors.text else colors.muted),
                )
                Spacer(Modifier.width(8.dp))
                Text(freeformHeadline(freeform), style = OnevType.heading, color = colors.text)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = freeformExplanation(freeform),
                style = OnevType.small,
                color = colors.secondary,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.launch_mode_title),
                style = OnevType.bodyMedium,
                color = colors.text,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.launch_mode_desc),
                style = OnevType.small,
                color = colors.secondary,
            )
            Spacer(Modifier.height(6.dp))
            val selectedMode = LaunchMode.fromWire(config.launchMode)
            LaunchModeOption(
                value = LaunchMode.AUTOMATIC,
                title = stringResource(R.string.launch_mode_automatic),
                description = stringResource(R.string.launch_mode_automatic_desc),
                selected = selectedMode == LaunchMode.AUTOMATIC,
                onSelect = { patch("launchMode", it.wire) },
            )
            LaunchModeOption(
                value = LaunchMode.FREEFORM,
                title = stringResource(R.string.launch_mode_freeform),
                description = stringResource(R.string.launch_mode_freeform_desc),
                selected = selectedMode == LaunchMode.FREEFORM,
                onSelect = { patch("launchMode", it.wire) },
            )
            LaunchModeOption(
                value = LaunchMode.SPLIT,
                title = stringResource(R.string.launch_mode_split),
                description = stringResource(R.string.launch_mode_split_desc),
                selected = selectedMode == LaunchMode.SPLIT,
                onSelect = { patch("launchMode", it.wire) },
            )
            LaunchModeOption(
                value = LaunchMode.NORMAL,
                title = stringResource(R.string.launch_mode_normal),
                description = stringResource(R.string.launch_mode_normal_desc),
                selected = selectedMode == LaunchMode.NORMAL,
                onSelect = { patch("launchMode", it.wire) },
            )
            Spacer(Modifier.height(10.dp))
            OnevSlider(
                label = stringResource(R.string.floating_requested_width),
                value = config.freeformWidthFraction * 100f,
                range = 35f..95f,
                valueLabel = { "${it.roundToInt()}%" },
                onValueChange = { patch("freeformWidthFraction", (it / 100f).toDouble()) },
            )
            OnevSlider(
                label = stringResource(R.string.floating_requested_height),
                value = config.freeformHeightFraction * 100f,
                range = 25f..95f,
                valueLabel = { "${it.roundToInt()}%" },
                onValueChange = { patch("freeformHeightFraction", (it / 100f).toDouble()) },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.floating_freeform_note),
                style = OnevType.small,
                color = colors.muted,
            )
            Spacer(Modifier.height(10.dp))
            OnevButton(
                text = stringResource(R.string.floating_open_dev_options),
                onClick = {
                    val opened = PermissionManager.openSettings(context, PermissionManager.developerSettingsIntent())
                    if (!opened) {
                        message = context.getString(R.string.floating_dev_options_failed)
                    }
                },
                primary = false,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.floating_dev_options_hint),
                style = OnevType.small,
                color = colors.muted,
            )
        }

        // ---- OneV floating panels ---------------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.floating_panels_section))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            Text(
                text = stringResource(R.string.floating_panels_desc),
                style = OnevType.small,
                color = colors.secondary,
            )
            Spacer(Modifier.height(12.dp))

            val panels = snapshot.windows.panels
            if (panels.isEmpty()) {
                Text(
                    stringResource(R.string.floating_no_panels),
                    style = OnevType.small,
                    color = colors.muted,
                )
            } else {
                for ((index, panel) in panels.withIndex()) {
                    if (index > 0) {
                        Spacer(Modifier.height(10.dp))
                        Hairline()
                        Spacer(Modifier.height(6.dp))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(panel.title, style = OnevType.bodyMedium, color = colors.text)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (panel.minimized) {
                                    stringResource(R.string.floating_panel_minimized)
                                } else {
                                    "${panel.w} × ${panel.h} px"
                                },
                                style = OnevType.monoValue,
                                color = colors.muted,
                            )
                        }
                        if (panel.minimized) {
                            QuietButton(
                                text = stringResource(R.string.floating_panel_restore),
                                onClick = { EngineRepository.restorePanel(panel.id) },
                                color = colors.text,
                            )
                        } else {
                            QuietButton(
                                text = stringResource(R.string.floating_panel_minimize),
                                onClick = { EngineRepository.minimizePanel(panel.id) },
                            )
                        }
                        IconAction(
                            icon = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.floating_panel_close_cd, panel.title),
                            onClick = { EngineRepository.closePanel(panel.id) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            OnevButton(
                text = stringResource(R.string.floating_new_panel),
                onClick = {
                    message = null
                    when {
                        !permissionStatus.overlayGranted -> {
                            message = context.getString(R.string.floating_msg_overlay_required)
                        }

                        !(sidebarRunning || SidebarController.start(context)) -> {
                            message = context.getString(R.string.floating_msg_service_failed)
                        }

                        else -> {
                            val result = EngineRepository.openPanel()
                            val error = result.error
                            message = when {
                                error == null -> context.getString(R.string.floating_msg_panel_opened)
                                error.contains("limit") -> context.getString(R.string.floating_msg_panel_limit)
                                else -> EngineErrorMessages.localize(context, error)
                            }
                        }
                    }
                },
                primary = false,
                icon = Icons.Filled.Add,
            )

            if (message != null) {
                Spacer(Modifier.height(10.dp))
                NoticeStrip(
                    text = message!!,
                    actionLabel = stringResource(R.string.action_dismiss),
                    onAction = { message = null },
                )
            }
            if (!permissionStatus.overlayGranted || !sidebarRunning) {
                Spacer(Modifier.height(8.dp))
                QuietButton(
                    text = if (!permissionStatus.overlayGranted) {
                        stringResource(R.string.floating_open_permissions)
                    } else {
                        stringResource(R.string.floating_sidebar_not_running)
                    },
                    onClick = { onOpenSub("permissions") },
                    enabled = !permissionStatus.overlayGranted,
                )
            }
        }

        // ---- Action glossary ---------------------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.floating_actions_section))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            ActionExplanation(
                stringResource(R.string.floating_action_hide_title),
                stringResource(R.string.floating_action_hide_body),
            )
            ActionExplanation(
                stringResource(R.string.floating_action_minimize_title),
                stringResource(R.string.floating_action_minimize_body),
            )
            ActionExplanation(
                stringResource(R.string.floating_action_close_title),
                stringResource(R.string.floating_action_close_body),
            )
            ActionExplanation(
                stringResource(R.string.floating_action_close_app_title),
                stringResource(R.string.floating_action_close_app_body),
            )
        }
    }
}

@Composable
private fun LaunchModeOption(
    value: LaunchMode,
    title: String,
    description: String,
    selected: Boolean,
    onSelect: (LaunchMode) -> Unit,
) {
    val colors = OnevDesign.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = { onSelect(value) },
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .border(1.dp, if (selected) colors.text else colors.border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.text),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = OnevType.bodyMedium, color = colors.text)
            Spacer(Modifier.height(2.dp))
            Text(description, style = OnevType.small, color = colors.secondary)
        }
    }
}

@Composable
private fun ActionExplanation(title: String, body: String) {
    val colors = OnevDesign.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(title, style = OnevType.label, color = colors.text)
        Spacer(Modifier.height(2.dp))
        Text(body, style = OnevType.small, color = colors.secondary)
    }
}
