package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.IntervalPhase
import com.example.notification.TimerNotificationController
import com.example.ui.components.FluidBlobBackground
import com.example.ui.components.SettingsDialog
import com.example.ui.screens.IntervalScreen
import com.example.ui.screens.PresetsScreen
import com.example.ui.screens.StopwatchScreen
import com.example.ui.screens.TimerScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.resolveThemeAccentColor
import com.example.viewmodel.AppTab
import com.example.viewmodel.ChronoViewModel

class MainActivity : ComponentActivity() {

  private val viewModel: ChronoViewModel by viewModels()

  private fun handleNotificationIntent(intent: Intent?) {
    when (intent?.getStringExtra(TimerNotificationController.EXTRA_OPEN_TAB)) {
      "INTERVAL" -> viewModel.setTab(AppTab.INTERVAL)
      "TIMER" -> viewModel.setTab(AppTab.TIMER)
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleNotificationIntent(intent)
  }

  override fun onStart() {
    super.onStart()
    TimerNotificationController.isAppInForeground = true
    TimerNotificationController.dismissNotification(this)
  }

  override fun onPause() {
    super.onPause()
    viewModel.persistSessionState(commitSync = true)
  }

  override fun onStop() {
    super.onStop()
    viewModel.stopWhiteNoisePreview()
    viewModel.persistSessionState(commitSync = true)
    if (!isChangingConfigurations) {
      TimerNotificationController.isAppInForeground = false
      val runningSnapshot = viewModel.buildRunningNotificationSnapshot()
      if (runningSnapshot != null) {
        TimerNotificationController.showMinimizedNotification(this, runningSnapshot)
      }
    }
  }

  @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    TimerNotificationController.createNotificationChannel(this)
    handleNotificationIntent(intent)
    enableEdgeToEdge()

    setContent {
      val rootState by viewModel.rootShellState.collectAsStateWithLifecycle()
      val isAnyActive = rootState.isAnyActive
      val currentTab = rootState.currentTab
      val isTimerFullScreen = rootState.isTimerFullScreen

      var hasRequestedNotifPermission by remember { mutableStateOf(false) }
      val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
      ) { }
      val anyCountdownRunning = rootState.anyTimerRunning || rootState.isIntervalRunning
      LaunchedEffect(anyCountdownRunning) {
        if (anyCountdownRunning &&
          !hasRequestedNotifPermission &&
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          !TimerNotificationController.hasNotificationPermission(this@MainActivity)
        ) {
          hasRequestedNotifPermission = true
          notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
      }

      DisposableEffect(rootState.keepScreenOn, isAnyActive) {
        if (rootState.keepScreenOn || isAnyActive) {
          window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
          window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
      }

      val systemInDark = isSystemInDarkTheme()
      val useDarkTheme = when (rootState.themeMode) {
        AppThemeMode.SYSTEM -> systemInDark
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
      }

      MyApplicationTheme(
        darkTheme = useDarkTheme,
        dynamicColor = rootState.dynamicColorEnabled
      ) {
        var showSettingsDialog by remember { mutableStateOf(false) }

        LaunchedEffect(isTimerFullScreen) {
          if (isTimerFullScreen) showSettingsDialog = false
        }

        val view = LocalView.current
        DisposableEffect(isTimerFullScreen, useDarkTheme, view) {
          val controller = WindowCompat.getInsetsController(window, view)
          controller.isAppearanceLightStatusBars = !useDarkTheme
          controller.isAppearanceLightNavigationBars = !useDarkTheme
          controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
          if (isTimerFullScreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
          } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
          }
          onDispose {
            WindowCompat.getInsetsController(window, view)
              .show(WindowInsetsCompat.Type.systemBars())
          }
        }

        BackHandler(enabled = currentTab != AppTab.TIMER) {
          viewModel.setTab(AppTab.TIMER)
        }

        val colorScheme = MaterialTheme.colorScheme
        val (ambientPrimary, ambientSecondary) = when (currentTab) {
          AppTab.TIMER -> {
            val timerAccent = rootState.activeTimerColorHex?.let {
              resolveThemeAccentColor(it, colorScheme)
            } ?: colorScheme.primary
            timerAccent to colorScheme.tertiary
          }
          AppTab.STOPWATCH -> colorScheme.primary to colorScheme.secondary
          AppTab.INTERVAL -> {
            val phaseAccent = when {
              rootState.intervalPhase == IntervalPhase.FINISHED -> colorScheme.tertiary
              rootState.intervalIsMultiStep && rootState.intervalStepColorHex != null ->
                resolveThemeAccentColor(rootState.intervalStepColorHex!!, colorScheme)
              rootState.intervalPhase == IntervalPhase.PREPARE -> colorScheme.tertiary
              rootState.intervalPhase == IntervalPhase.WORK -> colorScheme.secondary
              rootState.intervalPhase == IntervalPhase.REST -> colorScheme.primary
              else -> colorScheme.primary
            }
            phaseAccent to colorScheme.secondary
          }
          AppTab.PRESETS -> colorScheme.tertiary to colorScheme.primary
        }

        val logoTransition = rememberInfiniteTransition(label = "logo_float")
        val logoBobState = logoTransition.animateFloat(
          initialValue = -2.5f,
          targetValue = 2.5f,
          animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
          ),
          label = "logo_bob"
        )
        val logoTiltState = logoTransition.animateFloat(
          initialValue = -6f,
          targetValue = 6f,
          animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
          ),
          label = "logo_tilt"
        )

        val visitedTabs = remember { mutableStateMapOf(currentTab to true) }
        LaunchedEffect(currentTab) {
          visitedTabs[currentTab] = true
        }

        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current

        BoxWithConstraints(
          modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
        ) {
          val useNavRail = maxWidth >= 600.dp
          val isCompactHeight = maxHeight < 500.dp
          val topBarExpandedHeight = if (isCompactHeight) 52.dp else TopAppBarDefaults.TopAppBarExpandedHeight

          val horizontalSideInsets = WindowInsets.navigationBarsIgnoringVisibility
            .union(WindowInsets.displayCutout)
          val startSideInsetDp = horizontalSideInsets
            .only(WindowInsetsSides.Start)
            .asPaddingValues()
            .calculateStartPadding(layoutDirection)
          val endSideInsetDp = horizontalSideInsets
            .only(WindowInsetsSides.End)
            .asPaddingValues()
            .calculateEndPadding(layoutDirection)

          val topBarInsets = if (useNavRail) {
            WindowInsets.statusBarsIgnoringVisibility
              .union(WindowInsets.displayCutout)
              .only(WindowInsetsSides.Top + WindowInsetsSides.End)
          } else {
            WindowInsets.statusBarsIgnoringVisibility
              .union(WindowInsets.displayCutout)
              .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
          }
          val bottomBarInsets = WindowInsets.navigationBarsIgnoringVisibility
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
          val railInsets = WindowInsets.statusBarsIgnoringVisibility
            .union(WindowInsets.navigationBarsIgnoringVisibility)
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)

          val statusBarFallback = topBarInsets.asPaddingValues().calculateTopPadding()
          val navBarFallback = bottomBarInsets.asPaddingValues().calculateBottomPadding()

          var measuredTopBarPx by remember { mutableIntStateOf(0) }
          var measuredBottomBarPx by remember { mutableIntStateOf(0) }
          var measuredStartRailPx by remember { mutableIntStateOf(0) }

          val topBarPaddingDp = if (measuredTopBarPx > 0) {
            with(density) { measuredTopBarPx.toDp() }
          } else {
            topBarExpandedHeight + statusBarFallback
          }
          val bottomBarPaddingDp = if (!useNavRail) {
            if (measuredBottomBarPx > 0) {
              with(density) { measuredBottomBarPx.toDp() }
            } else {
              80.dp + navBarFallback
            }
          } else {
            navBarFallback
          }
          val startRailPaddingDp = if (useNavRail) {
            if (measuredStartRailPx > 0) {
              with(density) { measuredStartRailPx.toDp() }
            } else {
              80.dp + startSideInsetDp
            }
          } else {
            startSideInsetDp
          }

          FluidBlobBackground(
            primaryAccent = ambientPrimary,
            secondaryAccent = ambientSecondary,
            isActive = isAnyActive,
            isDarkTheme = useDarkTheme,
            modifier = Modifier.fillMaxSize()
          )

          // Full-bleed tab host; bars overlay smoothly so Scaffold never snaps innerPadding mid-transition
          Box(modifier = Modifier.fillMaxSize()) {
            AppTab.entries.forEach { tab ->
              if (visitedTabs[tab] == true) {
                key(tab) {
                  KeptAliveTabSlot(isSelected = currentTab == tab) {
                    when (tab) {
                      AppTab.TIMER -> TimerScreen(
                        viewModel = viewModel,
                        standbyTopPadding = topBarPaddingDp,
                        standbyBottomPadding = bottomBarPaddingDp,
                        standbyStartPadding = startRailPaddingDp,
                        standbyEndPadding = endSideInsetDp
                      )
                      AppTab.STOPWATCH -> StopwatchScreen(
                        viewModel = viewModel,
                        modifier = Modifier.padding(
                          top = topBarPaddingDp,
                          bottom = bottomBarPaddingDp,
                          start = startRailPaddingDp,
                          end = endSideInsetDp
                        )
                      )
                      AppTab.INTERVAL -> IntervalScreen(
                        viewModel = viewModel,
                        standbyTopPadding = topBarPaddingDp,
                        standbyBottomPadding = bottomBarPaddingDp,
                        standbyStartPadding = startRailPaddingDp,
                        standbyEndPadding = endSideInsetDp
                      )
                      AppTab.PRESETS -> PresetsScreen(
                        viewModel = viewModel,
                        modifier = Modifier.padding(
                          top = topBarPaddingDp,
                          bottom = bottomBarPaddingDp,
                          start = startRailPaddingDp,
                          end = endSideInsetDp
                        )
                      )
                    }
                  }
                }
              }
            }
          }

          // Top bar slides cleanly off the top edge without resizing the underlying Timer viewport
          AnimatedVisibility(
            visible = !isTimerFullScreen,
            enter = fadeIn(tween(300, easing = FastOutSlowInEasing)) +
              slideInVertically(tween(340, easing = FastOutSlowInEasing)) { -it },
            exit = fadeOut(tween(220, easing = FastOutSlowInEasing)) +
              slideOutVertically(tween(280, easing = FastOutSlowInEasing)) { -it },
            modifier = Modifier
              .align(Alignment.TopCenter)
              .fillMaxWidth()
              .padding(start = if (useNavRail) startRailPaddingDp else 0.dp)
          ) {
            TopAppBar(
              expandedHeight = topBarExpandedHeight,
              windowInsets = topBarInsets,
              title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(
                    imageVector = Icons.Default.HourglassBottom,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                      .size(22.dp)
                      .graphicsLayer {
                        if (isAnyActive) {
                          translationY = logoBobState.value
                          rotationZ = logoTiltState.value
                        }
                      }
                  )
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = "ChronoTimer",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                  )
                }
              },
              actions = {
                IconButton(
                  onClick = { showSettingsDialog = true },
                  modifier = Modifier.testTag("action_settings_btn")
                ) {
                  Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
              },
              colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.72f)
              ),
              modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { if (it.height > 0) measuredTopBarPx = it.height }
                .testTag("main_top_app_bar")
            )
          }

          // Adaptive Navigation: NavigationRail on wide/landscape screens, NavigationBar on portrait phones
          AnimatedVisibility(
            visible = !isTimerFullScreen && useNavRail,
            enter = fadeIn(tween(300, easing = FastOutSlowInEasing)) +
              slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { -it },
            exit = fadeOut(tween(220, easing = FastOutSlowInEasing)) +
              slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it },
            modifier = Modifier.align(Alignment.CenterStart)
          ) {
            NavigationRail(
              containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
              windowInsets = railInsets,
              modifier = Modifier
                .fillMaxHeight()
                .onSizeChanged { if (it.width > 0) measuredStartRailPx = it.width }
                .testTag("main_nav_rail")
            ) {
              Column(
                modifier = Modifier
                  .fillMaxHeight()
                  .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
              ) {
                FluidNavRailItem(
                  selected = currentTab == AppTab.TIMER,
                  onClick = { viewModel.setTab(AppTab.TIMER) },
                  icon = {
                    Icon(
                      imageVector = if (rootState.anyTimerRunning || currentTab == AppTab.TIMER) Icons.Filled.HourglassBottom else Icons.Outlined.HourglassEmpty,
                      contentDescription = "Timer"
                    )
                  },
                  label = "Timer",
                  modifier = Modifier.testTag("nav_tab_timer")
                )
                FluidNavRailItem(
                  selected = currentTab == AppTab.STOPWATCH,
                  onClick = { viewModel.setTab(AppTab.STOPWATCH) },
                  icon = {
                    Icon(
                      imageVector = if (currentTab == AppTab.STOPWATCH) Icons.Filled.Timer else Icons.Outlined.Timer,
                      contentDescription = "Stopwatch"
                    )
                  },
                  label = "Stopwatch",
                  modifier = Modifier.testTag("nav_tab_stopwatch")
                )
                FluidNavRailItem(
                  selected = currentTab == AppTab.INTERVAL,
                  onClick = { viewModel.setTab(AppTab.INTERVAL) },
                  icon = {
                    Icon(
                      imageVector = if (currentTab == AppTab.INTERVAL) Icons.Filled.DirectionsRun else Icons.Outlined.DirectionsRun,
                      contentDescription = "Interval"
                    )
                  },
                  label = "Interval",
                  modifier = Modifier.testTag("nav_tab_interval")
                )
                FluidNavRailItem(
                  selected = currentTab == AppTab.PRESETS,
                  onClick = { viewModel.setTab(AppTab.PRESETS) },
                  icon = {
                    Icon(
                      imageVector = if (currentTab == AppTab.PRESETS) Icons.Filled.Bookmarks else Icons.Outlined.Bookmarks,
                      contentDescription = "Presets"
                    )
                  },
                  label = "Presets",
                  modifier = Modifier.testTag("nav_tab_presets")
                )
              }
            }
          }

          AnimatedVisibility(
            visible = !isTimerFullScreen && !useNavRail,
            enter = fadeIn(tween(300, easing = FastOutSlowInEasing)) +
              slideInVertically(tween(340, easing = FastOutSlowInEasing)) { it },
            exit = fadeOut(tween(220, easing = FastOutSlowInEasing)) +
              slideOutVertically(tween(280, easing = FastOutSlowInEasing)) { it },
            modifier = Modifier.align(Alignment.BottomCenter)
          ) {
            NavigationBar(
              containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
              tonalElevation = 8.dp,
              windowInsets = bottomBarInsets,
              modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { if (it.height > 0) measuredBottomBarPx = it.height }
                .testTag("main_bottom_nav_bar")
            ) {
              FluidNavBarItem(
                selected = currentTab == AppTab.TIMER,
                onClick = { viewModel.setTab(AppTab.TIMER) },
                icon = {
                  Icon(
                    imageVector = if (rootState.anyTimerRunning || currentTab == AppTab.TIMER) Icons.Filled.HourglassBottom else Icons.Outlined.HourglassEmpty,
                    contentDescription = "Timer"
                  )
                },
                label = "Timer",
                modifier = Modifier.testTag("nav_tab_timer")
              )

              FluidNavBarItem(
                selected = currentTab == AppTab.STOPWATCH,
                onClick = { viewModel.setTab(AppTab.STOPWATCH) },
                icon = {
                  Icon(
                    imageVector = if (currentTab == AppTab.STOPWATCH) Icons.Filled.Timer else Icons.Outlined.Timer,
                    contentDescription = "Stopwatch"
                  )
                },
                label = "Stopwatch",
                modifier = Modifier.testTag("nav_tab_stopwatch")
              )

              FluidNavBarItem(
                selected = currentTab == AppTab.INTERVAL,
                onClick = { viewModel.setTab(AppTab.INTERVAL) },
                icon = {
                  Icon(
                    imageVector = if (currentTab == AppTab.INTERVAL) Icons.Filled.DirectionsRun else Icons.Outlined.DirectionsRun,
                    contentDescription = "Interval"
                  )
                },
                label = "Interval",
                modifier = Modifier.testTag("nav_tab_interval")
              )

              FluidNavBarItem(
                selected = currentTab == AppTab.PRESETS,
                onClick = { viewModel.setTab(AppTab.PRESETS) },
                icon = {
                  Icon(
                    imageVector = if (currentTab == AppTab.PRESETS) Icons.Filled.Bookmarks else Icons.Outlined.Bookmarks,
                    contentDescription = "Presets"
                  )
                },
                label = "Presets",
                modifier = Modifier.testTag("nav_tab_presets")
              )
            }
          }

          if (showSettingsDialog) {
            SettingsDialog(
              viewModel = viewModel,
              onDismiss = { showSettingsDialog = false }
            )
          }
        }
      }
    }
  }
}

