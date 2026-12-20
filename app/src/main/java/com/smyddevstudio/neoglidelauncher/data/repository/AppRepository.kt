package com.smyddevstudio.neoglidelauncher.data.repository

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import com.smyddevstudio.neoglidelauncher.data.local.dao.AppDao
import com.smyddevstudio.neoglidelauncher.data.local.dao.FolderDao
import com.smyddevstudio.neoglidelauncher.data.local.entity.AppEntity
import com.smyddevstudio.neoglidelauncher.di.ApplicationScope
import com.smyddevstudio.neoglidelauncher.domain.classifier.AppCategoryClassifier
import com.smyddevstudio.neoglidelauncher.domain.classifier.CategoryFallbackResolver
import com.smyddevstudio.neoglidelauncher.domain.model.AppCategory
import com.smyddevstudio.neoglidelauncher.domain.model.AppModel
import com.smyddevstudio.neoglidelauncher.domain.model.AppShortcut
import com.smyddevstudio.neoglidelauncher.ui.utils.icons.IconLoader
import com.smyddevstudio.neoglidelauncher.ui.utils.PaletteUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import android.os.UserHandle
import android.os.Handler
import android.os.Looper

@Singleton
class AppRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val appDao: AppDao,
    private val folderDao: FolderDao,
    private val homeRepository: HomeRepository,
    private val categoryRepository: CategoryRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    @ApplicationScope private val applicationScope: CoroutineScope,
) {
    private val packageManager: PackageManager = context.packageManager
    private val launcherApps: LauncherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

    private val launcherAppsCallback = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) {
            applicationScope.launch { updatePackage(packageName) }
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            applicationScope.launch { updatePackage(packageName) }
        }

        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            applicationScope.launch { removePackage(packageName) }
        }

        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            packageNames.forEach { applicationScope.launch { updatePackage(it) } }
        }

        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            if (!replacing) {
                packageNames.forEach { applicationScope.launch { removePackage(it) } }
            }
        }
    }

    init {
        launcherApps.registerCallback(launcherAppsCallback, Handler(Looper.getMainLooper()))
    }

    private var warmUpJob: Job? = null

    private val _isDatabaseReady = MutableStateFlow(value = false)
    val isDatabaseReady: StateFlow<Boolean> = _isDatabaseReady.asStateFlow()

    fun warmUpIcons(iconLoader: IconLoader, scope: CoroutineScope) {
        warmUpJob?.cancel()
        warmUpJob = scope.launch(Dispatchers.Default) {
            // Wait for the first database refresh to complete if it hasn't already
            if (!_isDatabaseReady.value) {
                _isDatabaseReady.first { it }
            }

            val apps = appDao.getAllAppsList()

            if (apps.isEmpty()) {
                return@launch
            }

            // Priority 1: First 12 apps (likely what's visible on screen)
            apps.take(12).forEach { app ->
                if (!isActive) {
                    return@launch
                }
                iconLoader.loadIcon(app.packageName, useMonochrome = false)
                delay(20.milliseconds)
            }
            yield()

            // Priority 2: Next 36 apps (immediate glide range)
            val priority2Apps = apps.asSequence().drop(12).take(36).toList()
            priority2Apps.chunked(4).forEach { chunk ->
                if (!isActive) {
                    return@launch
                }
                chunk.forEach { app ->
                    launch {
                        iconLoader.loadIcon(app.packageName, useMonochrome = false)
                    }
                }
                delay(150.milliseconds)
            }

            // Critical warm-up (what user sees immediately) is done
            yield()

            // Priority 3: The rest (deeper storage)
            if (apps.size > 48) {
                apps.asSequence().drop(48).chunked(10).forEach { chunk ->
                    if (!isActive) {
                        return@launch
                    }
                    chunk.forEach { app ->
                        launch {
                            iconLoader.loadIcon(app.packageName, useMonochrome = false)
                        }
                    }
                    delay(400.milliseconds)
                }
            }
        }
    }

    fun stopWarmUp() {
        warmUpJob?.cancel()
        warmUpJob = null
    }

    val allApps: Flow<List<AppModel>> = appDao.getAllApps().map { entities ->
        entities.map { entity ->
            entity.toDomainModel()
        }
    }

    suspend fun refreshApps(
        forceRecategorize: Boolean = false,
        forceRecalculateColors: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        val userHandle = android.os.Process.myUserHandle()
        val activityList = launcherApps.getActivityList(null, userHandle)

        val myPackageName = context.packageName
        val existingApps = appDao.getAllAppsList().associateBy { it.packageName }

        val prefsFlow = userPreferencesRepository.userPreferencesFlow.first()
        val classifier = AppCategoryClassifier(prefsFlow.orderedCategories.toSet())

        val appEntities = activityList
            .asSequence()
            .filter { it.applicationInfo.packageName != myPackageName }
            .map { info ->
                val packageName = info.applicationInfo.packageName
                val existing = existingApps[packageName]
                createAppEntity(
                    app = info.applicationInfo,
                    classifier = classifier,
                    existingLastUsedTime = existing?.lastUsedTime ?: 0L,
                    existingCategory = if (forceRecategorize) null else existing?.category,
                    existingHue = if (forceRecalculateColors) null else existing?.dominantHue,
                    existingUserCategorized = if (forceRecategorize) false else (existing?.isUserCategorized ?: false),
                    existingScoresStr = if (forceRecategorize) null else existing?.topCategoryScores,
                    existingFavorite = existing?.isFavorite ?: false
                )
            }
            .distinctBy { it.packageName }
            .toList()

        // Use a more surgical approach: delete only what's gone, insert the rest
        val newPackageNames = appEntities.asSequence().map { it.packageName }.toSet()
        existingApps.keys.forEach { pkg ->
            if (pkg !in newPackageNames) {
                appDao.deleteAppByPackageName(pkg)
                homeRepository.cleanupPackage(pkg)
            }
        }
        appDao.insertApps(appEntities)
        _isDatabaseReady.value = true
    }

    suspend fun updatePackage(packageName: String) = withContext(Dispatchers.IO) {
        if (packageName == context.packageName) return@withContext
        try {
            val userHandle = android.os.Process.myUserHandle()
            val activities = launcherApps.getActivityList(packageName, userHandle)

            if (activities.isNotEmpty()) {
                val info = activities[0]
                val existing = appDao.getAppByPackageName(packageName)
                val prefsFlow = userPreferencesRepository.userPreferencesFlow.first()
                val classifier = AppCategoryClassifier(prefsFlow.orderedCategories.toSet())
                appDao.insertApp(
                    createAppEntity(
                        app = info.applicationInfo,
                        classifier = classifier,
                        existingLastUsedTime = existing?.lastUsedTime ?: 0L,
                        existingCategory = existing?.category,
                        existingHue = existing?.dominantHue,
                        existingUserCategorized = existing?.isUserCategorized ?: false,
                        existingScoresStr = existing?.topCategoryScores,
                        existingFavorite = existing?.isFavorite ?: false
                    )
                )
            } else {
                appDao.deleteAppByPackageName(packageName)
                homeRepository.cleanupPackage(packageName)
            }
        } catch (_: Exception) {
            appDao.deleteAppByPackageName(packageName)
            homeRepository.cleanupPackage(packageName)
        }
    }

    suspend fun removePackage(packageName: String) = withContext(Dispatchers.IO) {
        appDao.deleteAppByPackageName(packageName)
        homeRepository.cleanupPackage(packageName)
    }

    suspend fun updateAppCategory(packageName: String, category: AppCategory) = withContext(Dispatchers.IO) {
        appDao.updateAppCategory(packageName, category.name, isUserCategorized = true)
    }

    suspend fun updateAllAppsInCategory(oldCategory: String, newCategory: String) = withContext(Dispatchers.IO) {
        appDao.updateAllAppsInCategory(oldCategory, newCategory)
    }

    suspend fun markAppAsInFolder(packageName: String) = withContext(Dispatchers.IO) {
        appDao.markAppAsInFolder(packageName)
    }

    suspend fun setFavorite(packageName: String, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        appDao.updateFavorite(packageName, isFavorite)
    }

    suspend fun clearAllFavorites() = withContext(Dispatchers.IO) {
        appDao.clearAllFavorites()
    }

    private fun createAppEntity(
        app: ApplicationInfo,
        classifier: AppCategoryClassifier,
        existingLastUsedTime: Long = 0L,
        existingCategory: String? = null,
        existingHue: Float? = null,
        existingUserCategorized: Boolean = false,
        existingScoresStr: String? = null,
        existingFavorite: Boolean = false
    ): AppEntity {
        val installTime = try {
            packageManager.getPackageInfo(app.packageName, 0).firstInstallTime
        } catch (_: Exception) {
            System.currentTimeMillis()
        }

        val hue = existingHue ?: try {
            val icon = packageManager.getApplicationIcon(app)
            PaletteUtils.extractDominantHue(icon)
        } catch (_: Exception) {
            0f
        }

        val label = packageManager.getApplicationLabel(app).toString()
        val appInfoCategory = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) app.category else -1
        val permissions = try {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
            }
            packageInfo.requestedPermissions?.toList() ?: emptyList()
        } catch (_: Exception) { emptyList() }

        val (classificationWinner, scoresMap) = classifier.classifyWithScores(app.packageName, label, appInfoCategory, permissions)
        val finalCategory = existingCategory ?: classificationWinner.name
        val scoresSerialized = existingScoresStr ?: CategoryFallbackResolver.serializeScores(scoresMap)

        return AppEntity(
            packageName = app.packageName,
            label = label,
            category = finalCategory,
            isFavorite = existingFavorite,
            installTime = installTime,
            lastUsedTime = existingLastUsedTime,
            dominantHue = hue,
            isUserCategorized = existingUserCategorized,
            topCategoryScores = scoresSerialized
        )
    }

    fun launchApp(packageName: String, options: android.os.Bundle? = null) {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent, options)
            updateLastUsedTime(packageName)
        }
    }

    private fun updateLastUsedTime(packageName: String) {
        applicationScope.launch(Dispatchers.IO) {
            appDao.updateLastUsedTime(packageName, System.currentTimeMillis())
        }
    }

    suspend fun getShortcuts(packageName: String): List<AppShortcut> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return@withContext emptyList()

        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps

        val query = LauncherApps.ShortcutQuery().apply {
            setPackage(packageName)
            setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
        }

        try {
            val shortcuts = launcherApps.getShortcuts(query, android.os.Process.myUserHandle()) ?: emptyList()
            shortcuts.map { shortcut ->
                val icon = try {
                    launcherApps.getShortcutIconDrawable(shortcut, context.resources.displayMetrics.densityDpi)
                } catch (_: Exception) {
                    null
                }
                AppShortcut(
                    id = shortcut.id,
                    label = shortcut.shortLabel?.toString() ?: shortcut.longLabel?.toString() ?: "",
                    packageName = packageName,
                    icon = icon
                )
            }.take(5)
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun launchShortcut(packageName: String, shortcutId: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        try {
            launcherApps.startShortcut(packageName, shortcutId, null, null, android.os.Process.myUserHandle())
            updateLastUsedTime(packageName)
        } catch (_: Exception) {
            launchApp(packageName)
        }
    }

    suspend fun addDebugApp(packageName: String, label: String) = withContext(Dispatchers.IO) {
        appDao.insertApp(
            AppEntity(
                packageName = packageName,
                label = label,
                category = "DEBUG",
                installTime = System.currentTimeMillis()
            )
        )
    }





    suspend fun getCoreAppsForProvisioning(): List<String> = withContext(Dispatchers.IO) {
        val packages = mutableListOf<String>()

        // 1. Browser
        val browserIntent = Intent(Intent.ACTION_VIEW, "https://www.google.com".toUri())
        findDefaultPackage(browserIntent)?.let { if (it !in packages) packages.add(it) }

        // 2. Messaging
        val messagesIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_APP_MESSAGING) }
        findDefaultPackage(messagesIntent)?.let { if (it !in packages) packages.add(it) }

        // 3. Calls
        val phoneIntent = Intent(Intent.ACTION_DIAL)
        findDefaultPackage(phoneIntent)?.let { if (it !in packages) packages.add(it) }

        // 4. AI Slot Logic
        val googleApp = "com.google.android.googlequicksearchbox"
        val geminiApp = "com.google.android.apps.bard"

        val defaultAssistant = findDefaultPackage(Intent(Intent.ACTION_ASSIST))

        val aiPackage = when {
            defaultAssistant == googleApp -> {
                if (packageManager.getLaunchIntentForPackage(geminiApp) != null) geminiApp else googleApp
            }
            defaultAssistant != null -> defaultAssistant
            else -> {
                if (packageManager.getLaunchIntentForPackage(geminiApp) != null) {
                    geminiApp
                } else if (packageManager.getLaunchIntentForPackage(googleApp) != null) {
                    googleApp
                } else {
                    null
                }
            }
        }

        aiPackage?.let { if (it !in packages) packages.add(it) }

        // 5. Camera
        val cameraIntent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        findDefaultPackage(cameraIntent)?.let { if (it !in packages) packages.add(it) }

        // Final sanity check for core 5 apps if any were missed by intents
        if (packages.size < 5) {
            val coreFallbacks = listOf(
                "com.android.chrome",
                "com.google.android.apps.messaging",
                "com.google.android.dialer",
                "com.google.android.apps.bard",
                "com.google.android.GoogleCamera"
            )
            for (pkg in coreFallbacks) {
                if (packages.size >= 5) break
                if ((pkg !in packages) && (packageManager.getLaunchIntentForPackage(pkg) != null)) {
                    packages.add(pkg)
                }
            }
        }

        packages
    }

    private fun findDefaultPackage(intent: Intent): String? {
        val resolveInfo = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        val pkg = resolveInfo?.activityInfo?.packageName
        return if ((pkg != null) && (pkg != "android") && (packageManager.getLaunchIntentForPackage(pkg) != null)) {
            pkg
        } else {
            val resolved = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolved.firstOrNull { (it.activityInfo.packageName != "android") && (packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) != null) }
                ?.activityInfo?.packageName
        }
    }

    suspend fun isDefaultLauncher(): Boolean = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
        }
        val resolveInfo = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        resolveInfo?.activityInfo?.packageName == context.packageName
    }

    fun openDefaultLauncherSettings() {
        val intent = Intent(Settings.ACTION_HOME_SETTINGS)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallbackIntent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
                fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(fallbackIntent)
            } catch (_: Exception) {
                try {
                    val lastIntent = Intent(Settings.ACTION_SETTINGS)
                    lastIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(lastIntent)
                } catch (_: Exception) {
                    android.widget.Toast.makeText(context, "Could not open settings. Please set as default manually.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }



    private fun AppEntity.toDomainModel(): AppModel {
        return AppModel(
            packageName = packageName,
            label = label,
            category = AppCategory.fromString(category),
            isFavorite = isFavorite,
            lastUsedTime = lastUsedTime,
            installTime = installTime,
            dominantHue = dominantHue ?: 0f,
            isUserCategorized = isUserCategorized,
            topScores = CategoryFallbackResolver.deserializeScores(topCategoryScores)
        )
    }

    suspend fun resetDrawer() = withContext(Dispatchers.IO) {
        folderDao.deleteAppDrawerFolders()
        refreshApps(forceRecategorize = true)
    }

    suspend fun reclassifyAll(): Map<AppCategory, List<String>> = withContext(Dispatchers.IO) {
        val apps = appDao.getAllAppsList()
        val customCategoriesMap = categoryRepository.getCustomCategoriesMap()
        val customCategoryNames = customCategoriesMap.keys.map { it.name }.toSet()
        val prefsFlow = userPreferencesRepository.userPreferencesFlow.first()
        val enabledCategories = prefsFlow.orderedCategories.toSet()
        val classifier = AppCategoryClassifier(enabledCategories)

        val movements = mutableMapOf<AppCategory, MutableList<String>>()
        val categoryCounts = apps.groupingBy { it.category }.eachCount().toMutableMap()

        for (app in apps) {
            val currentCategoryName = app.category

            // Manual/Custom categories never steal and are never stolen from automatically
            if (app.isUserCategorized || currentCategoryName in customCategoryNames) continue

            val packageInfo = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
                } else {
                    packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
                }
            } catch (_: Exception) { null } ?: continue

            val permissions = packageInfo.requestedPermissions?.toList() ?: emptyList<String>()
            val appInfoCategory = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                packageInfo.applicationInfo?.category ?: -1
            } else -1

            val detailed = classifier.classifyDetailed(app.packageName, app.label, appInfoCategory, permissions)

            val targetCategory = detailed.natural
                ?: if ((detailed.heuristic != null) && (detailed.heuristic.name in enabledCategories)) {
                    detailed.heuristic
                } else {
                    AppCategory.OTHER
                }

            if (targetCategory.name != currentCategoryName) {
                val sourceCount = categoryCounts[currentCategoryName] ?: 0

                // Stealing rule: Keep at least 1 app in the source category if it's a heuristic steal.
                // Natural (Manifest) matches always move to their rightful place.
                val isHeuristicSteal = detailed.natural == null && detailed.heuristic != null
                val canSteal = if (isHeuristicSteal) sourceCount > 1 else true

                if (canSteal) {
                    appDao.updateAppCategory(app.packageName, targetCategory.name)
                    movements.getOrPut(targetCategory) { mutableListOf() }.add(app.label)

                    categoryCounts[currentCategoryName] = sourceCount - 1
                    categoryCounts[targetCategory.name] = (categoryCounts[targetCategory.name] ?: 0) + 1
                }
            }
        }
        movements
    }

    suspend fun getRecommendedAppsForCategory(category: AppCategory): List<String> = withContext(Dispatchers.IO) {
        val apps = appDao.getAllAppsList()
        val classifier = AppCategoryClassifier()
        
        apps.filter { app ->
            val packageInfo = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
                } else {
                    packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
                }
            } catch (_: Exception) { null } ?: return@filter false

            val permissions = packageInfo.requestedPermissions?.toList() ?: emptyList<String>()
            val appInfoCategory = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                packageInfo.applicationInfo?.category ?: -1
            } else -1

            classifier.fitsCategory(app.packageName, app.label, appInfoCategory, permissions, category)
        }.map { it.packageName }
    }

    suspend fun moveAppsToCategory(packageNames: List<String>, categoryName: String) = withContext(Dispatchers.IO) {
        packageNames.forEach { pkg ->
            appDao.updateAppCategory(pkg, categoryName, isUserCategorized = true)
        }
    }

    suspend fun reclassifyAppsFromDeletedCategory(categoryName: String) = withContext(Dispatchers.IO) {
        val appsInDeleted = appDao.getAppsByCategoryList(categoryName)
        val prefsFlow = userPreferencesRepository.userPreferencesFlow.first()
        val enabledCategories = prefsFlow.orderedCategories.toSet()
        val classifier = AppCategoryClassifier(enabledCategories)

        for (app in appsInDeleted) {
            val packageInfo = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    packageManager.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
                } else {
                    packageManager.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
                }
            } catch (_: Exception) { null } ?: continue

            val permissions = packageInfo.requestedPermissions?.toList() ?: emptyList<String>()
            val appInfoCategory = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                packageInfo.applicationInfo?.category ?: -1
            } else -1

            val target = classifier.classify(app.packageName, app.label, appInfoCategory, permissions)
            appDao.updateAppCategory(app.packageName, target.name)
        }
    }

    suspend fun dissolveDrawerFolders() = withContext(Dispatchers.IO) {
        val drawerFolders = folderDao.getAppDrawerFoldersWithAppsList()
        drawerFolders.forEach { folderWithApps ->
            homeRepository.dissolveFolder(folderWithApps.folder.id)
        }
    }
}
