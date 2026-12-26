package com.example.data.backup

import com.example.BuildConfig
import com.example.data.contacts.AccountScopeKey
import com.example.data.contacts.ContactsPaginationRepository
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.DialerDao
import com.example.data.local.DialerPreferencesRepository
import com.example.domain.model.BackupPreview
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.GoogleDriveBackupFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class GoogleDriveBackupRepository(
  private val backupRepo: BackupRestoreRepository,
  private val contactsRepo: ContactsPaginationRepository,
  private val dao: DialerDao,
  private val prefsRepo: DialerPreferencesRepository,
  private val driveApi: GoogleDriveApiClient = GoogleDriveApiClient(),
  private val nowMillisProvider: () -> Long = { System.currentTimeMillis() },
) {
  companion object {
    const val DEFAULT_RETENTION_COUNT = 5
  }

  suspend fun performBackup(
    accessToken: String,
    accountEmailHint: String? = null,
    triggerLabel: String = "Manual",
    keepSnapshots: Int = DEFAULT_RETENTION_COUNT,
  ): Result<GoogleDriveBackupFile> =
    withContext(Dispatchers.IO) {
      runCatching {
        val prefs = prefsRepo.preferencesFlow.first()
        val privateIds = dao.getPrivateContactsList().map { it.contactId }.toSet()
        val contactsToExport =
          if (prefs.gdriveIncludeContacts && contactsRepo.hasReadContactsPermission()) {
            contactsRepo.loadAllContactsForExport(
              accountScope =
                AccountScopeKey(
                  sourceFilter = ContactSourceFilter.ALL_CONTACTS,
                  selectedGoogleAccounts = emptySet(),
                  sortOrder = prefs.contactSortOrder,
                ),
              privateContactIds = privateIds,
            )
          } else {
            emptyList()
          }

        val zipBytes =
          backupRepo.buildZipBackupBytes(
            contacts = contactsToExport,
            includeVcf = prefs.gdriveIncludeContacts && contactsToExport.isNotEmpty(),
          )

        val now = nowMillisProvider()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(now))
        val fileName = "adailer_weekly_backup_$stamp.zip"

        val resolvedEmail =
          accountEmailHint?.trim()?.takeIf { it.isNotEmpty() }
            ?: runCatching { driveApi.fetchUserEmail(accessToken) }.getOrNull()
            ?: prefs.gdriveAccountEmail.takeIf { it.isNotBlank() }

        val uploaded =
          driveApi.uploadBackupZip(
            accessToken = accessToken,
            fileName = fileName,
            zipBytes = zipBytes,
          )

        driveApi.pruneOldBackups(accessToken = accessToken, keepLatestCount = keepSnapshots)

        val contactsNote =
          if (prefs.gdriveIncludeContacts) " + ${contactsToExport.size} contacts" else ""
        val sizeKb = ((uploaded.sizeBytes.takeIf { it > 0L } ?: zipBytes.size.toLong()) / 1024L + 1L)
        val summary = "Drive ZIP ($sizeKb KB$contactsNote)"
        val accountSuffix = resolvedEmail?.let { " ($it)" }.orEmpty()

        dao.insertBackupMetadata(
          BackupMetadataEntity(
            backupType = "GDRIVE_ZIP",
            createdAtMillis = now,
            appVersion = BuildConfig.VERSION_NAME,
            itemSummary = summary,
            locationLabel = "Google Drive$accountSuffix",
          )
        )

        prefsRepo.recordGoogleDriveBackupSuccess(
          timestampMillis = now,
          status = "Backed up ($triggerLabel)",
          fileName = uploaded.name,
          accountEmail = resolvedEmail,
        )

        uploaded
      }
    }

  suspend fun listBackups(accessToken: String): Result<List<GoogleDriveBackupFile>> =
    withContext(Dispatchers.IO) { runCatching { driveApi.listBackupFiles(accessToken) } }

  suspend fun downloadAndInspectBackup(
    accessToken: String,
    file: GoogleDriveBackupFile,
  ): Result<BackupPreview> =
    withContext(Dispatchers.IO) {
      runCatching {
        val bytes = driveApi.downloadBackupFile(accessToken, file.id)
        backupRepo.inspectBackupBytes(bytes).getOrThrow()
      }
    }

  suspend fun resolveAccountEmail(accessToken: String): String? =
    withContext(Dispatchers.IO) { runCatching { driveApi.fetchUserEmail(accessToken) }.getOrNull() }
}
