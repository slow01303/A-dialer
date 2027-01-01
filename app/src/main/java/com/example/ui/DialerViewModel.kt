package com.example.ui

import android.app.Application
import android.content.Intent
import android.content.IntentSender
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import coil.Coil
import com.example.data.account.GoogleAccountManager
import com.example.data.backup.BackupRestoreRepository
import com.example.data.backup.DriveAuthOutcome
import com.example.data.backup.GoogleDriveBackupRepository
import com.example.data.backup.GoogleDriveBackupScheduler
import com.example.data.backup.GoogleDriveOAuthClient
import com.example.data.contacts.AccountScopeKey
import com.example.data.contacts.ContactsPaginationRepository
import com.example.data.groups.ContactGroupRepository
import com.example.data.local.ADailerDatabase
import com.example.data.local.AppLockConfigEntity
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.BlockedNumberEntity
import com.example.data.local.CallBackReminderEntity
import com.example.data.local.CallNoteEntity
import com.example.data.local.CallRecordingEntity
import com.example.data.local.ContactCustomMetaEntity
import com.example.data.local.ContactGroupEntity
import com.example.data.local.ContactGroupMemberEntity
import com.example.data.local.ContactRingtoneEntity
import com.example.data.local.DialerPreferences
import com.example.data.local.DialerPreferencesRepository
import com.example.data.local.FavoriteEntity
import com.example.data.local.SpeedDialEntity
import com.example.data.privatecontacts.PrivateContactsRepository
import com.example.data.recordings.CallRecordingPlayer
import com.example.data.recordings.CallRecordingRepository
import com.example.data.recordings.RecordingPlaybackState
import com.example.data.reminders.ReminderScheduler
import com.example.data.ringtone.RingtoneRepository
import com.example.data.stats.CallStatisticsRepository
import com.example.data.system.CallPlacementResult
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.AppLanguage
import com.example.domain.model.AutoRecordRule
import com.example.domain.model.BackupPreview
import com.example.domain.model.CallLogEntry
import com.example.domain.model.CallStatisticsSummary
import com.example.domain.model.CallType
import com.example.domain.model.ContactItem
import com.example.domain.model.ContactSortOrder
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.ContactsLoadingSummary
import com.example.domain.model.DefaultDialerStatus
import com.example.domain.model.DuplicateContactGroup
import com.example.domain.model.GoogleAccountInfo
import com.example.domain.model.GoogleDriveBackupFile
import com.example.domain.model.GroupSortOrder
import com.example.domain.model.PermissionStatus
import com.example.domain.model.PhoneAccountOption
import com.example.domain.model.PrivateContactDecrypted
import com.example.domain.model.ReminderPriority
import com.example.domain.model.RestoreSelection
import com.example.domain.model.SmartNumberMatch
import com.example.domain.model.StatsDateFilter
import com.example.domain.model.T9SearchResult
import com.example.domain.model.ThemeMode
import com.example.domain.model.VibrationPattern
import com.example.security.AppLockManager
import com.example.security.SecurityCrypto
import com.example.telecom.CallRecorderManager
import com.example.telecom.CallRecordingUiState
import com.example.telecom.IncomingCallAlertController
import com.example.util.PhoneNumberUtilsEx
import com.example.util.SmartNumberParser
import com.example.widgets.WidgetUpdater
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class RecentsFilter(val label: String) {
  ALL("All"),
  MISSED("Missed"),
  INCOMING("Incoming"),
  OUTGOING("Outgoing"),
  REJECTED("Declined"),
  UNKNOWN("Unknown"),
}

data class PendingCallConfirmation(
  val rawNumber: String,
  val displayName: String?,
  val overrideAccountId: String? = null,
)

data class SimSelectionPrompt(
  val rawNumber: String,
  val displayName: String?,
)

private enum class PendingDriveAction {
  CONNECT_ONLY,
  ENABLE_WEEKLY,
  BACKUP_NOW,
  LIST_BACKUPS,
  INSPECT_FILE,
}

