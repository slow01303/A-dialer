package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.Emergency
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import com.example.data.local.BlockedNumberEntity
import com.example.data.local.ContactCustomMetaEntity
import com.example.data.local.ContactGroupEntity
import com.example.data.local.ContactGroupMemberEntity
import com.example.data.local.FavoriteEntity
import com.example.data.local.SpeedDialEntity
import com.example.domain.model.ContactItem
import com.example.domain.model.ContactSortOrder
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.ContactsLoadingSummary
import com.example.domain.model.DuplicateContactGroup
import com.example.domain.model.GoogleAccountInfo
import com.example.domain.model.PermissionStatus
import com.example.domain.model.ReminderPriority
import com.example.ui.components.ContactAvatar
import com.example.ui.components.GoogleAccountManagerSection
import com.example.ui.components.PermissionPromptCard
import com.example.ui.theme.LocalADailerColors
import com.example.util.PhoneNumberUtilsEx

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
  pagedContacts: LazyPagingItems<ContactItem>? = null,
  contacts: List<ContactItem> = emptyList(),
  loadingSummary: ContactsLoadingSummary = ContactsLoadingSummary(),
  searchQuery: String,
  permissionStatus: PermissionStatus,
  favorites: List<FavoriteEntity>,
  speedDials: List<SpeedDialEntity>,
  blockedNumbers: List<BlockedNumberEntity>,
  googleAccounts: List<GoogleAccountInfo>,
  selectedGoogleAccounts: Set<String>,
  sourceFilter: ContactSourceFilter,
  sortOrder: ContactSortOrder = ContactSortOrder.MOST_USED,
  duplicateGroups: List<DuplicateContactGroup>,
  contactGroups: List<ContactGroupEntity> = emptyList(),
  allGroupMembers: List<ContactGroupMemberEntity> = emptyList(),
  ringtoneTitleResolver: (String?) -> String = { if (it.isNullOrBlank()) "Default Ringtone" else "Custom Ringtone" },
  onSearchQueryChange: (String) -> Unit,
  onSortOrderChange: (ContactSortOrder) -> Unit = {},
  onCallContact: (String, String?) -> Unit,
  onSendSms: (String) -> Unit,
  onShareContact: (String, String) -> Unit,
  onToggleFavorite: (ContactItem) -> Unit,
  onCreateContact: (
    name: String,
    number: String,
    googleAccount: String?,
    groupIds: Set<Long>,
    email: String?,
    company: String?,
  ) -> Unit,
  onUpdateContact: (
    contact: ContactItem,
    newName: String,
    newNumber: String,
    newEmail: String?,
    newCompany: String?,
  ) -> Unit,
  onRetryLoad: () -> Unit = { pagedContacts?.retry() },
  onPickContactPhoto: (ContactItem) -> Unit = {},
  onMergeDuplicateContacts: (primary: ContactItem, duplicate: ContactItem) -> Unit = { _, _ -> },
  onSaveContactGroups: (ContactItem, Set<Long>) -> Unit = { _, _ -> },
  onPickRingtone: (ContactItem) -> Unit = {},
  onPreviewRingtone: (String?) -> Unit = {},
  onStopRingtonePreview: () -> Unit = {},
  onRestoreDefaultRingtone: (ContactItem) -> Unit = {},
  onScheduleReminder: (contactName: String, phoneNumber: String, scheduledAtMillis: Long, note: String, priority: ReminderPriority) -> Unit = { _, _, _, _, _ -> },
  onMoveToPrivate: (ContactItem) -> Unit = {},
  onDeleteContact: (ContactItem) -> Unit,
  onOpenContactSystem: (ContactItem) -> Unit,
  onAssignSpeedDial: (Int, ContactItem, String) -> Unit,
  onToggleBlock: (String, String) -> Unit,
  onToggleGoogleAccount: (String) -> Unit,
  onSelectAllGoogleAccounts: () -> Unit,
  onDeselectAllGoogleAccounts: () -> Unit,
  onSourceFilterChange: (ContactSourceFilter) -> Unit,
  onOpenSystemAccountPicker: () -> Unit,
  onRequestContactsPermission: () -> Unit,
  contactCustomMetaMap: Map<String, ContactCustomMetaEntity> = emptyMap(),
  onSaveContactCustomMeta: (contactId: String, colorHex: Long?, note: String, birthday: String, isEmergency: Boolean) -> Unit = { _, _, _, _, _ -> },
  modifier: Modifier = Modifier,
) {
  val clipboard = LocalClipboardManager.current
  var selectedContact by remember { mutableStateOf<ContactItem?>(null) }
  var speedDialTarget by remember { mutableStateOf<Pair<ContactItem, String>?>(null) }
  var showGoogleAccountSheet by remember { mutableStateOf(false) }
  var showDuplicatesSheet by remember { mutableStateOf(false) }
  var showSortMenu by remember { mutableStateOf(false) }
  var showCreateDialog by remember { mutableStateOf(false) }
  var editTarget by remember { mutableStateOf<ContactItem?>(null) }
  var deleteTarget by remember { mutableStateOf<ContactItem?>(null) }
  var mergeConfirmPair by remember { mutableStateOf<Pair<ContactItem, ContactItem>?>(null) }
  var groupAssignTarget by remember { mutableStateOf<ContactItem?>(null) }
  var reminderTargetContact by remember { mutableStateOf<ContactItem?>(null) }
  var privateConfirmTarget by remember { mutableStateOf<ContactItem?>(null) }
  var customizeMetaTarget by remember { mutableStateOf<ContactItem?>(null) }
  var isPreviewPlaying by remember { mutableStateOf(false) }

  LaunchedEffect(duplicateGroups) {
    if (duplicateGroups.isEmpty()) {
      showDuplicatesSheet = false
      mergeConfirmPair = null
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    floatingActionButton = {
      FloatingActionButton(
        onClick = { showCreateDialog = true },
        modifier = Modifier.testTag("add_new_contact_fab"),
      ) {
        Icon(Icons.Rounded.PersonAdd, contentDescription = "Create new contact")
      }
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Contacts",
          style = MaterialTheme.typography.headlineMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          if (duplicateGroups.isNotEmpty()) {
            AssistChip(
              onClick = { showDuplicatesSheet = true },
              label = { Text("${duplicateGroups.size} Dup") },
              leadingIcon = {
                Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
              },
              modifier = Modifier.testTag("duplicates_chip"),
            )
          }
          FilterChip(
            selected = sourceFilter == ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
            onClick = { showGoogleAccountSheet = true },
            leadingIcon = {
              Icon(
                Icons.Rounded.AccountCircle,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
            },
            label = {
              Text(
                if (sourceFilter == ContactSourceFilter.ALL_CONTACTS) "All Accounts"
                else "Google (${selectedGoogleAccounts.size})"
              )
            },
            modifier = Modifier.testTag("contacts_account_filter_chip"),
          )
        }
      }

      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        placeholder = { Text("Search name, number, email, or company") },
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
        modifier = Modifier.fillMaxWidth().testTag("contacts_search_input"),
      )

      Spacer(Modifier.height(8.dp))

      if (!permissionStatus.readContacts) {
        PermissionPromptCard(
          title = "Contacts Access",
          description =
            "Grant Contacts access so A-Dailer can filter by Google Account, power instant T9 smart dialing, and manage contacts.",
          onGrantClick = onRequestContactsPermission,
        )
      } else {
        val refreshState = pagedContacts?.loadState?.refresh
        val activeItemCount = pagedContacts?.itemCount ?: contacts.size
        val isInitialLoading =
          (refreshState is LoadState.Loading || loadingSummary.isLoading) &&
            activeItemCount == 0
        val isRefreshError =
          refreshState is LoadState.Error && activeItemCount == 0
        val isActivelyLoading = loadingSummary.isLoading || refreshState is LoadState.Loading

        // Non-blocking Status & Progress Banner
        if (isActivelyLoading) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("contacts_loading_banner"),
          ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text(
                  text =
                    if (activeItemCount > 0) {
                      "Loading ${loadingSummary.activeAccountLabel} • $activeItemCount ready"
                    } else {
                      "Loading contacts (${loadingSummary.activeAccountLabel})..."
                    },
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(Modifier.height(6.dp))
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
              Spacer(Modifier.height(4.dp))
              Text(
                text = "Showing available contacts as they load.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
              )
            }
          }
        }

        if (activeItemCount > 0 || loadingSummary.totalAvailableCount > 0 || !isInitialLoading) {
          val totalCount = maxOf(loadingSummary.totalAvailableCount, activeItemCount)
          Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp, start = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            val summaryText =
              when {
                isActivelyLoading && totalCount == 0 ->
                  "${loadingSummary.activeAccountLabel} • Loading..."
                sortOrder == ContactSortOrder.MOST_USED &&
                  loadingSummary.frequentCount > 0 &&
                  searchQuery.isBlank() ->
                  "${loadingSummary.activeAccountLabel} • $totalCount (${loadingSummary.frequentCount} frequent)"
                else ->
                  "${loadingSummary.activeAccountLabel} • $totalCount contacts"
              }
            Text(
              text = summaryText,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).testTag("contacts_count_summary"),
            )
            if (searchQuery.isNotBlank()) {
              Text(
                text = "$activeItemCount match(es)",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(end = 6.dp),
              )
            }
            Box {
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                modifier =
                  Modifier.clip(RoundedCornerShape(999.dp))
                    .clickable { showSortMenu = true }
                    .testTag("contacts_sort_selector"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.SwapVert,
                    contentDescription = "Sort contacts",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = sortOrder.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                  )
                }
              }
              DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                ContactSortOrder.entries.forEach { order ->
                  DropdownMenuItem(
                    text = { Text(order.label) },
                    onClick = {
                      showSortMenu = false
                      onSortOrderChange(order)
                    },
                    modifier = Modifier.testTag("contacts_sort_option_${order.name.lowercase()}"),
                  )
                }
              }
            }
          }
        }

        when {
          isInitialLoading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
              ) {
                CircularProgressIndicator(modifier = Modifier.size(40.dp))
                Text(
                  text = "Loading contacts (${loadingSummary.activeAccountLabel})...",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "Large Google accounts load smoothly page by page.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
          isRefreshError -> {
            val errMsg =
              (refreshState as LoadState.Error).error.message
                ?: loadingSummary.errorMessage
                ?: "Unable to load contacts."
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
              ) {
                Text(
                  text = errMsg,
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.error,
                )
                Button(
                  onClick = onRetryLoad,
                  modifier = Modifier.testTag("contacts_retry_button"),
                ) {
                  Text("Retry")
                }
              }
            }
          }
          activeItemCount == 0 -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Contacts,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                  modifier = Modifier.size(56.dp),
                )
                Text(
                  text =
                    when {
                      searchQuery.isNotBlank() -> "No matching contacts"
                      sourceFilter == ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS &&
                        selectedGoogleAccounts.isEmpty() -> "Select a Google account to view its contacts"
                      else -> "No contacts found"
                    },
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (sourceFilter == ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS) {
                  OutlinedButton(onClick = { showGoogleAccountSheet = true }) {
                    Text("Manage Google Accounts")
                  }
                }
              }
            }
          }
          else -> {
            val favoriteNumbers =
              remember(favorites) { favorites.mapTo(hashSetOf()) { it.normalizedNumber } }
            LazyColumn(
              modifier = Modifier.fillMaxSize().testTag("contacts_lazy_list"),
              verticalArrangement = Arrangement.spacedBy(8.dp),
              contentPadding = PaddingValues(bottom = 88.dp),
            ) {
              if (pagedContacts != null) {
                items(
                  count = pagedContacts.itemCount,
                  key = pagedContacts.itemKey { it.id },
                  contentType = { "contact_row" },
                ) { idx ->
                  val contact = pagedContacts[idx] ?: return@items
                  val norm =
                    remember(contact.primaryNumber) {
                      PhoneNumberUtilsEx.normalize(contact.primaryNumber)
                    }
                  val showSectionHeaders =
                    sortOrder == ContactSortOrder.MOST_USED && searchQuery.isBlank()
                  val showMostUsedHeader = showSectionHeaders && idx == 0 && contact.callCount > 0
                  val showOtherHeader =
                    showSectionHeaders &&
                      idx > 0 &&
                      contact.callCount == 0 &&
                      (pagedContacts.peek(idx - 1)?.callCount ?: 0) > 0
                  Column(modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                    if (showMostUsedHeader) {
                      ContactsSectionHeader(
                        title = "Recents",
                        isMostUsed = true,
                        modifier = Modifier.testTag("contacts_section_most_used"),
                      )
                    } else if (showOtherHeader) {
                      ContactsSectionHeader(
                        title = "Other Contacts",
                        isMostUsed = false,
                        modifier = Modifier.testTag("contacts_section_other"),
                      )
                    }
                    ContactRow(
                      contact = contact,
                      isFavorite = norm in favoriteNumbers,
                      customMeta = contactCustomMetaMap[contact.id],
                      onCall = { onCallContact(contact.primaryNumber, contact.displayName) },
                      onSms = { onSendSms(contact.primaryNumber) },
                      onClick = { selectedContact = contact },
                    )
                  }
                }

                when (pagedContacts.loadState.append) {
                  is LoadState.Loading -> {
                    item(key = "contacts_append_loading") {
                      Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                          text = "Loading more contacts...",
                          style = MaterialTheme.typography.bodyMedium,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                    }
                  }
                  is LoadState.Error -> {
                    item(key = "contacts_append_error") {
                      Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Text(
                          text = "Could not load next page.",
                          style = MaterialTheme.typography.bodyMedium,
                          color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { pagedContacts.retry() }) {
                          Text("Retry")
                        }
                      }
                    }
                  }
                  else -> Unit
                }
              } else {
                items(
                  count = contacts.size,
                  key = { contacts[it].id },
                  contentType = { "contact_row" },
                ) { idx ->
                  val contact = contacts[idx]
                  val norm =
                    remember(contact.primaryNumber) {
                      PhoneNumberUtilsEx.normalize(contact.primaryNumber)
                    }
                  val showSectionHeaders =
                    sortOrder == ContactSortOrder.MOST_USED && searchQuery.isBlank()
                  val showMostUsedHeader = showSectionHeaders && idx == 0 && contact.callCount > 0
                  val showOtherHeader =
                    showSectionHeaders &&
                      idx > 0 &&
                      contact.callCount == 0 &&
                      contacts[idx - 1].callCount > 0
                  Column(modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                    if (showMostUsedHeader) {
                      ContactsSectionHeader(
                        title = "Recents",
                        isMostUsed = true,
                        modifier = Modifier.testTag("contacts_section_most_used"),
                      )
                    } else if (showOtherHeader) {
                      ContactsSectionHeader(
                        title = "Other Contacts",
                        isMostUsed = false,
                        modifier = Modifier.testTag("contacts_section_other"),
                      )
                    }
                    ContactRow(
                      contact = contact,
                      isFavorite = norm in favoriteNumbers,
                      customMeta = contactCustomMetaMap[contact.id],
                      onCall = { onCallContact(contact.primaryNumber, contact.displayName) },
                      onSms = { onSendSms(contact.primaryNumber) },
                      onClick = { selectedContact = contact },
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  // Google Account Manager Bottom Sheet
  if (showGoogleAccountSheet) {
    ModalBottomSheet(onDismissRequest = { showGoogleAccountSheet = false }) {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text(
          text = "Google Account Manager",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.padding(bottom = 10.dp),
        )
        GoogleAccountManagerSection(
          googleAccounts = googleAccounts,
          selectedAccounts = selectedGoogleAccounts,
          sourceFilter = sourceFilter,
          hasContactsPermission = permissionStatus.readContacts,
          onToggleAccount = onToggleGoogleAccount,
          onSelectAll = onSelectAllGoogleAccounts,
          onDeselectAll = onDeselectAllGoogleAccounts,
          onSourceFilterChange = onSourceFilterChange,
          onOpenSystemAccountPicker = onOpenSystemAccountPicker,
          onRequestContactsPermission = onRequestContactsPermission,
        )
      }
    }
  }

  // Duplicate Contacts Bottom Sheet
  if (showDuplicatesSheet) {
    ModalBottomSheet(onDismissRequest = { showDuplicatesSheet = false }) {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text(
          text = "Possible Duplicate Contacts (${duplicateGroups.size})",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.padding(bottom = 8.dp),
        )
        LazyColumn(
          modifier = Modifier.fillMaxWidth().height(340.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(duplicateGroups, key = { it.normalizedNumber }) { group ->
            if (group.contacts.size < 2) return@items
            val primary = group.contacts.firstOrNull() ?: return@items
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = group.displayNumber,
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.primary,
                )
                group.contacts.forEachIndexed { idx, dup ->
                  Row(
                    modifier =
                      Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                          showDuplicatesSheet = false
                          selectedContact = dup
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    ContactAvatar(name = dup.displayName, photoUri = dup.photoUri, size = 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Text(text = dup.displayName, style = MaterialTheme.typography.titleMedium)
                      val acct = dup.googleAccountNames.joinToString(", ").ifBlank { "Device" }
                      Text(
                        text = acct,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    if (idx > 0) {
                      AssistChip(
                        onClick = { mergeConfirmPair = primary to dup },
                        label = { Text("Merge") },
                        leadingIcon = {
                          Icon(Icons.AutoMirrored.Rounded.MergeType, null, modifier = Modifier.size(16.dp))
                        },
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  // Quick Contact Actions Bottom Sheet
  selectedContact?.let { contact ->
    val primaryNorm =
      remember(contact.primaryNumber) { PhoneNumberUtilsEx.normalize(contact.primaryNumber) }
    val isBlocked =
      remember(blockedNumbers, primaryNorm) {
        blockedNumbers.any { it.normalizedNumber == primaryNorm }
      }
    val isFav =
      remember(favorites, primaryNorm) {
        favorites.any { it.normalizedNumber == primaryNorm }
      }
    val assignedSlot =
      remember(speedDials, contact.id) {
        speedDials.firstOrNull { it.contactId == contact.id }?.slot
      }
    val memberGroupIds =
      remember(allGroupMembers, contact.id) {
        allGroupMembers.filter { it.contactId == contact.id }.map { it.groupId }.toSet()
      }
    val memberGroupNames =
      remember(contactGroups, memberGroupIds) {
        contactGroups.filter { it.id in memberGroupIds }.joinToString(", ") { it.name }
      }
    val ringtoneTitle = remember(contact.customRingtoneUri) {
      ringtoneTitleResolver(contact.customRingtoneUri)
    }

    ModalBottomSheet(onDismissRequest = {
      if (isPreviewPlaying) {
        onStopRingtonePreview()
        isPreviewPlaying = false
      }
      selectedContact = null
    }) {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ContactAvatar(name = contact.displayName, photoUri = contact.photoUri, size = 56.dp)
          Spacer(Modifier.width(14.dp))
          Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(text = contact.displayName, style = MaterialTheme.typography.titleLarge)
              if (isFav) {
                Spacer(Modifier.width(6.dp))
                Icon(
                  Icons.Rounded.Star,
                  contentDescription = "Favorite",
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
            if (contact.googleAccountNames.isNotEmpty()) {
              Text(
                text = contact.googleAccountNames.joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (assignedSlot != null) {
              Text(
                text = "Speed Dial #$assignedSlot",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        contact.allNumbers.forEach { numEntry ->
          ListItem(
            headlineContent = { Text(PhoneNumberUtilsEx.formatDisplayNumber(numEntry.number)) },
            supportingContent = { Text(numEntry.label) },
            leadingContent = {
              Icon(Icons.Rounded.Call, null, tint = LocalADailerColors.current.callGreen)
            },
            trailingContent = {
              Row {
                IconButton(onClick = {
                  selectedContact = null
                  onSendSms(numEntry.number)
                }) {
                  Icon(Icons.AutoMirrored.Rounded.Message, contentDescription = "Send SMS")
                }
                IconButton(onClick = {
                  clipboard.setText(AnnotatedString(numEntry.number))
                  selectedContact = null
                }) {
                  Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy number")
                }
              }
            },
            modifier =
              Modifier.clickable {
                selectedContact = null
                onCallContact(numEntry.number, contact.displayName)
              },
          )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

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
              onToggleFavorite(contact)
              selectedContact = null
            },
        )
        ListItem(
          headlineContent = { Text("Assign to Speed Dial (1–9)") },
          leadingContent = { Icon(Icons.Rounded.Bolt, null) },
          modifier =
            Modifier.clickable {
              speedDialTarget = contact to contact.primaryNumber
              selectedContact = null
            },
        )
        ListItem(
          headlineContent = { Text("Manage Groups") },
          supportingContent = { Text(memberGroupNames.ifBlank { "Not in any group" }) },
          leadingContent = { Icon(Icons.Rounded.GroupAdd, null) },
          modifier =
            Modifier.clickable {
              groupAssignTarget = contact
              selectedContact = null
            },
        )
        ListItem(
          headlineContent = { Text("Custom Ringtone") },
          supportingContent = { Text(ringtoneTitle) },
          leadingContent = { Icon(Icons.Rounded.MusicNote, null) },
          trailingContent = {
            Row {
              IconButton(onClick = {
                if (isPreviewPlaying) {
                  onStopRingtonePreview()
                  isPreviewPlaying = false
                } else {
                  onPreviewRingtone(contact.customRingtoneUri)
                  isPreviewPlaying = true
                }
              }) {
                Icon(
                  if (isPreviewPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                  contentDescription = if (isPreviewPlaying) "Stop preview" else "Preview ringtone",
                )
              }
              if (!contact.customRingtoneUri.isNullOrBlank()) {
                IconButton(onClick = {
                  onStopRingtonePreview()
                  isPreviewPlaying = false
                  onRestoreDefaultRingtone(contact)
                  selectedContact = null
                }) {
                  Icon(Icons.Rounded.RestartAlt, contentDescription = "Restore default ringtone")
                }
              }
            }
          },
          modifier =
            Modifier.clickable {
              onStopRingtonePreview()
              isPreviewPlaying = false
              selectedContact = null
              onPickRingtone(contact)
            },
        )
        ListItem(
          headlineContent = { Text("Update Contact Photo") },
          leadingContent = { Icon(Icons.Rounded.PhotoCamera, null) },
          modifier =
            Modifier.clickable {
              selectedContact = null
              onPickContactPhoto(contact)
            },
        )
        ListItem(
          headlineContent = { Text("Schedule Callback Reminder") },
          leadingContent = { Icon(Icons.Rounded.AlarmAdd, null) },
          modifier =
            Modifier.clickable {
              reminderTargetContact = contact
              selectedContact = null
            },
        )
        ListItem(
          headlineContent = { Text("Move to Private Contacts") },
          leadingContent = { Icon(Icons.Rounded.VisibilityOff, null) },
          modifier =
            Modifier.clickable {
              privateConfirmTarget = contact
              selectedContact = null
            },
        )
        ListItem(
          headlineContent = { Text("Share Contact") },
          leadingContent = { Icon(Icons.Rounded.Share, null) },
          modifier =
            Modifier.clickable {
              selectedContact = null
              onShareContact(contact.displayName, contact.primaryNumber)
            },
        )
        ListItem(
          headlineContent = { Text("Customize (Color, Birthday, Note, Emergency)") },
          supportingContent = {
            val meta = contactCustomMetaMap[contact.id]
            val summary =
              buildString {
                if (meta?.isEmergency == true) append("Emergency Contact")
                val birthday = meta?.birthday
                if (!birthday.isNullOrBlank()) {
                  if (isNotEmpty()) append(" • ")
                  append("Birthday: $birthday")
                }
                val note = meta?.note
                if (!note.isNullOrBlank()) {
                  if (isNotEmpty()) append(" • ")
                  append(note)
                }
              }
            if (summary.isNotBlank()) Text(summary, maxLines = 1, overflow = TextOverflow.Ellipsis)
          },
          leadingContent = {
            Icon(
              Icons.Rounded.Palette,
              null,
              tint = contactCustomMetaMap[contact.id]?.colorHex?.let { Color(it) }
                ?: MaterialTheme.colorScheme.primary,
            )
          },
          modifier =
            Modifier.clickable {
              customizeMetaTarget = contact
              selectedContact = null
            }.testTag("contact_customize_meta_action"),
        )
        ListItem(
          headlineContent = { Text("Edit Contact") },
          leadingContent = { Icon(Icons.Rounded.Edit, null) },
          modifier =
            Modifier.clickable {
              editTarget = contact
              selectedContact = null
            },
        )
        ListItem(
          headlineContent = { Text("Open in System Contacts") },
          leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
          modifier =
            Modifier.clickable {
              selectedContact = null
              onOpenContactSystem(contact)
            },
        )
        ListItem(
          headlineContent = {
            Text(if (isBlocked) "Unblock Primary Number" else "Block Primary Number")
          },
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
              onToggleBlock(
                contact.primaryNumber,
                PhoneNumberUtilsEx.formatDisplayNumber(contact.primaryNumber),
              )
              selectedContact = null
            },
        )
        ListItem(
          headlineContent = { Text("Delete Contact") },
          leadingContent = {
            Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
          },
          modifier =
            Modifier.clickable {
              deleteTarget = contact
              selectedContact = null
            },
        )
      }
    }
  }

  // Create Contact Dialog with Google Account, Email, Company & Group Selection
  if (showCreateDialog) {
    var nameInput by remember { mutableStateOf("") }
    var numberInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var companyInput by remember { mutableStateOf("") }
    var chosenAccount by remember(selectedGoogleAccounts, googleAccounts) {
      mutableStateOf(
        selectedGoogleAccounts.firstOrNull() ?: googleAccounts.firstOrNull()?.name
      )
    }
    var chosenGroupIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    AlertDialog(
      onDismissRequest = { showCreateDialog = false },
      title = { Text("New Contact") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedTextField(
            value = nameInput,
            onValueChange = { nameInput = it },
            label = { Text("Full Name") },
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
          OutlinedTextField(
            value = emailInput,
            onValueChange = { emailInput = it },
            label = { Text("Email (optional)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = companyInput,
            onValueChange = { companyInput = it },
            label = { Text("Company (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (googleAccounts.isNotEmpty()) {
            Text(
              text = "Save & Sync to Google Account",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            googleAccounts.forEach { acct ->
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { chosenAccount = acct.name },
              ) {
                RadioButton(
                  selected = chosenAccount == acct.name,
                  onClick = { chosenAccount = acct.name },
                )
                Text(
                  text = acct.name,
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.fillMaxWidth().clickable { chosenAccount = null },
            ) {
              RadioButton(selected = chosenAccount == null, onClick = { chosenAccount = null })
              Text("Device only", style = MaterialTheme.typography.bodyMedium)
            }
          }
          if (contactGroups.isNotEmpty()) {
            Text(
              text = "Assign Groups (optional)",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              contactGroups.forEach { grp ->
                val picked = grp.id in chosenGroupIds
                FilterChip(
                  selected = picked,
                  onClick = {
                    chosenGroupIds =
                      if (picked) chosenGroupIds - grp.id else chosenGroupIds + grp.id
                  },
                  label = { Text(grp.name) },
                )
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          enabled = nameInput.isNotBlank() && numberInput.any { it.isDigit() },
          onClick = {
            onCreateContact(
              nameInput,
              numberInput,
              chosenAccount,
              chosenGroupIds,
              emailInput.trim().ifBlank { null },
              companyInput.trim().ifBlank { null },
            )
            showCreateDialog = false
          },
        ) {
          Text("Save")
        }
      },
      dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") } },
    )
  }

  // Edit Contact Dialog (modifies underlying Google RawContact & triggers Cloud Sync)
  editTarget?.let { target ->
    var nameInput by remember(target.id) { mutableStateOf(target.displayName) }
    var numberInput by remember(target.id) { mutableStateOf(target.primaryNumber) }
    var emailInput by remember(target.id) { mutableStateOf(target.email.orEmpty()) }
    var companyInput by remember(target.id) { mutableStateOf(target.company.orEmpty()) }
    AlertDialog(
      onDismissRequest = { editTarget = null },
      title = { Text("Edit Contact") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text =
                if (target.googleAccountNames.isNotEmpty()) {
                  "Changes sync to Google (${target.googleAccountNames.joinToString(", ")})"
                } else {
                  "Device-only contact (not linked to a Google account)"
                },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
          OutlinedTextField(
            value = nameInput,
            onValueChange = { nameInput = it },
            label = { Text("Full Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = numberInput,
            onValueChange = { numberInput = it },
            label = { Text("Primary Number") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = emailInput,
            onValueChange = { emailInput = it },
            label = { Text("Email (optional)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = companyInput,
            onValueChange = { companyInput = it },
            label = { Text("Company (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          enabled = nameInput.isNotBlank() && numberInput.any { it.isDigit() },
          onClick = {
            onUpdateContact(target, nameInput, numberInput, emailInput, companyInput)
            editTarget = null
          },
        ) {
          Text("Update")
        }
      },
      dismissButton = { TextButton(onClick = { editTarget = null }) { Text("Cancel") } },
    )
  }

  // Delete Contact Confirmation Dialog
  deleteTarget?.let { target ->
    AlertDialog(
      onDismissRequest = { deleteTarget = null },
      title = { Text("Delete Contact?") },
      text = { Text("Remove ${target.displayName} from your contacts?") },
      confirmButton = {
        Button(onClick = {
          onDeleteContact(target)
          deleteTarget = null
        }) {
          Text("Delete")
        }
      },
      dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
    )
  }

  // Speed Dial Slot Assignment (1–9)
  speedDialTarget?.let { (contact, number) ->
    AlertDialog(
      onDismissRequest = { speedDialTarget = null },
      title = { Text("Assign Speed Dial") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Choose a keypad digit (1–9) for ${contact.displayName}:")
          Spacer(Modifier.height(4.dp))
          for (slotRow in listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9))) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              for (slot in slotRow) {
                val occupied = speedDials.firstOrNull { it.slot == slot }
                Surface(
                  modifier =
                    Modifier.weight(1f)
                      .height(52.dp)
                      .clip(RoundedCornerShape(12.dp))
                      .clickable {
                        onAssignSpeedDial(slot, contact, number)
                        speedDialTarget = null
                      },
                  color =
                    if (occupied != null) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                  Column(
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                  ) {
                    Text(text = "$slot", style = MaterialTheme.typography.titleMedium)
                    if (occupied != null) {
                      Text(
                        text = occupied.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {},
      dismissButton = { TextButton(onClick = { speedDialTarget = null }) { Text("Cancel") } },
    )
  }

  mergeConfirmPair?.let { (primary, duplicate) ->
    AlertDialog(
      onDismissRequest = { mergeConfirmPair = null },
      title = { Text("Merge Duplicate Contact?") },
      text = {
        Text(
          "Move any unique phone numbers from \"${duplicate.displayName}\" into \"${primary.displayName}\" and remove the duplicate entry?"
        )
      },
      confirmButton = {
        Button(onClick = {
          mergeConfirmPair = null
          if (duplicateGroups.size <= 1) {
            showDuplicatesSheet = false
          }
          onMergeDuplicateContacts(primary, duplicate)
        }) { Text("Merge") }
      },
      dismissButton = {
        TextButton(onClick = { mergeConfirmPair = null }) { Text("Cancel") }
      },
    )
  }

  groupAssignTarget?.let { contact ->
    val currentGroupIds =
      remember(allGroupMembers, contact.id) {
        allGroupMembers.filter { it.contactId == contact.id }.map { it.groupId }.toSet()
      }
    ContactGroupAssignDialog(
      contact = contact,
      groups = contactGroups,
      initialGroupIds = currentGroupIds,
      onSave = { selectedIds ->
        onSaveContactGroups(contact, selectedIds)
        groupAssignTarget = null
      },
      onDismiss = { groupAssignTarget = null },
    )
  }

  reminderTargetContact?.let { contact ->
    QuickCallbackReminderDialog(
      initialName = contact.displayName,
      initialNumber = contact.primaryNumber,
      onSave = { name, number, timeMillis, note, priority ->
        onScheduleReminder(name, number, timeMillis, note, priority)
        reminderTargetContact = null
      },
      onDismiss = { reminderTargetContact = null },
    )
  }

  privateConfirmTarget?.let { contact ->
    AlertDialog(
      onDismissRequest = { privateConfirmTarget = null },
      title = { Text("Move to Private Contacts?") },
      text = {
        Text(
          "\"${contact.displayName}\" will be stored in A-Dailer's encrypted vault and hidden from normal Contacts, Favorites, T9, and Widgets. Your Google/system contact remains safely untouched."
        )
      },
      confirmButton = {
        Button(onClick = {
          onMoveToPrivate(contact)
          privateConfirmTarget = null
        }) { Text("Move to Private") }
      },
      dismissButton = {
        TextButton(onClick = { privateConfirmTarget = null }) { Text("Cancel") }
      },
    )
  }

  customizeMetaTarget?.let { target ->
    val existing = contactCustomMetaMap[target.id]
    val palette =
      remember {
        listOf(
          0xFF1A73E8L,
          0xFF0F9D58L,
          0xFFD93025L,
          0xFFF29900L,
          0xFF9334E6L,
          0xFF00ACC1L,
        )
      }
    var selectedColor by remember(target.id) { mutableStateOf(existing?.colorHex) }
    var noteInput by remember(target.id) { mutableStateOf(existing?.note.orEmpty()) }
    var birthdayInput by remember(target.id) { mutableStateOf(existing?.birthday.orEmpty()) }
    var isEmergency by remember(target.id) { mutableStateOf(existing?.isEmergency ?: false) }

    AlertDialog(
      onDismissRequest = { customizeMetaTarget = null },
      title = { Text("Customize ${target.displayName}") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text("Accent Color", style = MaterialTheme.typography.labelLarge)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            palette.forEachIndexed { index, hex ->
              val isSelected = selectedColor == hex
              Box(
                contentAlignment = Alignment.Center,
                modifier =
                  Modifier.size(48.dp)
                    .clip(CircleShape)
                    .clickable(
                      onClickLabel = "Select accent color ${index + 1}",
                      onClick = { selectedColor = if (isSelected) null else hex },
                    ),
              ) {
                Box(
                  modifier =
                    Modifier.size(32.dp)
                      .clip(CircleShape)
                      .background(Color(hex))
                      .border(
                        width = if (isSelected) 3.dp else 0.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                        shape = CircleShape,
                      ),
                )
              }
            }
          }
          OutlinedTextField(
            value = birthdayInput,
            onValueChange = { birthdayInput = it },
            label = { Text("Birthday / Important Date") },
            placeholder = { Text("e.g., 14 Mar 1995") },
            leadingIcon = { Icon(Icons.Rounded.Cake, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = noteInput,
            onValueChange = { noteInput = it },
            label = { Text("Contact Notes") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Rounded.Emergency, null, tint = MaterialTheme.colorScheme.error)
              Text("Emergency Contact", style = MaterialTheme.typography.bodyLarge)
            }
            Switch(checked = isEmergency, onCheckedChange = { isEmergency = it })
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            onSaveContactCustomMeta(target.id, selectedColor, noteInput, birthdayInput, isEmergency)
            customizeMetaTarget = null
          },
          modifier = Modifier.testTag("save_contact_custom_meta_button"),
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { customizeMetaTarget = null }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun ContactsSectionHeader(
  title: String,
  isMostUsed: Boolean,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    if (isMostUsed) {
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(16.dp),
      )
    }
    Text(
      text = title,
      style = MaterialTheme.typography.labelLarge,
      color =
        if (isMostUsed) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HorizontalDivider(
      modifier = Modifier.weight(1f).padding(start = 4.dp),
      color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
  }
}

@Composable
private fun ContactRow(
  contact: ContactItem,
  isFavorite: Boolean,
  customMeta: ContactCustomMetaEntity? = null,
  onCall: () -> Unit,
  onSms: () -> Unit,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = if (contact.callCount > 0) 2.dp else 1.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box {
        ContactAvatar(name = contact.displayName, photoUri = contact.photoUri, size = 44.dp)
        customMeta?.colorHex?.let { hex ->
          Box(
            modifier =
              Modifier.align(Alignment.BottomEnd)
                .size(12.dp)
                .clip(CircleShape)
                .background(Color(hex))
                .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
          )
        }
      }
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = contact.displayName,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (customMeta?.isEmergency == true) {
            Icon(
              Icons.Rounded.Emergency,
              contentDescription = "Emergency contact",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(16.dp),
            )
          }
          if (isFavorite) {
            Icon(
              Icons.Rounded.Star,
              contentDescription = "Favorite",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(16.dp),
            )
          }
          if (contact.callCount > 0) {
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
            ) {
              Text(
                text = if (contact.callCount == 1) "1 call" else "${contact.callCount} calls",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }
        }
        val numberSubtitle =
          remember(contact.primaryNumber, contact.allNumbers.size) {
            val formattedPrimary = PhoneNumberUtilsEx.formatDisplayNumber(contact.primaryNumber)
            if (contact.allNumbers.size > 1) {
              "$formattedPrimary • +${contact.allNumbers.size - 1}"
            } else {
              formattedPrimary
            }
          }
        Text(
          text = numberSubtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val extraSubtitle =
          remember(contact.company, contact.email) {
            buildString {
              val comp = contact.company?.takeIf { it.isNotBlank() }
              val mail = contact.email?.takeIf { it.isNotBlank() }
              if (comp != null) append(comp)
              if (comp != null && mail != null) append(" • ")
              if (mail != null) append(mail)
            }
          }
        if (extraSubtitle.isNotEmpty()) {
          Text(
            text = extraSubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      IconButton(onClick = onSms, modifier = Modifier.size(48.dp)) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.Message,
          contentDescription = "Message ${contact.displayName}",
          tint = MaterialTheme.colorScheme.primary,
        )
      }
      IconButton(onClick = onCall, modifier = Modifier.size(48.dp)) {
        Icon(
          imageVector = Icons.Rounded.Call,
          contentDescription = "Call ${contact.displayName}",
          tint = LocalADailerColors.current.callGreen,
        )
      }
    }
  }
}