/**
 * Keeps visited tab compositions alive in memory with a crisp 150ms alpha crossfade,
 * skipping placement/drawing/pointer-hits when off-screen and clearing semantics on inactive tabs.
 */
@Composable
private fun KeptAliveTabSlot(
  isSelected: Boolean,
  content: @Composable () -> Unit
) {
  val alphaState = animateFloatAsState(
    targetValue = if (isSelected) 1f else 0f,
    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
    label = "tab_crossfade_alpha"
  )

  Box(
    modifier = Modifier
      .fillMaxSize()
      .zIndex(if (isSelected) 1f else 0f)
      .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
          val currentAlpha = alphaState.value
          if (isSelected || currentAlpha > 0.005f) {
            placeable.placeRelativeWithLayer(0, 0) {
              alpha = currentAlpha
            }
          }
        }
      }
      .then(if (!isSelected) Modifier.clearAndSetSemantics {} else Modifier)
  ) {
    content()
  }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.FluidNavBarItem(
  selected: Boolean,
  onClick: () -> Unit,
  icon: @Composable () -> Unit,
  label: String,
  modifier: Modifier = Modifier
) {
  val iconScaleState = animateFloatAsState(
    targetValue = if (selected) 1.15f else 1f,
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioMediumBouncy,
      stiffness = Spring.StiffnessMedium
    ),
    label = "nav_icon_scale"
  )

  NavigationBarItem(
    selected = selected,
    onClick = onClick,
    icon = {
      Box(
        modifier = Modifier.graphicsLayer {
          val s = iconScaleState.value
          scaleX = s
          scaleY = s
        }
      ) {
        icon()
      }
    },
    label = { Text(label) },
    colors = NavigationBarItemDefaults.colors(
      indicatorColor = MaterialTheme.colorScheme.primaryContainer,
      selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
      selectedTextColor = MaterialTheme.colorScheme.primary
    ),
    modifier = modifier
  )
}

@Composable
private fun FluidNavRailItem(
  selected: Boolean,
  onClick: () -> Unit,
  icon: @Composable () -> Unit,
  label: String,
  modifier: Modifier = Modifier
) {
  val iconScaleState = animateFloatAsState(
    targetValue = if (selected) 1.15f else 1f,
    animationSpec = spring(
      dampingRatio = Spring.DampingRatioMediumBouncy,
      stiffness = Spring.StiffnessMedium
    ),
    label = "nav_rail_icon_scale"
  )

  NavigationRailItem(
    selected = selected,
    onClick = onClick,
    icon = {
      Box(
        modifier = Modifier.graphicsLayer {
          val s = iconScaleState.value
          scaleX = s
          scaleY = s
        }
      ) {
        icon()
      }
    },
    label = { Text(label) },
    colors = NavigationRailItemDefaults.colors(
      indicatorColor = MaterialTheme.colorScheme.primaryContainer,
      selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
      selectedTextColor = MaterialTheme.colorScheme.primary
    ),
    modifier = modifier
  )
}
