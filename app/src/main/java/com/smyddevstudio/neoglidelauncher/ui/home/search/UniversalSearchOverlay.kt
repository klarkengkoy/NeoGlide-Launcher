package com.smyddevstudio.neoglidelauncher.ui.home.search

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.smyddevstudio.neoglidelauncher.data.repository.SearchProvider
import com.smyddevstudio.neoglidelauncher.data.repository.UserPreferences
import com.smyddevstudio.neoglidelauncher.domain.model.AppModel
import com.smyddevstudio.neoglidelauncher.domain.search.SearchEngine
import com.smyddevstudio.neoglidelauncher.ui.components.AppIcon
import com.smyddevstudio.neoglidelauncher.ui.utils.system.HapticEngine

/**
 * Swipe-Up Universal Search Overlay:
 * - 100% opaque surface with full tap & scroll bleed-through protection.
 * - Bottom thumb-zone search input (auto-focused so keyboard opens immediately).
 * - Matches app names, acronyms ("gm"), categories silently ("finance"), and quick math ("24*15").
 * - Typing "settings" or "neoglide" surfaces Launcher Settings without extra header icons.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun UniversalSearchOverlay(
    query: String,
    visibleApps: List<AppModel>,
    recentlyUsedApps: List<AppModel>,
    webSuggestions: List<String>,
    preferences: UserPreferences,
    refreshTrigger: Int,
    onQueryChange: (String) -> Unit,
    onAppClick: (AppModel) -> Unit,
    onAppLongClick: (AppModel, DpOffset, Boolean) -> Unit,
    onWebSearch: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    onHapticFeedback: (HapticEngine.HapticType) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val dismissThresholdPx = with(LocalDensity.current) { 64.dp.toPx() }
    val dismissSearch: () -> Unit = {
        keyboardController?.hide()
        onDismiss()
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val searchResult = remember(query, visibleApps) {
        SearchEngine.search(query, visibleApps)
    }

    LaunchedEffect(Unit) {
        try {
            focusRequester.requestFocus()
        } catch (_: Exception) {
        }
    }

    val consumeScrollConnection = remember(dismissThresholdPx) {
        object : NestedScrollConnection {
            private var downwardOverscroll = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f) {
                    downwardOverscroll = 0f
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    downwardOverscroll += available.y
                    if (downwardOverscroll >= dismissThresholdPx) {
                        downwardOverscroll = 0f
                        onHapticFeedback(HapticEngine.HapticType.CLICK)
                        dismissSearch()
                    }
                }
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (available.y > 700f) {
                    downwardOverscroll = 0f
                    dismissSearch()
                } else {
                    downwardOverscroll = 0f
                }
                return available
            }
        }
    }

    // 100% opaque surface + full touch absorption so Home below is never visible or clickable
    Surface(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .nestedScroll(consumeScrollConnection)
            .pointerInput(dismissThresholdPx) {
                var dragTotal = 0f
                detectVerticalDragGestures(
                    onDragEnd = { dragTotal = 0f },
                    onDragCancel = { dragTotal = 0f }
                ) { change, dragAmount ->
                    change.consume()
                    if (dragAmount > 0f) {
                        dragTotal += dragAmount
                        if (dragTotal >= dismissThresholdPx) {
                            dragTotal = 0f
                            onHapticFeedback(HapticEngine.HapticType.CLICK)
                            dismissSearch()
                        }
                    } else if (dragAmount < 0f) {
                        dragTotal = 0f
                    }
                }
            },
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(top = statusTop + 8.dp)
        ) {
            // Minimal header (no duplicate Settings gear or category strip)
            Text(
                text = "Search",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )

            // Results / Recents list
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (query.isBlank()) {
                    if (recentlyUsedApps.isNotEmpty()) {
                        item {
                            Text(
                                text = "RECENT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                            )
                        }
                        items(recentlyUsedApps.take(6), key = { "recent_${it.packageName}" }) { app ->
                            SearchAppRow(
                                app = app,
                                preferences = preferences,
                                refreshTrigger = refreshTrigger,
                                onClick = {
                                    onHapticFeedback(HapticEngine.HapticType.CLICK)
                                    onAppClick(app)
                                },
                                onLongClick = { offset, isBottom ->
                                    onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                                    onAppLongClick(app, offset, isBottom)
                                }
                            )
                        }
                    }
                } else {
                    // Quick Math result
                    searchResult.mathResult?.let { math ->
                        item(key = "math_result") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        clipboard.setText(AnnotatedString(math))
                                        Toast.makeText(context, "Copied $math", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Calculate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "= $math",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Tap to copy",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                        }
                    }

                    // Launcher Settings shortcut when user types "settings" / "neoglide"
                    if (searchResult.showLauncherSettingsShortcut) {
                        item(key = "launcher_settings_shortcut") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onHapticFeedback(HapticEngine.HapticType.CLICK)
                                        onDismiss()
                                        onOpenSettings()
                                    }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = "Launcher Settings",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // Matching Apps
                    items(searchResult.apps, key = { "app_${it.packageName}" }) { app ->
                        SearchAppRow(
                            app = app,
                            preferences = preferences,
                            refreshTrigger = refreshTrigger,
                            onClick = {
                                onHapticFeedback(HapticEngine.HapticType.CLICK)
                                onAppClick(app)
                            },
                            onLongClick = { offset, isBottom ->
                                onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                                onAppLongClick(app, offset, isBottom)
                            }
                        )
                    }

                    // Web Search & Suggestions
                    if (preferences.searchProvider != SearchProvider.LOCAL_ONLY) {
                        item(key = "web_search_divider") {
                            Spacer(modifier = Modifier.height(6.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                        }
                        item(key = "web_search_direct") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onWebSearch(Uri.encode(query.trim()))
                                        onDismiss()
                                    }
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = "Search ${preferences.searchProvider.displayName} for \"$query\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        items(webSuggestions.take(4), key = { "sug_$it" }) { suggestion ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onWebSearch(Uri.encode(suggestion))
                                        onDismiss()
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(18.dp))
                                Text(
                                    text = suggestion,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Bottom thumb-zone Pixel pill search bar
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search apps, categories, math…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    val firstApp = searchResult.apps.firstOrNull()
                                    if (firstApp != null) {
                                        onAppClick(firstApp)
                                    } else if (query.isNotBlank() && preferences.searchProvider != SearchProvider.LOCAL_ONLY) {
                                        onWebSearch(Uri.encode(query.trim()))
                                        onDismiss()
                                    }
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchAppRow(
    app: AppModel,
    preferences: UserPreferences,
    refreshTrigger: Int,
    onClick: () -> Unit,
    onLongClick: (DpOffset, Boolean) -> Unit
) {
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowCoords = it }
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    val pos = rowCoords?.positionInWindow() ?: Offset.Zero
                    val rowH = rowCoords?.size?.height ?: 0
                    val isBottom = (pos.y + rowH / 2f) > (screenHeightPx * 0.55f)
                    val yDp = if (isBottom) {
                        with(density) { (pos.y - screenHeightPx).toDp() } - 6.dp
                    } else {
                        with(density) { (pos.y + rowH).toDp() } + 6.dp
                    }
                    onLongClick(DpOffset(20.dp, yDp), isBottom)
                }
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(38.dp)) {
            AppIcon(
                packageName = app.packageName,
                contentDescription = app.label,
                useMonochrome = preferences.useMonochromeIcons,
                iconPackPackageName = preferences.iconPackPackageName,
                refreshTrigger = refreshTrigger,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = app.category.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
