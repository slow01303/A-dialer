package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.example.domain.model.AppLanguage
import com.example.domain.model.AutoRecordRule
import com.example.domain.model.ContactSortOrder
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.GroupSortOrder
import com.example.domain.model.ThemeMode
import com.example.domain.model.VibrationPattern
import java.util.WeakHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val dataStoreLock = Any()
private val dataStoreByAppContext = WeakHashMap<Context, DataStore<Preferences>>()

private val Context.dialerPrefsDataStore: DataStore<Preferences>
  get() {
    val appCtx = applicationContext ?: this
    synchronized(dataStoreLock) {
      return dataStoreByAppContext.getOrPut(appCtx) {
        PreferenceDataStoreFactory.create(
          produceFile = { appCtx.preferencesDataStoreFile("a_dailer_prefs") }
        )
      }
    }
  }

data class DialerPreferences(
  val dialpadTonesEnabled: Boolean = true,
  val hapticFeedbackEnabled: Boolean = true,
  val confirmBeforeCall: Boolean = false,
  val autoSpeakerOnCall: Boolean = false,
  val preferredPhoneAccountId: String = "",
  val selectedGoogleAccounts: Set<String> = emptySet(),
  val knownGoogleAccounts: Set<String> = emptySet(),
  val contactSourceFilter: ContactSourceFilter = ContactSourceFilter.ALL_CONTACTS,
  val themeMode: ThemeMode = ThemeMode.LIGHT,
  val contactSortOrder: ContactSortOrder = ContactSortOrder.MOST_USED,
  val favoritesGridLayout: Boolean = true,
  val defaultGroupsSeeded: Boolean = false,
  val groupSortOrder: GroupSortOrder = GroupSortOrder.NAME,
  val hidePrivateCallsInRecents: Boolean = true,
  val clipboardNumberDetectionEnabled: Boolean = true,
  val incomingCallVibrationEnabled: Boolean = true,
  val vibrateInVibrateModeEnabled: Boolean = true,
  val incomingCallVibrationPattern: VibrationPattern = VibrationPattern.STANDARD,
  val autoRecordCalls: Boolean = false,
  val autoRecordRule: AutoRecordRule = AutoRecordRule.ALL_CALLS,
  val gdriveAutoBackupEnabled: Boolean = false,
  val gdriveAccountEmail: String = "",
  val gdriveIncludeContacts: Boolean = true,
  val gdriveWifiOnly: Boolean = true,
  val gdriveLastBackupMillis: Long = 0L,
  val gdriveLastBackupStatus: String = "",
  val gdriveLastBackupFileName: String = "",
  val blockPrivateNumbers: Boolean = false,
  val flashOnIncomingCall: Boolean = false,
  val vibrateOnCallConnect: Boolean = true,
  val vibrateOnCallDisconnect: Boolean = true,
  val homeShowSearchBar: Boolean = true,
  val homeShowQuickTools: Boolean = true,
  val homeShowRecentCalls: Boolean = true,
  val homeShowMissedBadge: Boolean = true,
  val appLanguage: AppLanguage = AppLanguage.SYSTEM,
)

