package com.smyddevstudio.neoglidelauncher.ui.components

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.AddHome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WorkspacePremium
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import coil.compose.AsyncImage
import com.smyddevstudio.neoglidelauncher.domain.model.AppShortcut
import com.smyddevstudio.neoglidelauncher.ui.theme.NeoGlideLauncherTheme

@Composable
fun AppContextMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    packageName: String,
    label: String,
    shortcuts: List<AppShortcut> = emptyList(),
    isHidden: Boolean = false,
    isPremium: Boolean = false,
    isRightAligned: Boolean = false,
    isBottomAligned: Boolean = false,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    onShortcutClick: (AppShortcut) -> Unit = {},
    onHideToggle: () -> Unit = {},
    onAddToHome: (() -> Unit)? = null,
    addToHomeLabel: String = "Add to Home",
    onRemove: (() -> Unit)? = null,
    removeLabel: String = "Remove",
    onShowPaywall: () -> Unit = {}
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
            AppContextMenuContent(
                packageName = packageName,
                label = label,
                shortcuts = shortcuts,
                isHidden = isHidden,
                isPremium = isPremium,
                isRightAligned = isRightAligned,
                onDismissRequest = onDismissRequest,
                onShortcutClick = onShortcutClick,
                onHideToggle = onHideToggle,
                onAddToHome = onAddToHome,
                addToHomeLabel = addToHomeLabel,
                onRemove = onRemove,
                removeLabel = removeLabel,
                onShowPaywall = onShowPaywall
            )
        }
    }
}

@Composable
fun AppContextMenuContent(
    packageName: String,
    label: String,
    shortcuts: List<AppShortcut>,
    isHidden: Boolean,
    isPremium: Boolean,
    isRightAligned: Boolean,
    onDismissRequest: () -> Unit,
    onShortcutClick: (AppShortcut) -> Unit,
    onHideToggle: () -> Unit,
    onAddToHome: (() -> Unit)?,
    addToHomeLabel: String = "Add to Home",
    onRemove: (() -> Unit)?,
    removeLabel: String = "Remove",
    onShowPaywall: () -> Unit
) {
    val context = LocalContext.current
    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)

    // Single unified minimalist card with subtle internal hairline dividers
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
            // Header: App name & Info
            MinimalMenuRow(
                text = label,
                vectorIcon = Icons.Default.Info,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                textWeight = FontWeight.SemiBold,
                isRightAligned = isRightAligned,
                onClick = {
                    onDismissRequest()
                    try {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", packageName, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                    }
                }
            )

            // Shortcuts
            if (shortcuts.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 0.5.dp,
                    color = dividerColor
                )
                shortcuts.forEach { shortcut ->
                    MinimalMenuRow(
                        text = shortcut.label,
                        iconModel = shortcut.icon,
                        fallbackIcon = Icons.Default.Link,
                        isRightAligned = isRightAligned,
                        onClick = {
                            onDismissRequest()
                            onShortcutClick(shortcut)
                        }
                    )
                }
            }

            // Actions (Add to Favorites / Hide)
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )
            if (onAddToHome != null) {
                MinimalMenuRow(
                    text = addToHomeLabel,
                    vectorIcon = Icons.Default.AddHome,
                    isRightAligned = isRightAligned,
                    onClick = {
                        onDismissRequest()
                        onAddToHome()
                    }
                )
            }
            MinimalMenuRow(
                text = if (isHidden) "Show App" else "Hide App",
                vectorIcon = Icons.Default.VisibilityOff,
                trailingBadgeIcon = if (!isPremium) Icons.Default.WorkspacePremium else null,
                isRightAligned = isRightAligned,
                onClick = {
                    if (isPremium) {
                        onHideToggle()
                        onDismissRequest()
                    } else {
                        onShowPaywall()
                    }
                }
            )

            // Remove / Uninstall (muted error text inside the same clean surface)
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = dividerColor
            )
            val isDestructive = onRemove == null
            val bottomColor = if (isDestructive) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            MinimalMenuRow(
                text = if (onRemove != null) removeLabel else "Uninstall",
                vectorIcon = if (onRemove != null) Icons.Default.Close else Icons.Default.Delete,
                iconTint = bottomColor,
                textColor = bottomColor,
                isRightAligned = isRightAligned,
                onClick = {
                    onDismissRequest()
                    if (onRemove != null) {
                        onRemove()
                    } else {
                        try {
                            val packageUri = Uri.fromParts("package", packageName, null)
                            val intent = Intent(Intent.ACTION_DELETE, packageUri).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        } catch (_: Exception) {
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun MinimalMenuRow(
    text: String,
    vectorIcon: ImageVector? = null,
    iconModel: Any? = null,
    fallbackIcon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    textWeight: FontWeight = FontWeight.Normal,
    trailingBadgeIcon: ImageVector? = null,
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
            MenuLeadingIcon(vectorIcon, iconModel, fallbackIcon, iconTint)
            Spacer(modifier = Modifier.width(12.dp))
        }

        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = textWeight,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (trailingBadgeIcon != null) Modifier.weight(1f, fill = false) else Modifier
        )

        if (trailingBadgeIcon != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = trailingBadgeIcon,
                contentDescription = "Premium",
                modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.tertiary
            )
        }

        if (isRightAligned) {
            Spacer(modifier = Modifier.width(12.dp))
            MenuLeadingIcon(vectorIcon, iconModel, fallbackIcon, iconTint)
        }
    }
}

@Composable
private fun MenuLeadingIcon(
    vectorIcon: ImageVector?,
    iconModel: Any?,
    fallbackIcon: ImageVector?,
    tint: Color
) {
    when {
        vectorIcon != null -> Icon(
            imageVector = vectorIcon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = tint
        )
        iconModel != null -> AsyncImage(
            model = iconModel,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        fallbackIcon != null -> Icon(
            imageVector = fallbackIcon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = tint
        )
    }
}

@Preview(name = "Light Mode", showBackground = true)
@Preview(name = "Dark Mode", uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun AppContextMenuPreview() {
    NeoGlideLauncherTheme {
        Surface {
            Box(modifier = Modifier.padding(16.dp)) {
                AppContextMenuContent(
                    packageName = "com.example.app",
                    label = "Example App",
                    shortcuts = listOf(
                        AppShortcut("1", "New Chat", "com.example.app"),
                        AppShortcut("2", "Contacts", "com.example.app")
                    ),
                    isHidden = false,
                    isPremium = false,
                    isRightAligned = false,
                    onDismissRequest = {},
                    onShortcutClick = {},
                    onHideToggle = {},
                    onAddToHome = {},
                    onRemove = null,
                    onShowPaywall = {}
                )
            }
        }
    }
}
