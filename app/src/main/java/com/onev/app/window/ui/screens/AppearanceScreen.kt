package com.onev.app.window.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.onev.app.window.R
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.core.OnevConfig
import com.onev.app.window.ui.components.OnevButton
import com.onev.app.window.ui.components.OnevCard
import com.onev.app.window.ui.components.OnevSlider
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.components.SegmentedControl
import com.onev.app.window.ui.components.SwitchRow
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType
import org.json.JSONObject
import kotlin.math.roundToInt

@Composable
fun AppearanceScreen(snapshot: EngineSnapshot) {
    val config = snapshot.config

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
        // ---- Theme -------------------------------------------------------------
        SectionLabel(stringResource(R.string.appearance_theme_section))
        Spacer(Modifier.height(10.dp))
        SegmentedControl(
            options = listOf(
                "dark" to stringResource(R.string.theme_dark),
                "light" to stringResource(R.string.theme_light),
                "system" to stringResource(R.string.theme_system),
            ),
            selected = config.theme,
            onSelect = { patch("theme", it) },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.appearance_theme_note),
            style = OnevType.small,
            color = OnevDesign.colors.muted,
        )

        // ---- Edge handle -------------------------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.appearance_handle_section))
        Spacer(Modifier.height(10.dp))
        HandlePreview(config)
        Spacer(Modifier.height(12.dp))
        SegmentedControl(
            options = listOf(
                "left" to stringResource(R.string.appearance_handle_left),
                "right" to stringResource(R.string.appearance_handle_right),
            ),
            selected = config.edge,
            onSelect = { patch("edge", it) },
        )
        Spacer(Modifier.height(14.dp))
        OnevSlider(
            label = stringResource(R.string.appearance_handle_position),
            value = config.handlePosition,
            range = 0f..1f,
            valueLabel = { "${(it * 100f).roundToInt()}%" },
            onValueChange = { patch("handlePosition", it.toDouble()) },
        )
        OnevSlider(
            label = stringResource(R.string.appearance_handle_width),
            value = config.handleWidthDp,
            range = 4f..6f,
            valueLabel = { "%.1f dp".format(it) },
            onValueChange = { patch("handleWidthDp", it.toDouble()) },
        )
        OnevSlider(
            label = stringResource(R.string.appearance_handle_height),
            value = config.handleHeightDp,
            range = 80f..110f,
            valueLabel = { "${it.roundToInt()} dp" },
            onValueChange = { patch("handleHeightDp", it.toDouble()) },
        )
        OnevSlider(
            label = stringResource(R.string.appearance_handle_opacity),
            value = config.handleOpacity,
            range = 0.2f..1f,
            valueLabel = { "${(it * 100f).roundToInt()}%" },
            onValueChange = { patch("handleOpacity", it.toDouble()) },
        )
        SwitchRow(
            title = stringResource(R.string.appearance_handle_tap_title),
            description = stringResource(R.string.appearance_handle_tap_desc),
            checked = config.openDrawerOnTap,
            onCheckedChange = { patch("openDrawerOnTap", it) },
        )

        // ---- Dock / browser ----------------------------------------------------
        Spacer(Modifier.height(16.dp))
        SectionLabel(stringResource(R.string.appearance_drawer_section))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            OnevSlider(
                label = stringResource(R.string.appearance_dock_width),
                value = config.dockWidthDp,
                range = 76f..88f,
                valueLabel = { "${it.roundToInt()} dp" },
                onValueChange = { patch("dockWidthDp", it.toDouble()) },
            )
            Spacer(Modifier.height(6.dp))
            OnevSlider(
                label = stringResource(R.string.appearance_drawer_width),
                value = config.drawerWidthFraction * 100f,
                range = 62f..94f,
                valueLabel = { "${it.roundToInt()}%" },
                onValueChange = { patch("drawerWidthFraction", (it / 100f).toDouble()) },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.appearance_drawer_note),
                style = OnevType.small,
                color = OnevDesign.colors.muted,
            )
        }
        Spacer(Modifier.height(8.dp))
        SwitchRow(
            title = stringResource(R.string.appearance_dim_title),
            description = stringResource(R.string.appearance_dim_desc),
            checked = config.dimBackground,
            onCheckedChange = { patch("dimBackground", it) },
        )
        SwitchRow(
            title = stringResource(R.string.appearance_show_labels_title),
            description = stringResource(R.string.appearance_show_labels_desc),
            checked = config.showLabels,
            onCheckedChange = { patch("showLabels", it) },
        )
        SwitchRow(
            title = stringResource(R.string.appearance_haptics_title),
            description = stringResource(R.string.appearance_haptics_desc),
            checked = config.haptics,
            onCheckedChange = { patch("haptics", it) },
        )
        SwitchRow(
            title = stringResource(R.string.appearance_reduce_motion_title),
            description = stringResource(R.string.appearance_reduce_motion_desc),
            checked = config.reduceMotion,
            onCheckedChange = { patch("reduceMotion", it) },
        )

        // ---- Reset -------------------------------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.appearance_reset_section))
        Spacer(Modifier.height(10.dp))
        OnevButton(
            text = stringResource(R.string.appearance_reset_button),
            onClick = { EngineRepository.updateConfig(defaultAppearancePatch()) },
            primary = false,
        )
    }
}

@Composable
private fun HandlePreview(config: OnevConfig) {
    val colors = OnevDesign.colors
    val isRight = config.isRightEdge
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(shape)
            .background(colors.background)
            .border(1.dp, colors.border, shape),
    ) {
        val capsuleHeight = config.handleHeightDp.coerceIn(80f, 110f) * 0.82f
        val capsuleWidth = config.handleWidthDp.coerceIn(4f, 6f) * 1.4f
        val topOffset = ((132f - capsuleHeight) * config.handlePosition).coerceAtLeast(0f)
        val barShape = CircleShape
        Box(
            modifier = Modifier
                .align(if (isRight) Alignment.TopEnd else Alignment.TopStart)
                .padding(top = topOffset.dp, start = 4.dp, end = 4.dp)
                .width(capsuleWidth.dp)
                .height(capsuleHeight.dp)
                .clip(barShape)
                .background(Color(0xFF262626).copy(alpha = config.handleOpacity.coerceIn(0.2f, 1f))),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .fillMaxHeight(0.38f)
                    .clip(CircleShape)
                    .background(Color(0xFFA1A1AA).copy(alpha = 0.55f)),
            )
        }
        SectionLabel(
            text = stringResource(R.string.appearance_preview),
            color = colors.muted.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
        )
    }
}

private fun defaultAppearancePatch(): JSONObject = JSONObject()
    .put("theme", "dark")
    .put("edge", "left")
    .put("handleWidthDp", 5.0)
    .put("handleHeightDp", 96.0)
    .put("handleOpacity", 0.68)
    .put("handlePosition", 0.5)
    .put("drawerWidthFraction", 0.84)
    .put("dockWidthDp", 80.0)
    .put("dimBackground", true)
    .put("showLabels", true)
    .put("haptics", true)
    .put("reduceMotion", false)
    .put("openDrawerOnTap", true)