class DialerPreferencesRepository(private val context: Context) {
  private object Keys {
    val DIALPAD_TONES = booleanPreferencesKey("dialpad_tones_enabled")
    val HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback_enabled")
    val CONFIRM_BEFORE_CALL = booleanPreferencesKey("confirm_before_call")
    val AUTO_SPEAKER = booleanPreferencesKey("auto_speaker_on_call")
    val PREFERRED_ACCOUNT_ID = stringPreferencesKey("preferred_phone_account_id")
    val SELECTED_GOOGLE_ACCOUNTS = stringSetPreferencesKey("selected_google_accounts")
    val KNOWN_GOOGLE_ACCOUNTS = stringSetPreferencesKey("known_google_accounts")
    val CONTACT_SOURCE_FILTER = stringPreferencesKey("contact_source_filter")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val CONTACT_SORT_ORDER = stringPreferencesKey("contact_sort_order")
    val FAVORITES_GRID_LAYOUT = booleanPreferencesKey("favorites_grid_layout")
    val DEFAULT_GROUPS_SEEDED = booleanPreferencesKey("default_groups_seeded")
    val GROUP_SORT_ORDER = stringPreferencesKey("group_sort_order")
    val HIDE_PRIVATE_CALLS = booleanPreferencesKey("hide_private_calls_in_recents")
    val CLIPBOARD_DETECTION = booleanPreferencesKey("clipboard_number_detection_enabled")
    val INCOMING_CALL_VIBRATION = booleanPreferencesKey("incoming_call_vibration_enabled")
    val VIBRATE_IN_VIBRATE_MODE = booleanPreferencesKey("vibrate_in_vibrate_mode_enabled")
    val INCOMING_VIBRATION_PATTERN = stringPreferencesKey("incoming_call_vibration_pattern")
    val AUTO_RECORD_CALLS = booleanPreferencesKey("auto_record_calls")
    val AUTO_RECORD_RULE = stringPreferencesKey("auto_record_rule")
    val GDRIVE_AUTO_BACKUP_ENABLED = booleanPreferencesKey("gdrive_auto_backup_enabled")
    val GDRIVE_ACCOUNT_EMAIL = stringPreferencesKey("gdrive_account_email")
    val GDRIVE_INCLUDE_CONTACTS = booleanPreferencesKey("gdrive_include_contacts")
    val GDRIVE_WIFI_ONLY = booleanPreferencesKey("gdrive_wifi_only")
    val GDRIVE_LAST_BACKUP_MILLIS = longPreferencesKey("gdrive_last_backup_millis")
    val GDRIVE_LAST_BACKUP_STATUS = stringPreferencesKey("gdrive_last_backup_status")
    val GDRIVE_LAST_BACKUP_FILENAME = stringPreferencesKey("gdrive_last_backup_filename")
    val BLOCK_PRIVATE_NUMBERS = booleanPreferencesKey("block_private_numbers")
    val FLASH_ON_INCOMING_CALL = booleanPreferencesKey("flash_on_incoming_call")
    val VIBRATE_ON_CALL_CONNECT = booleanPreferencesKey("vibrate_on_call_connect")
    val VIBRATE_ON_CALL_DISCONNECT = booleanPreferencesKey("vibrate_on_call_disconnect")
    val HOME_SHOW_SEARCH_BAR = booleanPreferencesKey("home_show_search_bar")
    val HOME_SHOW_QUICK_TOOLS = booleanPreferencesKey("home_show_quick_tools")
    val HOME_SHOW_RECENT_CALLS = booleanPreferencesKey("home_show_recent_calls")
    val HOME_SHOW_MISSED_BADGE = booleanPreferencesKey("home_show_missed_badge")
    val APP_LANGUAGE = stringPreferencesKey("app_language")
  }

