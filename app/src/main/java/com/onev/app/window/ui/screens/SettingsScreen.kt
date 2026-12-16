package com.onev.app.window.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.onev.app.window.R
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.ui.components.Hairline
import com.onev.app.window.ui.components.InfoRow
import com.onev.app.window.ui.components.OnevCard
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.components.SegmentedControl
import com.onev.app.window.ui.components.SettingRow
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType
import org.json.JSONObject

@Composable
fun SettingsScreen(
    snapshot: EngineSnapshot,
    onOpenSub: (String) -> Unit,
) {
    val colors = OnevDesign.colors
    val config = snapshot.config
    val themeLabel = when (config.theme) {
        "light" -> stringResource(R.string.theme_light)
        "system" -> stringResource(R.string.theme_system)
        else -> stringResource(R.string.theme_dark)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 18.dp, bottom = 28.dp),
    ) {
        SectionLabel(stringResource(R.string.settings_section_configure))
        Spacer(Modifier.height(10.dp))
        OnevCard(padding = 0.dp) {
            SettingRow(
                title = stringResource(R.string.settings_floating_title),
                onClick = { onOpenSub("floating") },
                subtitle = stringResource(R.string.settings_floating_sub),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Hairline()
            SettingRow(
                title = stringResource(R.string.settings_appearance_title),
                onClick = { onOpenSub("appearance") },
                subtitle = stringResource(R.string.settings_appearance_sub),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Hairline()
            SettingRow(
                title = stringResource(R.string.settings_permissions_title),
                onClick = { onOpenSub("permissions") },
                subtitle = stringResource(R.string.settings_permissions_sub),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        // ---- Language ----------------------------------------------------------
        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.settings_section_language))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            Text(
                text = stringResource(R.string.settings_language_title),
                style = OnevType.bodyMedium,
                color = colors.text,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.settings_language_sub),
                style = OnevType.small,
                color = colors.muted,
            )
            Spacer(Modifier.height(12.dp))
            SegmentedControl(
                options = listOf(
                    "id" to stringResource(R.string.settings_language_id),
                    "en" to stringResource(R.string.settings_language_en),
                ),
                selected = config.language,
                onSelect = { language ->
                    EngineRepository.updateConfig(JSONObject().put("language", language))
                },
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.settings_section_about))
        Spacer(Modifier.height(10.dp))
        OnevCard(padding = 0.dp) {
            SettingRow(
                title = stringResource(R.string.settings_about_title),
                onClick = { onOpenSub("about") },
                subtitle = stringResource(R.string.settings_about_sub),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel(stringResource(R.string.settings_section_engine))
        Spacer(Modifier.height(10.dp))
        OnevCard {
            InfoRow(stringResource(R.string.settings_engine_core), "Rust ${snapshot.engineVersion}")
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.settings_engine_apps), snapshot.launcher.catalogSize.toString())
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.settings_engine_pinned), snapshot.launcher.favorites.size.toString())
            Spacer(Modifier.height(8.dp))
            InfoRow(
                stringResource(R.string.settings_engine_panels),
                stringResource(R.string.settings_engine_panels_value, snapshot.windows.panels.size),
            )
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.settings_engine_theme), themeLabel)
        }
    }
}
