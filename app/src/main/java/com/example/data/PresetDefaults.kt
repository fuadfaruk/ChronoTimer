package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.IntervalConfig
import com.example.model.IntervalStep
import com.example.model.LapItem
import com.example.model.StopwatchStats
import com.example.model.TimerItem
import com.example.model.TimerPreset
import com.example.util.NoiseProfile
import org.json.JSONArray
import org.json.JSONObject

data class AppSessionState(
  val currentTab: String = "TIMER",
  val selectedPresetsCategory: String = "All",
  val savedAtEpochMillis: Long = 0L,
  val stopwatchElapsedMillis: Long = 0L,
  val stopwatchIsRunning: Boolean = false,
  val stopwatchLaps: List<LapItem> = emptyList(),
  val stopwatchStats: StopwatchStats = StopwatchStats(),
  val timers: List<TimerItem> = emptyList(),
  val selectedTimerId: String = "default_timer",
  val ringingTimerId: String? = null,
  val intervalConfig: IntervalConfig? = null,
  val intervalPhase: String = "READY",
  val intervalPhaseRemainingSeconds: Int = 0,
  val intervalPhaseRemainingMillis: Long = 0L,
  val intervalPhaseTotalMillis: Long = 0L,
  val intervalCurrentSet: Int = 1,
  val intervalCurrentStepIndex: Int = 0,
  val intervalIsRunning: Boolean = false,
  val intervalHasStarted: Boolean = false,
  val intervalProgressInPhase: Float = 1f,
  val intervalIsCompletionRinging: Boolean = false
)

object PresetDefaults {
  val defaultTimerPresets = listOf(
    TimerPreset(
      id = "preset_pomodoro",
      title = "Pomodoro Study",
      durationSeconds = 1500, // 25 min
      category = "Study",
      iconName = "Schedule",
      colorHex = 0xFF00E5FF
    ),
    TimerPreset(
      id = "preset_deep_work",
      title = "Deep Focus Block",
      durationSeconds = 3000, // 50 min
      category = "Study",
      iconName = "School",
      colorHex = 0xFF00E676
    ),
    TimerPreset(
      id = "preset_short_break",
      title = "Study Break",
      durationSeconds = 300, // 5 min
      category = "Break",
      iconName = "SelfImprovement",
      colorHex = 0xFFB388FF
    ),
    TimerPreset(
      id = "preset_reading",
      title = "Reading Sprint",
      durationSeconds = 2700, // 45 min
      category = "Study",
      iconName = "MenuBook",
      colorHex = 0xFFFF9100
    ),
    TimerPreset(
      id = "preset_exam_review",
      title = "Exam Review",
      durationSeconds = 3600, // 60 min
      category = "Study",
      iconName = "Psychology",
      colorHex = 0xFFFF5252
    ),
    TimerPreset(
      id = "preset_quick_quiz",
      title = "Flashcard Drill",
      durationSeconds = 900, // 15 min
      category = "Study",
      iconName = "Speed",
      colorHex = 0xFFFFD600
    )
  )

  val defaultQuickTimerDurations = listOf(
    15 * 60,
    25 * 60,
    45 * 60,
    50 * 60,
    60 * 60
  )

  val defaultIntervalConfigs = listOf(
    IntervalConfig(
      id = "pomodoro_cycle",
      name = "Pomodoro (25m Study / 5m Break)",
      warmupSec = 0,
      workSec = 1500, // 25 min
      restSec = 300,  // 5 min
      sets = 4
    ),
    IntervalConfig(
      id = "focus_50_10",
      name = "Deep Focus (50m Study / 10m Break)",
      warmupSec = 0,
      workSec = 3000, // 50 min
      restSec = 600,  // 10 min
      sets = 3
    ),
    IntervalConfig(
      id = "sprint_review",
      name = "Review Sprint (15m Study / 3m Break)",
      warmupSec = 0,
      workSec = 900,  // 15 min
      restSec = 180,  // 3 min
      sets = 4
    ),
    IntervalConfig(
      id = "quick_tabata",
      name = "Quick Movement Break (20s / 10s)",
      warmupSec = 5,
      workSec = 20,
      restSec = 10,
      sets = 8
    )
  )
}

