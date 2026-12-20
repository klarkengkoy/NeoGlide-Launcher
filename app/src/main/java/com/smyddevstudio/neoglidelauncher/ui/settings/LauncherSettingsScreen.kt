package com.smyddevstudio.neoglidelauncher.ui.settings

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smyddevstudio.neoglidelauncher.data.billing.BillingManager
import com.smyddevstudio.neoglidelauncher.data.repository.SearchProvider
import com.smyddevstudio.neoglidelauncher.ui.settings.categories.ManageCategoriesDialog
import com.smyddevstudio.neoglidelauncher.ui.utils.system.rememberHapticFeedback

/**
 * Full-screen minimalist Launcher Settings screen replacing the old bottom sheet.
 * Keeps only settings relevant to NeoGlide v2 (no legacy drawer-rail or anchor clutter).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LauncherSettingsScreen(
    onDismiss: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val preferences by viewModel.userPreferences.collectAsStateWithLifecycle()
    val isPremium = preferences.isPremium
    val isNotifEnabled by viewModel.isNotificationServiceEnabled.collectAsStateWithLifecycle()
    val isAuthForHidden by viewModel.isUserAuthenticatedForHiddenApps.collectAsStateWithLifecycle()
    val isDefaultLauncher by viewModel.isDefaultLauncher.collectAsStateWithLifecycle()
    val restoreStatus by viewModel.restoreStatus.collectAsStateWithLifecycle()
    val productDetails by viewModel.productDetails.collectAsStateWithLifecycle()
    val hapticFeedback = rememberHapticFeedback(preferences)

    var activeDialog by remember { mutableStateOf<String?>(null) }
    var restoreError by remember { mutableStateOf<String?>(null) }
    var confirmResetHome by remember { mutableStateOf(false) }
    var confirmResetIcons by remember { mutableStateOf(false) }

    BackHandler(onBack = {
        when {
            confirmResetHome -> confirmResetHome = false
            confirmResetIcons -> confirmResetIcons = false
            restoreError != null -> restoreError = null
            activeDialog != null -> activeDialog = null
            else -> onDismiss()
        }
    })

    LaunchedEffect(restoreStatus) {
        when (restoreStatus) {
            is BillingManager.RestoreStatus.Success -> {
                Toast.makeText(context, "Premium features restored successfully!", Toast.LENGTH_LONG).show()
                viewModel.resetRestoreStatus()
                activeDialog = null
            }
            is BillingManager.RestoreStatus.NoPurchase -> {
                restoreError = "No premium purchase found for the active Google Play account."
                viewModel.resetRestoreStatus()
            }
            is BillingManager.RestoreStatus.NoNetwork -> {
                restoreError = "An internet connection is required to verify purchases with Google Play."
                viewModel.resetRestoreStatus()
            }
            is BillingManager.RestoreStatus.Error -> {
                restoreError = (restoreStatus as BillingManager.RestoreStatus.Error).message
                viewModel.resetRestoreStatus()
            }
            else -> {}
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.checkNotificationPermission()
                viewModel.checkDefaultLauncher()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.checkNotificationPermission()
        viewModel.checkDefaultLauncher()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.setUserAuthenticatedForHiddenApps(false) }
    }

    val openHiddenVault = {
        val fragmentActivity = context as? FragmentActivity
        when {
            !isPremium -> activeDialog = "premium"
            isAuthForHidden -> activeDialog = "hidden_apps"
            fragmentActivity != null -> {
                BiometricHelper.showBiometricPrompt(
                    activity = fragmentActivity,
                    onSuccess = {
                        viewModel.setUserAuthenticatedForHiddenApps(true)
                        activeDialog = "hidden_apps"
                    },
                    onNoSecurityEnrolled = { activeDialog = "security_warning" }
                )
            }
            else -> activeDialog = "hidden_apps"
        }
    }

    // Active dialogs (reusing existing battle-tested dialogs)
    when (activeDialog) {
        "security_warning" -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Unprotected Vault") },
            text = { Text("Your device has no lock set. Anyone can access hidden apps. Continue without a lock?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setUserAuthenticatedForHiddenApps(true)
                    activeDialog = "hidden_apps"
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                    } catch (_: Exception) {
                    }
                    activeDialog = null
                }) { Text("Set up Lock") }
            }
        )
        "grid" -> GridSettingsDialog(
            currentSize = preferences.gridSize,
            onDismiss = { activeDialog = null },
            onSelect = { viewModel.setGridSize(it) }
        )
        "search" -> SearchSettingsDialog(
            currentProvider = preferences.searchProvider,
            isPremium = isPremium,
            onDismiss = { activeDialog = null },
            onSelect = { provider ->
                if (!isPremium && (provider == SearchProvider.DUCKDUCKGO || provider == SearchProvider.BRAVE || provider == SearchProvider.ECOSIA)) {
                    activeDialog = "premium"
                } else {
                    viewModel.setSearchProvider(provider)
                }
            }
        )
        "notif_settings" -> NotificationSettingsDialog(
            isNotifEnabled = isNotifEnabled,
            homeStyle = preferences.homeBadgeStyle,
            onDismiss = { activeDialog = null },
            onSelectHomeStyle = { viewModel.setHomeBadgeStyle(it) }
        )
        "hidden_apps" -> HiddenAppsDialog(
            onDismiss = { activeDialog = null },
            viewModel = viewModel
        )
        "manage_categories" -> {
            ManageCategoriesDialog(
                onDismiss = { activeDialog = null },
                settingsViewModel = viewModel,
                onRemove = { category -> viewModel.removeCategory(category) },
                onReorder = { order -> viewModel.updateCategoryOrder(order) },
                onUpdate = { category, newLabel, icon -> viewModel.updateCategory(category, newLabel, icon) }
            )
        }
        "premium" -> PremiumFeaturesDialog(
            isPremium = isPremium,
            productDetailsMap = productDetails,
            restoreStatus = restoreStatus,
            onDismiss = { activeDialog = null },
            onRestore = { viewModel.restorePurchases() },
            onUpgrade = { productId -> activity?.let { viewModel.buyPremium(it, productId) } }
        )
        "trouble" -> AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text("Troubleshooting") },
            text = {
                Column {
                    Text(
                        "Refresh icons or reset your NeoGlide layout if something looks out of sync.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SettingsActionRow(title = "Refresh App Icons & Colors", onClick = {
                        activeDialog = null
                        confirmResetIcons = true
                    })
                    SettingsActionRow(title = "Reset Home & Widgets", isDestructive = true, onClick = {
                        activeDialog = null
                        confirmResetHome = true
                    })
                    SettingsActionRow(title = "Open App Info", onClick = {
                        activeDialog = null
                        viewModel.openAppInfo()
                    })
                }
            },
            confirmButton = {
                TextButton(onClick = { activeDialog = null }) { Text("Close") }
            }
        )
        "about" -> AboutDialog(onDismiss = { activeDialog = null })
    }

    if (restoreError != null) {
        AlertDialog(
            onDismissRequest = { restoreError = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Restoration Failed")
                }
            },
            text = { Text(restoreError!!) },
            confirmButton = {
                TextButton(onClick = { restoreError = null }) { Text("OK", fontWeight = FontWeight.Bold) }
            }
        )
    }

    if (confirmResetHome) {
        AlertDialog(
            onDismissRequest = { confirmResetHome = false },
            title = { Text("Reset Home & Widgets?") },
            text = { Text("This clears placed widgets and restores the 5 default favorites (Browser, Messaging, Calls, AI, Camera).") },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetHome = false
                    viewModel.resetHomeScreen()
                    Toast.makeText(context, "Home reset to defaults", Toast.LENGTH_SHORT).show()
                }) { Text("Reset", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetHome = false }) { Text("Cancel") }
            }
        )
    }

    if (confirmResetIcons) {
        AlertDialog(
            onDismissRequest = { confirmResetIcons = false },
            title = { Text("Refresh App Icons?") },
            text = { Text("Reloads app labels, icons, and dominant colors from installed apps.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetIcons = false
                    viewModel.refreshAppIcons()
                    Toast.makeText(context, "Refreshing apps…", Toast.LENGTH_SHORT).show()
                }) { Text("Refresh") }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetIcons = false }) { Text("Cancel") }
            }
        )
    }

    val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Light) },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            if (!isDefaultLauncher) {
                item {
                    Surface(
                        onClick = { viewModel.openDefaultLauncherSettings() },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Home, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Set as Default Launcher", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Use NeoGlide every time you press Home", style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            item { SectionLabel("HOME & ORGANIZATION") }
            item {
                MinimalSettingRow(
                    icon = Icons.Default.Category,
                    title = "Manage Categories",
                    subtitle = "Customize categories shown on the edge slider",
                    onClick = {
                        if (!preferences.lockLayout) activeDialog = "manage_categories"
                        else Toast.makeText(context, "Layout is locked", Toast.LENGTH_SHORT).show()
                    }
                )
                MinimalToggleRow(
                    icon = Icons.Default.Lock,
                    title = "Lock Layout",
                    checked = preferences.lockLayout,
                    onCheckedChange = { viewModel.setLockLayout(it) }
                )
                MinimalToggleRow(
                    icon = Icons.Default.Vibration,
                    title = "Haptic Feedback",
                    checked = preferences.hapticsEnabled,
                    onCheckedChange = {
                        hapticFeedback(com.smyddevstudio.neoglidelauncher.ui.utils.system.HapticEngine.HapticType.TOGGLE)
                        viewModel.setHapticsEnabled(it)
                    }
                )
                MinimalSettingRow(
                    icon = Icons.Default.Palette,
                    title = "Wallpaper & Style",
                    onClick = { viewModel.openAppearanceSettings() }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = dividerColor)
            }

            item { SectionLabel("WIDGETS") }
            item {
                MinimalSettingRow(
                    icon = Icons.Default.GridView,
                    title = "Widget Grid Size",
                    value = preferences.gridSize.name.lowercase().replaceFirstChar { it.uppercase() },
                    onClick = { activeDialog = "grid" }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = dividerColor)
            }

            item { SectionLabel("PRIVACY & NOTIFICATIONS") }
            item {
                MinimalSettingRow(
                    icon = Icons.Default.VisibilityOff,
                    title = "Hidden Apps Vault",
                    subtitle = if (isPremium) "Protected with biometrics or PIN" else "NeoGlide Premium",
                    onClick = openHiddenVault
                )
                MinimalSettingRow(
                    icon = Icons.Default.Notifications,
                    title = "Notification Badges & Previews",
                    subtitle = if (isNotifEnabled) "Notification access enabled" else "Tap to enable access",
                    onClick = { activeDialog = "notif_settings" }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = dividerColor)
            }

            item { SectionLabel("SEARCH") }
            item {
                MinimalSettingRow(
                    icon = Icons.Default.Search,
                    title = "Search Provider",
                    value = preferences.searchProvider.displayName,
                    onClick = { activeDialog = "search" }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = dividerColor)
            }

            if (!isPremium) {
                item { SectionLabel("UPGRADE") }
                item {
                    MinimalSettingRow(
                        icon = Icons.Default.WorkspacePremium,
                        title = "NeoGlide Premium",
                        subtitle = "Hidden Vault, privacy search engines & more",
                        onClick = { activeDialog = "premium" }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = dividerColor)
                }
            }

            item { SectionLabel("SYSTEM") }
            item {
                MinimalSettingRow(
                    icon = Icons.Default.Build,
                    title = "Troubleshooting",
                    onClick = { activeDialog = "trouble" }
                )
                MinimalSettingRow(
                    icon = Icons.Default.Info,
                    title = "About NeoGlide",
                    value = "v${viewModel.getAppVersion()}",
                    onClick = { activeDialog = "about" }
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun MinimalSettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (value != null) {
            Text(text = value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MinimalToggleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.scale(0.85f)
        )
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
