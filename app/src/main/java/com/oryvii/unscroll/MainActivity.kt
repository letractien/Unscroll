package com.oryvii.unscroll

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.AppLimitRepository
import com.oryvii.unscroll.data.InstalledAppsRepository
import com.oryvii.unscroll.service.UsageMonitorService
import com.oryvii.unscroll.ui.appselection.AppSelectionScreen
import com.oryvii.unscroll.ui.appselection.AppSelectionViewModel
import com.oryvii.unscroll.ui.appselection.AppSelectionViewModelFactory
import com.oryvii.unscroll.ui.dashboard.DashboardScreen
import com.oryvii.unscroll.ui.dashboard.DashboardViewModel
import com.oryvii.unscroll.ui.dashboard.DashboardViewModelFactory
import com.oryvii.unscroll.ui.learning.LearningScreen
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import com.oryvii.unscroll.ui.limitconfig.LimitConfigScreen
import com.oryvii.unscroll.ui.limitconfig.LimitConfigViewModel
import com.oryvii.unscroll.ui.limitconfig.LimitConfigViewModelFactory
import com.oryvii.unscroll.ui.components.RequestNotificationPermission
import com.oryvii.unscroll.ui.reward.RewardScreen
import com.oryvii.unscroll.ui.theme.Motion
import com.oryvii.unscroll.ui.theme.UnscrollTheme
import com.oryvii.unscroll.util.NavigationConstants
import com.oryvii.unscroll.util.PermissionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Follows the host lifecycle but never goes above CREATED while [active] is false, so
 * lifecycle-aware collectors in a hidden screen stop without the screen being disposed.
 */
