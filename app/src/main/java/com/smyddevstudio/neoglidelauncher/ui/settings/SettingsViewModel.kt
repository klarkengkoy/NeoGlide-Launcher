package com.smyddevstudio.neoglidelauncher.ui.settings

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smyddevstudio.neoglidelauncher.data.billing.BillingManager
import com.smyddevstudio.neoglidelauncher.data.repository.AppRepository
import com.smyddevstudio.neoglidelauncher.data.repository.BadgeStyle
import com.smyddevstudio.neoglidelauncher.data.repository.CategoryRepository
import com.smyddevstudio.neoglidelauncher.data.repository.GridSize
import com.smyddevstudio.neoglidelauncher.data.repository.HomeRepository
import com.smyddevstudio.neoglidelauncher.data.repository.SearchProvider
import com.smyddevstudio.neoglidelauncher.data.repository.UserPreferences
import com.smyddevstudio.neoglidelauncher.data.repository.UserPreferencesRepository
import com.smyddevstudio.neoglidelauncher.domain.model.AppCategory
import com.smyddevstudio.neoglidelauncher.domain.model.AppModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val appRepository: AppRepository,
    private val homeRepository: HomeRepository,
    @ApplicationContext private val context: Context,
    private val categoryRepository: CategoryRepository,
    private val billingManager: BillingManager,
) : ViewModel() {

    val productDetails = billingManager.productDetails
    val restoreStatus = billingManager.restoreStatus

    val allApps: StateFlow<List<AppModel>> = appRepository.allApps
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val recentlyUsedApps: StateFlow<List<AppModel>> = allApps
        .map { apps ->
            apps.filter { it.lastUsedTime > 0 }
                .sortedByDescending { it.lastUsedTime }
                .take(10)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val userPreferences: StateFlow<UserPreferences> = preferencesRepository.userPreferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserPreferences()
        )

    val manageableCategories: StateFlow<List<AppCategory>> = combine(
        allApps,
        categoryRepository.allCategories,
        preferencesRepository.userPreferencesFlow
    ) { apps, dbCategories, prefs ->
        val overrideMap = dbCategories.associateBy { it.name }
        val collected = mutableMapOf<String, AppCategory>()

        apps.forEach { app ->
            val cat = app.category
            if (cat.name != AppCategory.FOLDER.name &&
                cat.name != AppCategory.HIDDEN.name &&
                cat.name != AppCategory.OTHER.name
            ) {
                val override = overrideMap[cat.name]
                collected[cat.name] = if (override != null) {
                    cat.copy(
                        label = override.label ?: cat.label,
                        iconName = override.iconName ?: cat.iconName
                    )
                } else {
                    cat
                }
            }
        }

        dbCategories.forEach { entity ->
            if (entity.name != AppCategory.FOLDER.name &&
                entity.name != AppCategory.HIDDEN.name &&
                entity.name != AppCategory.OTHER.name &&
                entity.name !in collected
            ) {
                collected[entity.name] = AppCategory(
                    name = entity.name,
                    isCustom = true,
                    iconName = entity.iconName,
                    label = entity.label
                )
            }
        }

        AppCategory.builtInValues.forEach { builtIn ->
            if (builtIn.name in prefs.orderedCategories &&
                builtIn.name != AppCategory.OTHER.name &&
                builtIn.name !in collected
            ) {
                val override = overrideMap[builtIn.name]
                collected[builtIn.name] = if (override != null) {
                    builtIn.copy(
                        label = override.label ?: builtIn.label,
                        iconName = override.iconName ?: builtIn.iconName
                    )
                } else {
                    builtIn
                }
            }
        }

        val orderMap = prefs.orderedCategories.withIndex().associate { it.value to it.index }
        collected.values.sortedWith(
            compareBy<AppCategory> { orderMap[it.name] ?: Int.MAX_VALUE }
                .thenBy { it.displayName.lowercase() }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _isNotificationServiceEnabled = MutableStateFlow(value = false)
    val isNotificationServiceEnabled = _isNotificationServiceEnabled.asStateFlow()

    private val _isUserAuthenticatedForHiddenApps = MutableStateFlow(false)
    val isUserAuthenticatedForHiddenApps = _isUserAuthenticatedForHiddenApps.asStateFlow()

    private val _isDefaultLauncher = MutableStateFlow(true)
    val isDefaultLauncher = _isDefaultLauncher.asStateFlow()

    fun checkDefaultLauncher() {
        viewModelScope.launch {
            _isDefaultLauncher.value = appRepository.isDefaultLauncher()
        }
    }

    fun setUserAuthenticatedForHiddenApps(authenticated: Boolean) {
        _isUserAuthenticatedForHiddenApps.value = authenticated
    }

    fun checkNotificationPermission() {
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(context)
        _isNotificationServiceEnabled.value = enabledPackages.contains(context.packageName)
    }

    fun setGridSize(size: GridSize) {
        viewModelScope.launch { preferencesRepository.updateGridSize(size) }
    }

    fun setSearchProvider(provider: SearchProvider) {
        viewModelScope.launch { preferencesRepository.updateSearchProvider(provider) }
    }

    fun setHomeBadgeStyle(style: BadgeStyle) {
        viewModelScope.launch { preferencesRepository.updateHomeBadgeStyle(style) }
    }

    fun hideApp(packageName: String) {
        viewModelScope.launch {
            preferencesRepository.hideApp(packageName)
            appRepository.setFavorite(packageName, false)
        }
    }

    fun unhideApp(packageName: String) {
        viewModelScope.launch { preferencesRepository.unhideApp(packageName) }
    }

    fun setLockLayout(lock: Boolean) {
        viewModelScope.launch { preferencesRepository.updateLockLayout(lock) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.updateHapticsEnabled(enabled) }
    }

    fun buyPremium(activity: Activity, productId: String) {
        billingManager.launchBillingFlow(activity, productId)
    }

    fun restorePurchases() {
        billingManager.restorePurchases()
    }

    fun resetRestoreStatus() {
        billingManager.resetRestoreStatus()
    }

    fun addBuiltInCategory(name: String, packageNames: List<String>) {
        viewModelScope.launch {
            preferencesRepository.toggleCategoryEnabled(name)
            appRepository.moveAppsToCategory(packageNames, name)
            Toast.makeText(context, "Category added with ${packageNames.size} apps.", Toast.LENGTH_SHORT).show()
        }
    }

    fun addCustomCategory(name: String, iconName: String?, packageNames: List<String>) {
        viewModelScope.launch {
            categoryRepository.addCategory(name, iconName)
            preferencesRepository.toggleCategoryEnabled(name)
            appRepository.moveAppsToCategory(packageNames, name)
            Toast.makeText(context, "Category added with ${packageNames.size} apps.", Toast.LENGTH_SHORT).show()
        }
    }

    fun removeCategory(category: AppCategory) {
        viewModelScope.launch {
            if (category.isCustom) {
                categoryRepository.removeCategory(category.name)
                preferencesRepository.removeCategoryFromOrder(category.name)
            } else {
                preferencesRepository.toggleCategoryEnabled(category.name)
            }
            appRepository.reclassifyAppsFromDeletedCategory(category.name)
            Toast.makeText(context, "Category removed. Apps redistributed.", Toast.LENGTH_SHORT).show()
        }
    }

    suspend fun getRecommendedApps(category: AppCategory): List<String> {
        return appRepository.getRecommendedAppsForCategory(category)
    }

    fun updateCategory(oldCategory: AppCategory, newLabel: String, newIcon: String?) {
        viewModelScope.launch {
            if (oldCategory.isCustom) {
                if (oldCategory.name != newLabel) {
                    categoryRepository.updateCategory(oldCategory.name, newLabel, newIcon, null)
                    appRepository.updateAllAppsInCategory(oldCategory.name, newLabel)
                    preferencesRepository.updateCategoryNameInOrder(oldCategory.name, newLabel)
                } else {
                    categoryRepository.updateCategory(oldCategory.name, oldCategory.name, newIcon, null)
                }
            } else {
                categoryRepository.upsertCategoryOverride(oldCategory.name, newLabel, newIcon)
            }
            appRepository.refreshApps()
        }
    }

    fun updateCategoryOrder(categories: List<String>) {
        viewModelScope.launch { preferencesRepository.updateCategoryOrder(categories) }
    }

    fun refreshAppIcons() {
        viewModelScope.launch {
            appRepository.refreshApps(forceRecalculateColors = true)
        }
    }

    fun resetHomeScreen() {
        viewModelScope.launch {
            homeRepository.resetHome()
        }
    }

    fun getAppVersion(): String {
        return try {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            packageInfo.versionName ?: "1.1.0"
        } catch (_: Exception) {
            "1.1.0"
        }
    }

    fun getAppBuild(): String {
        return try {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode.toString()
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toString()
            }
        } catch (_: Exception) {
            "1"
        }
    }

    fun openAppInfo() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openAppearanceSettings() {
        try {
            val intent = Intent("android.service.wallpaper.WallpaperService").apply {
                component = ComponentName(
                    "com.google.android.apps.wallpaper",
                    "com.google.android.apps.wallpaper.picker.CategoryPickerActivity"
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Intent.ACTION_SET_WALLPAPER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                try {
                    context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                }
            }
        }
    }

    fun openDefaultLauncherSettings() {
        try {
            context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }
}
