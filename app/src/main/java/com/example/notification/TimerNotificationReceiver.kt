package com.example.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TimerNotificationReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val kindName = intent.getStringExtra(TimerNotificationController.EXTRA_KIND)
    val targetId = intent.getStringExtra(TimerNotificationController.EXTRA_TARGET_ID)

    when (intent.action) {
      TimerNotificationController.ACTION_ADD_TIME -> {
        val addSeconds = intent.getIntExtra(TimerNotificationController.EXTRA_ADD_SECONDS, 0)
        TimerNotificationController.handleActionAddTime(context, kindName, targetId, addSeconds)
      }
      TimerNotificationController.ACTION_PAUSE -> {
        TimerNotificationController.handleActionPause(context, kindName, targetId)
      }
      TimerNotificationController.ACTION_RESET -> {
        TimerNotificationController.handleActionReset(context, kindName, targetId)
      }
    }
  }
}
