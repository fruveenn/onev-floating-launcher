package com.onev.app.window.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Surface
import com.onev.app.window.R
import com.onev.app.window.data.AppIcons
import com.onev.app.window.ui.theme.OnevDesign
import com.onev.app.window.ui.theme.OnevType

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = OnevDesign.colors.muted) {
    Text(text.uppercase(), style = OnevType.mono, color = color, modifier = modifier)
}

@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = OnevDesign.colors.border) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/** Bordered, flat container. `elevation` is expressed through tone, never shadow. */
@Composable
fun OnevCard(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = OnevDesign.colors
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
            .padding(padding),
        content = content,
    )
}

@Composable
fun OnevButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    fillWidth: Boolean = true,
    icon: ImageVector? = null,
) {
    val colors = OnevDesign.colors
    val shape = RoundedCornerShape(6.dp)
    val background = when {
        primary && enabled -> colors.inverseSurface
        primary -> colors.elevated
        else -> Color.Transparent
    }
    val contentColor = when {
        primary && enabled -> colors.inverseText
        primary -> colors.muted
        enabled -> colors.text
        else -> colors.muted
    }
    val base = if (fillWidth) modifier.fillMaxWidth() else modifier
    Row(
        modifier = base
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(background)
            .then(if (!primary) Modifier.border(1.dp, colors.border, shape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = OnevType.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = contentColor, maxLines = 1)
    }
}

@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = OnevDesign.colors.secondary,
) {
    val colors = OnevDesign.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = OnevType.label, color = if (enabled) color else colors.muted.copy(alpha = 0.6f), maxLines = 1)
    }
}

@Composable
fun IconAction(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = OnevDesign.colors.secondary,
) {
    val colors = OnevDesign.colors
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else colors.muted.copy(alpha = 0.4f),
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) {
    val colors = OnevDesign.colors
    Row(
        modifier = modifier.fillMaxWidth().clickable(enabled = enabled) { onCheckedChange(!checked) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = OnevType.bodyMedium, color = if (enabled) colors.text else colors.muted)
            if (description != null) {
                Spacer(Modifier.height(2.dp))
                Text(description, style = OnevType.small, color = colors.muted)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.inverseText,
                checkedTrackColor = colors.inverseSurface,
                checkedBorderColor = colors.inverseSurface,
                uncheckedThumbColor = colors.muted,
                uncheckedTrackColor = colors.elevated,
                uncheckedBorderColor = colors.border,
            ),
        )
    }
}

@Composable
fun SettingRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingText: String? = null,
    showChevron: Boolean = true,
) {
    val colors = OnevDesign.colors
    Row(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = OnevType.bodyMedium, color = colors.text)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = OnevType.small, color = colors.muted)
            }
        }
        if (trailingText != null) {
            Text(trailingText, style = OnevType.monoValue, color = colors.muted)
            Spacer(Modifier.width(6.dp))
        }
        if (showChevron) {
            Text("\u2192", style = OnevType.body, color = colors.muted)
        }
    }
}

@Composable
fun SegmentedControl(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OnevDesign.colors
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.border, shape)
            .padding(3.dp),
    ) {
        for ((value, label) in options) {
            val active = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (active) colors.inverseSurface else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = OnevType.label,
                    color = if (active) colors.inverseText else colors.secondary,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Text input with a single underline. Used both as the drawer/panel search field
 * and as the installed-apps filter.
 */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val colors = OnevDesign.colors
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = colors.muted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(placeholder, style = OnevType.body, color = colors.muted, maxLines = 1)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = OnevType.body.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.text),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onValueChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_search), tint = colors.muted, modifier = Modifier.size(15.dp))
                }
            }
        }
        Hairline()
    }
}

/**
 * Custom slider drawn with a 2dp track and a small thumb. Implemented with
 * `awaitEachGesture` so the touch target is the full 32dp height.
 */
