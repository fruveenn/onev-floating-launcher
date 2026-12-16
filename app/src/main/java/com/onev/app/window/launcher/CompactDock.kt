package com.onev.app.window.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onev.app.window.R
import com.onev.app.window.core.EngineSnapshot
import com.onev.app.window.data.AppEntry
import com.onev.app.window.ui.components.AppIcon
import com.onev.app.window.ui.components.IconAction
import com.onev.app.window.ui.theme.OnevType

/**
 * Compact floating vertical application dock: icon-only, scrollable, attached
 * near the active screen edge with a subtle border and controlled opacity.
 * Tapping an app launches it, long-pressing reveals its name, and the search
 * action expands the full application browser (search, favorites, pinning,
 * ordering) implemented by [LauncherPanel].
 */
@Composable
fun CompactDock(
    snapshot: EngineSnapshot,
    appsByPackage: Map<String, AppEntry>,
    onLaunch: (String) -> Unit,
    onOpenBrowser: () -> Unit,
    onShowLabel: (packageName: String, label: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val launcher = snapshot.launcher
    val dockPackages = remember(launcher.favorites, launcher.installedOrder) {
        val favorites = launcher.favorites
        val seen = HashSet<String>()
        val ordered = ArrayList<String>(launcher.installedOrder.size)
        for (pkg in favorites) if (seen.add(pkg)) ordered.add(pkg)
        for (pkg in launcher.installedOrder) if (seen.add(pkg)) ordered.add(pkg)
        ordered
    }
    val selectedPackage = launcher.lastLaunched
    val shape = RoundedCornerShape(16.dp)
    val dockBackground = Color(0xFF090909).copy(alpha = 0.94f)
    val dockBorder = Color(0xFF262626)
    val foreground = Color(0xFFFAFAFA)
    val dockDescription = stringResource(R.string.dock_content_desc)

    Column(
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .background(dockBackground)
            .border(1.dp, dockBorder, shape)
            .semantics { contentDescription = dockDescription },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(46.dp).padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.brand_wordmark),
                style = OnevType.wordmark.copy(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
                color = foreground,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            IconAction(
                icon = Icons.Filled.Search,
                contentDescription = stringResource(R.string.dock_browser),
                onClick = onOpenBrowser,
                tint = foreground,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF171717)))

        if (dockPackages.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.dock_empty),
                    style = OnevType.small,
                    color = Color(0xFFA1A1AA),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                items(items = dockPackages, key = { it }) { packageName ->
                    val label = appsByPackage[packageName]?.label ?: packageName
                    DockAppCell(
                        packageName = packageName,
                        label = label,
                        selected = packageName == selectedPackage,
                        onClick = { onLaunch(packageName) },
                        onLongClick = { onShowLabel(packageName, label) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockAppCell(
    packageName: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cellShape = RoundedCornerShape(10.dp)
    val highlight = Color(0xFFFAFAFA).copy(alpha = if (selected) 0.10f else 0f)
    val borderColor = Color(0xFFFAFAFA).copy(alpha = if (selected) 0.10f else 0f)
    Box(
        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(cellShape)
                .background(highlight)
                .border(1.dp, borderColor, cellShape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .semantics {
                    contentDescription = label
                },
            contentAlignment = Alignment.Center,
        ) {
            AppIcon(packageName = packageName, label = label, size = 38.dp)
        }
    }
}
