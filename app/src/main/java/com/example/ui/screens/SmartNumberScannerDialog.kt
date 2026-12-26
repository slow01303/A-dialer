package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.example.data.local.ContactGroupEntity
import com.example.domain.model.ContactItem
import com.example.domain.model.ReminderPriority
import com.example.domain.model.SmartNumberMatch
import com.example.ui.components.ContactAvatar
import com.example.ui.components.PagedContactPickerList
import com.example.ui.theme.LocalADailerColors
import java.util.Calendar
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartNumberScannerDialog(
  initialText: String = "",
  contacts: List<ContactItem> = emptyList(),
  pagedPickerContacts: LazyPagingItems<ContactItem>? = null,
  pickerSearchQuery: String = "",
  onPickerSearchQueryChange: (String) -> Unit = {},
  extractNumbers: (String) -> List<SmartNumberMatch>,
  extractNumbersAsync: (suspend (String) -> List<SmartNumberMatch>)? = null,
  onDismiss: () -> Unit,
  onCall: (String, String?) -> Unit,
  onSendSms: (String) -> Unit,
  onUseInKeypad: (String) -> Unit,
  onCreateContact: (String) -> Unit,
  onAddToExistingContact: (contactId: String, number: String) -> Unit,
  onScheduleReminder: (contactName: String, number: String, scheduledAtMillis: Long, note: String, priority: ReminderPriority) -> Unit,
  onAssignSpeedDial: (slot: Int, displayName: String, number: String) -> Unit,
) {
  val clipboard = LocalClipboardManager.current
  var inputText by remember(initialText) { mutableStateOf(initialText) }
  var matches by remember(inputText, contacts) { mutableStateOf(extractNumbers(inputText)) }
  LaunchedEffect(inputText, extractNumbersAsync) {
    if (extractNumbersAsync != null) {
      matches = extractNumbersAsync(inputText)
    } else {
      matches = extractNumbers(inputText)
    }
  }

  var existingPickerNumber by remember { mutableStateOf<String?>(null) }
  var speedDialNumberTarget by remember { mutableStateOf<SmartNumberMatch?>(null) }
  var reminderTarget by remember { mutableStateOf<SmartNumberMatch?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Smart Number Recognition") },
    text = {
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = inputText,
          onValueChange = { inputText = it },
          label = { Text("Paste or enter text / numbers") },
          placeholder = { Text("e.g. Call 01712345678 or +880 1811-223344") },
          trailingIcon = {
            IconButton(onClick = {
              val clip = clipboard.getText()?.text.orEmpty()
              if (clip.isNotBlank()) inputText = clip
            }) {
              Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste clipboard")
            }
          },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth().testTag("smart_number_input"),
        )

        if (matches.isEmpty()) {
          Text(
            text =
              if (inputText.isBlank()) {
                "Supports Bangladesh (+8801X, 8801X, 01X operators 013–019) and international E.164 numbers."
              } else {
                "No valid phone numbers recognized in this text."
              },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().height(320.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            items(matches, key = { it.e164Normalized }) { match ->
              Card(
                shape = RoundedCornerShape(16.dp),
                colors =
                  CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                  ),
              ) {
                Column(
                  modifier = Modifier.fillMaxWidth().padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = match.displayFormatted,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                      )
                      Text(
                        text =
                          "${match.regionCode} • ${match.numberTypeLabel} • ${match.e164Normalized}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    Surface(
                      shape = RoundedCornerShape(8.dp),
                      color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                      Text(
                        text = if (match.isBangladeshNumber) "BD" else match.regionCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                      )
                    }
                  }

                  match.matchedContact?.let { existing ->
                    Text(
                      text = "Saved contact: ${existing.displayName}",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }

                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    AssistChip(
                      onClick = {
                        onCall(match.e164Normalized, match.matchedContact?.displayName)
                        onDismiss()
                      },
                      label = { Text("Call") },
                      leadingIcon = {
                        Icon(
                          Icons.Rounded.Call,
                          null,
                          tint = LocalADailerColors.current.callGreen,
                          modifier = Modifier.size(16.dp),
                        )
                      },
                    )
                    AssistChip(
                      onClick = {
                        onSendSms(match.e164Normalized)
                        onDismiss()
                      },
                      label = { Text("SMS") },
                      leadingIcon = {
                        Icon(
                          Icons.AutoMirrored.Rounded.Message,
                          null,
                          modifier = Modifier.size(16.dp),
                        )
                      },
                    )
                    AssistChip(
                      onClick = {
                        onUseInKeypad(match.e164Normalized)
                        onDismiss()
                      },
                      label = { Text("Keypad") },
                      leadingIcon = {
                        Icon(Icons.Rounded.Dialpad, null, modifier = Modifier.size(16.dp))
                      },
                    )
                    AssistChip(
                      onClick = { clipboard.setText(AnnotatedString(match.e164Normalized)) },
                      label = { Text("Copy") },
                      leadingIcon = {
                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                      },
                    )
                    if (match.matchedContact == null) {
                      AssistChip(
                        onClick = { onCreateContact(match.e164Normalized) },
                        label = { Text("Save New") },
                        leadingIcon = {
                          Icon(Icons.Rounded.PersonAdd, null, modifier = Modifier.size(16.dp))
                        },
                      )
                      AssistChip(
                        onClick = { existingPickerNumber = match.e164Normalized },
                        label = { Text("Add to Contact") },
                        leadingIcon = {
                          Icon(Icons.Rounded.PersonSearch, null, modifier = Modifier.size(16.dp))
                        },
                      )
                    }
                    AssistChip(
                      onClick = { reminderTarget = match },
                      label = { Text("Remind") },
                      leadingIcon = {
                        Icon(Icons.Rounded.AlarmAdd, null, modifier = Modifier.size(16.dp))
                      },
                    )
                    AssistChip(
                      onClick = { speedDialNumberTarget = match },
                      label = { Text("Speed Dial") },
                      leadingIcon = {
                        Icon(Icons.Rounded.Bolt, null, modifier = Modifier.size(16.dp))
                      },
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )

  existingPickerNumber?.let { rawNum ->
    ExistingContactPickerDialog(
      contacts = contacts,
      pagedPickerContacts = pagedPickerContacts,
      pickerSearchQuery = pickerSearchQuery,
      onPickerSearchQueryChange = onPickerSearchQueryChange,
      title = "Add $rawNum to Contact",
      onPick = { c ->
        onAddToExistingContact(c.id, rawNum)
        if (pagedPickerContacts != null) onPickerSearchQueryChange("")
        existingPickerNumber = null
      },
      onDismiss = {
        if (pagedPickerContacts != null) onPickerSearchQueryChange("")
        existingPickerNumber = null
      },
    )
  }

  speedDialNumberTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { speedDialNumberTarget = null },
      title = { Text("Assign Speed Dial") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Pick digit (1–9) for ${target.displayFormatted}:")
          for (row in listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              for (slot in row) {
                OutlinedButton(
                  onClick = {
                    onAssignSpeedDial(
                      slot,
                      target.matchedContact?.displayName ?: target.displayFormatted,
                      target.e164Normalized,
                    )
                    speedDialNumberTarget = null
                  },
                  modifier = Modifier.weight(1f),
                ) {
                  Text("$slot")
                }
              }
            }
          }
        }
      },
      confirmButton = {},
      dismissButton = {
        TextButton(onClick = { speedDialNumberTarget = null }) { Text("Cancel") }
      },
    )
  }

  reminderTarget?.let { target ->
    QuickCallbackReminderDialog(
      initialName = target.matchedContact?.displayName.orEmpty(),
      initialNumber = target.e164Normalized,
      onSave = { name, number, timeMillis, note, priority ->
        onScheduleReminder(name, number, timeMillis, note, priority)
        reminderTarget = null
      },
      onDismiss = { reminderTarget = null },
    )
  }
}

@Composable
fun ExistingContactPickerDialog(
  contacts: List<ContactItem> = emptyList(),
  pagedPickerContacts: LazyPagingItems<ContactItem>? = null,
  pickerSearchQuery: String = "",
  onPickerSearchQueryChange: (String) -> Unit = {},
  title: String,
  onPick: (ContactItem) -> Unit,
  onDismiss: () -> Unit,
) {
  var localSearch by remember { mutableStateOf("") }
  val activeQuery = if (pagedPickerContacts != null) pickerSearchQuery else localSearch
  val filtered =
    remember(contacts, localSearch, pagedPickerContacts) {
      if (pagedPickerContacts != null) emptyList()
      else {
        val q = localSearch.trim().lowercase()
        if (q.isEmpty()) contacts
        else contacts.filter { it.displayName.lowercase().contains(q) || it.primaryNumber.contains(q) }
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = activeQuery,
          onValueChange = {
            if (pagedPickerContacts != null) onPickerSearchQueryChange(it)
            else localSearch = it
          },
          placeholder = { Text("Search contacts") },
          leadingIcon = { Icon(Icons.Rounded.Search, null) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        PagedContactPickerList(
          pagedContacts = pagedPickerContacts,
          fallbackContacts = filtered,
          emptyMessage = "No matching contacts found.",
          modifier = Modifier.fillMaxWidth().height(260.dp),
        ) { contact ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onPick(contact) }
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            ContactAvatar(name = contact.displayName, photoUri = contact.photoUri, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column {
              Text(
                contact.displayName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                contact.primaryNumber,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun ContactGroupAssignDialog(
  contact: ContactItem,
  groups: List<ContactGroupEntity>,
  initialGroupIds: Set<Long>,
  onSave: (Set<Long>) -> Unit,
  onDismiss: () -> Unit,
) {
  var selectedIds by remember(contact.id, initialGroupIds) { mutableStateOf(initialGroupIds) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Groups for ${contact.displayName}") },
    text = {
      if (groups.isEmpty()) {
        Text("No groups available yet.")
      } else {
        LazyColumn(modifier = Modifier.fillMaxWidth().height(280.dp)) {
          items(groups, key = { it.id }) { group ->
            val checked = group.id in selectedIds
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(10.dp))
                  .clickable {
                    selectedIds = if (checked) selectedIds - group.id else selectedIds + group.id
                  }
                  .padding(vertical = 8.dp, horizontal = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector =
                  if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Spacer(Modifier.width(12.dp))
              Text(group.name, style = MaterialTheme.typography.bodyLarge)
            }
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = { onSave(selectedIds) }) { Text("Save Groups") }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickCallbackReminderDialog(
  initialName: String,
  initialNumber: String,
  initialNote: String = "",
  initialPriority: ReminderPriority = ReminderPriority.NORMAL,
  onSave: (contactName: String, phoneNumber: String, scheduledAtMillis: Long, note: String, priority: ReminderPriority) -> Unit,
  onDismiss: () -> Unit,
) {
  var nameInput by remember(initialName) { mutableStateOf(initialName) }
  var numberInput by remember(initialNumber) { mutableStateOf(initialNumber) }
  var noteInput by remember(initialNote) { mutableStateOf(initialNote) }
  var priority by remember(initialPriority) { mutableStateOf(initialPriority) }
  var selectedPresetIdx by remember { mutableStateOf(0) }

  val presets = remember {
    val now = System.currentTimeMillis()
    val tonight =
      Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 20)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
      }.timeInMillis
    val tomorrowMorning =
      Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 9)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
      }.timeInMillis

    listOf(
      "In 15 min" to (now + TimeUnit.MINUTES.toMillis(15)),
      "In 30 min" to (now + TimeUnit.MINUTES.toMillis(30)),
      "In 1 hour" to (now + TimeUnit.HOURS.toMillis(1)),
      "Tonight 8 PM" to tonight,
      "Tomorrow 9 AM" to tomorrowMorning,
    )
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Schedule Call Back") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          label = { Text("Contact / Label") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = numberInput,
          onValueChange = { numberInput = it },
          label = { Text("Phone Number") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Text("When", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          presets.forEachIndexed { idx, (label, _) ->
            FilterChip(
              selected = selectedPresetIdx == idx,
              onClick = { selectedPresetIdx = idx },
              label = { Text(label) },
            )
          }
        }
        Text("Priority", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ReminderPriority.entries.forEach { p ->
            FilterChip(
              selected = priority == p,
              onClick = { priority = p },
              label = { Text(p.label) },
            )
          }
        }
        OutlinedTextField(
          value = noteInput,
          onValueChange = { noteInput = it },
          label = { Text("Note (optional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        enabled = numberInput.any { it.isDigit() },
        onClick = {
          val targetMillis = presets[selectedPresetIdx].second
          onSave(nameInput, numberInput, targetMillis, noteInput, priority)
        },
      ) {
        Text("Schedule")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
