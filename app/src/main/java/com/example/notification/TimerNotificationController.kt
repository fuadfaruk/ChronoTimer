package com.example.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.PresetRepository
import com.example.model.IntervalPhase
import com.example.model.TimeFormatter
import java.lang.ref.WeakReference

enum class ActiveNotificationKind {
  TIMER,
  INTERVAL
}

data class TimerNotificationSnapshot(
  val kind: ActiveNotificationKind,
  val targetId: String,
  val title: String,
  val initialDurationMillis: Long,
  val remainingMillis: Long,
  val isRunning: Boolean,
  val isFinished: Boolean,
  val quickAddSeconds: Int,
  val updatedAtElapsedRealtime: Long = SystemClock.elapsedRealtime()
) {
  fun currentRemainingMillis(nowElapsed: Long = SystemClock.elapsedRealtime()): Long {
    return if (isRunning && !isFinished) {
      val elapsed = (nowElapsed - updatedAtElapsedRealtime).coerceAtLeast(0L)
      (remainingMillis - elapsed).coerceAtLeast(0L)
    } else {
      remainingMillis.coerceAtLeast(0L)
    }
  }
}

interface TimerNotificationDelegate {
  fun onNotificationAddTime(kind: ActiveNotificationKind, targetId: String, additionalSeconds: Long): TimerNotificationSnapshot?
  fun onNotificationPause(kind: ActiveNotificationKind, targetId: String): TimerNotificationSnapshot?
  fun onNotificationReset(kind: ActiveNotificationKind, targetId: String)
}

object TimerNotificationController {
  const val CHANNEL_ID = "timer_running_channel"
  const val NOTIFICATION_ID = 4201

  const val ACTION_START_OR_UPDATE = "com.example.action.TIMER_NOTIF_START_OR_UPDATE"
  const val ACTION_STOP = "com.example.action.TIMER_NOTIF_STOP"
  const val ACTION_ADD_TIME = "com.example.action.TIMER_NOTIF_ADD_TIME"
  const val ACTION_PAUSE = "com.example.action.TIMER_NOTIF_PAUSE"
  const val ACTION_RESET = "com.example.action.TIMER_NOTIF_RESET"

  const val EXTRA_KIND = "extra_timer_kind"
  const val EXTRA_TARGET_ID = "extra_timer_target_id"
  const val EXTRA_ADD_SECONDS = "extra_timer_add_seconds"
  const val EXTRA_OPEN_TAB = "extra_open_tab"

  private const val REQ_CONTENT = 100
  private const val REQ_ADD_TIME = 101
  private const val REQ_PAUSE = 102
  private const val REQ_RESET = 103

  private var delegateRef: WeakReference<TimerNotificationDelegate>? = null

  @Volatile
  var isAppInForeground: Boolean = true

  @Volatile
  var isNotificationShowing: Boolean = false
    private set

  @Volatile
  var currentSnapshot: TimerNotificationSnapshot? = null
    private set

  fun attachDelegate(delegate: TimerNotificationDelegate) {
    delegateRef = WeakReference(delegate)
  }

  fun detachDelegate(delegate: TimerNotificationDelegate) {
    if (delegateRef?.get() === delegate) {
      delegateRef = null
    }
  }

  fun createNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(NotificationManager::class.java) ?: return
      val existing = manager.getNotificationChannel(CHANNEL_ID)
      if (existing != null) return