class PresetRepository(context: Context) {
  private val prefs: SharedPreferences =
    context.getSharedPreferences("chrono_timer_prefs", Context.MODE_PRIVATE)

  private val KEY_CUSTOM_PRESETS = "custom_timer_presets"
  private val KEY_CUSTOM_INTERVAL_PRESETS = "custom_interval_presets"
  private val KEY_REMOVED_DEFAULT_QUICK_TIMERS = "removed_default_quick_timers"
  private val KEY_REMOVED_DEFAULT_TIMER_PRESETS = "removed_default_timer_presets"
  private val KEY_REMOVED_DEFAULT_INTERVAL_PRESETS = "removed_default_interval_presets"
  private val KEY_APP_SESSION_STATE = "app_session_state_v1"
  private val KEY_SOUND_ENABLED = "setting_sound_enabled"
  private val KEY_VIBE_ENABLED = "setting_vibe_enabled"
  private val KEY_KEEP_SCREEN = "setting_keep_screen"
  private val KEY_WHITE_NOISE_ENABLED = "setting_white_noise_enabled"
  private val KEY_WHITE_NOISE_PROFILE = "setting_white_noise_profile"
  private val KEY_WHITE_NOISE_VOLUME = "setting_white_noise_volume"
  private val KEY_CUSTOM_AUDIO_URI = "setting_custom_audio_uri"
  private val KEY_CUSTOM_AUDIO_NAME = "setting_custom_audio_name"
  private val KEY_QUICK_ADD_SECONDS = "setting_quick_add_seconds"
  private val KEY_THEME_MODE = "setting_theme_mode"
  private val KEY_DYNAMIC_COLOR = "setting_dynamic_color"

  fun getSoundEnabled(): Boolean = prefs.getBoolean(KEY_SOUND_ENABLED, true)
  fun setSoundEnabled(value: Boolean) = prefs.edit().putBoolean(KEY_SOUND_ENABLED, value).apply()

  fun getVibrationEnabled(): Boolean = prefs.getBoolean(KEY_VIBE_ENABLED, true)
  fun setVibrationEnabled(value: Boolean) = prefs.edit().putBoolean(KEY_VIBE_ENABLED, value).apply()

  fun getKeepScreenOn(): Boolean = prefs.getBoolean(KEY_KEEP_SCREEN, true)
  fun setKeepScreenOn(value: Boolean) = prefs.edit().putBoolean(KEY_KEEP_SCREEN, value).apply()

  fun getWhiteNoiseEnabled(): Boolean = prefs.getBoolean(KEY_WHITE_NOISE_ENABLED, true)
  fun setWhiteNoiseEnabled(value: Boolean) = prefs.edit().putBoolean(KEY_WHITE_NOISE_ENABLED, value).apply()

  fun getWhiteNoiseProfile(): String = prefs.getString(KEY_WHITE_NOISE_PROFILE, "VOICE_MASKING") ?: "VOICE_MASKING"
  fun setWhiteNoiseProfile(profile: String) = prefs.edit().putString(KEY_WHITE_NOISE_PROFILE, profile).apply()

  fun getWhiteNoiseVolume(): Float = prefs.getFloat(KEY_WHITE_NOISE_VOLUME, 0.7f)
  fun setWhiteNoiseVolume(volume: Float) = prefs.edit().putFloat(KEY_WHITE_NOISE_VOLUME, volume).apply()

  fun getCustomAudioUri(): String? = prefs.getString(KEY_CUSTOM_AUDIO_URI, null)
  fun setCustomAudioUri(uri: String?) {
    if (uri.isNullOrBlank()) {
      prefs.edit().remove(KEY_CUSTOM_AUDIO_URI).apply()
    } else {
      prefs.edit().putString(KEY_CUSTOM_AUDIO_URI, uri).apply()
    }
  }

