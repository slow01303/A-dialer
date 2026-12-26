package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.example.data.local.CallBackReminderEntity
import com.example.domain.model.ContactItem
import com.example.domain.model.ReminderPriority
import com.example.domain.model.ReminderStatus
import com.example.ui.theme.LocalADailerColors
import com.example.util.PhoneNumberUtilsEx
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
  reminders: List<CallBackReminderEntity>,
  contacts: List<ContactItem> = emptyList(),
  pagedPickerContacts: LazyPagingItems<ContactItem>? = null,
  pickerSearchQuery: String = "",
  onPickerSearchQueryChange: (String) -> Unit = {},
  onScheduleReminder: (
    existingId: Long,
    contactName: String,
    phoneNumber: String,
    scheduledAtMillis: Long,
    note: String,
    priority: ReminderPriority,
  ) -> Unit,
  onSnooze: (Long) -> Unit,
  onMarkCompleted: (Long) -> Unit,
  onDelete: (Long) -> Unit,
  onCall: (String, String?) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  var showEditorDialog by remember { mutableStateOf(false) }
  var editingReminder by remember { mutableStateOf<CallBackReminderEntity?>(null) }

  val now = System.currentTimeMillis()
  val upcoming = remember(reminders, now) {
    reminders.filter { it.status != ReminderStatus.COMPLETED.name && it.scheduledAtMillis >= now }
  }
  val overdue = remember(reminders, now) {
    reminders.filter { it.status != ReminderStatus.COMPLETED.name && it.scheduledAtMillis < now }
  }
  val completed = remember(reminders) {
    reminders.filter { it.status == ReminderStatus.COMPLETED.name }.sortedByDescending { it.completedAtMillis ?: 0L }
  }

  val displayed =
    when (selectedTab) {
      0 -> upcoming
      1 -> overdue
      else -> completed
    }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      TopAppBar(
        title = { Text("Call Back Reminders") },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("reminders_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
          }
        },
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = {
          editingReminder = null
          showEditorDialog = true
        },
        modifier = Modifier.testTag("add_reminder_fab"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = "Schedule callback reminder")
      }
    },
  ) { innerPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      TabRow(selectedTabIndex = selectedTab) {
        Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Upcoming (${upcoming.size})") })
        Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Overdue (${overdue.size})") })
        Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Done (${completed.size})") })
      }

      if (displayed.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Alarm, null, modifier = Modifier.size(54.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            Text(
              text =
                when (selectedTab) {
                  0 -> "No upcoming callback reminders"
                  1 -> "No overdue reminders"
                  else -> "No completed reminders yet"
                },
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(displayed, key = { it.id }) { item ->
            ReminderCard(
              item = item,
              isOverdue = selectedTab == 1,
              isCompleted = selectedTab == 2,
              onCall = { onCall(item.phoneNumber, item.contactName) },
              onSnooze = { onSnooze(item.id) },
              onComplete = { onMarkCompleted(item.id) },
              onEdit = {
                editingReminder = item
                showEditorDialog = true
              },
              onDelete = { onDelete(item.id) },
            )
          }
        }
      }
    }
  }

  if (showEditorDialog) {
    FullReminderEditorDialog(
      existing = editingReminder,
      contacts = contacts,
      pagedPickerContacts = pagedPickerContacts,
      pickerSearchQuery = pickerSearchQuery,
      onPickerSearchQueryChange = onPickerSearchQueryChange,
      onSave = { id, name, number, timeMs, note, priority ->
        onScheduleReminder(id, name, number, timeMs, note, priority)
        showEditorDialog = false
      },
      onDismiss = { showEditorDialog = false },
    )
  }
}

