package com.smyddevstudio.neoglidelauncher.ui.home.components

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Widgets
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

@Composable
fun HomeContextMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    isRightAligned: Boolean = false,
    isBottomAligned: Boolean = false,
    onOpenWidgets: () -> Unit,
    onAddApp: (() -> Unit)? = null,
    addAppLabel: String = "Add Application",
    onOpenLauncherSettings: () -> Unit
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
            properties = PopupProperties(focusable = true)
        ) {
            HomeContextMenuContent(
                isRightAligned = isRightAligned,
                onDismissRequest = onDismissRequest,
                onOpenWidgets = onOpenWidgets,
                onAddApp = onAddApp,
                addAppLabel = addAppLabel,
                onOpenLauncherSettings = onOpenLauncherSettings
            )
        }
    }
}

@Composable
fun HomeContextMenuContent(
    isRightAligned: Boolean,
    onDismissRequest: () -> Unit,
    onOpenWidgets: () -> Unit,
    onAddApp: (() -> Unit)? = null,
    addAppLabel: String = "Add Application",
    onOpenLauncherSettings: () -> Unit
) {
    val context = LocalContext.current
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
            if (onAddApp != null) {
                HomeMenuItem(
                    text = addAppLabel,
                    icon = Icons.Default.Add,
                    isRightAligned = isRightAligned,
                    onClick = {
                        onDismissRequest()
                        onAddApp()
                    }
                )
            }
            HomeMenuItem(
                text = "Add Widgets",
                icon = Icons.Default.Widgets,
                isRightAligned = isRightAligned,
                onClick = {
                    onDismissRequest()
                    onOpenWidgets()
                }
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )

            HomeMenuItem(
                text = "Wallpapers",
                icon = Icons.Default.Palette,
                isRightAligned = isRightAligned,
                onClick = {
                    onDismissRequest()
                    try {
                        val intent = Intent(Intent.ACTION_SET_WALLPAPER)
                        context.startActivity(Intent.createChooser(intent, "Select Wallpaper"))
                    } catch (_: Exception) {
                        val intent = Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_LAUNCHER)
                            component = ComponentName("com.android.settings", "com.android.settings.Settings\$WallpaperSettingsActivity")
                        }
                        try {
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            context.startActivity(Intent(Settings.ACTION_SETTINGS))
                        }
                    }
                }
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )

            HomeMenuItem(
                text = "Launcher Settings",
                icon = Icons.Default.Tune,
                isRightAligned = isRightAligned,
                onClick = {
                    onDismissRequest()
                    onOpenLauncherSettings()
                }
            )
            HomeMenuItem(
                text = "System Settings",
                icon = Icons.Default.Settings,
                isRightAligned = isRightAligned,
                onClick = {
                    onDismissRequest()
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            )
        }
    }
}

@Composable
private fun HomeMenuItem(
    text: String,
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = tint
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (isRightAligned) {
            Spacer(modifier = Modifier.width(12.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = tint
            )
        }
    }
}