  fun getCustomAudioName(): String? = prefs.getString(KEY_CUSTOM_AUDIO_NAME, null)
  fun setCustomAudioName(name: String?) {
    if (name.isNullOrBlank()) {
      prefs.edit().remove(KEY_CUSTOM_AUDIO_NAME).apply()
    } else {
      prefs.edit().putString(KEY_CUSTOM_AUDIO_NAME, name).apply()
    }
  }

  fun getQuickAddSeconds(): Int = prefs.getInt(KEY_QUICK_ADD_SECONDS, 300).coerceAtLeast(1)
  fun setQuickAddSeconds(seconds: Int) = prefs.edit().putInt(KEY_QUICK_ADD_SECONDS, seconds.coerceAtLeast(1)).apply()

  fun getThemeMode(): String = prefs.getString(KEY_THEME_MODE, "SYSTEM") ?: "SYSTEM"
  fun setThemeMode(mode: String) = prefs.edit().putString(KEY_THEME_MODE, mode).apply()

  fun getDynamicColorEnabled(): Boolean = prefs.getBoolean(KEY_DYNAMIC_COLOR, true)
  fun setDynamicColorEnabled(enabled: Boolean) = prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()

  fun getRemovedDefaultQuickTimers(): Set<Int> {
    return prefs.getStringSet(KEY_REMOVED_DEFAULT_QUICK_TIMERS, emptySet())
      ?.mapNotNull { it.toIntOrNull() }
      ?.toSet()
      ?: emptySet()
  }

  fun setRemovedDefaultQuickTimers(durations: Set<Int>) {
    prefs.edit()
      .putStringSet(KEY_REMOVED_DEFAULT_QUICK_TIMERS, durations.map { it.toString() }.toSet())
      .apply()
  }

  fun getRemovedDefaultTimerPresets(): Set<String> {
    return prefs.getStringSet(KEY_REMOVED_DEFAULT_TIMER_PRESETS, emptySet())?.toSet() ?: emptySet()
  }

  fun setRemovedDefaultTimerPresets(ids: Set<String>) {
    prefs.edit().putStringSet(KEY_REMOVED_DEFAULT_TIMER_PRESETS, ids.toSet()).apply()
  }

  fun getRemovedDefaultIntervalPresets(): Set<String> {
    return prefs.getStringSet(KEY_REMOVED_DEFAULT_INTERVAL_PRESETS, emptySet())?.toSet() ?: emptySet()
  }

  fun setRemovedDefaultIntervalPresets(ids: Set<String>) {
    prefs.edit().putStringSet(KEY_REMOVED_DEFAULT_INTERVAL_PRESETS, ids.toSet()).apply()
  }

  fun loadCustomPresets(): List<TimerPreset> {
    val raw = prefs.getString(KEY_CUSTOM_PRESETS, null) ?: return emptyList()
    return try {
      val jsonArray = JSONArray(raw)
      val list = mutableListOf<TimerPreset>()
      for (i in 0 until jsonArray.length()) {
        val obj = jsonArray.getJSONObject(i)
        list.add(
          TimerPreset(
            id = obj.getString("id"),
            title = obj.getString("title"),
            durationSeconds = obj.getLong("durationSeconds"),
            category = obj.optString("category", "Custom"),
            iconName = obj.optString("iconName", "Timer"),
            colorHex = obj.optLong("colorHex", 0xFF00E5FF)
          )
        )
      }
      list
    } catch (_: Exception) {
      emptyList()
    }
  }

  fun saveCustomPresets(presets: List<TimerPreset>) {
    try {
      val jsonArray = JSONArray()
      for (preset in presets) {
        val obj = JSONObject()
        obj.put("id", preset.id)
        obj.put("title", preset.title)
        obj.put("durationSeconds", preset.durationSeconds)
        obj.put("category", preset.category)
        obj.put("iconName", preset.iconName)
        obj.put("colorHex", preset.colorHex)
        jsonArray.put(obj)
      }
      prefs.edit().putString(KEY_CUSTOM_PRESETS, jsonArray.toString()).apply()
    } catch (_: Exception) {}
  }

