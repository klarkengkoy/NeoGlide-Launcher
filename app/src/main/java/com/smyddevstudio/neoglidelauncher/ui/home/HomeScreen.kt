package com.smyddevstudio.neoglidelauncher.ui.home

import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smyddevstudio.neoglidelauncher.data.repository.SearchProvider
import com.smyddevstudio.neoglidelauncher.domain.model.AppCategory
import com.smyddevstudio.neoglidelauncher.domain.model.AppModel
import com.smyddevstudio.neoglidelauncher.domain.model.AppShortcut
import com.smyddevstudio.neoglidelauncher.ui.components.AppContextMenu
import com.smyddevstudio.neoglidelauncher.ui.components.AppPickerDialog
import com.smyddevstudio.neoglidelauncher.ui.home.components.HomeContextMenu
import com.smyddevstudio.neoglidelauncher.ui.home.components.WidgetContextMenu
import com.smyddevstudio.neoglidelauncher.ui.home.components.WidgetPickerDialog
import com.smyddevstudio.neoglidelauncher.ui.home.feed.NewsFeedScreen
import com.smyddevstudio.neoglidelauncher.ui.home.glide.CategorySliderItem
import com.smyddevstudio.neoglidelauncher.ui.home.glide.EdgeSliderMode
import com.smyddevstudio.neoglidelauncher.ui.home.glide.GlideHomePage
import com.smyddevstudio.neoglidelauncher.ui.home.search.UniversalSearchOverlay
import com.smyddevstudio.neoglidelauncher.ui.home.widgets.WidgetPageCanvas
import com.smyddevstudio.neoglidelauncher.ui.layout.LayoutManager
import com.smyddevstudio.neoglidelauncher.ui.settings.LauncherSettingsScreen
import com.smyddevstudio.neoglidelauncher.ui.settings.PremiumFeaturesDialog
import com.smyddevstudio.neoglidelauncher.ui.settings.SettingsViewModel
import com.smyddevstudio.neoglidelauncher.ui.utils.system.HapticEngine
import com.smyddevstudio.neoglidelauncher.ui.utils.system.LocalWallpaperIsLight
import com.smyddevstudio.neoglidelauncher.ui.utils.system.rememberHapticFeedback
import kotlin.math.abs
import kotlinx.coroutines.launch

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    @Suppress("UNUSED_PARAMETER") sharedTransitionScope: SharedTransitionScope,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()

    val preferences by settingsViewModel.userPreferences.collectAsStateWithLifecycle()
    val hapticFeedback = rememberHapticFeedback(preferences)

    val visibleApps by viewModel.visibleApps.collectAsStateWithLifecycle()
    val favoriteApps by viewModel.favoriteApps.collectAsStateWithLifecycle()
    val recentlyUsedApps by viewModel.recentlyUsedApps.collectAsStateWithLifecycle()
    val activeCategories by viewModel.activeCategories.collectAsStateWithLifecycle()
    val activeNotifications by viewModel.activeNotifications.collectAsStateWithLifecycle()
    val notificationPreviews by viewModel.notificationPreviews.collectAsStateWithLifecycle()
    val widgetsByPage by viewModel.widgetsByPage.collectAsStateWithLifecycle()
    val widgetPageCount by viewModel.widgetPageCount.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val webSuggestions by viewModel.webSuggestions.collectAsStateWithLifecycle()
    val refreshTrigger by viewModel.refreshTrigger.collectAsStateWithLifecycle()
    val shouldShowDefaultPrompt by viewModel.shouldShowDefaultPrompt.collectAsStateWithLifecycle()
    val isSplashScreenFinished by viewModel.isSplashScreenFinished.collectAsStateWithLifecycle()
    val appsWithWidgets by viewModel.appsWithWidgets.collectAsStateWithLifecycle()
    val productDetails by settingsViewModel.productDetails.collectAsStateWithLifecycle()
    val restoreStatus by settingsViewModel.restoreStatus.collectAsStateWithLifecycle()

    // RSS Feed state (lazy-loaded only when swiping to Page 0)
    val rssFeeds by viewModel.rssFeeds.collectAsStateWithLifecycle()
    val rssArticles by viewModel.rssArticles.collectAsStateWithLifecycle()
    val isFeedLoading by viewModel.isFeedLoading.collectAsStateWithLifecycle()
    val feedError by viewModel.feedError.collectAsStateWithLifecycle()

    // Cross-Navigation HorizontalPager:
    //   0 = Ad-Free RSS News Feed (Swipe Right from Home)
    //   1 = Glide Home (Center — default)
    //   2..N = Auto-expanding Freeform Widget Pages (Swipe Left from Home)
    val totalPages = 2 + widgetPageCount
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { totalPages })

    // Home slider state
    var sliderMode by remember { mutableStateOf(EdgeSliderMode.ALPHABET) }
    var selectedBucketKey by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<AppCategory?>(null) }
    var overflowCategories by remember { mutableStateOf<List<AppCategory>>(emptyList()) }

    val resetToFavorites: () -> Unit = {
        selectedBucketKey = null
        selectedCategory = null
        overflowCategories = emptyList()
    }

    // Lazy-load RSS on Page 0; always reset Center Home back to Favorites whenever leaving Page 1
    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage == 0) {
            viewModel.loadFeedIfNeeded(force = false)
        }
        if (pagerState.currentPage != 1) {
            resetToFavorites()
        }
    }

    // Overlays & context menus
    var showSearch by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showPaywall by remember { mutableStateOf(false) }
    var showHomeMenu by remember { mutableStateOf(false) }
    var homeMenuIsWidgetPage by remember { mutableStateOf(false) }
    var homeMenuOffset by remember { mutableStateOf(DpOffset.Zero) }
    var homeMenuRightAligned by remember { mutableStateOf(false) }
    var homeMenuBottomAligned by remember { mutableStateOf(false) }
    var showFavoritePicker by remember { mutableStateOf(false) }
    var showWidgetPicker by remember { mutableStateOf(false) }

    // Widget state
    var pendingWidgetPage by remember { mutableIntStateOf(0) }
    var pendingWidgetRow by remember { mutableFloatStateOf(0f) }
    var pendingWidgetCol by remember { mutableFloatStateOf(0f) }
    var editingWidgetId by remember { mutableIntStateOf(-1) }
    var showWidgetMenu by remember { mutableStateOf(false) }
    var widgetMenuTarget by remember { mutableStateOf<HomeItem.Widget?>(null) }
    var widgetMenuOffset by remember { mutableStateOf(DpOffset.Zero) }
    var widgetMenuRightAligned by remember { mutableStateOf(false) }
    var widgetMenuBottomAligned by remember { mutableStateOf(false) }
    var widgetMenuShortcuts by remember { mutableStateOf<List<AppShortcut>>(emptyList()) }

    // App long-press context menu
    var menuApp by remember { mutableStateOf<AppModel?>(null) }
    var menuAppOffset by remember { mutableStateOf(DpOffset.Zero) }
    var menuAppBottomAligned by remember { mutableStateOf(false) }
    var menuAppShortcuts by remember { mutableStateOf<List<AppShortcut>>(emptyList()) }

    val openAppContextMenu: (AppModel, DpOffset, Boolean) -> Unit = { app, offset, isBottom ->
        menuAppOffset = offset
        menuAppBottomAligned = isBottom
        menuApp = app
        menuAppShortcuts = emptyList()
        scope.launch {
            menuAppShortcuts = viewModel.getShortcuts(app.packageName)
        }
    }

    LaunchedEffect(isSplashScreenFinished) {
        if (isSplashScreenFinished) {
            viewModel.checkDefaultLauncher()
        }
    }

    // Always reset Center Home to Favorites and close transient overlays when resuming launcher
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resetToFavorites()
                if (showSearch) {
                    showSearch = false
                    viewModel.onSearchQueryChanged("")
                }
                editingWidgetId = -1
                showWidgetMenu = false
                widgetMenuTarget = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.returnHomeEvent.collect {
            resetToFavorites()
            showSearch = false
            viewModel.onSearchQueryChanged("")
            showSettings = false
            showHomeMenu = false
            showFavoritePicker = false
            showWidgetPicker = false
            showWidgetMenu = false
            widgetMenuTarget = null
            menuApp = null
            editingWidgetId = -1
            if (pagerState.currentPage != 1) {
                pagerState.animateScrollToPage(1)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.uiEvent.collect { event ->
            when (event) {
                is UiEvent.ShowToast -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
                else -> {}
            }
        }
    }

    BackHandler(
        enabled = showSearch || showSettings || showPaywall || showHomeMenu ||
            showFavoritePicker || showWidgetPicker || showWidgetMenu ||
            editingWidgetId != -1 || menuApp != null ||
            selectedBucketKey != null || selectedCategory != null || overflowCategories.isNotEmpty() ||
            pagerState.currentPage != 1
    ) {
        when {
            menuApp != null -> menuApp = null
            showWidgetMenu -> {
                showWidgetMenu = false
                widgetMenuTarget = null
            }
            editingWidgetId != -1 -> editingWidgetId = -1
            showWidgetPicker -> showWidgetPicker = false
            showFavoritePicker -> showFavoritePicker = false
            showHomeMenu -> showHomeMenu = false
            showPaywall -> showPaywall = false
            showSettings -> showSettings = false
            showSearch -> {
                showSearch = false
                viewModel.onSearchQueryChanged("")
            }
            selectedBucketKey != null || selectedCategory != null || overflowCategories.isNotEmpty() -> {
                selectedBucketKey = null
                selectedCategory = null
                overflowCategories = emptyList()
            }
            pagerState.currentPage != 1 -> {
                scope.launch { pagerState.animateScrollToPage(1) }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Cross-navigation HorizontalPager
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !showSearch && !showSettings && !showPaywall &&
                !showWidgetPicker && !showFavoritePicker && editingWidgetId == -1,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (page) {
                0 -> NewsFeedScreen(
                    feeds = rssFeeds,
                    articles = rssArticles,
                    isLoading = isFeedLoading,
                    errorMessage = feedError,
                    onRefresh = { viewModel.loadFeedIfNeeded(force = true) },
                    onToggleFeed = { id, enabled -> viewModel.toggleRssFeed(id, enabled) },
                    onAddFeed = { name, url -> viewModel.addCustomRssFeed(name, url) },
                    onRemoveFeed = { id -> viewModel.removeRssFeed(id) }
                )

                1 -> GlideHomePage(
                    visibleApps = visibleApps,
                    favoriteApps = favoriteApps,
                    activeCategories = activeCategories,
                    activeNotifications = activeNotifications,
                    notificationPreviews = notificationPreviews,
                    preferences = preferences,
                    sliderMode = sliderMode,
                    selectedBucketKey = selectedBucketKey,
                    selectedCategory = selectedCategory,
                    overflowCategories = overflowCategories,
                    refreshTrigger = refreshTrigger,
                    onSelectBucket = { bucket ->
                        selectedCategory = null
                        overflowCategories = emptyList()
                        selectedBucketKey = bucket.key
                    },
                    onSelectCategoryItem = { item ->
                        selectedBucketKey = null
                        when (item) {
                            is CategorySliderItem.Single -> {
                                overflowCategories = emptyList()
                                selectedCategory = item.category
                            }
                            is CategorySliderItem.Overflow -> {
                                selectedCategory = null
                                overflowCategories = item.categories
                            }
                        }
                    },
                    onSelectFavorites = {
                        selectedBucketKey = null
                        selectedCategory = null
                        overflowCategories = emptyList()
                    },
                    onToggleSliderMode = {
                        sliderMode = if (sliderMode == EdgeSliderMode.ALPHABET) {
                            EdgeSliderMode.CATEGORIES
                        } else {
                            EdgeSliderMode.ALPHABET
                        }
                        selectedBucketKey = null
                        selectedCategory = null
                        overflowCategories = emptyList()
                    },
                    onAppClick = { app ->
                        resetToFavorites()
                        viewModel.launchApp(app.packageName)
                    },
                    onAppLongClick = openAppContextMenu,
                    onEmptyLongClick = { offset, isRight, isBottom ->
                        homeMenuIsWidgetPage = false
                        pendingWidgetPage = 0
                        pendingWidgetRow = 0f
                        pendingWidgetCol = 0f
                        homeMenuOffset = offset
                        homeMenuRightAligned = isRight
                        homeMenuBottomAligned = isBottom
                        showHomeMenu = true
                    },
                    onSwipeUp = { showSearch = true },
                    onSwipeDown = { viewModel.expandNotificationShade() },
                    onHapticFeedback = hapticFeedback
                )

                else -> {
                    val widgetPageIndex = page - 2
                    WidgetPageCanvas(
                        pageIndex = widgetPageIndex,
                        widgets = widgetsByPage[widgetPageIndex].orEmpty(),
                        editingWidgetId = editingWidgetId,
                        onEditingWidgetChange = { newId ->
                            editingWidgetId = newId
                            if (newId == -1) {
                                showWidgetMenu = false
                                widgetMenuTarget = null
                            }
                        },
                        onWidgetInteractionStart = {
                            showWidgetMenu = false
                            widgetMenuTarget = null
                        },
                        onLayoutConfigReady = { config -> viewModel.updateWidgetGridConfig(config) },
                        onGetCollidingWidgets = { widgetId, pIdx, r, c, sx, sy ->
                            viewModel.getCollidingWidgetIds(widgetId, pIdx, r, c, sx, sy)
                        },
                        onAddWidgetAt = { idx, row, col ->
                            pendingWidgetPage = idx
                            pendingWidgetRow = row
                            pendingWidgetCol = col
                            showWidgetPicker = true
                        },
                        onBackgroundLongClick = { idx, row, col, offset, isRight, isBottom ->
                            homeMenuIsWidgetPage = true
                            pendingWidgetPage = idx
                            pendingWidgetRow = row
                            pendingWidgetCol = col
                            homeMenuOffset = offset
                            homeMenuRightAligned = isRight
                            homeMenuBottomAligned = isBottom
                            showHomeMenu = true
                        },
                        onWidgetLongClick = { widget, offset, isRight, isBottom ->
                            widgetMenuTarget = widget
                            widgetMenuOffset = offset
                            widgetMenuRightAligned = isRight
                            widgetMenuBottomAligned = isBottom
                            showWidgetMenu = true
                            widgetMenuShortcuts = emptyList()
                            scope.launch {
                                widgetMenuShortcuts = viewModel.getShortcuts(widget.widgetEntity.providerPackage)
                            }
                        },
                        onWidgetBoundsChange = { widgetId, r, c, sx, sy, maxRows ->
                            viewModel.updateWidgetBounds(widgetId, r, c, sx, sy, maxRows)
                        },
                        appWidgetHost = viewModel.appWidgetHost,
                        appWidgetManager = viewModel.appWidgetManager,
                        preferences = preferences,
                        onHapticFeedback = hapticFeedback
                    )
                }
            }
        }

        // Single animated Pixel-style Page Indicator across widget pages (continuous morph on swipe)
        val isLightWallpaper = LocalWallpaperIsLight.current
        val indicatorColor = if (isLightWallpaper) Color(0xFF141820) else Color.White
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        AnimatedVisibility(
            visible = pagerState.currentPage >= 2 &&
                widgetPageCount > 1 &&
                !showSearch &&
                !showSettings &&
                editingWidgetId == -1,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navBottom + 14.dp)
        ) {
            val currentWidgetPos = (pagerState.currentPage - 2) + pagerState.currentPageOffsetFraction
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (i in 0 until widgetPageCount) {
                    val distance = abs(currentWidgetPos - i).coerceIn(0f, 1f)
                    val activeFraction = 1f - distance
                    val dotWidth = lerp(6.dp, 22.dp, activeFraction)
                    val dotAlpha = 0.28f + (0.67f * activeFraction)
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(dotWidth)
                            .clip(CircleShape)
                            .background(indicatorColor.copy(alpha = dotAlpha))
                    )
                }
            }
        }

        // Swipe-Up Universal Search Overlay (100% opaque, clean, no category strip or Settings gear)
        AnimatedVisibility(
            visible = showSearch,
            enter = fadeIn() + slideInVertically { it / 4 },
            exit = fadeOut() + slideOutVertically { it / 4 }
        ) {
            UniversalSearchOverlay(
                query = searchQuery,
                visibleApps = visibleApps,
                recentlyUsedApps = recentlyUsedApps,
                webSuggestions = webSuggestions,
                preferences = preferences,
                refreshTrigger = refreshTrigger,
                onQueryChange = { viewModel.onSearchQueryChanged(it) },
                onAppClick = { app ->
                    showSearch = false
                    viewModel.onSearchQueryChanged("")
                    viewModel.launchApp(app.packageName)
                },
                onAppLongClick = openAppContextMenu,
                onWebSearch = { encodedQuery ->
                    val provider = preferences.searchProvider
                    if (provider != SearchProvider.LOCAL_ONLY) {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, "${provider.searchUrl}$encodedQuery".toUri())
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        } catch (_: Exception) {
                        }
                    }
                },
                onOpenSettings = { showSettings = true },
                onDismiss = {
                    showSearch = false
                    viewModel.onSearchQueryChanged("")
                },
                onHapticFeedback = hapticFeedback
            )
        }

        // Empty-space long-press menu (Home or Widget Page)
        HomeContextMenu(
            expanded = showHomeMenu,
            onDismissRequest = { showHomeMenu = false },
            offset = homeMenuOffset,
            isRightAligned = homeMenuRightAligned,
            isBottomAligned = homeMenuBottomAligned,
            onOpenWidgets = {
                showWidgetPicker = true
            },
            onAddApp = if (!homeMenuIsWidgetPage) {
                { showFavoritePicker = true }
            } else null,
            addAppLabel = "Add Favorite",
            onOpenLauncherSettings = { showSettings = true }
        )

        // App long-press context menu (anchored cleanly to the pressed row)
        menuApp?.let { app ->
            val isHidden = app.packageName in preferences.hiddenPackages
            val isFav = app.isFavorite
            AppContextMenu(
                expanded = true,
                onDismissRequest = { menuApp = null },
                packageName = app.packageName,
                label = app.label,
                shortcuts = menuAppShortcuts,
                isHidden = isHidden,
                isPremium = preferences.isPremium,
                isBottomAligned = menuAppBottomAligned,
                offset = menuAppOffset,
                onShortcutClick = { shortcut -> viewModel.launchShortcut(shortcut) },
                onHideToggle = {
                    if (isHidden) viewModel.unhideApp(app.packageName) else viewModel.hideApp(app.packageName)
                },
                onAddToHome = if (!isFav) {
                    { viewModel.toggleFavorite(app.packageName, true) }
                } else null,
                addToHomeLabel = "Pin to Favorites",
                onRemove = if (isFav) {
                    { viewModel.toggleFavorite(app.packageName, false) }
                } else null,
                removeLabel = "Remove from Favorites",
                onShowPaywall = {
                    menuApp = null
                    showPaywall = true
                }
            )
        }

        // Widget context menu (Configure, Move Prev/Next Page, Shortcuts, Open App, Remove)
        widgetMenuTarget?.let { widget ->
            val providerInfo = remember(widget.id) {
                try {
                    viewModel.appWidgetManager.getAppWidgetInfo(widget.id)
                } catch (_: Exception) {
                    null
                }
            }
            val canReconfigure = remember(providerInfo) {
                if (providerInfo == null) false
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    (providerInfo.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) != 0 &&
                        providerInfo.configure != null
                } else {
                    providerInfo.configure != null
                }
            }
            val currentPageIdx = widget.widgetEntity.pageIndex

            WidgetContextMenu(
                expanded = showWidgetMenu,
                onDismissRequest = {
                    showWidgetMenu = false
                    widgetMenuTarget = null
                },
                offset = widgetMenuOffset,
                isRightAligned = widgetMenuRightAligned,
                isBottomAligned = widgetMenuBottomAligned,
                label = widget.widgetEntity.label,
                shortcuts = widgetMenuShortcuts,
                onShortcutClick = { viewModel.launchShortcut(it) },
                onOpenApp = { viewModel.launchApp(widget.widgetEntity.providerPackage) },
                onAppInfo = {
                    try {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = android.net.Uri.fromParts("package", widget.widgetEntity.providerPackage, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                    }
                },
                canReconfigure = canReconfigure,
                onReconfigure = {
                    viewModel.reconfigureWidget(widget.id)
                    editingWidgetId = -1
                },
                canMovePrevPage = currentPageIdx > 0,
                onMovePrevPage = {
                    val target = (currentPageIdx - 1).coerceAtLeast(0)
                    viewModel.moveWidgetToPage(widget.id, target)
                    editingWidgetId = -1
                    scope.launch { pagerState.animateScrollToPage((2 + target).coerceAtMost(pagerState.pageCount - 1)) }
                },
                canMoveNextPage = currentPageIdx < 8,
                onMoveNextPage = {
                    val target = (currentPageIdx + 1).coerceAtMost(8)
                    viewModel.moveWidgetToPage(widget.id, target)
                    editingWidgetId = -1
                    scope.launch { pagerState.animateScrollToPage((2 + target).coerceAtMost(pagerState.pageCount - 1)) }
                },
                onRemove = {
                    viewModel.removeWidget(widget.id)
                    editingWidgetId = -1
                }
            )
        }

        // Add Favorite App Picker
        if (showFavoritePicker) {
            val nonFavorites = remember(visibleApps) {
                visibleApps.filter { !it.isFavorite }
            }
            AppPickerDialog(
                title = "Add Favorite",
                apps = nonFavorites,
                recentlyUsedApps = recentlyUsedApps,
                onAppSelected = { app ->
                    viewModel.toggleFavorite(app.packageName, true)
                    showFavoritePicker = false
                    hapticFeedback(HapticEngine.HapticType.CLICK)
                },
                onDismissRequest = { showFavoritePicker = false }
            )
        }

        // Add Widget Picker
        if (showWidgetPicker) {
            val config = LocalConfiguration.current
            val layoutConfig = remember(config.screenWidthDp, config.screenHeightDp, preferences.gridSize) {
                LayoutManager.calculateConfig(
                    screenWidthDp = config.screenWidthDp.dp,
                    screenHeightDp = config.screenHeightDp.dp,
                    densitySetting = preferences.gridSize,
                    showLabels = false
                )
            }
            val allProviders = remember {
                try {
                    viewModel.appWidgetManager.installedProviders
                } catch (_: Exception) {
                    emptyList()
                }
            }
            WidgetPickerDialog(
                appsWithWidgets = appsWithWidgets,
                allWidgetProviders = allProviders,
                appWidgetManager = viewModel.appWidgetManager,
                unitWidthDp = layoutConfig.unitWidth.value,
                unitHeightDp = layoutConfig.unitHeight.value,
                maxColumns = layoutConfig.columns,
                onGetWidgets = { pkg -> viewModel.getWidgetsForApp(pkg) },
                onWidgetSelected = { info ->
                    val targetPage = pendingWidgetPage
                    showWidgetPicker = false
                    viewModel.addNewWidget(info, row = pendingWidgetRow, col = pendingWidgetCol, pageIndex = targetPage)
                    scope.launch {
                        pagerState.animateScrollToPage((2 + targetPage).coerceAtMost(pagerState.pageCount - 1))
                    }
                },
                onDismissRequest = { showWidgetPicker = false }
            )
        }

        // Full-Screen Minimalist Launcher Settings (replaces old SettingsSheet bottom sheet)
        AnimatedVisibility(
            visible = showSettings,
            enter = fadeIn() + slideInVertically { it / 6 },
            exit = fadeOut() + slideOutVertically { it / 6 }
        ) {
            LauncherSettingsScreen(
                onDismiss = { showSettings = false },
                viewModel = settingsViewModel
            )
        }

        // Wired Paywall Dialog
        if (showPaywall) {
            PremiumFeaturesDialog(
                isPremium = preferences.isPremium,
                productDetailsMap = productDetails,
                restoreStatus = restoreStatus,
                onDismiss = { showPaywall = false },
                onRestore = { settingsViewModel.restorePurchases() },
                onUpgrade = { productId ->
                    activity?.let { settingsViewModel.buyPremium(it, productId) }
                }
            )
        }

        // Default Launcher Prompt
        if (shouldShowDefaultPrompt) {
            AlertDialog(
                onDismissRequest = { viewModel.dismissDefaultPrompt() },
                title = { Text("Set as Default Launcher") },
                text = { Text("Set NeoGlide as your default home app to enjoy the full experience every time you press Home.") },
                confirmButton = {
                    TextButton(onClick = { viewModel.openDefaultLauncherSettings() }) {
                        Text("Open Settings")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissDefaultPrompt() }) {
                        Text("Later")
                    }
                }
            )
        }
    }
}
