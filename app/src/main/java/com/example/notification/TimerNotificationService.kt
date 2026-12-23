package com.example.notification

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class TimerNotificationService : Service() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var completionWatcherJob: Job? = null
  private var isInForeground = false

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      TimerNotificationController.ACTION_STOP -> {
        completionWatcherJob?.cancel()
        completionWatcherJob = null
        stopForegroundSafely(removeNotification = true)
        stopSelf()
        return START_NOT_STICKY
      }
      TimerNotificationController.ACTION_START_OR_UPDATE, null -> {
        val snapshot = TimerNotificationController.currentSnapshot
        if (snapshot == null || !TimerNotificationController.hasNotificationPermission(this)) {
          stopForegroundSafely(removeNotification = true)
          stopSelf()
          return START_NOT_STICKY
        }

        val notification = TimerNotificationController.buildNotification(this, snapshot)
        if (snapshot.isRunning && !snapshot.isFinished) {
          val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
          } else {
            0
          }
          try {
            ServiceCompat.startForeground(
              this,
              TimerNotificationController.NOTIFICATION_ID,
              notification,
              fgType
            )
            isInForeground = true
          } catch (_: Exception) {
            TimerNotificationController.postNotificationDirectly(this, snapshot)
          }
          scheduleCompletionWatcher(snapshot)
        } else {
          // Keep the notification visible after Pause/Finish with Reset button,
          // while releasing the active foreground lock so it can be dismissed if desired.
          completionWatcherJob?.cancel()
          completionWatcherJob = null
          if (isInForeground) {
            stopForegroundSafely(removeNotification = false)
          }
          TimerNotificationController.postNotificationDirectly(this, snapshot)
        }
      }
    }
    return START_NOT_STICKY
  }

  private fun scheduleCompletionWatcher(snapshot: TimerNotificationSnapshot) {
    completionWatcherJob?.cancel()
    val remaining = snapshot.currentRemainingMillis(SystemClock.elapsedRealtime())
    if (remaining <= 0L) return

    completionWatcherJob = serviceScope.launch {
      delay(remaining + 200L)
      val current = TimerNotificationController.currentSnapshot ?: return@launch
      if (current.targetId == snapshot.targetId &&
        current.kind == snapshot.kind &&
        current.isRunning &&
        !current.isFinished &&
        current.currentRemainingMillis() <= 0L
      ) {
        val finished = current.copy(
          remainingMillis = 0L,
          isRunning = false,
          isFinished = true,
          updatedAtElapsedRealtime = SystemClock.elapsedRealtime()
        )
        TimerNotificationController.updateIfShowing(this@TimerNotificationService, finished)
      }
    }
  }

  private fun stopForegroundSafely(removeNotification: Boolean) {
    try {
      val mode = if (removeNotification) {
        ServiceCompat.STOP_FOREGROUND_REMOVE
      } else {
        ServiceCompat.STOP_FOREGROUND_DETACH
      }
      ServiceCompat.stopForeground(this, mode)
    } catch (_: Exception) {
    }
    isInForeground = false
  }

  override fun onDestroy() {
    completionWatcherJob?.cancel()
    completionWatcherJob = null
    serviceScope.cancel()
    super.onDestroy()
  }
}
