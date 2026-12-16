package com.onev.app.window.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.onev.app.window.ui.components.Hairline
import com.onev.app.window.ui.components.NoticeStrip
import com.onev.app.window.ui.components.OnevButton
import com.onev.app.window.ui.components.QuietButton
import com.onev.app.window.ui.components.SearchField
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType

@Composable
fun InstalledAppsScreen(
    snapshot: EngineSnapshot,
    appsByPackage: Map<String, AppEntry>,
) {
    val colors = OnevDesign.colors
    val context = LocalContext.current
    val launcher = snapshot.launcher
    val favorites = launcher.favorites.toSet()
    val items = launcher.installedItems
    val searching = launcher.installedQuery.isNotBlank()
    var reorder by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val reorderActive = reorder && !searching

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp),
    ) {
        item(key = "search") {
            Column(Modifier.padding(horizontal = 20.dp)) {
                SearchField(
                    value = launcher.installedQuery,
                    onValueChange = { EngineRepository.setInstalledQuery(it) },
                    placeholder = stringResource(R.string.apps_filter_placeholder),
                )
            }
        }

        item(key = "toolbar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(
                    if (searching) {
                        stringResource(R.string.apps_count_filtered, items.size, launcher.installedOrder.size)
                    } else {
                        stringResource(R.string.apps_count_all, launcher.installedOrder.size)
                    },
                )
                Spacer(Modifier.weight(1f))
                QuietButton(
                    text = stringResource(if (reorder) R.string.action_done else R.string.apps_reorder),
                    onClick = { reorder = !reorder },
                    enabled = !searching,
                    color = if (reorder) colors.text else colors.secondary,
                )
            }
        }

        if (searching) {
            item(key = "search-note") {
                Text(
                    text = stringResource(R.string.apps_clear_filter_note),
                    style = OnevType.small,
                    color = colors.muted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
        }

        if (message != null) {
            item(key = "message") {
                NoticeStrip(
                    text = message!!,
                    actionLabel = stringResource(R.string.action_dismiss),
                    onAction = { message = null },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }

        if (items.isEmpty()) {
            item(key = "empty") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    SectionLabel(
                        stringResource(if (searching) R.string.apps_empty_no_match else R.string.apps_empty_no_apps),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (searching) {
                            stringResource(R.string.apps_no_match_query, launcher.installedQuery)
                        } else {
                            stringResource(R.string.apps_empty_catalog)
                        },
                        style = OnevType.body,
                        color = colors.secondary,
                    )
                }
            }
        } else {
            itemsIndexed(items = items, key = { _, packageName -> packageName }) { index, packageName ->
                val label = appsByPackage[packageName]?.label ?: packageName
                AppRow(
                    packageName = packageName,
                    label = label,
                    showLabel = true,
                    pinned = packageName in favorites,
                    onLaunch = {
                        val outcome = LaunchCoordinator.launch(context, packageName)
                        message = outcome.message
                        if (outcome.showNotice) {
                            android.widget.Toast.makeText(
                                context,
                                outcome.message,
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    onTogglePin = { EngineRepository.toggleFavorite(packageName) },
                    reorderMode = reorderActive,
                    canMoveUp = index > 0,
                    canMoveDown = index < items.lastIndex,
                    onMoveUp = { EngineRepository.moveApp(packageName, -1) },
                    onMoveDown = { EngineRepository.moveApp(packageName, 1) },
                    rowClickEnabled = !reorderActive,
                )
            }
        }

        item(key = "footer") {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(12.dp))
                Hairline()
                Spacer(Modifier.height(14.dp))
                SectionLabel(stringResource(R.string.apps_order_recents))
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    OnevButton(
                        text = stringResource(R.string.apps_reset_order),
                        onClick = {
                            EngineRepository.resetOrder()
                            message = context.getString(R.string.apps_msg_order_reset)
                        },
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    OnevButton(
                        text = stringResource(R.string.apps_clear_recents),
                        onClick = {
                            EngineRepository.clearRecents()
                            message = context.getString(R.string.apps_msg_recents_cleared)
                        },
                        primary = false,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.apps_footer),
                    style = OnevType.small,
                    color = colors.muted,
                )
            }
        }
    }
}
