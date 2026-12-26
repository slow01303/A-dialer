package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Emergency
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.example.data.groups.ContactGroupRepository
import com.example.data.groups.ResolvedGroupMember
import com.example.data.local.ContactGroupEntity
import com.example.data.local.ContactGroupMemberEntity
import com.example.domain.model.CallLogEntry
import com.example.domain.model.ContactItem
import com.example.domain.model.GroupSortOrder
import com.example.ui.components.ContactAvatar
import com.example.ui.components.PagedContactPickerList
import com.example.ui.theme.LocalADailerColors
import com.example.util.PhoneNumberUtilsEx

@Composable
fun GroupsScreen(
  groups: List<ContactGroupEntity>,
  allMembers: List<ContactGroupMemberEntity>,
  contacts: List<ContactItem> = emptyList(),
  resolvedGroupContacts: Map<String, ContactItem>? = null,
  pagedPickerContacts: LazyPagingItems<ContactItem>? = null,
  pickerSearchQuery: String = "",
  onPickerSearchQueryChange: (String) -> Unit = {},
  callLog: List<CallLogEntry>,
  groupSortOrder: GroupSortOrder,
  onSortOrderChange: (GroupSortOrder) -> Unit,
  onCreateGroup: (name: String, colorHex: Long, iconName: String) -> Unit,
  onRenameGroup: (group: ContactGroupEntity, newName: String, colorHex: Long, iconName: String) -> Unit,
  onDeleteGroup: (ContactGroupEntity) -> Unit,
  onAddContactsToGroup: (groupId: Long, contacts: List<ContactItem>) -> Unit,
  onRemoveContactFromGroup: (groupId: Long, contactId: String) -> Unit,
  onCallNumber: (String, String?) -> Unit,
  onSendSms: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedGroupId by remember { mutableStateOf<Long?>(null) }
  var showCreateDialog by remember { mutableStateOf(false) }
  var editTarget by remember { mutableStateOf<ContactGroupEntity?>(null) }
  var deleteTarget by remember { mutableStateOf<ContactGroupEntity?>(null) }
  var addMembersTargetGroup by remember { mutableStateOf<ContactGroupEntity?>(null) }

  val selectedGroup = remember(groups, selectedGroupId) {
    groups.firstOrNull { it.id == selectedGroupId }
  }

  if (selectedGroup != null) {
    BackHandler { selectedGroupId = null }
    GroupDetailView(
      group = selectedGroup,
      allMembers = allMembers,
      contacts = contacts,
      resolvedGroupContacts = resolvedGroupContacts,
      callLog = callLog,
      sortOrder = groupSortOrder,
      onSortOrderChange = onSortOrderChange,
      onBack = { selectedGroupId = null },
      onEditGroup = { editTarget = selectedGroup },
      onAddMembers = { addMembersTargetGroup = selectedGroup },
      onRemoveMember = { cid -> onRemoveContactFromGroup(selectedGroup.id, cid) },
      onCall = onCallNumber,
      onSms = onSendSms,
      modifier = modifier,
    )
  } else {
    val memberCounts =
      remember(allMembers) { allMembers.groupingBy { it.groupId }.eachCount() }

    Scaffold(
      modifier = modifier.fillMaxSize(),
      floatingActionButton = {
        FloatingActionButton(
          onClick = { showCreateDialog = true },
          modifier = Modifier.testTag("create_group_fab"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = "Create group")
        }
      },
    ) { innerPadding ->
      Column(
        modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp),
      ) {
        Text(
          text = "Contact Groups",
          style = MaterialTheme.typography.headlineMedium,
          modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
        )
        Text(
          text = "${groups.size} groups • Deleting a group keeps your contacts untouched",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(bottom = 12.dp),
        )

        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(bottom = 88.dp),
        ) {
          items(groups, key = { it.id }) { group ->
            val count = memberCounts[group.id] ?: 0
            val accent = Color(group.colorHex)
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(18.dp))
                  .clickable { selectedGroupId = group.id }
                  .testTag("group_card_${group.name.lowercase()}"),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Surface(
                  modifier = Modifier.size(46.dp),
                  shape = CircleShape,
                  color = accent.copy(alpha = 0.16f),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(
                      imageVector = resolveGroupIcon(group.iconName),
                      contentDescription = null,
                      tint = accent,
                      modifier = Modifier.size(24.dp),
                    )
                  }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = group.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = if (count == 1) "1 contact" else "$count contacts",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                IconButton(onClick = { addMembersTargetGroup = group }) {
                  Icon(Icons.Rounded.PersonAdd, contentDescription = "Add contacts to ${group.name}")
                }
                IconButton(onClick = { editTarget = group }) {
                  Icon(Icons.Rounded.Edit, contentDescription = "Rename ${group.name}")
                }
                IconButton(onClick = { deleteTarget = group }) {
                  Icon(
                    Icons.Rounded.Delete,
                    contentDescription = "Delete ${group.name}",
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showCreateDialog) {
    GroupEditorDialog(
      title = "Create Group",
      initialName = "",
      initialColorHex = ContactGroupRepository.GROUP_COLOR_PALETTE.first(),
      initialIconName = "group",
      onSave = { name, colorHex, iconName ->
        onCreateGroup(name, colorHex, iconName)
        showCreateDialog = false
      },
      onDismiss = { showCreateDialog = false },
    )
  }

  editTarget?.let { group ->
    GroupEditorDialog(
      title = "Edit Group",
      initialName = group.name,
      initialColorHex = group.colorHex,
      initialIconName = group.iconName,
      onSave = { name, colorHex, iconName ->
        onRenameGroup(group, name, colorHex, iconName)
        editTarget = null
      },
      onDismiss = { editTarget = null },
    )
  }

  deleteTarget?.let { group ->
    AlertDialog(
      onDismissRequest = { deleteTarget = null },
      title = { Text("Delete \"${group.name}\"?") },
      text = {
        Text(
          "This removes only the group label. Your actual phone and Google contacts will not be deleted."
        )
      },
      confirmButton = {
        Button(onClick = {
          if (selectedGroupId == group.id) selectedGroupId = null
          onDeleteGroup(group)
          deleteTarget = null
        }) {
          Text("Delete Group")
        }
      },
      dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
    )
  }

  addMembersTargetGroup?.let { group ->
    val existingIds =
      remember(allMembers, group.id) {
        allMembers.filter { it.groupId == group.id }.map { it.contactId }.toSet()
      }
    MultiContactGroupPickerDialog(
      groupName = group.name,
      contacts = contacts,
      pagedPickerContacts = pagedPickerContacts,
      pickerSearchQuery = pickerSearchQuery,
      onPickerSearchQueryChange = onPickerSearchQueryChange,
      alreadyMemberIds = existingIds,
      onConfirm = { picked ->
        onAddContactsToGroup(group.id, picked)
        if (pagedPickerContacts != null) onPickerSearchQueryChange("")
        addMembersTargetGroup = null
      },
      onDismiss = {
        if (pagedPickerContacts != null) onPickerSearchQueryChange("")
        addMembersTargetGroup = null
      },
    )
  }
}

@Composable
private fun GroupDetailView(
  group: ContactGroupEntity,
  allMembers: List<ContactGroupMemberEntity>,
  contacts: List<ContactItem>,
  resolvedGroupContacts: Map<String, ContactItem>?,
  callLog: List<CallLogEntry>,
  sortOrder: GroupSortOrder,
  onSortOrderChange: (GroupSortOrder) -> Unit,
  onBack: () -> Unit,
  onEditGroup: () -> Unit,
  onAddMembers: () -> Unit,
  onRemoveMember: (contactId: String) -> Unit,
  onCall: (String, String?) -> Unit,
  onSms: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  val contactsById =
    remember(contacts, resolvedGroupContacts) {
      resolvedGroupContacts ?: contacts.associateBy { it.id }
    }
  val resolvedMembers =
    remember(allMembers, group.id, contactsById, callLog, sortOrder, searchQuery) {
      val groupMembers = allMembers.filter { it.groupId == group.id }
      val sorted =
        ContactGroupRepository.resolveGroupMembers(groupMembers, contactsById, callLog, sortOrder)
      val q = searchQuery.trim().lowercase()
      if (q.isEmpty()) sorted
      else sorted.filter {
        it.displayName.lowercase().contains(q) || it.phoneNumber.contains(q)
      }
    }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    floatingActionButton = {
      FloatingActionButton(onClick = onAddMembers, modifier = Modifier.testTag("group_add_members_fab")) {
        Icon(Icons.Rounded.PersonAdd, contentDescription = "Add contacts to ${group.name}")
      }
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Groups")
        }
        Surface(
          modifier = Modifier.size(36.dp),
          shape = CircleShape,
          color = Color(group.colorHex).copy(alpha = 0.16f),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = resolveGroupIcon(group.iconName),
              contentDescription = null,
              tint = Color(group.colorHex),
              modifier = Modifier.size(20.dp),
            )
          }
        }
        Spacer(Modifier.width(10.dp))
        Text(
          text = group.name,
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onEditGroup) {
          Icon(Icons.Rounded.Edit, contentDescription = "Edit group")
        }
      }

      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("Search within ${group.name}") },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
      )

      Spacer(Modifier.height(8.dp))

      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(GroupSortOrder.entries) { order ->
          FilterChip(
            selected = sortOrder == order,
            onClick = { onSortOrderChange(order) },
            label = { Text(order.label) },
          )
        }
      }

      Spacer(Modifier.height(10.dp))

      if (resolvedMembers.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Groups, null, modifier = Modifier.size(54.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            Text(
              text = if (searchQuery.isBlank()) "No contacts in ${group.name} yet" else "No matching members",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (searchQuery.isBlank()) {
              Button(onClick = onAddMembers) { Text("Add Contacts") }
            }
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(bottom = 88.dp),
        ) {
          items(resolvedMembers, key = { it.member.contactId }) { item ->
            GroupMemberRow(
              item = item,
              onCall = { onCall(item.phoneNumber, item.displayName) },
              onSms = { onSms(item.phoneNumber) },
              onRemove = { onRemoveMember(item.member.contactId) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun GroupMemberRow(
  item: ResolvedGroupMember,
  onCall: () -> Unit,
  onSms: () -> Unit,
  onRemove: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ContactAvatar(name = item.displayName, photoUri = item.photoUri, size = 42.dp)
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = item.displayName,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text =
            buildString {
              append(PhoneNumberUtilsEx.formatDisplayNumber(item.phoneNumber))
              if (item.callCount > 0) append(" • ${item.callCount} calls")
              if (item.isDeletedFromDevice) append(" (Unavailable on device)")
            },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (item.phoneNumber.isNotBlank()) {
        IconButton(onClick = onSms) {
          Icon(Icons.AutoMirrored.Rounded.Message, contentDescription = "Message ${item.displayName}", tint = MaterialTheme.colorScheme.primary)
        }
        IconButton(onClick = onCall) {
          Icon(Icons.Rounded.Call, contentDescription = "Call ${item.displayName}", tint = LocalADailerColors.current.callGreen)
        }
      }
      IconButton(onClick = onRemove) {
        Icon(Icons.Rounded.PersonRemove, contentDescription = "Remove ${item.displayName} from group", tint = MaterialTheme.colorScheme.error)
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupEditorDialog(
  title: String,
  initialName: String,
  initialColorHex: Long,
  initialIconName: String,
  onSave: (name: String, colorHex: Long, iconName: String) -> Unit,
  onDismiss: () -> Unit,
) {
  var name by remember(initialName) { mutableStateOf(initialName) }
  var chosenColor by remember(initialColorHex) { mutableLongStateOf(initialColorHex) }
  var chosenIcon by remember(initialIconName) { mutableStateOf(initialIconName) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Group Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("group_name_input"),
        )
        Text("Color", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          ContactGroupRepository.GROUP_COLOR_PALETTE.forEach { hex ->
            val selected = chosenColor == hex
            Box(
              modifier =
                Modifier.size(32.dp)
                  .clip(CircleShape)
                  .background(Color(hex))
                  .then(
                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    else Modifier
                  )
                  .clickable { chosenColor = hex }
            )
          }
        }
        Text("Icon", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          ContactGroupRepository.GROUP_ICON_NAMES.forEach { iconName ->
            val selected = chosenIcon == iconName
            Surface(
              shape = CircleShape,
              color =
                if (selected) Color(chosenColor).copy(alpha = 0.22f)
                else MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.size(40.dp).clip(CircleShape).clickable { chosenIcon = iconName },
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = resolveGroupIcon(iconName),
                  contentDescription = iconName,
                  tint = if (selected) Color(chosenColor) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), chosenColor, chosenIcon) }) {
        Text("Save")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun MultiContactGroupPickerDialog(
  groupName: String,
  contacts: List<ContactItem>,
  pagedPickerContacts: LazyPagingItems<ContactItem>?,
  pickerSearchQuery: String,
  onPickerSearchQueryChange: (String) -> Unit,
  alreadyMemberIds: Set<String>,
  onConfirm: (List<ContactItem>) -> Unit,
  onDismiss: () -> Unit,
) {
  var localSearch by remember { mutableStateOf("") }
  var selectedMap by remember { mutableStateOf<Map<String, ContactItem>>(emptyMap()) }
  val activeQuery = if (pagedPickerContacts != null) pickerSearchQuery else localSearch
  val available =
    remember(contacts, alreadyMemberIds, localSearch, pagedPickerContacts) {
      if (pagedPickerContacts != null) emptyList()
      else {
        val nonMembers = contacts.filterNot { it.id in alreadyMemberIds }
        val q = localSearch.trim().lowercase()
        if (q.isEmpty()) nonMembers
        else nonMembers.filter { it.displayName.lowercase().contains(q) || it.primaryNumber.contains(q) }
      }
    }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add Contacts to $groupName") },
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
          fallbackContacts = available,
          emptyMessage = "No matching contacts found.",
          modifier = Modifier.fillMaxWidth().height(280.dp),
        ) { contact ->
          val alreadyInGroup = contact.id in alreadyMemberIds
          val checked = contact.id in selectedMap
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = !alreadyInGroup) {
                  selectedMap =
                    if (checked) selectedMap - contact.id
                    else selectedMap + (contact.id to contact)
                }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector =
                if (checked || alreadyInGroup) Icons.Rounded.CheckBox
                else Icons.Rounded.CheckBoxOutlineBlank,
              contentDescription = null,
              tint =
                if (alreadyInGroup) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            ContactAvatar(name = contact.displayName, photoUri = contact.photoUri, size = 34.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                contact.displayName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                if (alreadyInGroup) "${contact.primaryNumber} • Already in group"
                else contact.primaryNumber,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = selectedMap.isNotEmpty(),
        onClick = { onConfirm(selectedMap.values.toList()) },
      ) {
        Text("Add (${selectedMap.size})")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

fun resolveGroupIcon(name: String): ImageVector =
  when (name) {
    "family" -> Icons.Rounded.FamilyRestroom
    "friends" -> Icons.Rounded.Groups
    "work" -> Icons.Rounded.Work
    "business" -> Icons.Rounded.Business
    "person" -> Icons.Rounded.Person
    "emergency" -> Icons.Rounded.Emergency
    "star" -> Icons.Rounded.Star
    else -> Icons.Rounded.Group
  }
