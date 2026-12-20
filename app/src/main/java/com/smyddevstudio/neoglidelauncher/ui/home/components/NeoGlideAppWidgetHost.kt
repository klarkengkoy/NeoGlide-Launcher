package com.smyddevstudio.neoglidelauncher.ui.home.components

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Custom AppWidgetHostView that:
 * 1. Reliably detects long-presses over interactive third-party widgets without breaking normal
 *    taps or vertical widget scrolling.
 * 2. Lets the user immediately drag the widget after long-pressing, or release without moving to
 *    open the context menu.
 * 3. Blocks child widget touches during edit mode so tapping a sibling widget exits edit mode
 *    instead of accidentally launching that widget's app.
 */
class NeoGlideAppWidgetHostView(context: Context) : AppWidgetHostView(context) {

    var blockChildTouches: Boolean = false
    var onBlockedTap: (() -> Unit)? = null

    var onLongPressStart: ((localX: Float, localY: Float) -> Unit)? = null
    var onLongPressDragStart: (() -> Unit)? = null
    var onLongPressDragMove: ((dx: Float, dy: Float) -> Unit)? = null
    var onLongPressDragEnd: ((dx: Float, dy: Float) -> Unit)? = null
    var onLongPressTapRelease: (() -> Unit)? = null
    var onLongPressCancel: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val dragConfirmSlopPx = (10f * resources.displayMetrics.density).coerceAtLeast(touchSlop.toFloat())
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private var downRawX = 0f
    private var downRawY = 0f
    private var downLocalX = 0f
    private var downLocalY = 0f
    private var hasPerformedLongPress = false
    private var isDraggingAfterLongPress = false

    private val longPressRunnable = Runnable {
        hasPerformedLongPress = true
        isDraggingAfterLongPress = false
        parent?.requestDisallowInterceptTouchEvent(true)
        onLongPressStart?.invoke(downLocalX, downLocalY)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (blockChildTouches) {
            removeCallbacks(longPressRunnable)
            return true
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                downLocalX = ev.x
                downLocalY = ev.y
                hasPerformedLongPress = false
                isDraggingAfterLongPress = false
                removeCallbacks(longPressRunnable)
                postDelayed(longPressRunnable, longPressTimeout)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!hasPerformedLongPress) {
                    if (abs(ev.rawX - downRawX) > touchSlop || abs(ev.rawY - downRawY) > touchSlop) {
                        removeCallbacks(longPressRunnable)
                    }
                } else {
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                if (hasPerformedLongPress) {
                    finishLongPressUp(ev.rawX - downRawX, ev.rawY - downRawY)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                if (hasPerformedLongPress) {
                    resetLongPressState()
                    return true
                }
            }
        }
        return if (hasPerformedLongPress) true else super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (blockChildTouches) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(ev.rawX - downRawX) <= touchSlop && abs(ev.rawY - downRawY) <= touchSlop) {
                        performClick()
                        onBlockedTap?.invoke()
                    }
                }
            }
            return true
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Keep receiving MOVE/UP on non-clickable widgets; HorizontalPager can still
                // intercept horizontal swipes until longPressRunnable calls requestDisallowIntercept.
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!hasPerformedLongPress) {
                    if (abs(ev.rawX - downRawX) > touchSlop || abs(ev.rawY - downRawY) > touchSlop) {
                        removeCallbacks(longPressRunnable)
                    }
                } else {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (!isDraggingAfterLongPress && hypot(dx, dy) > dragConfirmSlopPx) {
                        isDraggingAfterLongPress = true
                        onLongPressDragStart?.invoke()
                    }
                    if (isDraggingAfterLongPress) {
                        onLongPressDragMove?.invoke(dx, dy)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                if (hasPerformedLongPress) {
                    finishLongPressUp(ev.rawX - downRawX, ev.rawY - downRawY)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                if (hasPerformedLongPress) {
                    resetLongPressState()
                }
            }
        }
        return true
    }

    private fun finishLongPressUp(dx: Float, dy: Float) {
        val dragged = isDraggingAfterLongPress
        hasPerformedLongPress = false
        isDraggingAfterLongPress = false
        parent?.requestDisallowInterceptTouchEvent(false)
        if (dragged) {
            onLongPressDragEnd?.invoke(dx, dy)
        } else {
            onLongPressTapRelease?.invoke()
        }
    }

    private fun resetLongPressState() {
        hasPerformedLongPress = false
        isDraggingAfterLongPress = false
        parent?.requestDisallowInterceptTouchEvent(false)
        onLongPressCancel?.invoke()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPressRunnable)
        super.onDetachedFromWindow()
    }
}

class NeoGlideAppWidgetHost(
    context: Context,
    hostId: Int
) : AppWidgetHost(context, hostId) {
    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?
    ): AppWidgetHostView {
        return NeoGlideAppWidgetHostView(context)
    }
}
