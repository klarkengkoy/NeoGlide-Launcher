package com.smyddevstudio.neoglidelauncher.ui.home.glide

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smyddevstudio.neoglidelauncher.domain.model.AppCategory
import com.smyddevstudio.neoglidelauncher.ui.utils.icons.toIcon
import com.smyddevstudio.neoglidelauncher.ui.utils.system.HapticEngine
import com.smyddevstudio.neoglidelauncher.ui.utils.system.LocalWallpaperIsLight
import kotlin.math.abs
import kotlin.math.exp

enum class EdgeSliderMode {
    ALPHABET,
    CATEGORIES
}

/**
 * Locale-native index bucket for the edge slider, backed by Android ICU AlphabeticIndex.
 */
data class IndexBucket(
    val key: String,
    val label: String,
    val order: Int = 0
) {
    companion object {
        const val KEY_OTHER = "#"
    }
}

sealed class CategorySliderItem {
    data class Single(val category: AppCategory) : CategorySliderItem()
    data class Overflow(val categories: List<AppCategory>) : CategorySliderItem()
}

/**
 * Containerless right-edge vertical slider with wide Gaussian wave-bend physics:
 * - Padded away from the physical right edge for comfortable thumb reach & fewer Back clashes.
 * - Letters or smart category icons curve 78dp leftward so the thumb never blocks the active item.
 * - Height-aware compression turns dense intermediate letters into compact dots on short screens,
 *   and collapses excess categories into a "More" overflow bucket.
 * - Bottom order: Mode toggle (A–Z / Grid) above Favorites (★) at the very bottom.
 */
