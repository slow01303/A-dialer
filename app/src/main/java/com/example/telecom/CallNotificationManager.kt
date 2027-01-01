package com.example.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.ADailerDatabase
import com.example.data.local.DialerPreferences
import com.example.data.local.DialerPreferencesRepository
import com.example.data.system.DialerSystemRepository
import com.example.security.SecurityCrypto
import com.example.ui.incall.InCallActivity
import com.example.util.PhoneNumberUtilsEx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class MissedCallAlertEntry(
  val displayName: String,
  val rawNumber: String,
  val timestampMillis: Long,
  val isPrivate: Boolean,
)

object CallNotificationManager {
  private const val LEGACY_CHANNEL_INCOMING = "a_dailer_incoming_calls_v2"
  private const val CHANNEL_INCOMING = "a_dailer_incoming_calls_v3"
  private const val CHANNEL_ONGOING = "a_dailer_ongoing_calls_v2"
  const val CHANNEL_MISSED_CALLS = "a_dailer_missed_calls_v1"
  private const val NOTIFICATION_ID = 4041
  const val MISSED_CALL_NOTIFICATION_ID = 4042

  const val ACTION_ANSWER = "com.example.action.ANSWER_CALL"
  const val ACTION_DECLINE = "com.example.action.DECLINE_CALL"
  const val ACTION_SILENCE = "com.example.action.SILENCE_CALL"
  const val ACTION_HANGUP = "com.example.action.HANGUP_CALL"
  const val ACTION_DISMISS_MISSED_CALLS = "com.example.action.DISMISS_MISSED_CALLS"

  fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val nm = context.getSystemService(NotificationManager::class.java) ?: return
      runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_INCOMING) }
      // Ringtone & continuous vibration are driven by IncomingCallAlertController so the
      // notification channel never emits competing audio or duplicate vibration bursts.
      val incoming =
        NotificationChannel(
            CHANNEL_INCOMING,
            context.getString(R.string.channel_incoming_calls_name),
            NotificationManager.IMPORTANCE_HIGH,
          )
          .apply {
            description = context.getString(R.string.channel_incoming_calls_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
          }
      val ongoing =
        NotificationChannel(
            CHANNEL_ONGOING,
            context.getString(R.string.channel_ongoing_calls_name),
            NotificationManager.IMPORTANCE_LOW,
          )
          .apply {
            description = context.getString(R.string.channel_ongoing_calls_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
          }
      val missedCalls =
        NotificationChannel(
            CHANNEL_MISSED_CALLS,
            context.getString(R.string.channel_missed_calls_name),
            NotificationManager.IMPORTANCE_DEFAULT,
          )
          .apply {
            description = context.getString(R.string.channel_missed_calls_desc)
            setShowBadge(true)
          }
      nm.createNotificationChannel(incoming)
      nm.createNotificationChannel(ongoing)
      nm.createNotificationChannel(missedCalls)
    }
  }

  fun showOrUpdateCallNotification(context: Context, callState: ActiveCallUiState) {
    if (!hasPostNotificationsPermission(context)) return
    ensureChannels(context)

    val fullScreenIntent =
      Intent(context, InCallActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      }
    val fullScreenPendingIntent =
      PendingIntent.getActivity(
        context,
        100,
        fullScreenIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val isIncoming = callState.state == CallLifecycleState.RINGING
    val channelId = if (isIncoming) CHANNEL_INCOMING else CHANNEL_ONGOING
    val callerLabel =
      if (callState.isPrivateCaller) "Private Contact"
      else callState.callerName.ifBlank { callState.callerNumber.ifBlank { "Unknown" } }
    val subLabel =
      when (callState.state) {
        CallLifecycleState.RINGING -> {
          val prefix = if (callState.isRingerSilenced) "Ringer silenced" else "Incoming call"
          if (!callState.isPrivateCaller && callState.callerNumber.isNotBlank()) {
            "$prefix • ${PhoneNumberUtilsEx.formatDisplayNumber(callState.callerNumber)}"
          } else {
            prefix
          }
        }
        CallLifecycleState.DIALING,
        CallLifecycleState.CONNECTING -> "Dialing..."
        CallLifecycleState.HOLDING -> "Call on hold"
        CallLifecycleState.ACTIVE ->
          if (CallRecorderManager.recordingState.value.isRecording) {
            "Ongoing call • Recording • Tap to return"
          } else {
            "Ongoing call • Tap to return"
          }
        else -> "Call active"
      }

    val declinePendingIntent = createActionPendingIntent(context, ACTION_DECLINE, 101)
    val answerPendingIntent = createActionPendingIntent(context, ACTION_ANSWER, 102)
    val hangupPendingIntent = createActionPendingIntent(context, ACTION_HANGUP, 103)
    val silencePendingIntent = createActionPendingIntent(context, ACTION_SILENCE, 104)

    val builder =
      NotificationCompat.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_call_notification)
        .setContentTitle(callerLabel)
        .setContentText(subLabel)
        .setContentIntent(fullScreenPendingIntent)
        .setCategory(NotificationCompat.CATEGORY_CALL)
        .setVisibility(
          if (callState.isPrivateCaller) NotificationCompat.VISIBILITY_PRIVATE
          else NotificationCompat.VISIBILITY_PUBLIC
        )
        .setOngoing(true)
        .setAutoCancel(false)
        .setOnlyAlertOnce(!isIncoming || callState.isRingerSilenced)
        .setPriority(
          if (isIncoming) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW
        )

    if (isIncoming) {
      val canFullScreen =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
          val nm = context.getSystemService(NotificationManager::class.java)
          nm?.canUseFullScreenIntent() == true
        } else {
          true
        }
      if (canFullScreen) {
        builder.setFullScreenIntent(fullScreenPendingIntent, true)
      }
      builder
        .addAction(0, context.getString(R.string.action_decline), declinePendingIntent)
        .addAction(0, context.getString(R.string.action_answer), answerPendingIntent)
      if (!callState.isRingerSilenced) {
        builder.addAction(0, context.getString(R.string.action_silence), silencePendingIntent)
      }
    } else {
      builder.addAction(0, context.getString(R.string.action_hang_up), hangupPendingIntent)
    }

    try {
      NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
    } catch (_: Throwable) {
      // Never crash InCallService if notification posting is restricted
    }
  }

  fun cancelCallNotification(context: Context) {
    try {
      NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    } catch (_: Throwable) {}
  }

  suspend fun handleMissedCallsBroadcast(
    context: Context,
    countExtra: Int,
    phoneExtra: String?,
  ) {
    if (countExtra == 0) {
      cancelMissedCallNotification(context)
      return
    }

    val unreadEntries = queryUnreadMissedCalls(context)
    val resolvedEntries =
      if (unreadEntries.isNotEmpty()) {
        unreadEntries
      } else {
        val raw = phoneExtra?.trim().orEmpty()
        listOf(resolveSingleMissedEntry(context, raw, null, System.currentTimeMillis()))
      }

    val displayCount = maxOf(countExtra, unreadEntries.size, 1)
    showMissedCallsNotification(context, displayCount, resolvedEntries)
  }

  fun showMissedCallsNotification(
    context: Context,
    missedCount: Int,
    entries: List<MissedCallAlertEntry>,
  ) {
    if (missedCount <= 0) {
      cancelMissedCallNotification(context)
      return
    }
    if (!hasPostNotificationsPermission(context)) return
    ensureChannels(context)

    val tapIntent =
      Intent(context, MainActivity::class.java).apply {
        action = DialerSystemRepository.ACTION_OPEN_MISSED_CALLS
        flags =
          Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
      }
    val contentPendingIntent =
      PendingIntent.getActivity(
        context,
        200,
        tapIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val deletePendingIntent = createActionPendingIntent(context, ACTION_DISMISS_MISSED_CALLS, 201)

    val latest = entries.firstOrNull()
    val hasAnyPrivate = entries.any { it.isPrivate }
    val title =
      if (missedCount == 1) {
        context.getString(R.string.missed_call_title_single)
      } else {
        context.getString(R.string.missed_call_title_multiple, missedCount)
      }

    val contentText =
      if (missedCount == 1 && latest != null) {
        val formatted =
          if (!latest.isPrivate && latest.rawNumber.isNotBlank()) {
            PhoneNumberUtilsEx.formatDisplayNumber(latest.rawNumber)
          } else {
            ""
          }
        if (formatted.isNotBlank() && latest.displayName != formatted && latest.displayName != latest.rawNumber) {
          "${latest.displayName} • $formatted"
        } else {
          latest.displayName
        }
      } else {
        val distinctNames = entries.map { it.displayName }.distinct()
        when {
          distinctNames.size >= 2 -> distinctNames.take(3).joinToString(", ")
          distinctNames.size == 1 && missedCount > 1 -> "${distinctNames.first()} ($missedCount)"
          else -> context.getString(R.string.missed_call_title_multiple, missedCount)
        }
      }

    val builder =
      NotificationCompat.Builder(context, CHANNEL_MISSED_CALLS)
        .setSmallIcon(R.drawable.ic_missed_call_notification)
        .setContentTitle(title)
        .setContentText(contentText)
        .setContentIntent(contentPendingIntent)
        .setDeleteIntent(deletePendingIntent)
        .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
        .setVisibility(
          if (hasAnyPrivate) NotificationCompat.VISIBILITY_PRIVATE
          else NotificationCompat.VISIBILITY_PUBLIC
        )
        .setAutoCancel(true)
        .setOnlyAlertOnce(false)
        .setNumber(missedCount)
        .setShowWhen(true)
        .setWhen(latest?.timestampMillis ?: System.currentTimeMillis())
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)

    if (missedCount > 1 && entries.isNotEmpty()) {
      val inbox = NotificationCompat.InboxStyle().setBigContentTitle(title)
      entries.take(5).forEach { entry ->
        val line =
          if (!entry.isPrivate && entry.rawNumber.isNotBlank()) {
            val formatted = PhoneNumberUtilsEx.formatDisplayNumber(entry.rawNumber)
            if (entry.displayName != formatted && entry.displayName != entry.rawNumber) {
              "${entry.displayName} ($formatted)"
            } else {
              entry.displayName
            }
          } else {
            entry.displayName
          }
        inbox.addLine(line)
      }
      builder.setStyle(inbox)
    }

    if (missedCount == 1 && latest != null && !latest.isPrivate && latest.rawNumber.isNotBlank()) {
      val callBackIntent =
        DialerSystemRepository(context).createMainActivityCallIntent(
          rawNumber = latest.rawNumber,
          displayName = latest.displayName,
          clearMissedNotification = true,
        )
      val callBackPendingIntent =
        PendingIntent.getActivity(
          context,
          202,
          callBackIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      builder.addAction(0, context.getString(R.string.action_call_back), callBackPendingIntent)

      val smsIntent =
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(latest.rawNumber)}")).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
      if (smsIntent.resolveActivity(context.packageManager) != null) {
        val smsPendingIntent =
          PendingIntent.getActivity(
            context,
            203,
            smsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
          )
        builder.addAction(0, context.getString(R.string.action_message), smsPendingIntent)
      }
    }

    try {
      NotificationManagerCompat.from(context).notify(MISSED_CALL_NOTIFICATION_ID, builder.build())
    } catch (_: Throwable) {}
  }

  fun cancelMissedCallNotification(context: Context) {
    try {
      NotificationManagerCompat.from(context).cancel(MISSED_CALL_NOTIFICATION_ID)
    } catch (_: Throwable) {}
  }

  @SuppressLint("MissingPermission")
  private suspend fun queryUnreadMissedCalls(context: Context): List<MissedCallAlertEntry> {
    if (
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) !=
        PackageManager.PERMISSION_GRANTED
    ) {
      return emptyList()
    }
    val results = mutableListOf<MissedCallAlertEntry>()
    try {
      context.contentResolver
        .query(
          CallLog.Calls.CONTENT_URI,
          arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.DATE,
          ),
          "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.NEW} = 1",
          arrayOf(CallLog.Calls.MISSED_TYPE.toString()),
          "${CallLog.Calls.DATE} DESC",
        )
        ?.use { cursor ->
          val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
          val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
          val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
          while (cursor.moveToNext() && results.size < 20) {
            val number = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
            val cachedName =
              if (nameIdx >= 0) cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() } else null
            val date = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()
            results.add(resolveSingleMissedEntry(context, number, cachedName, date))
          }
        }
    } catch (_: Throwable) {}
    return results
  }

  private suspend fun resolveSingleMissedEntry(
    context: Context,
    rawNumber: String,
    cachedName: String?,
    timestampMillis: Long,
  ): MissedCallAlertEntry {
    val isPrivate = isPrivateCallerNumber(context, rawNumber)
    if (isPrivate) {
      return MissedCallAlertEntry(
        displayName = "Private Contact",
        rawNumber = "",
        timestampMillis = timestampMillis,
        isPrivate = true,
      )
    }
    val lookedUpName = cachedName ?: lookupDisplayName(context, rawNumber)
    val displayName =
      lookedUpName?.takeIf { it.isNotBlank() }
        ?: if (rawNumber.isBlank()) "Private Number" else PhoneNumberUtilsEx.formatDisplayNumber(rawNumber)
    return MissedCallAlertEntry(
      displayName = displayName,
      rawNumber = rawNumber,
      timestampMillis = timestampMillis,
      isPrivate = false,
    )
  }

  private suspend fun isPrivateCallerNumber(context: Context, rawNumber: String): Boolean {
    val hash = SecurityCrypto.blindPhoneHash(rawNumber)
    if (hash.isBlank()) return false
    return try {
      val prefs =
        runCatching { DialerPreferencesRepository(context).preferencesFlow.first() }
          .getOrDefault(DialerPreferences())
      if (!prefs.hidePrivateCallsInRecents) return false
      ADailerDatabase.getInstance(context).dialerDao().isPrivatePhoneHash(hash)
    } catch (_: Throwable) {
      false
    }
  }

  private fun lookupDisplayName(context: Context, rawNumber: String): String? {
    if (rawNumber.isBlank()) return null
    if (
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
      return null
    }
    return try {
      val uri =
        Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(rawNumber))
      context.contentResolver
        .query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: Throwable) {
      null
    }
  }

  private fun hasPostNotificationsPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  private fun createActionPendingIntent(
    context: Context,
    action: String,
    requestCode: Int,
  ): PendingIntent {
    val intent =
      Intent(context, CallNotificationActionReceiver::class.java).apply { this.action = action }
    return PendingIntent.getBroadcast(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }
}

class CallNotificationActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    when (intent?.action) {
      CallNotificationManager.ACTION_ANSWER -> {
        CallManager.answerCall()
        try {
          val launchIntent =
            Intent(context, InCallActivity::class.java).apply {
              flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
          context.startActivity(launchIntent)
        } catch (_: Throwable) {}
      }
      CallNotificationManager.ACTION_DECLINE -> CallManager.rejectCall()
      CallNotificationManager.ACTION_SILENCE -> CallManager.silenceIncomingCall()
      CallNotificationManager.ACTION_HANGUP -> CallManager.disconnectCall()
      CallNotificationManager.ACTION_DISMISS_MISSED_CALLS -> {
        val pendingResult: PendingResult? = goAsync()
        val appCtx = context.applicationContext ?: context
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
          try {
            DialerSystemRepository(appCtx).clearMissedCallNotificationState()
          } finally {
            pendingResult?.finish()
          }
        }
      }
    }
  }
}
