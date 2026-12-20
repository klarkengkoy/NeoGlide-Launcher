package com.smyddevstudio.neoglidelauncher.ui.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import com.smyddevstudio.neoglidelauncher.domain.model.AppShortcut

@Composable
fun WidgetContextMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onRemove: () -> Unit,
    onOpenApp: () -> Unit,
    onAppInfo: () -> Unit,
    label: String,
    shortcuts: List<AppShortcut> = emptyList(),
    onShortcutClick: (AppShortcut) -> Unit = {},
    canReconfigure: Boolean = false,
    onReconfigure: (() -> Unit)? = null,
    canMovePrevPage: Boolean = false,
    onMovePrevPage: (() -> Unit)? = null,
    canMoveNextPage: Boolean = false,
    onMoveNextPage: (() -> Unit)? = null,
    isRightAligned: Boolean = false,
    isBottomAligned: Boolean = false,
    offset: DpOffset = DpOffset(0.dp, 0.dp)
) {
    if (expanded) {
        val density = LocalDensity.current
        val offsetPx = with(density) {
            IntOffset(offset.x.roundToPx(), offset.y.roundToPx())
        }

        Popup(
            offset = offsetPx,
            alignment = when {
                isBottomAligned && isRightAligned -> Alignment.BottomEnd
                isBottomAligned -> Alignment.BottomStart
                isRightAligned -> Alignment.TopEnd
                else -> Alignment.TopStart
            },
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(focusable = false)
        ) {
            WidgetContextMenuContent(
                label = label,
                isRightAligned = isRightAligned,
                shortcuts = shortcuts,
                onShortcutClick = onShortcutClick,
                onDismissRequest = onDismissRequest,
                onRemove = onRemove,
                onOpenApp = onOpenApp,
                onAppInfo = onAppInfo,
                canReconfigure = canReconfigure,
                onReconfigure = onReconfigure,
                canMovePrevPage = canMovePrevPage,
                onMovePrevPage = onMovePrevPage,
                canMoveNextPage = canMoveNextPage,
                onMoveNextPage = onMoveNextPage
            )
        }
    }
}

@Composable
fun WidgetContextMenuContent(
    label: String,
    isRightAligned: Boolean,
    shortcuts: List<AppShortcut>,
    onShortcutClick: (AppShortcut) -> Unit,
    onDismissRequest: () -> Unit,
    onRemove: () -> Unit,
    onOpenApp: () -> Unit,
    onAppInfo: () -> Unit,
    canReconfigure: Boolean = false,
    onReconfigure: (() -> Unit)? = null,
    canMovePrevPage: Boolean = false,
    onMovePrevPage: (() -> Unit)? = null,
    canMoveNextPage: Boolean = false,
    onMoveNextPage: (() -> Unit)? = null
) {
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)

    // Single unified minimalist card with subtle hairline dividers
    Surface(
        modifier = Modifier
            .width(IntrinsicSize.Max)
            .widthIn(max = 260.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.width(IntrinsicSize.Max)) {
            WidgetMenuRow(
                text = label,
                vectorIcon = Icons.Default.Info,
                textWeight = FontWeight.SemiBold,
                isRightAligned = isRightAligned,
                onClick = {
                    onDismissRequest()
                    onAppInfo()
                }
            )

            if (shortcuts.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor
                )
                shortcuts.forEach { shortcut ->
                    WidgetMenuRow(
                        text = shortcut.label,
                        iconModel = shortcut.icon,
                        isRightAligned = isRightAligned,
                        onClick = {
                            onDismissRequest()
                            onShortcutClick(shortcut)
                        }
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )
            WidgetMenuRow(
                text = "Open App",
                vectorIcon = Icons.AutoMirrored.Filled.Launch,
                isRightAligned = isRightAligned,
                onClick = {
                    onDismissRequest()
                    onOpenApp()
                }
            )

            if (canReconfigure && onReconfigure != null) {
                WidgetMenuRow(
                    text = "Configure Widget",
                    vectorIcon = Icons.Default.Tune,
                    isRightAligned = isRightAligned,
                    onClick = {
                        onDismissRequest()
                        onReconfigure()
                    }
                )
            }

            if ((canMovePrevPage && onMovePrevPage != null) || (canMoveNextPage && onMoveNextPage != null)) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor
                )
                if (canMovePrevPage && onMovePrevPage != null) {
                    WidgetMenuRow(
                        text = "Move to Previous Page",
                        vectorIcon = Icons.AutoMirrored.Filled.ArrowBack,
                        isRightAligned = isRightAligned,
                        onClick = {
                            onDismissRequest()
                            onMovePrevPage()
                        }
                    )
                }
                if (canMoveNextPage && onMoveNextPage != null) {
                    WidgetMenuRow(
                        text = "Move to Next Page",
                        vectorIcon = Icons.AutoMirrored.Filled.ArrowForward,
                        isRightAligned = isRightAligned,
                        onClick = {
                            onDismissRequest()
                            onMoveNextPage()
                        }
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )
            WidgetMenuRow(
                text = "Remove",
                vectorIcon = Icons.Default.Close,
                iconTint = MaterialTheme.colorScheme.error,
                textColor = MaterialTheme.colorScheme.error,
                isRightAligned = isRightAligned,
                onClick = {
                    onDismissRequest()
                    onRemove()
                }
            )
        }
    }
}

@Composable
private fun WidgetMenuRow(
    text: String,
    vectorIcon: ImageVector? = null,
    iconModel: Any? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    textWeight: FontWeight = FontWeight.Normal,
    isRightAligned: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (isRightAligned) Arrangement.End else Arrangement.Start
    ) {
        if (!isRightAligned) {
            when {
                vectorIcon != null -> Icon(vectorIcon, null, modifier = Modifier.size(18.dp), tint = iconTint)
                iconModel != null -> AsyncImage(model = iconModel, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = textWeight,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (isRightAligned) {
            Spacer(modifier = Modifier.width(12.dp))
            when {
                vectorIcon != null -> Icon(vectorIcon, null, modifier = Modifier.size(18.dp), tint = iconTint)
                iconModel != null -> AsyncImage(model = iconModel, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}
