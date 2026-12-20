package com.smyddevstudio.neoglidelauncher

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.animation.DecelerateInterpolator
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.smyddevstudio.neoglidelauncher.data.billing.BillingManager
import com.smyddevstudio.neoglidelauncher.data.repository.AppRepository
import com.smyddevstudio.neoglidelauncher.data.repository.WidgetRepository
import com.smyddevstudio.neoglidelauncher.ui.home.HomeScreen
import com.smyddevstudio.neoglidelauncher.ui.home.HomeViewModel
import com.smyddevstudio.neoglidelauncher.ui.home.UiEvent
import com.smyddevstudio.neoglidelauncher.ui.navigation.HomeRoute
import com.smyddevstudio.neoglidelauncher.ui.navigation.Navigator
import com.smyddevstudio.neoglidelauncher.ui.navigation.rememberNavigationState
import com.smyddevstudio.neoglidelauncher.ui.navigation.toEntries
import com.smyddevstudio.neoglidelauncher.ui.theme.NeoGlideLauncherTheme
import com.smyddevstudio.neoglidelauncher.ui.utils.icons.IconCache
import com.smyddevstudio.neoglidelauncher.ui.utils.icons.IconLoader
import com.smyddevstudio.neoglidelauncher.ui.utils.icons.LocalIconCache
import com.smyddevstudio.neoglidelauncher.ui.utils.icons.LocalIconLoader
import com.smyddevstudio.neoglidelauncher.ui.utils.system.HapticEngine
import com.smyddevstudio.neoglidelauncher.ui.utils.system.LocalHapticEngine
import com.smyddevstudio.neoglidelauncher.ui.utils.system.LocalWallpaperIsLight
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    companion object {
        private const val REQUEST_WIDGET_CONFIG = 100
    }

    @Inject lateinit var widgetRepository: WidgetRepository
    @Inject lateinit var hapticEngine: HapticEngine
    @Inject lateinit var iconCache: IconCache
    @Inject lateinit var iconLoader: IconLoader
    @Inject lateinit var appRepository: AppRepository
    @Inject lateinit var billingManager: BillingManager

    private val homeViewModel: HomeViewModel by viewModels()

    private var wallpaperIsLight by mutableStateOf(false)
    private val wallpaperColorsListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        WallpaperManager.OnColorsChangedListener { colors, _ ->
            updateWallpaperColors(colors)
        }
    } else null

    private fun updateWallpaperColors(colors: WallpaperColors?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val hints = colors?.colorHints ?: 0
            wallpaperIsLight = (hints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            // Fallback for API 27-30: Simple luminance check on primary color
            val primary = colors?.primaryColor
            if (primary != null) {
                val luminance = primary.luminance()
                wallpaperIsLight = luminance > 0.5f
            }
        }
    }

    private var pendingWidgetId: Int = -1

    private val bindWidgetLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        val widgetId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1).takeIf { it != -1 } ?: pendingWidgetId

        if ((result.resultCode == RESULT_OK) && (widgetId != -1)) {
            val info = try {
                homeViewModel.appWidgetManager.getAppWidgetInfo(widgetId)
            } catch (_: Exception) {
                null
            }
            if (info?.configure != null) {
                startWidgetConfig(widgetId)
            } else {
                homeViewModel.completeWidgetConfiguration(widgetId)
                pendingWidgetId = -1
            }
        } else if (widgetId != -1) {
            homeViewModel.cancelWidgetConfiguration(widgetId)
            pendingWidgetId = -1
        }
    }

    private var warmUpTriggerJob: Job? = null

    private val iconRefreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            homeViewModel.triggerIconRefresh()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        homeViewModel.requestReturnHome()
    }

    override fun onResume() {
        super.onResume()
        // Deduplicate warmup triggers. Ensures if onResume flutters, we only run once.
        warmUpTriggerJob?.cancel()
        warmUpTriggerJob = lifecycleScope.launch {
            delay(300.milliseconds)
            appRepository.warmUpIcons(iconLoader, lifecycleScope)
        }
    }

    override fun onStart() {
        super.onStart()
        widgetRepository.startListening()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        registerReceiver(iconRefreshReceiver, filter)
    }

    override fun onStop() {
        super.onStop()
        widgetRepository.stopListening()
        unregisterReceiver(iconRefreshReceiver)
        // Keep icon cache warm so returning to Home is instant
        appRepository.stopWarmUp()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_WIDGET_CONFIG) {
            val widgetId = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1).takeIf { it != -1 } ?: pendingWidgetId
            if ((resultCode == RESULT_OK) && (widgetId != -1)) {
                homeViewModel.completeWidgetConfiguration(widgetId)
            } else if (widgetId != -1) {
                homeViewModel.cancelWidgetConfiguration(widgetId)
            }
            pendingWidgetId = -1
        }
    }

    fun startWidgetBind(widgetId: Int, provider: ComponentName) {
        pendingWidgetId = widgetId
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
        }
        bindWidgetLauncher.launch(intent)
    }

    fun startWidgetConfig(widgetId: Int) {
        pendingWidgetId = widgetId
        try {
            widgetRepository.appWidgetHost.startAppWidgetConfigureActivityForResult(
                this,
                widgetId,
                0,
                REQUEST_WIDGET_CONFIG,
                null,
            )
        } catch (_: Exception) {
            homeViewModel.cancelWidgetConfiguration(widgetId)
            pendingWidgetId = -1
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val startTime = System.currentTimeMillis()

        val splashScreen = installSplashScreen()

        var hasLoggedDismissal = false
        splashScreen.setKeepOnScreenCondition {
            val elapsed = System.currentTimeMillis() - startTime
            val isDatabaseReady = appRepository.isDatabaseReady.value

            val shouldStay = (!isDatabaseReady) && (elapsed < 5000)
            if (!shouldStay && !hasLoggedDismissal) {
                hasLoggedDismissal = true
            }
            shouldStay
        }

        splashScreen.setOnExitAnimationListener { vp ->
            val fadeAnimator = android.animation.ObjectAnimator.ofFloat(vp.view, "alpha", 1f, 0f).apply {
                duration = 180L
                interpolator = DecelerateInterpolator()
            }

            fadeAnimator.addListener(
                object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        vp.remove()
                        homeViewModel.onSplashScreenFinished()
                    }
                },
            )

            fadeAnimator.start()
        }

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        billingManager.startConnection()

        // Wallpaper Color Detection
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val wm = WallpaperManager.getInstance(this)
            updateWallpaperColors(wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
            wallpaperColorsListener?.let {
                wm.addOnColorsChangedListener(it, android.os.Handler(android.os.Looper.getMainLooper()))
            }
        }

        // Start app refresh immediately on cold start
        lifecycleScope.launch {
            appRepository.refreshApps()
        }

        lifecycleScope.launch {
            homeViewModel.uiEvent.collect { event ->
                when (event) {
                    is UiEvent.RequestWidgetBind -> {
                        startWidgetBind(event.widgetId, event.provider)
                    }
                    is UiEvent.RequestWidgetConfig -> {
                        startWidgetConfig(event.widgetId)
                    }
                    else -> {}
                }
            }
        }

        setContent {
            CompositionLocalProvider(
                LocalHapticEngine provides hapticEngine,
                LocalIconCache provides iconCache,
                LocalIconLoader provides iconLoader,
                LocalWallpaperIsLight provides wallpaperIsLight,
            ) {
                NeoGlideLauncherTheme {
                    Box(modifier = Modifier.fillMaxSize()) {
                        val navigationState = rememberNavigationState(
                            startRoute = HomeRoute,
                            topLevelRoutes = setOf(HomeRoute),
                        )
                        val navigator = remember { Navigator(navigationState) }

                        SharedTransitionLayout {
                            val entryProvider = entryProvider<NavKey> {
                                entry<HomeRoute> {
                                    HomeScreen(
                                        sharedTransitionScope = this@SharedTransitionLayout,
                                    )
                                }
                            }

                            NavDisplay(
                                entries = navigationState.toEntries(entryProvider),
                            ) {
                                navigator.goBack()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val wm = WallpaperManager.getInstance(this)
            wallpaperColorsListener?.let {
                wm.removeOnColorsChangedListener(it)
            }
        }
        super.onDestroy()
    }

}