  fun loadCustomIntervalPresets(): List<IntervalConfig> {
    val raw = prefs.getString(KEY_CUSTOM_INTERVAL_PRESETS, null) ?: return emptyList()
    return try {
      val jsonArray = JSONArray(raw)
      val list = mutableListOf<IntervalConfig>()
      for (i in 0 until jsonArray.length()) {
        val obj = jsonArray.getJSONObject(i)
        val parsed = jsonToIntervalConfig(obj, forceCustom = true)
        if (parsed != null && parsed.steps.isNotEmpty()) {
          list.add(parsed)
        }
      }
      list
    } catch (_: Exception) {
      emptyList()
    }
  }

  fun saveCustomIntervalPresets(presets: List<IntervalConfig>) {
    try {
      val jsonArray = JSONArray()
      for (preset in presets) {
        jsonArray.put(intervalConfigToJson(preset))
      }
      prefs.edit().putString(KEY_CUSTOM_INTERVAL_PRESETS, jsonArray.toString()).apply()
    } catch (_: Exception) {}
  }

  fun loadSessionState(): AppSessionState? {
    val raw = prefs.getString(KEY_APP_SESSION_STATE, null) ?: return null
    return try {
      val obj = JSONObject(raw)

      val lapsArray = obj.optJSONArray("stopwatchLaps") ?: JSONArray()
      val laps = buildList {
        for (i in 0 until lapsArray.length()) {
          val lapObj = lapsArray.getJSONObject(i)
          add(
            LapItem(
              lapNumber = lapObj.optInt("lapNumber", i + 1),
              lapTimeMillis = lapObj.optLong("lapTimeMillis", 0L),
              overallTimeMillis = lapObj.optLong("overallTimeMillis", 0L)
            )
          )
        }
      }

      val statsObj = obj.optJSONObject("stopwatchStats")
      val stats = if (statsObj != null) {
        StopwatchStats(
          bestLapIndex = if (statsObj.isNull("bestLapIndex")) null else statsObj.optInt("bestLapIndex"),
          worstLapIndex = if (statsObj.isNull("worstLapIndex")) null else statsObj.optInt("worstLapIndex"),
          averageLapMillis = statsObj.optLong("averageLapMillis", 0L)
        )
      } else {
        StopwatchStats()
      }

      val timersArray = obj.optJSONArray("timers") ?: JSONArray()
      val timers = buildList {
        for (i in 0 until timersArray.length()) {
          val tObj = timersArray.getJSONObject(i)
          add(
            TimerItem(
              id = tObj.getString("id"),
              title = tObj.optString("title", "Timer"),
              initialDurationMillis = tObj.optLong("initialDurationMillis", 60_000L).coerceAtLeast(1000L),
              remainingMillis = tObj.optLong("remainingMillis", 0L).coerceAtLeast(0L),
              isRunning = tObj.optBoolean("isRunning", false),
              isFinished = tObj.optBoolean("isFinished", false),
              hasStarted = tObj.optBoolean("hasStarted", false),
              colorHex = tObj.optLong("colorHex", 0xFF00E5FFL)
            )
          )
        }
      }

      val intervalObj = obj.optJSONObject("intervalConfig")
      val intervalConfig = if (intervalObj != null) jsonToIntervalConfig(intervalObj) else null

      AppSessionState(
        currentTab = obj.optString("currentTab", "TIMER"),
        selectedPresetsCategory = obj.optString("selectedPresetsCategory", "All"),
        savedAtEpochMillis = obj.optLong("savedAtEpochMillis", 0L),
        stopwatchElapsedMillis = obj.optLong("stopwatchElapsedMillis", 0L).coerceAtLeast(0L),
        stopwatchIsRunning = obj.optBoolean("stopwatchIsRunning", false),
        stopwatchLaps = laps,
        stopwatchStats = stats,
        timers = timers,
        selectedTimerId = obj.optString("selectedTimerId", "default_timer"),
        ringingTimerId = if (obj.isNull("ringingTimerId")) null else obj.optString("ringingTimerId", "").ifBlank { null },
        intervalConfig = intervalConfig,
        intervalPhase = obj.optString("intervalPhase", "READY"),
        intervalPhaseRemainingSeconds = obj.optInt("intervalPhaseRemainingSeconds", 0).coerceAtLeast(0),
        intervalPhaseRemainingMillis = obj.optLong("intervalPhaseRemainingMillis", 0L).coerceAtLeast(0L),
        intervalPhaseTotalMillis = obj.optLong("intervalPhaseTotalMillis", 0L).coerceAtLeast(0L),
        intervalCurrentSet = obj.optInt("intervalCurrentSet", 1).coerceAtLeast(1),
        intervalCurrentStepIndex = obj.optInt("intervalCurrentStepIndex", 0).coerceAtLeast(0),
        intervalIsRunning = obj.optBoolean("intervalIsRunning", false),
        intervalHasStarted = obj.optBoolean("intervalHasStarted", false),
        intervalProgressInPhase = obj.optDouble("intervalProgressInPhase", 1.0).toFloat().coerceIn(0f, 1f),
        intervalIsCompletionRinging = obj.optBoolean("intervalIsCompletionRinging", false)
      )
    } catch (_: Exception) {
      null
    }
  }

