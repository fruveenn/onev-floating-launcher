package com.onev.app.window.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.onev.app.window.R
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.data.AppEntry
import com.onev.app.window.floating.LaunchCoordinator
import com.onev.app.window.ui.components.AppRow
import com.onev.app.window.ui.components.NoticeStrip
import com.onev.app.window.ui.components.OnevButton
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType

@Composable
fun FavoritesScreen(
    snapshot: EngineSnapshot,
    appsByPackage: Map<String, AppEntry>,
    onOpenTab: (String) -> Unit,
) {
    val colors = OnevDesign.colors
    val context = LocalContext.current
    val favorites = snapshot.launcher.favorites
    var message by remember { mutableStateOf<String?>(null) }

    if (favorites.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 28.dp),
        ) {
            SectionLabel(stringResource(R.string.favorites_section))
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.favorites_empty_title), style = OnevType.title, color = colors.text)
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.favorites_empty_body),
                style = OnevType.body,
                color = colors.secondary,
            )
            Spacer(Modifier.height(16.dp))
            OnevButton(
                text = stringResource(R.string.favorites_browse),
                onClick = { onOpenTab("apps") },
                primary = false,
                fillWidth = false,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
    ) {
        item(key = "header") {
            Column(Modifier.padding(horizontal = 20.dp)) {
                SectionLabel(stringResource(R.string.favorites_section))
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.favorites_header_desc),
                    style = OnevType.small,
                    color = colors.secondary,
                )
            }
        }

        if (message != null) {
            item(key = "message") {
                NoticeStrip(
                    text = message!!,
                    actionLabel = stringResource(R.string.action_dismiss),
                    onAction = { message = null },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }

        itemsIndexed(items = favorites, key = { _, packageName -> packageName }) { index, packageName ->
            val label = appsByPackage[packageName]?.label ?: packageName
            AppRow(
                packageName = packageName,
                label = label,
                showLabel = true,
                pinned = true,
                onLaunch = {
                    val outcome = LaunchCoordinator.launch(context, packageName)
                    message = outcome.message
                },
                onTogglePin = { EngineRepository.toggleFavorite(packageName) },
                reorderMode = true,
                canMoveUp = index > 0,
                canMoveDown = index < favorites.lastIndex,
                onMoveUp = { EngineRepository.moveFavorite(packageName, -1) },
                onMoveDown = { EngineRepository.moveFavorite(packageName, 1) },
                modifier = Modifier.padding(top = if (index == 0) 8.dp else 0.dp),
            )
        }
    }
}
