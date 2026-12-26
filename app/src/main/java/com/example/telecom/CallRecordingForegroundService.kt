package com.example.telecom

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ui.incall.InCallActivity

class CallRecordingForegroundService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP_RECORDING -> {
        CallRecorderManager.stopRecordingAsync(applicationContext)
        stopSelfSafely()
        return START_NOT_STICKY
      }
      ACTION_STOP_SERVICE -> {
        stopSelfSafely()
        return START_NOT_STICKY
      }
      else -> {
        val hasMic =
          ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
          stopSelfSafely()
          return START_NOT_STICKY
        }
        val callerLabel = intent?.getStringExtra(EXTRA_CALLER_LABEL).orEmpty().ifBlank { "Active call" }
        ensureChannel()
        val notification = buildNotification(callerLabel)
        val started =
          try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
              startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
              )
            } else {
              startForeground(NOTIFICATION_ID, notification)
            }
            true
          } catch (_: Throwable) {
            false
          }
        if (!started) {
          stopSelf()
        }
        return START_NOT_STICKY
      }
    }
  }

  override fun onDestroy() {
    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    super.onDestroy()
  }

  private fun stopSelfSafely() {
    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    stopSelf()
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = getSystemService(NotificationManager::class.java) ?: return
      val existing = nm.getNotificationChannel(CHANNEL_ID)
      if (existing == null) {
        val channel =
          NotificationChannel(
              CHANNEL_ID,
              getString(R.string.channel_call_recording_name),
              NotificationManager.IMPORTANCE_LOW,
            )
            .apply {
              description = getString(R.string.channel_call_recording_desc)
              setShowBadge(false)
              setSound(null, null)
              enableVibration(false)
            }
        nm.createNotificationChannel(channel)
      }
    }
  }

  private fun buildNotification(callerLabel: String): Notification {
    val openCallIntent =
      Intent(this, InCallActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      }
    val openPending =
      PendingIntent.getActivity(
        this,
        401,
        openCallIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val stopIntent =
      Intent(this, CallRecordingForegroundService::class.java).apply {
        action = ACTION_STOP_RECORDING
      }
    val stopPending =
      PendingIntent.getService(
        this,
        402,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_call_notification)
      .setContentTitle("Recording call")
      .setContentText(callerLabel)
      .setContentIntent(openPending)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .addAction(0, getString(R.string.action_stop_recording), stopPending)
      .build()
  }

  companion object {
    private const val CHANNEL_ID = "a_dialer_call_recording_v1"
    private const val NOTIFICATION_ID = 4045
    private const val ACTION_START = "com.example.action.CALL_REC_FGS_START"
    private const val ACTION_STOP_RECORDING = "com.example.action.CALL_REC_FGS_STOP_REC"
    private const val ACTION_STOP_SERVICE = "com.example.action.CALL_REC_FGS_STOP_SVC"
    private const val EXTRA_CALLER_LABEL = "extra_caller_label"

    fun start(context: Context, callerLabel: String) {
      runCatching {
        val intent =
          Intent(context, CallRecordingForegroundService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_CALLER_LABEL, callerLabel)
          }
        ContextCompat.startForegroundService(context, intent)
      }
    }

    fun stop(context: Context) {
      runCatching {
        val intent = Intent(context, CallRecordingForegroundService::class.java)
        context.stopService(intent)
      }
    }
  }
}
