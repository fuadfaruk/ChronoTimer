package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppSessionState
import com.example.data.PresetDefaults
import com.example.data.PresetRepository
import com.example.model.IntervalConfig
import com.example.model.IntervalPhase
import com.example.model.IntervalStep
import com.example.model.LapItem
import com.example.model.StopwatchStats
import com.example.model.TimerItem
import com.example.model.TimerPreset
import com.example.notification.ActiveNotificationKind
import com.example.notification.TimerNotificationController
import com.example.notification.TimerNotificationDelegate
import com.example.notification.TimerNotificationSnapshot
import com.example.ui.theme.AppThemeMode
import com.example.util.CustomAudioPlayer
import com.example.util.NoiseProfile
import com.example.util.SoundHapticHelper
import com.example.util.VoiceMaskingNoiseGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class AppTab {
  STOPWATCH,
  TIMER,
  INTERVAL,
  PRESETS
}

@Immutable
data class StopwatchUiState(
  val elapsedMillis: Long = 0L,
  val isRunning: Boolean = false,
  val laps: List<LapItem> = emptyList(),
  val stats: StopwatchStats = StopwatchStats()
)

@Immutable
data class StopwatchControlsState(
  val isRunning: Boolean = false,
  val hasElapsed: Boolean = false,
  val laps: List<LapItem> = emptyList(),
  val stats: StopwatchStats = StopwatchStats()
)

@Immutable
data class IntervalUiState(
  val config: IntervalConfig = PresetDefaults.defaultIntervalConfigs.first(),
  val phase: IntervalPhase = IntervalPhase.READY,
  val phaseRemainingSeconds: Int = 0,
  val phaseRemainingMillis: Long = 0L,
  val phaseTotalMillis: Long = 0L,
  val currentSet: Int = 1,
  val currentStepIndex: Int = 0,
  val isRunning: Boolean = false,
  val hasStarted: Boolean = false,
  val progressInPhase: Float = 1f,
  val isCompletionRinging: Boolean = false
) {
  val currentStep: IntervalStep?
    get() = config.steps.getOrNull(currentStepIndex)
}

@Immutable
data class TimerUiState(
  val timers: List<TimerItem> = listOf(
    TimerItem(
      id = "default_timer",
      title = "Study Session",
      initialDurationMillis = 25 * 60 * 1000L,
      remainingMillis = 25 * 60 * 1000L,
      isRunning = false,
      colorHex = 0xFF00E5FF
    )
  ),
  val selectedTimerId: String = "default_timer",
  val ringingTimerId: String? = null
)

@Immutable
data class SettingsState(
  val soundEnabled: Boolean = true,
  val vibrationEnabled: Boolean = true,
  val keepScreenOn: Boolean = true,
  val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  val dynamicColorEnabled: Boolean = true,
  val whiteNoiseEnabled: Boolean = true,
  val whiteNoiseProfile: NoiseProfile = NoiseProfile.VOICE_MASKING,
  val whiteNoiseVolume: Float = 0.7f,
  val isWhiteNoisePlaying: Boolean = false,
  val previewingProfile: NoiseProfile? = null,
  val customAudioUri: String? = null,
  val customAudioName: String? = null,
  val customAudioError: String? = null,
  val quickAddSeconds: Int = 300
)

@Immutable
data class DefaultsVisibilityState(
  val visibleQuickTimersCount: Int = PresetDefaults.defaultQuickTimerDurations.size,
  val totalQuickTimersCount: Int = PresetDefaults.defaultQuickTimerDurations.size,
  val visibleTimerPresetsCount: Int = PresetDefaults.defaultTimerPresets.size,
  val totalTimerPresetsCount: Int = PresetDefaults.defaultTimerPresets.size,
  val visibleIntervalPresetsCount: Int = PresetDefaults.defaultIntervalConfigs.size,
  val totalIntervalPresetsCount: Int = PresetDefaults.defaultIntervalConfigs.size
) {
  val hasAnyQuickTimers: Boolean get() = visibleQuickTimersCount > 0
  val hasAnyTimerPresets: Boolean get() = visibleTimerPresetsCount > 0
  val hasAnyIntervalPresets: Boolean get() = visibleIntervalPresetsCount > 0
  val hasAnyDefaults: Boolean get() = hasAnyQuickTimers || hasAnyTimerPresets || hasAnyIntervalPresets
}

/**
 * Discrete, low-frequency state for the root Activity shell so 16ms/100ms timer ticks
 * never trigger recomposition of the top bar, bottom bar, or ambient backdrop.
 */
@Immutable
data class RootShellUiState(
  val currentTab: AppTab = AppTab.TIMER,
  val isAnyActive: Boolean = false,
  val anyTimerRunning: Boolean = false,
  val isIntervalRunning: Boolean = false,
  val isTimerFullScreen: Boolean = false,
  val keepScreenOn: Boolean = true,
  val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
  val dynamicColorEnabled: Boolean = true,
  val activeTimerColorHex: Long? = 0xFF00E5FF,
  val intervalPhase: IntervalPhase = IntervalPhase.READY,
  val intervalIsMultiStep: Boolean = false,
  val intervalStepColorHex: Long? = null
)

class ChronoViewModel(application: Application) : AndroidViewModel(application), TimerNotificationDelegate {

  private val repository = PresetRepository(application)
  val soundHapticHelper = SoundHapticHelper(application)
  val noiseGenerator = VoiceMaskingNoiseGenerator()
  val customAudioPlayer = CustomAudioPlayer(application)
  private var isPreviewActive = false
  private var previewProfile: NoiseProfile? = null
  private var previewCustomAudioUri: String? = null

  @Volatile
  private var customPresetsModified = false

  @Volatile
  private var customIntervalPresetsModified = false

  private val _currentTab = MutableStateFlow(AppTab.TIMER)
  val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

  private val _selectedPresetsCategory = MutableStateFlow("All")
  val selectedPresetsCategory: StateFlow<String> = _selectedPresetsCategory.asStateFlow()

  // Stopwatch state
  private val _stopwatchState = MutableStateFlow(StopwatchUiState())
  val stopwatchState: StateFlow<StopwatchUiState> = _stopwatchState.asStateFlow()
  private var stopwatchJob: Job? = null
  private var stopwatchStartTime: Long = 0L
  private var stopwatchAccumulatedTime: Long = 0L

