package com.smyddevstudio.neoglidelauncher.ui.home.glide

import android.icu.text.AlphabeticIndex
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smyddevstudio.neoglidelauncher.data.repository.BadgeStyle
import com.smyddevstudio.neoglidelauncher.data.repository.UserPreferences
import com.smyddevstudio.neoglidelauncher.domain.model.AppCategory
import com.smyddevstudio.neoglidelauncher.domain.model.AppModel
import com.smyddevstudio.neoglidelauncher.ui.components.AppIcon
import com.smyddevstudio.neoglidelauncher.ui.theme.BadgeRed
import com.smyddevstudio.neoglidelauncher.ui.utils.system.HapticEngine
import com.smyddevstudio.neoglidelauncher.ui.utils.system.LocalWallpaperIsLight
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

/**
 * Locale-native alphabet indexer using Android ICU AlphabeticIndex (API 24+).
 * - Automatically matches the user's device language (e.g., Japanese あかさたな..., Korean ㄱㄴㄷ...,
 *   Cyrillic А–Я, Arabic, Hindi, Thai, English A–Z, etc.).
 * - For non-English locales, English A–Z labels are added after the native script so mixed-language
 *   app lists are still neatly indexed.
 */
class LocaleAlphabeticIndexer(locale: Locale = Locale.getDefault()) {
    private val immutableIndex = AlphabeticIndex<Unit>(locale).apply {
        if (locale.language != Locale.ENGLISH.language) {
            addLabels(Locale.ENGLISH)
        }
    }.buildImmutableIndex()

    fun bucketFor(label: String): IndexBucket {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return IndexBucket(IndexBucket.KEY_OTHER, "#", Int.MAX_VALUE)
        val bucketIdx = immutableIndex.getBucketIndex(trimmed)
        val bucket = immutableIndex.getBucket(bucketIdx)
        return if (bucket != null && bucket.labelType == AlphabeticIndex.Bucket.LabelType.NORMAL) {
            IndexBucket(key = bucket.label, label = bucket.label, order = bucketIdx)
        } else {
            IndexBucket(key = IndexBucket.KEY_OTHER, label = "#", order = Int.MAX_VALUE)
        }
    }
}

