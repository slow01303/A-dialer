package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.example.data.local.SpeedDialEntity
import com.example.domain.model.ContactItem
import com.example.ui.components.ContactAvatar
import com.example.ui.components.PagedContactPickerList
import com.example.ui.theme.LocalADailerColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.util.PhoneNumberUtilsEx

@Composable
fun SpeedDialScreen(
  speedDials: List<SpeedDialEntity>,
  contacts: List<ContactItem> = emptyList(),
  pagedPickerContacts: LazyPagingItems<ContactItem>? = null,
  pickerSearchQuery: String = "",
  onPickerSearchQueryChange: (String) -> Unit = {},
  existingContactIds: Set<String>? = null,
  onLookupContact: (suspend (String) -> ContactItem?)? = null,
  contactsLoaded: Boolean = false,
  hasContactsPermission: Boolean = true,
  onCallSlot: (Int) -> Unit,
  onAssignContact: (slot: Int, contact: ContactItem, phoneNumber: String) -> Unit,
  onRemoveSlot: (Int) -> Unit,
  onRequestContactsPermission: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var assignSheetInitialSlot by remember { mutableStateOf<Int?>(null) }
  var assignSheetEditEntry by remember { mutableStateOf<SpeedDialEntity?>(null) }
  var removeConfirmTarget by remember { mutableStateOf<SpeedDialEntity?>(null) }

  val slotsMap = remember(speedDials) { speedDials.associateBy { it.slot } }
  val contactsById =
    remember(contacts, existingContactIds) {
      if (existingContactIds != null) emptyMap() else contacts.associateBy { it.id }
    }

  fun isEntryContactDeleted(entry: SpeedDialEntity?): Boolean {
    if (entry?.contactId == null) return false
    if (!contactsLoaded || !hasContactsPermission) return false
    return if (existingContactIds != null) {
      !existingContactIds.contains(entry.contactId)
    } else {
      !contactsById.containsKey(entry.contactId)
    }
  }

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
  ) {
    // Header + Prominent "+ Add Speed Dial" Button
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
        Text(
          text = "Speed Dial (1–9)",
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "Long-press 1–9 on Keypad or tap a slot below",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Button(
        onClick = {
          val firstAvailable = (1..9).firstOrNull { slot ->
            val e = slotsMap[slot]
            e == null || isEntryContactDeleted(e)
          } ?: 1
          assignSheetEditEntry = null
          assignSheetInitialSlot = firstAvailable
        },
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier.testTag("add_speed_dial_button"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
          text = "Add Speed Dial",
          maxLines = 1,
          softWrap = false,
        )
      }
    }

    Spacer(Modifier.height(6.dp))

    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
      val isWide = maxWidth >= 600.dp

      if (isWide) {
        val rows = (1..9).chunked(2)
        LazyColumn(
          modifier = Modifier.fillMaxSize().testTag("speed_dial_slots_list"),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        ) {
          items(rows) { rowSlots ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              rowSlots.forEach { slot ->
                val assigned = slotsMap[slot]
                val deleted = isEntryContactDeleted(assigned)
                SpeedDialSlotCard(
                  slot = slot,
                  assigned = assigned,
                  isDeletedContact = deleted,
                  onAssign = {
                    assignSheetEditEntry = if (deleted) null else assigned
                    assignSheetInitialSlot = slot
                  },
                  onCall = { onCallSlot(slot) },
                  onEdit = {
                    assignSheetEditEntry = assigned
                    assignSheetInitialSlot = slot
                  },
                  onRemove = { if (assigned != null) removeConfirmTarget = assigned },
                  modifier = Modifier.weight(1f),
                )
              }
              if (rowSlots.size == 1) {
                Spacer(Modifier.weight(1f))
              }
            }
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize().testTag("speed_dial_slots_list"),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        ) {
          items((1..9).toList(), key = { it }) { slot ->
            val assigned = slotsMap[slot]
            val deleted = isEntryContactDeleted(assigned)
            SpeedDialSlotCard(
              slot = slot,
              assigned = assigned,
              isDeletedContact = deleted,
              onAssign = {
                assignSheetEditEntry = if (deleted) null else assigned
                assignSheetInitialSlot = slot
              },
              onCall = { onCallSlot(slot) },
              onEdit = {
                assignSheetEditEntry = assigned
                assignSheetInitialSlot = slot
              },
              onRemove = { if (assigned != null) removeConfirmTarget = assigned },
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }
    }
  }

  assignSheetInitialSlot?.let { targetSlot ->
    SpeedDialAssignmentSheet(
      initialSlot = targetSlot,
      existingEditEntry = assignSheetEditEntry,
      speedDials = speedDials,
      contacts = contacts,
      pagedPickerContacts = pagedPickerContacts,
      pickerSearchQuery = pickerSearchQuery,
      onPickerSearchQueryChange = onPickerSearchQueryChange,
      onLookupContact = onLookupContact,
      hasContactsPermission = hasContactsPermission,
      onAssign = { chosenSlot, contact, number ->
        onAssignContact(chosenSlot, contact, number)
        assignSheetInitialSlot = null
        assignSheetEditEntry = null
      },
      onRequestContactsPermission = onRequestContactsPermission,
      onDismiss = {
        assignSheetInitialSlot = null
        assignSheetEditEntry = null
      },
    )
  }

  removeConfirmTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { removeConfirmTarget = null },
      title = { Text("Remove Speed Dial #${target.slot}?") },
      text = {
        Text(
          "Remove \"${target.displayName}\" (${PhoneNumberUtilsEx.formatDisplayNumber(target.phoneNumber)}) from Speed Dial #${target.slot}? Your contact will not be deleted."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onRemoveSlot(target.slot)
            removeConfirmTarget = null
          },
          modifier = Modifier.testTag("confirm_remove_speed_dial_button"),
        ) {
          Text("Remove")
        }
      },
      dismissButton = {
        TextButton(onClick = { removeConfirmTarget = null }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun SpeedDialSlotCard(
  slot: Int,
  assigned: SpeedDialEntity?,
  isDeletedContact: Boolean,
  onAssign: () -> Unit,
  onCall: () -> Unit,
  onEdit: () -> Unit,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalADailerColors.current
  val showAsEmpty = assigned == null || isDeletedContact

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface,
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (showAsEmpty) MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
          else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
      ),
    tonalElevation = if (showAsEmpty) 0.dp else 1.dp,
    modifier =
      modifier
        .clip(RoundedCornerShape(18.dp))
        .clickable {
          if (showAsEmpty) onAssign() else onCall()
        }
        .testTag("speed_dial_slot_$slot"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Slot Number Badge
      Surface(
        shape = CircleShape,
        color =
          if (showAsEmpty) MaterialTheme.colorScheme.surfaceVariant
          else MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(34.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Text(
            text = "$slot",
            fontFamily = SpaceGroteskFontFamily,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color =
              if (showAsEmpty) MaterialTheme.colorScheme.onSurfaceVariant
              else MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }

      Spacer(Modifier.width(12.dp))

      if (showAsEmpty) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Assign Contact",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              when {
                isDeletedContact && assigned != null ->
                  "Previous contact (${assigned.displayName}) is unavailable"
                slot == 1 -> "Empty • Assign contact or long-press 1 on Keypad"
                else -> "Empty • Tap + to assign a contact"
              },
            style = MaterialTheme.typography.bodyMedium,
            color =
              if (isDeletedContact) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        if (isDeletedContact && assigned != null) {
          IconButton(
            onClick = onRemove,
            modifier = Modifier.size(44.dp).testTag("speed_dial_remove_slot_$slot"),
          ) {
            Icon(
              imageVector = Icons.Rounded.PersonOff,
              contentDescription = "Clear unavailable contact in slot $slot",
              tint = MaterialTheme.colorScheme.error,
            )
          }
        }

        Surface(
          onClick = onAssign,
          shape = CircleShape,
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.size(44.dp).testTag("speed_dial_add_slot_$slot"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = "Assign contact to slot $slot",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }
      } else if (assigned != null) {
        ContactAvatar(name = assigned.displayName, photoUri = assigned.photoUri, size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = assigned.displayName,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = PhoneNumberUtilsEx.formatDisplayNumber(assigned.phoneNumber),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onCall,
          modifier = Modifier.size(44.dp).testTag("speed_dial_call_slot_$slot"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Call,
            contentDescription = "Call ${assigned.displayName}",
            tint = semantic.callGreen,
          )
        }
        IconButton(
          onClick = onEdit,
          modifier = Modifier.size(44.dp).testTag("speed_dial_edit_slot_$slot"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Edit,
            contentDescription = "Edit Speed Dial #$slot",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onRemove,
          modifier = Modifier.size(44.dp).testTag("speed_dial_remove_slot_$slot"),
        ) {
          Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = "Remove Speed Dial #$slot",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

private enum class SpeedDialAssignStep {
  PICK_CONTACT,
  PICK_NUMBER_AND_SLOT,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedDialAssignmentSheet(
  initialSlot: Int,
  existingEditEntry: SpeedDialEntity? = null,
  speedDials: List<SpeedDialEntity>,
  contacts: List<ContactItem> = emptyList(),
  pagedPickerContacts: LazyPagingItems<ContactItem>? = null,
  pickerSearchQuery: String = "",
  onPickerSearchQueryChange: (String) -> Unit = {},
  onLookupContact: (suspend (String) -> ContactItem?)? = null,
  hasContactsPermission: Boolean = true,
  onAssign: (slot: Int, contact: ContactItem, phoneNumber: String) -> Unit,
  onRequestContactsPermission: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  val initialMatchedContact =
    remember(existingEditEntry, contacts) {
      existingEditEntry?.contactId?.let { cid -> contacts.firstOrNull { it.id == cid } }
    }

  var step by remember {
    mutableStateOf(
      if (initialMatchedContact != null || existingEditEntry != null)
        SpeedDialAssignStep.PICK_NUMBER_AND_SLOT
      else SpeedDialAssignStep.PICK_CONTACT
    )
  }
  var localSearchQuery by remember { mutableStateOf("") }
  val activeQuery = if (pagedPickerContacts != null) pickerSearchQuery else localSearchQuery

  var selectedContact by remember {
    mutableStateOf(
      initialMatchedContact
        ?: existingEditEntry?.let { entry ->
          ContactItem(
            id = entry.contactId ?: "sd_${entry.slot}",
            lookupKey = entry.contactId ?: "",
            displayName = entry.displayName,
            primaryNumber = entry.phoneNumber,
            allNumbers =
              listOf(
                com.example.domain.model.PhoneNumberEntry(
                  number = entry.phoneNumber,
                  normalizedNumber = PhoneNumberUtilsEx.normalize(entry.phoneNumber),
                  label = "Saved",
                )
              ),
            photoUri = entry.photoUri,
          )
        }
    )
  }

  LaunchedEffect(existingEditEntry?.contactId) {
    val cid = existingEditEntry?.contactId
    if (cid != null && initialMatchedContact == null && onLookupContact != null) {
      onLookupContact(cid)?.let { hydrated -> selectedContact = hydrated }
    }
  }

  var selectedNumber by remember {
    mutableStateOf(
      existingEditEntry?.phoneNumber
        ?: initialMatchedContact?.primaryNumber.orEmpty()
    )
  }
  var selectedSlot by remember { mutableIntStateOf(initialSlot.coerceIn(1, 9)) }
  var allowDuplicateOverride by remember { mutableStateOf(false) }

  val slotsMap = remember(speedDials) { speedDials.associateBy { it.slot } }

  val filteredContacts =
    remember(contacts, localSearchQuery, pagedPickerContacts) {
      if (pagedPickerContacts != null) emptyList()
      else {
        val q = localSearchQuery.trim().lowercase()
        val digits = localSearchQuery.filter { it.isDigit() }
        if (q.isEmpty()) contacts
        else {
          contacts.filter { c ->
            c.displayName.lowercase().contains(q) ||
              c.primaryNumber.lowercase().contains(q) ||
              (digits.isNotEmpty() && c.allNumbers.any { it.normalizedNumber.contains(digits) })
          }
        }
      }
    }

  ModalBottomSheet(
    onDismissRequest = {
      if (pagedPickerContacts != null) onPickerSearchQueryChange("")
      onDismiss()
    },
    modifier = Modifier.testTag("speed_dial_assign_sheet"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp),
    ) {
      when (step) {
        SpeedDialAssignStep.PICK_CONTACT -> {
          Text(
            text =
              if (existingEditEntry != null) "Change Contact for Slot #$selectedSlot"
              else "Add Speed Dial Contact",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(bottom = 8.dp),
          )
          OutlinedTextField(
            value = activeQuery,
            onValueChange = {
              if (pagedPickerContacts != null) onPickerSearchQueryChange(it)
              else localSearchQuery = it
            },
            placeholder = { Text("Search by name or phone number") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("speed_dial_contact_search"),
          )
          Spacer(Modifier.height(10.dp))

          if (!hasContactsPermission) {
            Text(
              text = "Grant Contacts access to select from your saved contacts.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(vertical = 10.dp),
            )
            Button(
              onClick = {
                onDismiss()
                onRequestContactsPermission()
              },
            ) {
              Text("Grant Contacts Access")
            }
          } else {
            PagedContactPickerList(
              pagedContacts = pagedPickerContacts,
              fallbackContacts = filteredContacts,
              emptyMessage =
                if (activeQuery.isBlank()) "No contacts found on your device."
                else "No contacts match \"$activeQuery\".",
              modifier = Modifier.fillMaxWidth().height(360.dp),
            ) { contact ->
              val distinctNumbers =
                remember(contact.allNumbers) {
                  contact.allNumbers.distinctBy { it.normalizedNumber.ifBlank { it.number } }
                }
              val alreadyInSlot =
                speedDials.firstOrNull {
                  it.contactId == contact.id ||
                    PhoneNumberUtilsEx.normalize(it.phoneNumber) ==
                      PhoneNumberUtilsEx.normalize(contact.primaryNumber)
                }

              Surface(
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                      selectedContact = contact
                      selectedNumber =
                        distinctNumbers.firstOrNull()?.number ?: contact.primaryNumber
                      allowDuplicateOverride = false
                      step = SpeedDialAssignStep.PICK_NUMBER_AND_SLOT
                    }
                    .testTag("speed_dial_picker_contact_${contact.id}"),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  ContactAvatar(
                    name = contact.displayName,
                    photoUri = contact.photoUri,
                    size = 42.dp,
                  )
                  Spacer(Modifier.width(12.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = contact.displayName,
                      style = MaterialTheme.typography.titleMedium,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = PhoneNumberUtilsEx.formatDisplayNumber(contact.primaryNumber),
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  if (distinctNumbers.size > 1) {
                    Surface(
                      shape = RoundedCornerShape(8.dp),
                      color = MaterialTheme.colorScheme.secondaryContainer,
                      modifier = Modifier.padding(end = 6.dp),
                    ) {
                      Text(
                        text = "${distinctNumbers.size} nos",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                      )
                    }
                  }
                  if (alreadyInSlot != null) {
                    Surface(
                      shape = RoundedCornerShape(8.dp),
                      color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                      Text(
                        text = "Slot #${alreadyInSlot.slot}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                      )
                    }
                  } else {
                    Icon(
                      imageVector = Icons.Rounded.Add,
                      contentDescription = "Select ${contact.displayName}",
                      tint = MaterialTheme.colorScheme.primary,
                    )
                  }
                }
              }
            }
          }
        }

        SpeedDialAssignStep.PICK_NUMBER_AND_SLOT -> {
          val contact = selectedContact
          if (contact == null) {
            step = SpeedDialAssignStep.PICK_CONTACT
          } else {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            val distinctNumbers =
              remember(contact.allNumbers, contact.primaryNumber) {
                contact.allNumbers
                  .distinctBy { it.normalizedNumber.ifBlank { it.number } }
                  .ifEmpty {
                    listOf(
                      com.example.domain.model.PhoneNumberEntry(
                        number = contact.primaryNumber,
                        normalizedNumber = PhoneNumberUtilsEx.normalize(contact.primaryNumber),
                        label = "Mobile",
                      )
                    )
                  }
              }

            Row(
              modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(
                onClick = { step = SpeedDialAssignStep.PICK_CONTACT },
                modifier = Modifier.size(40.dp),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                  contentDescription = "Change contact",
                )
              }
              Spacer(Modifier.width(4.dp))
              ContactAvatar(name = contact.displayName, photoUri = contact.photoUri, size = 38.dp)
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = contact.displayName,
                  style = MaterialTheme.typography.titleMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "Choose number and slot",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              TextButton(onClick = { step = SpeedDialAssignStep.PICK_CONTACT }) {
                Text("Change")
              }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

            // Number selector (especially important for multi-number contacts)
            Text(
              text =
                if (distinctNumbers.size > 1) "Select Phone Number (${distinctNumbers.size} available)"
                else "Selected Phone Number",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(bottom = 4.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              distinctNumbers.forEachIndexed { idx, entry ->
                val isSelectedNum = selectedNumber == entry.number
                Surface(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clip(RoundedCornerShape(12.dp))
                      .clickable {
                        selectedNumber = entry.number
                        allowDuplicateOverride = false
                      }
                      .testTag("speed_dial_number_option_$idx"),
                  color =
                    if (isSelectedNum) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    RadioButton(
                      selected = isSelectedNum,
                      onClick = {
                        selectedNumber = entry.number
                        allowDuplicateOverride = false
                      },
                    )
                    Spacer(Modifier.width(6.dp))
                    Column {
                      Text(
                        text = PhoneNumberUtilsEx.formatDisplayNumber(entry.number),
                        style = MaterialTheme.typography.titleSmall,
                      )
                      Text(
                        text = entry.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }

            Spacer(Modifier.height(10.dp))

            // Slot Grid Selector (1..9)
            Text(
              text = "Select Speed Dial Slot (1–9)",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(bottom = 6.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              for (rowSlots in listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  for (slot in rowSlots) {
                    val occupied = slotsMap[slot]
                    val isChosen = selectedSlot == slot
                    Surface(
                      modifier =
                        Modifier.weight(1f)
                          .height(54.dp)
                          .clip(RoundedCornerShape(12.dp))
                          .clickable { selectedSlot = slot }
                          .testTag("speed_dial_choose_slot_$slot"),
                      color =
                        when {
                          isChosen -> MaterialTheme.colorScheme.primary
                          occupied != null -> MaterialTheme.colorScheme.secondaryContainer
                          else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        },
                      border =
                        if (isChosen) null
                        else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    ) {
                      Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                      ) {
                        Text(
                          text = "$slot",
                          style = MaterialTheme.typography.titleSmall,
                          fontWeight = FontWeight.Bold,
                          color =
                            if (isChosen) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                          text = occupied?.displayName ?: "Empty",
                          style = MaterialTheme.typography.labelSmall,
                          color =
                            if (isChosen) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                }
              }
            }

            // Duplicate assignment warning check
            val chosenNorm = PhoneNumberUtilsEx.normalize(selectedNumber)
            val duplicateOtherSlot =
              speedDials.firstOrNull { sd ->
                sd.slot != selectedSlot &&
                  ((sd.contactId != null && sd.contactId == contact.id) ||
                    (chosenNorm.isNotEmpty() &&
                      PhoneNumberUtilsEx.normalize(sd.phoneNumber) == chosenNorm))
              }
            val replacingExistingSlot = slotsMap[selectedSlot]?.takeIf {
              existingEditEntry?.slot != selectedSlot || it.contactId != contact.id
            }

            if (duplicateOtherSlot != null) {
              Spacer(Modifier.height(10.dp))
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Icon(
                      Icons.Rounded.WarningAmber,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.error,
                      modifier = Modifier.size(18.dp),
                    )
                    Text(
                      text =
                        "${contact.displayName} is already assigned to Slot #${duplicateOtherSlot.slot}.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onErrorContainer,
                      modifier = Modifier.weight(1f),
                    )
                  }
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                      Modifier.fillMaxWidth()
                        .clickable { allowDuplicateOverride = !allowDuplicateOverride }
                        .padding(top = 4.dp),
                  ) {
                    Checkbox(
                      checked = allowDuplicateOverride,
                      onCheckedChange = { allowDuplicateOverride = it },
                    )
                    Text(
                      text = "Allow assigning duplicate to Slot #$selectedSlot",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                  }
                }
              }
            } else if (replacingExistingSlot != null && existingEditEntry == null) {
              Spacer(Modifier.height(8.dp))
              Text(
                text = "Slot #$selectedSlot currently has ${replacingExistingSlot.displayName} and will be replaced.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            Spacer(Modifier.height(14.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
              ) {
                Text("Cancel")
              }
              Button(
                enabled = selectedNumber.isNotBlank() && (duplicateOtherSlot == null || allowDuplicateOverride),
                onClick = { onAssign(selectedSlot, contact, selectedNumber) },
                modifier = Modifier.weight(1f).testTag("speed_dial_confirm_assign_button"),
              ) {
                Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Assign #$selectedSlot")
              }
            }
            }
          }
        }
      }
    }
  }
}
