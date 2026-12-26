package com.example.telecom

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives [TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION] when A-Dailer holds
 * RoleManager.ROLE_DIALER so missed call notifications are posted by A-Dailer and open
 * A-Dailer's Recents (Missed) screen instead of the stock system phone app.
 */
class MissedCallNotificationReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    if (intent?.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
    val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, -1)
    val phoneNumber = intent.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER)
    val pendingResult: PendingResult? = goAsync()
    val appCtx = context.applicationContext ?: context
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
      try {
        CallNotificationManager.handleMissedCallsBroadcast(
          context = appCtx,
          countExtra = count,
          phoneExtra = phoneNumber,
        )
      } finally {
        pendingResult?.finish()
      }
    }
  }
}
