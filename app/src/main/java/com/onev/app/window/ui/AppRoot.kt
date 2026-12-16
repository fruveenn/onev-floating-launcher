package com.onev.app.window.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onev.app.window.R
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.data.AppCatalog
import com.onev.app.window.floating.FreeformSupport
import com.onev.app.window.i18n.ProvideLocalizedContext
import com.onev.app.window.permissions.PermissionManager
import com.onev.app.window.sidebar.SidebarRuntime
import com.onev.app.window.ui.components.Hairline
import com.onev.app.window.ui.components.IconAction
import com.onev.app.window.ui.components.OnevWordmark
import com.onev.app.window.ui.components.SectionLabel
import com.onev.app.window.ui.screens.AboutScreen
import com.onev.app.window.ui.screens.AppearanceScreen
import com.onev.app.window.ui.screens.DashboardScreen
import com.onev.app.window.ui.screens.FavoritesScreen
import com.onev.app.window.ui.screens.FloatingWindowsScreen
import com.onev.app.window.ui.screens.InstalledAppsScreen
import com.onev.app.window.ui.screens.PermissionsScreen
import com.onev.app.window.ui.screens.SettingsScreen
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevTheme
import com.onev.app.window.ui.theme.OnevType
import com.onev.app.window.ui.theme.resolveDarkTheme

private val TAB_ROUTES = listOf("home", "apps", "favorites", "settings")

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val snapshot by EngineRepository.snapshot.collectAsStateWithLifecycle()
    val appsByPackage by AppCatalog.byPackage.collectAsStateWithLifecycle()
    val sidebarRunning by SidebarRuntime.running.collectAsStateWithLifecycle()

    var stack by rememberSaveable { mutableStateOf(listOf("home")) }
    var permTick by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permTick++
                AppCatalog.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionStatus = remember(permTick) { PermissionManager.read(context) }
    val freeform = remember { FreeformSupport.detect(context) }

    val darkTheme = resolveDarkTheme(snapshot.config.theme)
    ProvideLocalizedContext(snapshot.config.language) {
        OnevTheme(darkTheme = darkTheme) {
        val colors = OnevDesign.colors
        val view = LocalView.current
        SideEffect {
            val activity = view.context as? Activity
            val window = activity?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }

        val currentRoute = stack.lastOrNull() ?: "home"
        val canGoBack = stack.size > 1
        val activeTab = if (stack.first() in TAB_ROUTES) stack.first() else "settings"

        fun openTab(tab: String) {
            stack = listOf(tab)
        }

        fun openSub(route: String) {
            stack = stack + route
        }

        fun goBack() {
            if (stack.size > 1) stack = stack.dropLast(1)
        }

        BackHandler(enabled = canGoBack) { goBack() }

        Column(Modifier.fillMaxSize().background(colors.background)) {
            Column(Modifier.fillMaxWidth().background(colors.background).statusBarsPadding()) {
                AppTopBar(
                    route = currentRoute,
                    canGoBack = canGoBack,
                    running = sidebarRunning,
                    onBack = { goBack() },
                )
                Hairline()
            }

            Box(Modifier.fillMaxWidth().weight(1f).imePadding()) {
                when (currentRoute) {
                    "home" -> DashboardScreen(
                        snapshot = snapshot,
                        appsByPackage = appsByPackage,
                        permissionStatus = permissionStatus,
                        freeform = freeform,
                        sidebarRunning = sidebarRunning,
                        onOpenSub = { openSub(it) },
                    )

                    "apps" -> InstalledAppsScreen(
                        snapshot = snapshot,
                        appsByPackage = appsByPackage,
                    )

                    "favorites" -> FavoritesScreen(
                        snapshot = snapshot,
                        appsByPackage = appsByPackage,
                        onOpenTab = { openTab(it) },
                    )

                    "settings" -> SettingsScreen(
                        snapshot = snapshot,
                        onOpenSub = { openSub(it) },
                    )

                    "floating" -> FloatingWindowsScreen(
                        snapshot = snapshot,
                        permissionStatus = permissionStatus,
                        freeform = freeform,
                        sidebarRunning = sidebarRunning,
                        onOpenSub = { openSub(it) },
                    )

                    "appearance" -> AppearanceScreen(snapshot = snapshot)

                    "permissions" -> PermissionsScreen(
                        snapshot = snapshot,
                        permissionStatus = permissionStatus,
                        freeform = freeform,
                        sidebarRunning = sidebarRunning,
                        onRefreshPermissions = { permTick++ },
                    )

                    "about" -> AboutScreen(snapshot = snapshot)

                    else -> DashboardScreen(
                        snapshot = snapshot,
                        appsByPackage = appsByPackage,
                        permissionStatus = permissionStatus,
                        freeform = freeform,
                        sidebarRunning = sidebarRunning,
                        onOpenSub = { openSub(it) },
                    )
                }
            }

            Column(Modifier.fillMaxWidth().background(colors.background)) {
                Hairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(58.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BottomTab(Icons.Filled.Home, stringResource(R.string.nav_home), activeTab == "home") { openTab("home") }
                    BottomTab(Icons.AutoMirrored.Filled.List, stringResource(R.string.nav_apps), activeTab == "apps") { openTab("apps") }
                    BottomTab(Icons.Filled.Star, stringResource(R.string.nav_favorites), activeTab == "favorites") { openTab("favorites") }
                    BottomTab(Icons.Filled.Settings, stringResource(R.string.nav_settings), activeTab == "settings") { openTab("settings") }
                }
            }
        }
        }
    }
}