/**
 * Minimalist NeoGlide Home screen:
 * - Fixed top negative-space padding keeps Time & Date stationary regardless of list length.
 * - Containerless rows: tap icon or name to launch, long-press for shortcuts & actions.
 * - No "Favorites" heading, no Back text, no trailing chevron or "Open" label.
 * - Swipe Up / Swipe Down work from ANYWHERE on Home via NestedScrollConnection + negative-space drag.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun GlideHomePage(
    visibleApps: List<AppModel>,
    favoriteApps: List<AppModel>,
    activeCategories: List<AppCategory>,
    activeNotifications: Map<String, Int>,
    notificationPreviews: Map<String, String>,
    preferences: UserPreferences,
    sliderMode: EdgeSliderMode,
    selectedBucketKey: String?,
    selectedCategory: AppCategory?,
    overflowCategories: List<AppCategory>,
    refreshTrigger: Int,
    onSelectBucket: (IndexBucket) -> Unit,
    onSelectCategoryItem: (CategorySliderItem) -> Unit,
    onSelectFavorites: () -> Unit,
    onToggleSliderMode: () -> Unit,
    onAppClick: (AppModel) -> Unit,
    onAppLongClick: (AppModel, DpOffset, Boolean) -> Unit,
    onEmptyLongClick: (DpOffset, Boolean, Boolean) -> Unit,
    onSwipeUp: () -> Unit,
    onSwipeDown: () -> Unit,
    onHapticFeedback: (HapticEngine.HapticType) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightWallpaper = LocalWallpaperIsLight.current
    val fgColor = if (isLightWallpaper) Color(0xFF141820) else Color.White
    val subtleColor = fgColor.copy(alpha = 0.72f)
    val shadowColor = if (isLightWallpaper) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.5f)
    val textShadow = remember(shadowColor) {
        Shadow(color = shadowColor, offset = Offset(0f, 1.5f), blurRadius = 6f)
    }

    val configuration = LocalConfiguration.current
    val navBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val indexer = remember(configuration) {
        LocaleAlphabeticIndexer(Locale.getDefault())
    }

    // Locale-native ordered buckets for installed visible apps
    val buckets = remember(visibleApps, indexer) {
        visibleApps.map { indexer.bucketFor(it.label) }
            .distinctBy { it.key }
            .sortedBy { it.order }
    }

    val isFiltered = selectedBucketKey != null || selectedCategory != null || overflowCategories.isNotEmpty()

    // Current list to display below the fixed Clock & Date
    val displayedApps = remember(visibleApps, favoriteApps, selectedBucketKey, selectedCategory, overflowCategories, indexer) {
        when {
            selectedBucketKey != null -> visibleApps.filter { app ->
                indexer.bucketFor(app.label).key == selectedBucketKey
            }
            overflowCategories.isNotEmpty() -> {
                val names = overflowCategories.map { it.name }.toSet()
                visibleApps.filter { it.category.name in names }
            }
            selectedCategory != null -> visibleApps.filter { app ->
                app.category.name == selectedCategory.name
            }
            else -> favoriteApps
        }
    }

    val activeFilterTitle = remember(selectedBucketKey, selectedCategory, overflowCategories) {
        when {
            selectedBucketKey != null -> selectedBucketKey
            overflowCategories.isNotEmpty() -> "More"
            selectedCategory != null -> selectedCategory.displayName
            else -> null
        }
    }

    // Intercept vertical overscroll/fling over the app list so Swipe Up / Swipe Down work everywhere
    val swipeThresholdPx = with(density) { 44.dp.toPx() }
    val nestedScrollConnection = remember(listState, swipeThresholdPx, onSwipeUp, onSwipeDown) {
        object : NestedScrollConnection {
            private var overscrollY = 0f

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    overscrollY += available.y
                    if (overscrollY > swipeThresholdPx && !listState.canScrollBackward) {
                        overscrollY = 0f
                        onSwipeDown()
                        return available
                    }
                    if (overscrollY < -swipeThresholdPx && !listState.canScrollForward) {
                        overscrollY = 0f
                        onSwipeUp()
                        return available
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (available.y > 550f && !listState.canScrollBackward) {
                    overscrollY = 0f
                    onSwipeDown()
                    return available
                }
                if (available.y < -550f && !listState.canScrollForward) {
                    overscrollY = 0f
                    onSwipeUp()
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                overscrollY = 0f
                return Velocity.Zero
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { rootCoords = it }
            .nestedScroll(nestedScrollConnection)
            .pointerInput(swipeThresholdPx) {
                var totalDragY = 0f
                var triggered = false
                detectVerticalDragGestures(
                    onDragStart = {
                        totalDragY = 0f
                        triggered = false
                    },
                    onVerticalDrag = { _, dragAmount ->
                        totalDragY += dragAmount
                        if (!triggered && totalDragY < -swipeThresholdPx) {
                            triggered = true
                            onSwipeUp()
                        } else if (!triggered && totalDragY > swipeThresholdPx) {
                            triggered = true
                            onSwipeDown()
                        }
                    }
                )
            }
            .pointerInput(screenWidthPx, screenHeightPx) {
                detectTapGestures(
                    onLongPress = { offset ->
                        onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                        val winPos = (rootCoords?.positionInWindow() ?: Offset.Zero) + offset
                        val isRight = winPos.x > screenWidthPx * 0.5f
                        val isBottom = winPos.y > screenHeightPx * 0.55f
                        val xDp = with(density) {
                            (if (isRight) winPos.x - screenWidthPx else winPos.x).toDp()
                        }
                        val yDp = with(density) {
                            (if (isBottom) winPos.y - screenHeightPx else winPos.y).toDp()
                        }
                        onEmptyLongClick(DpOffset(xDp, yDp), isRight, isBottom)
                    }
                )
            }
    ) {
        // Fixed top negative-space padding: keeps Time & Date stationary & thumb-ergonomic
        val topNegativeSpace = (maxHeight * 0.20f).coerceIn(110.dp, 185.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = 26.dp,
                    end = 74.dp,
                    top = topNegativeSpace,
                    bottom = navBottomPadding + 12.dp
                ),
            verticalArrangement = Arrangement.Top
        ) {
            // Fixed Clock & Date Header (NEVER shifts when scrubbing slider)
            GlideClockHeader(
                textColor = fgColor,
                subtleColor = subtleColor,
                textShadow = textShadow
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Filter label ONLY appears when actively filtering by letter or category (NO "Favorites" label!)
            if (activeFilterTitle != null) {
                Text(
                    text = activeFilterTitle,
                    style = TextStyle(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Light,
                        color = fgColor,
                        shadow = textShadow
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            // Containerless vertical app list (flows top-down; empty space stays below shorter lists)
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(
                    items = displayedApps,
                    key = { it.packageName }
                ) { app ->
                    val notifCount = activeNotifications[app.packageName] ?: 0
                    val notifPreview = if (preferences.homeBadgeStyle != BadgeStyle.NONE && !isFiltered) {
                        notificationPreviews[app.packageName]
                    } else {
                        null
                    }
                    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { rowCoords = it }
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    onHapticFeedback(HapticEngine.HapticType.CLICK)
                                    onAppClick(app)
                                },
                                onLongClick = {
                                    onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                                    val pos = rowCoords?.positionInWindow() ?: Offset.Zero
                                    val rowH = rowCoords?.size?.height ?: 0
                                    val isBottom = (pos.y + rowH / 2f) > (screenHeightPx * 0.55f)
                                    val yDp = if (isBottom) {
                                        with(density) { (pos.y - screenHeightPx).toDp() } - 6.dp
                                    } else {
                                        with(density) { (pos.y + rowH).toDp() } + 6.dp
                                    }
                                    onAppLongClick(app, DpOffset(26.dp, yDp), isBottom)
                                }
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(40.dp)) {
                            AppIcon(
                                packageName = app.packageName,
                                contentDescription = app.label,
                                useMonochrome = preferences.useMonochromeIcons,
                                iconPackPackageName = preferences.iconPackPackageName,
                                refreshTrigger = refreshTrigger,
                                modifier = Modifier.fillMaxSize()
                            )

                            if (notifCount > 0 && preferences.homeBadgeStyle != BadgeStyle.NONE) {
                                if (preferences.homeBadgeStyle == BadgeStyle.DOT) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .align(Alignment.TopEnd)
                                            .offset(x = 2.dp, y = (-2).dp)
                                            .background(BadgeRed, CircleShape)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 4.dp, y = (-4).dp)
                                            .background(BadgeRed, CircleShape)
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (notifCount > 99) "99+" else notifCount.toString(),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            lineHeight = 10.sp
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(16.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label,
                                style = TextStyle(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = fgColor,
                                    shadow = textShadow
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (!notifPreview.isNullOrBlank()) {
                                Text(
                                    text = notifPreview,
                                    style = TextStyle(
                                        fontSize = 12.sp,
                                        color = subtleColor,
                                        shadow = textShadow
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Right-edge dual-mode wave-bending slider inside the thumb-reachable lower zone
        WaveEdgeSlider(
            mode = sliderMode,
            buckets = buckets,
            categories = activeCategories,
            selectedBucketKey = selectedBucketKey,
            selectedCategory = selectedCategory,
            isOverflowCategorySelected = overflowCategories.isNotEmpty(),
            onSelectBucket = onSelectBucket,
            onSelectCategoryItem = onSelectCategoryItem,
            onSelectFavorites = onSelectFavorites,
            onToggleMode = onToggleSliderMode,
            onHapticFeedback = onHapticFeedback,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    top = topNegativeSpace + 72.dp,
                    bottom = navBottomPadding + 16.dp
                )
        )
    }
}

@Composable
private fun GlideClockHeader(
    textColor: Color,
    subtleColor: Color,
    textShadow: Shadow
) {
    var calendar by remember { mutableStateOf(Calendar.getInstance()) }

    LaunchedEffect(Unit) {
        while (true) {
            calendar = Calendar.getInstance()
            val secondsUntilNextMinute = (60 - calendar[Calendar.SECOND]).coerceAtLeast(1)
            delay(secondsUntilNextMinute.seconds)
        }
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }

    Column {
        Text(
            text = timeFormat.format(calendar.time),
            style = TextStyle(
                fontSize = 48.sp,
                fontWeight = FontWeight.ExtraLight,
                letterSpacing = (-1).sp,
                color = textColor,
                shadow = textShadow
            )
        )
        Text(
            text = dateFormat.format(calendar.time),
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
                color = subtleColor,
                shadow = textShadow
            )
        )
    }
}