private data class PagedContactsQueryKey(
  val scope: AccountScopeKey,
  val privateIds: Set<String>,
  val query: String,
  val revision: Long,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class DialerViewModel(application: Application) : AndroidViewModel(application) {

  private val dao = ADailerDatabase.getInstance(application).dialerDao()
  private val prefsRepo = DialerPreferencesRepository(application)
  val systemRepo = DialerSystemRepository(application)
  val contactsRepo = ContactsPaginationRepository(application)
  val googleAccountManager = GoogleAccountManager(application)

  val groupRepo = ContactGroupRepository(dao, prefsRepo)
  val backupRepo = BackupRestoreRepository(application, dao, prefsRepo, systemRepo)
  val driveOAuthClient = GoogleDriveOAuthClient(application)
  val driveBackupRepo = GoogleDriveBackupRepository(backupRepo, contactsRepo, dao, prefsRepo)
  val driveBackupScheduler = GoogleDriveBackupScheduler(application)
  val statsRepo = CallStatisticsRepository(application)
  val reminderScheduler = ReminderScheduler(application, dao)
  val ringtoneRepo = RingtoneRepository(application, dao, systemRepo)
  val appLockManager = AppLockManager(dao)
  val privateRepo = PrivateContactsRepository(dao)
  val recordingRepo = CallRecordingRepository(application, dao)
  val recordingPlayer = CallRecordingPlayer(application)

  private var toneGenerator: ToneGenerator? =
    try {
      ToneGenerator(AudioManager.STREAM_DTMF, 75)
    } catch (_: Throwable) {
      null
    }

  private var refreshJob: Job? = null
  private var lastRefreshStartedElapsedMs: Long = 0L

  private val _dialedNumber = MutableStateFlow("")
  val dialedNumber: StateFlow<String> = _dialedNumber.asStateFlow()

  private val _contactsLoaded = MutableStateFlow(false)
  val contactsLoaded: StateFlow<Boolean> = _contactsLoaded.asStateFlow()

  val contactsLoadSummary: StateFlow<ContactsLoadingSummary> = contactsRepo.loadingSummary

  private val _rawCallLog = MutableStateFlow<List<CallLogEntry>>(emptyList())

  private val _recentsFilter = MutableStateFlow(RecentsFilter.ALL)
  val recentsFilter: StateFlow<RecentsFilter> = _recentsFilter.asStateFlow()

  private val _recentsSearchQuery = MutableStateFlow("")
  val recentsSearchQuery: StateFlow<String> = _recentsSearchQuery.asStateFlow()

  private val _contactSearchQuery = MutableStateFlow("")
  val contactSearchQuery: StateFlow<String> = _contactSearchQuery.asStateFlow()

  private val _pickerSearchQuery = MutableStateFlow("")
  val pickerSearchQuery: StateFlow<String> = _pickerSearchQuery.asStateFlow()

  private val _googleAccounts = MutableStateFlow<List<GoogleAccountInfo>>(emptyList())
  val googleAccounts: StateFlow<List<GoogleAccountInfo>> = _googleAccounts.asStateFlow()

  private val _permissionStatus = MutableStateFlow(systemRepo.getPermissionStatus())
  val permissionStatus: StateFlow<PermissionStatus> = _permissionStatus.asStateFlow()

  private val _defaultDialerStatus = MutableStateFlow(systemRepo.getDefaultDialerStatus())
  val defaultDialerStatus: StateFlow<DefaultDialerStatus> = _defaultDialerStatus.asStateFlow()

  private val _availableAccounts = MutableStateFlow<List<PhoneAccountOption>>(emptyList())
  val availableAccounts: StateFlow<List<PhoneAccountOption>> = _availableAccounts.asStateFlow()

  private val _pendingCallConfirmation = MutableStateFlow<PendingCallConfirmation?>(null)
  val pendingCallConfirmation: StateFlow<PendingCallConfirmation?> =
    _pendingCallConfirmation.asStateFlow()

  private val _simSelectionPrompt = MutableStateFlow<SimSelectionPrompt?>(null)
  val simSelectionPrompt: StateFlow<SimSelectionPrompt?> = _simSelectionPrompt.asStateFlow()

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  private val _emptySpeedDialPromptSlot = MutableStateFlow<Int?>(null)
  val emptySpeedDialPromptSlot: StateFlow<Int?> = _emptySpeedDialPromptSlot.asStateFlow()

  // --- Backup & Restore state ---
  private val _backupBusy = MutableStateFlow(false)
  val backupBusy: StateFlow<Boolean> = _backupBusy.asStateFlow()

  private val _pendingBackupPreview = MutableStateFlow<BackupPreview?>(null)
  val pendingBackupPreview: StateFlow<BackupPreview?> = _pendingBackupPreview.asStateFlow()

  private val _driveBackups = MutableStateFlow<List<GoogleDriveBackupFile>>(emptyList())
  val driveBackups: StateFlow<List<GoogleDriveBackupFile>> = _driveBackups.asStateFlow()

  private val _driveBackupsLoading = MutableStateFlow(false)
  val driveBackupsLoading: StateFlow<Boolean> = _driveBackupsLoading.asStateFlow()

  private val _pendingDriveAuthIntent = MutableStateFlow<IntentSender?>(null)
  val pendingDriveAuthIntent: StateFlow<IntentSender?> = _pendingDriveAuthIntent.asStateFlow()

  private var pendingDriveAction: PendingDriveAction? = null
  private var pendingDriveInspectFile: GoogleDriveBackupFile? = null
  private var forceDriveAccountPicker: Boolean = false

  // --- Call Statistics state ---
  private val _statsFilter = MutableStateFlow(StatsDateFilter.LAST_7_DAYS)
  val statsFilter: StateFlow<StatsDateFilter> = _statsFilter.asStateFlow()

  private val _statsCustomRange = MutableStateFlow<Pair<Long?, Long?>>(null to null)
  val statsCustomRange: StateFlow<Pair<Long?, Long?>> = _statsCustomRange.asStateFlow()

  private val _callStatsSummary = MutableStateFlow(CallStatisticsSummary())
  val callStatsSummary: StateFlow<CallStatisticsSummary> = _callStatsSummary.asStateFlow()

  val preferences: StateFlow<DialerPreferences> =
    prefsRepo.preferencesFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = DialerPreferences(),
    )

  private val accountScopeFlow: Flow<AccountScopeKey> =
    preferences
      .map { prefs ->
        AccountScopeKey(
          sourceFilter = prefs.contactSourceFilter,
          selectedGoogleAccounts = prefs.selectedGoogleAccounts,
          sortOrder = prefs.contactSortOrder,
        )
      }
      .distinctUntilChanged()

  val appLockConfig: StateFlow<AppLockConfigEntity> =
    appLockManager.configFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = AppLockConfigEntity(),
    )

  val isAppLockUnlocked: StateFlow<Boolean> = appLockManager.isSessionUnlocked

  val privateContactIds: StateFlow<Set<String>> =
    privateRepo.privateContactIdsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptySet(),
    )

  private val privateHashPolicy: StateFlow<Map<String, Boolean>> =
    privateRepo.privateHashPolicyFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyMap(),
    )

  val decryptedPrivateContacts: StateFlow<List<PrivateContactDecrypted>> =
    combine(privateRepo.privateEntitiesFlow, appLockConfig, isAppLockUnlocked) {
        entities,
        config,
        unlocked ->
        if (config.isEnabled && config.lockPrivateContacts && !unlocked) {
          emptyList()
        } else {
          entities.mapNotNull { privateRepo.decryptEntity(it) }
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  val favorites: StateFlow<List<FavoriteEntity>> =
    combine(dao.observeFavorites(), privateContactIds, privateHashPolicy) {
        favs,
        privIds,
        privHashes ->
        favs.filterNot { fav ->
          fav.contactId in privIds ||
            SecurityCrypto.blindPhoneHash(fav.normalizedNumber) in privHashes
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  val speedDials: StateFlow<List<SpeedDialEntity>> =
    combine(dao.observeSpeedDials(), privateContactIds, privateHashPolicy) {
        sds,
        privIds,
        privHashes ->
        sds.filterNot { sd ->
          (sd.contactId != null && sd.contactId in privIds) ||
            SecurityCrypto.blindPhoneHash(sd.phoneNumber) in privHashes
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  /** Checks ONLY the <= 9 Speed Dial contactIds instead of loading 15,000+ contacts. */
  val existingSpeedDialContactIds: StateFlow<Set<String>> =
    combine(speedDials, _permissionStatus, contactsRepo.contactsRevision) { entries, perms, _ ->
        entries.mapNotNull { it.contactId }.distinct() to perms.readContacts
      }
      .flatMapLatest { (ids, hasPerm) ->
        flow {
          if (!hasPerm || ids.isEmpty()) {
            emit(emptySet())
          } else {
            val valid =
              withContext(Dispatchers.IO) {
                ids.filterTo(hashSetOf()) { cid -> systemRepo.doesContactExist(cid) }
              }
            emit(valid)
          }
        }
      }
      .catch { emit(emptySet()) }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptySet(),
      )

  val blockedNumbers: StateFlow<List<BlockedNumberEntity>> =
    dao
      .observeBlockedNumbers()
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  val callNotesMap: StateFlow<Map<String, CallNoteEntity>> =
    dao
      .observeCallNotes()
      .map { notes -> notes.associateBy { it.normalizedNumber } }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyMap(),
      )

  val contactGroups: StateFlow<List<ContactGroupEntity>> =
    groupRepo.groups.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  val allGroupMembers: StateFlow<List<ContactGroupMemberEntity>> =
    groupRepo.allMembers.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  /** Hydrates ONLY the contacts referenced by user groups so GroupDetailView stays O(members). */
  val groupResolvedContacts: StateFlow<Map<String, ContactItem>> =
    combine(allGroupMembers, _permissionStatus, contactsRepo.contactsRevision) {
        members,
        perms,
        _ ->
        members.map { it.contactId }.distinct() to perms.readContacts
      }
      .flatMapLatest { (memberIds, hasPerm) ->
        flow {
          if (!hasPerm || memberIds.isEmpty()) {
            emit(emptyMap())
          } else {
            val hydrated = contactsRepo.hydrateContactsBatch(memberIds).associateBy { it.id }
            emit(hydrated)
          }
        }
      }
      .catch { emit(emptyMap()) }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyMap(),
      )

  val reminders: StateFlow<List<CallBackReminderEntity>> =
    dao
      .observeReminders()
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  val contactRingtones: StateFlow<List<ContactRingtoneEntity>> =
    ringtoneRepo.configuredRingtones.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  val backupHistory: StateFlow<List<BackupMetadataEntity>> =
    dao
      .observeBackupHistory()
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  val callRecordings: StateFlow<List<CallRecordingEntity>> =
    recordingRepo.recordingsFlow.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  val recordingPlaybackState: StateFlow<RecordingPlaybackState> = recordingPlayer.state

  val activeCallRecordingState: StateFlow<CallRecordingUiState> = CallRecorderManager.recordingState

  val contactCustomMeta: StateFlow<Map<String, ContactCustomMetaEntity>> =
    dao
      .observeAllContactCustomMeta()
      .map { list -> list.associateBy { it.contactId } }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyMap(),
      )

  /**
   * Paging 3 stream for the main Contacts tab (handles 15,000+ contacts with 60-item pages,
   * 300ms debounced multi-field search, automatic job cancellation on account switch, and LRU cache).
   */
  val pagedContacts: Flow<PagingData<ContactItem>> =
    combine(
        accountScopeFlow,
        privateContactIds,
        _contactSearchQuery.debounce(300L).distinctUntilChanged(),
        contactsRepo.contactsRevision,
      ) { scope, privIds, query, revision ->
        PagedContactsQueryKey(scope, privIds, query, revision)
      }
      .flatMapLatest { key ->
        contactsRepo.createContactsPagerFlow(
          accountScope = key.scope,
          privateContactIds = key.privateIds,
          searchQuery = key.query,
          publishSummary = true,
        )
      }
      .cachedIn(viewModelScope)

  /**
   * Shared Paging 3 stream for contact picker modals (Favorites, Speed Dial, Groups, Reminders,
   * Private Contacts, Smart Scanner). Never loads 15,000 contacts into memory at once.
   */
  val pagedPickerContacts: Flow<PagingData<ContactItem>> =
    combine(
        accountScopeFlow,
        privateContactIds,
        _pickerSearchQuery.debounce(250L).distinctUntilChanged(),
        contactsRepo.contactsRevision,
      ) { scope, privIds, query, revision ->
        PagedContactsQueryKey(scope, privIds, query, revision)
      }
      .flatMapLatest { key ->
        contactsRepo.createContactsPagerFlow(
          accountScope = key.scope,
          privateContactIds = key.privateIds,
          searchQuery = key.query,
          publishSummary = false,
        )
      }
      .cachedIn(viewModelScope)

  /** Starred contacts for the Keypad quick bar, queried directly via STARRED=1 with a small cap. */
  val starredContacts: StateFlow<List<ContactItem>> =
    combine(accountScopeFlow, privateContactIds, _permissionStatus, contactsRepo.contactsRevision) {
        scope,
        privIds,
        perms,
        _ ->
        Triple(scope, privIds, perms.readContacts)
      }
      .flatMapLatest { (scope, privIds, hasPerm) ->
        flow {
          if (!hasPerm) emit(emptyList())
          else emit(contactsRepo.loadStarredContacts(scope, privIds, limit = 25))
        }
      }
      .catch { emit(emptyList()) }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  /** Background duplicate detector over lightweight (CONTACT_ID, NUMBER) pairs, hydrating only duplicates. */
  val duplicateContactGroups: StateFlow<List<DuplicateContactGroup>> =
    combine(accountScopeFlow, privateContactIds, _permissionStatus, contactsRepo.contactsRevision) {
        scope,
        privIds,
        perms,
        _ ->
        Triple(scope, privIds, perms.readContacts)
      }
      .flatMapLatest { (scope, privIds, hasPerm) ->
        flow {
          if (!hasPerm) emit(emptyList())
          else emit(contactsRepo.findDuplicateGroups(scope, privIds))
        }
      }
      .catch { emit(emptyList()) }
      .flowOn(Dispatchers.IO)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  /** Fast debounced background T9 search across all 15,000+ contacts in the active scope. */
  val t9Results: StateFlow<List<T9SearchResult>> =
    combine(
        accountScopeFlow,
        privateContactIds,
        _dialedNumber.debounce(120L).distinctUntilChanged(),
        contactsRepo.contactsRevision,
      ) { scope, privIds, query, _ ->
        Triple(scope, privIds, query)
      }
      .flatMapLatest { (scope, privIds, query) ->
        flow {
          if (query.isBlank()) {
            emit(emptyList())
          } else {
            emit(contactsRepo.searchT9(scope, privIds, query, maxResults = 60))
          }
        }
      }
      .catch { emit(emptyList()) }
      .flowOn(Dispatchers.Default)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  /** Privacy-aware call log that masks private contacts when hidePrivateCallsInRecents is active & locked. */
  val callLog: StateFlow<List<CallLogEntry>> =
    combine(_rawCallLog, privateHashPolicy, preferences, appLockConfig, isAppLockUnlocked) {
        entries,
        privHashes,
        prefs,
        lockConfig,
        unlocked ->
        maskCallLogIfNeeded(entries, privHashes, prefs.hidePrivateCallsInRecents, lockConfig, unlocked)
      }
      .flowOn(Dispatchers.Default)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  val latestCallsByNormalized: StateFlow<Map<String, CallLogEntry>> =
    callLog
      .map { entries ->
        val map = LinkedHashMap<String, CallLogEntry>()
        for (entry in entries) {
          val norm = entry.normalizedNumber.ifBlank { PhoneNumberUtilsEx.normalize(entry.number) }
          if (norm.isNotEmpty() && !map.containsKey(norm)) {
            map[norm] = entry
          }
        }
        map
      }
      .flowOn(Dispatchers.Default)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyMap(),
      )

  val filteredCallLog: StateFlow<List<CallLogEntry>> =
    combine(callLog, _recentsFilter, _recentsSearchQuery) { entries, filter, query ->
        val byType =
          when (filter) {
            RecentsFilter.ALL -> entries
            RecentsFilter.MISSED ->
              entries.filter { it.type == CallType.MISSED }
            RecentsFilter.INCOMING -> entries.filter { it.type == CallType.INCOMING }
            RecentsFilter.OUTGOING -> entries.filter { it.type == CallType.OUTGOING }
            RecentsFilter.REJECTED ->
              entries.filter { it.type == CallType.REJECTED || it.type == CallType.BLOCKED }
            RecentsFilter.UNKNOWN -> entries.filter { it.cachedName.isNullOrBlank() }
          }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) byType
        else {
          val lower = trimmed.lowercase()
          val digits = trimmed.filter { it.isDigit() }
          byType.filter { entry ->
            (entry.cachedName?.lowercase()?.contains(lower) == true) ||
              entry.formattedNumber.lowercase().contains(lower) ||
              (digits.isNotEmpty() && entry.normalizedNumber.contains(digits))
          }
        }
      }
      .flowOn(Dispatchers.Default)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  init {
    viewModelScope.launch {
      groupRepo.ensureDefaultGroupsSeeded()
      reminderScheduler.rescheduleAllActive()
    }
    viewModelScope.launch {
      com.example.telecom.CallManager.callState.collect { activeCall ->
        if (activeCall != null && recordingPlayer.state.value.isPlaying) {
          recordingPlayer.pauseIfPlaying()
        }
      }
    }
    refreshSystemData()
  }

  private fun currentAccountScope(): AccountScopeKey {
    val prefs = preferences.value
    return AccountScopeKey(
      sourceFilter = prefs.contactSourceFilter,
      selectedGoogleAccounts = prefs.selectedGoogleAccounts,
      sortOrder = prefs.contactSortOrder,
    )
  }

  fun refreshSystemData(force: Boolean = true) {
    val nowElapsed = SystemClock.elapsedRealtime()
    if (!force && lastRefreshStartedElapsedMs > 0L && nowElapsed - lastRefreshStartedElapsedMs < 900L) {
      return
    }
    lastRefreshStartedElapsedMs = nowElapsed
    val perms = systemRepo.getPermissionStatus()
    _permissionStatus.value = perms
    _defaultDialerStatus.value = systemRepo.getDefaultDialerStatus()
    _availableAccounts.value = systemRepo.getAvailablePhoneAccounts()
    _contactsLoaded.value = perms.readContacts

    refreshJob?.cancel()
    refreshJob =
      viewModelScope.launch {
        try {
          val currentPrefs = prefsRepo.preferencesFlow.first()
          val detectedAccounts =
            googleAccountManager.detectGoogleAccounts(currentPrefs.knownGoogleAccounts)
          _googleAccounts.value = detectedAccounts

          val detectedNames = detectedAccounts.map { it.name }.toSet()
          if (detectedNames.isNotEmpty() && currentPrefs.knownGoogleAccounts.isNotEmpty()) {
            prefsRepo.reconcileRemovedGoogleAccounts(detectedNames)
          }

          _rawCallLog.value = systemRepo.loadCallLog(emptyMap())
          contactsRepo.ensureContactsObserverRegistered()
          contactsRepo.syncCallLogUsageChanges()
          recomputeStatisticsInternal()
          WidgetUpdater.refreshAllWidgets(getApplication())
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Throwable) {}
      }
  }

  fun forceRefreshContacts() {
    contactsRepo.invalidateCacheAndPaging()
    refreshSystemData(force = true)
  }

  private fun maskCallLogIfNeeded(
    entries: List<CallLogEntry>,
    privHashes: Map<String, Boolean>,
    hidePref: Boolean,
    lockConfig: AppLockConfigEntity,
    unlocked: Boolean,
  ): List<CallLogEntry> {
    if (!hidePref || privHashes.isEmpty()) return entries
    val revealPrivate = lockConfig.isEnabled && unlocked
    if (revealPrivate) return entries
    return entries.map { entry ->
      val hash = SecurityCrypto.blindPhoneHash(entry.normalizedNumber.ifBlank { entry.number })
      val shouldHide = privHashes[hash] == true
      if (!shouldHide) entry
      else {
        entry.copy(
          number = "",
          normalizedNumber = "",
          formattedNumber = "Protected Number",
          cachedName = "Private Contact",
          photoUri = null,
        )
      }
    }
  }

  // --- Google Account Manager Actions ---

  fun toggleGoogleAccount(accountName: String) {
    viewModelScope.launch {
      val current = preferences.value.selectedGoogleAccounts
      val updated =
        if (accountName in current) current - accountName else current + accountName
      prefsRepo.setSelectedGoogleAccounts(updated)
      if (updated.isNotEmpty()) {
        prefsRepo.setContactSourceFilter(ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS)
      }
    }
  }

  fun selectAllGoogleAccounts() {
    viewModelScope.launch {
      val allNames = _googleAccounts.value.map { it.name }.toSet()
      prefsRepo.setSelectedGoogleAccounts(allNames)
      prefsRepo.setContactSourceFilter(ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS)
    }
  }

  fun deselectAllGoogleAccounts() {
    viewModelScope.launch {
      prefsRepo.setSelectedGoogleAccounts(emptySet())
      prefsRepo.setContactSourceFilter(ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS)
    }
  }

  fun onGoogleAccountPickedFromSystem(accountName: String) {
    viewModelScope.launch {
      prefsRepo.addKnownGoogleAccount(accountName)
      contactsRepo.invalidateCacheAndPaging()
      refreshSystemData()
      _statusMessage.value = "Added $accountName"
    }
  }

  fun setContactSourceFilter(filter: ContactSourceFilter) {
    viewModelScope.launch { prefsRepo.setContactSourceFilter(filter) }
  }

  // --- Keypad & Calling Actions ---

  fun appendDigit(digit: String) {
    if (_dialedNumber.value.length >= 32) return
    _dialedNumber.value += digit
    if (preferences.value.dialpadTonesEnabled) {
      playKeyTone(digit.firstOrNull())
    }
  }

  fun pasteNumber(pasted: String) {
    val parsed = SmartNumberParser.parseSingleNumber(pasted, emptyList())
    val clean = parsed?.e164Normalized ?: PhoneNumberUtilsEx.normalize(pasted)
    if (clean.isNotEmpty()) {
      _dialedNumber.value = (_dialedNumber.value + clean).take(32)
    }
  }

  fun deleteLastDigit() {
    val current = _dialedNumber.value
    if (current.isNotEmpty()) {
      _dialedNumber.value = current.dropLast(1)
    }
  }

  fun clearDialedNumber() {
    _dialedNumber.value = ""
  }

  fun setDialedNumber(number: String) {
    _dialedNumber.value = PhoneNumberUtilsEx.normalize(number)
  }

  fun initiateCall(rawNumber: String, displayName: String? = null, explicitAccountId: String? = null) {
    val target = rawNumber.trim()
    if (target.isEmpty()) return

    val accounts = _availableAccounts.value
    val preferred = explicitAccountId ?: preferences.value.preferredPhoneAccountId
    if (explicitAccountId == null && accounts.size > 1 && preferred.isBlank()) {
      _simSelectionPrompt.value = SimSelectionPrompt(target, displayName)
      return
    }

    if (preferences.value.confirmBeforeCall) {
      _pendingCallConfirmation.value =
        PendingCallConfirmation(
          rawNumber = target,
          displayName = displayName,
          overrideAccountId = explicitAccountId,
        )
    } else {
      executeCall(target, preferred)
    }
  }

  fun callWithSelectedSim(accountId: String, rememberPreference: Boolean) {
    val prompt = _simSelectionPrompt.value ?: return
    _simSelectionPrompt.value = null
    if (rememberPreference) {
      setPreferredAccount(accountId)
    }
    initiateCall(prompt.rawNumber, prompt.displayName, explicitAccountId = accountId)
  }

  fun dismissSimPrompt() {
    _simSelectionPrompt.value = null
  }

  fun confirmPendingCall() {
    val pending = _pendingCallConfirmation.value ?: return
    _pendingCallConfirmation.value = null
    executeCall(pending.rawNumber, pending.overrideAccountId ?: preferences.value.preferredPhoneAccountId)
  }

  fun dismissPendingCall() {
    _pendingCallConfirmation.value = null
  }

  private fun executeCall(rawNumber: String, accountId: String) {
    when (val result = systemRepo.placeCall(rawNumber, accountId)) {
      CallPlacementResult.PlacedViaTelecom -> Unit
      CallPlacementResult.OpenedDialFallback -> {
        _statusMessage.value = "Grant Phone permission for direct calling."
      }
      is CallPlacementResult.Failed -> {
        _statusMessage.value = result.message
      }
    }
  }

  fun callVoicemail() {
    when (val result = systemRepo.callVoicemail()) {
      is CallPlacementResult.Failed -> _statusMessage.value = result.message
      CallPlacementResult.OpenedDialFallback -> _statusMessage.value = "Opened voicemail dialer."
      CallPlacementResult.PlacedViaTelecom -> Unit
    }
  }

  // --- Favorites Actions ---

  fun addFavorite(contactId: String, displayName: String, phoneNumber: String, photoUri: String?) {
    val normalized = PhoneNumberUtilsEx.normalize(phoneNumber)
    if (normalized.isEmpty()) return
    viewModelScope.launch {
      val nextOrder = dao.getNextFavoriteOrder()
      val inserted =
        dao.insertFavoriteIfAbsent(
          FavoriteEntity(
            normalizedNumber = normalized,
            contactId = contactId,
            displayName = displayName.ifBlank { PhoneNumberUtilsEx.formatDisplayNumber(phoneNumber) },
            phoneNumber = phoneNumber,
            photoUri = photoUri,
            sortOrder = nextOrder,
          )
        )
      _statusMessage.value =
        if (inserted != -1L) "Added $displayName to Favorites."
        else "$displayName is already in Favorites."
      WidgetUpdater.refreshAllWidgets(getApplication())
    }
  }

  fun removeFavorite(normalizedNumber: String) {
    viewModelScope.launch {
      dao.deleteFavorite(normalizedNumber)
      _statusMessage.value = "Removed from Favorites."
      WidgetUpdater.refreshAllWidgets(getApplication())
    }
  }

  fun toggleFavorite(contactId: String, displayName: String, phoneNumber: String, photoUri: String?) {
    val normalized = PhoneNumberUtilsEx.normalize(phoneNumber)
    if (normalized.isEmpty()) return
    viewModelScope.launch {
      if (dao.isFavorite(normalized)) {
        dao.deleteFavorite(normalized)
        _statusMessage.value = "Removed $displayName from Favorites."
      } else {
        val nextOrder = dao.getNextFavoriteOrder()
        dao.insertFavoriteIfAbsent(
          FavoriteEntity(
            normalizedNumber = normalized,
            contactId = contactId,
            displayName = displayName.ifBlank { PhoneNumberUtilsEx.formatDisplayNumber(phoneNumber) },
            phoneNumber = phoneNumber,
            photoUri = photoUri,
            sortOrder = nextOrder,
          )
        )
        _statusMessage.value = "Added $displayName to Favorites."
      }
      WidgetUpdater.refreshAllWidgets(getApplication())
    }
  }

  fun moveFavorite(normalizedNumber: String, moveUp: Boolean) {
    viewModelScope.launch {
      val list = dao.getFavoritesList().toMutableList()
      val idx = list.indexOfFirst { it.normalizedNumber == normalizedNumber }
      if (idx < 0) return@launch
      val targetIdx = if (moveUp) idx - 1 else idx + 1
      if (targetIdx !in list.indices) return@launch
      val item = list.removeAt(idx)
      list.add(targetIdx, item)
      dao.saveFavoriteOrder(list.map { it.normalizedNumber })
      WidgetUpdater.refreshAllWidgets(getApplication())
    }
  }

  // --- Speed Dial 1–9 ---

  fun handleSpeedDialSlot(slot: Int) {
    viewModelScope.launch {
      val entry = dao.getSpeedDialBySlot(slot)
      val isDeletedContact =
        entry?.contactId != null &&
          _permissionStatus.value.readContacts &&
          !withContext(Dispatchers.IO) { systemRepo.doesContactExist(entry.contactId) }
      if (entry != null && !isDeletedContact) {
        initiateCall(entry.phoneNumber, entry.displayName)
      } else {
        _emptySpeedDialPromptSlot.value = slot
      }
    }
  }

  fun dismissEmptySpeedDialPrompt() {
    _emptySpeedDialPromptSlot.value = null
  }

  fun assignSpeedDial(slot: Int, contact: ContactItem, phoneNumber: String) {
    val cleanNumber = phoneNumber.trim().ifBlank { contact.primaryNumber.trim() }
    if (cleanNumber.isEmpty() || slot !in 1..9) return
    val account = contact.googleAccountNames.firstOrNull() ?: contact.allAccountNames.firstOrNull()
    viewModelScope.launch {
      dao.upsertSpeedDial(
        SpeedDialEntity(
          slot = slot,
          displayName = contact.displayName.ifBlank { PhoneNumberUtilsEx.formatDisplayNumber(cleanNumber) },
          phoneNumber = cleanNumber,
          contactId = contact.id,
          photoUri = contact.photoUri,
          accountName = account,
          assignedAtMillis = System.currentTimeMillis(),
        )
      )
      _emptySpeedDialPromptSlot.value = null
      _statusMessage.value = "Assigned ${contact.displayName} to Speed Dial #$slot."
      WidgetUpdater.refreshAllWidgets(getApplication())
    }
  }

  fun assignRawNumberSpeedDial(slot: Int, displayName: String, phoneNumber: String) {
    val cleanNumber = phoneNumber.trim()
    if (cleanNumber.isEmpty() || slot !in 1..9) return
    viewModelScope.launch {
      dao.upsertSpeedDial(
        SpeedDialEntity(
          slot = slot,
          displayName = displayName.ifBlank { PhoneNumberUtilsEx.formatDisplayNumber(cleanNumber) },
          phoneNumber = cleanNumber,
          contactId = null,
          photoUri = null,
          accountName = null,
          assignedAtMillis = System.currentTimeMillis(),
        )
      )
      _emptySpeedDialPromptSlot.value = null
      _statusMessage.value = "Assigned Speed Dial #$slot."
      WidgetUpdater.refreshAllWidgets(getApplication())
    }
  }

  fun removeSpeedDial(slot: Int) {
    viewModelScope.launch {
      dao.deleteSpeedDial(slot)
      _statusMessage.value = "Removed Speed Dial #$slot assignment."
      WidgetUpdater.refreshAllWidgets(getApplication())
    }
  }

  // --- Contacts CRUD (with real Google Contacts RawContact edit & SyncAdapter trigger) ---

  fun createContact(
    name: String,
    number: String,
    googleAccountName: String?,
    groupIds: Set<Long> = emptySet(),
    email: String? = null,
    company: String? = null,
  ) {
    viewModelScope.launch {
      val cleanName = name.trim()
      val cleanNum = number.trim()
      val writeResult =
        systemRepo.createContactWithSync(
          displayName = cleanName,
          phoneNumber = cleanNum,
          googleAccountName = googleAccountName,
          email = email,
          company = company,
        )
      if (writeResult.success) {
        contactsRepo.invalidateCacheAndPaging()
        if (groupIds.isNotEmpty()) {
          val created = withContext(Dispatchers.IO) { systemRepo.lookupContactByNumber(cleanNum) }
          if (created != null) {
            groupRepo.setGroupsForContact(created, groupIds)
          }
        }
        refreshSystemData()
        _statusMessage.value =
          when {
            writeResult.syncedGoogleAccounts.isNotEmpty() && writeResult.autoSyncEnabled ->
              "Saved $cleanName & requested Google sync (${writeResult.syncedGoogleAccounts.joinToString(", ")})."
            writeResult.syncedGoogleAccounts.isNotEmpty() ->
              "Saved $cleanName to Google account. Enable Contacts Auto-Sync in Android Settings to sync online."
            else -> "Saved contact $cleanName."
          }
      } else {
        systemRepo.openAddContactIntent(number, name)
      }
    }
  }

  fun updateContact(
    contact: ContactItem,
    newName: String,
    newNumber: String,
    newEmail: String? = contact.email,
    newCompany: String? = contact.company,
  ) {
    viewModelScope.launch {
      val cleanName = newName.trim()
      val cleanNum = newNumber.trim()
      val writeResult =
        systemRepo.updateContactWithSync(
          contact = contact,
          newName = cleanName,
          newNumber = cleanNum,
          newEmail = newEmail,
          newCompany = newCompany,
        )
      if (writeResult.success) {
        contactsRepo.invalidateCacheAndPaging()
        refreshSystemData()
        _statusMessage.value =
          when {
            writeResult.syncedGoogleAccounts.isNotEmpty() && writeResult.autoSyncEnabled ->
              "Updated $cleanName & synced to Google (${writeResult.syncedGoogleAccounts.joinToString(", ")})."
            writeResult.syncedGoogleAccounts.isNotEmpty() ->
              "Updated $cleanName in Google account. Enable Contacts Auto-Sync in Settings for cloud sync."
            else -> "Updated $cleanName."
          }
      } else {
        systemRepo.openContactDetailIntent(contact)
      }
    }
  }

  @OptIn(coil.annotation.ExperimentalCoilApi::class)
  fun updateContactPhoto(contact: ContactItem, imageUri: Uri) {
    viewModelScope.launch {
      val ok = systemRepo.updateContactPhoto(contact, imageUri)
      if (ok) {
        runCatching {
          val loader = Coil.imageLoader(getApplication())
          loader.memoryCache?.clear()
          loader.diskCache?.clear()
        }
        contactsRepo.invalidateCacheAndPaging()
        refreshSystemData()
        _statusMessage.value =
          if (contact.googleAccountNames.isNotEmpty()) {
            "Updated photo for ${contact.displayName} & requested Google sync."
          } else {
            "Updated photo for ${contact.displayName}."
          }
      } else {
        _statusMessage.value = "Could not update photo. Check Write Contacts permission."
      }
    }
  }

  fun addNumberToExistingContact(contactId: String, rawNumber: String) {
    viewModelScope.launch {
      val ok = systemRepo.addNumberToExistingContact(contactId, rawNumber)
      if (ok) {
        contactsRepo.invalidateCacheAndPaging()
        refreshSystemData()
        _statusMessage.value = "Added number to contact & requested sync."
      } else {
        _statusMessage.value = "Grant Write Contacts permission to update contacts."
      }
    }
  }

  private val mergingPairKeys = Collections.synchronizedSet(HashSet<String>())

  fun mergeDuplicateContacts(primary: ContactItem, duplicate: ContactItem) {
    if (primary.id == duplicate.id) return
    val mergeKey = "${primary.id}->${duplicate.id}"
    if (!mergingPairKeys.add(mergeKey)) return
    viewModelScope.launch {
      try {
        val ok = systemRepo.mergeContacts(primary, duplicate)
        if (ok) {
          runCatching {
            dao.removeContactFromAllGroups(duplicate.id)
            dao.deleteContactRingtone(duplicate.id)
            dao.deletePrivateContact(duplicate.id)
          }
          contactsRepo.invalidateCacheAndPaging()
          refreshSystemData()
          _statusMessage.value = "Merged ${duplicate.displayName} into ${primary.displayName}."
        } else {
          _statusMessage.value = "Could not merge contacts. Check Write Contacts permission."
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        _statusMessage.value = "Could not merge contacts. Please try again."
      } finally {
        mergingPairKeys.remove(mergeKey)
      }
    }
  }

  fun deleteContact(contact: ContactItem) {
    viewModelScope.launch {
      val ok = systemRepo.deleteContact(contact)
      if (ok) {
        contactsRepo.invalidateCacheAndPaging()
        refreshSystemData()
        _statusMessage.value =
          if (contact.googleAccountNames.isNotEmpty()) {
            "Deleted ${contact.displayName} & requested Google sync."
          } else {
            "Deleted ${contact.displayName}."
          }
      } else {
        _statusMessage.value = "Grant Write Contacts permission to delete contacts."
      }
    }
  }

  // --- Feature 1: Contact Groups ---

  fun setGroupSortOrder(order: GroupSortOrder) {
    viewModelScope.launch { prefsRepo.setGroupSortOrder(order) }
  }

  fun createGroup(name: String, colorHex: Long, iconName: String) {
    viewModelScope.launch {
      groupRepo
        .createGroup(name, colorHex, iconName)
        .onSuccess { _statusMessage.value = "Created group \"$name\"." }
        .onFailure { _statusMessage.value = it.message ?: "Could not create group." }
    }
  }

  fun renameGroup(group: ContactGroupEntity, newName: String, colorHex: Long, iconName: String) {
    viewModelScope.launch {
      groupRepo
        .renameGroup(group, newName, colorHex, iconName)
        .onSuccess { _statusMessage.value = "Updated group \"$newName\"." }
        .onFailure { _statusMessage.value = it.message ?: "Could not update group." }
    }
  }

  fun deleteGroup(group: ContactGroupEntity) {
    viewModelScope.launch {
      groupRepo.deleteGroup(group.id)
      _statusMessage.value = "Deleted group \"${group.name}\" (contacts kept safe)."
    }
  }

  fun addContactsToGroup(groupId: Long, contacts: List<ContactItem>) {
    viewModelScope.launch {
      groupRepo.addContactsToGroup(groupId, contacts)
      _statusMessage.value = "Added ${contacts.size} contact(s) to group."
    }
  }

  fun removeContactFromGroup(groupId: Long, contactId: String) {
    viewModelScope.launch {
      groupRepo.removeContactFromGroup(groupId, contactId)
      _statusMessage.value = "Removed contact from group."
    }
  }

  fun setGroupsForContact(contact: ContactItem, selectedGroupIds: Set<Long>) {
    viewModelScope.launch {
      groupRepo.setGroupsForContact(contact, selectedGroupIds)
      _statusMessage.value = "Updated group memberships for ${contact.displayName}."
    }
  }

  // --- Feature 2: Backup & Restore ---

  fun exportJsonBackup(uri: Uri) {
    viewModelScope.launch {
      _backupBusy.value = true
      backupRepo
        .exportJsonToUri(uri)
        .onSuccess { _statusMessage.value = it }
        .onFailure { _statusMessage.value = it.message ?: "Backup failed." }
      _backupBusy.value = false
    }
  }

  fun exportZipBackup(uri: Uri, includeVcf: Boolean) {
    viewModelScope.launch {
      _backupBusy.value = true
      val contactsToExport =
        if (includeVcf) {
          contactsRepo.loadAllContactsForExport(currentAccountScope(), privateContactIds.value)
        } else {
          emptyList()
        }
      backupRepo
        .exportZipToUri(uri, contactsToExport, includeVcf)
        .onSuccess { _statusMessage.value = it }
        .onFailure { _statusMessage.value = it.message ?: "ZIP backup failed." }
      _backupBusy.value = false
    }
  }

  fun exportVcfContacts(uri: Uri) {
    viewModelScope.launch {
      _backupBusy.value = true
      val contactsToExport =
        contactsRepo.loadAllContactsForExport(currentAccountScope(), privateContactIds.value)
      backupRepo
        .exportVcfToUri(uri, contactsToExport)
        .onSuccess { _statusMessage.value = it }
        .onFailure { _statusMessage.value = it.message ?: "VCF export failed." }
      _backupBusy.value = false
    }
  }

  fun inspectBackupUri(uri: Uri) {
    viewModelScope.launch {
      _backupBusy.value = true
      backupRepo
        .inspectBackupUri(uri)
        .onSuccess { _pendingBackupPreview.value = it }
        .onFailure { _statusMessage.value = it.message ?: "Invalid or corrupted backup file." }
      _backupBusy.value = false
    }
  }

  fun dismissBackupPreview() {
    _pendingBackupPreview.value = null
  }

  fun confirmRestoreFromPreview(selection: RestoreSelection, targetGoogleAccount: String?) {
    val preview = _pendingBackupPreview.value ?: return
    viewModelScope.launch {
      _backupBusy.value = true
      backupRepo
        .restoreFromPreview(preview, selection, targetGoogleAccount)
        .onSuccess { msg ->
          _pendingBackupPreview.value = null
          reminderScheduler.rescheduleAllActive()
          contactsRepo.invalidateCacheAndPaging()
          refreshSystemData()
          _statusMessage.value = msg
        }
        .onFailure { _statusMessage.value = it.message ?: "Restore failed." }
      _backupBusy.value = false
    }
  }

  // --- Feature 2b: Google Drive Weekly Auto-Backup & Restore ---

  fun connectGoogleDrive(switchAccount: Boolean = false) {
    forceDriveAccountPicker = switchAccount
    pendingDriveAction = PendingDriveAction.CONNECT_ONLY
    authorizeAndExecutePendingDriveAction()
  }

  fun disconnectGoogleDrive() {
    viewModelScope.launch {
      driveBackupScheduler.cancelWeeklyBackup()
      prefsRepo.clearGoogleDriveConnection()
      _driveBackups.value = emptyList()
      pendingDriveAction = null
      pendingDriveInspectFile = null
      _statusMessage.value = "Disconnected Google Drive backup."
    }
  }

  fun setGoogleDriveAutoBackup(enabled: Boolean) {
    if (!enabled) {
      viewModelScope.launch {
        prefsRepo.setGoogleDriveAutoBackupEnabled(false)
        driveBackupScheduler.cancelWeeklyBackup()
        prefsRepo.setGoogleDriveBackupStatus("Weekly auto-backup paused")
        _statusMessage.value = "Weekly Google Drive auto-backup paused."
      }
      return
    }
    forceDriveAccountPicker = false
    pendingDriveAction = PendingDriveAction.ENABLE_WEEKLY
    authorizeAndExecutePendingDriveAction()
  }

  fun setGoogleDriveWifiOnly(wifiOnly: Boolean) {
    viewModelScope.launch {
      prefsRepo.setGoogleDriveWifiOnly(wifiOnly)
      if (preferences.value.gdriveAutoBackupEnabled) {
        driveBackupScheduler.scheduleWeeklyBackup(wifiOnly = wifiOnly, updateExisting = true)
      }
    }
  }

  fun setGoogleDriveIncludeContacts(include: Boolean) {
    viewModelScope.launch { prefsRepo.setGoogleDriveIncludeContacts(include) }
  }

  fun backupToGoogleDriveNow() {
    forceDriveAccountPicker = false
    pendingDriveAction = PendingDriveAction.BACKUP_NOW
    authorizeAndExecutePendingDriveAction()
  }

  fun loadGoogleDriveBackups() {
    forceDriveAccountPicker = false
    pendingDriveAction = PendingDriveAction.LIST_BACKUPS
    authorizeAndExecutePendingDriveAction()
  }

  fun inspectGoogleDriveBackup(file: GoogleDriveBackupFile) {
    forceDriveAccountPicker = false
    pendingDriveInspectFile = file
    pendingDriveAction = PendingDriveAction.INSPECT_FILE
    authorizeAndExecutePendingDriveAction()
  }

  fun consumePendingDriveAuthIntent() {
    _pendingDriveAuthIntent.value = null
  }

  fun onGoogleDriveAuthActivityResult(data: Intent?) {
    viewModelScope.launch {
      when (val outcome = driveOAuthClient.extractResultFromActivityIntent(data)) {
        is DriveAuthOutcome.Authorized -> executeDriveActionWithToken(outcome.accessToken)
        is DriveAuthOutcome.NeedsConsent -> _pendingDriveAuthIntent.value = outcome.intentSender
        is DriveAuthOutcome.Error -> {
          pendingDriveAction = null
          pendingDriveInspectFile = null
          _backupBusy.value = false
          _driveBackupsLoading.value = false
          _statusMessage.value = outcome.message
        }
      }
    }
  }

  private fun authorizeAndExecutePendingDriveAction() {
    viewModelScope.launch {
      val currentEmail =
        if (forceDriveAccountPicker) null
        else preferences.value.gdriveAccountEmail.ifBlank { null }
      forceDriveAccountPicker = false
      when (val outcome = driveOAuthClient.requestAuthorization(currentEmail)) {
        is DriveAuthOutcome.Authorized -> executeDriveActionWithToken(outcome.accessToken)
        is DriveAuthOutcome.NeedsConsent -> _pendingDriveAuthIntent.value = outcome.intentSender
        is DriveAuthOutcome.Error -> {
          pendingDriveAction = null
          pendingDriveInspectFile = null
          _statusMessage.value = outcome.message
        }
      }
    }
  }

  private suspend fun executeDriveActionWithToken(accessToken: String) {
    val action = pendingDriveAction ?: return
    pendingDriveAction = null
    when (action) {
      PendingDriveAction.CONNECT_ONLY -> {
        _backupBusy.value = true
        val resolvedEmail =
          driveBackupRepo.resolveAccountEmail(accessToken)
            ?: preferences.value.gdriveAccountEmail.ifBlank { "Google Account" }
        prefsRepo.setGoogleDriveAccountEmail(resolvedEmail)
        prefsRepo.setGoogleDriveBackupStatus("Connected ($resolvedEmail)")
        _backupBusy.value = false
        _statusMessage.value = "Connected Google Drive ($resolvedEmail)."
      }
      PendingDriveAction.ENABLE_WEEKLY -> {
        val prefs = prefsRepo.preferencesFlow.first()
        val resolvedEmail =
          driveBackupRepo.resolveAccountEmail(accessToken)
            ?: prefs.gdriveAccountEmail.ifBlank { "" }
        if (resolvedEmail.isNotBlank()) {
          prefsRepo.setGoogleDriveAccountEmail(resolvedEmail)
        }
        prefsRepo.setGoogleDriveAutoBackupEnabled(true)
        prefsRepo.setGoogleDriveBackupStatus("Weekly auto-backup active (every 7 days)")
        driveBackupScheduler.scheduleWeeklyBackup(
          wifiOnly = prefs.gdriveWifiOnly,
          updateExisting = true,
        )
        _statusMessage.value = "Weekly Google Drive auto-backup enabled (every 7 days)."
      }
      PendingDriveAction.BACKUP_NOW -> {
        _backupBusy.value = true
        val hint = preferences.value.gdriveAccountEmail.ifBlank { null }
        driveBackupRepo
          .performBackup(accessToken = accessToken, accountEmailHint = hint, triggerLabel = "Manual")
          .onSuccess { file ->
            _statusMessage.value = "Backed up to Google Drive (${file.name})."
          }
          .onFailure { err ->
            prefsRepo.setGoogleDriveBackupStatus("Backup failed: ${err.message ?: "error"}")
            _statusMessage.value = err.message ?: "Google Drive backup failed."
          }
        _backupBusy.value = false
      }
      PendingDriveAction.LIST_BACKUPS -> {
        _driveBackupsLoading.value = true
        val resolvedEmail = driveBackupRepo.resolveAccountEmail(accessToken)
        if (!resolvedEmail.isNullOrBlank()) {
          prefsRepo.setGoogleDriveAccountEmail(resolvedEmail)
        }
        driveBackupRepo
          .listBackups(accessToken)
          .onSuccess { files ->
            _driveBackups.value = files
            if (files.isEmpty()) {
              _statusMessage.value = "No A-Dailer backups found in Google Drive yet."
            }
          }
          .onFailure { err ->
            _statusMessage.value = err.message ?: "Unable to list Google Drive backups."
          }
        _driveBackupsLoading.value = false
      }
      PendingDriveAction.INSPECT_FILE -> {
        val file = pendingDriveInspectFile ?: return
        pendingDriveInspectFile = null
        _backupBusy.value = true
        driveBackupRepo
          .downloadAndInspectBackup(accessToken, file)
          .onSuccess { _pendingBackupPreview.value = it }
          .onFailure { err ->
            _statusMessage.value = err.message ?: "Unable to inspect Google Drive backup."
          }
        _backupBusy.value = false
      }
    }
  }

  // --- Feature 3: Call Statistics ---

  fun setStatsFilter(
    filter: StatsDateFilter,
    customStartMillis: Long? = _statsCustomRange.value.first,
    customEndMillis: Long? = _statsCustomRange.value.second,
  ) {
    _statsFilter.value = filter
    _statsCustomRange.value = customStartMillis to customEndMillis
    viewModelScope.launch { recomputeStatisticsInternal() }
  }

  private suspend fun recomputeStatisticsInternal() {
    val filter = _statsFilter.value
    val (customS, customE) = _statsCustomRange.value
    val (startMs, endMs) = CallStatisticsRepository.dateRangeMillis(filter, customS, customE)
    val rawEntries = systemRepo.loadCallLogInRange(startMs, endMs, emptyMap())
    val prefs = prefsRepo.preferencesFlow.first()
    val lockCfg = dao.getAppLockConfig() ?: AppLockConfigEntity()
    val summary =
      withContext(Dispatchers.Default) {
        val masked =
          maskCallLogIfNeeded(
            entries = rawEntries,
            privHashes = privateHashPolicy.value,
            hidePref = prefs.hidePrivateCallsInRecents,
            lockConfig = lockCfg,
            unlocked = appLockManager.isSessionUnlocked.value,
          )
        val base = CallStatisticsRepository.computeStatistics(masked, startMs, endMs)
        val (todayStart, _) = CallStatisticsRepository.dateRangeMillis(StatsDateFilter.TODAY, null, null)
        val (weekStart, _) = CallStatisticsRepository.dateRangeMillis(StatsDateFilter.LAST_7_DAYS, null, null)
        val (monthStart, _) = CallStatisticsRepository.dateRangeMillis(StatsDateFilter.THIS_MONTH, null, null)
        val allRecent = _rawCallLog.value
        val todayEntries = allRecent.filter { it.timestampMillis >= todayStart }
        val weekEntries = allRecent.filter { it.timestampMillis >= weekStart }
        val monthEntries = allRecent.filter { it.timestampMillis >= monthStart }
        base.copy(
          callsTodayCount = todayEntries.size,
          callsThisWeekCount = weekEntries.size,
          callsThisMonthCount = monthEntries.size,
          todayDurationSeconds = todayEntries.sumOf { it.durationSeconds.coerceAtLeast(0L) },
          weekDurationSeconds = weekEntries.sumOf { it.durationSeconds.coerceAtLeast(0L) },
          monthDurationSeconds = monthEntries.sumOf { it.durationSeconds.coerceAtLeast(0L) },
        )
      }
    _callStatsSummary.value = summary
  }

  fun exportStatsCsv(uri: Uri) {
    viewModelScope.launch {
      statsRepo
        .exportStatsCsvToUri(uri, _callStatsSummary.value, _statsFilter.value.label)
        .onSuccess { _statusMessage.value = it }
        .onFailure { _statusMessage.value = it.message ?: "CSV export failed." }
    }
  }

  fun exportStatsPdf(uri: Uri) {
    viewModelScope.launch {
      statsRepo
        .exportStatsPdfToUri(uri, _callStatsSummary.value, _statsFilter.value.label)
        .onSuccess { _statusMessage.value = it }
        .onFailure { _statusMessage.value = it.message ?: "PDF export failed." }
    }
  }

  // --- Feature 4: Call Back Reminders ---

  fun scheduleReminder(
    existingId: Long = 0L,
    contactName: String,
    phoneNumber: String,
    scheduledAtMillis: Long,
    note: String,
    priority: ReminderPriority,
  ) {
    viewModelScope.launch {
      reminderScheduler.createOrUpdateReminder(
        existingId = existingId,
        contactName = contactName,
        phoneNumber = phoneNumber,
        scheduledAtMillis = scheduledAtMillis,
        note = note,
        priority = priority,
      )
      _statusMessage.value = "Scheduled callback reminder for ${contactName.ifBlank { phoneNumber }}."
    }
  }

  fun snoozeReminder(id: Long, delayMinutes: Int = 15) {
    viewModelScope.launch {
      reminderScheduler.snoozeReminder(id, delayMinutes)
      _statusMessage.value = "Snoozed reminder by $delayMinutes minutes."
    }
  }

  fun markReminderCompleted(id: Long) {
    viewModelScope.launch {
      reminderScheduler.markCompleted(id)
      _statusMessage.value = "Reminder marked completed."
    }
  }

  fun deleteReminder(id: Long) {
    viewModelScope.launch {
      reminderScheduler.deleteReminder(id)
      _statusMessage.value = "Deleted reminder."
    }
  }

  // --- Feature 5: Custom Ringtone Per Contact ---

  fun previewRingtone(uriString: String?) {
    if (!ringtoneRepo.playPreview(uriString)) {
      _statusMessage.value = "Unable to play ringtone preview on this device."
    }
  }

  fun stopRingtonePreview() {
    ringtoneRepo.stopPreview()
  }

  fun assignCustomRingtone(contact: ContactItem, uriString: String?) {
    viewModelScope.launch {
      ringtoneRepo
        .assignCustomRingtone(contact, uriString)
        .onSuccess { msg ->
          contactsRepo.invalidateCacheAndPaging()
          refreshSystemData()
          _statusMessage.value = msg
        }
        .onFailure { _statusMessage.value = it.message ?: "Failed to set custom ringtone." }
    }
  }

  fun restoreDefaultRingtone(contact: ContactItem) {
    viewModelScope.launch {
      ringtoneRepo
        .restoreDefaultRingtone(contact)
        .onSuccess { msg ->
          contactsRepo.invalidateCacheAndPaging()
          refreshSystemData()
          _statusMessage.value = msg
        }
        .onFailure { _statusMessage.value = it.message ?: "Failed to restore default ringtone." }
    }
  }

  fun restoreDefaultRingtoneById(rt: ContactRingtoneEntity) {
    viewModelScope.launch {
      val matchingContact =
        contactsRepo.hydrateContactsBatch(listOf(rt.contactId)).firstOrNull()
          ?: ContactItem(
            id = rt.contactId,
            lookupKey = rt.lookupKey,
            displayName = rt.displayName,
            primaryNumber = "",
            allNumbers = emptyList(),
          )
      restoreDefaultRingtone(matchingContact)
    }
  }

  // --- Feature 6: App Lock ---

  fun setupOrChangePin(newPin: String, currentPin: String? = null, onResult: (Result<Unit>) -> Unit = {}) {
    viewModelScope.launch {
      val res = appLockManager.setPinAndEnable(newPin, currentPin)
      res
        .onSuccess { _statusMessage.value = "App Lock PIN saved." }
        .onFailure { _statusMessage.value = it.message }
      onResult(res)
    }
  }

  fun disableAppLock(pin: String, onResult: (Result<Unit>) -> Unit = {}) {
    viewModelScope.launch {
      val res = appLockManager.disableWithPin(pin)
      res
        .onSuccess { _statusMessage.value = "App Lock disabled." }
        .onFailure { _statusMessage.value = it.message }
      onResult(res)
    }
  }

  fun verifyPinToUnlock(pin: String, onResult: (Boolean) -> Unit) {
    viewModelScope.launch {
      val ok = appLockManager.verifyAndUnlockWithPin(pin)
      if (ok) {
        recomputeStatisticsInternal()
      }
      onResult(ok)
    }
  }

  fun unlockFromBiometric() {
    appLockManager.unlockFromBiometric()
    viewModelScope.launch { recomputeStatisticsInternal() }
  }

  fun lockSessionNow() {
    appLockManager.lockNow()
  }

  fun onAppMovedToBackground() {
    appLockManager.onAppBackgrounded()
  }

  fun onAppReturnedToForeground() {
    viewModelScope.launch {
      appLockManager.checkRelockOnForeground()
      refreshSystemData(force = false)
    }
  }

  fun updateAppLockSettings(
    biometricEnabled: Boolean? = null,
    autoLockTimeoutSeconds: Int? = null,
    lockEntireApp: Boolean? = null,
    lockPrivateContacts: Boolean? = null,
    lockBackupRestore: Boolean? = null,
    lockCallHistory: Boolean? = null,
    lockSettings: Boolean? = null,
  ) {
    viewModelScope.launch {
      appLockManager.updateProtectionSettings(
        biometricEnabled = biometricEnabled,
        autoLockTimeoutSeconds = autoLockTimeoutSeconds,
        lockEntireApp = lockEntireApp,
        lockPrivateContacts = lockPrivateContacts,
        lockBackupRestore = lockBackupRestore,
        lockCallHistory = lockCallHistory,
        lockSettings = lockSettings,
      )
    }
  }

  // --- Feature 7: Private Contacts Vault ---

  fun markContactPrivate(contact: ContactItem, hideCallDetailsInApp: Boolean = true, note: String = "") {
    viewModelScope.launch {
      privateRepo.markExistingContactPrivate(contact, hideCallDetailsInApp, note)
      _statusMessage.value = "${contact.displayName} moved to Private Contacts."
      WidgetUpdater.refreshAllWidgets(getApplication())
    }
  }

  fun createVaultOnlyContact(
    displayName: String,
    phoneNumber: String,
    note: String = "",
    hideCallDetailsInApp: Boolean = true,
  ) {
    viewModelScope.launch {
      privateRepo.createVaultOnlyContact(displayName, phoneNumber, note, hideCallDetailsInApp)
      _statusMessage.value = "Saved Vault-only private contact."
    }
  }

  fun removePrivateContact(contactId: String) {
    viewModelScope.launch {
      privateRepo.removeFromPrivateContacts(contactId)
      _statusMessage.value = "Removed from Private Contacts."
      WidgetUpdater.refreshAllWidgets(getApplication())
    }
  }

  fun togglePrivateCallDetails(contact: PrivateContactDecrypted, hide: Boolean) {
    viewModelScope.launch { privateRepo.toggleHideCallDetails(contact, hide) }
  }

  // --- Feature 9: Smart Number Recognition ---

  fun extractSmartNumbers(rawText: String): List<SmartNumberMatch> =
    SmartNumberParser.extractPhoneNumbers(rawText, emptyList())

  suspend fun extractSmartNumbersAsync(rawText: String): List<SmartNumberMatch> {
    val parsed =
      withContext(Dispatchers.Default) {
        SmartNumberParser.extractPhoneNumbers(rawText, emptyList())
      }
    if (parsed.isEmpty()) return emptyList()
    return withContext(Dispatchers.IO) {
      val privIds = privateContactIds.value
      parsed.map { m ->
        val matched =
          systemRepo.lookupContactByNumber(m.e164Normalized)?.takeIf { it.id !in privIds }
        if (matched != null) m.copy(matchedContact = matched) else m
      }
    }
  }

  suspend fun detectClipboardPhoneNumberAsync(clipboardText: String): SmartNumberMatch? {
    if (!preferences.value.clipboardNumberDetectionEnabled) return null
    val match =
      withContext(Dispatchers.Default) {
        SmartNumberParser.parseSingleNumber(clipboardText, emptyList())
      } ?: return null
    val currentNorm = PhoneNumberUtilsEx.normalize(_dialedNumber.value)
    if (currentNorm.isNotEmpty() && PhoneNumberUtilsEx.normalize(match.e164Normalized) == currentNorm) {
      return null
    }
    val privIds = privateContactIds.value
    val contact =
      withContext(Dispatchers.IO) {
        systemRepo.lookupContactByNumber(match.e164Normalized)?.takeIf { it.id !in privIds }
      }
    return if (contact != null) match.copy(matchedContact = contact) else match
  }

  // --- Recents & Notes & Blocking ---

  fun setRecentsFilter(filter: RecentsFilter) {
    _recentsFilter.value = filter
  }

  fun onMissedCallsViewed() {
    viewModelScope.launch { systemRepo.clearMissedCallNotificationState() }
  }

  fun setRecentsSearchQuery(query: String) {
    _recentsSearchQuery.value = query
  }

  fun setContactSearchQuery(query: String) {
    _contactSearchQuery.value = query
  }

  fun setPickerSearchQuery(query: String) {
    _pickerSearchQuery.value = query
  }

  fun toggleBlockNumber(rawNumber: String, displayNumber: String) {
    val normalized = PhoneNumberUtilsEx.normalize(rawNumber)
    if (normalized.isEmpty()) return
    viewModelScope.launch {
      val currentlyBlocked = dao.isBlocked(normalized)
      if (currentlyBlocked) {
        dao.deleteBlockedNumber(normalized)
        systemRepo.syncBlockedNumberWithSystem(rawNumber, shouldBlock = false)
        _statusMessage.value = "Unblocked $displayNumber."
      } else {
        dao.upsertBlockedNumber(
          BlockedNumberEntity(
            normalizedNumber = normalized,
            displayNumber = displayNumber,
          )
        )
        systemRepo.syncBlockedNumberWithSystem(rawNumber, shouldBlock = true)
        _statusMessage.value = "Blocked $displayNumber."
      }
    }
  }

  fun addManualBlockedNumber(rawNumber: String, reason: String = "") {
    val normalized = PhoneNumberUtilsEx.normalize(rawNumber)
    if (normalized.isEmpty()) return
    val formatted = PhoneNumberUtilsEx.formatDisplayNumber(rawNumber)
    viewModelScope.launch {
      dao.upsertBlockedNumber(
        BlockedNumberEntity(
          normalizedNumber = normalized,
          displayNumber = formatted.ifBlank { rawNumber },
          reason = reason.trim(),
        )
      )
      systemRepo.syncBlockedNumberWithSystem(rawNumber, shouldBlock = true)
      _statusMessage.value = "Blocked $formatted."
    }
  }

  fun saveCallNote(rawNumber: String, displayNumber: String, noteText: String, tag: String = "") {
    val normalized = PhoneNumberUtilsEx.normalize(rawNumber)
    if (normalized.isEmpty()) return
    viewModelScope.launch {
      if (noteText.isBlank() && tag.isBlank()) {
        dao.deleteCallNote(normalized)
      } else {
        dao.upsertCallNote(
          CallNoteEntity(
            normalizedNumber = normalized,
            displayNumber = displayNumber,
            noteText = noteText.trim(),
            tag = tag.trim(),
          )
        )
      }
      _statusMessage.value = "Saved note."
    }
  }

  fun deleteCallLogEntry(id: Long) {
    viewModelScope.launch {
      val ok = systemRepo.deleteCallLogEntry(id)
      if (ok) {
        _rawCallLog.value = _rawCallLog.value.filterNot { it.id == id }
        recomputeStatisticsInternal()
        WidgetUpdater.refreshAllWidgets(getApplication())
        _statusMessage.value = "Call entry removed."
      } else {
        _statusMessage.value = "Grant Write Call Log permission to delete entries."
      }
    }
  }

  fun clearAllCallLog() {
    viewModelScope.launch {
      val ok = systemRepo.clearAllCallLog()
      if (ok) {
        _rawCallLog.value = emptyList()
        recomputeStatisticsInternal()
        WidgetUpdater.refreshAllWidgets(getApplication())
        _statusMessage.value = "Call history cleared."
      } else {
        _statusMessage.value = "Grant Write Call Log permission to clear call history."
      }
    }
  }

  fun reportSpamAndBlock(rawNumber: String, displayNumber: String, reason: String = "Spam (local report)") {
    val normalized = PhoneNumberUtilsEx.normalize(rawNumber)
    if (normalized.isEmpty()) return
    viewModelScope.launch {
      dao.upsertBlockedNumber(
        BlockedNumberEntity(
          normalizedNumber = normalized,
          displayNumber = displayNumber.ifBlank { rawNumber },
          reason = reason.trim().ifBlank { "Spam (local report)" },
        )
      )
      systemRepo.syncBlockedNumberWithSystem(rawNumber, true)
      _statusMessage.value = "Reported as spam & added to local blocklist."
    }
  }

  fun saveContactCustomMeta(
    contactId: String,
    colorHex: Long?,
    note: String,
    birthday: String,
    isEmergency: Boolean,
  ) {
    if (contactId.isBlank()) return
    viewModelScope.launch {
      dao.upsertContactCustomMeta(
        ContactCustomMetaEntity(
          contactId = contactId,
          colorHex = colorHex,
          note = note.trim(),
          birthday = birthday.trim(),
          isEmergency = isEmergency,
          updatedAtMillis = System.currentTimeMillis(),
        )
      )
      _statusMessage.value = "Contact customization saved."
    }
  }

  // --- Preferences ---

  fun setDialpadTones(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setDialpadTones(enabled) }
  }

  fun setHapticFeedback(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setHapticFeedback(enabled) }
  }

  fun setConfirmBeforeCall(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setConfirmBeforeCall(enabled) }
  }

  fun setAutoSpeakerOnCall(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setAutoSpeakerOnCall(enabled) }
  }

  fun setPreferredAccount(accountId: String) {
    viewModelScope.launch { prefsRepo.setPreferredPhoneAccountId(accountId) }
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { prefsRepo.setThemeMode(mode) }
  }

  fun setContactSortOrder(order: ContactSortOrder) {
    viewModelScope.launch { prefsRepo.setContactSortOrder(order) }
  }

  fun setFavoritesGridLayout(isGrid: Boolean) {
    viewModelScope.launch { prefsRepo.setFavoritesGridLayout(isGrid) }
  }

  fun setHidePrivateCallsInRecents(hide: Boolean) {
    viewModelScope.launch { prefsRepo.setHidePrivateCallsInRecents(hide) }
  }

  fun setClipboardNumberDetection(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setClipboardNumberDetection(enabled) }
  }

  fun setIncomingCallVibrationEnabled(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setIncomingCallVibrationEnabled(enabled) }
  }

  fun setVibrateInVibrateModeEnabled(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setVibrateInVibrateModeEnabled(enabled) }
  }

  fun setIncomingCallVibrationPattern(pattern: VibrationPattern) {
    viewModelScope.launch { prefsRepo.setIncomingCallVibrationPattern(pattern) }
  }

  fun previewIncomingVibrationPattern(pattern: VibrationPattern) {
    val ok = IncomingCallAlertController(getApplication()).previewPattern(pattern)
    if (!ok) {
      _statusMessage.value = "No vibrator hardware available on this device."
    }
  }

  fun setBlockPrivateNumbers(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setBlockPrivateNumbers(enabled) }
  }

  fun setFlashOnIncomingCall(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setFlashOnIncomingCall(enabled) }
  }

  fun setVibrateOnCallConnect(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setVibrateOnCallConnect(enabled) }
  }

  fun setVibrateOnCallDisconnect(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setVibrateOnCallDisconnect(enabled) }
  }

  fun setHomeShowSearchBar(show: Boolean) {
    viewModelScope.launch { prefsRepo.setHomeShowSearchBar(show) }
  }

  fun setHomeShowQuickTools(show: Boolean) {
    viewModelScope.launch { prefsRepo.setHomeShowQuickTools(show) }
  }

  fun setHomeShowRecentCalls(show: Boolean) {
    viewModelScope.launch { prefsRepo.setHomeShowRecentCalls(show) }
  }

  fun setHomeShowMissedBadge(show: Boolean) {
    viewModelScope.launch { prefsRepo.setHomeShowMissedBadge(show) }
  }

  fun setAppLanguage(language: AppLanguage) {
    viewModelScope.launch { prefsRepo.setAppLanguage(language) }
  }

  // --- Feature 10: Call Recorder & Playback ---

  fun setAutoRecordCalls(enabled: Boolean) {
    viewModelScope.launch { prefsRepo.setAutoRecordCalls(enabled) }
  }

  fun setAutoRecordRule(rule: AutoRecordRule) {
    viewModelScope.launch { prefsRepo.setAutoRecordRule(rule) }
  }

  fun toggleRecordingPlayPause(recording: CallRecordingEntity) {
    recordingPlayer.togglePlayPause(recording)
  }

  fun seekRecordingPlayback(positionMillis: Long) {
    recordingPlayer.seekTo(positionMillis)
  }

  fun skipRecordingPlayback(deltaMillis: Long) {
    recordingPlayer.skipBy(deltaMillis)
  }

  fun cycleRecordingPlaybackSpeed() {
    recordingPlayer.cycleSpeed()
  }

  fun stopRecordingPlayback() {
    recordingPlayer.stop()
  }

  fun clearRecordingPlaybackError() {
    recordingPlayer.clearError()
  }

  fun toggleRecordingStarred(recording: CallRecordingEntity) {
    viewModelScope.launch { recordingRepo.toggleStarred(recording) }
  }

  fun updateRecordingNotes(recordingId: Long, notes: String) {
    viewModelScope.launch {
      recordingRepo.updateNotes(recordingId, notes)
      _statusMessage.value = "Saved recording note."
    }
  }

  fun deleteRecording(recording: CallRecordingEntity) {
    viewModelScope.launch {
      if (recordingPlayer.state.value.playingRecordingId == recording.id) {
        recordingPlayer.stop()
      }
      recordingRepo.deleteRecording(recording)
      _statusMessage.value = "Deleted recording."
    }
  }

  fun shareRecording(recording: CallRecordingEntity) {
    if (!recordingRepo.shareRecording(recording)) {
      _statusMessage.value = "Recording audio file could not be shared."
    }
  }

  fun clearStatusMessage() {
    _statusMessage.value = null
  }

  private fun playKeyTone(ch: Char?) {
    val tone =
      when (ch) {
        '0' -> ToneGenerator.TONE_DTMF_0
        '1' -> ToneGenerator.TONE_DTMF_1
        '2' -> ToneGenerator.TONE_DTMF_2
        '3' -> ToneGenerator.TONE_DTMF_3
        '4' -> ToneGenerator.TONE_DTMF_4
        '5' -> ToneGenerator.TONE_DTMF_5
        '6' -> ToneGenerator.TONE_DTMF_6
        '7' -> ToneGenerator.TONE_DTMF_7
        '8' -> ToneGenerator.TONE_DTMF_8
        '9' -> ToneGenerator.TONE_DTMF_9
        '*' -> ToneGenerator.TONE_DTMF_S
        '#' -> ToneGenerator.TONE_DTMF_P
        else -> return
      }
    try {
      toneGenerator?.startTone(tone, 110)
    } catch (_: Throwable) {}
  }

  override fun onCleared() {
    contactsRepo.dispose()
    ringtoneRepo.stopPreview()
    recordingPlayer.stop()
    try {
      toneGenerator?.release()
    } catch (_: Throwable) {}
    toneGenerator = null
    super.onCleared()
  }
}
