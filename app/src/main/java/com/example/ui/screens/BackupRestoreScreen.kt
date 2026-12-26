package com.example.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.backup.GoogleDriveBackupScheduler
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.DialerPreferences
import com.example.domain.model.BackupPreview
import com.example.domain.model.GoogleAccountInfo
import com.example.domain.model.GoogleDriveBackupFile
import com.example.domain.model.RestoreSelection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupRestoreScreen(
  isBusy: Boolean,
  backupHistory: List<BackupMetadataEntity>,
  pendingPreview: BackupPreview?,
  googleAccounts: List<GoogleAccountInfo>,
  preferences: DialerPreferences = DialerPreferences(),
  driveBackups: List<GoogleDriveBackupFile> = emptyList(),
  isDriveBackupsLoading: Boolean = false,
  onConnectGoogleDrive: (switchAccount: Boolean) -> Unit = {},
  onDisconnectGoogleDrive: () -> Unit = {},
  onToggleGoogleDriveAutoBackup: (Boolean) -> Unit = {},
  onToggleGoogleDriveWifiOnly: (Boolean) -> Unit = {},
  onToggleGoogleDriveIncludeContacts: (Boolean) -> Unit = {},
  onBackupToGoogleDriveNow: () -> Unit = {},
  onRefreshGoogleDriveBackups: () -> Unit = {},
  onSelectGoogleDriveBackup: (GoogleDriveBackupFile) -> Unit = {},
  onExportJson: () -> Unit,
  onExportZip: (includeVcf: Boolean) -> Unit,
  onExportVcf: () -> Unit,
  onPickRestoreFile: () -> Unit,
  onConfirmRestore: (RestoreSelection, String?) -> Unit,
  onDismissPreview: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var includeVcfInZip by remember { mutableStateOf(true) }
  var showDriveRestoreDialog by remember { mutableStateOf(false) }
  val dateFmt = remember { SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()) }

  Column(modifier = modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text("Backup & Restore") },
      navigationIcon = {
        IconButton(onClick = onBack, modifier = Modifier.testTag("backup_back_button")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
      },
    )

    if (isBusy) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    LazyColumn(
      modifier = Modifier.fillMaxSize().testTag("backup_restore_list"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // 1. Google Drive Weekly Auto-Backup Card
      item {
        GoogleDriveBackupCard(
          isBusy = isBusy,
          preferences = preferences,
          dateFmt = dateFmt,
          onConnectGoogleDrive = onConnectGoogleDrive,
          onDisconnectGoogleDrive = onDisconnectGoogleDrive,
          onToggleWeeklyBackup = onToggleGoogleDriveAutoBackup,
          onToggleWifiOnly = onToggleGoogleDriveWifiOnly,
          onToggleIncludeContacts = onToggleGoogleDriveIncludeContacts,
          onBackupNow = onBackupToGoogleDriveNow,
          onOpenDriveRestore = {
            showDriveRestoreDialog = true
            onRefreshGoogleDriveBackups()
          },
        )
      }

      // 2. Local Backup Card
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.Backup, null, tint = MaterialTheme.colorScheme.primary)
              Spacer(Modifier.width(10.dp))
              Text(
                "Create Local Backup",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Text(
              text =
                "Save a manual backup directly to your device storage via Android's document picker. App Lock PINs are never exported.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
              enabled = !isBusy,
              onClick = onExportJson,
              modifier = Modifier.fillMaxWidth().testTag("export_json_button"),
            ) {
              Text("Export A-Dailer Data (.json)")
            }

            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clickable { includeVcfInZip = !includeVcfInZip },
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("Include Contacts (.vcf) inside ZIP", style = MaterialTheme.typography.bodyMedium)
              Switch(
                checked = includeVcfInZip,
                onCheckedChange = { includeVcfInZip = it },
                modifier = Modifier.testTag("local_zip_vcf_switch"),
              )
            }
            OutlinedButton(
              enabled = !isBusy,
              onClick = { onExportZip(includeVcfInZip) },
              modifier = Modifier.fillMaxWidth().testTag("export_zip_button"),
            ) {
              Icon(Icons.Rounded.Archive, null)
              Spacer(Modifier.width(8.dp))
              Text("Export Compressed Archive (.zip)")
            }

            OutlinedButton(
              enabled = !isBusy,
              onClick = onExportVcf,
              modifier = Modifier.fillMaxWidth().testTag("export_vcf_button"),
            ) {
              Icon(Icons.Rounded.Contacts, null)
              Spacer(Modifier.width(8.dp))
              Text("Export Contacts Only (.vcf)")
            }
          }
        }
      }

      // 3. Restore from Local File Card
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.Restore, null, tint = MaterialTheme.colorScheme.primary)
              Spacer(Modifier.width(10.dp))
              Text(
                "Restore from File",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Text(
              text =
                "Inspect any .json, .zip, or .vcf backup and preview exact counts before restoring.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
              enabled = !isBusy,
              onClick = onPickRestoreFile,
              modifier = Modifier.fillMaxWidth().testTag("pick_restore_file_button"),
            ) {
              Text("Select Backup File (.json / .zip / .vcf)")
            }
          }
        }
      }

      // 4. Recent Backups History
      if (backupHistory.isNotEmpty()) {
        item {
          Text(
            text = "Recent Backups",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
        }
        items(backupHistory, key = { it.id }) { meta ->
          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            ListItem(
              headlineContent = { Text("${meta.backupType} • ${meta.itemSummary}") },
              supportingContent = {
                val loc = meta.locationLabel.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                Text("${dateFmt.format(Date(meta.createdAtMillis))} • v${meta.appVersion}$loc")
              },
            )
          }
        }
      }
    }
  }

  if (showDriveRestoreDialog) {
    GoogleDriveRestoreDialog(
      backups = driveBackups,
      isLoading = isDriveBackupsLoading,
      dateFmt = dateFmt,
      onRefresh = onRefreshGoogleDriveBackups,
      onSelect = { file ->
        showDriveRestoreDialog = false
        onSelectGoogleDriveBackup(file)
      },
      onDismiss = { showDriveRestoreDialog = false },
    )
  }

  pendingPreview?.let { preview ->
    RestorePreviewDialog(
      preview = preview,
      googleAccounts = googleAccounts,
      onConfirm = onConfirmRestore,
      onDismiss = onDismissPreview,
    )
  }
}

