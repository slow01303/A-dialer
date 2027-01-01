package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.local.AppLockConfigEntity
import com.example.data.local.BlockedNumberEntity
import com.example.data.local.ContactRingtoneEntity
import com.example.data.local.DialerPreferences
import com.example.data.local.SpeedDialEntity
import com.example.domain.model.AppLanguage
import com.example.domain.model.AutoRecordRule
import com.example.domain.model.ContactSortOrder
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.DefaultDialerStatus
import com.example.domain.model.GoogleAccountInfo
import com.example.domain.model.PermissionStatus
import com.example.domain.model.PhoneAccountOption
import com.example.domain.model.ThemeMode
import com.example.domain.model.VibrationPattern
import com.example.ui.components.GoogleAccountManagerSection

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  defaultDialerStatus: DefaultDialerStatus,
  preferences: DialerPreferences,
  permissionStatus: PermissionStatus,
  availableAccounts: List<PhoneAccountOption>,
  googleAccounts: List<GoogleAccountInfo>,
  speedDials: List<SpeedDialEntity>,
  blockedNumbers: List<BlockedNumberEntity>,
  onBack: () -> Unit,
  onRequestDefaultDialer: () -> Unit,
  onToggleGoogleAccount: (String) -> Unit,
  onSelectAllGoogleAccounts: () -> Unit,
  onDeselectAllGoogleAccounts: () -> Unit,
  onSourceFilterChange: (ContactSourceFilter) -> Unit,
  onOpenSystemAccountPicker: () -> Unit,
  onThemeModeChange: (ThemeMode) -> Unit,
  onSortOrderChange: (ContactSortOrder) -> Unit,
  onFavoritesLayoutChange: (Boolean) -> Unit,
  onToggleDialpadTones: (Boolean) -> Unit,
  onToggleHaptics: (Boolean) -> Unit,
  onToggleConfirmBeforeCall: (Boolean) -> Unit,
  onToggleAutoSpeaker: (Boolean) -> Unit,
  onSelectAccount: (String) -> Unit,
  onRemoveSpeedDial: (Int) -> Unit,
  onAddBlockedNumber: (String, String) -> Unit,
  onUnblockNumber: (String, String) -> Unit,
  onRequestAllPermissions: () -> Unit,
  appLockConfig: AppLockConfigEntity = AppLockConfigEntity(),
  contactRingtones: List<ContactRingtoneEntity> = emptyList(),
  onOpenAppLock: () -> Unit = {},
  onOpenPrivateContacts: () -> Unit = {},
  onOpenBackupRestore: () -> Unit = {},
  onOpenCallStats: () -> Unit = {},
  onOpenReminders: () -> Unit = {},
  onOpenSmartScanner: () -> Unit = {},
  onToggleHidePrivateCalls: (Boolean) -> Unit = {},
  onToggleClipboardDetection: (Boolean) -> Unit = {},
  onToggleIncomingCallVibration: (Boolean) -> Unit = {},
  onToggleVibrateInVibrateMode: (Boolean) -> Unit = {},
  onSelectVibrationPattern: (VibrationPattern) -> Unit = {},
  onPreviewVibrationPattern: (VibrationPattern) -> Unit = {},
  onPreviewRingtone: (String?) -> Unit = {},
  onRestoreDefaultRingtoneById: (ContactRingtoneEntity) -> Unit = {},
  recordingsCount: Int = 0,
  onOpenCallRecordings: () -> Unit = {},
  onToggleAutoRecord: (Boolean) -> Unit = {},
  onSelectAutoRecordRule: (AutoRecordRule) -> Unit = {},
  onRequestRecordAudioPermission: () -> Unit = {},
  onToggleBlockPrivateNumbers: (Boolean) -> Unit = {},
  onToggleFlashOnIncomingCall: (Boolean) -> Unit = {},
  onToggleVibrateOnCallConnect: (Boolean) -> Unit = {},
  onToggleVibrateOnCallDisconnect: (Boolean) -> Unit = {},
  onToggleHomeSearchBar: (Boolean) -> Unit = {},
  onToggleHomeQuickTools: (Boolean) -> Unit = {},
  onToggleHomeRecentCalls: (Boolean) -> Unit = {},
  onToggleHomeMissedBadge: (Boolean) -> Unit = {},
  onSelectAppLanguage: (AppLanguage) -> Unit = {},
  onOpenSpeedDial: () -> Unit = {},
  showBackButton: Boolean = true,
  modifier: Modifier = Modifier,
) {
  var showBlockDialog by remember { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text("Dialer Settings") },
      navigationIcon = {
        if (showBackButton) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Navigate back")
          }
        }
      },
    )

    LazyColumn(
      modifier = Modifier.fillMaxSize().testTag("settings_lazy_list"),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // 1. Default Phone App Role & Diagnostics
      item {
        val isDefault = defaultDialerStatus.isDefaultDialer
        Card(
          shape = RoundedCornerShape(20.dp),
          colors =
            CardDefaults.cardColors(
              containerColor =
                if (isDefault) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.primaryContainer
            ),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.Shield, contentDescription = null)
              Spacer(Modifier.width(10.dp))
              Text(
                text =
                  if (isDefault) "A-Dailer is your Default Phone App"
                  else "Set A-Dailer as Default Phone App",
                style = MaterialTheme.typography.titleMedium,
              )
            }
            Text(
              text =
                if (isDefault)
                  "Active call screen, incoming call alerts, and call screening are active."
                else
                  "Required by Android for A-Dailer to render its in-call screen and place calls without opening another dialer.",
              style = MaterialTheme.typography.bodyMedium,
            )
            if (defaultDialerStatus.currentDefaultPackage != null) {
              Text(
                text = "System Default: ${defaultDialerStatus.currentDefaultPackage}",
                style = MaterialTheme.typography.bodyMedium,
              )
            }
            Text(
              text =
                "InCallService Bound: ${if (defaultDialerStatus.isInCallServiceConnected) "Active (Call connected)" else "Standby until call starts"}",
              style = MaterialTheme.typography.bodyMedium,
            )
            if (!isDefault) {
              Button(
                onClick = onRequestDefaultDialer,
                modifier = Modifier.testTag("settings_set_default_button"),
              ) {
                Text("Set as Default")
              }
            }
          }
        }
      }

      // 1b. Security, Vault, Analytics & Tools
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(
              text = "Security & Dialer Tools",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            ListItem(
              headlineContent = { Text("Speed Dial (1–9)") },
              supportingContent = {
                Text(
                  if (speedDials.isEmpty()) "Assign quick-call contacts to keys 1–9"
                  else "${speedDials.size} of 9 slots assigned"
                )
              },
              leadingContent = { Icon(Icons.Rounded.Bolt, null, tint = MaterialTheme.colorScheme.primary) },
              trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
              modifier = Modifier.clickable(onClick = onOpenSpeedDial).testTag("settings_open_speed_dial"),
            )
            ListItem(
              headlineContent = { Text("Call Analysis & Statistics") },
              supportingContent = { Text("Dialed & received talk time, trends, and CSV/PDF reports") },
              leadingContent = { Icon(Icons.Rounded.Analytics, null, tint = MaterialTheme.colorScheme.primary) },
              trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
              modifier = Modifier.clickable(onClick = onOpenCallStats).testTag("settings_open_stats"),
            )
            ListItem(
              headlineContent = { Text("Call Recordings") },
              supportingContent = {
                Text(
                  if (recordingsCount == 0) "Manage recorded calls & auto-record rules"
                  else "$recordingsCount recordings saved"
                )
              },
              leadingContent = { Icon(Icons.Rounded.Mic, null, tint = MaterialTheme.colorScheme.primary) },
              trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
              modifier = Modifier.clickable(onClick = onOpenCallRecordings).testTag("settings_open_recordings"),
            )
            ListItem(
              headlineContent = { Text("Private Contacts Vault") },
              supportingContent = { Text("Encrypted hidden contacts & call privacy") },
              leadingContent = { Icon(Icons.Rounded.VisibilityOff, null, tint = MaterialTheme.colorScheme.primary) },
              trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
              modifier = Modifier.clickable(onClick = onOpenPrivateContacts).testTag("settings_open_private"),
            )
            ListItem(
              headlineContent = { Text("Backup & Restore") },
              supportingContent = {
                val backupSubtitle =
                  when {
                    preferences.gdriveAutoBackupEnabled && preferences.gdriveAccountEmail.isNotBlank() ->
                      "Weekly Google Drive auto-backup ON • ${preferences.gdriveAccountEmail}"
                    preferences.gdriveAutoBackupEnabled ->
                      "Weekly Google Drive auto-backup ON (every 7 days)"
                    else -> "Local JSON/ZIP & weekly Google Drive auto-backup"
                  }
                Text(backupSubtitle)
              },
              leadingContent = { Icon(Icons.Rounded.Backup, null, tint = MaterialTheme.colorScheme.primary) },
              trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
              modifier = Modifier.clickable(onClick = onOpenBackupRestore).testTag("settings_open_backup"),
            )
            ListItem(
              headlineContent = { Text("App Lock & Biometrics") },
              supportingContent = {
                Text(if (appLockConfig.isEnabled) "PIN Active • Protected sections enabled" else "Off")
              },
              leadingContent = { Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary) },
              trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
              modifier = Modifier.clickable(onClick = onOpenAppLock).testTag("settings_open_applock"),
            )
            ListItem(
              headlineContent = { Text("Call Back Reminders") },
              supportingContent = { Text("Scheduled follow-up notifications") },
              leadingContent = { Icon(Icons.Rounded.Alarm, null, tint = MaterialTheme.colorScheme.primary) },
              trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
              modifier = Modifier.clickable(onClick = onOpenReminders).testTag("settings_open_reminders"),
            )
            ListItem(
              headlineContent = { Text("Smart Number Scanner") },
              supportingContent = { Text("Extract & validate international & BD numbers") },
              leadingContent = { Icon(Icons.Rounded.DocumentScanner, null, tint = MaterialTheme.colorScheme.primary) },
              trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
              modifier = Modifier.clickable(onClick = onOpenSmartScanner).testTag("settings_open_scanner"),
            )
            SettingSwitchRow(
              title = "Mask Private Calls When Locked",
              subtitle = "Hide private caller names & numbers in Recents & Stats",
              checked = preferences.hidePrivateCallsInRecents,
              onCheckedChange = onToggleHidePrivateCalls,
              tag = "switch_hide_private_calls",
            )
            SettingSwitchRow(
              title = "Clipboard Number Detection",
              subtitle = "Suggest valid phone numbers copied to clipboard on Keypad",
              checked = preferences.clipboardNumberDetectionEnabled,
              onCheckedChange = onToggleClipboardDetection,
              tag = "switch_clipboard_detection",
            )
          }
        }
      }

      // 2. Google Account Manager & Contact Filter
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
              text = "Google Account Manager",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(10.dp))
            GoogleAccountManagerSection(
              googleAccounts = googleAccounts,
              selectedAccounts = preferences.selectedGoogleAccounts,
              sourceFilter = preferences.contactSourceFilter,
              hasContactsPermission = permissionStatus.readContacts,
              onToggleAccount = onToggleGoogleAccount,
              onSelectAll = onSelectAllGoogleAccounts,
              onDeselectAll = onDeselectAllGoogleAccounts,
              onSourceFilterChange = onSourceFilterChange,
              onOpenSystemAccountPicker = onOpenSystemAccountPicker,
              onRequestContactsPermission = onRequestAllPermissions,
            )
          }
        }
      }

      // 3. Appearance & Sorting
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "Appearance & Contacts Sorting",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Text("Theme", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              ThemeMode.entries.forEach { mode ->
                FilterChip(
                  selected = preferences.themeMode == mode,
                  onClick = { onThemeModeChange(mode) },
                  label = { Text(mode.label) },
                  modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}"),
                )
              }
            }
            Text("Contact Sort Order", style = MaterialTheme.typography.titleMedium)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              ContactSortOrder.entries.forEach { order ->
                FilterChip(
                  selected = preferences.contactSortOrder == order,
                  onClick = { onSortOrderChange(order) },
                  label = { Text(order.label) },
                  modifier = Modifier.testTag("sort_chip_${order.name.lowercase()}"),
                )
              }
            }
            SettingSwitchRow(
              title = "Favorites Grid View",
              subtitle = "Show Favorites as large cards instead of a compact list",
              checked = preferences.favoritesGridLayout,
              onCheckedChange = onFavoritesLayoutChange,
              tag = "switch_favorites_grid",
            )
            Text("Language", style = MaterialTheme.typography.titleMedium)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              AppLanguage.entries.forEach { lang ->
                FilterChip(
                  selected = preferences.appLanguage == lang,
                  onClick = { onSelectAppLanguage(lang) },
                  label = { Text(lang.label) },
                  modifier = Modifier.testTag("language_chip_${lang.name.lowercase()}"),
                )
              }
            }
          }
        }
      }

      // 3b. Home Screen Customization
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(
              text = "Home Screen Customization",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SettingSwitchRow(
              title = "Show Search Bar",
              subtitle = "Display quick search shortcut at the top of Home",
              checked = preferences.homeShowSearchBar,
              onCheckedChange = onToggleHomeSearchBar,
              tag = "switch_home_search_bar",
            )
            SettingSwitchRow(
              title = "Show Quick Tools Row",
              subtitle = "Show Reminders, Stats, Scanner, Recordings & Vault chips",
              checked = preferences.homeShowQuickTools,
              onCheckedChange = onToggleHomeQuickTools,
              tag = "switch_home_quick_tools",
            )
            SettingSwitchRow(
              title = "Show Recent Calls Preview",
              subtitle = "Display latest calls directly below Favorites",
              checked = preferences.homeShowRecentCalls,
              onCheckedChange = onToggleHomeRecentCalls,
              tag = "switch_home_recent_calls",
            )
            SettingSwitchRow(
              title = "Show Missed Call Badge",
              subtitle = "Highlight unread missed call count on Home",
              checked = preferences.homeShowMissedBadge,
              onCheckedChange = onToggleHomeMissedBadge,
              tag = "switch_home_missed_badge",
            )
          }
        }
      }

      // 4. Calling & Keypad Preferences
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(
              text = "Keypad & Calling",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SettingSwitchRow(
              title = "Dialpad DTMF Tones",
              subtitle = "Play audible touch tones when dialing digits",
              checked = preferences.dialpadTonesEnabled,
              onCheckedChange = onToggleDialpadTones,
              tag = "switch_dialpad_tones",
            )
            SettingSwitchRow(
              title = "Haptic Key Feedback",
              subtitle = "Vibrate gently on keypad taps",
              checked = preferences.hapticFeedbackEnabled,
              onCheckedChange = onToggleHaptics,
              tag = "switch_haptics",
            )
            SettingSwitchRow(
              title = "Confirm Before Calling",
              subtitle = "Ask for confirmation before placing an outgoing call",
              checked = preferences.confirmBeforeCall,
              onCheckedChange = onToggleConfirmBeforeCall,
              tag = "switch_confirm_call",
            )
            SettingSwitchRow(
              title = "Auto-Speaker on Outgoing",
              subtitle = "Automatically switch to speakerphone when placing calls",
              checked = preferences.autoSpeakerOnCall,
              onCheckedChange = onToggleAutoSpeaker,
              tag = "switch_auto_speaker",
            )
          }
        }
      }

      // 4a. Call Recorder
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = "Call Recorder",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            ListItem(
              headlineContent = { Text("Saved Call Recordings ($recordingsCount)") },
              supportingContent = { Text("Play, star, add notes, share, or delete saved recordings") },
              leadingContent = {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              },
              modifier =
                Modifier.clickable(onClick = onOpenCallRecordings)
                  .testTag("settings_open_recordings"),
            )
            SettingSwitchRow(
              title = "Auto-Record Calls",
              subtitle = "Automatically record active calls in private app storage",
              checked = preferences.autoRecordCalls,
              onCheckedChange = onToggleAutoRecord,
              tag = "switch_auto_record",
            )
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text("Auto-Record Scope", style = MaterialTheme.typography.titleMedium)
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                AutoRecordRule.entries.forEach { rule ->
                  FilterChip(
                    selected = preferences.autoRecordRule == rule,
                    enabled = preferences.autoRecordCalls,
                    onClick = { onSelectAutoRecordRule(rule) },
                    label = { Text(rule.label) },
                    modifier = Modifier.testTag("auto_record_rule_${rule.name.lowercase()}"),
                  )
                }
              }
              if (!permissionStatus.recordAudio) {
                OutlinedButton(
                  onClick = onRequestRecordAudioPermission,
                  modifier = Modifier.testTag("settings_grant_record_audio_button"),
                ) {
                  Text("Grant Microphone Permission")
                }
              }
            }
          }
        }
      }

      // 4b. Incoming Call Sound & Vibration
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Vibration,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = "Incoming Call Vibration",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            SettingSwitchRow(
              title = "Incoming Call Vibration",
              subtitle = "Vibrate for incoming calls while respecting Silent & Do Not Disturb modes",
              checked = preferences.incomingCallVibrationEnabled,
              onCheckedChange = onToggleIncomingCallVibration,
              tag = "switch_incoming_vibration",
            )
            SettingSwitchRow(
              title = "Vibrate in Vibrate Mode",
              subtitle = "Vibrate continuously without playing a ringtone when your phone is in Vibrate mode",
              checked = preferences.vibrateInVibrateModeEnabled,
              enabled = preferences.incomingCallVibrationEnabled,
              onCheckedChange = onToggleVibrateInVibrateMode,
              tag = "switch_vibrate_in_vibrate_mode",
            )
            Column(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("Vibration Pattern", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(
                  onClick = { onPreviewVibrationPattern(preferences.incomingCallVibrationPattern) },
                  enabled = preferences.incomingCallVibrationEnabled,
                  modifier = Modifier.testTag("test_vibration_pattern_button"),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Vibration,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(Modifier.width(6.dp))
                  Text("Test")
                }
              }
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                VibrationPattern.entries.forEach { pattern ->
                  FilterChip(
                    selected = preferences.incomingCallVibrationPattern == pattern,
                    enabled = preferences.incomingCallVibrationEnabled,
                    onClick = { onSelectVibrationPattern(pattern) },
                    label = { Text(pattern.label) },
                    modifier = Modifier.testTag("vibration_pattern_${pattern.name.lowercase()}"),
                  )
                }
              }
            }
          }
        }
      }

      // 4b. Call Alerts & Haptic Feedback
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(
              text = "Call Alerts & Feedback",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SettingSwitchRow(
              title = "Vibrate on Call Connect",
              subtitle = "Short haptic pulse when an outgoing or incoming call connects",
              checked = preferences.vibrateOnCallConnect,
              onCheckedChange = onToggleVibrateOnCallConnect,
              tag = "switch_vibrate_on_connect",
            )
            SettingSwitchRow(
              title = "Vibrate on Call Disconnect",
              subtitle = "Short haptic pulse when the call ends",
              checked = preferences.vibrateOnCallDisconnect,
              onCheckedChange = onToggleVibrateOnCallDisconnect,
              tag = "switch_vibrate_on_disconnect",
            )
            SettingSwitchRow(
              title = "Flash Alert on Incoming Call",
              subtitle = "Blink the rear camera flash on ringing calls (if hardware supported)",
              checked = preferences.flashOnIncomingCall,
              onCheckedChange = onToggleFlashOnIncomingCall,
              tag = "switch_flash_on_incoming",
            )
          }
        }
      }

      // 5. SIM Management
      if (availableAccounts.isNotEmpty()) {
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
              Text(
                text = "SIM Management",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              )
              ListItem(
                headlineContent = { Text("Ask on Every Call (if multi-SIM)") },
                supportingContent = { Text("Clear preferred SIM when more than one SIM is active") },
                trailingContent = {
                  RadioButton(
                    selected = preferences.preferredPhoneAccountId.isBlank(),
                    onClick = { onSelectAccount("") },
                  )
                },
                modifier = Modifier.clickable { onSelectAccount("") },
              )
              availableAccounts.forEach { account ->
                val selected = preferences.preferredPhoneAccountId == account.id
                ListItem(
                  headlineContent = {
                    val suffix = if (account.isDefaultOutgoing) " (System Default)" else ""
                    Text("SIM ${account.slotIndex} • ${account.label}$suffix")
                  },
                  supportingContent =
                    if (account.subAddress.isNotBlank()) {
                      { Text(account.subAddress) }
                    } else null,
                  trailingContent = {
                    RadioButton(selected = selected, onClick = { onSelectAccount(account.id) })
                  },
                  modifier = Modifier.clickable { onSelectAccount(account.id) },
                )
              }
            }
          }
        }
      }

      // 6. Speed Dial Slots (1–9)
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(
              text = "Speed Dial Shortcuts (1–9)",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (speedDials.isEmpty()) {
              Text(
                text = "No speed dial slots assigned yet. Open any contact to assign slots 1–9.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              )
            } else {
              speedDials.forEach { entry ->
                ListItem(
                  headlineContent = { Text("Key ${entry.slot} • ${entry.displayName}") },
                  supportingContent = { Text(entry.phoneNumber) },
                  trailingContent = {
                    IconButton(onClick = { onRemoveSpeedDial(entry.slot) }) {
                      Icon(Icons.Rounded.Close, contentDescription = "Remove speed dial ${entry.slot}")
                    }
                  },
                )
              }
            }
          }
        }
      }

      // 6b. Custom Contact Ringtones
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(
              text = "Custom Contact Ringtones (${contactRingtones.size})",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (contactRingtones.isEmpty()) {
              Text(
                text = "No custom ringtones set. Open any contact in Contacts to assign one.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              )
            } else {
              contactRingtones.forEach { rt ->
                ListItem(
                  headlineContent = { Text(rt.displayName) },
                  supportingContent = { Text(rt.ringtoneTitle) },
                  leadingContent = { Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary) },
                  trailingContent = {
                    Row {
                      IconButton(onClick = { onPreviewRingtone(rt.ringtoneUri) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview ringtone")
                      }
                      IconButton(onClick = { onRestoreDefaultRingtoneById(rt) }) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Restore default ringtone")
                      }
                    }
                  },
                )
              }
            }
          }
        }
      }

      // 7. Blocked Numbers
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "Blocked Numbers (${blockedNumbers.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
              )
              TextButton(
                onClick = { showBlockDialog = true },
                modifier = Modifier.testTag("add_blocked_number_button"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add")
              }
            }
            SettingSwitchRow(
              title = "Block Private / Hidden Numbers",
              subtitle = "Auto-reject calls with withheld, empty, or restricted caller ID (when supported by carrier & Android)",
              checked = preferences.blockPrivateNumbers,
              onCheckedChange = onToggleBlockPrivateNumbers,
              tag = "switch_block_private_numbers",
            )
            if (blockedNumbers.isEmpty()) {
              Text(
                text = "No blocked numbers. Spam reports stay strictly in your local on-device blocklist.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              )
            } else {
              blockedNumbers.forEach { item ->
                ListItem(
                  headlineContent = { Text(item.displayNumber) },
                  supportingContent =
                    if (item.reason.isNotBlank()) {
                      { Text(item.reason) }
                    } else null,
                  leadingContent = {
                    Icon(Icons.Rounded.Block, null, tint = MaterialTheme.colorScheme.error)
                  },
                  trailingContent = {
                    IconButton(onClick = { onUnblockNumber(item.normalizedNumber, item.displayNumber) }) {
                      Icon(Icons.Rounded.Delete, contentDescription = "Unblock ${item.displayNumber}")
                    }
                  },
                )
              }
            }
          }
        }
      }

      // 8. Permissions Status
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
              text = "Android System Permissions",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            PermissionDiagnosticRow("Place Calls (CALL_PHONE)", permissionStatus.callPhone)
            PermissionDiagnosticRow("Read Call History (READ_CALL_LOG)", permissionStatus.readCallLog)
            PermissionDiagnosticRow("Delete Call Entries (WRITE_CALL_LOG)", permissionStatus.writeCallLog)
            PermissionDiagnosticRow("Read Contacts & Accounts (READ_CONTACTS)", permissionStatus.readContacts)
            PermissionDiagnosticRow("Create / Edit Contacts (WRITE_CONTACTS)", permissionStatus.writeContacts)
            PermissionDiagnosticRow("Detect Device Accounts (GET_ACCOUNTS)", permissionStatus.getAccounts)
            PermissionDiagnosticRow("SIM & Phone State (READ_PHONE_STATE)", permissionStatus.readPhoneState)
            PermissionDiagnosticRow("Answer Calls (ANSWER_PHONE_CALLS)", permissionStatus.answerPhoneCalls)
            PermissionDiagnosticRow("Record Call Audio (RECORD_AUDIO)", permissionStatus.recordAudio)
            PermissionDiagnosticRow("Call Notifications (POST_NOTIFICATIONS)", permissionStatus.postNotifications)
            Spacer(Modifier.height(10.dp))
            Button(
              onClick = onRequestAllPermissions,
              modifier = Modifier.fillMaxWidth().testTag("request_all_permissions_button"),
            ) {
              Text("Grant Missing Permissions")
            }
          }
        }
      }

      // 9. Privacy & About A-Dailer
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
              Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Spacer(Modifier.width(12.dp))
              Column {
                Text(text = "Privacy & Data Transparency", style = MaterialTheme.typography.titleMedium)
                Text(
                  text =
                    "Contacts, call logs, custom notes, and spam reports stay on your device. Nothing is uploaded unless you explicitly run Google Drive backup. A-Dailer does not access Google's proprietary caller ID or spam database.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Spacer(Modifier.width(12.dp))
              Column {
                Text(text = "A-Dailer v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "Local-first Android Telecom dialer. Built with Kotlin, Jetpack Compose, Room & Material 3.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }

  if (showBlockDialog) {
    var numberInput by remember { mutableStateOf("") }
    var reasonInput by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showBlockDialog = false },
      title = { Text("Block Phone Number") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = numberInput,
            onValueChange = { numberInput = it },
            label = { Text("Phone Number") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = reasonInput,
            onValueChange = { reasonInput = it },
            label = { Text("Reason (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = numberInput.any { it.isDigit() },
          onClick = {
            onAddBlockedNumber(numberInput, reasonInput)
            showBlockDialog = false
          },
        ) {
          Text("Block")
        }
      },
      dismissButton = { TextButton(onClick = { showBlockDialog = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun SettingSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  tag: String,
  enabled: Boolean = true,
) {
  ListItem(
    headlineContent = { Text(title) },
    supportingContent = { Text(subtitle) },
    trailingContent = {
      Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = Modifier.testTag(tag),
      )
    },
    modifier = Modifier.clickable(enabled = enabled) { onCheckedChange(!checked) },
  )
}

@Composable
private fun PermissionDiagnosticRow(label: String, granted: Boolean) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
      contentDescription = if (granted) "Granted" else "Missing",
      tint =
        if (granted) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
      modifier = Modifier.size(18.dp),
    )
    Spacer(Modifier.width(10.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}
