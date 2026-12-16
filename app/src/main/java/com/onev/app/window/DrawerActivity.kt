package com.onev.app.window

import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.data.AppCatalog
import com.onev.app.window.data.DisplayMetricsReader
import com.onev.app.window.floating.EngineErrorMessages
import com.onev.app.window.floating.LaunchCoordinator
import com.onev.app.window.i18n.ProvideLocalizedContext
import com.onev.app.window.launcher.CompactDock
import com.onev.app.window.launcher.LauncherPanel
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevTheme
import com.onev.app.window.ui.theme.OnevType
import com.onev.app.window.ui.theme.resolveDarkTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Translucent, task-isolated overlay surface launched by the sidebar service
 * when the Rust state machine opens the drawer. It now presents a compact
 * icon dock near the active edge; the search action expands the full
 * application browser. Finishing it closes the drawer in the engine so the
 * edge handle returns.
 */
class DrawerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)

        EngineRepository.setDisplay(DisplayMetricsReader.read(this))
        if (!EngineRepository.snapshot.value.sidebar.drawerOpen) {
            EngineRepository.sidebarOpen()
        }
        EngineRepository.clearQuery()

        setContent {
            DrawerScreen(onDismiss = { dismissDrawer() })
        }
    }

    private fun dismissDrawer() {
        if (isFinishing || isDestroyed) return
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            dismissDrawer()
        }
    }

    override fun onDestroy() {
        EngineRepository.clearQuery()
        if (!isChangingConfigurations) {
            EngineRepository.sidebarClose()
        }
        super.onDestroy()
    }
}

