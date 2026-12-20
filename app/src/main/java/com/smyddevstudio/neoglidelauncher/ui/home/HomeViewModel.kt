package com.smyddevstudio.neoglidelauncher.ui.home

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.graphics.RectF
import android.os.Bundle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smyddevstudio.neoglidelauncher.data.local.entity.WidgetEntity
import com.smyddevstudio.neoglidelauncher.data.repository.AppRepository
import com.smyddevstudio.neoglidelauncher.data.repository.CategoryRepository
import com.smyddevstudio.neoglidelauncher.data.repository.HomeRepository
import com.smyddevstudio.neoglidelauncher.data.repository.RssArticle
import com.smyddevstudio.neoglidelauncher.data.repository.RssFeedSource
import com.smyddevstudio.neoglidelauncher.data.repository.RssRepository
import com.smyddevstudio.neoglidelauncher.data.repository.SearchProvider
import com.smyddevstudio.neoglidelauncher.data.repository.SearchRepository
import com.smyddevstudio.neoglidelauncher.data.repository.UserPreferences
import com.smyddevstudio.neoglidelauncher.data.repository.UserPreferencesRepository
import com.smyddevstudio.neoglidelauncher.data.repository.WidgetRepository
import com.smyddevstudio.neoglidelauncher.domain.model.AppCategory
import com.smyddevstudio.neoglidelauncher.domain.model.AppModel
import com.smyddevstudio.neoglidelauncher.domain.model.AppShortcut
import com.smyddevstudio.neoglidelauncher.service.NeoGlideNotificationListener
import com.smyddevstudio.neoglidelauncher.ui.layout.LayoutManager
import com.smyddevstudio.neoglidelauncher.ui.layout.WidgetUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale
import javax.inject.Inject

sealed class HomeItem {
    abstract val id: Int
    abstract val row: Float
    abstract val column: Float
    abstract val spanX: Float
    abstract val spanY: Float

    data class Widget(
        override val id: Int,
        val widgetEntity: WidgetEntity,
        override val row: Float,
        override val column: Float,
        override val spanX: Float,
        override val spanY: Float,
    ) : HomeItem()
}

