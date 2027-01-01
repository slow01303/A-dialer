package com.example

import android.Manifest
import android.accounts.AccountManager
import android.app.Activity
import android.app.LocaleManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.LocaleList
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.data.backup.GoogleDriveBackupWorker
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppLockSection
import com.example.domain.model.CallType
import com.example.domain.model.ContactItem
import com.example.domain.model.ReminderStatus
import com.example.domain.model.SmartNumberMatch
import com.example.security.AppLockManager
import com.example.security.BiometricCapability
import com.example.telecom.CallManager
import com.example.ui.DialerViewModel
import com.example.ui.RecentsFilter
import com.example.ui.components.ActiveCallBanner
import com.example.ui.components.CallConfirmationDialog
import com.example.ui.components.ProfilePhotoCropDialog
import com.example.ui.components.SimSelectionDialog
import com.example.ui.incall.InCallActivity
import com.example.ui.screens.AppLockPinOverlay
import com.example.ui.screens.AppLockSettingsScreen
import com.example.ui.screens.BackupRestoreScreen
import com.example.ui.screens.CallRecordingsScreen
import com.example.ui.screens.CallStatsScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.GroupsScreen
import com.example.ui.screens.KeypadScreen
import com.example.ui.screens.PrivateContactsScreen
import com.example.ui.screens.RecentsScreen
import com.example.ui.screens.RemindersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.MostUsedScreen
import com.example.ui.screens.SmartNumberScannerDialog
import com.example.ui.screens.SpeedDialAssignmentSheet
import com.example.ui.screens.SpeedDialScreen
import com.example.ui.theme.MyApplicationTheme

const val ROUTE_FAVORITES = "favorites"
const val ROUTE_MOST_USED = "most_used"
const val ROUTE_RECENTS = "recents"
const val ROUTE_CONTACTS = "contacts"
const val ROUTE_GROUPS = "groups"
const val ROUTE_SPEED_DIAL = "speed_dial"
const val ROUTE_KEYPAD = "keypad"
const val ROUTE_SETTINGS = "settings"

private data class PendingPhotoCrop(
  val contact: ContactItem,
  val uri: Uri,
)
const val ROUTE_CALL_STATS = "call_stats"
const val ROUTE_CALL_RECORDINGS = "call_recordings"
const val ROUTE_REMINDERS = "reminders"
const val ROUTE_BACKUP_RESTORE = "backup_restore"
const val ROUTE_PRIVATE_CONTACTS = "private_contacts"
const val ROUTE_APP_LOCK = "app_lock"