@Composable
private fun ReminderCard(
  item: CallBackReminderEntity,
  isOverdue: Boolean,
  isCompleted: Boolean,
  onCall: () -> Unit,
  onSnooze: () -> Unit,
  onComplete: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val dateFmt = remember { SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()) }
  val priorityColor =
    when (item.priority) {
      ReminderPriority.HIGH.name -> MaterialTheme.colorScheme.error
      ReminderPriority.LOW.name -> MaterialTheme.colorScheme.secondary
      else -> MaterialTheme.colorScheme.primary
    }

  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = item.contactName,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = PhoneNumberUtilsEx.formatDisplayNumber(item.phoneNumber),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Surface(shape = RoundedCornerShape(8.dp), color = priorityColor.copy(alpha = 0.14f)) {
          Text(
            text = item.priority.lowercase().replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.labelSmall,
            color = priorityColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      Text(
        text = dateFmt.format(Date(item.scheduledAtMillis)) + if (isOverdue) " (Overdue)" else "",
        style = MaterialTheme.typography.labelLarge,
        color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
      )

      if (item.note.isNotBlank()) {
        Text(
          text = item.note,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (!isCompleted) {
          IconButton(onClick = onCall) {
            Icon(Icons.Rounded.Call, contentDescription = "Call now", tint = LocalADailerColors.current.callGreen)
          }
          IconButton(onClick = onSnooze) {
            Icon(Icons.Rounded.Snooze, contentDescription = "Snooze 15 min")
          }
          IconButton(onClick = onComplete) {
            Icon(Icons.Rounded.CheckCircleOutline, contentDescription = "Mark completed", tint = MaterialTheme.colorScheme.primary)
          }
          IconButton(onClick = onEdit) {
            Icon(Icons.Rounded.Edit, contentDescription = "Edit reminder")
          }
        }
        IconButton(onClick = onDelete) {
          Icon(Icons.Rounded.Delete, contentDescription = "Delete reminder", tint = MaterialTheme.colorScheme.error)
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FullReminderEditorDialog(
  existing: CallBackReminderEntity?,
  contacts: List<ContactItem>,
  pagedPickerContacts: LazyPagingItems<ContactItem>?,
  pickerSearchQuery: String,
  onPickerSearchQueryChange: (String) -> Unit,
  onSave: (Long, String, String, Long, String, ReminderPriority) -> Unit,
  onDismiss: () -> Unit,
) {
  var nameInput by remember(existing) { mutableStateOf(existing?.contactName.orEmpty()) }
  var numberInput by remember(existing) { mutableStateOf(existing?.phoneNumber.orEmpty()) }
  var noteInput by remember(existing) { mutableStateOf(existing?.note.orEmpty()) }
  var priority by remember(existing) {
    mutableStateOf(
      existing?.priority?.let { runCatching { ReminderPriority.valueOf(it) }.getOrNull() }
        ?: ReminderPriority.NORMAL
    )
  }
  var scheduledMillis by remember(existing) {
    mutableLongStateOf(
      existing?.scheduledAtMillis ?: (System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(30))
    )
  }
  var showContactPicker by remember { mutableStateOf(false) }
  var showDatePicker by remember { mutableStateOf(false) }
  var showTimePicker by remember { mutableStateOf(false) }
  val dateFmt = remember { SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (existing == null) "New Call Back Reminder" else "Edit Reminder") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          label = { Text("Name / Label") },
          trailingIcon = {
            IconButton(onClick = { showContactPicker = true }) {
              Icon(Icons.Rounded.PersonSearch, contentDescription = "Pick contact")
            }
          },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = numberInput,
          onValueChange = { numberInput = it },
          label = { Text("Phone Number") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("reminder_number_input"),
        )
        Text("Quick Presets", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          listOf(15 to "15m", 30 to "30m", 60 to "1h").forEach { (mins, label) ->
            OutlinedButton(
              onClick = {
                scheduledMillis = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(mins.toLong())
              },
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
              Text(label)
            }
          }
          OutlinedButton(
            onClick = { showDatePicker = true },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text("Custom Date & Time")
          }
        }
        Text(
          text = "Scheduled: ${dateFmt.format(Date(scheduledMillis))}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          ReminderPriority.entries.forEach { p ->
            FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p.label) })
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
          onSave(existing?.id ?: 0L, nameInput, numberInput, scheduledMillis, noteInput, priority)
        },
        modifier = Modifier.testTag("save_reminder_button"),
      ) {
        Text("Save")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )

  if (showContactPicker) {
    ExistingContactPickerDialog(
      contacts = contacts,
      pagedPickerContacts = pagedPickerContacts,
      pickerSearchQuery = pickerSearchQuery,
      onPickerSearchQueryChange = onPickerSearchQueryChange,
      title = "Select Contact",
      onPick = { c ->
        nameInput = c.displayName
        numberInput = c.primaryNumber
        if (pagedPickerContacts != null) onPickerSearchQueryChange("")
        showContactPicker = false
      },
      onDismiss = {
        if (pagedPickerContacts != null) onPickerSearchQueryChange("")
        showContactPicker = false
      },
    )
  }

  if (showDatePicker) {
    val dpState = rememberDatePickerState(initialSelectedDateMillis = scheduledMillis)
    DatePickerDialog(
      onDismissRequest = { showDatePicker = false },
      confirmButton = {
        Button(onClick = {
          dpState.selectedDateMillis?.let { chosenDate ->
            val oldCal = Calendar.getInstance().apply { timeInMillis = scheduledMillis }
            val newCal = Calendar.getInstance().apply { timeInMillis = chosenDate }
            newCal.set(Calendar.HOUR_OF_DAY, oldCal.get(Calendar.HOUR_OF_DAY))
            newCal.set(Calendar.MINUTE, oldCal.get(Calendar.MINUTE))
            scheduledMillis = newCal.timeInMillis
          }
          showDatePicker = false
          showTimePicker = true
        }) { Text("Next") }
      },
      dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
    ) {
      DatePicker(state = dpState)
    }
  }

  if (showTimePicker) {
    val cal = Calendar.getInstance().apply { timeInMillis = scheduledMillis }
    val tpState = rememberTimePickerState(
      initialHour = cal.get(Calendar.HOUR_OF_DAY),
      initialMinute = cal.get(Calendar.MINUTE),
    )
    AlertDialog(
      onDismissRequest = { showTimePicker = false },
      title = { Text("Select Time") },
      text = { TimePicker(state = tpState) },
      confirmButton = {
        Button(onClick = {
          cal.set(Calendar.HOUR_OF_DAY, tpState.hour)
          cal.set(Calendar.MINUTE, tpState.minute)
          cal.set(Calendar.SECOND, 0)
          scheduledMillis = cal.timeInMillis
          showTimePicker = false
        }) { Text("Set Time") }
      },
      dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } },
    )
  }
}