@Composable
fun WaveEdgeSlider(
    mode: EdgeSliderMode,
    buckets: List<IndexBucket>,
    categories: List<AppCategory>,
    selectedBucketKey: String?,
    selectedCategory: AppCategory?,
    isOverflowCategorySelected: Boolean,
    onSelectBucket: (IndexBucket) -> Unit,
    onSelectCategoryItem: (CategorySliderItem) -> Unit,
    onSelectFavorites: () -> Unit,
    onToggleMode: () -> Unit,
    onHapticFeedback: (HapticEngine.HapticType) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightWallpaper = LocalWallpaperIsLight.current
    val baseColor = if (isLightWallpaper) Color(0xFF141820) else Color.White
    val accentColor = if (isLightWallpaper) Color(0xFF0B57D0) else Color(0xFFA8D8FF)
    val shadowColor = if (isLightWallpaper) Color.White.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.55f)
    val textShadow = remember(shadowColor) {
        Shadow(color = shadowColor, offset = Offset(0f, 1.5f), blurRadius = 6f)
    }

    val density = LocalDensity.current
    val sigmaPx = with(density) { 56.dp.toPx() }
    val maxShiftPx = with(density) { 78.dp.toPx() }
    val flickThresholdPx = with(density) { 32.dp.toPx() }

    var isScrubbing by remember { mutableStateOf(false) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    var lastTriggeredIndex by remember(mode) { mutableIntStateOf(-1) }
    val itemCenters = remember(mode, buckets.size, categories.size) {
        mutableStateMapOf<Int, Float>()
    }

    Column(
        modifier = modifier
            .width(64.dp)
            .padding(end = 16.dp)
            .graphicsLayer { clip = false },
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.Bottom
    ) {
        // Height-aware vertical wave-bending track
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f, fill = true)
                .width(64.dp)
                .graphicsLayer { clip = false }
        ) {
            val maxVisibleAlphaLabels = (maxHeight / 15.dp).toInt().coerceAtLeast(8)
            val maxCategorySlots = (maxHeight / 28.dp).toInt().coerceAtLeast(5)

            val categoryItems = remember(categories, maxCategorySlots) {
                if (categories.size <= maxCategorySlots) {
                    categories.map { CategorySliderItem.Single(it) }
                } else {
                    val visibleCount = (maxCategorySlots - 1).coerceAtLeast(1)
                    categories.take(visibleCount).map { CategorySliderItem.Single(it) } +
                        CategorySliderItem.Overflow(categories.drop(visibleCount))
                }
            }

            val itemCount = if (mode == EdgeSliderMode.ALPHABET) buckets.size else categoryItems.size
            val showDotCompression = mode == EdgeSliderMode.ALPHABET && buckets.size > maxVisibleAlphaLabels
            val labelStep = if (showDotCompression) {
                ((buckets.size - 1).toFloat() / (maxVisibleAlphaLabels - 1).coerceAtLeast(1)).coerceAtLeast(1.5f)
            } else {
                1f
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { clip = false }
                    .systemGestureExclusion()
                    .pointerInput(mode, buckets, categoryItems) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startPos = down.position
                            var flicked = false
                            isScrubbing = true
                            pointerY = startPos.y

                            fun triggerClosest(y: Float) {
                                if (itemCenters.isEmpty()) return
                                var closestIdx = -1
                                var closestDist = Float.MAX_VALUE
                                for ((idx, center) in itemCenters) {
                                    val dist = abs(center - y)
                                    if (dist < closestDist) {
                                        closestDist = dist
                                        closestIdx = idx
                                    }
                                }
                                if (closestIdx != -1 && closestIdx != lastTriggeredIndex) {
                                    lastTriggeredIndex = closestIdx
                                    onHapticFeedback(HapticEngine.HapticType.GRID_SNAP)
                                    if (mode == EdgeSliderMode.ALPHABET && closestIdx in buckets.indices) {
                                        onSelectBucket(buckets[closestIdx])
                                    } else if (mode == EdgeSliderMode.CATEGORIES && closestIdx in categoryItems.indices) {
                                        onSelectCategoryItem(categoryItems[closestIdx])
                                    }
                                }
                            }

                            triggerClosest(startPos.y)

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        break
                                    }
                                    change.consume()
                                    val pos = change.position
                                    val dx = startPos.x - pos.x
                                    val dy = abs(pos.y - startPos.y)

                                    if (!flicked && dx > flickThresholdPx && dx > dy * 1.4f) {
                                        flicked = true
                                        onHapticFeedback(HapticEngine.HapticType.TOGGLE)
                                        onToggleMode()
                                        break
                                    }

                                    pointerY = pos.y
                                    triggerClosest(pos.y)
                                }
                            } finally {
                                isScrubbing = false
                                lastTriggeredIndex = -1
                            }
                        }
                    },
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.SpaceEvenly
            ) {
                for (index in 0 until itemCount) {
                    val isSelected = if (mode == EdgeSliderMode.ALPHABET) {
                        buckets.getOrNull(index)?.key == selectedBucketKey
                    } else {
                        when (val item = categoryItems.getOrNull(index)) {
                            is CategorySliderItem.Single -> !isOverflowCategorySelected && item.category.name == selectedCategory?.name
                            is CategorySliderItem.Overflow -> isOverflowCategorySelected
                            null -> false
                        }
                    }

                    val center = itemCenters[index]
                    val rawInfluence = if (isScrubbing && center != null) {
                        val dy = center - pointerY
                        exp(-(dy * dy) / (2f * sigmaPx * sigmaPx))
                    } else {
                        0f
                    }

                    val animatedInfluence by animateFloatAsState(
                        targetValue = rawInfluence,
                        animationSpec = if (isScrubbing) {
                            spring(dampingRatio = 1f, stiffness = 2400f)
                        } else {
                            spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
                        },
                        label = "waveInfluence_$index"
                    )

                    Box(
                        modifier = Modifier
                            .onGloballyPositioned { coords ->
                                itemCenters[index] = coords.positionInParent().y + coords.size.height / 2f
                            }
                            .graphicsLayer {
                                clip = false
                                translationX = -maxShiftPx * animatedInfluence
                                val scale = 1f + (0.45f * animatedInfluence)
                                scaleX = scale
                                scaleY = scale
                                alpha = (if (isSelected) 1f else 0.62f) + (0.38f * animatedInfluence)
                                    .coerceAtMost(if (isSelected) 0f else 0.38f)
                            }
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        if (mode == EdgeSliderMode.ALPHABET) {
                            val bucket = buckets[index]
                            val isAnchor = !showDotCompression ||
                                index == 0 ||
                                index == buckets.lastIndex ||
                                isSelected ||
                                (isScrubbing && rawInfluence > 0.35f) ||
                                ((index % labelStep.toInt().coerceAtLeast(2)) == 0)

                            Text(
                                text = if (isAnchor) bucket.label else "·",
                                style = TextStyle(
                                    fontSize = if (isSelected) 13.5.sp else 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) accentColor else baseColor,
                                    shadow = textShadow
                                )
                            )
                        } else {
                            when (val item = categoryItems[index]) {
                                is CategorySliderItem.Single -> {
                                    Icon(
                                        imageVector = item.category.toIcon(),
                                        contentDescription = item.category.displayName,
                                        tint = if (isSelected) accentColor else baseColor,
                                        modifier = Modifier.size(if (isSelected) 20.dp else 17.dp)
                                    )
                                }
                                is CategorySliderItem.Overflow -> {
                                    Icon(
                                        imageVector = Icons.Default.MoreHoriz,
                                        contentDescription = "More categories",
                                        tint = if (isSelected) accentColor else baseColor,
                                        modifier = Modifier.size(if (isSelected) 20.dp else 17.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Slider Mode toggle sits above Favorites ★
        Box(
            modifier = Modifier
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    onHapticFeedback(HapticEngine.HapticType.TOGGLE)
                    onToggleMode()
                }
                .padding(horizontal = 2.dp, vertical = 4.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            if (mode == EdgeSliderMode.ALPHABET) {
                val modeLabel = remember(buckets) {
                    val first = buckets.firstOrNull { it.key != IndexBucket.KEY_OTHER }?.label
                    val last = buckets.lastOrNull { it.key != IndexBucket.KEY_OTHER }?.label
                    if (first != null && last != null && first != last) "$first–$last" else "A–Z"
                }
                Text(
                    text = modeLabel,
                    style = TextStyle(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                        shadow = textShadow
                    )
                )
            } else {
                Icon(
                    imageVector = Icons.Default.GridView,
                    contentDescription = "Switch to alphabet slider",
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Favorites ★ sits at the very bottom
        val isFavoritesActive = selectedBucketKey == null && selectedCategory == null && !isOverflowCategorySelected
        Box(
            modifier = Modifier
                .size(32.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    onHapticFeedback(HapticEngine.HapticType.CLICK)
                    onSelectFavorites()
                },
            contentAlignment = Alignment.CenterEnd
        ) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = "Favorites",
                tint = if (isFavoritesActive) accentColor else baseColor.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