private data class TopLevelTab(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

private val TOP_TABS =
  listOf(
    TopLevelTab(
      route = ROUTE_FAVORITES,
      labelRes = R.string.tab_favorites,
      selectedIcon = Icons.Rounded.Star,
      unselectedIcon = Icons.Outlined.StarOutline,
      testTag = "nav_tab_favorites",
    ),
    TopLevelTab(
      route = ROUTE_MOST_USED,
      labelRes = R.string.tab_most_used,
      selectedIcon = Icons.AutoMirrored.Rounded.TrendingUp,
      unselectedIcon = Icons.AutoMirrored.Outlined.TrendingUp,
      testTag = "nav_tab_most_used",
    ),
    TopLevelTab(
      route = ROUTE_CONTACTS,
      labelRes = R.string.tab_contacts,
      selectedIcon = Icons.Rounded.Contacts,
      unselectedIcon = Icons.Outlined.Contacts,
      testTag = "nav_tab_contacts",
    ),
    TopLevelTab(
      route = ROUTE_GROUPS,
      labelRes = R.string.tab_groups,
      selectedIcon = Icons.Rounded.Groups,
      unselectedIcon = Icons.Outlined.Groups,
      testTag = "nav_tab_groups",
    ),
    TopLevelTab(
      route = ROUTE_SETTINGS,
      labelRes = R.string.tab_settings,
      selectedIcon = Icons.Rounded.Settings,
      unselectedIcon = Icons.Outlined.Settings,
      testTag = "nav_tab_settings",
    ),
  )

private val TOP_TAB_INDICES = TOP_TABS.mapIndexed { index, tab -> tab.route to index }.toMap()

private val SECONDARY_ROUTES =
  setOf(
    ROUTE_RECENTS,
    ROUTE_KEYPAD,
    ROUTE_SPEED_DIAL,
    ROUTE_CALL_STATS,
    ROUTE_CALL_RECORDINGS,
    ROUTE_REMINDERS,
    ROUTE_BACKUP_RESTORE,
    ROUTE_PRIVATE_CONTACTS,
    ROUTE_APP_LOCK,
  )

class MainActivity : FragmentActivity() {

  private val viewModel: DialerViewModel by viewModels {
    object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return DialerViewModel(application) as T
      }
    }
  }
  private var launchIntoKeypad by mutableStateOf(false)
  private var launchIntoReminders by mutableStateOf(false)
  private var launchIntoRecents by mutableStateOf(false)
  private var launchIntoBackupRestore by mutableStateOf(false)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    handleIntentTriggers(intent)

    setContent {
      val preferences by viewModel.preferences.collectAsStateWithLifecycle()
      MyApplicationTheme(themeMode = preferences.themeMode) {
        ADailerAppRoot(
          viewModel = viewModel,
          openKeypadTrigger = launchIntoKeypad,
          onKeypadTriggerConsumed = { launchIntoKeypad = false },
          openRemindersTrigger = launchIntoReminders,
          onRemindersTriggerConsumed = { launchIntoReminders = false },
          openRecentsTrigger = launchIntoRecents,
          onRecentsTriggerConsumed = { launchIntoRecents = false },
          openBackupRestoreTrigger = launchIntoBackupRestore,
          onBackupRestoreTriggerConsumed = { launchIntoBackupRestore = false },
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIntentTriggers(intent)
  }

  private fun handleIntentTriggers(intent: Intent?) {
    if (intent == null) return
    when (intent.action) {
      Intent.ACTION_DIAL,
      Intent.ACTION_VIEW -> {
        val data = intent.data
        if (data?.scheme == "tel") {
          val number = data.schemeSpecificPart.orEmpty()
          if (number.isNotBlank()) {
            viewModel.setDialedNumber(number)
          }
          launchIntoKeypad = true
        } else if (intent.type == CallLog.Calls.CONTENT_TYPE) {
          val callTypeFilter = intent.getIntExtra(CallLog.Calls.EXTRA_CALL_TYPE_FILTER, -1)
          if (callTypeFilter == CallLog.Calls.MISSED_TYPE) {
            viewModel.setRecentsFilter(RecentsFilter.MISSED)
            viewModel.onMissedCallsViewed()
          } else {
            viewModel.setRecentsFilter(RecentsFilter.ALL)
          }
          launchIntoRecents = true
        }
      }
      DialerSystemRepository.ACTION_OPEN_KEYPAD_FROM_WIDGET -> {
        launchIntoKeypad = true
      }
      DialerSystemRepository.ACTION_OPEN_REMINDERS -> {
        launchIntoReminders = true
      }
      GoogleDriveBackupWorker.ACTION_OPEN_BACKUP_RESTORE -> {
        launchIntoBackupRestore = true
      }
      DialerSystemRepository.ACTION_OPEN_MISSED_CALLS -> {
        viewModel.setRecentsFilter(RecentsFilter.MISSED)
        viewModel.onMissedCallsViewed()
        launchIntoRecents = true
      }
      DialerSystemRepository.ACTION_EXTERNAL_PLACE_CALL -> {
        if (
          intent.getBooleanExtra(DialerSystemRepository.EXTRA_CLEAR_MISSED_CALL_NOTIFICATION, false)
        ) {
          viewModel.onMissedCallsViewed()
        }
        val number = intent.getStringExtra(DialerSystemRepository.EXTRA_CALL_NUMBER).orEmpty()
        val name = intent.getStringExtra(DialerSystemRepository.EXTRA_CALL_NAME)
        if (number.isNotBlank()) {
          viewModel.initiateCall(number, name)
        }
      }
    }
  }
}

@Composable
fun ADailerAppRoot(
  viewModel: DialerViewModel,
  openKeypadTrigger: Boolean = false,
  onKeypadTriggerConsumed: () -> Unit = {},
  openRemindersTrigger: Boolean = false,
  onRemindersTriggerConsumed: () -> Unit = {},
  openRecentsTrigger: Boolean = false,
  onRecentsTriggerConsumed: () -> Unit = {},
  openBackupRestoreTrigger: Boolean = false,
  onBackupRestoreTriggerConsumed: () -> Unit = {},
) {
  val context = LocalContext.current
  val navController = rememberNavController()
  val snackbarHostState = remember { SnackbarHostState() }

  // Only collect truly global app-shell state at root so keypad taps, search keystrokes,
  // paging ticks, and 150ms recording playback updates never recompose the entire shell.
  val preferences by viewModel.preferences.collectAsStateWithLifecycle()
  val pendingConfirm by viewModel.pendingCallConfirmation.collectAsStateWithLifecycle()
  val simSelectionPrompt by viewModel.simSelectionPrompt.collectAsStateWithLifecycle()
  val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
  val activeCall by CallManager.callState.collectAsStateWithLifecycle()
  val appLockConfig by viewModel.appLockConfig.collectAsStateWithLifecycle()
  val isAppLockUnlocked by viewModel.isAppLockUnlocked.collectAsStateWithLifecycle()
  val pendingDriveAuthIntent by viewModel.pendingDriveAuthIntent.collectAsStateWithLifecycle()
  val emptySpeedDialPromptSlot by viewModel.emptySpeedDialPromptSlot.collectAsStateWithLifecycle()

  var smartScannerInitialText by remember { mutableStateOf<String?>(null) }
  var clipboardMatch by remember { mutableStateOf<SmartNumberMatch?>(null) }
  var dismissedClipboardText by remember { mutableStateOf("") }

  var photoTargetContact by remember { mutableStateOf<ContactItem?>(null) }
  var pendingPhotoCrop by remember { mutableStateOf<PendingPhotoCrop?>(null) }
  var ringtoneTargetContact by remember { mutableStateOf<ContactItem?>(null) }
  var pendingZipIncludeVcf by remember { mutableStateOf(true) }
  var keypadAssignSpeedDialSlot by remember { mutableStateOf<Int?>(null) }

  val biometricCapability =
    remember(context) { AppLockManager.checkBiometricCapability(context) }

  val allDialerPermissions = remember {
    buildList {
        add(Manifest.permission.CALL_PHONE)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.WRITE_CALL_LOG)
        add(Manifest.permission.READ_CONTACTS)
        add(Manifest.permission.WRITE_CONTACTS)
        add(Manifest.permission.GET_ACCOUNTS)
        add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          add(Manifest.permission.READ_PHONE_NUMBERS)
          add(Manifest.permission.ANSWER_PHONE_CALLS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          add(Manifest.permission.POST_NOTIFICATIONS)
        }
      }
      .toTypedArray()
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
      viewModel.refreshSystemData()
    }

  val recordAudioPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission()
    ) {
      viewModel.refreshSystemData()
    }

  val defaultDialerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) {
      viewModel.refreshSystemData()
    }

  val googleAccountPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        val pickedName = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (!pickedName.isNullOrBlank()) {
          viewModel.onGoogleAccountPickedFromSystem(pickedName)
        }
      }
    }

  val photoPickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
      val target = photoTargetContact
      photoTargetContact = null
      if (uri != null && target != null) {
        pendingPhotoCrop = PendingPhotoCrop(target, uri)
      }
    }

  val ringtonePickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
      val target = ringtoneTargetContact
      ringtoneTargetContact = null
      if (result.resultCode == Activity.RESULT_OK && target != null) {
        val data = result.data
        val pickedUri: Uri? =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
          } else {
            @Suppress("DEPRECATION")
            data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
          }
        if (pickedUri == null) {
          viewModel.restoreDefaultRingtone(target)
        } else {
          viewModel.assignCustomRingtone(target, pickedUri.toString())
        }
      }
    }

  val exportJsonLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
      uri ->
      if (uri != null) viewModel.exportJsonBackup(uri)
    }

  val exportZipLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
      uri ->
      if (uri != null) viewModel.exportZipBackup(uri, pendingZipIncludeVcf)
    }

  val exportVcfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-vcard")) { uri ->
      if (uri != null) viewModel.exportVcfContacts(uri)
    }

  val restorePickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) viewModel.inspectBackupUri(uri)
    }

  val driveAuthConsentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
      viewModel.onGoogleDriveAuthActivityResult(result.data)
    }

  LaunchedEffect(pendingDriveAuthIntent) {
    pendingDriveAuthIntent?.let { sender ->
      viewModel.consumePendingDriveAuthIntent()
      runCatching {
        driveAuthConsentLauncher.launch(IntentSenderRequest.Builder(sender).build())
      }.onFailure {
        viewModel.onGoogleDriveAuthActivityResult(null)
      }
    }
  }

  val exportCsvLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
      if (uri != null) viewModel.exportStatsCsv(uri)
    }

  val exportPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) {
      uri ->
      if (uri != null) viewModel.exportStatsPdf(uri)
    }

  val requestDefaultDialer = {
    val intent = viewModel.systemRepo.createDefaultDialerIntent()
    if (intent != null) {
      defaultDialerLauncher.launch(intent)
    }
  }

  val openSystemGoogleAccountPicker = {
    val intent = viewModel.googleAccountManager.createChooseGoogleAccountIntent()
    runCatching { googleAccountPickerLauncher.launch(intent) }
  }

  val launchPhotoPicker: (ContactItem) -> Unit = { contact ->
    photoTargetContact = contact
    runCatching {
      photoPickerLauncher.launch(
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
      )
    }
  }

  val launchRingtonePicker: (ContactItem) -> Unit = { contact ->
    ringtoneTargetContact = contact
    val intent =
      viewModel.ringtoneRepo.createRingtonePickerIntent(
        existingUri = contact.customRingtoneUri,
        contactName = contact.displayName,
      )
    runCatching { ringtonePickerLauncher.launch(intent) }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onAppMovedToBackground() }
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onAppReturnedToForeground() }

  LaunchedEffect(statusMessage) {
    statusMessage?.let {
      snackbarHostState.showSnackbar(it)
      viewModel.clearStatusMessage()
    }
  }

  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = navBackStackEntry?.destination
  val currentRoute = currentDestination?.route
  val hideNavigationChrome = currentRoute in SECONDARY_ROUTES

  LaunchedEffect(openKeypadTrigger, currentDestination) {
    if (openKeypadTrigger && currentDestination != null) {
      navController.navigate(ROUTE_KEYPAD) { launchSingleTop = true }
      onKeypadTriggerConsumed()
    }
  }

  LaunchedEffect(openRemindersTrigger, currentDestination) {
    if (openRemindersTrigger && currentDestination != null) {
      navController.navigate(ROUTE_REMINDERS) { launchSingleTop = true }
      onRemindersTriggerConsumed()
    }
  }

  LaunchedEffect(openRecentsTrigger, currentDestination) {
    if (openRecentsTrigger && currentDestination != null) {
      navController.navigate(ROUTE_RECENTS) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
      }
      onRecentsTriggerConsumed()
    }
  }

  LaunchedEffect(openBackupRestoreTrigger, currentDestination) {
    if (openBackupRestoreTrigger && currentDestination != null) {
      navController.navigate(ROUTE_BACKUP_RESTORE) { launchSingleTop = true }
      onBackupRestoreTriggerConsumed()
    }
  }

  LaunchedEffect(currentRoute, preferences.clipboardNumberDetectionEnabled) {
    if (currentRoute == ROUTE_KEYPAD && preferences.clipboardNumberDetectionEnabled) {
      val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
      val clipText =
        runCatching { cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty() }
          .getOrDefault("")
      clipboardMatch =
        if (clipText.isNotBlank() && clipText != dismissedClipboardText) {
          viewModel.detectClipboardPhoneNumberAsync(clipText)
        } else {
          null
        }
    } else if (currentRoute != ROUTE_KEYPAD) {
      clipboardMatch = null
    }
  }

  val lockedSectionForRoute: AppLockSection? =
    when (currentRoute) {
      ROUTE_PRIVATE_CONTACTS -> AppLockSection.PRIVATE_CONTACTS
      ROUTE_BACKUP_RESTORE -> AppLockSection.BACKUP_RESTORE
      ROUTE_RECENTS,
      ROUTE_MOST_USED,
      ROUTE_CALL_STATS -> AppLockSection.CALL_HISTORY
      ROUTE_SETTINGS,
      ROUTE_APP_LOCK -> AppLockSection.SETTINGS
      else -> null
    }

  val isRouteLocked =
    AppLockManager.requiresUnlockForSection(lockedSectionForRoute, appLockConfig, isAppLockUnlocked)

  LaunchedEffect(currentRoute, isRouteLocked) {
    if (currentRoute == ROUTE_RECENTS && !isRouteLocked) {
      viewModel.onMissedCallsViewed()
    }
  }

  val navigateToTab: (String) -> Unit =
    remember(navController) {
      { route: String ->
        navController.navigate(route) {
          popUpTo(navController.graph.findStartDestination().id) { saveState = true }
          launchSingleTop = true
          restoreState = true
        }
      }
    }

  Box(modifier = Modifier.fillMaxSize()) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val useRail = maxWidth >= 600.dp

      Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
          if (!useRail && !hideNavigationChrome) {
            NavigationBar(
              containerColor = MaterialTheme.colorScheme.surface,
              tonalElevation = 2.dp,
              windowInsets = NavigationBarDefaults.windowInsets,
            ) {
              TOP_TABS.forEach { tab ->
                val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                val label = stringResource(tab.labelRes)
                NavigationBarItem(
                  selected = selected,
                  onClick = { navigateToTab(tab.route) },
                  icon = {
                    Icon(
                      imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                      contentDescription = label,
                    )
                  },
                  label = {
                    Text(
                      text = label,
                      fontSize = 11.sp,
                      lineHeight = 13.sp,
                      letterSpacing = 0.sp,
                      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                      maxLines = 1,
                      softWrap = false,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  colors =
                    NavigationBarItemDefaults.colors(
                      selectedIconColor = MaterialTheme.colorScheme.primary,
                      selectedTextColor = MaterialTheme.colorScheme.primary,
                      indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                      unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                      unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                  modifier = Modifier.testTag(tab.testTag),
                )
              }
            }
          }
        },
      ) { innerPadding ->
        Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
          if (useRail && !hideNavigationChrome) {
            NavigationRail(modifier = Modifier.fillMaxHeight()) {
              TOP_TABS.forEach { tab ->
                val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                val label = stringResource(tab.labelRes)
                NavigationRailItem(
                  selected = selected,
                  onClick = { navigateToTab(tab.route) },
                  icon = {
                    Icon(
                      imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                      contentDescription = label,
                    )
                  },
                  label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  modifier = Modifier.testTag(tab.testTag),
                )
              }
            }
          }

          Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            ActiveCallBanner(
              activeCall = activeCall,
              onReturnToCall = {
                context.startActivity(
                  Intent(context, InCallActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                  }
                )
              },
            )

            NavHost(
              navController = navController,
              startDestination = ROUTE_FAVORITES,
              modifier = Modifier.weight(1f),
              enterTransition = {
                val fromIdx = TOP_TAB_INDICES[initialState.destination.route]
                val toIdx = TOP_TAB_INDICES[targetState.destination.route]
                if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                  val dir = if (toIdx > fromIdx) 1 else -1
                  slideInHorizontally(
                    animationSpec = tween(210, easing = FastOutSlowInEasing),
                    initialOffsetX = { dir * (it / 10) },
                  ) + fadeIn(animationSpec = tween(190, easing = FastOutSlowInEasing))
                } else if (toIdx == null && targetState.destination.route != ROUTE_KEYPAD) {
                  slideInHorizontally(
                    animationSpec = tween(230, easing = FastOutSlowInEasing),
                    initialOffsetX = { it / 6 },
                  ) + fadeIn(animationSpec = tween(190))
                } else {
                  fadeIn(animationSpec = tween(180))
                }
              },
              exitTransition = {
                val fromIdx = TOP_TAB_INDICES[initialState.destination.route]
                val toIdx = TOP_TAB_INDICES[targetState.destination.route]
                if (fromIdx != null && toIdx != null && fromIdx != toIdx) {
                  val dir = if (toIdx > fromIdx) -1 else 1
                  slideOutHorizontally(
                    animationSpec = tween(180, easing = FastOutSlowInEasing),
                    targetOffsetX = { dir * (it / 12) },
                  ) + fadeOut(animationSpec = tween(140))
                } else {
                  fadeOut(animationSpec = tween(140))
                }
              },
              popEnterTransition = {
                val fromRoute = initialState.destination.route
                val toRoute = targetState.destination.route
                if (fromRoute !in TOP_TAB_INDICES && fromRoute != ROUTE_KEYPAD && toRoute in TOP_TAB_INDICES) {
                  slideInHorizontally(
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                    initialOffsetX = { -(it / 12) },
                  ) + fadeIn(animationSpec = tween(180))
                } else {
                  fadeIn(animationSpec = tween(180))
                }
              },
              popExitTransition = {
                val fromRoute = initialState.destination.route
                if (fromRoute !in TOP_TAB_INDICES && fromRoute != ROUTE_KEYPAD) {
                  slideOutHorizontally(
                    animationSpec = tween(200, easing = FastOutSlowInEasing),
                    targetOffsetX = { it / 6 },
                  ) + fadeOut(animationSpec = tween(160))
                } else {
                  fadeOut(animationSpec = tween(150))
                }
              },
            ) {
              composable(ROUTE_FAVORITES) {
                val favorites by viewModel.favorites.collectAsStateWithLifecycle()
                val pagedPickerContacts = viewModel.pagedPickerContacts.collectAsLazyPagingItems()
                val pickerSearchQuery by viewModel.pickerSearchQuery.collectAsStateWithLifecycle()
                val latestCallsByNormalized by viewModel.latestCallsByNormalized.collectAsStateWithLifecycle()
                val defaultDialerStatus by viewModel.defaultDialerStatus.collectAsStateWithLifecycle()
                val googleAccounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
                val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()
                val reminders by viewModel.reminders.collectAsStateWithLifecycle()
                val homeCallLog by viewModel.callLog.collectAsStateWithLifecycle()
                val activeReminderCount =
                  remember(reminders) { reminders.count { it.status != ReminderStatus.COMPLETED.name } }
                val homeMissedCount =
                  remember(homeCallLog) { homeCallLog.count { it.type == CallType.MISSED } }

                FavoritesScreen(
                  favorites = favorites,
                  pagedPickerContacts = pagedPickerContacts,
                  pickerSearchQuery = pickerSearchQuery,
                  onPickerSearchQueryChange = viewModel::setPickerSearchQuery,
                  latestCallsByNormalized = latestCallsByNormalized,
                  isGridLayout = preferences.favoritesGridLayout,
                  defaultDialerStatus = defaultDialerStatus,
                  googleAccounts = googleAccounts,
                  selectedGoogleAccounts = preferences.selectedGoogleAccounts,
                  sourceFilter = preferences.contactSourceFilter,
                  hasContactsPermission = permissionStatus.readContacts,
                  onToggleLayout = viewModel::setFavoritesGridLayout,
                  onCallFavorite = viewModel::initiateCall,
                  onSendSms = { number -> viewModel.systemRepo.openSmsIntent(number) },
                  onShareContact = { name, number -> viewModel.systemRepo.shareContact(name, number) },
                  onAddFavorite = { contact ->
                    viewModel.addFavorite(
                      contactId = contact.id,
                      displayName = contact.displayName,
                      phoneNumber = contact.primaryNumber,
                      photoUri = contact.photoUri,
                    )
                  },
                  onRemoveFavorite = viewModel::removeFavorite,
                  onMoveFavorite = viewModel::moveFavorite,
                  onOpenKeypad = { navController.navigate(ROUTE_KEYPAD) { launchSingleTop = true } },
                  onOpenSettings = { navigateToTab(ROUTE_SETTINGS) },
                  onRequestDefaultDialer = requestDefaultDialer,
                  onRequestPermissions = { permissionLauncher.launch(allDialerPermissions) },
                  onToggleGoogleAccount = viewModel::toggleGoogleAccount,
                  onSelectAllGoogleAccounts = viewModel::selectAllGoogleAccounts,
                  onDeselectAllGoogleAccounts = viewModel::deselectAllGoogleAccounts,
                  onSourceFilterChange = viewModel::setContactSourceFilter,
                  onOpenSystemAccountPicker = { openSystemGoogleAccountPicker() },
                  activeReminderCount = activeReminderCount,
                  onOpenCallStats = {
                    navController.navigate(ROUTE_CALL_STATS) { launchSingleTop = true }
                  },
                  onOpenReminders = {
                    navController.navigate(ROUTE_REMINDERS) { launchSingleTop = true }
                  },
                  onOpenBackupRestore = {
                    navController.navigate(ROUTE_BACKUP_RESTORE) { launchSingleTop = true }
                  },
                  onOpenPrivateContacts = {
                    navController.navigate(ROUTE_PRIVATE_CONTACTS) { launchSingleTop = true }
                  },
                  onOpenAppLock = {
                    navController.navigate(ROUTE_APP_LOCK) { launchSingleTop = true }
                  },
                  onOpenSmartScanner = { smartScannerInitialText = "" },
                  onOpenCallRecordings = {
                    navController.navigate(ROUTE_CALL_RECORDINGS) { launchSingleTop = true }
                  },
                  recentCallsPreview = homeCallLog.take(3),
                  allRecentCalls = homeCallLog,
                  missedCallsCount = homeMissedCount,
                  homeShowSearchBar = preferences.homeShowSearchBar,
                  homeShowQuickTools = preferences.homeShowQuickTools,
                  homeShowRecentCalls = preferences.homeShowRecentCalls,
                  homeShowMissedBadge = preferences.homeShowMissedBadge,
                  onOpenSearch = {
                    navController.navigate(ROUTE_CONTACTS) {
                      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                      launchSingleTop = true
                      restoreState = true
                    }
                  },
                  onOpenRecents = {
                    navController.navigate(ROUTE_RECENTS) { launchSingleTop = true }
                  },
                  onToggleHomeSearchBar = viewModel::setHomeShowSearchBar,
                  onToggleHomeQuickTools = viewModel::setHomeShowQuickTools,
                  onToggleHomeRecentCalls = viewModel::setHomeShowRecentCalls,
                  onToggleHomeMissedBadge = viewModel::setHomeShowMissedBadge,
                )
              }

              composable(ROUTE_MOST_USED) {
                val callLog by viewModel.callLog.collectAsStateWithLifecycle()
                val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()

                MostUsedScreen(
                  callLog = callLog,
                  permissionStatus = permissionStatus,
                  onCallContact = viewModel::initiateCall,
                  onOpenCallStats = {
                    navController.navigate(ROUTE_CALL_STATS) { launchSingleTop = true }
                  },
                  onRequestCallLogPermission = {
                    permissionLauncher.launch(allDialerPermissions)
                  },
                )
              }

              composable(ROUTE_RECENTS) {
                val callLog by viewModel.filteredCallLog.collectAsStateWithLifecycle()
                val recentsFilter by viewModel.recentsFilter.collectAsStateWithLifecycle()
                val recentsSearchQuery by viewModel.recentsSearchQuery.collectAsStateWithLifecycle()
                val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()
                val favorites by viewModel.favorites.collectAsStateWithLifecycle()
                val callNotes by viewModel.callNotesMap.collectAsStateWithLifecycle()
                val blockedNumbers by viewModel.blockedNumbers.collectAsStateWithLifecycle()

                RecentsScreen(
                  callLog = callLog,
                  selectedFilter = recentsFilter,
                  searchQuery = recentsSearchQuery,
                  permissionStatus = permissionStatus,
                  favorites = favorites,
                  callNotes = callNotes,
                  blockedNumbers = blockedNumbers,
                  onFilterSelect = viewModel::setRecentsFilter,
                  onSearchQueryChange = viewModel::setRecentsSearchQuery,
                  onCallBack = viewModel::initiateCall,
                  onSendSms = { number -> viewModel.systemRepo.openSmsIntent(number) },
                  onShareNumber = { name, number -> viewModel.systemRepo.shareContact(name, number) },
                  onToggleFavorite = { name, number, photo ->
                    viewModel.toggleFavorite("", name, number, photo)
                  },
                  onPrefillKeypad = { num ->
                    viewModel.setDialedNumber(num)
                    navController.navigate(ROUTE_KEYPAD) { launchSingleTop = true }
                  },
                  onAddContact = { num -> viewModel.systemRepo.openAddContactIntent(num) },
                  onToggleBlock = viewModel::toggleBlockNumber,
                  onSaveCallNote = viewModel::saveCallNote,
                  onDeleteEntry = viewModel::deleteCallLogEntry,
                  onRequestCallLogPermission = {
                    permissionLauncher.launch(allDialerPermissions)
                  },
                  onScheduleReminder = { name, number, millis, note, priority ->
                    viewModel.scheduleReminder(0L, name, number, millis, note, priority)
                  },
                  onOpenSmartScanner = { number -> smartScannerInitialText = number },
                  onClearAllCallLog = viewModel::clearAllCallLog,
                  onReportSpamAndBlock = { num, display ->
                    viewModel.reportSpamAndBlock(num, display)
                  },
                  onOpenCallStats = {
                    navController.navigate(ROUTE_CALL_STATS) { launchSingleTop = true }
                  },
                )
              }

              composable(ROUTE_CONTACTS) {
                val pagedContacts = viewModel.pagedContacts.collectAsLazyPagingItems()
                val contactsLoadSummary by viewModel.contactsLoadSummary.collectAsStateWithLifecycle()
                val contactQuery by viewModel.contactSearchQuery.collectAsStateWithLifecycle()
                val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()
                val favorites by viewModel.favorites.collectAsStateWithLifecycle()
                val speedDials by viewModel.speedDials.collectAsStateWithLifecycle()
                val blockedNumbers by viewModel.blockedNumbers.collectAsStateWithLifecycle()
                val googleAccounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
                val duplicateGroups by viewModel.duplicateContactGroups.collectAsStateWithLifecycle()
                val contactGroups by viewModel.contactGroups.collectAsStateWithLifecycle()
                val allGroupMembers by viewModel.allGroupMembers.collectAsStateWithLifecycle()
                val contactCustomMetaMap by viewModel.contactCustomMeta.collectAsStateWithLifecycle()

                ContactsScreen(
                  pagedContacts = pagedContacts,
                  loadingSummary = contactsLoadSummary,
                  searchQuery = contactQuery,
                  permissionStatus = permissionStatus,
                  favorites = favorites,
                  speedDials = speedDials,
                  blockedNumbers = blockedNumbers,
                  googleAccounts = googleAccounts,
                  selectedGoogleAccounts = preferences.selectedGoogleAccounts,
                  sourceFilter = preferences.contactSourceFilter,
                  sortOrder = preferences.contactSortOrder,
                  duplicateGroups = duplicateGroups,
                  contactGroups = contactGroups,
                  allGroupMembers = allGroupMembers,
                  ringtoneTitleResolver = viewModel.ringtoneRepo::resolveRingtoneTitle,
                  onSearchQueryChange = viewModel::setContactSearchQuery,
                  onSortOrderChange = viewModel::setContactSortOrder,
                  onCallContact = viewModel::initiateCall,
                  onSendSms = { number -> viewModel.systemRepo.openSmsIntent(number) },
                  onShareContact = { name, number -> viewModel.systemRepo.shareContact(name, number) },
                  onToggleFavorite = { contact ->
                    viewModel.toggleFavorite(
                      contactId = contact.id,
                      displayName = contact.displayName,
                      phoneNumber = contact.primaryNumber,
                      photoUri = contact.photoUri,
                    )
                  },
                  onCreateContact = { name, number, acct, groupIds, email, company ->
                    viewModel.createContact(name, number, acct, groupIds, email, company)
                  },
                  onUpdateContact = { contact, newName, newNumber, email, company ->
                    viewModel.updateContact(contact, newName, newNumber, email, company)
                  },
                  onRetryLoad = viewModel::forceRefreshContacts,
                  onPickContactPhoto = launchPhotoPicker,
                  onMergeDuplicateContacts = viewModel::mergeDuplicateContacts,
                  onSaveContactGroups = viewModel::setGroupsForContact,
                  onPickRingtone = launchRingtonePicker,
                  onPreviewRingtone = viewModel::previewRingtone,
                  onStopRingtonePreview = viewModel::stopRingtonePreview,
                  onRestoreDefaultRingtone = viewModel::restoreDefaultRingtone,
                  onScheduleReminder = { name, number, millis, note, priority ->
                    viewModel.scheduleReminder(0L, name, number, millis, note, priority)
                  },
                  onMoveToPrivate = { c -> viewModel.markContactPrivate(c) },
                  onDeleteContact = viewModel::deleteContact,
                  onOpenContactSystem = { contact ->
                    viewModel.systemRepo.openContactDetailIntent(contact)
                  },
                  onAssignSpeedDial = viewModel::assignSpeedDial,
                  onToggleBlock = viewModel::toggleBlockNumber,
                  onToggleGoogleAccount = viewModel::toggleGoogleAccount,
                  onSelectAllGoogleAccounts = viewModel::selectAllGoogleAccounts,
                  onDeselectAllGoogleAccounts = viewModel::deselectAllGoogleAccounts,
                  onSourceFilterChange = viewModel::setContactSourceFilter,
                  onOpenSystemAccountPicker = { openSystemGoogleAccountPicker() },
                  onRequestContactsPermission = {
                    permissionLauncher.launch(allDialerPermissions)
                  },
                  contactCustomMetaMap = contactCustomMetaMap,
                  onSaveContactCustomMeta = viewModel::saveContactCustomMeta,
                )
              }

              composable(ROUTE_GROUPS) {
                val contactGroups by viewModel.contactGroups.collectAsStateWithLifecycle()
                val allGroupMembers by viewModel.allGroupMembers.collectAsStateWithLifecycle()
                val groupResolvedContacts by viewModel.groupResolvedContacts.collectAsStateWithLifecycle()
                val pagedPickerContacts = viewModel.pagedPickerContacts.collectAsLazyPagingItems()
                val pickerSearchQuery by viewModel.pickerSearchQuery.collectAsStateWithLifecycle()
                val allCallLog by viewModel.callLog.collectAsStateWithLifecycle()

                GroupsScreen(
                  groups = contactGroups,
                  allMembers = allGroupMembers,
                  resolvedGroupContacts = groupResolvedContacts,
                  pagedPickerContacts = pagedPickerContacts,
                  pickerSearchQuery = pickerSearchQuery,
                  onPickerSearchQueryChange = viewModel::setPickerSearchQuery,
                  callLog = allCallLog,
                  groupSortOrder = preferences.groupSortOrder,
                  onSortOrderChange = viewModel::setGroupSortOrder,
                  onCreateGroup = viewModel::createGroup,
                  onRenameGroup = viewModel::renameGroup,
                  onDeleteGroup = viewModel::deleteGroup,
                  onAddContactsToGroup = viewModel::addContactsToGroup,
                  onRemoveContactFromGroup = viewModel::removeContactFromGroup,
                  onCallNumber = viewModel::initiateCall,
                  onSendSms = { number -> viewModel.systemRepo.openSmsIntent(number) },
                )
              }

              composable(ROUTE_SPEED_DIAL) {
                val speedDials by viewModel.speedDials.collectAsStateWithLifecycle()
                val pagedPickerContacts = viewModel.pagedPickerContacts.collectAsLazyPagingItems()
                val pickerSearchQuery by viewModel.pickerSearchQuery.collectAsStateWithLifecycle()
                val existingSpeedDialContactIds by viewModel.existingSpeedDialContactIds.collectAsStateWithLifecycle()
                val contactsLoaded by viewModel.contactsLoaded.collectAsStateWithLifecycle()
                val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()

                SpeedDialScreen(
                  speedDials = speedDials,
                  pagedPickerContacts = pagedPickerContacts,
                  pickerSearchQuery = pickerSearchQuery,
                  onPickerSearchQueryChange = viewModel::setPickerSearchQuery,
                  existingContactIds = existingSpeedDialContactIds,
                  onLookupContact = { cid ->
                    viewModel.contactsRepo.hydrateContactsBatch(listOf(cid)).firstOrNull()
                  },
                  contactsLoaded = contactsLoaded,
                  hasContactsPermission = permissionStatus.readContacts,
                  onCallSlot = viewModel::handleSpeedDialSlot,
                  onAssignContact = viewModel::assignSpeedDial,
                  onRemoveSlot = viewModel::removeSpeedDial,
                  onRequestContactsPermission = { permissionLauncher.launch(allDialerPermissions) },
                )
              }

              composable(
                route = ROUTE_KEYPAD,
                enterTransition = {
                  slideInVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)) { it / 5 } +
                    fadeIn(animationSpec = tween(200))
                },
                exitTransition = { fadeOut(animationSpec = tween(150)) },
                popEnterTransition = { fadeIn(animationSpec = tween(200)) },
                popExitTransition = {
                  slideOutVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) { it / 5 } +
                    fadeOut(animationSpec = tween(180))
                },
              ) {
                val dialedNumber by viewModel.dialedNumber.collectAsStateWithLifecycle()
                val t9Results by viewModel.t9Results.collectAsStateWithLifecycle()
                val speedDials by viewModel.speedDials.collectAsStateWithLifecycle()
                val starredContacts by viewModel.starredContacts.collectAsStateWithLifecycle()
                val defaultDialerStatus by viewModel.defaultDialerStatus.collectAsStateWithLifecycle()
                val availableAccounts by viewModel.availableAccounts.collectAsStateWithLifecycle()

                KeypadScreen(
                  dialedNumber = dialedNumber,
                  t9Results = t9Results,
                  speedDials = speedDials,
                  starredContacts = starredContacts,
                  defaultDialerStatus = defaultDialerStatus,
                  hapticsEnabled = preferences.hapticFeedbackEnabled,
                  availableAccounts = availableAccounts,
                  selectedAccountId = preferences.preferredPhoneAccountId,
                  onBack = { navController.popBackStack() },
                  onDigitPress = viewModel::appendDigit,
                  onPasteNumber = viewModel::pasteNumber,
                  onBackspace = viewModel::deleteLastDigit,
                  onClearAll = viewModel::clearDialedNumber,
                  onCallClick = viewModel::initiateCall,
                  onSpeedDialLongPress = viewModel::handleSpeedDialSlot,
                  onAddContact = { num -> viewModel.systemRepo.openAddContactIntent(num) },
                  onRequestDefaultDialer = requestDefaultDialer,
                  onRequestPhonePermission = { permissionLauncher.launch(allDialerPermissions) },
                  onSelectAccount = viewModel::setPreferredAccount,
                  onOpenSettings = {
                    navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                  },
                  clipboardDetectedNumber = clipboardMatch,
                  onUseClipboardMatch = { match ->
                    viewModel.setDialedNumber(match.e164Normalized)
                    clipboardMatch = null
                  },
                  onDismissClipboardMatch = {
                    dismissedClipboardText = clipboardMatch?.originalText.orEmpty()
                    clipboardMatch = null
                  },
                  onOpenSmartScanner = { initial -> smartScannerInitialText = initial },
                )
              }

              composable(ROUTE_SETTINGS) {
                val defaultDialerStatus by viewModel.defaultDialerStatus.collectAsStateWithLifecycle()
                val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()
                val availableAccounts by viewModel.availableAccounts.collectAsStateWithLifecycle()
                val googleAccounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
                val speedDials by viewModel.speedDials.collectAsStateWithLifecycle()
                val blockedNumbers by viewModel.blockedNumbers.collectAsStateWithLifecycle()
                val contactRingtones by viewModel.contactRingtones.collectAsStateWithLifecycle()
                val callRecordings by viewModel.callRecordings.collectAsStateWithLifecycle()

                SettingsScreen(
                  defaultDialerStatus = defaultDialerStatus,
                  preferences = preferences,
                  permissionStatus = permissionStatus,
                  availableAccounts = availableAccounts,
                  googleAccounts = googleAccounts,
                  speedDials = speedDials,
                  blockedNumbers = blockedNumbers,
                  onBack = { navigateToTab(ROUTE_FAVORITES) },
                  showBackButton = false,
                  onOpenSpeedDial = {
                    navController.navigate(ROUTE_SPEED_DIAL) { launchSingleTop = true }
                  },
                  onRequestDefaultDialer = requestDefaultDialer,
                  onToggleGoogleAccount = viewModel::toggleGoogleAccount,
                  onSelectAllGoogleAccounts = viewModel::selectAllGoogleAccounts,
                  onDeselectAllGoogleAccounts = viewModel::deselectAllGoogleAccounts,
                  onSourceFilterChange = viewModel::setContactSourceFilter,
                  onOpenSystemAccountPicker = { openSystemGoogleAccountPicker() },
                  onThemeModeChange = viewModel::setThemeMode,
                  onSortOrderChange = viewModel::setContactSortOrder,
                  onFavoritesLayoutChange = viewModel::setFavoritesGridLayout,
                  onToggleDialpadTones = viewModel::setDialpadTones,
                  onToggleHaptics = viewModel::setHapticFeedback,
                  onToggleConfirmBeforeCall = viewModel::setConfirmBeforeCall,
                  onToggleAutoSpeaker = viewModel::setAutoSpeakerOnCall,
                  onSelectAccount = viewModel::setPreferredAccount,
                  onRemoveSpeedDial = viewModel::removeSpeedDial,
                  onAddBlockedNumber = viewModel::addManualBlockedNumber,
                  onUnblockNumber = viewModel::toggleBlockNumber,
                  onRequestAllPermissions = { permissionLauncher.launch(allDialerPermissions) },
                  appLockConfig = appLockConfig,
                  contactRingtones = contactRingtones,
                  onOpenAppLock = { navController.navigate(ROUTE_APP_LOCK) { launchSingleTop = true } },
                  onOpenPrivateContacts = {
                    navController.navigate(ROUTE_PRIVATE_CONTACTS) { launchSingleTop = true }
                  },
                  onOpenBackupRestore = {
                    navController.navigate(ROUTE_BACKUP_RESTORE) { launchSingleTop = true }
                  },
                  onOpenCallStats = {
                    navController.navigate(ROUTE_CALL_STATS) { launchSingleTop = true }
                  },
                  onOpenReminders = {
                    navController.navigate(ROUTE_REMINDERS) { launchSingleTop = true }
                  },
                  onOpenSmartScanner = { smartScannerInitialText = "" },
                  onToggleHidePrivateCalls = viewModel::setHidePrivateCallsInRecents,
                  onToggleClipboardDetection = viewModel::setClipboardNumberDetection,
                  onToggleIncomingCallVibration = viewModel::setIncomingCallVibrationEnabled,
                  onToggleVibrateInVibrateMode = viewModel::setVibrateInVibrateModeEnabled,
                  onSelectVibrationPattern = viewModel::setIncomingCallVibrationPattern,
                  onPreviewVibrationPattern = viewModel::previewIncomingVibrationPattern,
                  onPreviewRingtone = viewModel::previewRingtone,
                  onRestoreDefaultRingtoneById = viewModel::restoreDefaultRingtoneById,
                  recordingsCount = callRecordings.size,
                  onOpenCallRecordings = {
                    navController.navigate(ROUTE_CALL_RECORDINGS) { launchSingleTop = true }
                  },
                  onToggleAutoRecord = { enabled ->
                    viewModel.setAutoRecordCalls(enabled)
                    if (enabled && !permissionStatus.recordAudio) {
                      recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                  },
                  onSelectAutoRecordRule = viewModel::setAutoRecordRule,
                  onRequestRecordAudioPermission = {
                    recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                  },
                  onToggleBlockPrivateNumbers = viewModel::setBlockPrivateNumbers,
                  onToggleFlashOnIncomingCall = viewModel::setFlashOnIncomingCall,
                  onToggleVibrateOnCallConnect = viewModel::setVibrateOnCallConnect,
                  onToggleVibrateOnCallDisconnect = viewModel::setVibrateOnCallDisconnect,
                  onToggleHomeSearchBar = viewModel::setHomeShowSearchBar,
                  onToggleHomeQuickTools = viewModel::setHomeShowQuickTools,
                  onToggleHomeRecentCalls = viewModel::setHomeShowRecentCalls,
                  onToggleHomeMissedBadge = viewModel::setHomeShowMissedBadge,
                  onSelectAppLanguage = { language ->
                    viewModel.setAppLanguage(language)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                      runCatching {
                        val lm = context.getSystemService(LocaleManager::class.java)
                        lm?.applicationLocales =
                          if (language == AppLanguage.SYSTEM || language.tag.isBlank()) {
                            LocaleList.getEmptyLocaleList()
                          } else {
                            LocaleList.forLanguageTags(language.tag)
                          }
                      }
                    }
                  },
                )
              }

              composable(ROUTE_CALL_STATS) {
                val callStatsSummary by viewModel.callStatsSummary.collectAsStateWithLifecycle()
                val statsFilter by viewModel.statsFilter.collectAsStateWithLifecycle()
                val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()

                CallStatsScreen(
                  summary = callStatsSummary,
                  selectedFilter = statsFilter,
                  permissionStatus = permissionStatus,
                  onSelectFilter = viewModel::setStatsFilter,
                  onExportCsv = {
                    runCatching { exportCsvLauncher.launch("adailer_call_stats.csv") }
                  },
                  onExportPdf = {
                    runCatching { exportPdfLauncher.launch("adailer_call_stats.pdf") }
                  },
                  onCallContact = viewModel::initiateCall,
                  onRequestCallLogPermission = { permissionLauncher.launch(allDialerPermissions) },
                  onBack = { navController.popBackStack() },
                )
              }

              composable(ROUTE_CALL_RECORDINGS) {
                val callRecordings by viewModel.callRecordings.collectAsStateWithLifecycle()
                val recordingPlaybackState by viewModel.recordingPlaybackState.collectAsStateWithLifecycle()
                val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()

                CallRecordingsScreen(
                  recordings = callRecordings,
                  playbackState = recordingPlaybackState,
                  autoRecordEnabled = preferences.autoRecordCalls,
                  hasRecordAudioPermission = permissionStatus.recordAudio,
                  onTogglePlayPause = viewModel::toggleRecordingPlayPause,
                  onSeekTo = viewModel::seekRecordingPlayback,
                  onSkipBy = viewModel::skipRecordingPlayback,
                  onCycleSpeed = viewModel::cycleRecordingPlaybackSpeed,
                  onStopPlayback = viewModel::stopRecordingPlayback,
                  onDismissPlaybackError = viewModel::clearRecordingPlaybackError,
                  onToggleStarred = viewModel::toggleRecordingStarred,
                  onUpdateNotes = viewModel::updateRecordingNotes,
                  onDeleteRecording = viewModel::deleteRecording,
                  onShareRecording = viewModel::shareRecording,
                  onCallBack = viewModel::initiateCall,
                  onRequestRecordAudioPermission = {
                    recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                  },
                  onOpenSettings = {
                    navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                  },
                  onBack = { navController.popBackStack() },
                )
              }

              composable(ROUTE_REMINDERS) {
                val reminders by viewModel.reminders.collectAsStateWithLifecycle()
                val pagedPickerContacts = viewModel.pagedPickerContacts.collectAsLazyPagingItems()
                val pickerSearchQuery by viewModel.pickerSearchQuery.collectAsStateWithLifecycle()

                RemindersScreen(
                  reminders = reminders,
                  pagedPickerContacts = pagedPickerContacts,
                  pickerSearchQuery = pickerSearchQuery,
                  onPickerSearchQueryChange = viewModel::setPickerSearchQuery,
                  onScheduleReminder = viewModel::scheduleReminder,
                  onSnooze = { id -> viewModel.snoozeReminder(id) },
                  onMarkCompleted = viewModel::markReminderCompleted,
                  onDelete = viewModel::deleteReminder,
                  onCall = viewModel::initiateCall,
                  onBack = { navController.popBackStack() },
                )
              }

              composable(ROUTE_BACKUP_RESTORE) {
                val backupBusy by viewModel.backupBusy.collectAsStateWithLifecycle()
                val backupHistory by viewModel.backupHistory.collectAsStateWithLifecycle()
                val pendingBackupPreview by viewModel.pendingBackupPreview.collectAsStateWithLifecycle()
                val googleAccounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
                val driveBackups by viewModel.driveBackups.collectAsStateWithLifecycle()
                val driveBackupsLoading by viewModel.driveBackupsLoading.collectAsStateWithLifecycle()

                BackupRestoreScreen(
                  isBusy = backupBusy,
                  backupHistory = backupHistory,
                  pendingPreview = pendingBackupPreview,
                  googleAccounts = googleAccounts,
                  preferences = preferences,
                  driveBackups = driveBackups,
                  isDriveBackupsLoading = driveBackupsLoading,
                  onConnectGoogleDrive = viewModel::connectGoogleDrive,
                  onDisconnectGoogleDrive = viewModel::disconnectGoogleDrive,
                  onToggleGoogleDriveAutoBackup = viewModel::setGoogleDriveAutoBackup,
                  onToggleGoogleDriveWifiOnly = viewModel::setGoogleDriveWifiOnly,
                  onToggleGoogleDriveIncludeContacts = viewModel::setGoogleDriveIncludeContacts,
                  onBackupToGoogleDriveNow = viewModel::backupToGoogleDriveNow,
                  onRefreshGoogleDriveBackups = viewModel::loadGoogleDriveBackups,
                  onSelectGoogleDriveBackup = viewModel::inspectGoogleDriveBackup,
                  onExportJson = {
                    runCatching { exportJsonLauncher.launch("adailer_backup.json") }
                  },
                  onExportZip = { includeVcf ->
                    pendingZipIncludeVcf = includeVcf
                    runCatching { exportZipLauncher.launch("adailer_backup.zip") }
                  },
                  onExportVcf = {
                    runCatching { exportVcfLauncher.launch("adailer_contacts.vcf") }
                  },
                  onPickRestoreFile = {
                    runCatching {
                      restorePickerLauncher.launch(
                        arrayOf("application/json", "application/zip", "text/x-vcard", "text/vcard", "*/*")
                      )
                    }
                  },
                  onConfirmRestore = viewModel::confirmRestoreFromPreview,
                  onDismissPreview = viewModel::dismissBackupPreview,
                  onBack = { navController.popBackStack() },
                )
              }

              composable(ROUTE_PRIVATE_CONTACTS) {
                val privateContacts by viewModel.decryptedPrivateContacts.collectAsStateWithLifecycle()
                val pagedPickerContacts = viewModel.pagedPickerContacts.collectAsLazyPagingItems()
                val pickerSearchQuery by viewModel.pickerSearchQuery.collectAsStateWithLifecycle()

                PrivateContactsScreen(
                  privateContacts = privateContacts,
                  pagedPickerContacts = pagedPickerContacts,
                  pickerSearchQuery = pickerSearchQuery,
                  onPickerSearchQueryChange = viewModel::setPickerSearchQuery,
                  hideCallDetailsPref = preferences.hidePrivateCallsInRecents,
                  onToggleHideCallDetailsPref = viewModel::setHidePrivateCallsInRecents,
                  onCreateVaultContact = viewModel::createVaultOnlyContact,
                  onMoveContactToPrivate = { c -> viewModel.markContactPrivate(c) },
                  onToggleContactCallHiding = viewModel::togglePrivateCallDetails,
                  onRemovePrivate = viewModel::removePrivateContact,
                  onCall = viewModel::initiateCall,
                  onSendSms = { num -> viewModel.systemRepo.openSmsIntent(num) },
                  onOpenAppLockSettings = {
                    navController.navigate(ROUTE_APP_LOCK) { launchSingleTop = true }
                  },
                  onBack = { navController.popBackStack() },
                )
              }

              composable(ROUTE_APP_LOCK) {
                AppLockSettingsScreen(
                  config = appLockConfig,
                  biometricCapability = biometricCapability,
                  onSetupOrChangePin = viewModel::setupOrChangePin,
                  onDisableAppLock = viewModel::disableAppLock,
                  onUpdateSettings = viewModel::updateAppLockSettings,
                  onLockNow = {
                    viewModel.lockSessionNow()
                    navController.popBackStack()
                  },
                  onBack = { navController.popBackStack() },
                )
              }
            }
          }
        }
      }
    }

    if (isRouteLocked) {
      val sectionLabel =
        if (appLockConfig.lockEntireApp) "A-Dailer"
        else lockedSectionForRoute?.label ?: "Section"
      val bioAvailable =
        biometricCapability == BiometricCapability.AVAILABLE_STRONG_OR_WEAK ||
          biometricCapability == BiometricCapability.DEVICE_CREDENTIAL_ONLY
      AppLockPinOverlay(
        sectionLabel = sectionLabel,
        biometricAvailable = bioAvailable,
        biometricEnabled = appLockConfig.biometricEnabled,
        onVerifyPin = viewModel::verifyPinToUnlock,
        onRequestBiometric = {
          val activity = context as? FragmentActivity
          if (activity != null) {
            AppLockManager.showBiometricPrompt(
              activity = activity,
              title = "Unlock $sectionLabel",
              onSuccess = { viewModel.unlockFromBiometric() },
              onError = {},
            )
          }
        },
        onCancelSectionBack =
          if (!appLockConfig.lockEntireApp && navController.previousBackStackEntry != null) {
            { navController.popBackStack() }
          } else null,
      )
    }
  }

  smartScannerInitialText?.let { initial ->
    val pagedPickerContacts = viewModel.pagedPickerContacts.collectAsLazyPagingItems()
    val pickerSearchQuery by viewModel.pickerSearchQuery.collectAsStateWithLifecycle()
    SmartNumberScannerDialog(
      initialText = initial,
      pagedPickerContacts = pagedPickerContacts,
      pickerSearchQuery = pickerSearchQuery,
      onPickerSearchQueryChange = viewModel::setPickerSearchQuery,
      extractNumbers = viewModel::extractSmartNumbers,
      extractNumbersAsync = viewModel::extractSmartNumbersAsync,
      onDismiss = { smartScannerInitialText = null },
      onCall = viewModel::initiateCall,
      onSendSms = { number -> viewModel.systemRepo.openSmsIntent(number) },
      onUseInKeypad = { num ->
        viewModel.setDialedNumber(num)
        navController.navigate(ROUTE_KEYPAD) { launchSingleTop = true }
      },
      onCreateContact = { num -> viewModel.systemRepo.openAddContactIntent(num) },
      onAddToExistingContact = viewModel::addNumberToExistingContact,
      onScheduleReminder = { name, number, millis, note, priority ->
        viewModel.scheduleReminder(0L, name, number, millis, note, priority)
      },
      onAssignSpeedDial = viewModel::assignRawNumberSpeedDial,
    )
  }

  if (simSelectionPrompt != null) {
    val availableAccounts by viewModel.availableAccounts.collectAsStateWithLifecycle()
    SimSelectionDialog(
      prompt = simSelectionPrompt,
      accounts = availableAccounts,
      onSelectSim = viewModel::callWithSelectedSim,
      onDismiss = viewModel::dismissSimPrompt,
    )
  }

  CallConfirmationDialog(
    pending = pendingConfirm,
    onConfirm = viewModel::confirmPendingCall,
    onDismiss = viewModel::dismissPendingCall,
  )

  emptySpeedDialPromptSlot?.let { slot ->
    AlertDialog(
      onDismissRequest = viewModel::dismissEmptySpeedDialPrompt,
      title = { Text("Speed Dial #$slot is Empty") },
      text = {
        Text(
          if (slot == 1) {
            "No contact is assigned to Speed Dial #1. Would you like to assign a contact or call Voicemail?"
          } else {
            "No contact is assigned to Speed Dial #$slot. Would you like to assign a contact now?"
          }
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.dismissEmptySpeedDialPrompt()
            keypadAssignSpeedDialSlot = slot
          },
          modifier = Modifier.testTag("empty_speed_dial_assign_button"),
        ) {
          Text("Assign Contact")
        }
      },
      dismissButton = {
        Row {
          if (slot == 1) {
            TextButton(
              onClick = {
                viewModel.dismissEmptySpeedDialPrompt()
                viewModel.callVoicemail()
              }
            ) {
              Text("Voicemail")
            }
          }
          TextButton(onClick = viewModel::dismissEmptySpeedDialPrompt) {
            Text("Cancel")
          }
        }
      },
    )
  }

  keypadAssignSpeedDialSlot?.let { targetSlot ->
    val speedDials by viewModel.speedDials.collectAsStateWithLifecycle()
    val pagedPickerContacts = viewModel.pagedPickerContacts.collectAsLazyPagingItems()
    val pickerSearchQuery by viewModel.pickerSearchQuery.collectAsStateWithLifecycle()
    val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()
    SpeedDialAssignmentSheet(
      initialSlot = targetSlot,
      speedDials = speedDials,
      pagedPickerContacts = pagedPickerContacts,
      pickerSearchQuery = pickerSearchQuery,
      onPickerSearchQueryChange = viewModel::setPickerSearchQuery,
      onLookupContact = { cid ->
        viewModel.contactsRepo.hydrateContactsBatch(listOf(cid)).firstOrNull()
      },
      hasContactsPermission = permissionStatus.readContacts,
      onAssign = { chosenSlot, contact, number ->
        viewModel.assignSpeedDial(chosenSlot, contact, number)
        keypadAssignSpeedDialSlot = null
      },
      onRequestContactsPermission = { permissionLauncher.launch(allDialerPermissions) },
      onDismiss = { keypadAssignSpeedDialSlot = null },
    )
  }

  pendingPhotoCrop?.let { pending ->
    ProfilePhotoCropDialog(
      contact = pending.contact,
      imageUri = pending.uri,
      onDismiss = { pendingPhotoCrop = null },
      onCroppedUriReady = { croppedUri ->
        pendingPhotoCrop = null
        viewModel.updateContactPhoto(pending.contact, croppedUri)
      },
    )
  }
}
