package com.onev.app.window.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.onev.app.window.R
import com.onev.app.window.core.AppSection
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.data.AppEntry
import com.onev.app.window.ui.components.AppRow
import com.onev.app.window.ui.components.Hairline
import com.onev.app.window.ui.components.IconAction
import com.onev.app.window.ui.components.NoticeStrip
import com.onev.app.window.ui.components.OnevWordmark
import com.onev.app.window.ui.components.QuietButton
import com.onev.app.window.ui.components.SearchField
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType

/**
 * Full application browser shared by the expanded dock browser and every
 * floating panel. The compact dock itself lives in `CompactDock.kt`.
 * Search, pinning, reordering and launching are delegated to the Rust engine.
 */
@Composable
fun LauncherPanel(
    snapshot: EngineSnapshot,
    appsByPackage: Map<String, AppEntry>,
    title: String?,
    onQueryChange: (String) -> Unit,
    onLaunch: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    headerModifier: Modifier = Modifier,
    minimized: Boolean = false,
    onFloat: (() -> Unit)? = null,
    onMinimize: (() -> Unit)? = null,
    onRestore: (() -> Unit)? = null,
    onCollapse: (() -> Unit)? = null,
    errorMessage: String? = null,
    sections: List<AppSection> = snapshot.launcher.sections,
    query: String = snapshot.launcher.query,
    isSearching: Boolean = snapshot.launcher.isSearching,
    footerText: String? = null,
) {
    val colors = OnevDesign.colors
    val favorites = snapshot.launcher.favorites.toSet()
    var reorder by remember { mutableStateOf(false) }

    if (minimized) {
        val pillShape = RoundedCornerShape(26.dp)
        Row(
            modifier = modifier
                .fillMaxSize()
                .clip(pillShape)
                .background(colors.surface)
                .border(1.dp, colors.border, pillShape)
                .then(headerModifier)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title ?: stringResource(R.string.app_name),
                style = OnevType.label,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onRestore != null) {
                IconAction(
                    Icons.Filled.PlayArrow,
                    stringResource(R.string.launcher_restore_panel),
                    onRestore,
                    tint = colors.text,
                )
            }
            IconAction(Icons.Filled.Close, stringResource(R.string.launcher_close_panel), onClose)
        }
        return
    }

    Column(modifier.fillMaxSize().background(colors.surface)) {
        // ---- Header ------------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(headerModifier)
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (title == null) {
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.weight(1f)) {
                    OnevWordmark(tint = colors.text, modifier = Modifier.height(18.dp).width(68.dp))
                    Spacer(Modifier.width(8.dp))
                    SectionLabel(
                        stringResource(R.string.launcher_floating_launcher),
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                }
                if (onCollapse != null) {
                    IconAction(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        stringResource(R.string.launcher_collapse),
                        onCollapse,
                        tint = colors.text,
                    )
                }
                if (onFloat != null) {
                    QuietButton(text = stringResource(R.string.launcher_float), onClick = onFloat, color = colors.text)
                }
                IconAction(
                    Icons.Filled.Close,
                    stringResource(R.string.launcher_close_launcher),
                    onClose,
                )
            } else {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = OnevType.title,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SectionLabel(stringResource(R.string.launcher_floating_panel))
                }
                if (onMinimize != null) {
                    MinimizeAction(onClick = onMinimize)
                }
                IconAction(Icons.Filled.Close, stringResource(R.string.launcher_close_panel), onClose)
            }
        }

        // ---- Search / reorder toolbar ------------------------------------------
        if (!reorder) {
            SearchField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = stringResource(R.string.launcher_search_placeholder),
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (reorder) {
                SectionLabel(stringResource(R.string.launcher_section_order))
            }
            Spacer(Modifier.weight(1f))
            QuietButton(
                text = stringResource(if (reorder) R.string.launcher_done else R.string.launcher_reorder),
                onClick = {
                    val next = !reorder
                    reorder = next
                    if (next) onQueryChange("")
                },
                color = if (reorder) colors.text else colors.secondary,
            )
        }

        if (errorMessage != null) {
            NoticeStrip(
                text = errorMessage,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
            )
        }

        // ---- Sections ----------------------------------------------------------
        val visibleSections = if (reorder) {
            listOf(AppSection("order", snapshot.launcher.installedOrder))
        } else {
            sections.filter { it.items.isNotEmpty() }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (visibleSections.isEmpty() || visibleSections.all { it.items.isEmpty() }) {
                EmptyState(
                    isSearching = isSearching,
                    query = query,
                    catalogSize = snapshot.launcher.catalogSize,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                ) {
                    for (section in visibleSections) {
                        item(key = "header:${section.id}") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SectionLabel(sectionTitle(section.id))
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = section.items.size.toString().padStart(2, '0'),
                                    style = OnevType.monoValue,
                                    color = colors.muted,
                                )
                            }
                        }
                        items(
                            items = section.items,
                            key = { packageName -> "${section.id}:$packageName" },
                        ) { packageName ->
                            val label = appsByPackage[packageName]?.label ?: packageName
                            val showLabel = if (title == null) snapshot.config.showLabels else true
                            val index = section.items.indexOf(packageName)
                            AppRow(
                                packageName = packageName,
                                label = label,
                                showLabel = showLabel || reorder,
                                pinned = packageName in favorites,
                                onLaunch = { onLaunch(packageName) },
                                onTogglePin = { EngineRepository.toggleFavorite(packageName) },
                                reorderMode = reorder,
                                canMoveUp = index > 0,
                                canMoveDown = index < section.items.lastIndex,
                                onMoveUp = {
                                    if (section.id == "order") EngineRepository.moveApp(packageName, -1)
                                    else if (section.id == "favorites") EngineRepository.moveFavorite(packageName, -1)
                                },
                                onMoveDown = {
                                    if (section.id == "order") EngineRepository.moveApp(packageName, 1)
                                    else if (section.id == "favorites") EngineRepository.moveFavorite(packageName, 1)
                                },
                                iconSize = if (title == null) 34.dp else 30.dp,
                                rowClickEnabled = !reorder,
                            )
                        }
                    }
                }
            }
        }

        // ---- Footer ------------------------------------------------------------
        if (footerText != null && !reorder) {
            Hairline()
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(footerText)
            }
        }
    }
}

@Composable
private fun MinimizeAction(onClick: () -> Unit) {
    val colors = OnevDesign.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(13.dp)
                .height(1.5.dp)
                .background(colors.secondary),
        )
    }
}

@Composable
private fun EmptyState(isSearching: Boolean, query: String, catalogSize: Int) {
    val colors = OnevDesign.colors
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SectionLabel(
            stringResource(if (isSearching) R.string.launcher_empty_no_match else R.string.launcher_empty),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                isSearching -> stringResource(R.string.launcher_no_match_query, query)
                catalogSize == 0 -> stringResource(R.string.launcher_empty_catalog)
                else -> stringResource(R.string.launcher_empty_nothing)
            },
            style = OnevType.body,
            color = colors.secondary,
        )
    }
}

@Composable
private fun sectionTitle(id: String): String = when (id) {
    "favorites" -> stringResource(R.string.launcher_section_pinned)
    "recent" -> stringResource(R.string.launcher_section_recent)
    "all" -> stringResource(R.string.launcher_section_all)
    "results" -> stringResource(R.string.launcher_section_results)
    "order" -> stringResource(R.string.launcher_section_order)
    else -> id.replaceFirstChar { it.uppercase() }
}
