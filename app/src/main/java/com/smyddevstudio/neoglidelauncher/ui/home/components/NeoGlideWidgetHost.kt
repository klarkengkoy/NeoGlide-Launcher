package com.smyddevstudio.neoglidelauncher.ui.home.components

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.smyddevstudio.neoglidelauncher.ui.layout.LayoutManager
import com.smyddevstudio.neoglidelauncher.ui.utils.system.HapticEngine
import kotlin.math.roundToInt

enum class Handle { NONE, TOP, BOTTOM, LEFT, RIGHT, MOVE }

private data class WidgetBounds(
    val row: Float,
    val col: Float,
    val spanX: Float,
    val spanY: Float,
)

@Composable
fun NeoGlideWidgetHost(
    modifier: Modifier = Modifier,
    widgetId: Int,
    appWidgetHost: AppWidgetHost,
    appWidgetManager: AppWidgetManager,
    row: Float,
    column: Float,
    spanX: Float,
    spanY: Float,
    totalColumns: Float = 5f,
    totalRows: Float = 10f,
    unitWidth: Dp,
    unitHeight: Dp,
    isEditing: Boolean,
    isAnyWidgetEditing: Boolean = false,
    isBlocked: Boolean = false,
    isCollidingSibling: Boolean = false,
    onHapticFeedback: (HapticEngine.HapticType) -> Unit = {},
    onDragStart: () -> Unit = {},
    onResizeStart: () -> Unit = {},
    onLongClick: () -> Unit = {},
    onClick: () -> Unit = {},
    onExitEditMode: () -> Unit = {},
    onInteractionUpdate: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onInteractionEnd: () -> Unit = {},
    onResize: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    content: @Composable (() -> Unit)? = null
) {
    val widgetInfo = remember(widgetId) {
        try {
            appWidgetManager.getAppWidgetInfo(widgetId)
        } catch (_: Exception) {
            null
        }
    }
    val density = LocalDensity.current
    val unitWidthPx = with(density) { unitWidth.toPx() }
    val unitHeightPx = with(density) { unitHeight.toPx() }

    val currentOnResize by rememberUpdatedState(onResize)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnResizeStart by rememberUpdatedState(onResizeStart)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentOnExitEditMode by rememberUpdatedState(onExitEditMode)
    val currentOnInteractionUpdate by rememberUpdatedState(onInteractionUpdate)
    val currentOnInteractionEnd by rememberUpdatedState(onInteractionEnd)
    val currentIsEditing by rememberUpdatedState(isEditing)
    val currentIsAnyWidgetEditing by rememberUpdatedState(isAnyWidgetEditing)
    val currentRow by rememberUpdatedState(row)
    val currentCol by rememberUpdatedState(column)
    val currentSpanX by rememberUpdatedState(spanX)
    val currentSpanY by rememberUpdatedState(spanY)

    var activeHandle by remember { mutableStateOf(Handle.NONE) }
    var dragDeltaX by remember { mutableFloatStateOf(0f) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }

    var initialSnapshot by remember { mutableStateOf<WidgetBounds?>(null) }
    var grabPoint by remember { mutableStateOf(Offset.Zero) }

    var lastSnappedRow by remember { mutableFloatStateOf(row) }
    var lastSnappedCol by remember { mutableFloatStateOf(column) }
    var lastSnappedSpanX by remember { mutableFloatStateOf(spanX) }
    var lastSnappedSpanY by remember { mutableFloatStateOf(spanY) }

    var accumulatedDrag by remember { mutableStateOf(Offset.Zero) }
    var isDragConfirmed by remember { mutableStateOf(false) }

    // Keep snapped preview in sync with persisted DB bounds when idle (fixes stale size on rejected resize)
    LaunchedEffect(row, column, spanX, spanY, activeHandle) {
        if (activeHandle == Handle.NONE) {
            lastSnappedRow = row
            lastSnappedCol = column
            lastSnappedSpanX = spanX
            lastSnappedSpanY = spanY
        }
    }

    val elevation by animateDpAsState(
        targetValue = if (activeHandle != Handle.NONE) 16.dp else if (isEditing) 8.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "widgetElevation"
    )

    val liftScale by animateFloatAsState(
        targetValue = if (activeHandle == Handle.MOVE) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "widgetLiftScale"
    )
    val showCollisionHighlight = isBlocked || isCollidingSibling

    val visualRect = remember(row, column, spanX, spanY, dragDeltaX, dragDeltaY, activeHandle, initialSnapshot) {
        val base = initialSnapshot ?: WidgetBounds(row, column, spanX, spanY)

        var r = base.row
        var c = base.col
        var sx = base.spanX
        var sy = base.spanY

        when (activeHandle) {
            Handle.TOP -> {
                val dy = dragDeltaY / unitHeightPx
                val clampedDy = dy.coerceIn(-base.row, base.spanY - 0.5f)
                r = base.row + clampedDy
                sy = base.spanY - clampedDy
            }
            Handle.BOTTOM -> {
                val dy = dragDeltaY / unitHeightPx
                sy = (base.spanY + dy).coerceIn(0.5f, totalRows - base.row)
            }
            Handle.LEFT -> {
                val dx = dragDeltaX / unitWidthPx
                val clampedDx = dx.coerceIn(-base.col, base.spanX - 0.5f)
                c = base.col + clampedDx
                sx = base.spanX - clampedDx
            }
            Handle.RIGHT -> {
                val dx = dragDeltaX / unitWidthPx
                sx = (base.spanX + dx).coerceIn(0.5f, totalColumns - base.col)
            }
            Handle.MOVE -> {
                val dx = dragDeltaX / unitWidthPx
                val dy = dragDeltaY / unitHeightPx
                c = (base.col + dx).coerceIn(0f, (totalColumns - base.spanX).coerceAtLeast(0f))
                r = (base.row + dy).coerceIn(0f, (totalRows - base.spanY).coerceAtLeast(0f))
            }
            Handle.NONE -> {}
        }
        floatArrayOf(r, c, sx, sy)
    }

    LaunchedEffect(visualRect, activeHandle) {
        if (activeHandle != Handle.NONE) {
            val snapFactor = LayoutManager.SNAP_FACTOR
            val finalRow = ((visualRect[0]) * snapFactor).roundToInt() / snapFactor
            val finalCol = ((visualRect[1]) * snapFactor).roundToInt() / snapFactor
            val finalSpanX = (visualRect[2] * snapFactor).roundToInt() / snapFactor
            val finalSpanY = (visualRect[3] * snapFactor).roundToInt() / snapFactor

            if (finalRow != lastSnappedRow || finalCol != lastSnappedCol ||
                finalSpanX != lastSnappedSpanX || finalSpanY != lastSnappedSpanY) {
                onHapticFeedback(HapticEngine.HapticType.GRID_SNAP)
                lastSnappedRow = finalRow
                lastSnappedCol = finalCol
                lastSnappedSpanX = finalSpanX
                lastSnappedSpanY = finalSpanY
            }

            currentOnInteractionUpdate(finalRow, finalCol, finalSpanX, finalSpanY)
        }
    }

    Box(
        modifier = modifier
            .offset(
                x = unitWidth * visualRect[1],
                y = unitHeight * visualRect[0]
            )
            .width(unitWidth * visualRect[2])
            .height(unitHeight * visualRect[3])
            .zIndex(if (isEditing || liftScale < 1f) 10f else 0f)
            .graphicsLayer {
                scaleX = liftScale
                scaleY = liftScale
                transformOrigin = TransformOrigin.Center
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .shadow(
                    elevation = elevation,
                    shape = RoundedCornerShape(28.dp),
                    spotColor = Color.Black.copy(alpha = 0.5f)
                )
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onClick() },
                        onLongPress = { /* Consume to prevent background long-press */ }
                    )
                }
                .then(
                    if (showCollisionHighlight) {
                        Modifier.border(2.5.dp, Color(0xFFE53935), RoundedCornerShape(28.dp))
                    } else if (isEditing) {
                        Modifier.border(2.dp, Color.White, RoundedCornerShape(28.dp))
                    } else Modifier
                )
                .pointerInput(widgetId, isEditing) {
                    if (!isEditing) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { offset ->
                                onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                                accumulatedDrag = Offset.Zero
                                isDragConfirmed = false
                                grabPoint = offset
                                initialSnapshot = WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                                lastSnappedRow = currentRow
                                lastSnappedCol = currentCol
                                lastSnappedSpanX = currentSpanX
                                lastSnappedSpanY = currentSpanY
                            },
                            onDragEnd = {
                                if (isDragConfirmed) {
                                    onHapticFeedback(HapticEngine.HapticType.DRAG_END)
                                    val base = initialSnapshot ?: WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                                    val snapFactor = LayoutManager.SNAP_FACTOR
                                    val finalRow = ((base.row + dragDeltaY / unitHeightPx) * snapFactor).roundToInt() / snapFactor
                                    val finalCol = ((base.col + dragDeltaX / unitWidthPx) * snapFactor).roundToInt() / snapFactor

                                    currentOnResize(
                                        finalRow.coerceIn(0f, (totalRows - base.spanY).coerceAtLeast(0f)),
                                        finalCol.coerceIn(0f, (totalColumns - base.spanX).coerceAtLeast(0f)),
                                        base.spanX,
                                        base.spanY
                                    )
                                } else {
                                    currentOnLongClick()
                                }
                                onInteractionEnd()
                                activeHandle = Handle.NONE
                                dragDeltaX = 0f
                                dragDeltaY = 0f
                                initialSnapshot = null
                                isDragConfirmed = false
                            },
                            onDragCancel = {
                                onInteractionEnd()
                                activeHandle = Handle.NONE
                                dragDeltaX = 0f
                                dragDeltaY = 0f
                                initialSnapshot = null
                                isDragConfirmed = false
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                accumulatedDrag += dragAmount
                                dragDeltaX += dragAmount.x
                                dragDeltaY += dragAmount.y

                                if (!isDragConfirmed && accumulatedDrag.getDistance() > with(density) { 10.dp.toPx() }) {
                                    isDragConfirmed = true
                                    onHapticFeedback(HapticEngine.HapticType.DRAG_START)
                                    if (!currentIsEditing) {
                                        currentOnDragStart()
                                    }
                                    activeHandle = Handle.MOVE
                                }
                            }
                        )
                    }
                }
        ) {
            if (widgetInfo != null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AndroidView(
                        factory = { context ->
                            try {
                                appWidgetHost.createView(context, widgetId, widgetInfo).apply {
                                    setAppWidget(widgetId, widgetInfo)
                                    setPadding(0, 0, 0, 0)

                                    if (this is NeoGlideAppWidgetHostView) {
                                        blockChildTouches = currentIsAnyWidgetEditing && !currentIsEditing
                                        onBlockedTap = { currentOnExitEditMode() }
                                        onLongPressStart = { localX, localY ->
                                            if (!currentIsEditing) {
                                                onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                                                grabPoint = Offset(localX, localY)
                                                initialSnapshot = WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                                                dragDeltaX = 0f
                                                dragDeltaY = 0f
                                                lastSnappedRow = currentRow
                                                lastSnappedCol = currentCol
                                                lastSnappedSpanX = currentSpanX
                                                lastSnappedSpanY = currentSpanY
                                                isDragConfirmed = false
                                            }
                                        }
                                        onLongPressDragStart = {
                                            isDragConfirmed = true
                                            onHapticFeedback(HapticEngine.HapticType.DRAG_START)
                                            currentOnDragStart()
                                            activeHandle = Handle.MOVE
                                        }
                                        onLongPressDragMove = { dx, dy ->
                                            dragDeltaX = dx
                                            dragDeltaY = dy
                                        }
                                        onLongPressDragEnd = { dx, dy ->
                                            onHapticFeedback(HapticEngine.HapticType.DRAG_END)
                                            val base = initialSnapshot ?: WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                                            val snapFactor = LayoutManager.SNAP_FACTOR
                                            val finalRow = ((base.row + dy / unitHeightPx) * snapFactor).roundToInt() / snapFactor
                                            val finalCol = ((base.col + dx / unitWidthPx) * snapFactor).roundToInt() / snapFactor
                                            currentOnResize(
                                                finalRow.coerceIn(0f, (totalRows - base.spanY).coerceAtLeast(0f)),
                                                finalCol.coerceIn(0f, (totalColumns - base.spanX).coerceAtLeast(0f)),
                                                base.spanX,
                                                base.spanY
                                            )
                                            currentOnInteractionEnd()
                                            activeHandle = Handle.NONE
                                            dragDeltaX = 0f
                                            dragDeltaY = 0f
                                            initialSnapshot = null
                                            isDragConfirmed = false
                                        }
                                        onLongPressTapRelease = {
                                            if (!currentIsEditing) {
                                                currentOnLongClick()
                                            }
                                            currentOnInteractionEnd()
                                            activeHandle = Handle.NONE
                                            dragDeltaX = 0f
                                            dragDeltaY = 0f
                                            initialSnapshot = null
                                            isDragConfirmed = false
                                        }
                                        onLongPressCancel = {
                                            currentOnInteractionEnd()
                                            activeHandle = Handle.NONE
                                            dragDeltaX = 0f
                                            dragDeltaY = 0f
                                            initialSnapshot = null
                                            isDragConfirmed = false
                                        }
                                    }

                                    val snapFactor = LayoutManager.SNAP_FACTOR
                                    val snapW = (lastSnappedSpanX * snapFactor).roundToInt() / snapFactor
                                    val snapH = (lastSnappedSpanY * snapFactor).roundToInt() / snapFactor
                                    val w = ((unitWidth * snapW) - 8.dp).value.toInt().coerceAtLeast(1)
                                    val h = ((unitHeight * snapH) - 8.dp).value.toInt().coerceAtLeast(1)
                                    tag = w to h
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        updateAppWidgetSize(Bundle(), listOf(SizeF(w.toFloat(), h.toFloat())))
                                    } else {
                                        @Suppress("DEPRECATION")
                                        updateAppWidgetSize(null, w, h, w, h)
                                    }
                                }
                            } catch (_: Exception) {
                                android.widget.TextView(context).apply {
                                    text = "Widget unavailable"
                                    setTextColor(android.graphics.Color.WHITE)
                                    gravity = android.view.Gravity.CENTER
                                }
                            }
                        },
                        update = { view ->
                            if (view is NeoGlideAppWidgetHostView) {
                                view.blockChildTouches = currentIsAnyWidgetEditing && !currentIsEditing
                                view.onBlockedTap = { currentOnExitEditMode() }
                                view.onLongPressStart = { localX, localY ->
                                    if (!currentIsEditing) {
                                        onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                                        grabPoint = Offset(localX, localY)
                                        initialSnapshot = WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                                        dragDeltaX = 0f
                                        dragDeltaY = 0f
                                        lastSnappedRow = currentRow
                                        lastSnappedCol = currentCol
                                        lastSnappedSpanX = currentSpanX
                                        lastSnappedSpanY = currentSpanY
                                        isDragConfirmed = false
                                    }
                                }
                                view.onLongPressDragStart = {
                                    isDragConfirmed = true
                                    onHapticFeedback(HapticEngine.HapticType.DRAG_START)
                                    currentOnDragStart()
                                    activeHandle = Handle.MOVE
                                }
                                view.onLongPressDragMove = { dx, dy ->
                                    dragDeltaX = dx
                                    dragDeltaY = dy
                                }
                                view.onLongPressDragEnd = { dx, dy ->
                                    onHapticFeedback(HapticEngine.HapticType.DRAG_END)
                                    val base = initialSnapshot ?: WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                                    val snapFactor = LayoutManager.SNAP_FACTOR
                                    val finalRow = ((base.row + dy / unitHeightPx) * snapFactor).roundToInt() / snapFactor
                                    val finalCol = ((base.col + dx / unitWidthPx) * snapFactor).roundToInt() / snapFactor
                                    currentOnResize(
                                        finalRow.coerceIn(0f, (totalRows - base.spanY).coerceAtLeast(0f)),
                                        finalCol.coerceIn(0f, (totalColumns - base.spanX).coerceAtLeast(0f)),
                                        base.spanX,
                                        base.spanY
                                    )
                                    currentOnInteractionEnd()
                                    activeHandle = Handle.NONE
                                    dragDeltaX = 0f
                                    dragDeltaY = 0f
                                    initialSnapshot = null
                                    isDragConfirmed = false
                                }
                                view.onLongPressTapRelease = {
                                    if (!currentIsEditing) {
                                        currentOnLongClick()
                                    }
                                    currentOnInteractionEnd()
                                    activeHandle = Handle.NONE
                                    dragDeltaX = 0f
                                    dragDeltaY = 0f
                                    initialSnapshot = null
                                    isDragConfirmed = false
                                }
                                view.onLongPressCancel = {
                                    currentOnInteractionEnd()
                                    activeHandle = Handle.NONE
                                    dragDeltaX = 0f
                                    dragDeltaY = 0f
                                    initialSnapshot = null
                                    isDragConfirmed = false
                                }
                            }
                            if (view is android.appwidget.AppWidgetHostView) {
                                try {
                                    val snapFactor = LayoutManager.SNAP_FACTOR
                                    val snapW = (lastSnappedSpanX * snapFactor).roundToInt() / snapFactor
                                    val snapH = (lastSnappedSpanY * snapFactor).roundToInt() / snapFactor

                                    val w = ((unitWidth * snapW) - 8.dp).value.toInt().coerceAtLeast(1)
                                    val h = ((unitHeight * snapH) - 8.dp).value.toInt().coerceAtLeast(1)

                                    if (view.tag != w to h) {
                                        view.tag = w to h
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            view.updateAppWidgetSize(Bundle(), listOf(SizeF(w.toFloat(), h.toFloat())))
                                        } else {
                                            @Suppress("DEPRECATION")
                                            view.updateAppWidgetSize(null, w, h, w, h)
                                        }
                                    }
                                } catch (_: Exception) {
                                }
                            }
                        },
                        modifier = Modifier
                            .size(unitWidth * lastSnappedSpanX, unitHeight * lastSnappedSpanY)
                            .clip(RoundedCornerShape(24.dp))
                            .graphicsLayer { alpha = if (showCollisionHighlight && !isEditing) 0.72f else 1f }
                    )
                }
            }
