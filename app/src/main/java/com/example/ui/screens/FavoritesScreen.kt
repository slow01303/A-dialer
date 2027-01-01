package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.compose.LazyPagingItems
import com.example.R
import com.example.data.local.FavoriteEntity
import com.example.domain.model.CallLogEntry
import com.example.domain.model.CallType
import com.example.domain.model.ContactItem
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.DefaultDialerStatus
import com.example.domain.model.GoogleAccountInfo
import com.example.ui.components.ContactAvatar
import com.example.ui.components.DefaultDialerRecoveryBanner
import com.example.ui.components.GoogleAccountManagerSection
import com.example.ui.components.PagedContactPickerList
import com.example.ui.theme.LocalADailerColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.util.PhoneNumberUtilsEx

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
  favorites: List<FavoriteEntity>,
  contacts: List<ContactItem> = emptyList(),
  pagedPickerContacts: LazyPagingItems<ContactItem>? = null,
  pickerSearchQuery: String = "",
  onPickerSearchQueryChange: (String) -> Unit = {},
  latestCallsByNormalized: Map<String, CallLogEntry> = emptyMap(),
  isGridLayout: Boolean,
  defaultDialerStatus: DefaultDialerStatus,
  googleAccounts: List<GoogleAccountInfo>,
  selectedGoogleAccounts: Set<String>,
  sourceFilter: ContactSourceFilter,
  hasContactsPermission: Boolean,
  onToggleLayout: (Boolean) -> Unit,
  onCallFavorite: (String, String?) -> Unit,
  onSendSms: (String) -> Unit,
  onShareContact: (String, String) -> Unit,
  onAddFavorite: (ContactItem) -> Unit,
  onRemoveFavorite: (String) -> Unit,
  onMoveFavorite: (String, Boolean) -> Unit,
  onOpenKeypad: () -> Unit,
  onOpenSettings: () -> Unit,
  onRequestDefaultDialer: () -> Unit,
  onRequestPermissions: () -> Unit,
  onToggleGoogleAccount: (String) -> Unit,
  onSelectAllGoogleAccounts: () -> Unit,
  onDeselectAllGoogleAccounts: () -> Unit,
  onSourceFilterChange: (ContactSourceFilter) -> Unit,
  onOpenSystemAccountPicker: () -> Unit,
  activeReminderCount: Int = 0,
  onOpenCallStats: () -> Unit = {},
  onOpenReminders: () -> Unit = {},
  onOpenBackupRestore: () -> Unit = {},
  onOpenPrivateContacts: () -> Unit = {},
  onOpenAppLock: () -> Unit = {},
  onOpenSmartScanner: () -> Unit = {},
  onOpenCallRecordings: () -> Unit = {},
  recentCallsPreview: List<CallLogEntry> = emptyList(),
  allRecentCalls: List<CallLogEntry> = recentCallsPreview,
  missedCallsCount: Int = 0,
  homeShowSearchBar: Boolean = true,
  homeShowQuickTools: Boolean = true,
  homeShowRecentCalls: Boolean = true,
  homeShowMissedBadge: Boolean = true,
  onOpenSearch: () -> Unit = {},
  onOpenRecents: () -> Unit = {},
  onToggleHomeSearchBar: (Boolean) -> Unit = {},
  onToggleHomeQuickTools: (Boolean) -> Unit = {},
  onToggleHomeRecentCalls: (Boolean) -> Unit = {},
  onToggleHomeMissedBadge: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val clipboard = LocalClipboardManager.current
  var showAddSheet by remember { mutableStateOf(false) }
  var showAccountSheet by remember { mutableStateOf(false) }
  var showToolsMenu by remember { mutableStateOf(false) }
  var showCustomizeHomeDialog by remember { mutableStateOf(false) }
  var actionTarget by remember { mutableStateOf<FavoriteEntity?>(null) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    floatingActionButton = {
      AnimatedVisibility(
        visible = true,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
      ) {
        ExtendedFloatingActionButton(
          onClick = onOpenKeypad,
          icon = { Icon(Icons.Rounded.Dialpad, contentDescription = null) },
          text = {
            Text(
              text = stringResource(R.string.open_keypad),
              maxLines = 1,
              softWrap = false,
            )
          },
          shape = RoundedCornerShape(16.dp),
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
          elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 3.dp),
          modifier = Modifier.testTag("open_keypad_button"),
        )
      }
    },
  ) { innerPadding ->
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
    ) {
      val isShortScreen = maxHeight < 520.dp
      Column(
        modifier =
          if (isShortScreen) Modifier.fillMaxSize().verticalScroll(rememberScrollState())
          else Modifier.fillMaxSize(),
      ) {
      // Top App Header: Single-line A-Dailer title + responsive action controls
      BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
      ) {
        val showGridInBar = maxWidth >= 400.dp
        val showSettingsInBar = maxWidth >= 352.dp
        val compactAccountBadge = maxWidth < 360.dp

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = stringResource(R.string.app_name),
            fontFamily = SpaceGroteskFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).testTag("home_app_title"),
          )

          // Google Account Selector Pill showing selected account count
          val isGoogleSelected = sourceFilter == ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS
          val accountLabel =
            when {
              !isGoogleSelected && compactAccountBadge -> "All"
              !isGoogleSelected -> "All"
              compactAccountBadge -> "${selectedGoogleAccounts.size}"
              else -> "${selectedGoogleAccounts.size} Google"
            }

          Surface(
            onClick = { showAccountSheet = true },
            shape = RoundedCornerShape(12.dp),
            color =
              if (isGoogleSelected) MaterialTheme.colorScheme.primaryContainer
              else MaterialTheme.colorScheme.surface,
            border =
              BorderStroke(
                width = 1.dp,
                color =
                  if (isGoogleSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                  else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
              ),
            modifier =
              Modifier.defaultMinSize(minHeight = 40.dp)
                .testTag("favorites_account_filter_chip"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = "Google account filter",
                tint =
                  if (isGoogleSelected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = accountLabel,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 12.sp,
                color =
                  if (isGoogleSelected) MaterialTheme.colorScheme.onPrimaryContainer
                  else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          if (showGridInBar) {
            IconButton(
              onClick = { onToggleLayout(!isGridLayout) },
              modifier = Modifier.size(40.dp).testTag("toggle_favorites_layout_button"),
            ) {
              Icon(
                imageVector =
                  if (isGridLayout) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                contentDescription = if (isGridLayout) "Switch to list view" else "Switch to grid view",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          IconButton(
            onClick = { showAddSheet = true },
            modifier = Modifier.size(40.dp).testTag("add_favorites_top_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Add,
              contentDescription = "Add favorites",
              tint = MaterialTheme.colorScheme.primary,
            )
          }

          if (showSettingsInBar) {
            IconButton(
              onClick = onOpenSettings,
              modifier = Modifier.size(40.dp).testTag("open_settings_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = stringResource(R.string.cd_settings),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Box {
            IconButton(
              onClick = { showToolsMenu = true },
              modifier = Modifier.size(40.dp).testTag("favorites_tools_menu_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = "More options and tools",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            DropdownMenu(expanded = showToolsMenu, onDismissRequest = { showToolsMenu = false }) {
              if (!showGridInBar) {
                DropdownMenuItem(
                  text = { Text(if (isGridLayout) "List View" else "Grid View") },
                  leadingIcon = {
                    Icon(
                      if (isGridLayout) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                      null,
                    )
                  },
                  onClick = {
                    showToolsMenu = false
                    onToggleLayout(!isGridLayout)
                  },
                )
              }
              if (!showSettingsInBar) {
                DropdownMenuItem(
                  text = { Text("Settings") },
                  leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                  onClick = {
                    showToolsMenu = false
                    onOpenSettings()
                  },
                )
              }
              DropdownMenuItem(
                text = { Text("Call Recordings") },
                leadingIcon = { Icon(Icons.Rounded.Mic, null) },
                onClick = {
                  showToolsMenu = false
                  onOpenCallRecordings()
                },
              )
              DropdownMenuItem(
                text = { Text("Call Statistics") },
                leadingIcon = { Icon(Icons.Rounded.Analytics, null) },
                onClick = {
                  showToolsMenu = false
                  onOpenCallStats()
                },
              )
              DropdownMenuItem(
                text = { Text("Call Back Reminders") },
                leadingIcon = { Icon(Icons.Rounded.Alarm, null) },
                onClick = {
                  showToolsMenu = false
                  onOpenReminders()
                },
              )
              DropdownMenuItem(
                text = { Text("Smart Number Scanner") },
                leadingIcon = { Icon(Icons.Rounded.DocumentScanner, null) },
                onClick = {
                  showToolsMenu = false
                  onOpenSmartScanner()
                },
              )
              DropdownMenuItem(
                text = { Text("Private Contacts Vault") },
                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null) },
                onClick = {
                  showToolsMenu = false
                  onOpenPrivateContacts()
                },
              )
              DropdownMenuItem(
                text = { Text("Backup & Restore") },
                leadingIcon = { Icon(Icons.Rounded.Backup, null) },
                onClick = {
                  showToolsMenu = false
                  onOpenBackupRestore()
                },
              )
              DropdownMenuItem(
                text = { Text("App Lock & Security") },
                leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                onClick = {
                  showToolsMenu = false
                  onOpenAppLock()
                },
              )
              DropdownMenuItem(
                text = { Text("Customize Home Screen") },
                leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                onClick = {
                  showToolsMenu = false
                  showCustomizeHomeDialog = true
                },
              )
            }
          }
        }
      }

      DefaultDialerRecoveryBanner(
        status = defaultDialerStatus,
        onSetDefault = onRequestDefaultDialer,
        onGrantPhonePermission = onRequestPermissions,
      )

      // Home Search Bar Shortcut (customizable)
      if (homeShowSearchBar) {
        Surface(
          onClick = onOpenSearch,
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 2.dp)
              .testTag("home_search_bar_shortcut"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Search,
              contentDescription = "Search contacts and calls",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = "Search contacts & numbers",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (homeShowMissedBadge && missedCallsCount > 0) {
              Surface(
                onClick = onOpenRecents,
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.testTag("home_missed_call_badge"),
              ) {
                Text(
                  text = "$missedCallsCount missed",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
          }
        }
      }

      // Quick Action Chips (customizable)
      if (homeShowQuickTools) {
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          QuickActionChip(
            label = if (activeReminderCount > 0) "Reminders ($activeReminderCount)" else "Reminders",
            icon = Icons.Rounded.Alarm,
            onClick = onOpenReminders,
            testTag = "quick_tool_reminders",
          )
          QuickActionChip(
            label = "Call Stats",
            icon = Icons.Rounded.Analytics,
            onClick = onOpenCallStats,
            testTag = "quick_tool_stats",
          )
          QuickActionChip(
            label = "Smart Scan",
            icon = Icons.Rounded.DocumentScanner,
            onClick = onOpenSmartScanner,
            testTag = "quick_tool_scanner",
          )
          QuickActionChip(
            label = "Recordings",
            icon = Icons.Rounded.Mic,
            onClick = onOpenCallRecordings,
            testTag = "quick_tool_recordings",
          )
          QuickActionChip(
            label = "Private",
            icon = Icons.Rounded.VisibilityOff,
            onClick = onOpenPrivateContacts,
            testTag = "quick_tool_private",
          )
          QuickActionChip(
            label = "Backup",
            icon = Icons.Rounded.Backup,
            onClick = onOpenBackupRestore,
            testTag = "quick_tool_backup",
          )
          QuickActionChip(
            label = "App Lock",
            icon = Icons.Rounded.Lock,
            onClick = onOpenAppLock,
            testTag = "quick_tool_applock",
          )
        }
      }

      // Main 2-Column Split: Column 1 = Favorites Only, Column 2 = All Recent Calls
      Row(
        modifier =
          (if (isShortScreen) Modifier.height(260.dp) else Modifier.weight(1f))
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Column 1: Favorites ONLY
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 1.dp,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
          modifier =
            Modifier.weight(1f)
              .fillMaxSize()
              .testTag("home_favorites_column"),
        ) {
          Column(modifier = Modifier.fillMaxSize()) {
            // Favorites column header
            Row(
              modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Star,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(16.dp),
                )
                Text(
                  text = "Favorites",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.testTag("favorites_section_heading"),
                )
                if (favorites.isNotEmpty()) {
                  Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f),
                  ) {
                    Text(
                      text = "${favorites.size}",
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                  }
                }
              }
              IconButton(
                onClick = { showAddSheet = true },
                modifier = Modifier.testTag("column_add_favorites_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Add,
                  contentDescription = "Add favorite",
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))

            if (favorites.isEmpty()) {
              BoxWithConstraints(
                modifier = Modifier.weight(1f).fillMaxWidth(),
              ) {
                val compactEmpty = isShortScreen || maxHeight < 130.dp
                Box(
                  modifier =
                    Modifier.fillMaxSize()
                      .padding(horizontal = 8.dp, vertical = if (compactEmpty) 4.dp else 10.dp),
                  contentAlignment = if (compactEmpty) Alignment.TopCenter else Alignment.Center,
                ) {
                  Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compactEmpty) 2.dp else 6.dp),
                  ) {
                    if (!compactEmpty) {
                      Surface(
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                      ) {
                        Box(contentAlignment = Alignment.Center) {
                          Icon(
                            imageVector = Icons.Rounded.StarOutline,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                          )
                        }
                      }
                    }
                    Text(
                      text = "Your Favorite Contacts",
                      style =
                        if (compactEmpty) MaterialTheme.typography.labelMedium
                        else MaterialTheme.typography.labelLarge,
                      fontWeight = FontWeight.SemiBold,
                      textAlign = TextAlign.Center,
                      maxLines = 2,
                    )
                    if (!compactEmpty) {
                      Button(
                        onClick = { showAddSheet = true },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("empty_add_favorites_button"),
                      ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add", style = MaterialTheme.typography.labelMedium)
                      }
                    }
                  }
                }
              }
            } else if (isGridLayout) {
              LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                gridItemsIndexed(
                  items = favorites,
                  key = { _, item -> item.normalizedNumber },
                  contentType = { _, _ -> "home_fav_grid_tile" },
                ) { _, fav ->
                  HomeFavoriteMiniTile(
                    favorite = fav,
                    onCall = { onCallFavorite(fav.phoneNumber, fav.displayName) },
                    onMore = { actionTarget = fav },
                  )
                }
              }
            } else {
              LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                itemsIndexed(
                  items = favorites,
                  key = { _, item -> item.normalizedNumber },
                  contentType = { _, _ -> "home_fav_col_row" },
                ) { _, fav ->
                  HomeFavoriteColumnRow(
                    favorite = fav,
                    onCall = { onCallFavorite(fav.phoneNumber, fav.displayName) },
                    onMore = { actionTarget = fav },
                    modifier = Modifier.animateItem(),
                  )
                }
              }
            }
          }
        }

        // Column 2: ALL Recent Calls
        if (homeShowRecentCalls) {
          Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            modifier =
              Modifier.weight(1f)
                .fillMaxSize()
                .testTag("home_recent_calls_section"),
          ) {
            Column(modifier = Modifier.fillMaxSize()) {
              // Recent calls column header
              Row(
                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = "Recents",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (homeShowMissedBadge && missedCallsCount > 0) {
                    Surface(
                      shape = RoundedCornerShape(6.dp),
                      color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                      Text(
                        text = "$missedCallsCount",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                      )
                    }
                  }
                }
                TextButton(
                  onClick = onOpenRecents,
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                  Text("All", style = MaterialTheme.typography.labelMedium)
                }
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))

              if (allRecentCalls.isEmpty()) {
                Box(
                  modifier = Modifier.weight(1f).fillMaxWidth().padding(10.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.History,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                      modifier = Modifier.size(28.dp),
                    )
                    Text(
                      text = "No recent calls yet",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      textAlign = TextAlign.Center,
                    )
                  }
                }
              } else {
                LazyColumn(
                  modifier = Modifier.weight(1f).fillMaxWidth(),
                  contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 84.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  items(
                    items = allRecentCalls,
                    key = { it.id },
                    contentType = { "home_recent_col_row" },
                  ) { entry ->
                    HomeRecentColumnRow(
                      entry = entry,
                      onCall = { onCallFavorite(entry.number, entry.cachedName) },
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

  if (showCustomizeHomeDialog) {
    AlertDialog(
      onDismissRequest = { showCustomizeHomeDialog = false },
      title = { Text("Customize Home Screen") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          HomeToggleRow("Search Bar", homeShowSearchBar, onToggleHomeSearchBar)
          HomeToggleRow("Quick Tool Chips", homeShowQuickTools, onToggleHomeQuickTools)
          HomeToggleRow("Recent Calls Column", homeShowRecentCalls, onToggleHomeRecentCalls)
          HomeToggleRow("Missed Call Indicator", homeShowMissedBadge, onToggleHomeMissedBadge)
        }
      },
      confirmButton = {
        Button(onClick = { showCustomizeHomeDialog = false }) { Text("Done") }
      },
    )
  }

  // Contact Picker Bottom Sheet for Adding Favorites (Paged for 15,000+ contacts)
  if (showAddSheet) {
    var localPickerSearch by remember { mutableStateOf("") }
    val activeQuery = if (pagedPickerContacts != null) pickerSearchQuery else localPickerSearch
    val existingNumbers = remember(favorites) { favorites.map { it.normalizedNumber }.toSet() }
    val filteredPickerContacts =
      remember(contacts, localPickerSearch, pagedPickerContacts) {
        if (pagedPickerContacts != null) emptyList()
        else {
          val q = localPickerSearch.trim().lowercase()
          if (q.isEmpty()) contacts
          else
            contacts.filter {
              it.displayName.lowercase().contains(q) ||
                it.allNumbers.any { n -> n.normalizedNumber.contains(q) }
            }
        }
      }

    ModalBottomSheet(onDismissRequest = {
      if (pagedPickerContacts != null) onPickerSearchQueryChange("")
      showAddSheet = false
    }) {
      Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
        Text(
          text = "Add to Favorites",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.padding(bottom = 10.dp),
        )
        OutlinedTextField(
          value = activeQuery,
          onValueChange = {
            if (pagedPickerContacts != null) onPickerSearchQueryChange(it)
            else localPickerSearch = it
          },
          placeholder = { Text("Search contacts") },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        if (!hasContactsPermission) {
          Text(
            text = "Grant Contacts access to pick from your saved contacts.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp),
          )
          Button(onClick = {
            showAddSheet = false
            onRequestPermissions()
          }) {
            Text("Grant Contacts Access")
          }
        } else {
          PagedContactPickerList(
            pagedContacts = pagedPickerContacts,
            fallbackContacts = filteredPickerContacts,
            emptyMessage = "No contacts available in the current filter.",
            modifier = Modifier.fillMaxWidth().height(360.dp),
          ) { contact ->
            val norm = PhoneNumberUtilsEx.normalize(contact.primaryNumber)
            val alreadyAdded = norm in existingNumbers
            Surface(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable(enabled = !alreadyAdded) { onAddFavorite(contact) },
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                ContactAvatar(name = contact.displayName, photoUri = contact.photoUri, size = 40.dp)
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
                  )
                }
                if (alreadyAdded) {
                  Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "Already in favorites",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                } else {
                  Icon(
                    Icons.Rounded.Add,
                    contentDescription = "Add favorite",
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  // Google Account Manager Sheet
  if (showAccountSheet) {
    ModalBottomSheet(onDismissRequest = { showAccountSheet = false }) {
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
          hasContactsPermission = hasContactsPermission,
          onToggleAccount = onToggleGoogleAccount,
          onSelectAll = onSelectAllGoogleAccounts,
          onDeselectAll = onDeselectAllGoogleAccounts,
          onSourceFilterChange = onSourceFilterChange,
          onOpenSystemAccountPicker = onOpenSystemAccountPicker,
          onRequestContactsPermission = onRequestPermissions,
        )
      }
    }
  }

  // Favorite Long-Press / Overflow Actions Sheet
  actionTarget?.let { fav ->
    val idx = favorites.indexOfFirst { it.normalizedNumber == fav.normalizedNumber }
    ModalBottomSheet(onDismissRequest = { actionTarget = null }) {
      Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ContactAvatar(name = fav.displayName, photoUri = fav.photoUri, size = 50.dp)
          Spacer(Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(text = fav.displayName, style = MaterialTheme.typography.titleLarge)
            Text(
              text = PhoneNumberUtilsEx.formatDisplayNumber(fav.phoneNumber),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        ListItem(
          headlineContent = { Text("Call") },
          leadingContent = {
            Icon(Icons.Rounded.Call, null, tint = LocalADailerColors.current.callGreen)
          },
          modifier =
            Modifier.clickable {
              actionTarget = null
              onCallFavorite(fav.phoneNumber, fav.displayName)
            },
        )
        ListItem(
          headlineContent = { Text("Send SMS") },
          leadingContent = { Icon(Icons.AutoMirrored.Rounded.Message, null) },
          modifier =
            Modifier.clickable {
              actionTarget = null
              onSendSms(fav.phoneNumber)
            },
        )
        ListItem(
          headlineContent = { Text("Copy Number") },
          leadingContent = { Icon(Icons.Rounded.ContentCopy, null) },
          modifier =
            Modifier.clickable {
              clipboard.setText(AnnotatedString(fav.phoneNumber))
              actionTarget = null
            },
        )
        ListItem(
          headlineContent = { Text("Share Contact") },
          leadingContent = { Icon(Icons.Rounded.Share, null) },
          modifier =
            Modifier.clickable {
              actionTarget = null
              onShareContact(fav.displayName, fav.phoneNumber)
            },
        )
        if (idx > 0) {
          ListItem(
            headlineContent = { Text("Move Up") },
            leadingContent = { Icon(Icons.Rounded.ArrowUpward, null) },
            modifier =
              Modifier.clickable {
                onMoveFavorite(fav.normalizedNumber, true)
                actionTarget = null
              },
          )
        }
        if (idx in 0 until favorites.lastIndex) {
          ListItem(
            headlineContent = { Text("Move Down") },
            leadingContent = { Icon(Icons.Rounded.ArrowDownward, null) },
            modifier =
              Modifier.clickable {
                onMoveFavorite(fav.normalizedNumber, false)
                actionTarget = null
              },
          )
        }
        ListItem(
          headlineContent = { Text("Remove from Favorites") },
          leadingContent = {
            Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error)
          },
          modifier =
            Modifier.clickable {
              onRemoveFavorite(fav.normalizedNumber)
              actionTarget = null
            },
        )
      }
    }
  }
}

@Composable
private fun QuickActionChip(
  label: String,
  icon: ImageVector,
  onClick: () -> Unit,
  testTag: String,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val pressScale by
    animateFloatAsState(
      targetValue = if (isPressed) 0.94f else 1f,
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
      label = "quickActionChipScale",
    )
  Surface(
    onClick = onClick,
    interactionSource = interactionSource,
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    tonalElevation = 1.dp,
    modifier =
      Modifier.defaultMinSize(minHeight = 40.dp)
        .graphicsLayer {
          scaleX = pressScale
          scaleY = pressScale
        }
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(16.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteGridCard(
  favorite: FavoriteEntity,
  latestCall: CallLogEntry?,
  onCall: () -> Unit,
  onSms: () -> Unit,
  onMore: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalADailerColors.current
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .combinedClickable(onClick = onCall, onLongClick = onMore)
        .testTag("favorite_card_${favorite.normalizedNumber}"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CallDirectionBadge(latestCall = latestCall)
        IconButton(onClick = onMore, modifier = Modifier.size(32.dp)) {
          Icon(
            Icons.Rounded.MoreVert,
            contentDescription = "Favorite options for ${favorite.displayName}",
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      ContactAvatar(name = favorite.displayName, photoUri = favorite.photoUri, size = 54.dp)
      Spacer(Modifier.height(8.dp))
      Text(
        text = favorite.displayName,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
      )
      val formattedNumber =
        remember(favorite.phoneNumber) { PhoneNumberUtilsEx.formatDisplayNumber(favorite.phoneNumber) }
      Text(
        text = formattedNumber,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
      ) {
        IconButton(onClick = onSms, modifier = Modifier.size(48.dp)) {
          Icon(
            Icons.AutoMirrored.Rounded.Message,
            contentDescription = "Message ${favorite.displayName}",
            tint = MaterialTheme.colorScheme.primary,
          )
        }
        IconButton(onClick = onCall, modifier = Modifier.size(48.dp)) {
          Icon(
            Icons.Rounded.Call,
            contentDescription = "Call ${favorite.displayName}",
            tint = semantic.callGreen,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteListRow(
  favorite: FavoriteEntity,
  latestCall: CallLogEntry?,
  onCall: () -> Unit,
  onSms: () -> Unit,
  onMore: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalADailerColors.current
  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .combinedClickable(onClick = onCall, onLongClick = onMore)
        .testTag("favorite_row_${favorite.normalizedNumber}"),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
    tonalElevation = 1.dp,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ContactAvatar(name = favorite.displayName, photoUri = favorite.photoUri, size = 46.dp)
      Spacer(Modifier.width(12.dp))
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = favorite.displayName,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          val formattedNumber =
            remember(favorite.phoneNumber) {
              PhoneNumberUtilsEx.formatDisplayNumber(favorite.phoneNumber)
            }
          Text(
            text = formattedNumber,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          CallDirectionBadge(latestCall = latestCall)
        }
      }
      Spacer(Modifier.width(4.dp))
      IconButton(
        onClick = onSms,
        modifier = Modifier.size(48.dp).testTag("favorite_sms_${favorite.normalizedNumber}"),
      ) {
        Icon(
          Icons.AutoMirrored.Rounded.Message,
          contentDescription = "Message ${favorite.displayName}",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
      }
      IconButton(
        onClick = onCall,
        modifier = Modifier.size(48.dp).testTag("favorite_call_${favorite.normalizedNumber}"),
      ) {
        Surface(
          modifier = Modifier.size(36.dp),
          shape = CircleShape,
          color = semantic.callGreen.copy(alpha = 0.14f),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              Icons.Rounded.Call,
              contentDescription = "Call ${favorite.displayName}",
              tint = semantic.callGreen,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun CallDirectionBadge(latestCall: CallLogEntry?) {
  if (latestCall == null) return
  val semantic = LocalADailerColors.current
  val (icon, tint, cd) =
    when (latestCall.type) {
      CallType.INCOMING ->
        Triple(
          Icons.AutoMirrored.Rounded.CallReceived,
          MaterialTheme.colorScheme.primary,
          "Incoming call",
        )
      CallType.OUTGOING ->
        Triple(
          Icons.AutoMirrored.Rounded.CallMade,
          semantic.callGreen,
          "Outgoing call",
        )
      CallType.MISSED,
      CallType.REJECTED ->
        Triple(
          Icons.AutoMirrored.Rounded.CallMissed,
          semantic.missedCoral,
          "Missed call",
        )
      else -> return
    }

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Icon(
      imageVector = icon,
      contentDescription = cd,
      tint = tint,
      modifier = Modifier.size(13.dp),
    )
    val relativeTime =
      remember(latestCall.timestampMillis) {
        PhoneNumberUtilsEx.formatRelativeTimestamp(latestCall.timestampMillis)
      }
    Text(
      text = relativeTime,
      style = MaterialTheme.typography.labelSmall,
      color = tint,
      maxLines = 1,
      softWrap = false,
    )
  }
}

@Composable
private fun HomeToggleRow(
  label: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(text = label, style = MaterialTheme.typography.bodyLarge)
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeFavoriteColumnRow(
  favorite: FavoriteEntity,
  onCall: () -> Unit,
  onMore: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    modifier =
      modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = 48.dp)
        .clip(RoundedCornerShape(12.dp))
        .combinedClickable(onClick = onCall, onLongClick = onMore)
        .testTag("favorite_row_${favorite.normalizedNumber}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      ContactAvatar(name = favorite.displayName, photoUri = favorite.photoUri, size = 32.dp)
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = favorite.displayName,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = favorite.phoneNumber,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Icon(
        imageVector = Icons.Rounded.Call,
        contentDescription = "Call ${favorite.displayName}",
        tint = LocalADailerColors.current.callGreen,
        modifier = Modifier.size(15.dp),
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeFavoriteMiniTile(
  favorite: FavoriteEntity,
  onCall: () -> Unit,
  onMore: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    modifier =
      Modifier.fillMaxWidth()
        .defaultMinSize(minHeight = 64.dp)
        .clip(RoundedCornerShape(12.dp))
        .combinedClickable(onClick = onCall, onLongClick = onMore)
        .testTag("favorite_card_${favorite.normalizedNumber}"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      ContactAvatar(name = favorite.displayName, photoUri = favorite.photoUri, size = 30.dp)
      Text(
        text = favorite.displayName,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
private fun HomeRecentColumnRow(
  entry: CallLogEntry,
  onCall: () -> Unit,
) {
  val semantic = LocalADailerColors.current
  val isMissed = entry.type == CallType.MISSED || entry.type == CallType.REJECTED
  val iconTint = if (isMissed) semantic.missedCoral else semantic.callGreen
  val icon =
    when (entry.type) {
      CallType.OUTGOING -> Icons.AutoMirrored.Rounded.CallMade
      CallType.MISSED, CallType.REJECTED -> Icons.AutoMirrored.Rounded.CallMissed
      else -> Icons.AutoMirrored.Rounded.CallReceived
    }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color =
      if (isMissed) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
      else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
    modifier =
      Modifier.fillMaxWidth()
        .defaultMinSize(minHeight = 48.dp)
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onCall),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = entry.type.name,
        tint = iconTint,
        modifier = Modifier.size(16.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = entry.cachedName?.takeIf { it.isNotBlank() } ?: entry.formattedNumber,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = if (isMissed) FontWeight.SemiBold else FontWeight.Medium,
          color = if (isMissed) semantic.missedCoral else MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = PhoneNumberUtilsEx.formatRelativeTimestamp(entry.timestampMillis),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