  val preferencesFlow: Flow<DialerPreferences> =
    context.dialerPrefsDataStore.data.map { prefs ->
      DialerPreferences(
        dialpadTonesEnabled = prefs[Keys.DIALPAD_TONES] ?: true,
        hapticFeedbackEnabled = prefs[Keys.HAPTIC_FEEDBACK] ?: true,
        confirmBeforeCall = prefs[Keys.CONFIRM_BEFORE_CALL] ?: false,
        autoSpeakerOnCall = prefs[Keys.AUTO_SPEAKER] ?: false,
        preferredPhoneAccountId = prefs[Keys.PREFERRED_ACCOUNT_ID] ?: "",
        selectedGoogleAccounts = prefs[Keys.SELECTED_GOOGLE_ACCOUNTS] ?: emptySet(),
        knownGoogleAccounts = prefs[Keys.KNOWN_GOOGLE_ACCOUNTS] ?: emptySet(),
        contactSourceFilter =
          prefs[Keys.CONTACT_SOURCE_FILTER]
            ?.let { runCatching { ContactSourceFilter.valueOf(it) }.getOrNull() }
            ?: ContactSourceFilter.ALL_CONTACTS,
        themeMode =
          prefs[Keys.THEME_MODE]
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.LIGHT,
        contactSortOrder =
          prefs[Keys.CONTACT_SORT_ORDER]
            ?.let { runCatching { ContactSortOrder.valueOf(it) }.getOrNull() }
            ?: ContactSortOrder.MOST_USED,
        favoritesGridLayout = prefs[Keys.FAVORITES_GRID_LAYOUT] ?: true,
        defaultGroupsSeeded = prefs[Keys.DEFAULT_GROUPS_SEEDED] ?: false,
        groupSortOrder =
          prefs[Keys.GROUP_SORT_ORDER]
            ?.let { runCatching { GroupSortOrder.valueOf(it) }.getOrNull() }
            ?: GroupSortOrder.NAME,
        hidePrivateCallsInRecents = prefs[Keys.HIDE_PRIVATE_CALLS] ?: true,
        clipboardNumberDetectionEnabled = prefs[Keys.CLIPBOARD_DETECTION] ?: true,
        incomingCallVibrationEnabled = prefs[Keys.INCOMING_CALL_VIBRATION] ?: true,
        vibrateInVibrateModeEnabled = prefs[Keys.VIBRATE_IN_VIBRATE_MODE] ?: true,
        incomingCallVibrationPattern =
          prefs[Keys.INCOMING_VIBRATION_PATTERN]
            ?.let { runCatching { VibrationPattern.valueOf(it) }.getOrNull() }
            ?: VibrationPattern.STANDARD,
        autoRecordCalls = prefs[Keys.AUTO_RECORD_CALLS] ?: false,
        autoRecordRule =
          prefs[Keys.AUTO_RECORD_RULE]
            ?.let { runCatching { AutoRecordRule.valueOf(it) }.getOrNull() }
            ?: AutoRecordRule.ALL_CALLS,
        gdriveAutoBackupEnabled = prefs[Keys.GDRIVE_AUTO_BACKUP_ENABLED] ?: false,
        gdriveAccountEmail = prefs[Keys.GDRIVE_ACCOUNT_EMAIL] ?: "",
        gdriveIncludeContacts = prefs[Keys.GDRIVE_INCLUDE_CONTACTS] ?: true,
        gdriveWifiOnly = prefs[Keys.GDRIVE_WIFI_ONLY] ?: true,
        gdriveLastBackupMillis = prefs[Keys.GDRIVE_LAST_BACKUP_MILLIS] ?: 0L,
        gdriveLastBackupStatus = prefs[Keys.GDRIVE_LAST_BACKUP_STATUS] ?: "",
        gdriveLastBackupFileName = prefs[Keys.GDRIVE_LAST_BACKUP_FILENAME] ?: "",
        blockPrivateNumbers = prefs[Keys.BLOCK_PRIVATE_NUMBERS] ?: false,
        flashOnIncomingCall = prefs[Keys.FLASH_ON_INCOMING_CALL] ?: false,
        vibrateOnCallConnect = prefs[Keys.VIBRATE_ON_CALL_CONNECT] ?: true,
        vibrateOnCallDisconnect = prefs[Keys.VIBRATE_ON_CALL_DISCONNECT] ?: true,
        homeShowSearchBar = prefs[Keys.HOME_SHOW_SEARCH_BAR] ?: true,
        homeShowQuickTools = prefs[Keys.HOME_SHOW_QUICK_TOOLS] ?: true,
        homeShowRecentCalls = prefs[Keys.HOME_SHOW_RECENT_CALLS] ?: true,
        homeShowMissedBadge = prefs[Keys.HOME_SHOW_MISSED_BADGE] ?: true,
        appLanguage =
          prefs[Keys.APP_LANGUAGE]
            ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
            ?: AppLanguage.SYSTEM,
      )
    }

