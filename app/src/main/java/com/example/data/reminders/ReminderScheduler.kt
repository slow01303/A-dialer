package com.example.data.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.ADailerDatabase
import com.example.data.local.CallBackReminderEntity
import com.example.data.local.DialerDao
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.ReminderPriority
import com.example.domain.model.ReminderStatus
import com.example.util.PhoneNumberUtilsEx
import com.example.widgets.WidgetUpdater
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ReminderScheduler(
  private val context: Context,
  private val dao: DialerDao,
) {
  companion object {
    const val CHANNEL_REMINDERS = "a_dailer_reminders_v1"
    const val ACTION_SNOOZE = "com.example.action.REMINDER_SNOOZE"
    const val ACTION_DONE = "com.example.action.REMINDER_DONE"
    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_NUMBER = "extra_number"
    const val EXTRA_NAME = "extra_name"
    const val EXTRA_NOTE = "extra_note"

    private fun workName(id: Long) = "adailer_reminder_$id"

    fun ensureNotificationChannel(context: Context) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channel =
          NotificationChannel(
              CHANNEL_REMINDERS,
              context.getString(R.string.channel_reminders_name),
              NotificationManager.IMPORTANCE_HIGH,
            )
            .apply {
              description = context.getString(R.string.channel_reminders_desc)
              enableVibration(true)
            }
        nm.createNotificationChannel(channel)
      }
    }

    fun showReminderNotification(
      context: Context,
      reminderId: Long,
      contactName: String,
      phoneNumber: String,
      note: String,
    ) {
      if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
      ) {
        return
      }
      ensureNotificationChannel(context)

      val title = contactName.ifBlank { PhoneNumberUtilsEx.formatDisplayNumber(phoneNumber) }
      val content =
        buildString {
          append("Call back ")
          append(PhoneNumberUtilsEx.formatDisplayNumber(phoneNumber))
          if (note.isNotBlank()) {
            append(" • ")
            append(note)
          }
        }

      val openAppIntent =
        Intent(context, MainActivity::class.java).apply {
          action = DialerSystemRepository.ACTION_OPEN_REMINDERS
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
      val openPending =
        PendingIntent.getActivity(
          context,
          (reminderId.toInt() * 10) + 1,
          openAppIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      val callIntent =
        Intent(context, MainActivity::class.java).apply {
          action = DialerSystemRepository.ACTION_EXTERNAL_PLACE_CALL
          putExtra(DialerSystemRepository.EXTRA_CALL_NUMBER, phoneNumber)
          putExtra(DialerSystemRepository.EXTRA_CALL_NAME, title)
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
      val callPending =
        PendingIntent.getActivity(
          context,
          (reminderId.toInt() * 10) + 2,
          callIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      val snoozeIntent =
        Intent(context, ReminderActionReceiver::class.java).apply {
          action = ACTION_SNOOZE
          putExtra(EXTRA_REMINDER_ID, reminderId)
        }
      val snoozePending =
        PendingIntent.getBroadcast(
          context,
          (reminderId.toInt() * 10) + 3,
          snoozeIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      val doneIntent =
        Intent(context, ReminderActionReceiver::class.java).apply {
          action = ACTION_DONE
          putExtra(EXTRA_REMINDER_ID, reminderId)
        }
      val donePending =
        PendingIntent.getBroadcast(
          context,
          (reminderId.toInt() * 10) + 4,
          doneIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      val notif =
        NotificationCompat.Builder(context, CHANNEL_REMINDERS)
          .setSmallIcon(R.drawable.ic_call_notification)
          .setContentTitle("Call Back: $title")
          .setContentText(content)
          .setStyle(NotificationCompat.BigTextStyle().bigText(content))
          .setContentIntent(openPending)
          .setAutoCancel(true)
          .setPriority(NotificationCompat.PRIORITY_HIGH)
          .addAction(0, "Call Now", callPending)
          .addAction(0, "Snooze 15m", snoozePending)
          .addAction(0, "Mark Done", donePending)
          .build()

      try {
        NotificationManagerCompat.from(context).notify(reminderId.toInt() + 8000, notif)
      } catch (_: Throwable) {}
    }

    fun cancelNotification(context: Context, reminderId: Long) {
      try {
        NotificationManagerCompat.from(context).cancel(reminderId.toInt() + 8000)
      } catch (_: Throwable) {}
    }
  }

  suspend fun createOrUpdateReminder(
    existingId: Long = 0L,
    contactName: String,
    phoneNumber: String,
    scheduledAtMillis: Long,
    note: String,
    priority: ReminderPriority,
  ): Long {
    val normalized = PhoneNumberUtilsEx.normalize(phoneNumber)
    val entity =
      CallBackReminderEntity(
        id = existingId,
        contactName = contactName.trim().ifBlank { PhoneNumberUtilsEx.formatDisplayNumber(phoneNumber) },
        phoneNumber = phoneNumber.trim(),
        normalizedNumber = normalized,
        scheduledAtMillis = scheduledAtMillis,
        note = note.trim(),
        priority = priority.name,
        status = ReminderStatus.UPCOMING.name,
        completedAtMillis = null,
      )
    val id = dao.upsertReminder(entity)
    scheduleWork(id, entity)
    return id
  }

  suspend fun snoozeReminder(reminderId: Long, delayMinutes: Int = 15): CallBackReminderEntity? {
    val existing = dao.getReminderById(reminderId) ?: return null
    val nextTime = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(delayMinutes.toLong())
    val updated =
      existing.copy(
        scheduledAtMillis = nextTime,
        status = ReminderStatus.SNOOZED.name,
        completedAtMillis = null,
      )
    dao.upsertReminder(updated)
    cancelNotification(context, reminderId)
    scheduleWork(reminderId, updated)
    return updated
  }

  suspend fun markCompleted(reminderId: Long) {
    val existing = dao.getReminderById(reminderId) ?: return
    dao.upsertReminder(
      existing.copy(
        status = ReminderStatus.COMPLETED.name,
        completedAtMillis = System.currentTimeMillis(),
      )
    )
    cancelWork(reminderId)
    cancelNotification(context, reminderId)
  }

  suspend fun deleteReminder(reminderId: Long) {
    dao.deleteReminder(reminderId)
    cancelWork(reminderId)
    cancelNotification(context, reminderId)
  }

  suspend fun rescheduleAllActive() {
    val active = dao.getActiveRemindersList()
    active.forEach { reminder ->
      scheduleWork(reminder.id, reminder)
    }
  }

  private fun scheduleWork(id: Long, entity: CallBackReminderEntity) {
    val delayMs = (entity.scheduledAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
    val data =
      Data.Builder()
        .putLong(EXTRA_REMINDER_ID, id)
        .putString(EXTRA_NAME, entity.contactName)
        .putString(EXTRA_NUMBER, entity.phoneNumber)
        .putString(EXTRA_NOTE, entity.note)
        .build()

    val request =
      OneTimeWorkRequestBuilder<ReminderWorker>()
        .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        .setInputData(data)
        .build()

    runCatching {
      WorkManager.getInstance(context)
        .enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, request)
    }
  }

  private fun cancelWork(id: Long) {
    runCatching { WorkManager.getInstance(context).cancelUniqueWork(workName(id)) }
  }
}

class ReminderWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
  override suspend fun doWork(): Result {
    val id = inputData.getLong(ReminderScheduler.EXTRA_REMINDER_ID, -1L)
    if (id <= 0L) return Result.success()
    val dao = ADailerDatabase.getInstance(applicationContext).dialerDao()
    val reminder = dao.getReminderById(id) ?: return Result.success()
    if (reminder.status == ReminderStatus.COMPLETED.name) return Result.success()

    ReminderScheduler.showReminderNotification(
      context = applicationContext,
      reminderId = reminder.id,
      contactName = reminder.contactName,
      phoneNumber = reminder.phoneNumber,
      note = reminder.note,
    )
    return Result.success()
  }
}

class ReminderActionReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val reminderId = intent?.getLongExtra(ReminderScheduler.EXTRA_REMINDER_ID, -1L) ?: -1L
    if (reminderId <= 0L) return
    val pendingResult = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val dao = ADailerDatabase.getInstance(context.applicationContext).dialerDao()
        val scheduler = ReminderScheduler(context.applicationContext, dao)
        when (intent?.action) {
          ReminderScheduler.ACTION_SNOOZE -> scheduler.snoozeReminder(reminderId, 15)
          ReminderScheduler.ACTION_DONE -> scheduler.markCompleted(reminderId)
        }
      } finally {
        pendingResult.finish()
      }
    }
  }
}

class ReminderAndWidgetBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    if (
      action == Intent.ACTION_BOOT_COMPLETED ||
        action == Intent.ACTION_MY_PACKAGE_REPLACED ||
        action == Intent.ACTION_TIMEZONE_CHANGED
    ) {
      val pendingResult = goAsync()
      CoroutineScope(Dispatchers.IO).launch {
        try {
          val appCtx = context.applicationContext
          val dao = ADailerDatabase.getInstance(appCtx).dialerDao()
          ReminderScheduler(appCtx, dao).rescheduleAllActive()
          val prefs =
            com.example.data.local.DialerPreferencesRepository(appCtx).preferencesFlow.first()
          if (prefs.gdriveAutoBackupEnabled) {
            com.example.data.backup.GoogleDriveBackupScheduler(appCtx)
              .ensureWeeklyBackupScheduled(wifiOnly = prefs.gdriveWifiOnly)
          }
          WidgetUpdater.refreshAllWidgets(appCtx)
        } finally {
          pendingResult.finish()
        }
      }
    }
  }
}