@Composable
private fun DrawerScreen(onDismiss: () -> Unit) {
    val snapshot by EngineRepository.snapshot.collectAsStateWithLifecycle()
    val appsByPackage by AppCatalog.byPackage.collectAsStateWithLifecycle()
    ProvideLocalizedContext(snapshot.config.language) {
        val darkTheme = resolveDarkTheme(snapshot.config.theme)
        OnevTheme(darkTheme = darkTheme) {
            val colors = OnevDesign.colors
            val context = LocalContext.current
            val density = LocalDensity.current
            val config = snapshot.config
            val drawerWidthPx = snapshot.sidebar.drawerWidthPx.coerceAtLeast(1)
            val drawerWidthDp = with(density) { drawerWidthPx.toDp() }
            val dockWidthPx = snapshot.sidebar.dockWidthPx.takeIf { it > 0 }
                ?: with(density) { 80.dp.roundToPx() }
            val dockWidthDp = with(density) { dockWidthPx.toDp() }
            val isRight = config.isRightEdge
            val reduceMotion = config.reduceMotion
            val scope = rememberCoroutineScope()
            val slide = remember { Animatable(if (reduceMotion) 0f else 1f) }
            var closing by remember { mutableStateOf(false) }
            var expanded by rememberSaveable { mutableStateOf(false) }
            var errorMessage by remember { mutableStateOf<String?>(null) }
            var tooltip by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(tooltip) {
                if (tooltip != null) {
                    delay(1800)
                    tooltip = null
                }
            }

            fun closeAnimated() {
                if (closing) return
                closing = true
                if (reduceMotion) {
                    onDismiss()
                } else {
                    scope.launch {
                        slide.animateTo(1f, tween(durationMillis = 160, easing = FastOutSlowInEasing))
                        onDismiss()
                    }
                }
            }

            fun launchApp(packageName: String) {
                if (closing) return
                errorMessage = null
                val outcome = LaunchCoordinator.launch(context, packageName)
                if (outcome.launched) {
                    if (outcome.showNotice) {
                        Toast.makeText(context, outcome.message, Toast.LENGTH_SHORT).show()
                    }
                    closing = true
                    onDismiss()
                } else {
                    errorMessage = outcome.message
                }
            }

            fun floatPanel() {
                if (closing) return
                errorMessage = null
                val result = EngineRepository.openPanel()
                val error = result.error
                if (error != null) {
                    errorMessage = EngineErrorMessages.localize(context, error)
                } else {
                    closing = true
                    onDismiss()
                }
            }

            // Slide in once on first composition.
            LaunchedEffect(Unit) {
                if (reduceMotion) {
                    slide.snapTo(0f)
                } else {
                    slide.animateTo(0f, tween(durationMillis = 210, easing = FastOutSlowInEasing))
                }
            }

            // If the engine closes the drawer externally (e.g. sidebar stopped),
            // leave gracefully.
            val drawerOpen = snapshot.sidebar.drawerOpen
            LaunchedEffect(drawerOpen) {
                if (!drawerOpen) {
                    closeAnimated()
                }
            }

            BackHandler(enabled = true) {
                if (expanded) expanded = false else closeAnimated()
            }

            val translationDirection = if (isRight) 1f else -1f
            val edgeAlignment = if (isRight) Alignment.CenterEnd else Alignment.CenterStart
            val edgeShiftPx = (if (expanded) drawerWidthPx else dockWidthPx) + with(density) { 8.dp.toPx() }
            val backdropDim = if (config.dimBackground) {
                (if (expanded) 0.55f else 0.32f) * (1f - slide.value)
            } else {
                0f
            }
            val footerText = stringResource(R.string.launcher_footer_apps, snapshot.launcher.catalogSize)

            Box(Modifier.fillMaxSize()) {
                // Backdrop: dims the app behind when enabled and always dismisses
                // the dock/browser on tap.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = backdropDim.coerceIn(0f, 1f)))
                        .pointerInput(Unit) { detectTapGestures { closeAnimated() } },
                )

                if (!expanded) {
                    Box(
                        modifier = Modifier
                            .align(edgeAlignment)
                            .padding(horizontal = 8.dp)
                            .width(dockWidthDp)
                            .fillMaxHeight(0.68f)
                            .graphicsLayer { translationX = translationDirection * edgeShiftPx * slide.value },
                    ) {
                        CompactDock(
                            snapshot = snapshot,
                            appsByPackage = appsByPackage,
                            onLaunch = { packageName -> launchApp(packageName) },
                            onOpenBrowser = { expanded = true },
                            onShowLabel = { _, label -> tooltip = label },
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(edgeAlignment)
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                            .width(drawerWidthDp)
                            .fillMaxHeight()
                            .graphicsLayer { translationX = translationDirection * edgeShiftPx * slide.value },
                    ) {
                        val browserShape = RoundedCornerShape(14.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(browserShape)
                                .border(1.dp, colors.border, browserShape),
                        ) {
                            LauncherPanel(
                                snapshot = snapshot,
                                appsByPackage = appsByPackage,
                                title = null,
                                onQueryChange = { query -> EngineRepository.setQuery(query) },
                                onLaunch = { packageName -> launchApp(packageName) },
                                onClose = { closeAnimated() },
                                onFloat = { floatPanel() },
                                onCollapse = { expanded = false },
                                errorMessage = errorMessage,
                                footerText = footerText,
                                modifier = Modifier.fillMaxSize().imePadding(),
                            )
                        }
                    }
                }

                // Long-press label tooltip shown beside the dock.
                val label = tooltip
                if (label != null) {
                    val tooltipShape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = if (isRight) 16.dp else 104.dp,
                                end = if (isRight) 104.dp else 16.dp,
                            ),
                        contentAlignment = if (isRight) Alignment.CenterEnd else Alignment.CenterStart,
                    ) {
                        Text(
                            text = label,
                            style = OnevType.label,
                            color = Color(0xFFFAFAFA),
                            maxLines = 2,
                            modifier = Modifier
                                .clip(tooltipShape)
                                .background(Color(0xFF171717))
                                .border(1.dp, Color(0xFF262626), tooltipShape)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
    }
}