else if (content != null) {
                content()
            }

            if (showCollisionHighlight) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFE53935).copy(alpha = 0.24f), RoundedCornerShape(24.dp))
                )
            }

            if (isEditing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Transparent)
                        .pointerInput(widgetId) {
                            detectTapGestures(onTap = { /* consume */ })
                        }
                        .pointerInput(widgetId) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    currentOnDragStart()
                                    accumulatedDrag = Offset.Zero
                                    isDragConfirmed = false
                                    grabPoint = offset
                                    initialSnapshot = WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                                    lastSnappedRow = currentRow
                                    lastSnappedCol = currentCol
                                    lastSnappedSpanX = currentSpanX
                                    lastSnappedSpanY = currentSpanY
                                },
                                onDragEnd = {
                                    if (isDragConfirmed) {
                                        val base = initialSnapshot ?: WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                                        val snapFactor = LayoutManager.SNAP_FACTOR
                                        val finalRow = ((base.row + dragDeltaY / unitHeightPx) * snapFactor).roundToInt() / snapFactor
                                        val finalCol = ((base.col + dragDeltaX / unitWidthPx) * snapFactor).roundToInt() / snapFactor

                                        currentOnResize(
                                            finalRow.coerceIn(0f, (totalRows - base.spanY).coerceAtLeast(0f)),
                                            finalCol.coerceIn(0f, (totalColumns - base.spanX).coerceAtLeast(0f)),
                                            base.spanX,
                                            base.spanY
                                        )
                                    }
                                    currentOnInteractionEnd()
                                    activeHandle = Handle.NONE
                                    dragDeltaX = 0f
                                    dragDeltaY = 0f
                                    initialSnapshot = null
                                    isDragConfirmed = false
                                },
                                onDragCancel = {
                                    currentOnInteractionEnd()
                                    activeHandle = Handle.NONE
                                    dragDeltaX = 0f
                                    dragDeltaY = 0f
                                    initialSnapshot = null
                                    isDragConfirmed = false
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    accumulatedDrag += dragAmount
                                    dragDeltaX += dragAmount.x
                                    dragDeltaY += dragAmount.y

                                    if (!isDragConfirmed && accumulatedDrag.getDistance() > with(density) { 5.dp.toPx() }) {
                                        isDragConfirmed = true
                                        onHapticFeedback(HapticEngine.HapticType.DRAG_START)
                                        activeHandle = Handle.MOVE
                                    }
                                }
                            )
                        }
                )

                // TOP HANDLE
                ResizeHandle(Alignment.TopCenter, Modifier.align(Alignment.TopCenter).zIndex(2f), unitWidth, unitHeight, visualRect, activeHandle == Handle.TOP) { h, d, e ->
                    if (e) {
                        val base = initialSnapshot ?: WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                        val snapFactor = LayoutManager.SNAP_FACTOR
                        val finalSpanY = ((base.spanY - dragDeltaY / unitHeightPx) * snapFactor).roundToInt() / snapFactor
                        val clampedSpanY = finalSpanY.coerceIn(0.5f, (base.row + base.spanY))
                        val adjustedRow = (base.row + base.spanY - clampedSpanY).coerceAtLeast(0f)
                        currentOnResize(adjustedRow, base.col, base.spanX, clampedSpanY)
                        currentOnInteractionEnd()
                        activeHandle = Handle.NONE; dragDeltaY = 0f; initialSnapshot = null
                    } else {
                        if (activeHandle == Handle.NONE) { 
                            onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                            currentOnResizeStart()
                            activeHandle = h
                            initialSnapshot = WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                            lastSnappedRow = currentRow
                            lastSnappedCol = currentCol
                            lastSnappedSpanX = currentSpanX
                            lastSnappedSpanY = currentSpanY
                        }
                        dragDeltaY += d.y
                    }
                }

                // BOTTOM HANDLE
                ResizeHandle(Alignment.BottomCenter, Modifier.align(Alignment.BottomCenter).zIndex(2f), unitWidth, unitHeight, visualRect, activeHandle == Handle.BOTTOM) { h, d, e ->
                    if (e) {
                        val base = initialSnapshot ?: WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                        val snapFactor = LayoutManager.SNAP_FACTOR
                        val finalSpanY = ((base.spanY + dragDeltaY / unitHeightPx) * snapFactor).roundToInt() / snapFactor
                        val clampedSpanY = finalSpanY.coerceIn(0.5f, (totalRows - base.row))
                        currentOnResize(base.row, base.col, base.spanX, clampedSpanY)
                        currentOnInteractionEnd()
                        activeHandle = Handle.NONE; dragDeltaY = 0f; initialSnapshot = null
                    } else {
                        if (activeHandle == Handle.NONE) {
                            onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                            currentOnResizeStart()
                            activeHandle = h
                            initialSnapshot = WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                            lastSnappedRow = currentRow
                            lastSnappedCol = currentCol
                            lastSnappedSpanX = currentSpanX
                            lastSnappedSpanY = currentSpanY
                        }
                        dragDeltaY += d.y
                    }
                }

                // LEFT HANDLE
                ResizeHandle(Alignment.CenterStart, Modifier.align(Alignment.CenterStart).zIndex(2f), unitWidth, unitHeight, visualRect, activeHandle == Handle.LEFT) { h, d, e ->
                    if (e) {
                        val base = initialSnapshot ?: WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                        val snapFactor = LayoutManager.SNAP_FACTOR
                        val finalSpanX = ((base.spanX - dragDeltaX / unitWidthPx) * snapFactor).roundToInt() / snapFactor
                        val clampedSpanX = finalSpanX.coerceIn(0.5f, (base.col + base.spanX))
                        val adjustedCol = (base.col + base.spanX - clampedSpanX).coerceAtLeast(0f)
                        currentOnResize(base.row, adjustedCol, clampedSpanX, base.spanY)
                        currentOnInteractionEnd()
                        activeHandle = Handle.NONE; dragDeltaX = 0f; initialSnapshot = null
                    } else {
                        if (activeHandle == Handle.NONE) {
                            onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                            currentOnResizeStart()
                            activeHandle = h
                            initialSnapshot = WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                            lastSnappedRow = currentRow
                            lastSnappedCol = currentCol
                            lastSnappedSpanX = currentSpanX
                            lastSnappedSpanY = currentSpanY
                        }
                        dragDeltaX += d.x
                    }
                }

                // RIGHT HANDLE
                ResizeHandle(Alignment.CenterEnd, Modifier.align(Alignment.CenterEnd).zIndex(2f), unitWidth, unitHeight, visualRect, activeHandle == Handle.RIGHT) { h, d, e ->
                    if (e) {
                        val base = initialSnapshot ?: WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                        val snapFactor = LayoutManager.SNAP_FACTOR
                        val finalSpanX = ((base.spanX + dragDeltaX / unitWidthPx) * snapFactor).roundToInt() / snapFactor
                        val clampedSpanX = finalSpanX.coerceIn(0.5f, (totalColumns - base.col))
                        currentOnResize(base.row, base.col, clampedSpanX, base.spanY)
                        currentOnInteractionEnd()
                        activeHandle = Handle.NONE; dragDeltaX = 0f; initialSnapshot = null
                    } else {
                        if (activeHandle == Handle.NONE) {
                            onHapticFeedback(HapticEngine.HapticType.LONG_PRESS)
                            currentOnResizeStart()
                            activeHandle = h
                            initialSnapshot = WidgetBounds(currentRow, currentCol, currentSpanX, currentSpanY)
                            lastSnappedRow = currentRow
                            lastSnappedCol = currentCol
                            lastSnappedSpanX = currentSpanX
                            lastSnappedSpanY = currentSpanY
                        }
                        dragDeltaX += d.x
                    }
                }
            }
        }
    }
}

