package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.PresetRepository
import com.example.model.TimeFormatter
import com.example.util.NoiseProfile
import com.example.util.VoiceMaskingNoiseGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("ChronoTimer", appName)
  }

  @Test
  fun `test time formatter stopwatch format`() {
    val formatted = TimeFormatter.formatStopwatch(65430L) // 1m 5s .43
    assertEquals("01:05.43", formatted)

    val parts = TimeFormatter.formatStopwatchParts(65430L)
    assertEquals("01:05", parts.first)
    assertEquals(".43", parts.second)
  }

  @Test
  fun `test time formatter timer format`() {
    val formattedTimer = TimeFormatter.formatTimer(300000L) // 5 minutes
    assertEquals("05:00", formattedTimer)
  }

  @Test
  fun `test voice masking noise profiles and repository persistence`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repository = PresetRepository(context)

    // Verify default white noise setting is enabled
    assertTrue(repository.getWhiteNoiseEnabled())
    assertEquals(NoiseProfile.VOICE_MASKING.name, repository.getWhiteNoiseProfile())

    // Update settings
    repository.setWhiteNoiseEnabled(false)
    assertFalse(repository.getWhiteNoiseEnabled())

    repository.setWhiteNoiseProfile(NoiseProfile.DEEP_VOICE_MASKING.name)
    assertEquals(NoiseProfile.DEEP_VOICE_MASKING.name, repository.getWhiteNoiseProfile())

    repository.setWhiteNoiseVolume(0.85f)
    assertEquals(0.85f, repository.getWhiteNoiseVolume(), 0.001f)

    // Test generator state
    val generator = VoiceMaskingNoiseGenerator()
    assertFalse(generator.isPlaying)
    assertEquals(NoiseProfile.VOICE_MASKING, generator.currentProfile)

    generator.updateProfile(NoiseProfile.VOICE_MASKING)
    generator.updateVolume(0.75f)
    assertEquals(0.75f, generator.targetVolume, 0.001f)
  }

  @Test
  fun `test custom multi-step interval preset persistence with per-interval background sounds`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repository = PresetRepository(context)

    val customPreset = com.example.model.IntervalConfig(
      id = "study_flow_1",
      name = "Morning Deep Study",
      repeatCount = 2,
      isCustom = true,
      steps = listOf(
        com.example.model.IntervalStep(
          id = "step_1",
          name = "Warm-up Reading",
          durationSeconds = 300,
          backgroundSound = NoiseProfile.PINK_NOISE,
          colorHex = 0xFFFF9100L
        ),
        com.example.model.IntervalStep(
          id = "step_2",
          name = "Deep Problem Set",
          durationSeconds = 1500,
          backgroundSound = NoiseProfile.VOICE_MASKING,
          colorHex = 0xFF00E676L
        ),
        com.example.model.IntervalStep(
          id = "step_3",
          name = "Silent Break",
          durationSeconds = 180,
          backgroundSound = null,
          colorHex = 0xFF00E5FFL
        )
      )
    )

    repository.saveCustomIntervalPresets(listOf(customPreset))
    val loaded = repository.loadCustomIntervalPresets()

    assertEquals(1, loaded.size)
    val restored = loaded.first()
    assertEquals("study_flow_1", restored.id)
    assertEquals("Morning Deep Study", restored.name)
    assertEquals(2, restored.repeatCount)
    assertTrue(restored.isCustom)
    assertTrue(restored.isMultiStep)
    assertEquals(3, restored.steps.size)
    assertEquals("Warm-up Reading", restored.steps[0].name)
    assertEquals(NoiseProfile.PINK_NOISE, restored.steps[0].backgroundSound)
    assertEquals("Deep Problem Set", restored.steps[1].name)
    assertEquals(NoiseProfile.VOICE_MASKING, restored.steps[1].backgroundSound)
    assertEquals("Silent Break", restored.steps[2].name)
    assertEquals(null, restored.steps[2].backgroundSound)
    assertEquals((300 + 1500 + 180) * 2, restored.totalDurationSeconds)
  }

  @Test
  fun `test ChronoViewModel custom interval preset save, skip, and delete`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm = com.example.viewmodel.ChronoViewModel(app)

    val preset = com.example.model.IntervalConfig(
      id = "vm_test_preset",
      name = "Focus & Chill",
      repeatCount = 1,
      isCustom = true,
      steps = listOf(
        com.example.model.IntervalStep(
          id = "s1",
          name = "Focus",
          durationSeconds = 60,
          backgroundSound = NoiseProfile.BROWN_NOISE
        ),
        com.example.model.IntervalStep(
          id = "s2",
          name = "Rest",
          durationSeconds = 30,
          backgroundSound = null
        )
      )
    )

    vm.saveCustomIntervalPreset(preset)
    assertEquals("vm_test_preset", vm.intervalState.value.config.id)
    assertEquals(0, vm.intervalState.value.currentStepIndex)
    assertEquals(60, vm.intervalState.value.phaseRemainingSeconds)
    assertEquals(NoiseProfile.BROWN_NOISE, vm.intervalState.value.currentStep?.backgroundSound)

    vm.skipToNextIntervalStep()
    assertEquals(1, vm.intervalState.value.currentStepIndex)
    assertEquals(30, vm.intervalState.value.phaseRemainingSeconds)
    assertEquals(null, vm.intervalState.value.currentStep?.backgroundSound)

    vm.deleteCustomIntervalPreset("vm_test_preset")
    assertTrue(vm.customIntervalPresets.value.none { it.id == "vm_test_preset" })
  }

  @Test
  fun `test interval jump preservation, standard skip, per-step custom audio, and non-destructive preset save`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm = com.example.viewmodel.ChronoViewModel(app)

    // 1. Standard interval skip from READY (Quick Movement Break has 5s warmup)
    val tabata = com.example.data.PresetDefaults.defaultIntervalConfigs.last()
    vm.selectIntervalConfig(tabata)
    assertEquals(com.example.model.IntervalPhase.READY, vm.intervalState.value.phase)
    assertEquals(tabata.warmupSec, vm.intervalState.value.phaseRemainingSeconds)

    vm.skipToNextIntervalStep()
    assertEquals(com.example.model.IntervalPhase.WORK, vm.intervalState.value.phase)
    assertEquals(tabata.workSec, vm.intervalState.value.phaseRemainingSeconds)
    assertFalse(vm.intervalState.value.isRunning)

    // 2. Multi-step jump while READY is preserved when startInterval() runs
    val multi = com.example.model.IntervalConfig(
      id = "multi_jump_test",
      name = "Jump Test",
      repeatCount = 2,
      isCustom = true,
      steps = listOf(
        com.example.model.IntervalStep(id = "j1", name = "Step 1", durationSeconds = 40),
        com.example.model.IntervalStep(id = "j2", name = "Step 2", durationSeconds = 25),
        com.example.model.IntervalStep(id = "j3", name = "Step 3", durationSeconds = 15)
      )
    )
    vm.saveCustomIntervalPreset(multi)
    vm.jumpToIntervalStep(2)
    assertEquals(2, vm.intervalState.value.currentStepIndex)
    assertEquals(15, vm.intervalState.value.phaseRemainingSeconds)

    vm.startInterval()
    assertTrue(vm.intervalState.value.isRunning)
    assertEquals(2, vm.intervalState.value.currentStepIndex)

    // 3. Updating per-step custom audio does not overwrite global customAudioUri
    vm.updateActiveIntervalStepSound(
      stepIndex = 2,
      sound = NoiseProfile.CUSTOM_AUDIO,
      customAudioUri = "content://audio/step3.mp3",
      customAudioName = "step3.mp3"
    )
    assertEquals(NoiseProfile.CUSTOM_AUDIO, vm.intervalState.value.currentStep?.backgroundSound)
    assertEquals("content://audio/step3.mp3", vm.intervalState.value.currentStep?.customAudioUri)
    assertEquals("step3.mp3", vm.intervalState.value.currentStep?.customAudioName)
    assertEquals(null, vm.settings.value.customAudioUri)

    // 4. Saving an unrelated preset with selectAfterSave=false does not interrupt running session
    val otherPreset = multi.copy(id = "other_preset", name = "Other")
    vm.saveCustomIntervalPreset(otherPreset, selectAfterSave = false)
    assertEquals("multi_jump_test", vm.intervalState.value.config.id)
    assertTrue(vm.intervalState.value.isRunning)

    vm.resetInterval()
    assertFalse(vm.intervalState.value.isRunning)
    assertEquals(1f, vm.intervalState.value.progressInPhase, 0.001f)
  }

  @Test
  fun `test customizable timer quick add increment persistence and timer update`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val repository = PresetRepository(app)

    // Default should be 300s (5m)
    assertEquals(300, repository.getQuickAddSeconds())

    val vm = com.example.viewmodel.ChronoViewModel(app)
    assertEquals(300, vm.settings.value.quickAddSeconds)

    // Customize to 2m 45s (165s)
    vm.setQuickAddIncrement(minutes = 2, seconds = 45)
    assertEquals(165, vm.settings.value.quickAddSeconds)
    assertEquals(165, repository.getQuickAddSeconds())

    val timerId = vm.timerState.value.selectedTimerId
    val beforeMillis = vm.timerState.value.timers.first { it.id == timerId }.remainingMillis
    vm.addTimeToTimer(timerId, vm.settings.value.quickAddSeconds.toLong())
    val afterMillis = vm.timerState.value.timers.first { it.id == timerId }.remainingMillis
    assertEquals(beforeMillis + 165_000L, afterMillis)
  }

  @Test
  fun `test timer hasStarted full-screen focus state lifecycle`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm = com.example.viewmodel.ChronoViewModel(app)
    val timerId = vm.timerState.value.selectedTimerId

    // Initial state: not started (normal mode)
    var timer = vm.timerState.value.timers.first { it.id == timerId }
    assertFalse(timer.hasStarted)
    assertFalse(timer.isRunning)

    // Start timer -> enters full-screen focus mode
    vm.startTimer(timerId)
    timer = vm.timerState.value.timers.first { it.id == timerId }
    assertTrue(timer.hasStarted)
    assertTrue(timer.isRunning)

    // Pause timer -> remains in full-screen focus mode so Reset becomes visible
    vm.pauseTimer(timerId)
    timer = vm.timerState.value.timers.first { it.id == timerId }
    assertTrue(timer.hasStarted)
    assertFalse(timer.isRunning)

    // Add time while paused -> still in full-screen focus mode
    vm.addTimeToTimer(timerId, 60L)
    timer = vm.timerState.value.timers.first { it.id == timerId }
    assertTrue(timer.hasStarted)

    // Reset timer -> exits full-screen focus mode and returns to normal mode
    vm.resetTimer(timerId)
    timer = vm.timerState.value.timers.first { it.id == timerId }
    assertFalse(timer.hasStarted)
    assertFalse(timer.isRunning)

    // Launch a preset immediately -> enters full-screen focus mode for the new preset timer
    val preset = com.example.model.TimerPreset(
      id = "focus_test",
      title = "Quick Sprint",
      durationSeconds = 600L,
      category = "Study",
      iconName = "school",
      colorHex = 0xFF00E5FFL
    )
    vm.applyPresetToTimer(preset, startImmediately = true)
    val launched = vm.timerState.value.timers.first { it.id == vm.timerState.value.selectedTimerId }
    assertTrue(launched.hasStarted)
    assertTrue(launched.isRunning)
    vm.pauseTimer(launched.id)
  }

  @Test
  fun `test Material You dynamic color and system theme mode defaults and persistence`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val repository = PresetRepository(app)

    assertEquals("SYSTEM", repository.getThemeMode())
    assertTrue(repository.getDynamicColorEnabled())

    val vm = com.example.viewmodel.ChronoViewModel(app)
    assertEquals(com.example.ui.theme.AppThemeMode.SYSTEM, vm.settings.value.themeMode)
    assertTrue(vm.settings.value.dynamicColorEnabled)

    vm.setThemeMode(com.example.ui.theme.AppThemeMode.LIGHT)
    vm.toggleDynamicColor()
    assertEquals(com.example.ui.theme.AppThemeMode.LIGHT, vm.settings.value.themeMode)
    assertFalse(vm.settings.value.dynamicColorEnabled)
    assertEquals("LIGHT", repository.getThemeMode())
    assertFalse(repository.getDynamicColorEnabled())
  }

  @Test
  fun `test SoundHapticHelper high-frequency triggers and lifecycle on dedicated CoroutineScope`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val testDispatcher = kotlinx.coroutines.test.StandardTestDispatcher()
    val helper = com.example.util.SoundHapticHelper(context, testDispatcher)

    // High-frequency burst of sound & vibration calls must return immediately without blocking
    repeat(100) { idx ->
      helper.playClickSound(true)
      helper.vibrateClick(true)
      helper.playLapSound(true)
      helper.vibrateLap(true)
      helper.playCountdownBeep(true, isFinalGo = idx % 2 == 0)
    }

    // Drain queued work on the helper's dispatcher
    testDispatcher.scheduler.runCurrent()

    // Alarm alert start/stop and idempotent release
    helper.startAlarmAlert(soundEnabled = true, vibrationEnabled = true)
    testDispatcher.scheduler.runCurrent()
    helper.stopAlarmAlert()
    testDispatcher.scheduler.runCurrent()

    helper.release()
    // Calling triggers or release again after release must be a safe no-op
    helper.playClickSound(true)
    helper.vibrateClick(true)
    helper.release()
    testDispatcher.scheduler.advanceUntilIdle()
  }

  @Test
  fun `test custom device audio persistence, ViewModel selection, and clearing`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val repository = PresetRepository(app)

    assertEquals(null, repository.getCustomAudioUri())
    assertEquals(null, repository.getCustomAudioName())

    val vm = com.example.viewmodel.ChronoViewModel(app)
    assertEquals(null, vm.settings.value.customAudioUri)
    assertEquals(null, vm.settings.value.customAudioName)

    // Previewing CUSTOM_AUDIO without a chosen URI must safely remain inactive
    vm.toggleNoiseProfilePreview(NoiseProfile.CUSTOM_AUDIO)
    assertFalse(vm.settings.value.isWhiteNoisePlaying)

    // Selecting a custom audio URI updates state, persists URI + fallback name, and selects CUSTOM_AUDIO
    val sampleUri = android.net.Uri.parse("content://media/external/audio/media/study_lofi.mp3")
    vm.setCustomAudioUri(sampleUri, selectAsDefaultProfile = true)

    assertEquals(sampleUri.toString(), vm.settings.value.customAudioUri)
    assertEquals("study_lofi.mp3", vm.settings.value.customAudioName)
    assertEquals(NoiseProfile.CUSTOM_AUDIO, vm.settings.value.whiteNoiseProfile)
    assertEquals(sampleUri.toString(), repository.getCustomAudioUri())
    assertEquals("study_lofi.mp3", repository.getCustomAudioName())
    assertEquals(NoiseProfile.CUSTOM_AUDIO.name, repository.getWhiteNoiseProfile())

    // Volume update propagates to CustomAudioPlayer
    vm.setWhiteNoiseVolume(0.42f)
    assertEquals(0.42f, vm.customAudioPlayer.targetVolume, 0.001f)

    // Clearing custom audio removes persisted URI/name and resets profile to VOICE_MASKING
    vm.clearCustomAudio()
    assertEquals(null, vm.settings.value.customAudioUri)
    assertEquals(null, vm.settings.value.customAudioName)
    assertEquals(NoiseProfile.VOICE_MASKING, vm.settings.value.whiteNoiseProfile)
    assertEquals(null, repository.getCustomAudioUri())
    assertEquals(null, repository.getCustomAudioName())
  }

  @Test
  fun `test interval focus mode hasStarted lifecycle and addTimeToInterval`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm = com.example.viewmodel.ChronoViewModel(app)

    vm.setTab(com.example.viewmodel.AppTab.INTERVAL)

    // Initially in standby mode
    assertFalse(vm.intervalState.value.hasStarted)
    assertFalse(vm.intervalState.value.isRunning)
    assertFalse(vm.rootShellState.value.isTimerFullScreen)

    // Start interval -> enters focus mode
    vm.startInterval()
    assertTrue(vm.intervalState.value.hasStarted)
    assertTrue(vm.intervalState.value.isRunning)
    assertTrue(vm.rootShellState.value.isTimerFullScreen)

    // Pause interval -> stays in focus mode so Reset becomes visible
    vm.pauseInterval()
    assertTrue(vm.intervalState.value.hasStarted)
    assertFalse(vm.intervalState.value.isRunning)
    assertTrue(vm.rootShellState.value.isTimerFullScreen)

    // Add time while paused -> extends remaining & total phase millis
    val beforeRemMillis = vm.intervalState.value.phaseRemainingMillis
    vm.addTimeToInterval(60L)
    val afterRemMillis = vm.intervalState.value.phaseRemainingMillis
    assertEquals(beforeRemMillis + 60_000L, afterRemMillis)
    assertTrue(vm.intervalState.value.phaseTotalMillis >= afterRemMillis)

    // Resume interval -> preserves added time
    vm.startInterval()
    assertTrue(vm.intervalState.value.isRunning)
    assertTrue(vm.intervalState.value.phaseRemainingMillis >= beforeRemMillis + 50_000L)

    // Reset interval -> exits focus mode back to standby
    vm.resetInterval()
    assertFalse(vm.intervalState.value.hasStarted)
    assertFalse(vm.intervalState.value.isRunning)
    assertFalse(vm.rootShellState.value.isTimerFullScreen)
  }

  @Test
  fun `test jumping directly to any standard interval phase or multi-step cycle while paused`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm = com.example.viewmodel.ChronoViewModel(app)

    val pomodoro = com.example.data.PresetDefaults.defaultIntervalConfigs.first()
    vm.selectIntervalConfig(pomodoro)
    vm.startInterval()
    vm.pauseInterval()

    // Jump to Break 2 while paused
    vm.jumpToStandardIntervalPhase(com.example.model.IntervalPhase.REST, setNumber = 2)
    assertTrue(vm.intervalState.value.hasStarted)
    assertFalse(vm.intervalState.value.isRunning)
    assertEquals(com.example.model.IntervalPhase.REST, vm.intervalState.value.phase)
    assertEquals(2, vm.intervalState.value.currentSet)
    assertEquals(pomodoro.restSec, vm.intervalState.value.phaseRemainingSeconds)

    // Jump to Study 4 while paused
    vm.jumpToStandardIntervalPhase(com.example.model.IntervalPhase.WORK, setNumber = 4)
    assertEquals(com.example.model.IntervalPhase.WORK, vm.intervalState.value.phase)
    assertEquals(4, vm.intervalState.value.currentSet)
    assertEquals(pomodoro.workSec, vm.intervalState.value.phaseRemainingSeconds)

    // Multi-step across cycles
    val multi = com.example.model.IntervalConfig(
      id = "multi_cycle_jump",
      name = "Cycle Jump",
      repeatCount = 3,
      isCustom = true,
      steps = listOf(
        com.example.model.IntervalStep(id = "a", name = "Read", durationSeconds = 60),
        com.example.model.IntervalStep(id = "b", name = "Recall", durationSeconds = 45)
      )
    )
    vm.saveCustomIntervalPreset(multi)
    vm.startInterval()
    vm.pauseInterval()

    vm.jumpToIntervalStep(stepIndex = 1, setNumber = 3)
    assertEquals(1, vm.intervalState.value.currentStepIndex)
    assertEquals(3, vm.intervalState.value.currentSet)
    assertEquals(45, vm.intervalState.value.phaseRemainingSeconds)
    assertTrue(vm.intervalState.value.hasStarted)
  }

  @Test
  fun `test custom audio pauses and resumes from same position on timer and interval`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val uri = android.net.Uri.parse("content://media/external/audio/media/focus_track.mp3")
    org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(
      org.robolectric.shadows.util.DataSource.toDataSource(app, uri),
      org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(120_000, 0)
    )

    val vm = com.example.viewmodel.ChronoViewModel(app)
    vm.setCustomAudioUri(uri, selectAsDefaultProfile = true)

    // 1. Timer: start -> pause -> resume -> reset
    val timerId = vm.timerState.value.selectedTimerId
    vm.startTimer(timerId)
    assertTrue(vm.customAudioPlayer.isPlaying)
    assertFalse(vm.customAudioPlayer.isPaused)
    assertEquals(uri.toString(), vm.customAudioPlayer.currentUriString)
    assertTrue(vm.settings.value.isWhiteNoisePlaying)

    // Wait briefly for async prepare/start on IO thread
    Thread.sleep(200)

    vm.pauseTimer(timerId)
    assertFalse(vm.customAudioPlayer.isPlaying)
    assertTrue(vm.customAudioPlayer.isPaused)
    assertEquals(uri.toString(), vm.customAudioPlayer.currentUriString)
    assertFalse(vm.settings.value.isWhiteNoisePlaying)

    vm.startTimer(timerId)
    assertTrue(vm.customAudioPlayer.isPlaying)
    assertFalse(vm.customAudioPlayer.isPaused)
    assertEquals(uri.toString(), vm.customAudioPlayer.currentUriString)
    assertTrue(vm.settings.value.isWhiteNoisePlaying)

    vm.resetTimer(timerId)
    assertFalse(vm.customAudioPlayer.isPlaying)
    assertFalse(vm.customAudioPlayer.isPaused)
    assertEquals(null, vm.customAudioPlayer.currentUriString)
    assertFalse(vm.settings.value.isWhiteNoisePlaying)

    // 2. Standard Interval: start -> pause -> resume -> reset
    val pomodoro = com.example.data.PresetDefaults.defaultIntervalConfigs.first()
    vm.selectIntervalConfig(pomodoro)
    vm.startInterval()
    assertTrue(vm.customAudioPlayer.isPlaying)
    assertFalse(vm.customAudioPlayer.isPaused)
    assertEquals(uri.toString(), vm.customAudioPlayer.currentUriString)

    Thread.sleep(200)

    vm.pauseInterval()
    assertFalse(vm.customAudioPlayer.isPlaying)
    assertTrue(vm.customAudioPlayer.isPaused)
    assertEquals(uri.toString(), vm.customAudioPlayer.currentUriString)
    assertFalse(vm.settings.value.isWhiteNoisePlaying)

    vm.startInterval()
    assertTrue(vm.customAudioPlayer.isPlaying)
    assertFalse(vm.customAudioPlayer.isPaused)
    assertEquals(uri.toString(), vm.customAudioPlayer.currentUriString)
    assertTrue(vm.settings.value.isWhiteNoisePlaying)

    vm.resetInterval()
    assertFalse(vm.customAudioPlayer.isPlaying)
    assertFalse(vm.customAudioPlayer.isPaused)
    assertEquals(null, vm.customAudioPlayer.currentUriString)
  }

  @Test
  fun `test custom audio pauses and resumes on multi-step interval`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val stepUri = android.net.Uri.parse("content://media/external/audio/media/step_music.mp3")
    org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(
      org.robolectric.shadows.util.DataSource.toDataSource(app, stepUri),
      org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(90_000, 0)
    )

    val vm = com.example.viewmodel.ChronoViewModel(app)
    val multi = com.example.model.IntervalConfig(
      id = "multi_audio_pause_test",
      name = "Music Flow",
      repeatCount = 1,
      isCustom = true,
      steps = listOf(
        com.example.model.IntervalStep(
          id = "m1",
          name = "Focus",
          durationSeconds = 60,
          backgroundSound = NoiseProfile.CUSTOM_AUDIO,
          customAudioUri = stepUri.toString(),
          customAudioName = "step_music.mp3"
        ),
        com.example.model.IntervalStep(
          id = "m2",
          name = "Break",
          durationSeconds = 30,
          backgroundSound = null
        )
      )
    )
    vm.saveCustomIntervalPreset(multi)

    vm.startInterval()
    assertTrue(vm.customAudioPlayer.isPlaying)
    assertEquals(stepUri.toString(), vm.customAudioPlayer.currentUriString)

    Thread.sleep(200)

    vm.pauseInterval()
    assertFalse(vm.customAudioPlayer.isPlaying)
    assertTrue(vm.customAudioPlayer.isPaused)
    assertEquals(stepUri.toString(), vm.customAudioPlayer.currentUriString)

    vm.startInterval()
    assertTrue(vm.customAudioPlayer.isPlaying)
    assertFalse(vm.customAudioPlayer.isPaused)
    assertEquals(stepUri.toString(), vm.customAudioPlayer.currentUriString)

    vm.resetInterval()
    assertFalse(vm.customAudioPlayer.isPlaying)
    assertFalse(vm.customAudioPlayer.isPaused)
    assertEquals(null, vm.customAudioPlayer.currentUriString)
  }

  @Test
  fun `test last tab, presets category, paused timer, stopwatch laps, and interval state survive app restart`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm1 = com.example.viewmodel.ChronoViewModel(app)

    // 1. Create and start a custom timer, add time, then pause in focus mode
    vm1.createTimer(title = "Physics Lab", durationSeconds = 900L, colorHex = 0xFFFF9100L)
    val customTimerId = vm1.timerState.value.selectedTimerId
    vm1.startTimer(customTimerId)
    vm1.addTimeToTimer(customTimerId, 120L)
    vm1.pauseTimer(customTimerId)
    val expectedTimerRemaining = vm1.timerState.value.timers.first { it.id == customTimerId }.remainingMillis

    // 2. Start stopwatch, record a lap, then pause
    vm1.startStopwatch()
    Thread.sleep(60)
    vm1.recordLap()
    vm1.pauseStopwatch()
    val expectedStopwatchElapsed = vm1.stopwatchState.value.elapsedMillis
    val expectedLaps = vm1.stopwatchState.value.laps
    assertTrue(expectedStopwatchElapsed > 0L)
    assertEquals(1, expectedLaps.size)

    // 3. Configure interval at a specific phase/set while paused
    val multi = com.example.model.IntervalConfig(
      id = "persist_multi",
      name = "Persisted Flow",
      repeatCount = 3,
      isCustom = true,
      steps = listOf(
        com.example.model.IntervalStep(id = "p1", name = "Read", durationSeconds = 120),
        com.example.model.IntervalStep(id = "p2", name = "Practice", durationSeconds = 60)
      )
    )
    vm1.saveCustomIntervalPreset(multi)
    vm1.startInterval()
    vm1.pauseInterval()
    vm1.jumpToIntervalStep(stepIndex = 1, setNumber = 2)
    vm1.addTimeToInterval(30L)

    // 4. Switch to Presets tab and select "Intervals" category, then persist synchronously
    vm1.setTab(com.example.viewmodel.AppTab.PRESETS)
    vm1.setPresetsCategory("Intervals")
    vm1.persistSessionState(commitSync = true)

    // Simulate process death / clearing from recent apps by creating a brand new ViewModel
    val vm2 = com.example.viewmodel.ChronoViewModel(app)

    assertEquals(com.example.viewmodel.AppTab.PRESETS, vm2.currentTab.value)
    assertEquals(com.example.viewmodel.AppTab.PRESETS, vm2.rootShellState.value.currentTab)
    assertEquals("Intervals", vm2.selectedPresetsCategory.value)

    // Timer restored faithfully
    assertEquals(customTimerId, vm2.timerState.value.selectedTimerId)
    val restoredTimer = vm2.timerState.value.timers.first { it.id == customTimerId }
    assertEquals("Physics Lab", restoredTimer.title)
    assertEquals(expectedTimerRemaining, restoredTimer.remainingMillis)
    assertTrue(restoredTimer.hasStarted)
    assertFalse(restoredTimer.isRunning)

    // Stopwatch restored faithfully
    assertFalse(vm2.stopwatchState.value.isRunning)
    assertEquals(expectedStopwatchElapsed, vm2.stopwatchState.value.elapsedMillis)
    assertEquals(1, vm2.stopwatchState.value.laps.size)
    assertEquals(expectedLaps.first().lapTimeMillis, vm2.stopwatchState.value.laps.first().lapTimeMillis)

    // Interval restored faithfully
    assertEquals("persist_multi", vm2.intervalState.value.config.id)
    assertEquals(1, vm2.intervalState.value.currentStepIndex)
    assertEquals(2, vm2.intervalState.value.currentSet)
    assertEquals(90_000L, vm2.intervalState.value.phaseRemainingMillis)
    assertTrue(vm2.intervalState.value.hasStarted)
    assertFalse(vm2.intervalState.value.isRunning)
  }

  @Test
  fun `test running timer, stopwatch, and interval fast-forward across wall-clock restart`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val repository = PresetRepository(app)

    val savedAt = System.currentTimeMillis() - 2_500L // 2.5 seconds ago
    val intervalConfig = com.example.model.IntervalConfig(
      id = "ff_interval",
      name = "Fast Forward",
      warmupSec = 0,
      workSec = 2,
      restSec = 10,
      sets = 2
    )
    repository.saveSessionState(
      com.example.data.AppSessionState(
        currentTab = com.example.viewmodel.AppTab.INTERVAL.name,
        selectedPresetsCategory = "All",
        savedAtEpochMillis = savedAt,
        stopwatchElapsedMillis = 5_000L,
        stopwatchIsRunning = true,
        timers = listOf(
          com.example.model.TimerItem(
            id = "t_run",
            title = "Running Timer",
            initialDurationMillis = 60_000L,
            remainingMillis = 30_000L,
            isRunning = true,
            hasStarted = true
          )
        ),
        selectedTimerId = "t_run",
        intervalConfig = intervalConfig,
        intervalPhase = com.example.model.IntervalPhase.WORK.name,
        intervalPhaseRemainingSeconds = 2,
        intervalPhaseRemainingMillis = 2_000L,
        intervalPhaseTotalMillis = 2_000L,
        intervalCurrentSet = 1,
        intervalCurrentStepIndex = 0,
        intervalIsRunning = true,
        intervalHasStarted = true,
        intervalProgressInPhase = 1f
      ),
      commitSync = true
    )

    val vm = com.example.viewmodel.ChronoViewModel(app)

    // Tab restored directly to INTERVAL in focus mode
    assertEquals(com.example.viewmodel.AppTab.INTERVAL, vm.currentTab.value)
    assertTrue(vm.rootShellState.value.isTimerFullScreen)

    // Stopwatch continued past 5_000 + 2_500 = 7_500ms
    assertTrue(vm.stopwatchState.value.isRunning)
    assertTrue(vm.stopwatchState.value.elapsedMillis >= 7_400L)

    // Timer continued from 30_000 - 2_500 = 27_500ms
    val restoredTimer = vm.timerState.value.timers.first()
    assertTrue(restoredTimer.isRunning)
    assertTrue(restoredTimer.remainingMillis <= 27_600L)
    assertTrue(restoredTimer.remainingMillis >= 25_000L)

    // Interval consumed 2_000ms of WORK set 1 and advanced into REST set 1 (~9_500ms remaining)
    assertTrue(vm.intervalState.value.isRunning)
    assertEquals(com.example.model.IntervalPhase.REST, vm.intervalState.value.phase)
    assertEquals(1, vm.intervalState.value.currentSet)
    assertTrue(vm.intervalState.value.phaseRemainingMillis <= 9_600L)
    assertTrue(vm.intervalState.value.phaseRemainingMillis >= 8_000L)

    vm.pauseStopwatch()
    vm.pauseTimer("t_run")
    vm.pauseInterval()
  }

  @Test
  fun `test removing and restoring individual and all default quick timers, intervals, and presets with persistence`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm1 = com.example.viewmodel.ChronoViewModel(app)

    // Initially all defaults are visible
    assertEquals(com.example.data.PresetDefaults.defaultQuickTimerDurations.size, vm1.visibleDefaultQuickTimers.value.size)
    assertEquals(com.example.data.PresetDefaults.defaultTimerPresets.size, vm1.visibleDefaultTimerPresets.value.size)
    assertEquals(com.example.data.PresetDefaults.defaultIntervalConfigs.size, vm1.visibleDefaultIntervalConfigs.value.size)
    assertTrue(vm1.defaultsVisibility.value.hasAnyDefaults)
    assertFalse(vm1.defaultsVisibility.value.hasRemovedAnyDefaults)

    // Add a custom preset and custom interval preset to confirm they are preserved
    vm1.addCustomPreset("My Essay", 1800L, "Custom", 0xFF00E5FFL)
    val customInterval = com.example.model.IntervalConfig(
      id = "my_custom_interval",
      name = "My Flow",
      repeatCount = 2,
      isCustom = true,
      steps = listOf(com.example.model.IntervalStep(id = "cs1", name = "Focus", durationSeconds = 900))
    )
    vm1.saveCustomIntervalPreset(customInterval, selectAfterSave = false)

    // Remove one item from each default category
    vm1.removeDefaultQuickTimer(15 * 60)
    vm1.removeDefaultTimerPreset("preset_pomodoro")
    vm1.removeDefaultIntervalPreset("pomodoro_cycle")

    assertFalse((15 * 60) in vm1.visibleDefaultQuickTimers.value)
    assertTrue(vm1.visibleDefaultTimerPresets.value.none { it.id == "preset_pomodoro" })
    assertTrue(vm1.visibleDefaultIntervalConfigs.value.none { it.id == "pomodoro_cycle" })
    assertTrue(vm1.defaultsVisibility.value.hasRemovedAnyDefaults)
    // Removing selected default interval switches to next available default
    assertEquals("focus_50_10", vm1.intervalState.value.config.id)

    // Remove ALL defaults across quick timers, intervals, and study presets
    vm1.removeAllDefaults()
    assertTrue(vm1.visibleDefaultQuickTimers.value.isEmpty())
    assertTrue(vm1.visibleDefaultTimerPresets.value.isEmpty())
    assertTrue(vm1.visibleDefaultIntervalConfigs.value.isEmpty())
    assertFalse(vm1.defaultsVisibility.value.hasAnyDefaults)
    assertTrue(vm1.defaultsVisibility.value.hasRemovedAnyDefaults)

    // Active interval falls back to custom interval when all defaults are removed
    assertEquals("my_custom_interval", vm1.intervalState.value.config.id)
    // Custom presets remain intact
    assertEquals(1, vm1.customPresets.value.size)
    assertEquals(1, vm1.customIntervalPresets.value.size)

    // Simulate app restart
    val vm2 = com.example.viewmodel.ChronoViewModel(app)
    assertTrue(vm2.visibleDefaultQuickTimers.value.isEmpty())
    assertTrue(vm2.visibleDefaultTimerPresets.value.isEmpty())
    assertTrue(vm2.visibleDefaultIntervalConfigs.value.isEmpty())
    assertFalse(vm2.defaultsVisibility.value.hasAnyDefaults)
    assertTrue(vm2.defaultsVisibility.value.hasRemovedAnyDefaults)

    // Restore all defaults
    vm2.restoreAllDefaults()
    assertEquals(com.example.data.PresetDefaults.defaultQuickTimerDurations.size, vm2.visibleDefaultQuickTimers.value.size)
    assertEquals(com.example.data.PresetDefaults.defaultTimerPresets.size, vm2.visibleDefaultTimerPresets.value.size)
    assertEquals(com.example.data.PresetDefaults.defaultIntervalConfigs.size, vm2.visibleDefaultIntervalConfigs.value.size)
    assertTrue(vm2.defaultsVisibility.value.hasAnyDefaults)
    assertFalse(vm2.defaultsVisibility.value.hasRemovedAnyDefaults)
  }

  @Test
  fun `test removing all default intervals when no custom intervals exist falls back cleanly`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm = com.example.viewmodel.ChronoViewModel(app)

    vm.removeAllDefaultIntervalPresets()
    assertTrue(vm.visibleDefaultIntervalConfigs.value.isEmpty())
    assertEquals("custom_blank", vm.intervalState.value.config.id)
    assertTrue(vm.intervalState.value.phaseRemainingSeconds > 0)

    vm.restoreDefaultIntervalPresets()
    assertEquals(com.example.data.PresetDefaults.defaultIntervalConfigs.size, vm.visibleDefaultIntervalConfigs.value.size)
    assertEquals(com.example.data.PresetDefaults.defaultIntervalConfigs.first().id, vm.intervalState.value.config.id)
  }
}