sealed class UiEvent {
    data class ShowToast(val message: String) : UiEvent()
    data class RequestWidgetBind(val widgetId: Int, val provider: ComponentName) : UiEvent()
    data class RequestWidgetConfig(val widgetId: Int) : UiEvent()
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appRepository: AppRepository,
    private val widgetRepository: WidgetRepository,
    private val homeRepository: HomeRepository,
    private val categoryRepository: CategoryRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val searchRepository: SearchRepository,
    private val rssRepository: RssRepository,
    val appWidgetManager: AppWidgetManager,
    val appWidgetHost: AppWidgetHost,
) : ViewModel() {

    private val _uiEvent = MutableSharedFlow<UiEvent>()
    val uiEvent = _uiEvent.asSharedFlow()

    private val _returnHomeEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val returnHomeEvent = _returnHomeEvent.asSharedFlow()

    fun requestReturnHome() {
        _returnHomeEvent.tryEmit(Unit)
    }

    private val _refreshTrigger = MutableStateFlow(0)
    val refreshTrigger = _refreshTrigger.asStateFlow()

    private val preferences = userPreferencesRepository.userPreferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    fun triggerIconRefresh() {
        _refreshTrigger.value += 1
    }

    private val _shouldShowDefaultPrompt = MutableStateFlow(value = false)
    val shouldShowDefaultPrompt = _shouldShowDefaultPrompt.asStateFlow()

    private val _isSplashScreenFinished = MutableStateFlow(value = false)
    val isSplashScreenFinished = _isSplashScreenFinished.asStateFlow()

    fun onSplashScreenFinished() {
        _isSplashScreenFinished.value = true
    }

    val activeNotifications: StateFlow<Map<String, Int>> = NeoGlideNotificationListener.activeNotifications
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val notificationPreviews: StateFlow<Map<String, String>> = NeoGlideNotificationListener.notificationPreviews
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _webSuggestions = MutableStateFlow<List<String>>(emptyList())
    val webSuggestions: StateFlow<List<String>> = _webSuggestions.asStateFlow()

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
        if (query.isBlank()) {
            _webSuggestions.value = emptyList()
        }
    }

    init {
        var lastColumns = -1
        var lastMaxRows = -1

        // Re-check widget bounds when the user shrinks the widget grid size
        viewModelScope.launch {
            userPreferencesRepository.userPreferencesFlow
                .map { it.gridSize }
                .distinctUntilChanged()
                .collect { size ->
                    val screenWidthDp = context.resources.configuration.screenWidthDp
                    val screenHeightDp = context.resources.configuration.screenHeightDp
                    val layoutConfig = LayoutManager.calculateConfig(
                        screenWidthDp = screenWidthDp.dp,
                        screenHeightDp = screenHeightDp.dp,
                        densitySetting = size,
                        showLabels = false
                    )
                    val columns = layoutConfig.totalColumns
                    val maxRows = layoutConfig.totalRows
                    if (lastColumns != -1 && (columns < lastColumns || maxRows < lastMaxRows)) {
                        sanitizeWidgetsForGridChange(columns, maxRows)
                    }
                    lastColumns = columns.toInt()
                    lastMaxRows = maxRows.toInt()
                }
        }

        // Google web suggestions for Universal Search
        combine(_searchQuery, preferences) { query, prefs ->
            query to prefs.searchProvider
        }
            .distinctUntilChanged()
            .debounce(300)
            .flatMapLatest { (query, provider) ->
                flow {
                    if (query.isNotBlank() && provider == SearchProvider.GOOGLE) {
                        emit(searchRepository.getWebSuggestions(query))
                    } else {
                        emit(emptyList())
                    }
                }
            }
            .onEach { _webSuggestions.value = it }
            .launchIn(viewModelScope)

        // Seed default favorites (Browser, Messaging, Calls, AI, Camera) when none are marked yet
        viewModelScope.launch {
            appRepository.isDatabaseReady.first { it }
            val apps = appRepository.allApps.first()
            if (apps.isNotEmpty() && apps.none { it.isFavorite }) {
                appRepository.getCoreAppsForProvisioning().take(5).forEach { pkg ->
                    appRepository.setFavorite(pkg, true)
                }
            }
            if (userPreferencesRepository.userPreferencesFlow.first().isFirstInstallRun) {
                userPreferencesRepository.setFirstInstallRun(isFirst = false)
            }
        }
    }

    val allApps: StateFlow<List<AppModel>> = combine(
        appRepository.allApps,
        categoryRepository.allCategories
    ) { apps, overrides ->
        val overrideMap = overrides.associateBy { it.name }
        apps.map { app ->
            val override = overrideMap[app.category.name]
            if (override != null) {
                app.copy(
                    category = app.category.copy(
                        label = override.label ?: app.category.label,
                        iconName = override.iconName ?: app.category.iconName
                    )
                )
            } else app
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyUsedApps: StateFlow<List<AppModel>> = allApps
        .map { apps ->
            apps.asSequence()
                .filter { it.lastUsedTime > 0 }
                .sortedByDescending { it.lastUsedTime }
                .toList()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val visibleApps: StateFlow<List<AppModel>> = combine(
        allApps,
        preferences
    ) { apps, prefs ->
        val collator = Collator.getInstance(Locale.getDefault()).apply {
            strength = Collator.PRIMARY
        }
        apps.filter { it.packageName !in prefs.hiddenPackages }
            .sortedWith { a, b -> collator.compare(a.label, b.label) }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteApps: StateFlow<List<AppModel>> = visibleApps
        .map { apps -> apps.filter { it.isFavorite } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeCategories: StateFlow<List<AppCategory>> = combine(
        visibleApps,
        preferences
    ) { apps, prefs ->
        val orderMap = prefs.orderedCategories.withIndex().associate { it.value to it.index }
        apps.asSequence()
            .map { it.category }
            .filter { it.name != AppCategory.FOLDER.name && it.name != AppCategory.HIDDEN.name }
            .distinctBy { it.name }
            .sortedWith(
                compareBy<AppCategory> { it.name == AppCategory.OTHER.name }
                    .thenBy { orderMap[it.name] ?: Int.MAX_VALUE }
                    .thenBy { it.displayName.lowercase() }
            )
            .toList()
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val widgetsByPage: StateFlow<Map<Int, List<HomeItem.Widget>>> = homeRepository.allWidgets
        .map { widgets ->
            widgets.map { widget ->
                HomeItem.Widget(
                    id = widget.widgetId,
                    widgetEntity = widget,
                    row = widget.row,
                    column = widget.column,
                    spanX = widget.spanX,
                    spanY = widget.spanY
                )
            }.groupBy { it.widgetEntity.pageIndex }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // Auto-expanding widget pages: always keeps 1 empty page after the last occupied page
    val widgetPageCount: StateFlow<Int> = widgetsByPage
        .map { byPage ->
            val maxOccupiedPage = byPage.filterValues { it.isNotEmpty() }.keys.maxOrNull() ?: -1
            (maxOccupiedPage + 2).coerceIn(1, 9)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1)

    fun toggleFavorite(packageName: String, isFavorite: Boolean) {
        viewModelScope.launch {
            appRepository.setFavorite(packageName, isFavorite)
        }
    }

    fun expandNotificationShade() {
        try {
            @Suppress("WrongConstant")
            val service = context.getSystemService("statusbar") ?: return
            val statusBarManager = Class.forName("android.app.StatusBarManager")
            val method = statusBarManager.getMethod("expandNotificationsPanel")
            method.invoke(service)
        } catch (_: Exception) {
        }
    }

    // ---- Lazy-loaded Ad-Free RSS / News Feed ----
    val rssFeeds: StateFlow<List<RssFeedSource>> = preferences
        .map { rssRepository.decodeFeeds(it.rssFeedsJson) }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RssRepository.DEFAULT_FEEDS)

    private val _rssArticles = MutableStateFlow<List<RssArticle>>(emptyList())
    val rssArticles: StateFlow<List<RssArticle>> = _rssArticles.asStateFlow()

    private val _isFeedLoading = MutableStateFlow(false)
    val isFeedLoading: StateFlow<Boolean> = _isFeedLoading.asStateFlow()

    private val _feedError = MutableStateFlow<String?>(null)
    val feedError: StateFlow<String?> = _feedError.asStateFlow()

    fun loadFeedIfNeeded(force: Boolean = false) {
        if (_isFeedLoading.value) return
        viewModelScope.launch {
            _isFeedLoading.value = true
            _feedError.value = null
            try {
                val sources = rssRepository.decodeFeeds(userPreferencesRepository.userPreferencesFlow.first().rssFeedsJson)
                val fetched = rssRepository.fetchArticles(sources, forceRefresh = force)
                _rssArticles.value = fetched
                if (fetched.isEmpty() && sources.any { it.enabled }) {
                    _feedError.value = "Could not load feeds. Check your connection."
                }
            } catch (_: Exception) {
                _feedError.value = "Could not load feeds. Check your connection."
            } finally {
                _isFeedLoading.value = false
            }
        }
    }

    fun toggleRssFeed(id: String, enabled: Boolean) {
        viewModelScope.launch {
            val updated = rssFeeds.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
            userPreferencesRepository.updateRssFeedsJson(rssRepository.encodeFeeds(updated))
            loadFeedIfNeeded(force = true)
        }
    }

    fun addCustomRssFeed(name: String, url: String) {
        viewModelScope.launch {
            val newFeed = RssFeedSource(
                id = "custom_${System.currentTimeMillis()}",
                name = name.trim(),
                url = url.trim(),
                enabled = true,
                isCustom = true
            )
            val updated = rssFeeds.value + newFeed
            userPreferencesRepository.updateRssFeedsJson(rssRepository.encodeFeeds(updated))
            loadFeedIfNeeded(force = true)
        }
    }

    fun removeRssFeed(id: String) {
        viewModelScope.launch {
            val updated = rssFeeds.value.filterNot { it.id == id }
            userPreferencesRepository.updateRssFeedsJson(rssRepository.encodeFeeds(updated))
            loadFeedIfNeeded(force = true)
        }
    }

    // ---- Exact live widget grid metrics from WidgetPageCanvas ----
    private var liveWidgetGridConfig: LayoutManager.LayoutConfig? = null

    fun updateWidgetGridConfig(config: LayoutManager.LayoutConfig) {
        liveWidgetGridConfig = config
    }

    fun getCollidingWidgetIds(
        widgetId: Int,
        pageIndex: Int,
        row: Float,
        col: Float,
        spanX: Float,
        spanY: Float
    ): Set<Int> {
        val epsilon = 0.05f
        val rect = RectF(col + epsilon, row + epsilon, col + spanX - epsilon, row + spanY - epsilon)
        return widgetsByPage.value[pageIndex].orEmpty()
            .asSequence()
            .filter { other ->
                if (other.id == widgetId) return@filter false
                val otherRect = RectF(
                    other.column + epsilon,
                    other.row + epsilon,
                    other.column + other.spanX - epsilon,
                    other.row + other.spanY - epsilon
                )
                RectF.intersects(rect, otherRect)
            }
            .map { it.id }
            .toSet()
    }

    private fun isWidgetSpaceFree(
        widgetId: Int,
        pageIndex: Int,
        row: Float,
        col: Float,
        spanX: Float,
        spanY: Float
    ): Boolean = getCollidingWidgetIds(widgetId, pageIndex, row, col, spanX, spanY).isEmpty()

    fun reconfigureWidget(widgetId: Int) {
        viewModelScope.launch {
            _uiEvent.emit(UiEvent.RequestWidgetConfig(widgetId))
        }
    }

    fun moveWidgetToPage(widgetId: Int, targetPageIndex: Int) {
        viewModelScope.launch {
            val widget = widgetsByPage.value.values.flatten().find { it.id == widgetId } ?: return@launch
            val safeTarget = targetPageIndex.coerceIn(0, 8)
            val config = liveWidgetGridConfig ?: run {
                val prefs = userPreferencesRepository.userPreferencesFlow.first()
                LayoutManager.calculateConfig(
                    screenWidthDp = context.resources.configuration.screenWidthDp.dp,
                    screenHeightDp = context.resources.configuration.screenHeightDp.dp,
                    densitySetting = prefs.gridSize,
                    showLabels = false
                )
            }
            val freeSpot = findAvailableSpaceForWidget(
                prefRow = widget.row,
                prefCol = widget.column,
                spanX = widget.spanX,
                spanY = widget.spanY,
                maxRows = config.totalRows,
                columns = config.totalColumns,
                pageIndex = safeTarget,
                ignoreWidgetId = widgetId
            )
            if (freeSpot != null) {
                widgetRepository.moveWidgetToPage(widgetId, safeTarget, freeSpot.first, freeSpot.second)
            } else {
                _uiEvent.emit(UiEvent.ShowToast("Target widget page is full"))
            }
        }
    }

    private val _pendingWidgetRow = MutableStateFlow(0f)
    private val _pendingWidgetCol = MutableStateFlow(0f)
    private val _pendingWidgetPage = MutableStateFlow(0)

    val appsWithWidgets: StateFlow<List<AppModel>> = allApps.map { apps ->
        val providers = appWidgetManager.installedProviders
        val packagesWithWidgets = providers.asSequence().map { it.provider.packageName }.toSet()
        apps.asSequence()
            .filter { it.packageName in packagesWithWidgets }
            .sortedBy { it.label }
            .toList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun getWidgetsForApp(packageName: String): List<AppWidgetProviderInfo> {
        return appWidgetManager.installedProviders.filter { it.provider.packageName == packageName }
    }

    private fun sanitizeWidgetsForGridChange(columns: Float, maxRows: Float) {
        viewModelScope.launch {
            val epsilon = 0.05f
            val snapFactor = LayoutManager.SNAP_FACTOR
            val step = 1f / snapFactor
            val removedLabels = mutableListOf<String>()

            widgetsByPage.value.forEach { (_, pageWidgets) ->
                val bookedRects = mutableListOf<RectF>()
                pageWidgets.forEach { widget ->
                    val currentRect = RectF(
                        widget.column + epsilon,
                        widget.row + epsilon,
                        widget.column + widget.spanX - epsilon,
                        widget.row + widget.spanY - epsilon
                    )
                    val isInside = widget.column + widget.spanX <= columns && widget.row + widget.spanY <= maxRows
                    val isColliding = bookedRects.any { RectF.intersects(it, currentRect) }

                    if (isInside && !isColliding) {
                        bookedRects.add(currentRect)
                    } else {
                        var foundRow = -1f
                        var foundCol = -1f
                        outer@ for (rowIdx in 0 until (maxRows * snapFactor).toInt()) {
                            for (colIdx in 0 until (columns * snapFactor).toInt()) {
                                val r = rowIdx * step
                                val c = colIdx * step
                                if (c + widget.spanX > columns || r + widget.spanY > maxRows) continue
                                val targetRect = RectF(c + epsilon, r + epsilon, c + widget.spanX - epsilon, r + widget.spanY - epsilon)
                                if (bookedRects.any { RectF.intersects(it, targetRect) }) continue
                                foundRow = r
                                foundCol = c
                                break@outer
                            }
                        }

                        if (foundRow != -1f) {
                            bookedRects.add(
                                RectF(foundCol + epsilon, foundRow + epsilon, foundCol + widget.spanX - epsilon, foundRow + widget.spanY - epsilon)
                            )
                            widgetRepository.updateWidgetBounds(widget.id, foundRow, foundCol, widget.spanX, widget.spanY)
                        } else {
                            removedLabels.add(widget.widgetEntity.label)
                            widgetRepository.removeWidget(widget.id)
                        }
                    }
                }
            }

            if (removedLabels.isNotEmpty()) {
                _uiEvent.emit(UiEvent.ShowToast("Removed ${removedLabels.joinToString(", ")} (No space in new grid)"))
            }
        }
    }

    private fun findAvailableSpaceForWidget(
        prefRow: Float,
        prefCol: Float,
        spanX: Float,
        spanY: Float,
        maxRows: Float,
        columns: Float,
        pageIndex: Int,
        ignoreWidgetId: Int = -1
    ): Pair<Float, Float>? {
        val pageWidgets = widgetsByPage.value[pageIndex].orEmpty().filter { it.id != ignoreWidgetId }
        val epsilon = 0.05f

        fun isFree(row: Float, col: Float): Boolean {
            if (col < 0f || row < 0f || col + spanX > columns || row + spanY > maxRows) return false
            val rect = RectF(col + epsilon, row + epsilon, col + spanX - epsilon, row + spanY - epsilon)
            return pageWidgets.none { w ->
                val other = RectF(w.column + epsilon, w.row + epsilon, w.column + w.spanX - epsilon, w.row + w.spanY - epsilon)
                RectF.intersects(rect, other)
            }
        }

        val clampedPrefRow = prefRow.coerceIn(0f, (maxRows - spanY).coerceAtLeast(0f))
        val clampedPrefCol = prefCol.coerceIn(0f, (columns - spanX).coerceAtLeast(0f))
        if (isFree(clampedPrefRow, clampedPrefCol)) {
            return clampedPrefRow to clampedPrefCol
        }

        val snapFactor = LayoutManager.SNAP_FACTOR
        val step = 1f / snapFactor
        for (rowIdx in 0 until (maxRows * snapFactor).toInt()) {
            for (colIdx in 0 until (columns * snapFactor).toInt()) {
                val r = rowIdx * step
                val c = colIdx * step
                if (isFree(r, c)) return r to c
            }
        }
        return null
    }

    fun launchApp(packageName: String, options: Bundle? = null) {
        appRepository.launchApp(packageName, options)
    }

    suspend fun getShortcuts(packageName: String): List<AppShortcut> {
        return appRepository.getShortcuts(packageName)
    }

    fun launchShortcut(shortcut: AppShortcut) {
        appRepository.launchShortcut(shortcut.packageName, shortcut.id)
    }

    fun hideApp(packageName: String) {
        viewModelScope.launch {
            userPreferencesRepository.hideApp(packageName)
            appRepository.setFavorite(packageName, false)
        }
    }

    fun unhideApp(packageName: String) {
        viewModelScope.launch {
            userPreferencesRepository.unhideApp(packageName)
        }
    }

    fun removeWidget(widgetId: Int) {
        viewModelScope.launch {
            widgetRepository.removeWidget(widgetId)
        }
    }

    fun addNewWidget(info: AppWidgetProviderInfo, row: Float = 0f, col: Float = 0f, pageIndex: Int = 0) {
        _pendingWidgetRow.value = row
        _pendingWidgetCol.value = col
        _pendingWidgetPage.value = pageIndex
        val widgetId = appWidgetHost.allocateAppWidgetId()
        if (appWidgetManager.bindAppWidgetIdIfAllowed(widgetId, info.provider)) {
            if (info.configure != null) {
                viewModelScope.launch {
                    _uiEvent.emit(UiEvent.RequestWidgetConfig(widgetId))
                }
            } else {
                completeWidgetConfiguration(widgetId)
            }
        } else {
            viewModelScope.launch {
                _uiEvent.emit(UiEvent.RequestWidgetBind(widgetId, info.provider))
            }
        }
    }

    fun completeWidgetConfiguration(widgetId: Int) {
        viewModelScope.launch {
            val info = try {
                appWidgetManager.getAppWidgetInfo(widgetId)
            } catch (_: Exception) {
                null
            } ?: return@launch

            val prefs = userPreferencesRepository.userPreferencesFlow.first()
            val layoutConfig = liveWidgetGridConfig ?: LayoutManager.calculateConfig(
                screenWidthDp = context.resources.configuration.screenWidthDp.dp,
                screenHeightDp = context.resources.configuration.screenHeightDp.dp,
                densitySetting = prefs.gridSize,
                showLabels = false
            )
            val columns = layoutConfig.totalColumns
            val effectiveMaxRows = layoutConfig.totalRows
            val cellWidthDp = layoutConfig.unitWidth.value
            val cellHeightDp = layoutConfig.unitHeight.value

            val (spanX, spanY) = WidgetUtils.calculateProjectedWidgetSpan(
                context = context,
                info = info,
                unitWidthDp = cellWidthDp,
                unitHeightDp = cellHeightDp,
                maxColumns = columns.toInt()
            )

            val (finalRow, finalCol) = findAvailableSpaceForWidget(
                prefRow = _pendingWidgetRow.value,
                prefCol = _pendingWidgetCol.value,
                spanX = spanX,
                spanY = spanY,
                maxRows = effectiveMaxRows,
                columns = columns,
                pageIndex = _pendingWidgetPage.value
            ) ?: run {
                _uiEvent.emit(UiEvent.ShowToast("Widget page is full"))
                appWidgetHost.deleteAppWidgetId(widgetId)
                return@launch
            }

            widgetRepository.addWidget(
                WidgetEntity(
                    widgetId = widgetId,
                    providerPackage = info.provider.packageName,
                    providerClass = info.provider.className,
                    label = info.loadLabel(context.packageManager),
                    spanX = spanX,
                    spanY = spanY,
                    row = finalRow,
                    column = finalCol,
                    pageIndex = _pendingWidgetPage.value
                )
            )
        }
    }

    fun cancelWidgetConfiguration(widgetId: Int) {
        viewModelScope.launch {
            appWidgetHost.deleteAppWidgetId(widgetId)
        }
    }

    fun updateWidgetBounds(widgetId: Int, row: Float, col: Float, spanX: Float, spanY: Float, maxRows: Float = 10f) {
        viewModelScope.launch {
            val currentWidget = widgetsByPage.value.values.flatten().find { it.id == widgetId } ?: return@launch
            val pageIndex = currentWidget.widgetEntity.pageIndex

            if (isWidgetSpaceFree(widgetId, pageIndex, row, col, spanX, spanY)) {
                widgetRepository.updateWidgetBounds(widgetId, row, col, spanX, spanY)
            } else {
                _uiEvent.emit(UiEvent.ShowToast("Space already occupied"))
            }
        }
    }

    fun checkDefaultLauncher() {
        viewModelScope.launch {
            val isDefault = appRepository.isDefaultLauncher()
            val lastPromptTime = userPreferencesRepository.userPreferencesFlow.first().lastDefaultPromptTime
            val currentTime = System.currentTimeMillis()
            val oneDayInMillis = 24 * 60 * 60 * 1000L

            if (!isDefault && (currentTime - lastPromptTime > oneDayInMillis)) {
                _shouldShowDefaultPrompt.value = true
            }
        }
    }

    fun openDefaultLauncherSettings() {
        appRepository.openDefaultLauncherSettings()
        _shouldShowDefaultPrompt.value = false
    }

    fun dismissDefaultPrompt() {
        _shouldShowDefaultPrompt.value = false
        viewModelScope.launch {
            userPreferencesRepository.updateLastDefaultPromptTime(System.currentTimeMillis())
        }
    }
}