@Composable
fun BoxScope.ResizeHandle(
    alignment: Alignment,
    modifier: Modifier,
    unitWidth: Dp,
    unitHeight: Dp,
    visualRect: FloatArray,
    isActive: Boolean,
    onDrag: (Handle, Offset, Boolean) -> Unit
) {
    val handle = when(alignment) {
        Alignment.TopCenter -> Handle.TOP
        Alignment.BottomCenter -> Handle.BOTTOM
        Alignment.CenterStart -> Handle.LEFT
        Alignment.CenterEnd -> Handle.RIGHT
        else -> Handle.NONE
    }

    val isHorizontal = handle == Handle.LEFT || handle == Handle.RIGHT
    // Constrain handle length to 40% of the span or 48dp minimum, ensuring corner space
    val handleLength = if (isHorizontal) {
        (unitHeight * visualRect[3] * 0.4f).coerceAtLeast(48.dp)
    } else {
        (unitWidth * visualRect[2] * 0.4f).coerceAtLeast(48.dp)
    }

    val currentOnDrag by rememberUpdatedState(onDrag)

    Box(
        modifier = modifier
            .size(
                width = if (isHorizontal) 32.dp else handleLength,
                height = if (isHorizontal) handleLength else 32.dp
            )
            .pointerInput(handle) {
                detectDragGestures(
                    onDragEnd = { currentOnDrag(handle, Offset.Zero, true) },
                    onDragCancel = { currentOnDrag(handle, Offset.Zero, true) },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        currentOnDrag(handle, dragAmount, false)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.size(width = if (isHorizontal) 6.dp else handleLength, height = if (isHorizontal) handleLength else 6.dp),
            shape = CircleShape,
            color = if (isActive) MaterialTheme.colorScheme.primary else Color.White,
            shadowElevation = 2.dp
        ) {}
    }
}
