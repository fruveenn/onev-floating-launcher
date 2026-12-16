package com.onev.app.window.sidebar

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.onev.app.window.R
import com.onev.app.window.core.OnevConfig
import kotlin.math.abs

/**
 * Content of the edge-handle overlay window.
 *
 * The overlay window is widened by the service into an invisible touch target,
 * while the visible handle is a 4-6dp wide, 80-110dp tall rounded neutral bar
 * attached to the active screen edge. It is slightly translucent, supports
 * swipe (progress/velocity sent to the Rust sidebar state machine) and tap,
 * and gives subtle haptic feedback when enabled.
 */
@Composable
fun HandleContent(
    config: OnevConfig,
    dragging: Boolean,
    drawerWidthPx: Int,
    handleX: Int,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (progress: Float, velocity: Float) -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val currentConfig by rememberUpdatedState(config)
    val currentWidth by rememberUpdatedState(drawerWidthPx)
    val currentHandleX by rememberUpdatedState(handleX)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentOnTap by rememberUpdatedState(onTap)

    val isRight = config.isRightEdge
    val alignment = if (isRight) Alignment.CenterEnd else Alignment.CenterStart
    val effectiveAlpha = (if (dragging) config.handleOpacity + 0.16f else config.handleOpacity).coerceIn(0.15f, 1f)
    val barWidth by animateDpAsState(
        targetValue = (if (dragging) config.handleWidthDp + 0.8f else config.handleWidthDp)
            .coerceIn(4f, 6f)
            .dp,
        animationSpec = tween(durationMillis = if (config.reduceMotion) 0 else 120),
        label = "handleBarWidth",
    )
    val handleDescription = stringResource(R.string.handle_content_description)
    val openActionLabel = stringResource(R.string.handle_open_action)

    Box(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                contentDescription = handleDescription
                role = Role.Button
                if (config.openDrawerOnTap) {
                    onClick(label = openActionLabel) {
                        currentOnTap()
                        true
                    }
                }
            }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    val edgeDirection = if (currentConfig.edge == "right") -1f else 1f
                    // The overlay window itself shifts while dragging, so convert
                    // the local pointer delta back to screen space using the
                    // handle offset the engine reports in the snapshot.
                    val startHandleX = currentHandleX
                    var draggingNow = false
                    var maxDistance = 0f
                    var progress = 0f
                    var vanished = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            vanished = true
                            break
                        }
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!change.pressed) break
                        val totalDx = (change.position.x - down.position.x) + (currentHandleX - startHandleX)
                        maxDistance = maxOf(maxDistance, abs(totalDx))
                        if (!draggingNow && abs(totalDx) > slop) {
                            draggingNow = true
                            currentOnDragStart()
                            if (currentConfig.haptics) {
                                view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            }
                        }
                        if (draggingNow) {
                            progress = (totalDx * edgeDirection / currentWidth.coerceAtLeast(1)).coerceIn(0f, 1f)
                            currentOnDrag(progress)
                            if (progress > 0f) change.consume()
                        }
                    }
                    if (draggingNow) {
                        val rawVelocity = if (vanished) {
                            0f
                        } else {
                            tracker.calculateVelocity().x * edgeDirection / currentWidth.coerceAtLeast(1)
                        }
                        currentOnDragEnd(progress, if (rawVelocity.isFinite()) rawVelocity else 0f)
                    } else if (maxDistance <= slop && currentConfig.openDrawerOnTap) {
                        if (currentConfig.haptics) {
                            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        }
                        currentOnTap()
                    }
                }
            },
        contentAlignment = alignment,
    ) {
        // Visible capsule: dark neutral grey, rounded at both ends, translucent.
        Box(
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .fillMaxHeight()
                .width(barWidth)
                .clip(CircleShape)
                .background(Color(0xFF262626).copy(alpha = effectiveAlpha)),
            contentAlignment = Alignment.Center,
        ) {
            // Faint neutral core keeps the handle legible on dark wallpapers.
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .fillMaxHeight(0.38f)
                    .clip(CircleShape)
                    .background(Color(0xFFA1A1AA).copy(alpha = 0.55f)),
            )
        }
    }
}
