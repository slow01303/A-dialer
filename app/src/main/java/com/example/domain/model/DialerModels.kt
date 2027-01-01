package com.example.domain.model

enum class CallType {
  INCOMING,
  OUTGOING,
  MISSED,
  REJECTED,
  BLOCKED,
  VOICEMAIL,
  UNKNOWN,
}

enum class ContactSourceFilter(val label: String) {
  ALL_CONTACTS("All Contacts"),
  SELECTED_GOOGLE_ACCOUNTS("Selected Google Accounts"),
}

enum class ThemeMode(val label: String) {
  LIGHT("Light"),
  DARK("Dark"),
  SYSTEM("System Default"),
}

enum class AppLanguage(val label: String, val tag: String) {
  SYSTEM("System", ""),
  ENGLISH("English", "en"),
  BENGALI("বাংলা", "bn"),
  HINDI("हिन्दी", "hi"),
  SPANISH("Español", "es"),
  ARABIC("العربية", "ar"),
}

enum class ContactSortOrder(val label: String) {
  MOST_USED("Recents"),
  FIRST_NAME("First Name"),
  LAST_NAME("Last Name"),
}

enum class GroupSortOrder(val label: String) {
  NAME("Name"),
  RECENTLY_ADDED("Recently Added"),
  FREQUENTLY_CONTACTED("Frequently Contacted"),
}

enum class ReminderPriority(val label: String) {
  HIGH("High"),
  NORMAL("Normal"),
  LOW("Low"),
}

enum class ReminderStatus(val label: String) {
  UPCOMING("Upcoming"),
  SNOOZED("Snoozed"),
  COMPLETED("Completed"),
}

enum class StatsDateFilter(val label: String) {
  TODAY("Today"),
  YESTERDAY("Yesterday"),
  LAST_7_DAYS("Last 7 Days"),
  LAST_30_DAYS("Last 30 Days"),
  THIS_MONTH("This Month"),
  PREVIOUS_MONTH("Previous Month"),
  THIS_YEAR("This Year"),
  CUSTOM("Custom Range"),
}

enum class AppLockSection(val label: String) {
  ENTIRE_APP("Entire Application"),
  PRIVATE_CONTACTS("Private Contacts"),
  BACKUP_RESTORE("Backup & Restore"),
  CALL_HISTORY("Call History"),
  SETTINGS("Settings"),
}

enum class AutoRecordRule(val label: String) {
  ALL_CALLS("All Calls"),
  UNKNOWN_ONLY("Unknown Numbers"),
  CONTACTS_ONLY("Saved Contacts"),
}

enum class VibrationPattern(
  val label: String,
  val timings: LongArray,
  val amplitudes: IntArray,
) {
  STANDARD(
    label = "Standard",
    timings = longArrayOf(0L, 800L, 800L),
    amplitudes = intArrayOf(0, 255, 0),
  ),
  HEARTBEAT(
    label = "Heartbeat",
    timings = longArrayOf(0L, 250L, 180L, 250L, 900L),
    amplitudes = intArrayOf(0, 220, 0, 255, 0),
  ),
  RAPID(
    label = "Rapid Pulse",
    timings = longArrayOf(0L, 400L, 400L),
    amplitudes = intArrayOf(0, 235, 0),
  ),
  GENTLE(
    label = "Gentle",
    timings = longArrayOf(0L, 500L, 1100L),
    amplitudes = intArrayOf(0, 175, 0),
  ),
}