  fun saveSessionState(state: AppSessionState, commitSync: Boolean = false) {
    try {
      val obj = JSONObject()
      obj.put("currentTab", state.currentTab)
      obj.put("selectedPresetsCategory", state.selectedPresetsCategory)
      obj.put("savedAtEpochMillis", state.savedAtEpochMillis)

      obj.put("stopwatchElapsedMillis", state.stopwatchElapsedMillis)
      obj.put("stopwatchIsRunning", state.stopwatchIsRunning)

      val lapsArray = JSONArray()
      for (lap in state.stopwatchLaps) {
        val lapObj = JSONObject()
        lapObj.put("lapNumber", lap.lapNumber)
        lapObj.put("lapTimeMillis", lap.lapTimeMillis)
        lapObj.put("overallTimeMillis", lap.overallTimeMillis)
        lapsArray.put(lapObj)
      }
      obj.put("stopwatchLaps", lapsArray)

      val statsObj = JSONObject()
      statsObj.put("bestLapIndex", state.stopwatchStats.bestLapIndex ?: JSONObject.NULL)
      statsObj.put("worstLapIndex", state.stopwatchStats.worstLapIndex ?: JSONObject.NULL)
      statsObj.put("averageLapMillis", state.stopwatchStats.averageLapMillis)
      obj.put("stopwatchStats", statsObj)

      val timersArray = JSONArray()
      for (timer in state.timers) {
        val tObj = JSONObject()
        tObj.put("id", timer.id)
        tObj.put("title", timer.title)
        tObj.put("initialDurationMillis", timer.initialDurationMillis)
        tObj.put("remainingMillis", timer.remainingMillis)
        tObj.put("isRunning", timer.isRunning)
        tObj.put("isFinished", timer.isFinished)
        tObj.put("hasStarted", timer.hasStarted)
        tObj.put("colorHex", timer.colorHex)
        timersArray.put(tObj)
      }
      obj.put("timers", timersArray)
      obj.put("selectedTimerId", state.selectedTimerId)
      obj.put("ringingTimerId", state.ringingTimerId ?: JSONObject.NULL)

      if (state.intervalConfig != null) {
        obj.put("intervalConfig", intervalConfigToJson(state.intervalConfig))
      } else {
        obj.put("intervalConfig", JSONObject.NULL)
      }
      obj.put("intervalPhase", state.intervalPhase)
      obj.put("intervalPhaseRemainingSeconds", state.intervalPhaseRemainingSeconds)
      obj.put("intervalPhaseRemainingMillis", state.intervalPhaseRemainingMillis)
      obj.put("intervalPhaseTotalMillis", state.intervalPhaseTotalMillis)
      obj.put("intervalCurrentSet", state.intervalCurrentSet)
      obj.put("intervalCurrentStepIndex", state.intervalCurrentStepIndex)
      obj.put("intervalIsRunning", state.intervalIsRunning)
      obj.put("intervalHasStarted", state.intervalHasStarted)
      obj.put("intervalProgressInPhase", state.intervalProgressInPhase.toDouble())
      obj.put("intervalIsCompletionRinging", state.intervalIsCompletionRinging)

      val editor = prefs.edit().putString(KEY_APP_SESSION_STATE, obj.toString())
      if (commitSync) {
        editor.commit()
      } else {
        editor.apply()
      }
    } catch (_: Exception) {}
  }