@Composable
fun OnevSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueLabel: (Float) -> String = { "%.2f".format(it) },
) {
    val colors = OnevDesign.colors
    val currentRange by rememberUpdatedState(range)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    Column(modifier.fillMaxWidth().semantics { contentDescription = label }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = OnevType.body, color = colors.text, modifier = Modifier.weight(1f))
            Text(valueLabel(value), style = OnevType.monoValue, color = colors.secondary)
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun emit(x: Float) {
                            val f = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val start = currentRange.start
                            val end = currentRange.endInclusive
                            currentOnChange(start + f * (end - start))
                        }
                        emit(down.position.x)
                        down.consume()
                        drag(down.id) { change ->
                            emit(change.position.x)
                            change.consume()
                        }
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val cy = size.height / 2f
                val trackH = 2.dp.toPx()
                val radius = trackH / 2f
                drawRoundRect(
                    color = colors.border,
                    topLeft = Offset(0f, cy - trackH / 2f),
                    size = Size(size.width, trackH),
                    cornerRadius = CornerRadius(radius, radius),
                )
                val x = fraction * size.width
                if (x > 0f) {
                    drawRoundRect(
                        color = colors.secondary,
                        topLeft = Offset(0f, cy - trackH / 2f),
                        size = Size(x, trackH),
                        cornerRadius = CornerRadius(radius, radius),
                    )
                }
                val thumbRadius = 7.dp.toPx()
                val thumbX = x.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
                drawCircle(color = colors.text, radius = thumbRadius, center = Offset(thumbX, cy))
            }
        }
    }
}

@Composable
fun OnevDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String? = null,
    confirmEnabled: Boolean = true,
) {
    val colors = OnevDesign.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = true),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp)) {
                SectionLabel(stringResource(R.string.dialog_brand))
                Spacer(Modifier.height(10.dp))
                Text(title, style = OnevType.title, color = colors.text)
                Spacer(Modifier.height(8.dp))
                Text(message, style = OnevType.body, color = colors.secondary)
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    QuietButton(dismissLabel ?: stringResource(R.string.action_cancel), onDismiss)
                    Spacer(Modifier.width(8.dp))
                    OnevButton(
                        text = confirmLabel,
                        onClick = onConfirm,
                        enabled = confirmEnabled,
                        fillWidth = false,
                    )
                }
            }
        }
    }
}

/** Loads the app icon lazily from the in-memory cache with an initial fallback. */
@Composable
fun AppIcon(packageName: String, label: String, size: Dp = 32.dp) {
    val colors = OnevDesign.colors
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf(AppIcons.peek(packageName)) }
    LaunchedEffect(packageName) {
        if (bitmap == null) bitmap = AppIcons.load(context, packageName)
    }
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(colors.elevated)
            .border(1.dp, colors.border.copy(alpha = 0.6f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = label.trim().take(1).uppercase().ifEmpty { "?" },
                style = OnevType.heading,
                color = colors.secondary,
            )
        }
    }
}

/**
 * One application entry. Used in the drawer, floating panels, installed list,
 * favorites and recents. Optional trailing slots depend on the surface.
 */
@Composable
fun AppRow(
    packageName: String,
    label: String,
    showLabel: Boolean,
    pinned: Boolean,
    onLaunch: () -> Unit,
    onTogglePin: (() -> Unit)?,
    modifier: Modifier = Modifier,
    reorderMode: Boolean = false,
    canMoveUp: Boolean = true,
    canMoveDown: Boolean = true,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    iconSize: Dp = 32.dp,
    rowClickEnabled: Boolean = true,
) {
    val colors = OnevDesign.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = rowClickEnabled, onClick = onLaunch)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(packageName = packageName, label = label, size = iconSize)
        if (showLabel) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = label,
                style = OnevType.body,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (reorderMode) {
            IconAction(
                icon = Icons.Filled.KeyboardArrowUp,
                contentDescription = stringResource(R.string.cd_move_up, label),
                onClick = { onMoveUp?.invoke() },
                enabled = canMoveUp,
                tint = colors.secondary,
            )
            IconAction(
                icon = Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(R.string.cd_move_down, label),
                onClick = { onMoveDown?.invoke() },
                enabled = canMoveDown,
                tint = colors.secondary,
            )
        }
        if (onTogglePin != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onTogglePin),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = if (pinned) {
                        stringResource(R.string.cd_unpin, label)
                    } else {
                        stringResource(R.string.cd_pin, label)
                    },
                    tint = if (pinned) colors.text else colors.muted.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** Label on the left, monospace value on the right. */
@Composable
fun InfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = OnevDesign.colors
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = OnevType.body,
            color = colors.secondary,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Text(
            text = value,
            style = OnevType.monoValue,
            color = colors.text,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

/** Small inline status strip for errors and launch feedback. */
@Composable
fun NoticeStrip(text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val colors = OnevDesign.colors
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.elevated)
            .border(1.dp, colors.border, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = OnevType.small, color = colors.secondary, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            QuietButton(text = actionLabel, onClick = onAction, color = colors.text)
        }
    }
}