data class GoogleAccountInfo(
  val name: String,
  val type: String = GOOGLE_ACCOUNT_TYPE,
  val contactCount: Int = 0,
  val isVisibleToAccountManager: Boolean = false,
) {
  companion object {
    const val GOOGLE_ACCOUNT_TYPE = "com.google"
    const val WHATSAPP_PROFILE_MIME = "vnd.android.cursor.item/vnd.com.whatsapp.profile"
    const val WHATSAPP_VOIP_CALL_MIME = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"

    fun isGoogleOrMailAccountType(accountType: String?): Boolean {
      val t = accountType?.trim()?.lowercase(java.util.Locale.US).orEmpty()
      if (t.isEmpty()) return false
      return t == GOOGLE_ACCOUNT_TYPE ||
        t.startsWith("com.google.") ||
        t == "com.android.exchange" ||
        t == "com.android.email" ||
        t == "com.microsoft.office.outlook" ||
        t == "org.davdroid" ||
        t.contains("gmail") ||
        t.contains("google") ||
        t.contains("exchange") ||
        t.contains("imap") ||
        t.contains("pop3")
    }

    fun isEmailLikeAccountName(accountName: String?): Boolean {
      val n = accountName?.trim().orEmpty()
      return n.contains('@') && n.contains('.') && !n.contains(' ')
    }

    fun extractPhoneFromWhatsAppJid(raw: String?): String? {
      val value = raw?.trim().orEmpty()
      if (!value.endsWith("@s.whatsapp.net", ignoreCase = true)) return null
      val localPart = value.substringBefore('@')
      val digits = localPart.filter { it.isDigit() }
      return if (digits.length >= 5) "+$digits" else null
    }
  }
}

data class PhoneNumberEntry(
  val number: String,
  val normalizedNumber: String,
  val label: String,
)

data class ContactItem(
  val id: String,
  val lookupKey: String,
  val displayName: String,
  val primaryNumber: String,
  val allNumbers: List<PhoneNumberEntry>,
  val photoUri: String? = null,
  val isStarred: Boolean = false,
  val googleAccountNames: Set<String> = emptySet(),
  val allAccountNames: Set<String> = emptySet(),
  val customRingtoneUri: String? = null,
  val firstName: String? = null,
  val lastName: String? = null,
  val email: String? = null,
  val company: String? = null,
  val callCount: Int = 0,
  val lastCalledMillis: Long = 0L,
)

data class ContactsLoadingSummary(
  val isLoading: Boolean = false,
  val activeAccountLabel: String = "All Accounts",
  val totalAvailableCount: Int = 0,
  val loadedCount: Int = 0,
  val isFromCache: Boolean = false,
  val errorMessage: String? = null,
  val frequentCount: Int = 0,
)

data class DuplicateContactGroup(
  val normalizedNumber: String,
  val displayNumber: String,
  val contacts: List<ContactItem>,
)

data class CallLogEntry(
  val id: Long,
  val number: String,
  val normalizedNumber: String,
  val formattedNumber: String,
  val cachedName: String?,
  val type: CallType,
  val timestampMillis: Long,
  val durationSeconds: Long,
  val simLabel: String? = null,
  val photoUri: String? = null,
)

data class PhoneAccountOption(
  val id: String,
  val label: String,
  val subAddress: String = "",
  val slotIndex: Int = 0,
  val isDefaultOutgoing: Boolean = false,
)

data class T9SearchResult(
  val contact: ContactItem,
  val matchedNumber: String,
  val matchScore: Int,
  val matchedNameRange: IntRange? = null,
  val matchedNumberRange: IntRange? = null,
)

data class PermissionStatus(
  val callPhone: Boolean = false,
  val readCallLog: Boolean = false,
  val writeCallLog: Boolean = false,
  val readContacts: Boolean = false,
  val writeContacts: Boolean = false,
  val getAccounts: Boolean = false,
  val readPhoneState: Boolean = false,
  val answerPhoneCalls: Boolean = false,
  val postNotifications: Boolean = false,
  val recordAudio: Boolean = false,
) {
  val allCoreGranted: Boolean
    get() = callPhone && readCallLog && readContacts && readPhoneState
}

data class DefaultDialerStatus(
  val isDefaultDialer: Boolean = false,
  val isRoleAvailable: Boolean = true,
  val hasCallPhonePermission: Boolean = false,
  val isInCallServiceConnected: Boolean = false,
  val currentDefaultPackage: String? = null,
)