  suspend fun setDialpadTones(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.DIALPAD_TONES] = enabled }
  }

  suspend fun setHapticFeedback(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.HAPTIC_FEEDBACK] = enabled }
  }

  suspend fun setConfirmBeforeCall(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.CONFIRM_BEFORE_CALL] = enabled }
  }

  suspend fun setAutoSpeakerOnCall(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.AUTO_SPEAKER] = enabled }
  }

  suspend fun setPreferredPhoneAccountId(accountId: String) {
    context.dialerPrefsDataStore.edit { it[Keys.PREFERRED_ACCOUNT_ID] = accountId }
  }

  suspend fun setSelectedGoogleAccounts(accounts: Set<String>) {
    context.dialerPrefsDataStore.edit { prefs ->
      prefs[Keys.SELECTED_GOOGLE_ACCOUNTS] = accounts
      if (accounts.isNotEmpty()) {
        prefs[Keys.CONTACT_SOURCE_FILTER] = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS.name
      }
    }
  }

  suspend fun addKnownGoogleAccount(accountName: String) {
    if (accountName.isBlank()) return
    context.dialerPrefsDataStore.edit { prefs ->
      val currentKnown = prefs[Keys.KNOWN_GOOGLE_ACCOUNTS] ?: emptySet()
      val currentSelected = prefs[Keys.SELECTED_GOOGLE_ACCOUNTS] ?: emptySet()
      prefs[Keys.KNOWN_GOOGLE_ACCOUNTS] = currentKnown + accountName
      prefs[Keys.SELECTED_GOOGLE_ACCOUNTS] = currentSelected + accountName
      prefs[Keys.CONTACT_SOURCE_FILTER] = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS.name
    }
  }

  suspend fun reconcileRemovedGoogleAccounts(activeAccountsOnDevice: Set<String>) {
    context.dialerPrefsDataStore.edit { prefs ->
      val currentKnown = prefs[Keys.KNOWN_GOOGLE_ACCOUNTS] ?: emptySet()
      val currentSelected = prefs[Keys.SELECTED_GOOGLE_ACCOUNTS] ?: emptySet()
      if (activeAccountsOnDevice.isEmpty()) return@edit
      val normalizedActive =
        activeAccountsOnDevice.map { it.trim().lowercase(java.util.Locale.US) }.toSet()
      val prunedKnown =
        currentKnown.filterTo(linkedSetOf()) {
          it.trim().lowercase(java.util.Locale.US) in normalizedActive
        }
      val prunedSelected =
        currentSelected.filterTo(linkedSetOf()) {
          it.trim().lowercase(java.util.Locale.US) in normalizedActive
        }
      if (prunedKnown != currentKnown) {
        prefs[Keys.KNOWN_GOOGLE_ACCOUNTS] = prunedKnown
      }
      if (prunedSelected != currentSelected) {
        prefs[Keys.SELECTED_GOOGLE_ACCOUNTS] = prunedSelected
      }
      if (currentSelected.isNotEmpty() && prunedSelected.isEmpty()) {
        prefs[Keys.CONTACT_SOURCE_FILTER] = ContactSourceFilter.ALL_CONTACTS.name
      }
    }
  }

  suspend fun setContactSourceFilter(filter: ContactSourceFilter) {
    context.dialerPrefsDataStore.edit { it[Keys.CONTACT_SOURCE_FILTER] = filter.name }
  }

  suspend fun setThemeMode(mode: ThemeMode) {
    context.dialerPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setContactSortOrder(order: ContactSortOrder) {
    context.dialerPrefsDataStore.edit { it[Keys.CONTACT_SORT_ORDER] = order.name }
  }

  suspend fun setFavoritesGridLayout(isGrid: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.FAVORITES_GRID_LAYOUT] = isGrid }
  }

  suspend fun markDefaultGroupsSeeded() {
    context.dialerPrefsDataStore.edit { it[Keys.DEFAULT_GROUPS_SEEDED] = true }
  }

  suspend fun setGroupSortOrder(order: GroupSortOrder) {
    context.dialerPrefsDataStore.edit { it[Keys.GROUP_SORT_ORDER] = order.name }
  }

  suspend fun setHidePrivateCallsInRecents(hide: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.HIDE_PRIVATE_CALLS] = hide }
  }

  suspend fun setClipboardNumberDetection(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.CLIPBOARD_DETECTION] = enabled }
  }

  suspend fun setIncomingCallVibrationEnabled(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.INCOMING_CALL_VIBRATION] = enabled }
  }

  suspend fun setVibrateInVibrateModeEnabled(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.VIBRATE_IN_VIBRATE_MODE] = enabled }
  }

  suspend fun setIncomingCallVibrationPattern(pattern: VibrationPattern) {
    context.dialerPrefsDataStore.edit { it[Keys.INCOMING_VIBRATION_PATTERN] = pattern.name }
  }

  suspend fun setAutoRecordCalls(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.AUTO_RECORD_CALLS] = enabled }
  }

  suspend fun setAutoRecordRule(rule: AutoRecordRule) {
    context.dialerPrefsDataStore.edit { it[Keys.AUTO_RECORD_RULE] = rule.name }
  }

  suspend fun setGoogleDriveAutoBackupEnabled(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.GDRIVE_AUTO_BACKUP_ENABLED] = enabled }
  }

  suspend fun setGoogleDriveAccountEmail(email: String) {
    context.dialerPrefsDataStore.edit { it[Keys.GDRIVE_ACCOUNT_EMAIL] = email.trim() }
  }

  suspend fun setGoogleDriveIncludeContacts(include: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.GDRIVE_INCLUDE_CONTACTS] = include }
  }

  suspend fun setGoogleDriveWifiOnly(wifiOnly: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.GDRIVE_WIFI_ONLY] = wifiOnly }
  }

  suspend fun setGoogleDriveBackupStatus(status: String) {
    context.dialerPrefsDataStore.edit { it[Keys.GDRIVE_LAST_BACKUP_STATUS] = status }
  }

  suspend fun recordGoogleDriveBackupSuccess(
    timestampMillis: Long,
    status: String,
    fileName: String,
    accountEmail: String? = null,
  ) {
    context.dialerPrefsDataStore.edit { prefs ->
      prefs[Keys.GDRIVE_LAST_BACKUP_MILLIS] = timestampMillis
      prefs[Keys.GDRIVE_LAST_BACKUP_STATUS] = status
      prefs[Keys.GDRIVE_LAST_BACKUP_FILENAME] = fileName
      if (!accountEmail.isNullOrBlank()) {
        prefs[Keys.GDRIVE_ACCOUNT_EMAIL] = accountEmail.trim()
      }
    }
  }

  suspend fun clearGoogleDriveConnection() {
    context.dialerPrefsDataStore.edit { prefs ->
      prefs[Keys.GDRIVE_AUTO_BACKUP_ENABLED] = false
      prefs[Keys.GDRIVE_ACCOUNT_EMAIL] = ""
      prefs[Keys.GDRIVE_LAST_BACKUP_STATUS] = "Disconnected"
    }
  }

  suspend fun setBlockPrivateNumbers(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.BLOCK_PRIVATE_NUMBERS] = enabled }
  }

  suspend fun setFlashOnIncomingCall(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.FLASH_ON_INCOMING_CALL] = enabled }
  }

  suspend fun setVibrateOnCallConnect(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.VIBRATE_ON_CALL_CONNECT] = enabled }
  }

  suspend fun setVibrateOnCallDisconnect(enabled: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.VIBRATE_ON_CALL_DISCONNECT] = enabled }
  }

  suspend fun setHomeShowSearchBar(show: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.HOME_SHOW_SEARCH_BAR] = show }
  }

  suspend fun setHomeShowQuickTools(show: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.HOME_SHOW_QUICK_TOOLS] = show }
  }

  suspend fun setHomeShowRecentCalls(show: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.HOME_SHOW_RECENT_CALLS] = show }
  }

  suspend fun setHomeShowMissedBadge(show: Boolean) {
    context.dialerPrefsDataStore.edit { it[Keys.HOME_SHOW_MISSED_BADGE] = show }
  }

  suspend fun setAppLanguage(language: AppLanguage) {
    context.dialerPrefsDataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
  }
}