@Composable
private fun rememberCappedLifecycleOwner(active: Boolean): LifecycleOwner {
    val parent = LocalLifecycleOwner.current
    val owner = remember(parent) {
        object : LifecycleOwner {
            val registry = LifecycleRegistry(this)
            override val lifecycle: Lifecycle get() = registry
        }
    }
    DisposableEffect(parent, active) {
        fun sync() {
            val parentState = parent.lifecycle.currentState
            owner.registry.currentState = if (active || parentState < Lifecycle.State.CREATED) {
                parentState
            } else {
                minOf(parentState, Lifecycle.State.CREATED)
            }
        }
        val observer = LifecycleEventObserver { _, _ -> sync() }
        parent.lifecycle.addObserver(observer)
        sync()
        onDispose { parent.lifecycle.removeObserver(observer) }
    }
    return owner
}

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        // Refresh the installed-app list when stale (apps may have been installed meanwhile) and check
        // usage permission off the main thread so returning to the app never blocks Frame 0 on binder IPCs.
        lifecycleScope.launch {
            launch {
                runCatching { InstalledAppsRepository(applicationContext).refreshIfStale() }
                    .onFailure { if (it is CancellationException) throw it }
            }
            val hasUsage = withContext(Dispatchers.IO) {
                PermissionManager.hasUsageStatsPermission(applicationContext)
            }
            if (hasUsage) {
                runCatching {
                    ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, UsageMonitorService::class.java))
                }.onFailure { error ->
                    Log.e(LimitConfigConstants.TAG_USAGE_MONITOR, LimitConfigConstants.MSG_FAILED_AUTO_START, error)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val database = AppDatabase.getDatabase(applicationContext)
        val appLimitRepository = AppLimitRepository(database.appLimitDao())
        val installedAppsRepository = InstalledAppsRepository(applicationContext)

        val dashboardViewModelFactory = DashboardViewModelFactory(appLimitRepository, applicationContext)
        val selectionViewModelFactory = AppSelectionViewModelFactory(installedAppsRepository, appLimitRepository)

        val slideSpec = Motion.slideSpec
        val left = AnimatedContentTransitionScope.SlideDirection.Left
        val right = AnimatedContentTransitionScope.SlideDirection.Right

        // One set of transitions for every screen that opens over the dashboard, so they all move the same way.
        // (A destination without its own transitions falls back to NavHost's default cross-fade.)
        val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
            { slideIntoContainer(left, animationSpec = slideSpec) }
        val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
            { slideOutOfContainer(left, animationSpec = slideSpec, targetOffset = { it / Motion.UNDERLAY_SHIFT_FRACTION }) }
        val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
            { slideIntoContainer(right, animationSpec = slideSpec, initialOffset = { it / Motion.UNDERLAY_SHIFT_FRACTION }) }
        val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
            { slideOutOfContainer(right, animationSpec = slideSpec) }

        setContent {
            UnscrollTheme {
                RequestNotificationPermission()
                val navController = rememberNavController()
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DashboardLayer(navController, dashboardViewModelFactory)

                    NavHost(
                        navController = navController,
                        startDestination = NavigationConstants.ROUTE_DASHBOARD,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(
                            route = NavigationConstants.ROUTE_REWARD,
                            enterTransition = enter,
                            exitTransition = exit,
                            popEnterTransition = popEnter,
                            popExitTransition = popExit
                        ) {
                            RewardScreen(onBack = { navController.popBackStack() })
                        }

                        composable(
                            route = NavigationConstants.ROUTE_LEARNING,
                            enterTransition = enter,
                            exitTransition = exit,
                            popEnterTransition = popEnter,
                            popExitTransition = popExit
                        ) {
                            LearningScreen(onBack = { navController.popBackStack() })
                        }

                        // The dashboard itself is drawn beneath the NavHost (see above). This placeholder
                        // must still fill the screen: an empty 0x0 destination shrinks the NavHost and
                        // clips the screen sliding out, which made it vanish instead of animating.
                        // An empty Box has no pointer input, so touches reach the dashboard below.
                        composable(
                            route = NavigationConstants.ROUTE_DASHBOARD,
                            enterTransition = { EnterTransition.None },
                            exitTransition = { ExitTransition.None },
                            popEnterTransition = { EnterTransition.None },
                            popExitTransition = { ExitTransition.None }
                        ) {
                            Box(Modifier.fillMaxSize())
                        }

                        composable(
                            route = NavigationConstants.ROUTE_SELECTION,
                            enterTransition = enter,
                            exitTransition = exit,
                            popEnterTransition = popEnter,
                            popExitTransition = popExit
                        ) {
                            val viewModel: AppSelectionViewModel = viewModel(factory = selectionViewModelFactory)
                            AppSelectionScreen(
                                viewModel = viewModel,
                                onAppClick = { packageName ->
                                    navController.navigate(NavigationConstants.getConfigRoute(packageName))
                                },
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }

                        composable(
                            route = NavigationConstants.CONFIG_DESTINATION,
                            arguments = listOf(
                                navArgument(NavigationConstants.ARG_PACKAGE_NAME) { type = NavType.StringType }
                            ),
                            enterTransition = enter,
                            exitTransition = exit,
                            popEnterTransition = popEnter,
                            popExitTransition = popExit
                        ) { backStackEntry ->
                            val packageName = backStackEntry.arguments
                                ?.getString(NavigationConstants.ARG_PACKAGE_NAME)
                                ?: return@composable
                            val factory = remember(packageName) {
                                LimitConfigViewModelFactory(application, packageName, appLimitRepository)
                            }
                            val viewModel: LimitConfigViewModel = viewModel(factory = factory)
                            LimitConfigScreen(
                                viewModel = viewModel,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The dashboard stays composed while other screens cover it. Rebuilding it from scratch on every
 * Back was the long frame that made returning stutter. It slides exactly like a NavHost
 * destination: out to the left, back in from the left.
 *
 * It reads the back stack itself, so a navigation only recomposes this small layer instead of
 * the whole activity content.
 */
@Composable
private fun DashboardLayer(navController: NavHostController, viewModelFactory: DashboardViewModelFactory) {
    val currentEntry by navController.currentBackStackEntryAsState()
    val onDashboard = currentEntry?.destination?.route.let {
        it == null || it == NavigationConstants.ROUTE_DASHBOARD
    }
    // Kept as State and read only in the draw phase and in derivedStateOf: reading it
    // directly here would recompose this layer on every animation frame.
    val dashboardOffset = animateFloatAsState(
        targetValue = if (onDashboard) 0f else -1f / Motion.UNDERLAY_SHIFT_FRACTION,
        animationSpec = Motion.floatSpec,
        label = "dashboardOffset"
    )
    // Resume only once it has fully slid back, so it does not recompose mid-animation.
    val currentOnDashboard by rememberUpdatedState(onDashboard)
    val dashboardActive by remember {
        derivedStateOf { currentOnDashboard && dashboardOffset.value == 0f }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationX = dashboardOffset.value * size.width }
    ) {
        // While hidden it pauses its flows and polling, like a stopped screen.
        CompositionLocalProvider(
            LocalLifecycleOwner provides rememberCappedLifecycleOwner(active = dashboardActive)
        ) {
            val viewModel: DashboardViewModel = viewModel(factory = viewModelFactory)
            DashboardScreen(
                viewModel = viewModel,
                onAddAppClick = { navController.navigate(NavigationConstants.ROUTE_SELECTION) },
                onRewardClick = { navController.navigate(NavigationConstants.ROUTE_REWARD) },
                onLearningClick = { navController.navigate(NavigationConstants.ROUTE_LEARNING) },
                onAppClick = { packageName ->
                    navController.navigate(NavigationConstants.getConfigRoute(packageName))
                }
            )
        }
    }
}
