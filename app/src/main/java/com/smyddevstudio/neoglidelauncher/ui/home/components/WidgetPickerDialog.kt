package com.smyddevstudio.neoglidelauncher.ui.home.components

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.isEmpty
import com.smyddevstudio.neoglidelauncher.domain.model.AppModel
import com.smyddevstudio.neoglidelauncher.ui.components.AppIcon
import com.smyddevstudio.neoglidelauncher.ui.layout.WidgetUtils
import kotlin.math.roundToInt

@Composable
fun WidgetPickerDialog(
    appsWithWidgets: List<AppModel>,
    allWidgetProviders: List<AppWidgetProviderInfo>,
    appWidgetManager: AppWidgetManager,
    unitWidthDp: Float,
    unitHeightDp: Float,
    maxColumns: Int,
    onGetWidgets: (String) -> List<AppWidgetProviderInfo>,
    onWidgetSelected: (AppWidgetProviderInfo) -> Unit,
    onDismissRequest: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var expandedAppPackage by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current

    // Pre-resolve widget labels and API 31+ descriptions once to avoid main-thread IPC inside search loops
    val providerMeta = remember(allWidgetProviders) {
        allWidgetProviders.associate { info ->
            val key = info.provider.flattenToString()
            val label = try {
                info.loadLabel(context.packageManager).toString()
            } catch (_: Exception) {
                ""
            }
            val description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    info.loadDescription(context)?.toString().orEmpty()
                } catch (_: Exception) {
                    ""
                }
            } else {
                ""
            }
            key to (label to description)
        }
    }

    val appsToDisplay = remember(appsWithWidgets, allWidgetProviders, providerMeta, searchQuery) {
        if (searchQuery.isBlank()) {
            appsWithWidgets.sortedBy { it.label.lowercase() }
        } else {
            val matchingWidgetPackages = allWidgetProviders.filter { info ->
                val (label, desc) = providerMeta[info.provider.flattenToString()] ?: ("" to "")
                label.contains(searchQuery, ignoreCase = true) ||
                    desc.contains(searchQuery, ignoreCase = true)
            }.map { it.provider.packageName }.toSet()

            appsWithWidgets.filter { app ->
                app.label.contains(searchQuery, ignoreCase = true) ||
                    matchingWidgetPackages.contains(app.packageName)
            }.sortedBy { it.label.lowercase() }
        }
    }

    val finalExpandedPackage = remember(expandedAppPackage, searchQuery, appsToDisplay) {
        if (searchQuery.isNotEmpty() && appsToDisplay.size == 1) {
            appsToDisplay.first().packageName
        } else {
            expandedAppPackage
        }
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.93f)
                .fillMaxHeight(0.86f),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Minimal header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Widgets",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Light,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissRequest) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Pixel-style rounded pill search bar
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search widgets…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = {
                                    searchQuery = it
                                    if (it.isEmpty()) expandedAppPackage = null
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable {
                                        searchQuery = ""
                                        expandedAppPackage = null
                                    }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    items(appsToDisplay, key = { it.packageName }) { app ->
                        val isExpanded = finalExpandedPackage == app.packageName
                        val widgets = remember(app.packageName) { onGetWidgets(app.packageName) }

                        val filteredWidgets = remember(widgets, searchQuery, providerMeta) {
                            if (searchQuery.isBlank()) widgets
                            else widgets.filter { info ->
                                val (label, desc) = providerMeta[info.provider.flattenToString()] ?: ("" to "")
                                label.contains(searchQuery, ignoreCase = true) ||
                                    desc.contains(searchQuery, ignoreCase = true) ||
                                    app.label.contains(searchQuery, ignoreCase = true)
                            }
                        }

                        if (filteredWidgets.isNotEmpty()) {
                            AppAccordionItem(
                                app = app,
                                displayedCount = filteredWidgets.size,
                                totalCount = widgets.size,
                                isExpanded = isExpanded,
                                onClick = {
                                    expandedAppPackage = if (isExpanded) null else app.packageName
                                }
                            )

                            if (isExpanded) {
                                val widgetRows = remember(filteredWidgets, unitWidthDp, unitHeightDp, maxColumns) {
                                    data class SizedWidget(
                                        val info: AppWidgetProviderInfo,
                                        val spanX: Float,
                                        val spanY: Float
                                    )

                                    val result = mutableListOf<List<SizedWidget>>()
                                    var currentRow = mutableListOf<SizedWidget>()
                                    var currentSpanSum = 0f

                                    filteredWidgets.forEach { info ->
                                        val (spanX, spanY) = WidgetUtils.calculateProjectedWidgetSpan(
                                            context, info, unitWidthDp, unitHeightDp, maxColumns
                                        )
                                        val sized = SizedWidget(info, spanX, spanY)
                                        val isWide = spanX >= maxColumns * 0.65f || (spanX / spanY) >= 2.2f
                                        if (isWide) {
                                            if (currentRow.isNotEmpty()) {
                                                result.add(currentRow)
                                                currentRow = mutableListOf()
                                                currentSpanSum = 0f
                                            }
                                            result.add(listOf(sized))
                                        } else {
                                            val maxItemsInRow = if (spanX <= 1.5f && currentRow.all { it.spanX <= 1.5f }) 3 else 2
                                            val fitsInCurrentRow = currentRow.isEmpty() ||
                                                (currentRow.size < maxItemsInRow && currentSpanSum + spanX <= maxColumns + 0.5f)
                                            if (!fitsInCurrentRow) {
                                                result.add(currentRow)
                                                currentRow = mutableListOf()
                                                currentSpanSum = 0f
                                            }
                                            currentRow.add(sized)
                                            currentSpanSum += spanX
                                        }
                                    }
                                    if (currentRow.isNotEmpty()) result.add(currentRow)
                                    result
                                }

                                widgetRows.forEach { rowWidgets ->
                                    val isSingleItem = rowWidgets.size == 1
                                    val previewHeight = when (rowWidgets.size) {
                                        1 -> 112.dp
                                        2 -> 96.dp
                                        else -> 82.dp
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = if (isSingleItem) Arrangement.Center else Arrangement.spacedBy(10.dp)
                                    ) {
                                        rowWidgets.forEach { sized ->
                                            val info = sized.info
                                            Box(
                                                modifier = if (isSingleItem) Modifier.fillMaxWidth(0.95f)
                                                else Modifier.weight(1f)
                                            ) {
                                                WidgetProviderItem(
                                                    info = info,
                                                    appWidgetManager = appWidgetManager,
                                                    label = providerMeta[info.provider.flattenToString()]?.first.orEmpty().ifBlank { app.label },
                                                    unitWidthDp = unitWidthDp,
                                                    unitHeightDp = unitHeightDp,
                                                    maxColumns = maxColumns,
                                                    previewHeight = previewHeight
                                                ) { onWidgetSelected(info) }
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetProviderItem(
    info: AppWidgetProviderInfo,
    appWidgetManager: AppWidgetManager,
    label: String,
    unitWidthDp: Float,
    unitHeightDp: Float,
    maxColumns: Int,
    previewHeight: Dp = 96.dp,
    onClick: () -> Unit
) {
    val context = LocalContext.current

    val (spanX, spanY) = remember(info, unitWidthDp, unitHeightDp, maxColumns) {
        WidgetUtils.calculateProjectedWidgetSpan(context, info, unitWidthDp, unitHeightDp, maxColumns)
    }

    // Strict preview image only (never fall back to loadIcon here)
    val previewImageBitmap = remember(info) {
        if (info.previewImage == 0) {
            null
        } else {
            try {
                info.loadPreviewImage(context, context.resources.displayMetrics.densityDpi)
                    ?.toBitmap()
                    ?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }

    // 4-tier preview resolution:
    //  1. Android 15+ generated preview (dynamic RemoteViews)
    //  2. Android 12+ static previewLayout (RemoteViews)
    //  3. Static previewImage bitmap
    //  4. initialLayout live RemoteViews fallback
    val previewRemoteViews = remember(info, appWidgetManager, previewImageBitmap) {
        var resolved: RemoteViews? = null
        var isInitialFallback = false

        // Tier 1: Android 15+ generated preview
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
            (info.generatedPreviewCategories and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0
        ) {
            resolved = try {
                appWidgetManager.getWidgetPreview(
                    info.provider,
                    info.profile,
                    AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
                )
            } catch (_: Exception) {
                null
            }
        }

        // Tier 2: Android 12+ static previewLayout
        if (resolved == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.previewLayout != 0) {
            resolved = try {
                RemoteViews(info.provider.packageName, info.previewLayout)
            } catch (_: Exception) {
                null
            }
        }

        // Tier 4: initialLayout fallback when no preview image exists
        if (resolved == null && previewImageBitmap == null && info.initialLayout != 0) {
            resolved = try {
                isInitialFallback = true
                RemoteViews(info.provider.packageName, info.initialLayout)
            } catch (_: Exception) {
                null
            }
        }

        resolved to isInitialFallback
    }

    val candidateRemoteViews = previewRemoteViews.first
    val usedInitialFallback = previewRemoteViews.second

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(previewHeight)
                .clip(RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (candidateRemoteViews != null) {
                key(info.provider.flattenToString()) {
                    AndroidView(
                        factory = { ctx ->
                            val density = ctx.resources.displayMetrics.density
                            val targetW = (spanX * unitWidthDp * density).roundToInt().coerceAtLeast(1)
                            val targetH = (spanY * unitHeightDp * density).roundToInt().coerceAtLeast(1)
                            ScaledPreviewFrameLayout(ctx, targetW, targetH).apply {
                                val hostView = inflateRemoteViewsInHost(ctx, info, candidateRemoteViews)
                                    ?: if (!usedInitialFallback && info.initialLayout != 0) {
                                        try {
                                            inflateRemoteViewsInHost(
                                                ctx,
                                                info,
                                                RemoteViews(info.provider.packageName, info.initialLayout)
                                            )
                                        } catch (_: Exception) {
                                            null
                                        }
                                    } else {
                                        null
                                    }

                                val child: View = hostView ?: ImageView(ctx).apply {
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                    val drawable = try {
                                        if (info.previewImage != 0) {
                                            info.loadPreviewImage(ctx, ctx.resources.displayMetrics.densityDpi)
                                        } else {
                                            null
                                        } ?: info.loadIcon(ctx, ctx.resources.displayMetrics.densityDpi)
                                    } catch (_: Exception) {
                                        null
                                    }
                                    drawable?.let { d -> setImageBitmap(d.toBitmap()) }
                                }
                                addView(child, FrameLayout.LayoutParams(targetW, targetH))
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else if (previewImageBitmap != null) {
                Image(
                    bitmap = previewImageBitmap,
                    contentDescription = label,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                AppIcon(
                    packageName = info.provider.packageName,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Text(
            text = "${if (spanX % 1f == 0f) spanX.toInt() else spanX} × ${if (spanY % 1f == 0f) spanY.toInt() else spanY}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun inflateRemoteViewsInHost(
    context: Context,
    info: AppWidgetProviderInfo,
    remoteViews: RemoteViews
): View? {
    return try {
        val hostView = PreviewAppWidgetHostView(context).apply {
            setPadding(0, 0, 0, 0)
            setAppWidget(-1, info)
            updateAppWidget(remoteViews)
        }
        if (hostView.hasError || hostView.isEmpty()) null else hostView
    } catch (_: Exception) {
        null
    }
}

/**
 * Lightweight AppWidgetHostView used strictly for picker previews so RemoteViews resolve with a
 * proper widget host context while blocking touches and reporting inflation errors cleanly.
 */
private class PreviewAppWidgetHostView(context: Context) : AppWidgetHostView(context) {
    var hasError: Boolean = false
        private set

    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

    override fun getErrorView(): View {
        hasError = true
        return View(context)
    }
}

/**
 * Hosts an API 31+ RemoteViews preview at its projected home-screen pixel dimensions and scales it
 * uniformly to fit centered inside the picker card, without stealing tap events.
 */
private class ScaledPreviewFrameLayout(
    context: Context,
    private val targetWidthPx: Int,
    private val targetHeightPx: Int
) : FrameLayout(context) {

    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)

        val childWSpec = MeasureSpec.makeMeasureSpec(targetWidthPx, MeasureSpec.EXACTLY)
        val childHSpec = MeasureSpec.makeMeasureSpec(targetHeightPx, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            getChildAt(i).measure(childWSpec, childHSpec)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val availW = (right - left).coerceAtLeast(1)
        val availH = (bottom - top).coerceAtLeast(1)
        val scale = minOf(
            availW.toFloat() / targetWidthPx.coerceAtLeast(1),
            availH.toFloat() / targetHeightPx.coerceAtLeast(1),
            1f
        )

        val childLeft = ((availW - targetWidthPx) / 2f).roundToInt()
        val childTop = ((availH - targetHeightPx) / 2f).roundToInt()

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.layout(
                childLeft,
                childTop,
                childLeft + targetWidthPx,
                childTop + targetHeightPx
            )
            child.pivotX = targetWidthPx / 2f
            child.pivotY = targetHeightPx / 2f
            child.scaleX = scale
            child.scaleY = scale
        }
    }
}

@Composable
private fun AppAccordionItem(
    app: AppModel,
    displayedCount: Int,
    totalCount: Int,
    isExpanded: Boolean,
    onClick: () -> Unit
) {
    val countLabel = if (displayedCount < totalCount) {
        "$displayedCount of $totalCount ${if (totalCount == 1) "widget" else "widgets"}"
    } else {
        "$totalCount ${if (totalCount == 1) "widget" else "widgets"}"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(36.dp)) {
            AppIcon(
                packageName = app.packageName,
                contentDescription = app.label,
                modifier = Modifier.fillMaxSize()
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
        ) {
            Text(
                text = app.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = countLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(22.dp)
        )
    }
}