@Composable
private fun AppTopBar(route: String, canGoBack: Boolean, running: Boolean, onBack: () -> Unit) {
    val colors = OnevDesign.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            canGoBack -> {
                IconAction(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cd_back), onBack, tint = colors.text)
                Spacer(Modifier.width(2.dp))
                Text(
                    text = titleFor(route),
                    style = OnevType.title,
                    color = colors.text,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
            }

            route == "home" -> {
                Row(
                    modifier = Modifier.padding(start = 6.dp).weight(1f),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    OnevWordmark(tint = colors.text, modifier = Modifier.height(18.dp).width(68.dp))
                    Spacer(Modifier.width(8.dp))
                    SectionLabel(stringResource(R.string.top_tagline), modifier = Modifier.padding(bottom = 5.dp))
                }
                RunningBadge(running)
            }

            else -> {
                Text(
                    text = titleFor(route),
                    style = OnevType.title,
                    color = colors.text,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RunningBadge(running: Boolean) {
    val colors = OnevDesign.colors
    Row(
        modifier = Modifier.padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (running) colors.text else colors.muted.copy(alpha = 0.5f)),
        )
        Spacer(Modifier.width(6.dp))
        SectionLabel(
            text = stringResource(if (running) R.string.top_running else R.string.top_off),
            color = if (running) colors.secondary else colors.muted,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BottomTab(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = OnevDesign.colors
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .selectable(selected = selected, onClick = onClick, role = Role.Tab),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) colors.text else colors.muted,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = OnevType.small.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            ),
            color = if (selected) colors.text else colors.muted,
            maxLines = 1,
        )
    }
}

@Composable
private fun titleFor(route: String): String = when (route) {
    "home" -> stringResource(R.string.title_home)
    "apps" -> stringResource(R.string.title_apps)
    "favorites" -> stringResource(R.string.title_favorites)
    "settings" -> stringResource(R.string.title_settings)
    "floating" -> stringResource(R.string.title_floating)
    "appearance" -> stringResource(R.string.title_appearance)
    "permissions" -> stringResource(R.string.title_permissions)
    "about" -> stringResource(R.string.title_about)
    else -> stringResource(R.string.title_home)
}