      val channel = NotificationChannel(
        CHANNEL_ID,
        context.getString(R.string.notif_channel_timer_name),
        NotificationManager.IMPORTANCE_LOW
      ).apply {
        description = context.getString(R.string.notif_channel_timer_desc)
        setShowBadge(false)
        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        enableVibration(false)
        setSound(null, null)
      }
      manager.createNotificationChannel(channel)
    }
  }

  fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
      ) == PackageManager.PERMISSION_GRANTED
    } else {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
  }

  fun formatCompactAddLabel(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(1)
    val mins = safe / 60
    val secs = safe % 60
    return when {
      secs == 0 -> "+${mins}m"
      mins == 0 -> "+${secs}s"
      else -> "+${mins}m${secs}s"
    }
  }

  fun showMinimizedNotification(context: Context, snapshot: TimerNotificationSnapshot) {
    if (!hasNotificationPermission(context)) return
    val appCtx = context.applicationContext
    createNotificationChannel(appCtx)

    currentSnapshot = snapshot.copy(updatedAtElapsedRealtime = SystemClock.elapsedRealtime())
    isNotificationShowing = true

    val serviceIntent = Intent(appCtx, TimerNotificationService::class.java).apply {
      action = ACTION_START_OR_UPDATE
    }
    try {
      ContextCompat.startForegroundService(appCtx, serviceIntent)
    } catch (_: Exception) {
      // Fallback if the platform blocks FGS launch during an edge-case lifecycle transition
      postNotificationDirectly(appCtx, currentSnapshot!!)
    }
  }

  fun updateIfShowing(context: Context, snapshot: TimerNotificationSnapshot) {
    if (!isNotificationShowing || isAppInForeground) return
    val appCtx = context.applicationContext
    if (!hasNotificationPermission(appCtx)) {
      dismissNotification(appCtx)
      return
    }
    currentSnapshot = snapshot.copy(updatedAtElapsedRealtime = SystemClock.elapsedRealtime())
    val serviceIntent = Intent(appCtx, TimerNotificationService::class.java).apply {
      action = ACTION_START_OR_UPDATE
    }
    try {
      appCtx.startService(serviceIntent)
    } catch (_: Exception) {
      postNotificationDirectly(appCtx, currentSnapshot!!)
    }
  }

  fun dismissNotification(context: Context) {
    val appCtx = context.applicationContext
    val wasShowing = isNotificationShowing
    isNotificationShowing = false
    currentSnapshot = null

    if (wasShowing) {
      try {
        val stopIntent = Intent(appCtx, TimerNotificationService::class.java).apply {
          action = ACTION_STOP
        }
        appCtx.stopService(stopIntent)
      } catch (_: Exception) {
      }
    }
    try {
      NotificationManagerCompat.from(appCtx).cancel(NOTIFICATION_ID)
    } catch (_: Exception) {
    }
  }

  fun handleActionAddTime(
    context: Context,
    kindName: String?,
    targetId: String?,
    addSecondsExtra: Int
  ) {
    val appCtx = context.applicationContext
    val existing = currentSnapshot
    val kind = parseKind(kindName) ?: existing?.kind ?: ActiveNotificationKind.TIMER
    val resolvedId = targetId?.takeIf { it.isNotBlank() } ?: existing?.targetId ?: return
    val addSeconds = (if (addSecondsExtra > 0) addSecondsExtra else existing?.quickAddSeconds ?: 300)
      .coerceAtLeast(1)

    val updatedSnapshot = delegateRef?.get()?.onNotificationAddTime(kind, resolvedId, addSeconds.toLong())
      ?: fallbackAddTime(appCtx, kind, resolvedId, addSeconds)
      ?: return

    currentSnapshot = updatedSnapshot.copy(updatedAtElapsedRealtime = SystemClock.elapsedRealtime())
    isNotificationShowing = true
    createNotificationChannel(appCtx)

    val serviceIntent = Intent(appCtx, TimerNotificationService::class.java).apply {
      action = ACTION_START_OR_UPDATE
    }
    try {
      appCtx.startService(serviceIntent)
    } catch (_: Exception) {
      postNotificationDirectly(appCtx, currentSnapshot!!)
    }
  }

  fun handleActionPause(
    context: Context,
    kindName: String?,
    targetId: String?
  ) {
    val appCtx = context.applicationContext
    val existing = currentSnapshot
    val kind = parseKind(kindName) ?: existing?.kind ?: ActiveNotificationKind.TIMER
    val resolvedId = targetId?.takeIf { it.isNotBlank() } ?: existing?.targetId ?: return

    val updatedSnapshot = delegateRef?.get()?.onNotificationPause(kind, resolvedId)
      ?: fallbackPause(appCtx, kind, resolvedId)
      ?: return

    currentSnapshot = updatedSnapshot.copy(
      isRunning = false,
      updatedAtElapsedRealtime = SystemClock.elapsedRealtime()
    )
    isNotificationShowing = true
    createNotificationChannel(appCtx)

    val serviceIntent = Intent(appCtx, TimerNotificationService::class.java).apply {
      action = ACTION_START_OR_UPDATE
    }
    try {
      appCtx.startService(serviceIntent)
    } catch (_: Exception) {
      postNotificationDirectly(appCtx, currentSnapshot!!)
    }
  }

  fun handleActionReset(
    context: Context,
    kindName: String?,
    targetId: String?
  ) {
    val appCtx = context.applicationContext
    val existing = currentSnapshot
    val kind = parseKind(kindName) ?: existing?.kind ?: ActiveNotificationKind.TIMER
    val resolvedId = targetId?.takeIf { it.isNotBlank() } ?: existing?.targetId

    val delegate = delegateRef?.get()
    if (delegate != null && resolvedId != null) {
      delegate.onNotificationReset(kind, resolvedId)
    } else if (resolvedId != null) {
      fallbackReset(appCtx, kind, resolvedId)
    }

    dismissNotification(appCtx)
  }

  fun postNotificationDirectly(context: Context, snapshot: TimerNotificationSnapshot) {
    if (!hasNotificationPermission(context)) return
    try {
      val notification = buildNotification(context, snapshot)
      NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    } catch (_: SecurityException) {
    }
  }

  fun buildNotification(context: Context, snapshot: TimerNotificationSnapshot): Notification {
    val appCtx = context.applicationContext
    createNotificationChannel(appCtx)

    val remainingMillis = snapshot.currentRemainingMillis()
    val formattedRemaining = TimeFormatter.formatTimer(remainingMillis)
    val addLabel = formatCompactAddLabel(snapshot.quickAddSeconds)

    val statusText = when {
      snapshot.isFinished -> appCtx.getString(R.string.notif_status_finished)
      snapshot.isRunning -> appCtx.getString(R.string.notif_status_running)
      else -> appCtx.getString(R.string.notif_status_paused)
    }
    val subtitleText = if (snapshot.title.isNotBlank()) {
      "${snapshot.title} • $statusText"
    } else {
      statusText
    }

    val openTab = if (snapshot.kind == ActiveNotificationKind.INTERVAL) "INTERVAL" else "TIMER"
    val contentIntent = PendingIntent.getActivity(
      appCtx,
      REQ_CONTENT,
      Intent(appCtx, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(EXTRA_OPEN_TAB, openTab)
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val addTimeIntent = PendingIntent.getBroadcast(
      appCtx,
      REQ_ADD_TIME,
      Intent(appCtx, TimerNotificationReceiver::class.java).apply {
        action = ACTION_ADD_TIME
        putExtra(EXTRA_KIND, snapshot.kind.name)
        putExtra(EXTRA_TARGET_ID, snapshot.targetId)
        putExtra(EXTRA_ADD_SECONDS, snapshot.quickAddSeconds)
      },
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    val showPauseButton = snapshot.isRunning && !snapshot.isFinished
    val pauseOrResetIntent = if (showPauseButton) {
      PendingIntent.getBroadcast(
        appCtx,
        REQ_PAUSE,
        Intent(appCtx, TimerNotificationReceiver::class.java).apply {
          action = ACTION_PAUSE
          putExtra(EXTRA_KIND, snapshot.kind.name)
          putExtra(EXTRA_TARGET_ID, snapshot.targetId)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      )
    } else {
      PendingIntent.getBroadcast(
        appCtx,
        REQ_RESET,
        Intent(appCtx, TimerNotificationReceiver::class.java).apply {
          action = ACTION_RESET
          putExtra(EXTRA_KIND, snapshot.kind.name)
          putExtra(EXTRA_TARGET_ID, snapshot.targetId)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
      )
    }

    val customViews = RemoteViews(appCtx.packageName, R.layout.notification_timer).apply {
      if (snapshot.isRunning && !snapshot.isFinished) {
        val chronometerBase = SystemClock.elapsedRealtime() + remainingMillis + 500L
        setViewVisibility(R.id.notif_timer_chronometer, View.VISIBLE)
        setViewVisibility(R.id.notif_timer_static_time, View.GONE)
        setChronometer(R.id.notif_timer_chronometer, chronometerBase, null, true)
        setChronometerCountDown(R.id.notif_timer_chronometer, true)
      } else {
        setChronometer(R.id.notif_timer_chronometer, SystemClock.elapsedRealtime(), null, false)
        setViewVisibility(R.id.notif_timer_chronometer, View.GONE)
        setViewVisibility(R.id.notif_timer_static_time, View.VISIBLE)
        setTextViewText(R.id.notif_timer_static_time, formattedRemaining)
      }

      setTextViewText(R.id.notif_timer_subtitle, subtitleText)

      // Small add-time button
      setTextViewText(R.id.notif_btn_add_time, addLabel)
      setOnClickPendingIntent(R.id.notif_btn_add_time, addTimeIntent)

      // Small Pause button while running; switches to Reset after pause or finish
      if (showPauseButton) {
        setTextViewText(R.id.notif_btn_pause_reset, appCtx.getString(R.string.notif_action_pause))
        setInt(R.id.notif_btn_pause_reset, "setBackgroundResource", R.drawable.bg_notif_btn_pause)
        setTextColor(
          R.id.notif_btn_pause_reset,
          ContextCompat.getColor(appCtx, R.color.notif_pause_fg)
        )
      } else {
        setTextViewText(R.id.notif_btn_pause_reset, appCtx.getString(R.string.notif_action_reset))
        setInt(R.id.notif_btn_pause_reset, "setBackgroundResource", R.drawable.bg_notif_btn_reset)
        setTextColor(
          R.id.notif_btn_pause_reset,
          ContextCompat.getColor(appCtx, R.color.notif_reset_fg)
        )
      }
      setOnClickPendingIntent(R.id.notif_btn_pause_reset, pauseOrResetIntent)
    }

    val builder = NotificationCompat.Builder(appCtx, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_timer)
      .setContentTitle(if (snapshot.isRunning && !snapshot.isFinished) snapshot.title else "$formattedRemaining • $statusText")
      .setContentText(subtitleText)
      .setContentIntent(contentIntent)
      .setCustomContentView(customViews)
      .setCustomBigContentView(customViews)
      .setStyle(NotificationCompat.DecoratedCustomViewStyle())
      .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
      .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setOngoing(snapshot.isRunning && !snapshot.isFinished)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setAutoCancel(false)

    if (snapshot.isRunning && !snapshot.isFinished) {
      builder
        .setUsesChronometer(true)
        .setChronometerCountDown(true)
        .setShowWhen(true)
        .setWhen(System.currentTimeMillis() + remainingMillis + 500L)
    } else {
      builder
        .setUsesChronometer(false)
        .setShowWhen(false)
    }

    return builder.build()
  }

  private fun parseKind(raw: String?): ActiveNotificationKind? {
    return try {
      raw?.let { ActiveNotificationKind.valueOf(it) }
    } catch (_: Exception) {
      null
    }
  }

  private fun fallbackAddTime(
    context: Context,
    kind: ActiveNotificationKind,
    targetId: String,
    addSeconds: Int
  ): TimerNotificationSnapshot? {
    val existing = currentSnapshot ?: return null
    val repo = PresetRepository(context)
    val saved = repo.loadSessionState()
    val addMillis = addSeconds * 1000L
    val nowEpoch = System.currentTimeMillis()
    val elapsedSinceSave = if (saved != null && saved.savedAtEpochMillis > 0L) {
      (nowEpoch - saved.savedAtEpochMillis).coerceAtLeast(0L)
    } else {
      0L
    }

    if (kind == ActiveNotificationKind.TIMER && saved != null) {
      val updatedTimers = saved.timers.map { timer ->
        if (timer.id == targetId) {
          val liveRem = if (timer.isRunning) {
            (timer.remainingMillis - elapsedSinceSave).coerceAtLeast(0L)
          } else {
            timer.remainingMillis.coerceAtLeast(0L)
          }
          val newRem = liveRem + addMillis
          val newInit = maxOf(timer.initialDurationMillis, newRem)
          timer.copy(remainingMillis = newRem, initialDurationMillis = newInit, isFinished = false)
        } else {
          timer
        }
      }
      val target = updatedTimers.find { it.id == targetId }
      repo.saveSessionState(
        saved.copy(
          savedAtEpochMillis = nowEpoch,
          timers = updatedTimers,
          ringingTimerId = if (saved.ringingTimerId == targetId) null else saved.ringingTimerId
        ),
        commitSync = true
      )
      if (target != null) {
        return existing.copy(
          initialDurationMillis = target.initialDurationMillis,
          remainingMillis = target.remainingMillis,
          isRunning = target.isRunning,
          isFinished = false,
          quickAddSeconds = addSeconds
        )
      }
    }

    if (kind == ActiveNotificationKind.INTERVAL && saved != null) {
      val liveRem = if (saved.intervalIsRunning) {
        (saved.intervalPhaseRemainingMillis - elapsedSinceSave).coerceAtLeast(0L)
      } else {
        saved.intervalPhaseRemainingMillis.coerceAtLeast(0L)
      }
      val newRem = liveRem + addMillis
      val newTotal = maxOf(saved.intervalPhaseTotalMillis, newRem)
      val newSec = ((newRem + 999L) / 1000L).toInt().coerceAtLeast(1)
      repo.saveSessionState(
        saved.copy(
          savedAtEpochMillis = nowEpoch,
          intervalPhaseRemainingMillis = newRem,
          intervalPhaseRemainingSeconds = newSec,
          intervalPhaseTotalMillis = newTotal,
          intervalProgressInPhase = if (newTotal > 0L) (newRem.toFloat() / newTotal.toFloat()).coerceIn(0f, 1f) else 1f,
          intervalIsCompletionRinging = false
        ),
        commitSync = true
      )
      return existing.copy(
        initialDurationMillis = newTotal,
        remainingMillis = newRem,
        isFinished = false,
        quickAddSeconds = addSeconds
      )
    }

    val newRem = existing.currentRemainingMillis() + addMillis
    return existing.copy(
      initialDurationMillis = maxOf(existing.initialDurationMillis, newRem),
      remainingMillis = newRem,
      isFinished = false,
      quickAddSeconds = addSeconds
    )
  }

  private fun fallbackPause(
    context: Context,
    kind: ActiveNotificationKind,
    targetId: String
  ): TimerNotificationSnapshot? {
    val existing = currentSnapshot ?: return null
    val liveRem = existing.currentRemainingMillis()
    val repo = PresetRepository(context)
    val saved = repo.loadSessionState()
    val nowEpoch = System.currentTimeMillis()

    if (saved != null) {
      if (kind == ActiveNotificationKind.TIMER) {
        val updatedTimers = saved.timers.map { timer ->
          if (timer.id == targetId) {
            timer.copy(isRunning = false, remainingMillis = liveRem)
          } else {
            timer
          }
        }
        repo.saveSessionState(
          saved.copy(savedAtEpochMillis = nowEpoch, timers = updatedTimers),
          commitSync = true
        )
      } else {
        val newSec = ((liveRem + 999L) / 1000L).toInt().coerceAtLeast(0)
        val total = saved.intervalPhaseTotalMillis.coerceAtLeast(1L)
        repo.saveSessionState(
          saved.copy(
            savedAtEpochMillis = nowEpoch,
            intervalIsRunning = false,
            intervalPhaseRemainingMillis = liveRem,
            intervalPhaseRemainingSeconds = newSec,
            intervalProgressInPhase = (liveRem.toFloat() / total.toFloat()).coerceIn(0f, 1f)
          ),
          commitSync = true
        )
      }
    }

    return existing.copy(
      remainingMillis = liveRem,
      isRunning = false
    )
  }

  private fun fallbackReset(
    context: Context,
    kind: ActiveNotificationKind,
    targetId: String
  ) {
    val repo = PresetRepository(context)
    val saved = repo.loadSessionState() ?: return
    val nowEpoch = System.currentTimeMillis()

    if (kind == ActiveNotificationKind.TIMER) {
      val updatedTimers = saved.timers.map { timer ->
        if (timer.id == targetId) {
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
      repo.saveSessionState(
        saved.copy(
          savedAtEpochMillis = nowEpoch,
          timers = updatedTimers,
          ringingTimerId = if (saved.ringingTimerId == targetId) null else saved.ringingTimerId
        ),
        commitSync = true
      )
    } else {
      val config = saved.intervalConfig
      val initialSec = if (config != null) {
        if (config.isMultiStep) config.steps.firstOrNull()?.durationSeconds ?: 0
        else if (config.warmupSec > 0) config.warmupSec else config.workSec
      } else {
        0
      }
      val initialMillis = initialSec * 1000L
      repo.saveSessionState(
        saved.copy(
          savedAtEpochMillis = nowEpoch,
          intervalPhase = IntervalPhase.READY.name,
          intervalPhaseRemainingSeconds = initialSec,
          intervalPhaseRemainingMillis = initialMillis,
          intervalPhaseTotalMillis = initialMillis,
          intervalCurrentSet = 1,
          intervalCurrentStepIndex = 0,
          intervalIsRunning = false,
          intervalHasStarted = false,
          intervalProgressInPhase = 1f,
          intervalIsCompletionRinging = false
        ),
        commitSync = true
      )
    }
  }
}
