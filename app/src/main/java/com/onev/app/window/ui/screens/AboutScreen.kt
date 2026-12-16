package com.onev.app.window.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.onev.app.window.BuildConfig
import com.onev.app.window.R
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.ui.components.InfoRow
import com.onev.app.window.ui.components.OnevCard
import com.onev.app.window.ui.components.OnevMark
import com.onev.app.window.ui.components.OnevWordmark
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType

@Composable
fun AboutScreen(snapshot: EngineSnapshot) {
    val colors = OnevDesign.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 18.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OnevMark(modifier = Modifier.size(28.dp), tint = colors.text)
            Spacer(Modifier.width(10.dp))
            OnevWordmark(modifier = Modifier.height(24.dp).width(91.dp), tint = colors.text)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.brand_tagline),
            style = OnevType.title,
            color = colors.text,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.about_installed_by),
            style = OnevType.small,
            color = colors.secondary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.about_copyright),
            style = OnevType.small,
            color = colors.muted,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.about_subtitle),
            style = OnevType.body,
            color = colors.secondary,
        )

        Spacer(Modifier.height(20.dp))
        OnevCard {
            InfoRow(stringResource(R.string.about_info_version), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.about_info_build_type), BuildConfig.BUILD_TYPE)
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.about_info_core), "Rust ${snapshot.engineVersion}")
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.about_info_sdk), "26 / 35")
            Spacer(Modifier.height(8.dp))
            InfoRow(stringResource(R.string.about_info_ui), "Kotlin + Jetpack Compose")
        }

        Spacer(Modifier.height(20.dp))
        OnevCard {
            SectionLabel(stringResource(R.string.about_section_architecture))
            Spacer(Modifier.height(10.dp))
            Bullet(stringResource(R.string.about_bullet_rust))
            Bullet(stringResource(R.string.about_bullet_kotlin))
            Bullet(stringResource(R.string.about_bullet_ui))
        }

        Spacer(Modifier.height(12.dp))
        OnevCard {
            SectionLabel(stringResource(R.string.about_section_real))
            Spacer(Modifier.height(10.dp))
            Bullet(stringResource(R.string.about_bullet_state))
            Bullet(stringResource(R.string.about_bullet_catalog))
            Bullet(stringResource(R.string.about_bullet_panels))
            Bullet(stringResource(R.string.about_bullet_freeform))
        }

        Spacer(Modifier.height(12.dp))
        OnevCard {
            SectionLabel(stringResource(R.string.about_section_limits))
            Spacer(Modifier.height(10.dp))
            Bullet(stringResource(R.string.about_limit_other_windows))
            Bullet(stringResource(R.string.about_limit_freeform))
            Bullet(stringResource(R.string.about_limit_service))
            Bullet(stringResource(R.string.about_limit_no_root))
            Bullet(stringResource(R.string.about_limit_testing))
        }
    }
}

@Composable
private fun Bullet(text: String) {
    val colors = OnevDesign.colors
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Text("—", style = OnevType.monoValue, color = colors.muted, modifier = Modifier.width(20.dp))
        Text(text, style = OnevType.small, color = colors.secondary, modifier = Modifier.weight(1f))
    }
}
