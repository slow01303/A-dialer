package com.example.data.backup

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.contacts.ContactsPaginationRepository
import com.example.data.local.ADailerDatabase
import com.example.data.local.DialerPreferencesRepository
import com.example.data.system.DialerSystemRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

class GoogleDriveBackupWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  companion object {
    const val KEY_FORCE_IMMEDIATE = "force_immediate"
    const val ACTION_OPEN_BACKUP_RESTORE = "com.example.action.OPEN_BACKUP_RESTORE"
    private const val CHANNEL_ID_DRIVE_BACKUP = "adailer_drive_backup"
    private const val NOTIFICATION_ID_DRIVE_AUTH = 4091
    private val MIN_WEEKLY_INTERVAL_MS = TimeUnit.DAYS.toMillis(6)
    private const val MAX_RETRY_ATTEMPTS = 3
  }

  override suspend fun doWork(): Result {
    val appCtx = applicationContext
    val prefsRepo = DialerPreferencesRepository(appCtx)
    val prefs = prefsRepo.preferencesFlow.first()
    if (!prefs.gdriveAutoBackupEnabled) {
      return Result.success()
    }

    val forced = inputData.getBoolean(KEY_FORCE_IMMEDIATE, false)
    val now = System.currentTimeMillis()
    if (
      !forced &&
        prefs.gdriveLastBackupMillis > 0L &&
        now - prefs.gdriveLastBackupMillis < MIN_WEEKLY_INTERVAL_MS
    ) {
      return Result.success()
    }

    val oauthClient = GoogleDriveOAuthClient(appCtx)
    val authOutcome =
      oauthClient.requestAuthorization(prefs.gdriveAccountEmail.ifBlank { null })

    val accessToken =
      when (authOutcome) {
        is DriveAuthOutcome.Authorized -> authOutcome.accessToken
        is DriveAuthOutcome.NeedsConsent -> {
          prefsRepo.setGoogleDriveBackupStatus(
            "Sign-in needed — open Backup & Restore to reconnect Google Drive"
          )
          postAuthRequiredNotification(appCtx)
          return Result.failure()
        }
        is DriveAuthOutcome.Error -> {
          prefsRepo.setGoogleDriveBackupStatus("Auto-backup paused: ${authOutcome.message}")
          return if (authOutcome.isTransient && runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
          } else {
            Result.failure()
          }
        }
      }

    val dao = ADailerDatabase.getInstance(appCtx).dialerDao()
    val systemRepo = DialerSystemRepository(appCtx)
    val contactsRepo = ContactsPaginationRepository(appCtx)
    val backupRepo = BackupRestoreRepository(appCtx, dao, prefsRepo, systemRepo)
    val driveRepo =
      GoogleDriveBackupRepository(
        backupRepo = backupRepo,
        contactsRepo = contactsRepo,
        dao = dao,
        prefsRepo = prefsRepo,
      )

    val backupResult =
      driveRepo.performBackup(
        accessToken = accessToken,
        accountEmailHint = prefs.gdriveAccountEmail.ifBlank { null },
        triggerLabel = "Weekly Auto",
      )

    return backupResult.fold(
      onSuccess = { Result.success() },
      onFailure = { error ->
        when (error) {
          is DriveUnauthorizedException -> {
            prefsRepo.setGoogleDriveBackupStatus(
              "Google Drive permission expired — open Backup & Restore to reconnect"
            )
            postAuthRequiredNotification(appCtx)
            Result.failure()
          }
          is DriveTransientException -> {
            prefsRepo.setGoogleDriveBackupStatus(
              "Weekly backup will retry automatically (${error.message ?: "temporary error"})"
            )
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
          }
          else -> {
            prefsRepo.setGoogleDriveBackupStatus(
              "Weekly backup failed: ${error.message ?: "unknown error"}"
            )
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) Result.retry() else Result.failure()
          }
        }
      },
    )
  }

  private fun postAuthRequiredNotification(context: Context) {
    if (
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
    ) {
      return
    }
    val nm =
      context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
          CHANNEL_ID_DRIVE_BACKUP,
          context.getString(R.string.channel_drive_backup_name),
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
          description = context.getString(R.string.channel_drive_backup_desc)
        }
      nm.createNotificationChannel(channel)
    }

    val openIntent =
      Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_BACKUP_RESTORE
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      }
    val pendingFlags =
      PendingIntent.FLAG_UPDATE_CURRENT or
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
    val pi = PendingIntent.getActivity(context, NOTIFICATION_ID_DRIVE_AUTH, openIntent, pendingFlags)

    val notification =
      NotificationCompat.Builder(context, CHANNEL_ID_DRIVE_BACKUP)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle("Weekly Google Drive backup needs sign-in")
        .setContentText("Tap to reconnect Google Drive in Backup & Restore.")
        .setAutoCancel(true)
        .setContentIntent(pi)
        .build()

    nm.notify(NOTIFICATION_ID_DRIVE_AUTH, notification)
  }
}

class GoogleDriveBackupScheduler(private val context: Context) {
  companion object {
    const val UNIQUE_WEEKLY_WORK_NAME = "adailer_weekly_gdrive_backup"
    const val UNIQUE_IMMEDIATE_WORK_NAME = "adailer_immediate_gdrive_backup"
    const val WEEKLY_INTERVAL_DAYS = 7L
    const val FLEX_WINDOW_HOURS = 6L
    val WEEKLY_INTERVAL_MILLIS = TimeUnit.DAYS.toMillis(WEEKLY_INTERVAL_DAYS)
  }

  fun scheduleWeeklyBackup(wifiOnly: Boolean, updateExisting: Boolean = true) {
    val constraints = buildConstraints(wifiOnly)
    val request =
      PeriodicWorkRequestBuilder<GoogleDriveBackupWorker>(
          WEEKLY_INTERVAL_DAYS,
          TimeUnit.DAYS,
          FLEX_WINDOW_HOURS,
          TimeUnit.HOURS,
        )
        .setConstraints(constraints)
        .addTag(UNIQUE_WEEKLY_WORK_NAME)
        .build()

    val policy =
      if (updateExisting) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP

    WorkManager.getInstance(context)
      .enqueueUniquePeriodicWork(UNIQUE_WEEKLY_WORK_NAME, policy, request)
  }

  fun ensureWeeklyBackupScheduled(wifiOnly: Boolean) {
    scheduleWeeklyBackup(wifiOnly = wifiOnly, updateExisting = false)
  }

  fun cancelWeeklyBackup() {
    WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WEEKLY_WORK_NAME)
  }

  fun enqueueImmediateBackup(wifiOnly: Boolean) {
    val input = Data.Builder().putBoolean(GoogleDriveBackupWorker.KEY_FORCE_IMMEDIATE, true).build()
    val request =
      OneTimeWorkRequestBuilder<GoogleDriveBackupWorker>()
        .setConstraints(buildConstraints(wifiOnly))
        .setInputData(input)
        .addTag(UNIQUE_IMMEDIATE_WORK_NAME)
        .build()

    WorkManager.getInstance(context)
      .enqueueUniqueWork(UNIQUE_IMMEDIATE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
  }

  fun getScheduledWorkStates(): List<WorkInfo> =
    runCatching {
      WorkManager.getInstance(context)
        .getWorkInfosForUniqueWork(UNIQUE_WEEKLY_WORK_NAME)
        .get()
    }.getOrDefault(emptyList())

  private fun buildConstraints(wifiOnly: Boolean): Constraints =
    Constraints.Builder()
      .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
      .setRequiresBatteryNotLow(true)
      .build()
}
