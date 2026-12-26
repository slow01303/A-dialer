package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BlockedNumberEntity
import com.example.data.local.CallNoteEntity
import com.example.data.local.FavoriteEntity
import com.example.domain.model.CallLogEntry
import com.example.domain.model.CallType
import com.example.domain.model.PermissionStatus
import com.example.domain.model.ReminderPriority
import com.example.ui.RecentsFilter
import com.example.ui.components.ContactAvatar
import com.example.ui.components.PermissionPromptCard
import com.example.ui.theme.LocalADailerColors
import com.example.util.PhoneNumberUtilsEx

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentsScreen(
  callLog: List<CallLogEntry>,
  selectedFilter: RecentsFilter,
  searchQuery: String,
  permissionStatus: PermissionStatus,
  favorites: List<FavoriteEntity>,
  callNotes: Map<String, CallNoteEntity>,
  blockedNumbers: List<BlockedNumberEntity>,
  onFilterSelect: (RecentsFilter) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onCallBack: (String, String?) -> Unit,
  onSendSms: (String) -> Unit,
  onShareNumber: (String, String) -> Unit,
  onToggleFavorite: (displayName: String, phoneNumber: String, photoUri: String?) -> Unit,
  onPrefillKeypad: (String) -> Unit,
  onAddContact: (String) -> Unit,
  onToggleBlock: (String, String) -> Unit,
  onSaveCallNote: (String, String, String, String) -> Unit,
  onDeleteEntry: (Long) -> Unit,
  onRequestCallLogPermission: () -> Unit,
  onScheduleReminder: (contactName: String, phoneNumber: String, scheduledAtMillis: Long, note: String, priority: ReminderPriority) -> Unit = { _, _, _, _, _ -> },
  onOpenSmartScanner: (String) -> Unit = {},
  onClearAllCallLog: () -> Unit = {},
  onReportSpamAndBlock: (String, String) -> Unit = { _, _ -> },
  onOpenCallStats: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val clipboard = LocalClipboardManager.current
  var selectedEntry by remember { mutableStateOf<CallLogEntry?>(null) }
  var noteTargetEntry by remember { mutableStateOf<CallLogEntry?>(null) }
  var reminderTargetEntry by remember { mutableStateOf<CallLogEntry?>(null) }
  var groupByContact by remember { mutableStateOf(false) }
  var showClearConfirm by remember { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Recents",
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.weight(1f),
      )
      IconButton(
        onClick = onOpenCallStats,
        modifier = Modifier.testTag("recents_stats_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Analytics,
          contentDescription = "Open call statistics",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(
        onClick = { groupByContact = !groupByContact },
        modifier = Modifier.testTag("recents_group_toggle_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Group,
          contentDescription = if (groupByContact) "Show individual calls" else "Group calls by contact",
          tint =
            if (groupByContact) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (permissionStatus.writeCallLog && callLog.isNotEmpty()) {
        IconButton(
          onClick = { showClearConfirm = true },
          modifier = Modifier.testTag("recents_clear_all_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.DeleteSweep,
            contentDescription = "Clear call history",
            tint = MaterialTheme.colorScheme.error,
          )
        }
      }
    }

    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text("Search call history") },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchQueryChange("") }) {
            Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
          }
        }
      },
      singleLine = true,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.fillMaxWidth().testTag("recents_search_input"),
    )

    Spacer(Modifier.height(8.dp))

    LazyRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(bottom = 10.dp),
    ) {
      items(RecentsFilter.entries) { filter ->
        FilterChip(
          selected = filter == selectedFilter,
          onClick = { onFilterSelect(filter) },
          label = { Text(filter.label) },
          modifier = Modifier.testTag("recents_filter_${filter.name.lowercase()}"),
        )
      }
    }

    if (!permissionStatus.readCallLog) {
      PermissionPromptCard(
        title = "Call History Access",
        description =
          "Allow A-Dailer to read your call log so you can view recent, missed, and unknown calls and return calls in one tap.",
        onGrantClick = onRequestCallLogPermission,
        modifier = Modifier.padding(top = 8.dp),
      )
    } else if (callLog.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(56.dp),
          )
          Text(
            text =
              if (searchQuery.isNotBlank()) "No matching call records" else "No calls in this view",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    } else {
      val blockedNumbersSet =
        remember(blockedNumbers) { blockedNumbers.mapTo(hashSetOf()) { it.normalizedNumber } }
      val displayItems =
        remember(callLog, groupByContact) {
          if (!groupByContact) {
            callLog.map { it to 1 }
          } else {
            val grouped = LinkedHashMap<String, Pair<CallLogEntry, Int>>()
            callLog.forEach { entry ->
              val key =
                entry.normalizedNumber.ifBlank {
                  entry.cachedName ?: entry.formattedNumber.ifBlank { entry.id.toString() }
                }
              val existing = grouped[key]
              if (existing == null) grouped[key] = entry to 1
              else grouped[key] = existing.first to (existing.second + 1)
            }
            grouped.values.toList()
          }
        }
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 20.dp),
      ) {
        items(
          items = displayItems,
          key = { it.first.id },
          contentType = { "call_log_row" },
        ) { (entry, repeatCount) ->
          val note = callNotes[entry.normalizedNumber]
          val isBlocked = entry.normalizedNumber in blockedNumbersSet
          CallLogRow(
            entry = entry,
            note = note,
            isBlocked = isBlocked,
            repeatCount = repeatCount,
            onCallClick = { onCallBack(entry.number, entry.cachedName) },
            onRowClick = { selectedEntry = entry },
            modifier = Modifier.animateItem(),
          )
        }
      }
    }
  }

  selectedEntry?.let { entry ->
    val blockedNumbersSet =
      remember(blockedNumbers) { blockedNumbers.mapTo(hashSetOf()) { it.normalizedNumber } }
    val favoriteNumbersSet =
      remember(favorites) { favorites.mapTo(hashSetOf()) { it.normalizedNumber } }
    val isBlocked = entry.normalizedNumber in blockedNumbersSet
    val isFav = entry.normalizedNumber in favoriteNumbersSet
    val existingNote = callNotes[entry.normalizedNumber]
    ModalBottomSheet(onDismissRequest = { selectedEntry = null }) {
      Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ContactAvatar(
            name = entry.cachedName ?: entry.formattedNumber,
            photoUri = entry.photoUri,
            size = 52.dp,
          )
          Spacer(Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = entry.cachedName ?: entry.formattedNumber,
              style = MaterialTheme.typography.titleLarge,
            )
            if (entry.cachedName != null) {
              Text(
                text = entry.formattedNumber,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text =
                buildString {
                  append(PhoneNumberUtilsEx.formatRelativeTimestamp(entry.timestampMillis))
                  append(" • ")
                  append(PhoneNumberUtilsEx.formatCallDuration(entry.durationSeconds))
                  if (!entry.simLabel.isNullOrBlank()) {
                    append(" • SIM ")
                    append(entry.simLabel)
                  }
                },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        if (existingNote != null) {
          Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
          ) {
            Text(
              text =
                buildString {
                  if (existingNote.tag.isNotBlank()) append("[${existingNote.tag}] ")
                  append(existingNote.noteText)
                },
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.padding(12.dp),
            )
          }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        if (entry.number.isNotBlank()) {
          ListItem(
            headlineContent = { Text("Call ${entry.formattedNumber}") },
            leadingContent = {
              Icon(Icons.Rounded.Call, null, tint = LocalADailerColors.current.callGreen)
            },
            modifier =
              Modifier.clickable {
                selectedEntry = null
                onCallBack(entry.number, entry.cachedName)
              },
          )
          ListItem(
            headlineContent = { Text("Send SMS") },
            leadingContent = { Icon(Icons.AutoMirrored.Rounded.Message, null) },
            modifier =
              Modifier.clickable {
                selectedEntry = null
                onSendSms(entry.number)
              },
          )
          ListItem(
            headlineContent = { Text(if (isFav) "Remove from Favorites" else "Add to Favorites") },
            leadingContent = {
              Icon(
                if (isFav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                null,
                tint = MaterialTheme.colorScheme.primary,
              )
            },
            modifier =
              Modifier.clickable {
                onToggleFavorite(
                  entry.cachedName ?: entry.formattedNumber,
                  entry.number,
                  entry.photoUri,
                )
                selectedEntry = null
              },
          )
          ListItem(
            headlineContent = { Text("Copy Number") },
            leadingContent = { Icon(Icons.Rounded.ContentCopy, null) },
            modifier =
              Modifier.clickable {
                clipboard.setText(AnnotatedString(entry.number))
                selectedEntry = null
              },
          )
          ListItem(
            headlineContent = { Text("Share Number") },
            leadingContent = { Icon(Icons.Rounded.Share, null) },
            modifier =
              Modifier.clickable {
                selectedEntry = null
                onShareNumber(entry.cachedName ?: "", entry.formattedNumber)
              },
          )
          ListItem(
            headlineContent = { Text("Edit in Keypad") },
            leadingContent = { Icon(Icons.Rounded.Dialpad, null) },
            modifier =
              Modifier.clickable {
                selectedEntry = null
                onPrefillKeypad(entry.number)
              },
          )
          ListItem(
            headlineContent = {
              Text(if (existingNote == null) "Add Call Note" else "Edit Call Note")
            },
            leadingContent = { Icon(Icons.Rounded.EditNote, null) },
            modifier =
              Modifier.clickable {
                noteTargetEntry = entry
                selectedEntry = null
              },
          )
          ListItem(
            headlineContent = { Text("Schedule Callback Reminder") },
            leadingContent = { Icon(Icons.Rounded.AlarmAdd, null) },
            modifier =
              Modifier.clickable {
                reminderTargetEntry = entry
                selectedEntry = null
              },
          )
          ListItem(
            headlineContent = { Text("Smart Number Actions") },
            leadingContent = { Icon(Icons.Rounded.DocumentScanner, null) },
            modifier =
              Modifier.clickable {
                selectedEntry = null
                onOpenSmartScanner(entry.number)
              },
          )
          if (entry.cachedName == null) {
            ListItem(
              headlineContent = { Text("Save Unknown Number") },
              leadingContent = { Icon(Icons.Rounded.PersonAdd, null) },
              modifier =
                Modifier.clickable {
                  selectedEntry = null
                  onAddContact(entry.number)
                },
            )
          }
          ListItem(
            headlineContent = { Text(if (isBlocked) "Unblock Number" else "Block Number") },
            leadingContent = {
              Icon(
                Icons.Rounded.Block,
                null,
                tint =
                  if (isBlocked) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.error,
              )
            },
            modifier =
              Modifier.clickable {
                onToggleBlock(entry.number, entry.formattedNumber)
                selectedEntry = null
              },
          )
          if (!isBlocked) {
            ListItem(
              headlineContent = { Text("Report Spam & Block (Local)") },
              supportingContent = { Text("Adds to your on-device blocklist only") },
              leadingContent = {
                Icon(Icons.Rounded.Report, null, tint = MaterialTheme.colorScheme.error)
              },
              modifier =
                Modifier.clickable {
                  onReportSpamAndBlock(entry.number, entry.formattedNumber)
                  selectedEntry = null
                },
            )
          }
        }

        ListItem(
          headlineContent = { Text("Delete Call Entry") },
          leadingContent = {
            Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
          },
          modifier =
            Modifier.clickable {
              onDeleteEntry(entry.id)
              selectedEntry = null
            },
        )
      }
    }
  }

  noteTargetEntry?.let { target ->
    val existing = callNotes[target.normalizedNumber]
    var noteText by remember(target.id) { mutableStateOf(existing?.noteText.orEmpty()) }
    var tagText by remember(target.id) { mutableStateOf(existing?.tag.orEmpty()) }

    AlertDialog(
      onDismissRequest = { noteTargetEntry = null },
      title = { Text("Call Note • ${target.cachedName ?: target.formattedNumber}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = tagText,
            onValueChange = { tagText = it },
            label = { Text("Label (e.g., Work, Callback, VIP)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = noteText,
            onValueChange = { noteText = it },
            label = { Text("Note") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onSaveCallNote(target.number, target.formattedNumber, noteText, tagText)
            noteTargetEntry = null
          }
        ) {
          Text("Save")
        }
      },
      dismissButton = { TextButton(onClick = { noteTargetEntry = null }) { Text("Cancel") } },
    )
  }

  reminderTargetEntry?.let { target ->
    QuickCallbackReminderDialog(
      initialName = target.cachedName ?: "",
      initialNumber = target.number,
      onSave = { name, number, scheduledAtMillis, note, priority ->
        onScheduleReminder(name, number, scheduledAtMillis, note, priority)
        reminderTargetEntry = null
      },
      onDismiss = { reminderTargetEntry = null },
    )
  }

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text("Clear Call History?") },
      text = {
        Text("This will permanently remove all call records from your device call log.")
      },
      confirmButton = {
        Button(
          onClick = {
            showClearConfirm = false
            onClearAllCallLog()
          },
          modifier = Modifier.testTag("confirm_clear_call_log_button"),
        ) {
          Text("Clear All")
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun CallLogRow(
  entry: CallLogEntry,
  note: CallNoteEntity?,
  isBlocked: Boolean,
  repeatCount: Int = 1,
  onCallClick: () -> Unit,
  onRowClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalADailerColors.current
  val isMissedOrRejected = entry.type == CallType.MISSED || entry.type == CallType.REJECTED

  val (typeIcon, typeTint, typeLabel) =
    when (entry.type) {
      CallType.INCOMING ->
        Triple(Icons.AutoMirrored.Rounded.CallReceived, semantic.callGreen, "Incoming")
      CallType.OUTGOING ->
        Triple(Icons.AutoMirrored.Rounded.CallMade, MaterialTheme.colorScheme.primary, "Outgoing")
      CallType.MISSED ->
        Triple(Icons.AutoMirrored.Rounded.CallMissed, semantic.missedCoral, "Missed")
      CallType.REJECTED ->
        Triple(Icons.AutoMirrored.Rounded.CallMissed, semantic.missedCoral, "Declined")
      CallType.BLOCKED -> Triple(Icons.Rounded.Block, semantic.missedCoral, "Blocked")
      CallType.VOICEMAIL ->
        Triple(Icons.Rounded.Voicemail, MaterialTheme.colorScheme.primary, "Voicemail")
      CallType.UNKNOWN ->
        Triple(Icons.Rounded.Call, MaterialTheme.colorScheme.onSurfaceVariant, "Call")
    }

  Surface(
    modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onRowClick),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ContactAvatar(
        name = entry.cachedName ?: entry.formattedNumber,
        photoUri = entry.photoUri,
        size = 44.dp,
      )
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text =
              if (repeatCount > 1) "${entry.cachedName ?: entry.formattedNumber} ($repeatCount)"
              else entry.cachedName ?: entry.formattedNumber,
            style = MaterialTheme.typography.titleMedium,
            color =
              if (isMissedOrRejected) semantic.missedCoral else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (isBlocked) {
            Spacer(Modifier.width(6.dp))
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = MaterialTheme.colorScheme.errorContainer,
            ) {
              Text(
                text = "Blocked",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }
        }
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = typeIcon,
            contentDescription = typeLabel,
            tint = typeTint,
            modifier = Modifier.size(14.dp),
          )
          Spacer(Modifier.width(4.dp))
          val timeAndDur =
            remember(entry.timestampMillis, entry.durationSeconds, typeLabel) {
              if (entry.durationSeconds > 0) {
                "$typeLabel • ${PhoneNumberUtilsEx.formatRelativeTimestamp(entry.timestampMillis)} • ${PhoneNumberUtilsEx.formatCallDuration(entry.durationSeconds)}"
              } else {
                "$typeLabel • ${PhoneNumberUtilsEx.formatRelativeTimestamp(entry.timestampMillis)}"
              }
            }
          Text(
            text = timeAndDur,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (note != null) {
          Text(
            text =
              if (note.tag.isNotBlank()) "${note.tag}: ${note.noteText}" else note.noteText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp),
          )
        }
      }
      if (entry.number.isNotBlank()) {
        IconButton(onClick = onCallClick, modifier = Modifier.size(48.dp)) {
          Icon(
            imageVector = Icons.Rounded.Call,
            contentDescription = "Call ${entry.cachedName ?: entry.formattedNumber}",
            tint = semantic.callGreen,
          )
        }
      }
    }
  }
}