@Composable
private fun GoogleDriveBackupCard(
  isBusy: Boolean,
  preferences: DialerPreferences,
  dateFmt: SimpleDateFormat,
  onConnectGoogleDrive: (switchAccount: Boolean) -> Unit,
  onDisconnectGoogleDrive: () -> Unit,
  onToggleWeeklyBackup: (Boolean) -> Unit,
  onToggleWifiOnly: (Boolean) -> Unit,
  onToggleIncludeContacts: (Boolean) -> Unit,
  onBackupNow: () -> Unit,
  onOpenDriveRestore: () -> Unit,
) {
  val isConnected = preferences.gdriveAccountEmail.isNotBlank()
  val isWeeklyOn = preferences.gdriveAutoBackupEnabled

  Card(
    shape = RoundedCornerShape(20.dp),
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (isWeeklyOn) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
          else MaterialTheme.colorScheme.surface
      ),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Icon(
            imageVector =
              when {
                isWeeklyOn -> Icons.Rounded.CloudDone
                isConnected -> Icons.Rounded.CloudUpload
                else -> Icons.Rounded.CloudOff
              },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Spacer(Modifier.width(10.dp))
          Column {
            Text(
              text = "Google Drive Auto-Backup",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text =
                if (isConnected) preferences.gdriveAccountEmail
                else "Not connected to Google Drive",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("gdrive_account_label"),
            )
          }
        }
        Surface(
          shape = RoundedCornerShape(999.dp),
          color =
            if (isWeeklyOn) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceVariant,
        ) {
          Text(
            text = if (isWeeklyOn) "Every 7 Days" else "Off",
            style = MaterialTheme.typography.labelSmall,
            color =
              if (isWeeklyOn) MaterialTheme.colorScheme.onPrimary
              else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (!isConnected) {
          OutlinedButton(
            enabled = !isBusy,
            onClick = { onConnectGoogleDrive(false) },
            modifier = Modifier.weight(1f).testTag("gdrive_connect_button"),
          ) {
            Text("Connect Google Drive")
          }
        } else {
          OutlinedButton(
            enabled = !isBusy,
            onClick = { onConnectGoogleDrive(true) },
            modifier = Modifier.weight(1f).testTag("gdrive_switch_account_button"),
          ) {
            Text("Switch Account")
          }
          TextButton(
            enabled = !isBusy,
            onClick = onDisconnectGoogleDrive,
            modifier = Modifier.testTag("gdrive_disconnect_button"),
          ) {
            Text("Disconnect")
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(enabled = !isBusy) { onToggleWeeklyBackup(!isWeeklyOn) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text(
            text = "Weekly Automatic Backup",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
          )
          Text(
            text = "Automatically backs up settings, favorites, speed dial, notes, groups & contacts once a week.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = isWeeklyOn,
          enabled = !isBusy,
          onCheckedChange = onToggleWeeklyBackup,
          modifier = Modifier.testTag("gdrive_weekly_switch"),
        )
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(enabled = !isBusy) { onToggleWifiOnly(!preferences.gdriveWifiOnly) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text("Back Up on Wi-Fi Only", style = MaterialTheme.typography.bodyMedium)
          Text(
            text = "Pause background uploads on metered mobile data",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = preferences.gdriveWifiOnly,
          enabled = !isBusy,
          onCheckedChange = onToggleWifiOnly,
          modifier = Modifier.testTag("gdrive_wifi_switch"),
        )
      }

      Row(
        modifier =
          Modifier.fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(enabled = !isBusy) {
              onToggleIncludeContacts(!preferences.gdriveIncludeContacts)
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text("Include Contacts (.vcf)", style = MaterialTheme.typography.bodyMedium)
          Text(
            text = "Bundle device contacts inside your weekly Drive archive",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = preferences.gdriveIncludeContacts,
          enabled = !isBusy,
          onCheckedChange = onToggleIncludeContacts,
          modifier = Modifier.testTag("gdrive_include_contacts_switch"),
        )
      }

      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(12.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
          Spacer(Modifier.width(10.dp))
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val lastLabel =
              if (preferences.gdriveLastBackupMillis > 0L) {
                "Last synced: ${dateFmt.format(Date(preferences.gdriveLastBackupMillis))}"
              } else {
                "Last synced: Not backed up to Drive yet"
              }
            Text(
              text = lastLabel,
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Medium,
              modifier = Modifier.testTag("gdrive_last_backup_text"),
            )
            if (isWeeklyOn) {
              val nextLabel =
                if (preferences.gdriveLastBackupMillis > 0L) {
                  val nextMillis =
                    preferences.gdriveLastBackupMillis +
                      GoogleDriveBackupScheduler.WEEKLY_INTERVAL_MILLIS
                  "Next weekly backup: ${dateFmt.format(Date(nextMillis))}"
                } else {
                  val netLabel =
                    if (preferences.gdriveWifiOnly) "Wi-Fi is available" else "network is online"
                  "First weekly backup queued when $netLabel"
                }
              Text(
                text = nextLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("gdrive_next_backup_text"),
              )
            }
            if (preferences.gdriveLastBackupStatus.isNotBlank()) {
              Text(
                text = preferences.gdriveLastBackupStatus,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("gdrive_status_text"),
              )
            }
          }
        }
      }

      Button(
        enabled = !isBusy,
        onClick = onBackupNow,
        modifier = Modifier.fillMaxWidth().testTag("gdrive_backup_now_button"),
      ) {
        Icon(Icons.Rounded.CloudUpload, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Back Up to Drive Now")
      }

      OutlinedButton(
        enabled = !isBusy,
        onClick = onOpenDriveRestore,
        modifier = Modifier.fillMaxWidth().testTag("gdrive_restore_button"),
      ) {
        Icon(Icons.Rounded.CloudDownload, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Restore from Google Drive")
      }
    }
  }
}

@Composable
private fun GoogleDriveRestoreDialog(
  backups: List<GoogleDriveBackupFile>,
  isLoading: Boolean,
  dateFmt: SimpleDateFormat,
  onRefresh: () -> Unit,
  onSelect: (GoogleDriveBackupFile) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Google Drive Backups", modifier = Modifier.weight(1f))
        IconButton(
          onClick = onRefresh,
          enabled = !isLoading,
          modifier = Modifier.testTag("gdrive_refresh_list_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Drive backups")
        }
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        when {
          isLoading -> {
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
              Spacer(Modifier.width(12.dp))
              Text("Loading Drive backups...")
            }
          }
          backups.isEmpty() -> {
            Text(
              text =
                "No A-Dailer backups found in Google Drive yet. Tap \"Back Up to Drive Now\" to upload your first archive.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          else -> {
            backups.forEach { file ->
              val sizeText =
                if (file.sizeBytes > 0L) Formatter.formatShortFileSize(context, file.sizeBytes)
                else "Archive"
              val dateText =
                if (file.modifiedTimeMillis > 0L) dateFmt.format(Date(file.modifiedTimeMillis))
                else "Unknown date"
              Card(
                shape = RoundedCornerShape(14.dp),
                colors =
                  CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                  ),
                modifier =
                  Modifier.fillMaxWidth()
                    .clickable { onSelect(file) }
                    .testTag("gdrive_backup_item_${file.id}"),
              ) {
                ListItem(
                  headlineContent = {
                    Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  },
                  supportingContent = { Text("$dateText • $sizeText") },
                  leadingContent = {
                    Icon(
                      Icons.Rounded.CloudDownload,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                    )
                  },
                )
              }
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}

@Composable
private fun RestorePreviewDialog(
  preview: BackupPreview,
  googleAccounts: List<GoogleAccountInfo>,
  onConfirm: (RestoreSelection, String?) -> Unit,
  onDismiss: () -> Unit,
) {
  var selection by remember(preview) {
    mutableStateOf(
      RestoreSelection(
        includePreferences = preview.hasPreferences,
        includeFavorites = preview.favoritesCount > 0,
        includeSpeedDials = preview.speedDialsCount > 0,
        includeBlockedNumbers = preview.blockedNumbersCount > 0,
        includeCallNotes = preview.callNotesCount > 0,
        includeGroups = preview.groupsCount > 0,
        includeReminders = preview.remindersCount > 0,
        includeRingtones = preview.ringtonesCount > 0,
        includePrivateContacts = preview.privateContactsCount > 0,
        includeVcfContacts = preview.hasVcfContacts,
        overwriteExisting = false,
      )
    )
  }
  var targetAccount by remember { mutableStateOf(googleAccounts.firstOrNull()?.name) }
  val dateFmt = remember { SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Restore Preview • ${preview.formatLabel}") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text =
            "Created: ${dateFmt.format(Date(preview.createdAtMillis))}\n" +
              "Schema v${preview.schemaVersion} • App v${preview.appVersion}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (preview.duplicateItemsEstimate > 0) {
          Text(
            text = "${preview.duplicateItemsEstimate} item(s) already exist locally.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }

        if (preview.hasPreferences) {
          RestoreToggleRow("Settings & Account Filters", selection.includePreferences) {
            selection = selection.copy(includePreferences = it)
          }
        }
        if (preview.favoritesCount > 0) {
          RestoreToggleRow("Favorites (${preview.favoritesCount})", selection.includeFavorites) {
            selection = selection.copy(includeFavorites = it)
          }
        }
        if (preview.speedDialsCount > 0) {
          RestoreToggleRow("Speed Dials (${preview.speedDialsCount})", selection.includeSpeedDials) {
            selection = selection.copy(includeSpeedDials = it)
          }
        }
        if (preview.groupsCount > 0) {
          RestoreToggleRow(
            "Contact Groups (${preview.groupsCount}, ${preview.groupMembersCount} links)",
            selection.includeGroups,
          ) { selection = selection.copy(includeGroups = it) }
        }
        if (preview.blockedNumbersCount > 0) {
          RestoreToggleRow(
            "Blocked Numbers (${preview.blockedNumbersCount})",
            selection.includeBlockedNumbers,
          ) {
            selection = selection.copy(includeBlockedNumbers = it)
          }
        }
        if (preview.callNotesCount > 0) {
          RestoreToggleRow("Call Notes (${preview.callNotesCount})", selection.includeCallNotes) {
            selection = selection.copy(includeCallNotes = it)
          }
        }
        if (preview.remindersCount > 0) {
          RestoreToggleRow("Reminders (${preview.remindersCount})", selection.includeReminders) {
            selection = selection.copy(includeReminders = it)
          }
        }
        if (preview.ringtonesCount > 0) {
          RestoreToggleRow(
            "Custom Ringtones (${preview.ringtonesCount})",
            selection.includeRingtones,
          ) {
            selection = selection.copy(includeRingtones = it)
          }
        }
        if (preview.privateContactsCount > 0) {
          RestoreToggleRow(
            "Private Contacts (${preview.privateContactsCount})",
            selection.includePrivateContacts,
          ) {
            selection = selection.copy(includePrivateContacts = it)
          }
        }
        if (preview.hasVcfContacts) {
          RestoreToggleRow("VCF Contacts Import", selection.includeVcfContacts) {
            selection = selection.copy(includeVcfContacts = it)
          }
        }

        Spacer(Modifier.height(4.dp))
        Text(
          "Conflict Handling",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.fillMaxWidth().clickable { selection = selection.copy(overwriteExisting = false) },
        ) {
          RadioButton(
            selected = !selection.overwriteExisting,
            onClick = { selection = selection.copy(overwriteExisting = false) },
          )
          Text("Skip duplicates & merge", style = MaterialTheme.typography.bodyMedium)
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier =
            Modifier.fillMaxWidth().clickable { selection = selection.copy(overwriteExisting = true) },
        ) {
          RadioButton(
            selected = selection.overwriteExisting,
            onClick = { selection = selection.copy(overwriteExisting = true) },
          )
          Text(
            "Overwrite existing entries in selected categories",
            style = MaterialTheme.typography.bodyMedium,
          )
        }
      }
    },
    confirmButton = {
      Button(onClick = { onConfirm(selection, targetAccount) }) { Text("Restore Now") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

@Composable
private fun RestoreToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .minimumInteractiveComponentSize()
        .clickable { onChange(!checked) }
        .padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.width(10.dp))
    Text(label, style = MaterialTheme.typography.bodyMedium)
  }
}