  val stopwatchControlsState: StateFlow<StopwatchControlsState> = _stopwatchState
    .map { s ->
      StopwatchControlsState(
        isRunning = s.isRunning,
        hasElapsed = s.elapsedMillis > 0L,
        laps = s.laps,
        stats = s.stats
      )
    }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StopwatchControlsState())

  // Timer state
  private val _timerState = MutableStateFlow(TimerUiState())
  val timerState: StateFlow<TimerUiState> = _timerState.asStateFlow()
  private var timerTickerJob: Job? = null

  private val emptyFallbackIntervalConfig = IntervalConfig(
    id = "custom_blank",
    name = "Custom Interval",
    warmupSec = 0,
    workSec = 25 * 60,
    restSec = 5 * 60,
    sets = 4,
    isCustom = false
  )

  private val _removedDefaultQuickTimers = MutableStateFlow(repository.getRemovedDefaultQuickTimers())
  private val _removedDefaultTimerPresetIds = MutableStateFlow(repository.getRemovedDefaultTimerPresets())
  private val _removedDefaultIntervalIds = MutableStateFlow(repository.getRemovedDefaultIntervalPresets())

  val visibleDefaultQuickTimers: StateFlow<List<Int>> = _removedDefaultQuickTimers
    .map { removed -> PresetDefaults.defaultQuickTimerDurations.filterNot { it in removed } }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = PresetDefaults.defaultQuickTimerDurations.filterNot { it in _removedDefaultQuickTimers.value }
    )

  val visibleDefaultTimerPresets: StateFlow<List<TimerPreset>> = _removedDefaultTimerPresetIds
    .map { removed -> PresetDefaults.defaultTimerPresets.filterNot { it.id in removed } }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = PresetDefaults.defaultTimerPresets.filterNot { it.id in _removedDefaultTimerPresetIds.value }
    )

  val visibleDefaultIntervalConfigs: StateFlow<List<IntervalConfig>> = _removedDefaultIntervalIds
    .map { removed -> PresetDefaults.defaultIntervalConfigs.filterNot { it.id in removed } }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = PresetDefaults.defaultIntervalConfigs.filterNot { it.id in _removedDefaultIntervalIds.value }
    )

  val defaultsVisibility: StateFlow<DefaultsVisibilityState> = combine(
    _removedDefaultQuickTimers,
    _removedDefaultTimerPresetIds,
    _removedDefaultIntervalIds
  ) { removedQuick, removedTimer, removedInterval ->
    DefaultsVisibilityState(
      visibleQuickTimersCount = PresetDefaults.defaultQuickTimerDurations.count { it !in removedQuick },
      totalQuickTimersCount = PresetDefaults.defaultQuickTimerDurations.size,
      visibleTimerPresetsCount = PresetDefaults.defaultTimerPresets.count { it.id !in removedTimer },
      totalTimerPresetsCount = PresetDefaults.defaultTimerPresets.size,
      visibleIntervalPresetsCount = PresetDefaults.defaultIntervalConfigs.count { it.id !in removedInterval },
      totalIntervalPresetsCount = PresetDefaults.defaultIntervalConfigs.size
    )
  }.stateIn(
    scope = viewModelScope,
    started = SharingStarted.Eagerly,
    initialValue = DefaultsVisibilityState(
      visibleQuickTimersCount = PresetDefaults.defaultQuickTimerDurations.count { it !in _removedDefaultQuickTimers.value },
      totalQuickTimersCount = PresetDefaults.defaultQuickTimerDurations.size,
      visibleTimerPresetsCount = PresetDefaults.defaultTimerPresets.count { it.id !in _removedDefaultTimerPresetIds.value },
      totalTimerPresetsCount = PresetDefaults.defaultTimerPresets.size,
      visibleIntervalPresetsCount = PresetDefaults.defaultIntervalConfigs.count { it.id !in _removedDefaultIntervalIds.value },
      totalIntervalPresetsCount = PresetDefaults.defaultIntervalConfigs.size
    )
  )

  // Interval state
  private val _intervalState = MutableStateFlow(
    (PresetDefaults.defaultIntervalConfigs.firstOrNull { it.id !in _removedDefaultIntervalIds.value }
      ?: emptyFallbackIntervalConfig).let { initial ->
      val initialSec = initialIntervalSeconds(initial)
      IntervalUiState(
        config = initial,
        phaseRemainingSeconds = initialSec,
        phaseRemainingMillis = initialSec * 1000L,
        phaseTotalMillis = initialSec * 1000L
      )
    }
  )
  val intervalState: StateFlow<IntervalUiState> = _intervalState.asStateFlow()
  private var intervalJob: Job? = null

  // Presets state
  private val _customPresets = MutableStateFlow<List<TimerPreset>>(emptyList())
  val customPresets: StateFlow<List<TimerPreset>> = _customPresets.asStateFlow()

  private val _customIntervalPresets = MutableStateFlow<List<IntervalConfig>>(emptyList())
  val customIntervalPresets: StateFlow<List<IntervalConfig>> = _customIntervalPresets.asStateFlow()

  // Settings
  private val _settings = MutableStateFlow(
    SettingsState(
      soundEnabled = repository.getSoundEnabled(),
      vibrationEnabled = repository.getVibrationEnabled(),
      keepScreenOn = repository.getKeepScreenOn(),
      themeMode = try {
        AppThemeMode.valueOf(repository.getThemeMode())
      } catch (_: Exception) {
        AppThemeMode.SYSTEM
      },
      dynamicColorEnabled = repository.getDynamicColorEnabled(),
      whiteNoiseEnabled = repository.getWhiteNoiseEnabled(),
      whiteNoiseProfile = try {
        NoiseProfile.valueOf(repository.getWhiteNoiseProfile())
      } catch (_: Exception) {
        NoiseProfile.VOICE_MASKING
      },
      whiteNoiseVolume = repository.getWhiteNoiseVolume(),
      isWhiteNoisePlaying = false,
      customAudioUri = repository.getCustomAudioUri(),
      customAudioName = repository.getCustomAudioName(),
      quickAddSeconds = repository.getQuickAddSeconds()
    )
  )
  val settings: StateFlow<SettingsState> = _settings.asStateFlow()

  init {
    TimerNotificationController.attachDelegate(this)
    restoreSessionState()
    viewModelScope.launch(Dispatchers.IO) {
      val loadedPresets = repository.loadCustomPresets()
      if (!customPresetsModified) {
        _customPresets.value = loadedPresets
      }
      val loadedIntervals = repository.loadCustomIntervalPresets()
      if (!customIntervalPresetsModified) {
        _customIntervalPresets.value = loadedIntervals
        val currentInterval = _intervalState.value
        if (currentInterval.config.id == emptyFallbackIntervalConfig.id &&
          !currentInterval.hasStarted &&
          !currentInterval.isRunning &&
          loadedIntervals.isNotEmpty()
        ) {
          selectIntervalConfig(loadedIntervals.first())
        }
      }
    }
  }

  private fun buildRootShellUiState(
    tab: AppTab,
    stopwatch: StopwatchUiState,
    timer: TimerUiState,
    interval: IntervalUiState,
    currentSettings: SettingsState
  ): RootShellUiState {
    val activeTimer = timer.timers.find { it.id == timer.selectedTimerId }
      ?: timer.timers.firstOrNull()
    val anyTimerRunning = timer.timers.any { it.isRunning }
    val isAnyActive = stopwatch.isRunning || anyTimerRunning || interval.isRunning
    val isTimerFullScreen = (tab == AppTab.TIMER && activeTimer?.hasStarted == true) ||
      (tab == AppTab.INTERVAL && interval.hasStarted)

    return RootShellUiState(
      currentTab = tab,
      isAnyActive = isAnyActive,
      anyTimerRunning = anyTimerRunning,
      isIntervalRunning = interval.isRunning,
      isTimerFullScreen = isTimerFullScreen,
      keepScreenOn = currentSettings.keepScreenOn,
      themeMode = currentSettings.themeMode,
      dynamicColorEnabled = currentSettings.dynamicColorEnabled,
      activeTimerColorHex = activeTimer?.colorHex,
      intervalPhase = interval.phase,
      intervalIsMultiStep = interval.config.isMultiStep,
      intervalStepColorHex = interval.currentStep?.colorHex
    )
  }

  val rootShellState: StateFlow<RootShellUiState> = combine(
    _currentTab,
    _stopwatchState,
    _timerState,
    _intervalState,
    _settings
  ) { tab, stopwatch, timer, interval, currentSettings ->
    buildRootShellUiState(tab, stopwatch, timer, interval, currentSettings)
  }
    .distinctUntilChanged()
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = buildRootShellUiState(
        tab = _currentTab.value,
        stopwatch = _stopwatchState.value,
        timer = _timerState.value,
        interval = _intervalState.value,
        currentSettings = _settings.value
      )
    )

  fun setTab(tab: AppTab) {
    if (_currentTab.value == tab) return
    _currentTab.value = tab
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)
    persistSessionState()
  }

  fun setPresetsCategory(category: String) {
    if (_selectedPresetsCategory.value == category) return
    _selectedPresetsCategory.value = category
    persistSessionState()
  }

  // -------------------------------------------------------------
  // STOPWATCH CONTROLS
  // -------------------------------------------------------------
  fun startStopwatch() {
    if (_stopwatchState.value.isRunning) return
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    stopwatchStartTime = SystemClock.elapsedRealtime()
    _stopwatchState.update { it.copy(isRunning = true) }
    startStopwatchTicker()
    persistSessionState()
  }

  private fun startStopwatchTicker() {
    stopwatchJob?.cancel()
    stopwatchJob = viewModelScope.launch {
      while (isActive && _stopwatchState.value.isRunning) {
        val now = SystemClock.elapsedRealtime()
        val total = stopwatchAccumulatedTime + (now - stopwatchStartTime)
        _stopwatchState.update { it.copy(elapsedMillis = total) }
        delay(16)
      }
    }
  }

  fun pauseStopwatch() {
    if (!_stopwatchState.value.isRunning) return
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    val now = SystemClock.elapsedRealtime()
    stopwatchAccumulatedTime += (now - stopwatchStartTime)
    stopwatchJob?.cancel()
    stopwatchJob = null
    _stopwatchState.update { it.copy(isRunning = false, elapsedMillis = stopwatchAccumulatedTime) }
    persistSessionState()
  }

  fun resetStopwatch() {
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    stopwatchJob?.cancel()
    stopwatchJob = null
    stopwatchStartTime = 0L
    stopwatchAccumulatedTime = 0L
    _stopwatchState.value = StopwatchUiState()
    persistSessionState()
  }

  fun recordLap() {
    val current = _stopwatchState.value
    if (current.elapsedMillis == 0L) return

    soundHapticHelper.playLapSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateLap(_settings.value.vibrationEnabled)

    val previousTotal = current.laps.firstOrNull()?.overallTimeMillis ?: 0L
    val lapDelta = current.elapsedMillis - previousTotal
    val newLapNumber = current.laps.size + 1

    val newLap = LapItem(
      lapNumber = newLapNumber,
      lapTimeMillis = lapDelta,
      overallTimeMillis = current.elapsedMillis
    )

    val updatedLaps = listOf(newLap) + current.laps

    var bestIdx: Int? = null
    var worstIdx: Int? = null
    var totalTime = 0L

    if (updatedLaps.size >= 2) {
      var minTime = Long.MAX_VALUE
      var maxTime = Long.MIN_VALUE
      updatedLaps.forEachIndexed { index, lap ->
        totalTime += lap.lapTimeMillis
        if (lap.lapTimeMillis < minTime) {
          minTime = lap.lapTimeMillis
          bestIdx = index
        }
        if (lap.lapTimeMillis > maxTime) {
          maxTime = lap.lapTimeMillis
          worstIdx = index
        }
      }
    } else {
      totalTime = updatedLaps.firstOrNull()?.lapTimeMillis ?: 0L
    }

    val avg = if (updatedLaps.isNotEmpty()) totalTime / updatedLaps.size else 0L
    val stats = StopwatchStats(
      bestLapIndex = bestIdx,
      worstLapIndex = worstIdx,
      averageLapMillis = avg
    )

    _stopwatchState.update {
      it.copy(laps = updatedLaps, stats = stats)
    }
    persistSessionState()
  }

  // -------------------------------------------------------------
  // TIMER CONTROLS (Idle-Gated Ticker)
  // -------------------------------------------------------------
  private fun ensureTimerTickerRunning() {
    if (timerTickerJob?.isActive == true) return
    timerTickerJob = viewModelScope.launch {
      var lastTick = SystemClock.elapsedRealtime()
      while (isActive) {
        delay(100)
        val currentState = _timerState.value
        if (currentState.timers.none { it.isRunning }) {
          break
        }

        val now = SystemClock.elapsedRealtime()
        val delta = now - lastTick
        lastTick = now

        var alarmTriggered = false
        var anyStillRunning = false
        var ringingId: String? = currentState.ringingTimerId

        val updated = currentState.timers.map { timer ->
          if (timer.isRunning) {
            val newRemaining = (timer.remainingMillis - delta).coerceAtLeast(0L)
            if (newRemaining == 0L && !timer.isFinished) {
              ringingId = timer.id
              alarmTriggered = true
              soundHapticHelper.startAlarmAlert(
                _settings.value.soundEnabled,
                _settings.value.vibrationEnabled
              )
              timer.copy(
                remainingMillis = 0L,
                isRunning = false,
                isFinished = true,
                hasStarted = false
              )
            } else {
              anyStillRunning = true
              timer.copy(remainingMillis = newRemaining)
            }
          } else {
            timer
          }
        }

        _timerState.update { it.copy(timers = updated, ringingTimerId = ringingId) }
        if (alarmTriggered) {
          syncWhiteNoise()
          persistSessionState()
          notifyMinimizedTimerChanged(ActiveNotificationKind.TIMER, ringingId)
        }
        if (!anyStillRunning) {
          break
        }
      }
      timerTickerJob = null
    }
  }

  fun selectTimer(timerId: String) {
    _timerState.update { it.copy(selectedTimerId = timerId) }
    persistSessionState()
  }

  fun startTimer(timerId: String) {
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    _timerState.update { state ->
      val updated = state.timers.map { timer ->
        if (timer.id == timerId) {
          val remaining = if (timer.remainingMillis <= 0L) timer.initialDurationMillis else timer.remainingMillis
          timer.copy(isRunning = true, remainingMillis = remaining, isFinished = false, hasStarted = true)
        } else {
          timer
        }
      }
      state.copy(timers = updated)
    }
    ensureTimerTickerRunning()
    syncWhiteNoise()
    persistSessionState()
  }

  fun pauseTimer(timerId: String) {
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    _timerState.update { state ->
      val updated = state.timers.map { timer ->
        if (timer.id == timerId) timer.copy(isRunning = false) else timer
      }
      state.copy(timers = updated)
    }
    syncWhiteNoise()
    persistSessionState()
  }

  fun resetTimer(timerId: String) {
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    var shouldStopAlarm = false
    _timerState.update { state ->
      val updated = state.timers.map { timer ->
        if (timer.id == timerId) {
          timer.copy(
            isRunning = false,
            remainingMillis = timer.initialDurationMillis,
            isFinished = false,
            hasStarted = false
          )
        } else {
          timer
        }
      }
      val ringing = if (state.ringingTimerId == timerId) {
        shouldStopAlarm = true
        null
      } else {
        state.ringingTimerId
      }
      state.copy(timers = updated, ringingTimerId = ringing)
    }
    if (shouldStopAlarm) {
      soundHapticHelper.stopAlarmAlert()
    }
    syncWhiteNoise()
    persistSessionState()
  }

  fun addTimeToTimer(timerId: String, additionalSeconds: Long) {
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    val addMillis = additionalSeconds * 1000L
    _timerState.update { state ->
      val updated = state.timers.map { timer ->
        if (timer.id == timerId) {
          val newRem = timer.remainingMillis + addMillis
          val newInit = if (timer.initialDurationMillis < newRem) newRem else timer.initialDurationMillis
          timer.copy(remainingMillis = newRem, initialDurationMillis = newInit, isFinished = false)
        } else {
          timer
        }
      }
      state.copy(timers = updated)
    }
    persistSessionState()
  }

  fun createTimer(title: String, durationSeconds: Long, colorHex: Long = 0xFF00E5FF) {
    val durationMillis = (durationSeconds.coerceAtLeast(1L)) * 1000L
    val newId = UUID.randomUUID().toString()
    val newTimer = TimerItem(
      id = newId,
      title = title.ifBlank { "Timer" },
      initialDurationMillis = durationMillis,
      remainingMillis = durationMillis,
      isRunning = false,
      colorHex = colorHex
    )
    _timerState.update {
      it.copy(timers = it.timers + newTimer, selectedTimerId = newId)
    }
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    persistSessionState()
  }

  fun updateCurrentTimerDuration(timerId: String, durationSeconds: Long) {
    val durationMillis = (durationSeconds.coerceAtLeast(1L)) * 1000L
    _timerState.update { state ->
      val updated = state.timers.map { timer ->
        if (timer.id == timerId) {
          timer.copy(
            initialDurationMillis = durationMillis,
            remainingMillis = durationMillis,
            isRunning = false,
            isFinished = false,
            hasStarted = false
          )
        } else {
          timer
        }
      }
      state.copy(timers = updated)
    }
    syncWhiteNoise()
    persistSessionState()
  }

  fun deleteTimer(timerId: String) {
    _timerState.update { state ->
      val filtered = state.timers.filter { it.id != timerId }
      val safeList = if (filtered.isEmpty()) {
        listOf(
          TimerItem(
            id = "default_timer",
            title = "Quick Timer",
            initialDurationMillis = 5 * 60 * 1000L,
            remainingMillis = 5 * 60 * 1000L,
            isRunning = false
          )
        )
      } else {
        filtered
      }
      val nextSelected = if (state.selectedTimerId == timerId) safeList.first().id else state.selectedTimerId
      state.copy(timers = safeList, selectedTimerId = nextSelected)
    }
    syncWhiteNoise()
    persistSessionState()
  }

  fun dismissAlarm() {
    soundHapticHelper.stopAlarmAlert()
    _timerState.update { it.copy(ringingTimerId = null) }
    persistSessionState()
  }

  fun applyPresetToTimer(preset: TimerPreset, startImmediately: Boolean = true) {
    val durationMillis = preset.durationSeconds * 1000L
    val newId = UUID.randomUUID().toString()
    val newTimer = TimerItem(
      id = newId,
      title = preset.title,
      initialDurationMillis = durationMillis,
      remainingMillis = durationMillis,
      isRunning = startImmediately,
      hasStarted = startImmediately,
      colorHex = preset.colorHex
    )
    _timerState.update {
      it.copy(timers = listOf(newTimer) + it.timers, selectedTimerId = newId)
    }
    _currentTab.value = AppTab.TIMER
    if (startImmediately) {
      soundHapticHelper.playClickSound(_settings.value.soundEnabled)
      ensureTimerTickerRunning()
      syncWhiteNoise()
    }
    persistSessionState()
  }

  // -------------------------------------------------------------
  // INTERVAL / HIIT CONTROLS
  // -------------------------------------------------------------
  private fun initialIntervalSeconds(config: IntervalConfig): Int {
    return if (config.isMultiStep) {
      config.steps.firstOrNull()?.durationSeconds ?: 0
    } else {
      if (config.warmupSec > 0) config.warmupSec else config.workSec
    }
  }

  private fun stopIntervalAlarmIfRinging() {
    if (_intervalState.value.isCompletionRinging) {
      soundHapticHelper.stopAlarmAlert()
    }
  }

  fun dismissIntervalAlarm() {
    soundHapticHelper.stopAlarmAlert()
    _intervalState.update { it.copy(isCompletionRinging = false) }
    persistSessionState()
  }

  fun selectIntervalConfig(config: IntervalConfig) {
    stopIntervalAlarmIfRinging()
    pauseInterval(playClick = false)
    val initialSec = initialIntervalSeconds(config)
    _intervalState.value = IntervalUiState(
      config = config,
      phase = IntervalPhase.READY,
      phaseRemainingSeconds = initialSec,
      phaseRemainingMillis = initialSec * 1000L,
      phaseTotalMillis = initialSec * 1000L,
      currentSet = 1,
      currentStepIndex = 0,
      isRunning = false,
      hasStarted = false,
      progressInPhase = 1f,
      isCompletionRinging = false
    )
    syncWhiteNoise()
    persistSessionState()
  }

  fun applyIntervalPreset(config: IntervalConfig, startImmediately: Boolean = true) {
    selectIntervalConfig(config)
    _currentTab.value = AppTab.INTERVAL
    if (startImmediately) {
      startInterval()
    } else {
      persistSessionState()
    }
  }

  fun restartInterval() {
    resetInterval(playClick = false)
    startInterval()
  }

  fun startInterval() {
    if (_intervalState.value.isRunning) return
    val current = _intervalState.value
    stopIntervalAlarmIfRinging()

    soundHapticHelper.playCountdownBeep(_settings.value.soundEnabled, isFinalGo = true)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    if (current.config.isMultiStep) {
      val steps = current.config.steps
      if (steps.isEmpty()) return

      val isRestartFromFinished = current.phase == IntervalPhase.FINISHED
      val startStepIndex = if (isRestartFromFinished) 0 else current.currentStepIndex.coerceIn(0, steps.lastIndex)
      val startSet = if (isRestartFromFinished) 1 else current.currentSet.coerceIn(1, current.config.repeatCount.coerceAtLeast(1))
      val stepDuration = steps[startStepIndex].durationSeconds.coerceAtLeast(1)
      val stepTotalMillis = stepDuration * 1000L
      val isFreshStart = isRestartFromFinished || current.phase == IntervalPhase.READY || current.phaseRemainingMillis <= 0L
      val initialMillis = if (isFreshStart) {
        if (current.phase == IntervalPhase.READY && current.phaseRemainingMillis > stepTotalMillis) {
          current.phaseRemainingMillis
        } else {
          stepTotalMillis
        }
      } else {
        current.phaseRemainingMillis
      }
      val effectiveTotalMillis = maxOf(stepTotalMillis, current.phaseTotalMillis, initialMillis)
      val initialSeconds = ((initialMillis + 999L) / 1000L).toInt().coerceAtLeast(1)

      _intervalState.update {
        it.copy(
          isRunning = true,
          hasStarted = true,
          phase = IntervalPhase.WORK,
          currentStepIndex = startStepIndex,
          currentSet = startSet,
          phaseRemainingSeconds = initialSeconds,
          phaseRemainingMillis = initialMillis,
          phaseTotalMillis = effectiveTotalMillis,
          progressInPhase = (initialMillis.toFloat() / effectiveTotalMillis.toFloat()).coerceIn(0f, 1f),
          isCompletionRinging = false
        )
      }
    } else {
      val isRestartFromFinished = current.phase == IntervalPhase.FINISHED
      val startSet = if (isRestartFromFinished) 1 else current.currentSet.coerceIn(1, current.config.sets.coerceAtLeast(1))
      val nextPhase = if (isRestartFromFinished || current.phase == IntervalPhase.READY) {
        if (current.config.warmupSec > 0) IntervalPhase.PREPARE else IntervalPhase.WORK
      } else {
        current.phase
      }

      val phaseTotalSec = when (nextPhase) {
        IntervalPhase.PREPARE -> current.config.warmupSec
        IntervalPhase.WORK -> current.config.workSec
        IntervalPhase.REST -> current.config.restSec
        else -> current.config.workSec
      }.coerceAtLeast(1)
      val baseTotalMillis = phaseTotalSec * 1000L
      val initialMillis = if (isRestartFromFinished || current.phaseRemainingMillis <= 0L) {
        baseTotalMillis
      } else {
        current.phaseRemainingMillis
      }
      val effectiveTotalMillis = maxOf(baseTotalMillis, current.phaseTotalMillis, initialMillis)
      val initialSeconds = ((initialMillis + 999L) / 1000L).toInt().coerceAtLeast(1)

      _intervalState.update {
        it.copy(
          isRunning = true,
          hasStarted = true,
          phase = nextPhase,
          currentSet = startSet,
          phaseRemainingSeconds = initialSeconds,
          phaseRemainingMillis = initialMillis,
          phaseTotalMillis = effectiveTotalMillis,
          progressInPhase = (initialMillis.toFloat() / effectiveTotalMillis.toFloat()).coerceIn(0f, 1f),
          isCompletionRinging = false
        )
      }
    }

    syncWhiteNoise()
    startIntervalTicker()
    persistSessionState()
  }

  private fun startIntervalTicker() {
    intervalJob?.cancel()
    intervalJob = viewModelScope.launch {
      var lastTick = SystemClock.elapsedRealtime()
      while (isActive && _intervalState.value.isRunning) {
        delay(100)
        val s = _intervalState.value
        if (!s.isRunning) break

        val now = SystemClock.elapsedRealtime()
        val delta = (now - lastTick).coerceAtLeast(0L)
        lastTick = now

        val newMillis = (s.phaseRemainingMillis - delta).coerceAtLeast(0L)
        val newSec = ((newMillis + 999L) / 1000L).toInt().coerceAtLeast(0)

        if (newMillis <= 0L) {
          val willFinish = isIntervalSessionEnding(s)
          if (!willFinish) {
            soundHapticHelper.playCountdownBeep(_settings.value.soundEnabled, isFinalGo = true)
            soundHapticHelper.vibrateLap(_settings.value.vibrationEnabled)
          }
          advanceIntervalPhase(triggerAlarmOnFinish = true)
          lastTick = SystemClock.elapsedRealtime()
        } else {
          if (newSec != s.phaseRemainingSeconds && newSec in 1..3) {
            soundHapticHelper.playCountdownBeep(_settings.value.soundEnabled, isFinalGo = false)
          }
          val totalMillis = s.phaseTotalMillis
            .coerceAtLeast(totalSecondsForState(s) * 1000L)
            .coerceAtLeast(1L)
          val progress = (newMillis.toFloat() / totalMillis.toFloat()).coerceIn(0f, 1f)
          _intervalState.update {
            it.copy(
              phaseRemainingSeconds = newSec,
              phaseRemainingMillis = newMillis,
              progressInPhase = progress
            )
          }
        }
      }
    }
  }

  private fun totalSecondsForState(s: IntervalUiState): Int {
    return if (s.config.isMultiStep) {
      s.currentStep?.durationSeconds ?: 1
    } else {
      when (s.phase) {
        IntervalPhase.READY -> initialIntervalSeconds(s.config)
        IntervalPhase.PREPARE -> s.config.warmupSec
        IntervalPhase.WORK -> s.config.workSec
        IntervalPhase.REST -> s.config.restSec
        else -> s.config.workSec
      }
    }
  }

  private fun isIntervalSessionEnding(s: IntervalUiState): Boolean {
    return if (s.config.isMultiStep) {
      val steps = s.config.steps
      val totalCycles = s.config.repeatCount.coerceAtLeast(1)
      s.currentStepIndex + 1 >= steps.size && s.currentSet >= totalCycles
    } else {
      s.phase == IntervalPhase.WORK && s.currentSet >= s.config.sets
    }
  }

  private fun nextIntervalStateOnPhaseEnd(
    s: IntervalUiState,
    triggerAlarmOnFinish: Boolean
  ): IntervalUiState? {
    if (s.config.isMultiStep) {
      val steps = s.config.steps
      if (steps.isEmpty()) return null
      val totalCycles = s.config.repeatCount.coerceAtLeast(1)
      return if (s.currentStepIndex + 1 < steps.size) {
        val nextIdx = s.currentStepIndex + 1
        val nextStep = steps[nextIdx]
        val nextMillis = nextStep.durationSeconds * 1000L
        s.copy(
          phase = if (s.isRunning || s.hasStarted) IntervalPhase.WORK else s.phase,
          currentStepIndex = nextIdx,
          phaseRemainingSeconds = nextStep.durationSeconds,
          phaseRemainingMillis = nextMillis,
          phaseTotalMillis = nextMillis,
          progressInPhase = 1f
        )
      } else if (s.currentSet < totalCycles) {
        val nextStep = steps.first()
        val nextMillis = nextStep.durationSeconds * 1000L
        s.copy(
          phase = if (s.isRunning || s.hasStarted) IntervalPhase.WORK else s.phase,
          currentStepIndex = 0,
          currentSet = s.currentSet + 1,
          phaseRemainingSeconds = nextStep.durationSeconds,
          phaseRemainingMillis = nextMillis,
          phaseTotalMillis = nextMillis,
          progressInPhase = 1f
        )
      } else {
        s.copy(
          phase = IntervalPhase.FINISHED,
          phaseRemainingSeconds = 0,
          phaseRemainingMillis = 0L,
          phaseTotalMillis = 0L,
          isRunning = false,
          hasStarted = false,
          progressInPhase = 0f,
          isCompletionRinging = triggerAlarmOnFinish
        )
      }
    }

    return when (s.phase) {
      IntervalPhase.PREPARE -> {
        val nextMillis = s.config.workSec * 1000L
        s.copy(
          phase = IntervalPhase.WORK,
          phaseRemainingSeconds = s.config.workSec,
          phaseRemainingMillis = nextMillis,
          phaseTotalMillis = nextMillis,
          progressInPhase = 1f
        )
      }
      IntervalPhase.WORK -> {
        if (s.currentSet >= s.config.sets) {
          s.copy(
            phase = IntervalPhase.FINISHED,
            phaseRemainingSeconds = 0,
            phaseRemainingMillis = 0L,
            phaseTotalMillis = 0L,
            isRunning = false,
            hasStarted = false,
            progressInPhase = 0f,
            isCompletionRinging = triggerAlarmOnFinish
          )
        } else if (s.config.restSec > 0) {
          val nextMillis = s.config.restSec * 1000L
          s.copy(
            phase = IntervalPhase.REST,
            phaseRemainingSeconds = s.config.restSec,
            phaseRemainingMillis = nextMillis,
            phaseTotalMillis = nextMillis,
            progressInPhase = 1f
          )
        } else {
          val nextMillis = s.config.workSec * 1000L
          s.copy(
            phase = IntervalPhase.WORK,
            phaseRemainingSeconds = s.config.workSec,
            phaseRemainingMillis = nextMillis,
            phaseTotalMillis = nextMillis,
            currentSet = s.currentSet + 1,
            progressInPhase = 1f
          )
        }
      }
      IntervalPhase.REST -> {
        val nextMillis = s.config.workSec * 1000L
        s.copy(
          phase = IntervalPhase.WORK,
          phaseRemainingSeconds = s.config.workSec,
          phaseRemainingMillis = nextMillis,
          phaseTotalMillis = nextMillis,
          currentSet = s.currentSet + 1,
          progressInPhase = 1f
        )
      }
      else -> null
    }
  }

  private fun advanceIntervalPhase(triggerAlarmOnFinish: Boolean = true) {
    val s = _intervalState.value
    val next = nextIntervalStateOnPhaseEnd(s, triggerAlarmOnFinish) ?: return
    if (next.phase == IntervalPhase.FINISHED) {
      if (triggerAlarmOnFinish) {
        soundHapticHelper.startAlarmAlert(_settings.value.soundEnabled, _settings.value.vibrationEnabled)
      }
      intervalJob?.cancel()
      intervalJob = null
    }
    _intervalState.value = next
    syncWhiteNoise()
    persistSessionState()
    notifyMinimizedTimerChanged(ActiveNotificationKind.INTERVAL, next.config.id)
  }

  fun skipToNextIntervalStep() {
    val s = _intervalState.value
    stopIntervalAlarmIfRinging()
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    if (s.config.isMultiStep) {
      val steps = s.config.steps
      if (steps.isEmpty()) return
      if (s.phase == IntervalPhase.READY || s.phase == IntervalPhase.FINISHED) {
        val nextIdx = if (s.phase == IntervalPhase.FINISHED) 0 else (s.currentStepIndex + 1) % steps.size
        val nextSet = if (s.phase == IntervalPhase.FINISHED) 1 else s.currentSet
        val step = steps[nextIdx]
        val nextMillis = step.durationSeconds * 1000L
        _intervalState.update {
          it.copy(
            phase = IntervalPhase.READY,
            currentStepIndex = nextIdx,
            currentSet = nextSet,
            phaseRemainingSeconds = step.durationSeconds,
            phaseRemainingMillis = nextMillis,
            phaseTotalMillis = nextMillis,
            hasStarted = false,
            progressInPhase = 1f,
            isCompletionRinging = false
          )
        }
        syncWhiteNoise()
        persistSessionState()
      } else {
        advanceIntervalPhase(triggerAlarmOnFinish = s.isRunning)
      }
      return
    }

    when (s.phase) {
      IntervalPhase.READY -> {
        if (s.config.warmupSec > 0) {
          val nextMillis = s.config.workSec * 1000L
          _intervalState.update {
            it.copy(
              phase = IntervalPhase.WORK,
              currentSet = 1,
              phaseRemainingSeconds = it.config.workSec,
              phaseRemainingMillis = nextMillis,
              phaseTotalMillis = nextMillis,
              progressInPhase = 1f,
              isCompletionRinging = false
            )
          }
        } else if (s.config.restSec > 0 && s.currentSet < s.config.sets) {
          val nextMillis = s.config.restSec * 1000L
          _intervalState.update {
            it.copy(
              phase = IntervalPhase.REST,
              phaseRemainingSeconds = it.config.restSec,
              phaseRemainingMillis = nextMillis,
              phaseTotalMillis = nextMillis,
              progressInPhase = 1f,
              isCompletionRinging = false
            )
          }
        } else if (s.currentSet < s.config.sets) {
          val nextMillis = s.config.workSec * 1000L
          _intervalState.update {
            it.copy(
              phase = IntervalPhase.WORK,
              currentSet = it.currentSet + 1,
              phaseRemainingSeconds = it.config.workSec,
              phaseRemainingMillis = nextMillis,
              phaseTotalMillis = nextMillis,
              progressInPhase = 1f,
              isCompletionRinging = false
            )
          }
        } else {
          advanceIntervalPhase(triggerAlarmOnFinish = false)
        }
        syncWhiteNoise()
        persistSessionState()
      }
      IntervalPhase.FINISHED -> {
        val initialSec = initialIntervalSeconds(s.config)
        val initialMillis = initialSec * 1000L
        _intervalState.update {
          it.copy(
            phase = IntervalPhase.READY,
            currentSet = 1,
            phaseRemainingSeconds = initialSec,
            phaseRemainingMillis = initialMillis,
            phaseTotalMillis = initialMillis,
            hasStarted = false,
            progressInPhase = 1f,
            isCompletionRinging = false
          )
        }
        syncWhiteNoise()
        persistSessionState()
      }
      else -> {
        advanceIntervalPhase(triggerAlarmOnFinish = s.isRunning)
      }
    }
  }

  fun jumpToIntervalStep(stepIndex: Int, setNumber: Int? = null) {
    val s = _intervalState.value
    if (!s.config.isMultiStep || stepIndex !in s.config.steps.indices) return
    stopIntervalAlarmIfRinging()
    val step = s.config.steps[stepIndex]
    val nextMillis = step.durationSeconds * 1000L
    val totalCycles = s.config.repeatCount.coerceAtLeast(1)
    val nextSet = setNumber?.coerceIn(1, totalCycles)
      ?: if (s.phase == IntervalPhase.FINISHED) 1 else s.currentSet.coerceIn(1, totalCycles)
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    _intervalState.update {
      it.copy(
        currentStepIndex = stepIndex,
        currentSet = nextSet,
        phase = if (it.isRunning || it.hasStarted) IntervalPhase.WORK else IntervalPhase.READY,
        phaseRemainingSeconds = step.durationSeconds,
        phaseRemainingMillis = nextMillis,
        phaseTotalMillis = nextMillis,
        progressInPhase = 1f,
        isCompletionRinging = false
      )
    }
    syncWhiteNoise()
    persistSessionState()
  }

  fun jumpToStandardIntervalPhase(phase: IntervalPhase, setNumber: Int) {
    val s = _intervalState.value
    if (s.config.isMultiStep) return
    stopIntervalAlarmIfRinging()

    val clampedSet = setNumber.coerceIn(1, s.config.sets.coerceAtLeast(1))
    val targetPhase = when (phase) {
      IntervalPhase.PREPARE -> if (s.config.warmupSec > 0) IntervalPhase.PREPARE else IntervalPhase.WORK
      IntervalPhase.REST -> if (s.config.restSec > 0 && clampedSet < s.config.sets) IntervalPhase.REST else IntervalPhase.WORK
      IntervalPhase.WORK -> IntervalPhase.WORK
      else -> IntervalPhase.WORK
    }
    val durationSec = when (targetPhase) {
      IntervalPhase.PREPARE -> s.config.warmupSec
      IntervalPhase.REST -> s.config.restSec
      else -> s.config.workSec
    }.coerceAtLeast(1)
    val nextMillis = durationSec * 1000L

    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)
    _intervalState.update {
      it.copy(
        phase = targetPhase,
        currentSet = clampedSet,
        phaseRemainingSeconds = durationSec,
        phaseRemainingMillis = nextMillis,
        phaseTotalMillis = nextMillis,
        progressInPhase = 1f,
        isCompletionRinging = false
      )
    }
    syncWhiteNoise()
    persistSessionState()
  }

  fun addTimeToInterval(additionalSeconds: Long) {
    if (additionalSeconds <= 0L) return
    val current = _intervalState.value
    if (current.phase == IntervalPhase.FINISHED) return

    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
    soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)

    val addMillis = additionalSeconds * 1000L
    _intervalState.update { s ->
      val baseTotalMillis = totalSecondsForState(s).coerceAtLeast(1) * 1000L
      val currentTotal = maxOf(s.phaseTotalMillis, baseTotalMillis)
      val newRemMillis = s.phaseRemainingMillis + addMillis
      val newTotalMillis = maxOf(currentTotal, newRemMillis)
      val newSec = ((newRemMillis + 999L) / 1000L).toInt().coerceAtLeast(1)
      val newProgress = (newRemMillis.toFloat() / newTotalMillis.toFloat()).coerceIn(0f, 1f)
      s.copy(
        phaseRemainingMillis = newRemMillis,
        phaseRemainingSeconds = newSec,
        phaseTotalMillis = newTotalMillis,
        progressInPhase = newProgress
      )
    }
    persistSessionState()
  }

  fun pauseInterval(playClick: Boolean = true) {
    intervalJob?.cancel()
    intervalJob = null
    _intervalState.update { it.copy(isRunning = false) }
    syncWhiteNoise()
    if (playClick) {
      soundHapticHelper.playClickSound(_settings.value.soundEnabled)
      soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)
    }
    persistSessionState()
  }

  fun resetInterval(playClick: Boolean = true) {
    stopIntervalAlarmIfRinging()
    pauseInterval(playClick = false)
    val config = _intervalState.value.config
    val initialSec = initialIntervalSeconds(config)
    val initialMillis = initialSec * 1000L
    _intervalState.update {
      IntervalUiState(
        config = config,
        phase = IntervalPhase.READY,
        phaseRemainingSeconds = initialSec,
        phaseRemainingMillis = initialMillis,
        phaseTotalMillis = initialMillis,
        currentSet = 1,
        currentStepIndex = 0,
        isRunning = false,
        hasStarted = false,
        progressInPhase = 1f,
        isCompletionRinging = false
      )
    }
    syncWhiteNoise()
    if (playClick) {
      soundHapticHelper.playClickSound(_settings.value.soundEnabled)
      soundHapticHelper.vibrateClick(_settings.value.vibrationEnabled)
    }
    persistSessionState()
  }

  fun updateActiveIntervalStepSound(
    stepIndex: Int,
    sound: NoiseProfile?,
    customAudioUri: String? = null,
    customAudioName: String? = null
  ) {
    val current = _intervalState.value
    val config = current.config
    if (!config.isMultiStep || stepIndex !in config.steps.indices) return

    val updatedSteps = config.steps.mapIndexed { idx, step ->
      if (idx == stepIndex) {
        if (sound == NoiseProfile.CUSTOM_AUDIO) {
          step.copy(
            backgroundSound = sound,
            customAudioUri = customAudioUri ?: step.customAudioUri,
            customAudioName = customAudioName ?: step.customAudioName
          )
        } else {
          step.copy(backgroundSound = sound)
        }
      } else {
        step
      }
    }
    val updatedConfig = config.copy(steps = updatedSteps)
    _intervalState.update { it.copy(config = updatedConfig) }

    if (updatedConfig.isCustom && _customIntervalPresets.value.any { it.id == updatedConfig.id }) {
      val updatedPresets = _customIntervalPresets.value.map {
        if (it.id == updatedConfig.id) updatedConfig else it
      }
      _customIntervalPresets.value = updatedPresets
      viewModelScope.launch(Dispatchers.IO) {
        repository.saveCustomIntervalPresets(updatedPresets)
      }
    }
    syncWhiteNoise()
    persistSessionState()
  }

  fun takeAudioPermissionAndResolveName(
    uri: Uri,
    onResolved: (uriString: String, displayName: String) -> Unit
  ) {
    val appContext = getApplication<Application>()
    try {
      appContext.contentResolver.takePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION
      )
    } catch (_: SecurityException) {
    } catch (_: Exception) {
    }

    val uriString = uri.toString()
    val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "Custom Audio"
    onResolved(uriString, fallbackName)

    viewModelScope.launch(Dispatchers.IO) {
      val resolvedName = resolveAudioDisplayName(appContext, uri) ?: fallbackName
      if (resolvedName != fallbackName) {
        launch(Dispatchers.Main) {
          onResolved(uriString, resolvedName)
        }
      }
    }
  }

  fun saveCustomIntervalPreset(preset: IntervalConfig, selectAfterSave: Boolean = true) {
    customIntervalPresetsModified = true
    val normalized = preset.copy(
      id = preset.id.ifBlank { UUID.randomUUID().toString() },
      name = preset.name.trim().ifBlank { "Custom Interval" },
      repeatCount = preset.repeatCount.coerceAtLeast(1),
      isCustom = true
    )
    val existing = _customIntervalPresets.value
    val updated = if (existing.any { it.id == normalized.id }) {
      existing.map { if (it.id == normalized.id) normalized else it }
    } else {
      listOf(normalized) + existing
    }
    _customIntervalPresets.value = updated
    viewModelScope.launch(Dispatchers.IO) {
      repository.saveCustomIntervalPresets(updated)
    }
    if (selectAfterSave || _intervalState.value.config.id == normalized.id) {
      selectIntervalConfig(normalized)
    }
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun deleteCustomIntervalPreset(presetId: String) {
    customIntervalPresetsModified = true
    val updated = _customIntervalPresets.value.filter { it.id != presetId }
    _customIntervalPresets.value = updated
    viewModelScope.launch(Dispatchers.IO) {
      repository.saveCustomIntervalPresets(updated)
    }
    if (_intervalState.value.config.id == presetId) {
      val fallback = visibleDefaultIntervalConfigs.value.firstOrNull()
        ?: updated.firstOrNull()
        ?: emptyFallbackIntervalConfig
      selectIntervalConfig(fallback)
    }
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  // -------------------------------------------------------------
  // PRESET & DEFAULT MANAGEMENT
  // -------------------------------------------------------------
  fun addCustomPreset(title: String, durationSeconds: Long, category: String, colorHex: Long) {
    customPresetsModified = true
    val newPreset = TimerPreset(
      id = UUID.randomUUID().toString(),
      title = title.ifBlank { "Custom Timer" },
      durationSeconds = durationSeconds.coerceAtLeast(5L),
      category = category.ifBlank { "Custom" },
      iconName = "Timer",
      colorHex = colorHex
    )
    val updated = _customPresets.value + newPreset
    _customPresets.value = updated
    viewModelScope.launch(Dispatchers.IO) {
      repository.saveCustomPresets(updated)
    }
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun updateCustomPreset(
    presetId: String,
    title: String,
    durationSeconds: Long,
    category: String,
    colorHex: Long
  ) {
    customPresetsModified = true
    val updated = _customPresets.value.map { existing ->
      if (existing.id == presetId) {
        existing.copy(
          title = title.ifBlank { "Custom Timer" },
          durationSeconds = durationSeconds.coerceAtLeast(5L),
          category = category.ifBlank { "Custom" },
          colorHex = colorHex
        )
      } else {
        existing
      }
    }
    _customPresets.value = updated
    viewModelScope.launch(Dispatchers.IO) {
      repository.saveCustomPresets(updated)
    }
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun deleteCustomPreset(presetId: String) {
    customPresetsModified = true
    val updated = _customPresets.value.filter { it.id != presetId }
    _customPresets.value = updated
    viewModelScope.launch(Dispatchers.IO) {
      repository.saveCustomPresets(updated)
    }
  }

  fun removeDefaultQuickTimer(durationSeconds: Int) {
    val updated = _removedDefaultQuickTimers.value + durationSeconds
    _removedDefaultQuickTimers.value = updated
    repository.setRemovedDefaultQuickTimers(updated)
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun removeAllDefaultQuickTimers() {
    val updated = PresetDefaults.defaultQuickTimerDurations.toSet()
    _removedDefaultQuickTimers.value = updated
    repository.setRemovedDefaultQuickTimers(updated)
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun removeDefaultTimerPreset(presetId: String) {
    val updated = _removedDefaultTimerPresetIds.value + presetId
    _removedDefaultTimerPresetIds.value = updated
    repository.setRemovedDefaultTimerPresets(updated)
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun removeAllDefaultTimerPresets() {
    val updated = PresetDefaults.defaultTimerPresets.map { it.id }.toSet()
    _removedDefaultTimerPresetIds.value = updated
    repository.setRemovedDefaultTimerPresets(updated)
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun removeDefaultIntervalPreset(configId: String) {
    val updated = _removedDefaultIntervalIds.value + configId
    _removedDefaultIntervalIds.value = updated
    repository.setRemovedDefaultIntervalPresets(updated)
    val currentInterval = _intervalState.value
    if (currentInterval.config.id == configId && !currentInterval.hasStarted && !currentInterval.isRunning) {
      val fallback = PresetDefaults.defaultIntervalConfigs.firstOrNull { it.id !in updated }
        ?: _customIntervalPresets.value.firstOrNull()
        ?: emptyFallbackIntervalConfig
      selectIntervalConfig(fallback)
    }
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun removeAllDefaultIntervalPresets() {
    val updated = PresetDefaults.defaultIntervalConfigs.map { it.id }.toSet()
    _removedDefaultIntervalIds.value = updated
    repository.setRemovedDefaultIntervalPresets(updated)
    val currentInterval = _intervalState.value
    if (currentInterval.config.id in updated && !currentInterval.hasStarted && !currentInterval.isRunning) {
      val fallback = _customIntervalPresets.value.firstOrNull() ?: emptyFallbackIntervalConfig
      selectIntervalConfig(fallback)
    }
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun removeAllDefaults() {
    val quickAll = PresetDefaults.defaultQuickTimerDurations.toSet()
    val timerAll = PresetDefaults.defaultTimerPresets.map { it.id }.toSet()
    val intervalAll = PresetDefaults.defaultIntervalConfigs.map { it.id }.toSet()

    _removedDefaultQuickTimers.value = quickAll
    _removedDefaultTimerPresetIds.value = timerAll
    _removedDefaultIntervalIds.value = intervalAll

    repository.setRemovedDefaultQuickTimers(quickAll)
    repository.setRemovedDefaultTimerPresets(timerAll)
    repository.setRemovedDefaultIntervalPresets(intervalAll)

    val currentInterval = _intervalState.value
    if (currentInterval.config.id in intervalAll && !currentInterval.hasStarted && !currentInterval.isRunning) {
      val fallback = _customIntervalPresets.value.firstOrNull() ?: emptyFallbackIntervalConfig
      selectIntervalConfig(fallback)
    }
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  // -------------------------------------------------------------
  // SETTINGS
  // -------------------------------------------------------------
  fun toggleSound() {
    val next = !_settings.value.soundEnabled
    _settings.update { it.copy(soundEnabled = next) }
    repository.setSoundEnabled(next)
    if (next) soundHapticHelper.playClickSound(true)
  }

  fun toggleVibration() {
    val next = !_settings.value.vibrationEnabled
    _settings.update { it.copy(vibrationEnabled = next) }
    repository.setVibrationEnabled(next)
    if (next) soundHapticHelper.vibrateClick(true)
  }

  fun toggleKeepScreenOn() {
    val next = !_settings.value.keepScreenOn
    _settings.update { it.copy(keepScreenOn = next) }
    repository.setKeepScreenOn(next)
  }

  fun setQuickAddIncrement(minutes: Int, seconds: Int) {
    val totalSeconds = (minutes.coerceAtLeast(0) * 60 + seconds.coerceAtLeast(0)).coerceAtLeast(1)
    _settings.update { it.copy(quickAddSeconds = totalSeconds) }
    repository.setQuickAddSeconds(totalSeconds)
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun setThemeMode(mode: AppThemeMode) {
    _settings.update { it.copy(themeMode = mode) }
    repository.setThemeMode(mode.name)
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun toggleDynamicColor() {
    val next = !_settings.value.dynamicColorEnabled
    _settings.update { it.copy(dynamicColorEnabled = next) }
    repository.setDynamicColorEnabled(next)
    soundHapticHelper.playClickSound(_settings.value.soundEnabled)
  }

  fun syncWhiteNoise(stopCustomAudioOnIdle: Boolean = false) {
    val anyTimerRunning = _timerState.value.timers.any { it.isRunning }
    val interval = _intervalState.value
    val activePreview = if (isPreviewActive) (previewProfile ?: _settings.value.whiteNoiseProfile) else null

    var shouldPlay = false
    var targetProfile = _settings.value.whiteNoiseProfile
    var targetCustomUri = _settings.value.customAudioUri

    if (activePreview != null) {
      shouldPlay = true
      targetProfile = activePreview
      if (activePreview == NoiseProfile.CUSTOM_AUDIO && !previewCustomAudioUri.isNullOrBlank()) {
        targetCustomUri = previewCustomAudioUri
      }
    } else if (interval.isRunning) {
      if (interval.config.isMultiStep) {
        val currentStep = interval.currentStep
        val stepSound = currentStep?.backgroundSound
        if (stepSound != null) {
          shouldPlay = true
          targetProfile = stepSound
          if (stepSound == NoiseProfile.CUSTOM_AUDIO && !currentStep.customAudioUri.isNullOrBlank()) {
            targetCustomUri = currentStep.customAudioUri
          }
        } else if (_settings.value.whiteNoiseEnabled && anyTimerRunning) {
          shouldPlay = true
          targetProfile = _settings.value.whiteNoiseProfile
        }
      } else {
        if (_settings.value.whiteNoiseEnabled && (interval.phase == IntervalPhase.WORK || anyTimerRunning)) {
          shouldPlay = true
          targetProfile = _settings.value.whiteNoiseProfile
        }
      }
    } else if (_settings.value.whiteNoiseEnabled && anyTimerRunning) {
      shouldPlay = true
      targetProfile = _settings.value.whiteNoiseProfile
    }

    if (shouldPlay && targetProfile == NoiseProfile.CUSTOM_AUDIO) {
      if (noiseGenerator.isPlaying) {
        noiseGenerator.stop()
      }
      val uriStr = targetCustomUri
      if (!uriStr.isNullOrBlank()) {
        val parsedUri = Uri.parse(uriStr)
        if (!customAudioPlayer.isPlaying || customAudioPlayer.currentUriString != uriStr) {
          customAudioPlayer.start(
            uri = parsedUri,
            volume = _settings.value.whiteNoiseVolume,
            onError = { message ->
              isPreviewActive = false
              previewProfile = null
              previewCustomAudioUri = null
              _settings.update {
                it.copy(
                  isWhiteNoisePlaying = false,
                  previewingProfile = null,
                  customAudioError = message
                )
              }
            }
          )
        } else {
          customAudioPlayer.updateVolume(_settings.value.whiteNoiseVolume)
        }
        val currentSettings = _settings.value
        if (!currentSettings.isWhiteNoisePlaying ||
          currentSettings.previewingProfile != activePreview ||
          currentSettings.customAudioError != null
        ) {
          _settings.update {
            it.copy(
              isWhiteNoisePlaying = true,
              previewingProfile = activePreview,
              customAudioError = null
            )
          }
        }
      } else {
        if (customAudioPlayer.isPlaying) {
          customAudioPlayer.stop()
        }
        isPreviewActive = false
        previewProfile = null
        previewCustomAudioUri = null
        val currentSettings = _settings.value
        if (currentSettings.isWhiteNoisePlaying || currentSettings.previewingProfile != null) {
          _settings.update { it.copy(isWhiteNoisePlaying = false, previewingProfile = null) }
        }
      }
    } else if (shouldPlay) {
      if (customAudioPlayer.isPlaying || customAudioPlayer.isPaused) {
        customAudioPlayer.stop()
      }
      if (!noiseGenerator.isPlaying) {
        noiseGenerator.start(targetProfile, _settings.value.whiteNoiseVolume)
      } else {
        noiseGenerator.updateVolume(_settings.value.whiteNoiseVolume)
        if (noiseGenerator.currentProfile != targetProfile) {
          noiseGenerator.updateProfile(targetProfile)
        }
      }
      val currentSettings = _settings.value
      if (!currentSettings.isWhiteNoisePlaying || currentSettings.previewingProfile != activePreview) {
        _settings.update { it.copy(isWhiteNoisePlaying = true, previewingProfile = activePreview) }
      }
    } else {
      if (noiseGenerator.isPlaying) {
        noiseGenerator.stop()
      }
      val keepPaused = !stopCustomAudioOnIdle && shouldRetainPausedCustomAudio()
      if (keepPaused) {
        if (customAudioPlayer.isPlaying) {
          customAudioPlayer.pause()
        }
      } else if (customAudioPlayer.isPlaying || customAudioPlayer.isPaused) {
        customAudioPlayer.stop()
      }
      val currentSettings = _settings.value
      if (currentSettings.isWhiteNoisePlaying || currentSettings.previewingProfile != null) {
        _settings.update { it.copy(isWhiteNoisePlaying = false, previewingProfile = null) }
      }
    }
  }

  private fun shouldRetainPausedCustomAudio(): Boolean {
    val activeUri = customAudioPlayer.currentUriString ?: return false
    val currentSettings = _settings.value

    val hasRetainableTimer = _timerState.value.timers.any { timer ->
      timer.hasStarted && !timer.isFinished
    }
    if (hasRetainableTimer &&
      currentSettings.whiteNoiseEnabled &&
      currentSettings.whiteNoiseProfile == NoiseProfile.CUSTOM_AUDIO &&
      currentSettings.customAudioUri == activeUri
    ) {
      return true
    }

    val interval = _intervalState.value
    val hasRetainableInterval = interval.hasStarted && interval.phase != IntervalPhase.FINISHED
    if (hasRetainableInterval) {
      if (interval.config.isMultiStep) {
        val usesMatchingCustomAudio = interval.config.steps.any { step ->
          step.backgroundSound == NoiseProfile.CUSTOM_AUDIO &&
            (step.customAudioUri ?: currentSettings.customAudioUri) == activeUri
        }
        if (usesMatchingCustomAudio) return true
      } else if (currentSettings.whiteNoiseEnabled &&
        currentSettings.whiteNoiseProfile == NoiseProfile.CUSTOM_AUDIO &&
        currentSettings.customAudioUri == activeUri
      ) {
        return true
      }
    }

    return false
  }

  fun toggleWhiteNoise() {
    val next = !_settings.value.whiteNoiseEnabled
    _settings.update { it.copy(whiteNoiseEnabled = next) }
    repository.setWhiteNoiseEnabled(next)
    syncWhiteNoise()
  }

  fun setWhiteNoiseProfile(profile: NoiseProfile) {
    _settings.update { it.copy(whiteNoiseProfile = profile, customAudioError = null) }
    repository.setWhiteNoiseProfile(profile.name)
    if (profile != NoiseProfile.CUSTOM_AUDIO) {
      noiseGenerator.updateProfile(profile)
    }
    syncWhiteNoise()
  }

  fun setCustomAudioUri(uri: Uri, selectAsDefaultProfile: Boolean = true) {
    val appContext = getApplication<Application>()
    try {
      appContext.contentResolver.takePersistableUriPermission(
        uri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION
      )
    } catch (_: SecurityException) {
    } catch (_: Exception) {
    }

    val uriString = uri.toString()
    val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "Custom Audio"
    repository.setCustomAudioUri(uriString)
    repository.setCustomAudioName(fallbackName)

    if (selectAsDefaultProfile) {
      repository.setWhiteNoiseProfile(NoiseProfile.CUSTOM_AUDIO.name)
    }

    _settings.update {
      it.copy(
        customAudioUri = uriString,
        customAudioName = fallbackName,
        customAudioError = null,
        whiteNoiseProfile = if (selectAsDefaultProfile) NoiseProfile.CUSTOM_AUDIO else it.whiteNoiseProfile
      )
    }

    viewModelScope.launch(Dispatchers.IO) {
      val resolvedName = resolveAudioDisplayName(appContext, uri) ?: fallbackName
      if (resolvedName != fallbackName) {
        repository.setCustomAudioName(resolvedName)
        _settings.update { state ->
          if (state.customAudioUri == uriString) {
            state.copy(customAudioName = resolvedName)
          } else {
            state
          }
        }
      }
    }

    if (isPreviewActive && selectAsDefaultProfile) {
      previewProfile = NoiseProfile.CUSTOM_AUDIO
    }
    syncWhiteNoise()
  }

  fun clearCustomAudio() {
    customAudioPlayer.stop()
    repository.setCustomAudioUri(null)
    repository.setCustomAudioName(null)
    val nextProfile = if (_settings.value.whiteNoiseProfile == NoiseProfile.CUSTOM_AUDIO) {
      NoiseProfile.VOICE_MASKING
    } else {
      _settings.value.whiteNoiseProfile
    }
    if (nextProfile != _settings.value.whiteNoiseProfile) {
      repository.setWhiteNoiseProfile(nextProfile.name)
    }
    if (previewProfile == NoiseProfile.CUSTOM_AUDIO) {
      isPreviewActive = false
      previewProfile = null
    }
    _settings.update {
      it.copy(
        customAudioUri = null,
        customAudioName = null,
        customAudioError = null,
        whiteNoiseProfile = nextProfile
      )
    }
    syncWhiteNoise()
  }

  private fun resolveAudioDisplayName(context: Application, uri: Uri): String? {
    return try {
      context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
      )?.use { cursor ->
        if (cursor.moveToFirst()) {
          val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (index >= 0) cursor.getString(index)?.takeIf { it.isNotBlank() } else null
        } else {
          null
        }
      }
    } catch (_: Exception) {
      null
    }
  }

  fun setWhiteNoiseVolume(volume: Float) {
    val clamped = volume.coerceIn(0.05f, 1.0f)
    _settings.update { it.copy(whiteNoiseVolume = clamped) }
    repository.setWhiteNoiseVolume(clamped)
    noiseGenerator.updateVolume(clamped)
    customAudioPlayer.updateVolume(clamped)
  }

  fun toggleWhiteNoisePreview() {
    if (isPreviewActive) {
      isPreviewActive = false
      previewProfile = null
      previewCustomAudioUri = null
    } else {
      val profile = _settings.value.whiteNoiseProfile
      if (profile == NoiseProfile.CUSTOM_AUDIO && _settings.value.customAudioUri.isNullOrBlank()) {
        return
      }
      isPreviewActive = true
      previewProfile = profile
      previewCustomAudioUri = null
    }
    syncWhiteNoise(stopCustomAudioOnIdle = !isPreviewActive)
  }

  fun toggleNoiseProfilePreview(profile: NoiseProfile, customUriOverride: String? = null) {
    val effectiveUri = customUriOverride ?: _settings.value.customAudioUri
    if (isPreviewActive && previewProfile == profile && previewCustomAudioUri == customUriOverride) {
      isPreviewActive = false
      previewProfile = null
      previewCustomAudioUri = null
    } else {
      if (profile == NoiseProfile.CUSTOM_AUDIO && effectiveUri.isNullOrBlank()) {
        return
      }
      isPreviewActive = true
      previewProfile = profile
      previewCustomAudioUri = customUriOverride
    }
    syncWhiteNoise(stopCustomAudioOnIdle = !isPreviewActive)
  }

  fun stopWhiteNoisePreview() {
    if (isPreviewActive || previewProfile != null || previewCustomAudioUri != null) {
      isPreviewActive = false
      previewProfile = null
      previewCustomAudioUri = null
      syncWhiteNoise(stopCustomAudioOnIdle = true)
    }
  }

  private fun restoreSessionState() {
    val saved = repository.loadSessionState() ?: return
    val nowEpoch = System.currentTimeMillis()
    val elapsedSinceSave = if (saved.savedAtEpochMillis > 0L) {
      (nowEpoch - saved.savedAtEpochMillis).coerceAtLeast(0L)
    } else {
      0L
    }

    _currentTab.value = try {
      AppTab.valueOf(saved.currentTab)
    } catch (_: Exception) {
      AppTab.TIMER
    }
    _selectedPresetsCategory.value = saved.selectedPresetsCategory.ifBlank { "All" }

    // 1. Restore Stopwatch
    if (saved.stopwatchIsRunning) {
      val totalElapsed = saved.stopwatchElapsedMillis + elapsedSinceSave
      stopwatchAccumulatedTime = totalElapsed
      stopwatchStartTime = SystemClock.elapsedRealtime()
      _stopwatchState.value = StopwatchUiState(
        elapsedMillis = totalElapsed,
        isRunning = true,
        laps = saved.stopwatchLaps,
        stats = saved.stopwatchStats
      )
      startStopwatchTicker()
    } else {
      stopwatchAccumulatedTime = saved.stopwatchElapsedMillis
      stopwatchStartTime = 0L
      _stopwatchState.value = StopwatchUiState(
        elapsedMillis = saved.stopwatchElapsedMillis,
        isRunning = false,
        laps = saved.stopwatchLaps,
        stats = saved.stopwatchStats
      )
    }

    // 2. Restore Timers
    if (saved.timers.isNotEmpty()) {
      var newlyFinishedTimerId: String? = null
      var minOverdueMillis = Long.MAX_VALUE
      val restoredTimers = saved.timers.map { timer ->
        if (timer.isRunning) {
          val newRemaining = (timer.remainingMillis - elapsedSinceSave).coerceAtLeast(0L)
          if (newRemaining == 0L && !timer.isFinished) {
            val overdue = (elapsedSinceSave - timer.remainingMillis).coerceAtLeast(0L)
            if (newlyFinishedTimerId == null) newlyFinishedTimerId = timer.id
            if (overdue < minOverdueMillis) minOverdueMillis = overdue
            timer.copy(
              remainingMillis = 0L,
              isRunning = false,
              isFinished = true,
              hasStarted = false
            )
          } else {
            timer.copy(remainingMillis = newRemaining, hasStarted = true)
          }
        } else {
          timer
        }
      }
      val resolvedSelectedId = if (restoredTimers.any { it.id == saved.selectedTimerId }) {
        saved.selectedTimerId
      } else {
        restoredTimers.first().id
      }
      val resolvedRingingId = saved.ringingTimerId?.takeIf { id -> restoredTimers.any { it.id == id } }
        ?: newlyFinishedTimerId
      _timerState.value = TimerUiState(
        timers = restoredTimers,
        selectedTimerId = resolvedSelectedId,
        ringingTimerId = resolvedRingingId
      )
      if (newlyFinishedTimerId != null && minOverdueMillis <= 30_000L) {
        soundHapticHelper.startAlarmAlert(_settings.value.soundEnabled, _settings.value.vibrationEnabled)
      }
      if (restoredTimers.any { it.isRunning }) {
        ensureTimerTickerRunning()
      }
    }

    // 3. Restore Interval
    saved.intervalConfig?.let { restoredConfig ->
      val parsedPhase = try {
        IntervalPhase.valueOf(saved.intervalPhase)
      } catch (_: Exception) {
        IntervalPhase.READY
      }
      val maxSet = if (restoredConfig.isMultiStep) {
        restoredConfig.repeatCount.coerceAtLeast(1)
      } else {
        restoredConfig.sets.coerceAtLeast(1)
      }
      val safeSet = saved.intervalCurrentSet.coerceIn(1, maxSet)
      val safeStepIndex = if (restoredConfig.isMultiStep && restoredConfig.steps.isNotEmpty()) {
        saved.intervalCurrentStepIndex.coerceIn(0, restoredConfig.steps.lastIndex)
      } else {
        0
      }

      val baseInterval = IntervalUiState(
        config = restoredConfig,
        phase = parsedPhase,
        phaseRemainingSeconds = saved.intervalPhaseRemainingSeconds,
        phaseRemainingMillis = saved.intervalPhaseRemainingMillis,
        phaseTotalMillis = saved.intervalPhaseTotalMillis,
        currentSet = safeSet,
        currentStepIndex = safeStepIndex,
        isRunning = saved.intervalIsRunning,
        hasStarted = saved.intervalHasStarted,
        progressInPhase = saved.intervalProgressInPhase,
        isCompletionRinging = saved.intervalIsCompletionRinging
      )

      if (baseInterval.isRunning &&
        baseInterval.phase != IntervalPhase.READY &&
        baseInterval.phase != IntervalPhase.FINISHED
      ) {
        val (advanced, finishedJustNow, overdueMillis) = fastForwardIntervalState(baseInterval, elapsedSinceSave)
        _intervalState.value = advanced
        if (finishedJustNow && overdueMillis <= 30_000L) {
          soundHapticHelper.startAlarmAlert(_settings.value.soundEnabled, _settings.value.vibrationEnabled)
        }
        if (advanced.isRunning) {
          startIntervalTicker()
        }
      } else {
        _intervalState.value = baseInterval.copy(isRunning = false)
      }
    }

    if (_timerState.value.timers.any { it.isRunning } || _intervalState.value.isRunning) {
      syncWhiteNoise()
    }
  }

  private fun fastForwardIntervalState(
    initial: IntervalUiState,
    elapsedMillis: Long
  ): Triple<IntervalUiState, Boolean, Long> {
    var current = initial
    var remainingDelta = elapsedMillis.coerceAtLeast(0L)
    var finishedNow = false

    while (remainingDelta > 0L && current.isRunning) {
      val phaseRem = current.phaseRemainingMillis.coerceAtLeast(0L)
      if (remainingDelta < phaseRem) {
        val newRem = phaseRem - remainingDelta
        val newSec = ((newRem + 999L) / 1000L).toInt().coerceAtLeast(1)
        val totalMillis = current.phaseTotalMillis
          .coerceAtLeast(totalSecondsForState(current) * 1000L)
          .coerceAtLeast(1L)
        val progress = (newRem.toFloat() / totalMillis.toFloat()).coerceIn(0f, 1f)
        current = current.copy(
          phaseRemainingMillis = newRem,
          phaseRemainingSeconds = newSec,
          progressInPhase = progress
        )
        remainingDelta = 0L
      } else {
        remainingDelta -= phaseRem
        val next = nextIntervalStateOnPhaseEnd(current, triggerAlarmOnFinish = true)
        if (next == null) {
          current = current.copy(isRunning = false)
          break
        }
        current = next
        if (current.phase == IntervalPhase.FINISHED) {
          finishedNow = true
          break
        }
      }
    }
    return Triple(current, finishedNow, remainingDelta)
  }

  fun persistSessionState(commitSync: Boolean = false) {
    val sw = _stopwatchState.value
    val liveStopwatchElapsed = if (sw.isRunning && stopwatchStartTime > 0L) {
      stopwatchAccumulatedTime + (SystemClock.elapsedRealtime() - stopwatchStartTime).coerceAtLeast(0L)
    } else {
      sw.elapsedMillis
    }
    val timersSnap = _timerState.value
    val intervalSnap = _intervalState.value

    repository.saveSessionState(
      AppSessionState(
        currentTab = _currentTab.value.name,
        selectedPresetsCategory = _selectedPresetsCategory.value,
        savedAtEpochMillis = System.currentTimeMillis(),
        stopwatchElapsedMillis = liveStopwatchElapsed,
        stopwatchIsRunning = sw.isRunning,
        stopwatchLaps = sw.laps,
        stopwatchStats = sw.stats,
        timers = timersSnap.timers,
        selectedTimerId = timersSnap.selectedTimerId,
        ringingTimerId = timersSnap.ringingTimerId,
        intervalConfig = intervalSnap.config,
        intervalPhase = intervalSnap.phase.name,
        intervalPhaseRemainingSeconds = intervalSnap.phaseRemainingSeconds,
        intervalPhaseRemainingMillis = intervalSnap.phaseRemainingMillis,
        intervalPhaseTotalMillis = intervalSnap.phaseTotalMillis,
        intervalCurrentSet = intervalSnap.currentSet,
        intervalCurrentStepIndex = intervalSnap.currentStepIndex,
        intervalIsRunning = intervalSnap.isRunning,
        intervalHasStarted = intervalSnap.hasStarted,
        intervalProgressInPhase = intervalSnap.progressInPhase,
        intervalIsCompletionRinging = intervalSnap.isCompletionRinging
      ),
      commitSync = commitSync
    )
  }

  // -------------------------------------------------------------
  // MINIMIZED TIMER NOTIFICATION BRIDGE
  // -------------------------------------------------------------
  fun buildRunningNotificationSnapshot(): TimerNotificationSnapshot? {
    val timers = _timerState.value.timers
    val selectedId = _timerState.value.selectedTimerId
    val runningTimer = timers.find { it.id == selectedId && it.isRunning }
      ?: timers.firstOrNull { it.isRunning }

    if (runningTimer != null) {
      return TimerNotificationSnapshot(
        kind = ActiveNotificationKind.TIMER,
        targetId = runningTimer.id,
        title = runningTimer.title.ifBlank { "Timer" },
        initialDurationMillis = runningTimer.initialDurationMillis,
        remainingMillis = runningTimer.remainingMillis,
        isRunning = true,
        isFinished = false,
        quickAddSeconds = _settings.value.quickAddSeconds
      )
    }

    val interval = _intervalState.value
    if (interval.isRunning && interval.phase != IntervalPhase.READY && interval.phase != IntervalPhase.FINISHED) {
      return buildIntervalNotificationSnapshot(interval)
    }

    return null
  }

  private fun buildIntervalNotificationSnapshot(interval: IntervalUiState): TimerNotificationSnapshot {
    val phaseLabel = if (interval.config.isMultiStep) {
      interval.currentStep?.name ?: "Interval"
    } else {
      when (interval.phase) {
        IntervalPhase.PREPARE -> "Get Ready"
        IntervalPhase.WORK -> "Focus"
        IntervalPhase.REST -> "Break"
        IntervalPhase.FINISHED -> "Finished"
        IntervalPhase.READY -> interval.config.name
      }
    }
    return TimerNotificationSnapshot(
      kind = ActiveNotificationKind.INTERVAL,
      targetId = interval.config.id,
      title = phaseLabel,
      initialDurationMillis = interval.phaseTotalMillis.coerceAtLeast(interval.phaseRemainingMillis),
      remainingMillis = interval.phaseRemainingMillis,
      isRunning = interval.isRunning,
      isFinished = interval.phase == IntervalPhase.FINISHED,
      quickAddSeconds = _settings.value.quickAddSeconds
    )
  }

  private fun buildSnapshotForTarget(
    kind: ActiveNotificationKind,
    targetId: String?
  ): TimerNotificationSnapshot? {
    if (targetId == null) return null
    return when (kind) {
      ActiveNotificationKind.TIMER -> {
        val timer = _timerState.value.timers.find { it.id == targetId } ?: return null
        TimerNotificationSnapshot(
          kind = ActiveNotificationKind.TIMER,
          targetId = timer.id,
          title = timer.title.ifBlank { "Timer" },
          initialDurationMillis = timer.initialDurationMillis,
          remainingMillis = timer.remainingMillis,
          isRunning = timer.isRunning,
          isFinished = timer.isFinished,
          quickAddSeconds = _settings.value.quickAddSeconds
        )
      }
      ActiveNotificationKind.INTERVAL -> {
        buildIntervalNotificationSnapshot(_intervalState.value)
      }
    }
  }

  private fun notifyMinimizedTimerChanged(kind: ActiveNotificationKind, targetId: String?) {
    val showing = TimerNotificationController.currentSnapshot ?: return
    if (showing.kind != kind) return
    if (kind == ActiveNotificationKind.TIMER && targetId != null && showing.targetId != targetId) return
    val updated = buildSnapshotForTarget(kind, showing.targetId) ?: return
    TimerNotificationController.updateIfShowing(getApplication(), updated)
  }

  override fun onNotificationAddTime(
    kind: ActiveNotificationKind,
    targetId: String,
    additionalSeconds: Long
  ): TimerNotificationSnapshot? {
    when (kind) {
      ActiveNotificationKind.TIMER -> {
        if (_timerState.value.ringingTimerId == targetId) {
          dismissAlarm()
        }
        addTimeToTimer(targetId, additionalSeconds)
      }
      ActiveNotificationKind.INTERVAL -> {
        if (_intervalState.value.isCompletionRinging) {
          dismissIntervalAlarm()
        }
        if (_intervalState.value.phase == IntervalPhase.FINISHED) {
          val addMillis = additionalSeconds.coerceAtLeast(1L) * 1000L
          val newSec = ((addMillis + 999L) / 1000L).toInt().coerceAtLeast(1)
          _intervalState.update {
            it.copy(
              phase = IntervalPhase.WORK,
              phaseRemainingMillis = addMillis,
              phaseRemainingSeconds = newSec,
              phaseTotalMillis = maxOf(it.phaseTotalMillis, addMillis),
              progressInPhase = 1f,
              isRunning = false,
              isCompletionRinging = false
            )
          }
          persistSessionState()
        } else {
          addTimeToInterval(additionalSeconds)
        }
      }
    }
    return buildSnapshotForTarget(kind, targetId)
  }

  override fun onNotificationPause(
    kind: ActiveNotificationKind,
    targetId: String
  ): TimerNotificationSnapshot? {
    when (kind) {
      ActiveNotificationKind.TIMER -> pauseTimer(targetId)
      ActiveNotificationKind.INTERVAL -> pauseInterval()
    }
    return buildSnapshotForTarget(kind, targetId)
  }

  override fun onNotificationReset(
    kind: ActiveNotificationKind,
    targetId: String
  ) {
    when (kind) {
      ActiveNotificationKind.TIMER -> resetTimer(targetId)
      ActiveNotificationKind.INTERVAL -> resetInterval()
    }
  }

  override fun onCleared() {
    TimerNotificationController.detachDelegate(this)
    persistSessionState(commitSync = true)
    super.onCleared()
    stopwatchJob?.cancel()
    timerTickerJob?.cancel()
    intervalJob?.cancel()
    soundHapticHelper.release()
    noiseGenerator.stop()
    customAudioPlayer.release()
  }
}
