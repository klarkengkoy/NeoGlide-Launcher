package com.smyddevstudio.neoglidelauncher.ui.home.widgets

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.smyddevstudio.neoglidelauncher.data.repository.UserPreferences
import com.smyddevstudio.neoglidelauncher.ui.home.HomeItem
import com.smyddevstudio.neoglidelauncher.ui.home.components.NeoGlideWidgetHost
import com.smyddevstudio.neoglidelauncher.ui.layout.LayoutManager
import com.smyddevstudio.neoglidelauncher.ui.utils.system.HapticEngine
import com.smyddevstudio.neoglidelauncher.ui.utils.system.LocalWallpaperIsLight
import kotlin.math.roundToInt

/**
 * Clutter-free single widget page canvas rendered directly inside the root HorizontalPager.
 * - No "Widgets" header, no "+ Page", no "+" icon button.
 * - Empty page shows the clean centered empty state + "Add Widget" button.
 * - Long-pressing empty background opens the context menu to add a widget right at that position.
 * - Adding a widget to the last empty page automatically creates the next empty page on swipe.
 * - Live red/neutral collision feedback while resizing/moving; tap outside or press Back to exit edit mode.
 */
@Composable
fun WidgetPageCanvas(
    pageIndex: Int,
    widgets: List<HomeItem.Widget>,
    editingWidgetId: Int,
    onEditingWidgetChange: (Int) -> Unit,
    onWidgetInteractionStart: () -> Unit = {},
    onLayoutConfigReady: (LayoutManager.LayoutConfig) -> Unit,
    onGetCollidingWidgets: (widgetId: Int, pageIndex: Int, row: Float, col: Float, spanX: Float, spanY: Float) -> Set<Int>,
    onAddWidgetAt: (pageIndex: Int, row: Float, col: Float) -> Unit,
    onBackgroundLongClick: (pageIndex: Int, row: Float, col: Float, menuOffset: DpOffset, isRight: Boolean, isBottom: Boolean) -> Unit,
    onWidgetLongClick: (widget: HomeItem.Widget, menuOffset: DpOffset, isRight: Boolean, isBottom: Boolean) -> Unit,
    onWidgetBoundsChange: (widgetId: Int, row: Float, col: Float, spanX: Float, spanY: Float, maxRows: Float) -> Unit,
    appWidgetHost: AppWidgetHost,
    appWidgetManager: AppWidgetManager,
    preferences: UserPreferences,
    onHapticFeedback: (HapticEngine.HapticType) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightWallpaper = LocalWallpaperIsLight.current
    val fgColor = if (isLightWallpaper) Color(0xFF141820) else Color.White
    val subtleColor = fgColor.copy(alpha = 0.72f)

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { config.screenHeightDp.dp.toPx() }

    val layoutConfig = remember(config.screenWidthDp, config.screenHeightDp, preferences.gridSize, statusTop, navBottom) {
        LayoutManager.calculateConfig(
            screenWidthDp = config.screenWidthDp.dp,
            screenHeightDp = config.screenHeightDp.dp,
            densitySetting = preferences.gridSize,
            topInset = statusTop,
            bottomInset = navBottom,
            showLabels = false
        )
    }

    LaunchedEffect(layoutConfig) {
        onLayoutConfigReady(layoutConfig)
    }

    val unitWidthPx = with(density) { layoutConfig.unitWidth.toPx() }
    val unitHeightPx = with(density) { layoutConfig.unitHeight.toPx() }
    var meshCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var ghostBounds by remember { mutableStateOf<FloatArray?>(null) }
    var collidingWidgetIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val isGhostBlocked = collidingWidgetIds.isNotEmpty()

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(pageIndex, preferences.lockLayout, unitWidthPx, unitHeightPx) {
                detectTapGestures(
                    onTap = {
                        if (editingWidgetId != -1) {
                            onEditingWidgetChange(-1)
                        }
                    },
                    onLongPress = { offset ->
                        if (!preferences.lockLayout) {
                            onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                            val row = ((offset.y - layoutConfig.topPadding.toPx()) / unitHeightPx)
                                .coerceIn(0f, (layoutConfig.totalRows - 1f).coerceAtLeast(0f))
                            val col = ((offset.x - layoutConfig.sidePadding.toPx()) / unitWidthPx)
                                .coerceIn(0f, (layoutConfig.totalColumns - 1f).coerceAtLeast(0f))
                            val isRight = offset.x > screenWidthPx * 0.5f
                            val isBottom = offset.y > screenHeightPx * 0.55f
                            val xDp = with(density) {
                                (if (isRight) offset.x - screenWidthPx else offset.x).toDp()
                            }
                            val yDp = with(density) {
                                (if (isBottom) offset.y - screenHeightPx else offset.y).toDp()
                            }
                            onBackgroundLongClick(pageIndex, row, col, DpOffset(xDp, yDp), isRight, isBottom)
                        }
                    }
                )
            }
    ) {
        // Subtle tray outline when actively editing/resizing a widget
        if (editingWidgetId != -1) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = layoutConfig.topPadding,
                        bottom = layoutConfig.bottomPadding,
                        start = layoutConfig.sidePadding,
                        end = layoutConfig.sidePadding
                    ),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.14f),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, fgColor.copy(alpha = 0.2f))
            ) {}
        }

        if (widgets.isEmpty()) {
            // Retain clean centered empty state
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Widgets,
                    contentDescription = null,
                    tint = subtleColor,
                    modifier = Modifier.size(32.dp)
                )
                Text(
                    text = "No widgets on this page",
                    style = MaterialTheme.typography.bodyMedium,
                    color = fgColor.copy(alpha = 0.85f)
                )
                TextButton(onClick = {
                    onHapticFeedback(HapticEngine.HapticType.CLICK)
                    onAddWidgetAt(pageIndex, 0f, 0f)
                }) {
                    Text("Add Widget", color = MaterialTheme.colorScheme.primary)
                }
            }
        } else {
            // Full freeform adaptive grid canvas for widgets
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(
                        width = layoutConfig.actualGridWidth,
                        height = layoutConfig.actualGridHeight
                    )
                    .onGloballyPositioned { meshCoords = it }
            ) {
                // Transparent dismiss scrim during edit mode so tapping anywhere outside the
                // active widget exits edit mode instead of interacting with sibling widgets.
                if (editingWidgetId != -1) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(5f)
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { onEditingWidgetChange(-1) })
                            }
                    )
                }

                // Live ghost shadow during drag/resize — rendered ABOVE sibling widgets (zIndex 8)
                // and turns vivid red when overlapping another widget.
                ghostBounds?.let { b ->
                    val neutralColor = if (isLightWallpaper) Color.Black else Color.White
                    val fillColor = if (isGhostBlocked) {
                        Color(0xFFE53935).copy(alpha = 0.40f)
                    } else {
                        neutralColor.copy(alpha = 0.22f)
                    }
                    val borderColor = if (isGhostBlocked) {
                        Color(0xFFE53935).copy(alpha = 0.90f)
                    } else {
                        neutralColor.copy(alpha = 0.55f)
                    }
                    Box(
                        modifier = Modifier
                            .zIndex(8f)
                            .offset {
                                IntOffset(
                                    (b[1] * unitWidthPx).roundToInt(),
                                    (b[0] * unitHeightPx).roundToInt()
                                )
                            }
                            .size(
                                width = layoutConfig.unitWidth * b[2],
                                height = layoutConfig.unitHeight * b[3]
                            )
                            .padding(4.dp)
                            .background(fillColor, RoundedCornerShape(24.dp))
                            .border(
                                width = if (isGhostBlocked) 2.dp else 1.5.dp,
                                color = borderColor,
                                shape = RoundedCornerShape(24.dp)
                            )
                    )
                }

                widgets.forEach { widget ->
                    key(widget.id) {
                        val isEditing = editingWidgetId == widget.id
                        val isBlocked = isEditing && isGhostBlocked
                        NeoGlideWidgetHost(
                            modifier = Modifier.zIndex(if (isEditing) 10f else 0f),
                            widgetId = widget.id,
                            appWidgetHost = appWidgetHost,
                            appWidgetManager = appWidgetManager,
                            row = widget.row,
                            column = widget.column,
                            spanX = widget.spanX,
                            spanY = widget.spanY,
                            totalColumns = layoutConfig.totalColumns,
                            totalRows = layoutConfig.totalRows,
                            unitWidth = layoutConfig.unitWidth,
                            unitHeight = layoutConfig.unitHeight,
                            isEditing = isEditing,
                            isAnyWidgetEditing = editingWidgetId != -1,
                            isBlocked = isBlocked,
                            isCollidingSibling = !isEditing && (widget.id in collidingWidgetIds),
                            onHapticFeedback = onHapticFeedback,
                            onDragStart = {
                                if (!preferences.lockLayout) {
                                    onWidgetInteractionStart()
                                    onEditingWidgetChange(widget.id)
                                }
                            },
                            onResizeStart = {
                                if (!preferences.lockLayout) {
                                    onWidgetInteractionStart()
                                    onEditingWidgetChange(widget.id)
                                }
                            },
                            onExitEditMode = { onEditingWidgetChange(-1) },
                            onInteractionUpdate = { r, c, sx, sy ->
                                ghostBounds = floatArrayOf(r, c, sx, sy)
                                collidingWidgetIds = onGetCollidingWidgets(widget.id, pageIndex, r, c, sx, sy)
                            },
                            onInteractionEnd = {
                                ghostBounds = null
                                collidingWidgetIds = emptySet()
                            },
                            onLongClick = {
                                if (!preferences.lockLayout) {
                                    onEditingWidgetChange(widget.id)
                                    val meshPos = meshCoords?.positionInWindow() ?: Offset.Zero
                                    val left = meshPos.x + widget.column * unitWidthPx
                                    val right = left + widget.spanX * unitWidthPx
                                    val top = meshPos.y + widget.row * unitHeightPx
                                    val bottom = top + widget.spanY * unitHeightPx
                                    val isRight = ((left + right) / 2f) > (screenWidthPx * 0.5f)
                                    val isBottom = ((top + bottom) / 2f) > (screenHeightPx * 0.5f)
                                    val xDp = with(density) {
                                        (if (isRight) right - screenWidthPx else left).toDp()
                                    }
                                    val yDp = with(density) {
                                        (if (isBottom) (top - screenHeightPx) else bottom).toDp()
                                    } + if (isBottom) (-8).dp else 8.dp
                                    onWidgetLongClick(widget, DpOffset(xDp, yDp), isRight, isBottom)
                                }
                            },
                            onClick = {
                                if (editingWidgetId != -1) {
                                    onEditingWidgetChange(-1)
                                }
                            },
                            onResize = { r, c, sx, sy ->
                                ghostBounds = null
                                collidingWidgetIds = emptySet()
                                onWidgetBoundsChange(widget.id, r, c, sx, sy, layoutConfig.totalRows)
                            }
                        )
                    }
                }
            }
        }
    }
}