data class ContactCallStat(
  val key: String,
  val displayName: String,
  val phoneNumber: String,
  val totalCalls: Int,
  val incomingCalls: Int,
  val outgoingCalls: Int,
  val missedCalls: Int,
  val totalDurationSeconds: Long,
  val averageDurationSeconds: Long,
)

data class DailyCallStat(
  val label: String,
  val totalCalls: Int,
  val incomingCalls: Int,
  val outgoingCalls: Int,
  val missedCalls: Int,
  val durationSeconds: Long,
)

data class CallStatisticsSummary(
  val totalCalls: Int = 0,
  val incomingCalls: Int = 0,
  val outgoingCalls: Int = 0,
  val missedCalls: Int = 0,
  val rejectedCalls: Int = 0,
  val answeredCalls: Int = 0,
  val totalDurationSeconds: Long = 0L,
  val incomingDurationSeconds: Long = 0L,
  val outgoingDurationSeconds: Long = 0L,
  val averageDurationSeconds: Long = 0L,
  val peakCallingDay: String = "—",
  val peakCallingDayCount: Int = 0,
  val highestIncomingCall: CallLogEntry? = null,
  val highestOutgoingCall: CallLogEntry? = null,
  val frequentContacts: List<ContactCallStat> = emptyList(),
  val longestCalls: List<CallLogEntry> = emptyList(),
  val dailyStats: List<DailyCallStat> = emptyList(),
  val weeklyStats: List<DailyCallStat> = emptyList(),
  val monthlyStats: List<DailyCallStat> = emptyList(),
  val callsTodayCount: Int = 0,
  val callsThisWeekCount: Int = 0,
  val callsThisMonthCount: Int = 0,
  val todayDurationSeconds: Long = 0L,
  val weekDurationSeconds: Long = 0L,
  val monthDurationSeconds: Long = 0L,
)

data class PrivateContactDecrypted(
  val contactId: String,
  val lookupKey: String,
  val displayName: String,
  val phoneNumber: String,
  val normalizedNumber: String,
  val photoUri: String? = null,
  val sourceAccountName: String? = null,
  val isVaultOnly: Boolean = false,
  val hideCallDetailsInApp: Boolean = true,
  val note: String = "",
  val addedAtMillis: Long = System.currentTimeMillis(),
)

data class BackupPreview(
  val formatLabel: String,
  val schemaVersion: Int,
  val appVersion: String,
  val createdAtMillis: Long,
  val favoritesCount: Int,
  val speedDialsCount: Int,
  val blockedNumbersCount: Int,
  val callNotesCount: Int,
  val groupsCount: Int,
  val groupMembersCount: Int,
  val remindersCount: Int,
  val ringtonesCount: Int,
  val privateContactsCount: Int,
  val hasPreferences: Boolean,
  val hasVcfContacts: Boolean,
  val duplicateItemsEstimate: Int,
  val rawJsonPayload: String,
  val rawVcfPayload: String? = null,
)

data class RestoreSelection(
  val includePreferences: Boolean = true,
  val includeFavorites: Boolean = true,
  val includeSpeedDials: Boolean = true,
  val includeBlockedNumbers: Boolean = true,
  val includeCallNotes: Boolean = true,
  val includeGroups: Boolean = true,
  val includeReminders: Boolean = true,
  val includeRingtones: Boolean = true,
  val includePrivateContacts: Boolean = true,
  val includeVcfContacts: Boolean = false,
  val overwriteExisting: Boolean = false,
)

data class SmartNumberMatch(
  val originalText: String,
  val displayFormatted: String,
  val e164Normalized: String,
  val regionCode: String,
  val isValid: Boolean,
  val isBangladeshNumber: Boolean,
  val numberTypeLabel: String,
  val matchedContact: ContactItem? = null,
)

data class GoogleDriveBackupFile(
  val id: String,
  val name: String,
  val modifiedTimeMillis: Long,
  val sizeBytes: Long,
)