  private fun intervalConfigToJson(config: IntervalConfig): JSONObject {
    val obj = JSONObject()
    obj.put("id", config.id)
    obj.put("name", config.name)
    obj.put("warmupSec", config.warmupSec)
    obj.put("workSec", config.workSec)
    obj.put("restSec", config.restSec)
    obj.put("sets", config.sets)
    obj.put("repeatCount", config.repeatCount.coerceAtLeast(1))
    obj.put("isCustom", config.isCustom)
    val stepsArray = JSONArray()
    for (step in config.steps) {
      val stepObj = JSONObject()
      stepObj.put("id", step.id)
      stepObj.put("name", step.name)
      stepObj.put("durationSeconds", step.durationSeconds)
      if (step.backgroundSound != null) {
        stepObj.put("backgroundSound", step.backgroundSound.name)
      } else {
        stepObj.put("backgroundSound", JSONObject.NULL)
      }
      stepObj.put("colorHex", step.colorHex)
      if (!step.customAudioUri.isNullOrBlank()) {
        stepObj.put("customAudioUri", step.customAudioUri)
      } else {
        stepObj.put("customAudioUri", JSONObject.NULL)
      }
      if (!step.customAudioName.isNullOrBlank()) {
        stepObj.put("customAudioName", step.customAudioName)
      } else {
        stepObj.put("customAudioName", JSONObject.NULL)
      }
      stepsArray.put(stepObj)
    }
    obj.put("steps", stepsArray)
    return obj
  }

  private fun jsonToIntervalConfig(obj: JSONObject, forceCustom: Boolean = false): IntervalConfig? {
    return try {
      val stepsArray = obj.optJSONArray("steps") ?: JSONArray()
      val steps = mutableListOf<IntervalStep>()
      for (j in 0 until stepsArray.length()) {
        val stepObj = stepsArray.getJSONObject(j)
        val soundName = if (stepObj.isNull("backgroundSound")) null else stepObj.optString("backgroundSound", "")
        val sound = if (soundName.isNullOrBlank()) null else try {
          NoiseProfile.valueOf(soundName)
        } catch (_: Exception) {
          null
        }
        val stepCustomUri = if (stepObj.isNull("customAudioUri")) {
          null
        } else {
          stepObj.optString("customAudioUri", "").ifBlank { null }
        }
        val stepCustomName = if (stepObj.isNull("customAudioName")) {
          null
        } else {
          stepObj.optString("customAudioName", "").ifBlank { null }
        }
        steps.add(
          IntervalStep(
            id = stepObj.optString("id", "step_$j"),
            name = stepObj.optString("name", "Interval ${j + 1}"),
            durationSeconds = stepObj.optInt("durationSeconds", 60).coerceAtLeast(1),
            backgroundSound = sound,
            colorHex = stepObj.optLong("colorHex", 0xFF00E676),
            customAudioUri = stepCustomUri,
            customAudioName = stepCustomName
          )
        )
      }

      val isCustom = forceCustom || obj.optBoolean("isCustom", false)
      val repeatCount = obj.optInt("repeatCount", 1).coerceAtLeast(1)
      val fallbackWork = steps.firstOrNull()?.durationSeconds ?: 20
      IntervalConfig(
        id = obj.getString("id"),
        name = obj.getString("name"),
        warmupSec = obj.optInt("warmupSec", 0).coerceAtLeast(0),
        workSec = obj.optInt("workSec", fallbackWork).coerceAtLeast(1),
        restSec = obj.optInt("restSec", 0).coerceAtLeast(0),
        sets = obj.optInt("sets", repeatCount).coerceAtLeast(1),
        steps = steps,
        repeatCount = repeatCount,
        isCustom = isCustom
      )
    } catch (_: Exception) {
      null
    }
  }
}
