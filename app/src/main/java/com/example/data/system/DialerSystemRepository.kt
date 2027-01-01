package com.example.data.system

import android.Manifest
import android.accounts.Account
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.example.MainActivity
import java.io.ByteArrayOutputStream
import com.example.domain.model.CallLogEntry
import com.example.domain.model.CallType
import com.example.domain.model.ContactItem
import com.example.domain.model.DefaultDialerStatus
import com.example.domain.model.DuplicateContactGroup
import com.example.domain.model.GoogleAccountInfo
import com.example.domain.model.PermissionStatus
import com.example.domain.model.PhoneAccountOption
import com.example.domain.model.PhoneNumberEntry
import com.example.telecom.CallManager
import com.example.util.PhoneNumberUtilsEx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface CallPlacementResult {
  data object PlacedViaTelecom : CallPlacementResult

  data object OpenedDialFallback : CallPlacementResult

  data class Failed(val message: String) : CallPlacementResult
}

data class GoogleSyncResult(
  val requestedAccounts: Set<String> = emptySet(),
  val autoSyncEnabled: Boolean = true,
)

data class ContactWriteResult(
  val success: Boolean,
  val syncedGoogleAccounts: Set<String> = emptySet(),
  val autoSyncEnabled: Boolean = true,
)

class DialerSystemRepository(private val context: Context) {

  private val telecomManager: TelecomManager?
    get() = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager

  fun getPermissionStatus(): PermissionStatus {
    fun has(perm: String): Boolean =
      ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    val answerGranted =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        has(Manifest.permission.ANSWER_PHONE_CALLS)
      } else {
        true
      }

    val notifGranted =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        has(Manifest.permission.POST_NOTIFICATIONS)
      } else {
        true
      }

    return PermissionStatus(
      callPhone = has(Manifest.permission.CALL_PHONE),
      readCallLog = has(Manifest.permission.READ_CALL_LOG),
      writeCallLog = has(Manifest.permission.WRITE_CALL_LOG),
      readContacts = has(Manifest.permission.READ_CONTACTS),
      writeContacts = has(Manifest.permission.WRITE_CONTACTS),
      getAccounts = has(Manifest.permission.GET_ACCOUNTS),
      readPhoneState = has(Manifest.permission.READ_PHONE_STATE),
      answerPhoneCalls = answerGranted,
      postNotifications = notifGranted,
      recordAudio = has(Manifest.permission.RECORD_AUDIO),
    )
  }

  fun isDefaultDialer(): Boolean {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roleManager = context.getSystemService(RoleManager::class.java)
        roleManager?.isRoleHeld(RoleManager.ROLE_DIALER) == true &&
          (telecomManager?.defaultDialerPackage == null ||
            telecomManager?.defaultDialerPackage == context.packageName)
      } else {
        telecomManager?.defaultDialerPackage == context.packageName
      }
    } catch (_: Throwable) {
      false
    }
  }

  fun getDefaultDialerStatus(): DefaultDialerStatus {
    val perms = getPermissionStatus()
    val roleAvailable =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching {
            context.getSystemService(RoleManager::class.java)
              ?.isRoleAvailable(RoleManager.ROLE_DIALER) == true
          }
          .getOrDefault(false)
      } else {
        true
      }
    val currentPkg = runCatching { telecomManager?.defaultDialerPackage }.getOrNull()
    return DefaultDialerStatus(
      isDefaultDialer = isDefaultDialer(),
      isRoleAvailable = roleAvailable,
      hasCallPhonePermission = perms.callPhone,
      isInCallServiceConnected = CallManager.isServiceBound.value,
      currentDefaultPackage = currentPkg,
    )
  }

  fun createDefaultDialerIntent(): Intent? {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
          roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER)
        } else {
          null
        }
      } else {
        Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).apply {
          putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
        }
      }
    } catch (_: Throwable) {
      null
    }
  }

  @SuppressLint("MissingPermission")
  suspend fun loadContacts(): List<ContactItem> =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().readContacts) return@withContext emptyList()

      // 1. Query RawContacts to build exact aggregate contact -> account ownership mapping
      val googleAccountsByContactId = mutableMapOf<String, MutableSet<String>>()
      val allAccountsByContactId = mutableMapOf<String, MutableSet<String>>()
      try {
        context.contentResolver
          .query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(
              ContactsContract.RawContacts.CONTACT_ID,
              ContactsContract.RawContacts.ACCOUNT_TYPE,
              ContactsContract.RawContacts.ACCOUNT_NAME,
            ),
            "${ContactsContract.RawContacts.DELETED} = 0",
            null,
            null,
          )
          ?.use { rawCursor ->
            val cidIdx = rawCursor.getColumnIndex(ContactsContract.RawContacts.CONTACT_ID)
            val typeIdx = rawCursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
            val nameIdx = rawCursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
            while (rawCursor.moveToNext()) {
              val cid = if (cidIdx >= 0) rawCursor.getString(cidIdx)?.trim().orEmpty() else ""
              val acctType = if (typeIdx >= 0) rawCursor.getString(typeIdx)?.trim().orEmpty() else ""
              val acctName = if (nameIdx >= 0) rawCursor.getString(nameIdx)?.trim().orEmpty() else ""
              if (cid.isNotEmpty() && acctName.isNotEmpty()) {
                allAccountsByContactId.getOrPut(cid) { mutableSetOf() }.add(acctName)
                val isGoogleOrMail =
                  GoogleAccountInfo.isGoogleOrMailAccountType(acctType) ||
                    (GoogleAccountInfo.isEmailLikeAccountName(acctName) &&
                      !acctType.contains("whatsapp", ignoreCase = true) &&
                      !acctType.contains("telegram", ignoreCase = true))
                if (isGoogleOrMail) {
                  googleAccountsByContactId.getOrPut(cid) { mutableSetOf() }.add(acctName)
                }
              }
            }
          }
      } catch (_: Throwable) {
        // Proceed gracefully even if RawContacts query fails
      }

      // 2. Query phone numbers & aggregate contact details
      val contactMap = linkedMapOf<String, MutableContactBuilder>()
      val projection =
        arrayOf(
          ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
          ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
          ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
          ContactsContract.CommonDataKinds.Phone.NUMBER,
          ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
          ContactsContract.CommonDataKinds.Phone.TYPE,
          ContactsContract.CommonDataKinds.Phone.LABEL,
          ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
          ContactsContract.CommonDataKinds.Phone.STARRED,
          ContactsContract.CommonDataKinds.Phone.CUSTOM_RINGTONE,
        )

      var phoneQuerySucceeded = false
      try {
        context.contentResolver
          .query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC",
          )
          ?.use { cursor ->
            phoneQuerySucceeded = true
            val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val lookupIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
            val nameIdx =
              cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
            val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val normNumIdx =
              cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
            val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
            val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
            val photoIdx =
              cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
            val starredIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
            val ringtoneIdx =
              cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CUSTOM_RINGTONE)

            while (cursor.moveToNext()) {
              val contactId = (if (idIdx >= 0) cursor.getString(idIdx) else null) ?: continue
              val lookupKey =
                (if (lookupIdx >= 0) cursor.getString(lookupIdx) else null) ?: contactId
              val displayName =
                (if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } else null)
                  ?: "Unknown"
              val rawNumber =
                (if (numIdx >= 0) cursor.getString(numIdx)?.trim() else null)
                  .takeIf { !it.isNullOrBlank() }
                  ?: (if (normNumIdx >= 0) cursor.getString(normNumIdx)?.trim() else null).orEmpty()
              if (rawNumber.isEmpty()) continue
              val normalized = PhoneNumberUtilsEx.normalize(rawNumber)
              val phoneType =
                if (typeIdx >= 0) cursor.getInt(typeIdx)
                else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
              val customLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
              val label =
                ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                    context.resources,
                    phoneType,
                    customLabel,
                  )
                  .toString()
              val photoUri = if (photoIdx >= 0) cursor.getString(photoIdx) else null
              val starred = starredIdx >= 0 && cursor.getInt(starredIdx) == 1
              val customRingtoneUri =
                if (ringtoneIdx >= 0) cursor.getString(ringtoneIdx)?.takeIf { it.isNotBlank() }
                else null

              val builder =
                contactMap.getOrPut(contactId) {
                  MutableContactBuilder(
                    id = contactId,
                    lookupKey = lookupKey,
                    displayName = displayName,
                    photoUri = photoUri,
                    isStarred = starred,
                    customRingtoneUri = customRingtoneUri,
                  )
                }
              if (builder.numbers.none { it.normalizedNumber == normalized }) {
                builder.numbers.add(
                  PhoneNumberEntry(
                    number = rawNumber,
                    normalizedNumber = normalized,
                    label = label,
                  )
                )
              }
            }
          }
      } catch (_: SecurityException) {
        return@withContext emptyList()
      } catch (_: Throwable) {
        // Proceed to Data.CONTENT_URI recovery scan below.
      }

      // 3. Recovery scan via Data.CONTENT_URI for synced/mail/WhatsApp contacts missing from Phone.CONTENT_URI
      try {
        val whatsAppFallbacks = mutableMapOf<String, MutableList<PhoneNumberEntry>>()
        val existingIdsAtStart = contactMap.keys.toSet()
        context.contentResolver
          .query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(
              ContactsContract.Data.CONTACT_ID,
              ContactsContract.Data.LOOKUP_KEY,
              ContactsContract.Data.DISPLAY_NAME_PRIMARY,
              ContactsContract.Data.MIMETYPE,
              ContactsContract.Data.DATA1,
              ContactsContract.Data.DATA2,
              ContactsContract.Data.DATA3,
              ContactsContract.Data.DATA4,
              ContactsContract.Data.PHOTO_THUMBNAIL_URI,
            ),
            "${ContactsContract.Data.MIMETYPE} IN (?,?,?)",
            arrayOf(
              ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
              GoogleAccountInfo.WHATSAPP_PROFILE_MIME,
              GoogleAccountInfo.WHATSAPP_VOIP_CALL_MIME,
            ),
            null,
          )
          ?.use { cursor ->
            phoneQuerySucceeded = true
            val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
            val lookupIdx = cursor.getColumnIndex(ContactsContract.Data.LOOKUP_KEY)
            val nameIdx = cursor.getColumnIndex(ContactsContract.Data.DISPLAY_NAME_PRIMARY)
            val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
            val d1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
            val d2Idx = cursor.getColumnIndex(ContactsContract.Data.DATA2)
            val d3Idx = cursor.getColumnIndex(ContactsContract.Data.DATA3)
            val d4Idx = cursor.getColumnIndex(ContactsContract.Data.DATA4)
            val photoIdx = cursor.getColumnIndex(ContactsContract.Data.PHOTO_THUMBNAIL_URI)

            while (cursor.moveToNext()) {
              val contactId = (if (idIdx >= 0) cursor.getString(idIdx) else null) ?: continue
              if (contactId in existingIdsAtStart) continue
              val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
              val d1 = if (d1Idx >= 0) cursor.getString(d1Idx)?.trim().orEmpty() else ""
              val d4 = if (d4Idx >= 0) cursor.getString(d4Idx)?.trim().orEmpty() else ""
              val lookupKey =
                (if (lookupIdx >= 0) cursor.getString(lookupIdx) else null) ?: contactId
              val displayName =
                (if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } else null)
                  ?: "Unknown"
              val photoUri = if (photoIdx >= 0) cursor.getString(photoIdx) else null

              when (mime) {
                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                  val rawNumber = d1.ifBlank { d4 }
                  if (rawNumber.isEmpty()) continue
                  val norm = PhoneNumberUtilsEx.normalize(rawNumber)
                  val phoneType =
                    if (d2Idx >= 0) cursor.getInt(d2Idx)
                    else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                  val customLabel = if (d3Idx >= 0) cursor.getString(d3Idx) else null
                  val label =
                    ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                        context.resources,
                        phoneType,
                        customLabel,
                      )
                      .toString()
                  val builder =
                    contactMap.getOrPut(contactId) {
                      MutableContactBuilder(
                        id = contactId,
                        lookupKey = lookupKey,
                        displayName = displayName,
                        photoUri = photoUri,
                        isStarred = false,
                        customRingtoneUri = null,
                      )
                    }
                  if (builder.numbers.none { it.normalizedNumber == norm }) {
                    builder.numbers.add(PhoneNumberEntry(rawNumber, norm, label))
                  }
                }
                GoogleAccountInfo.WHATSAPP_PROFILE_MIME,
                GoogleAccountInfo.WHATSAPP_VOIP_CALL_MIME -> {
                  val extracted = GoogleAccountInfo.extractPhoneFromWhatsAppJid(d1) ?: continue
                  val norm = PhoneNumberUtilsEx.normalize(extracted)
                  val list = whatsAppFallbacks.getOrPut(contactId) { mutableListOf() }
                  if (list.none { it.normalizedNumber == norm }) {
                    list.add(PhoneNumberEntry(extracted, norm, "Mobile"))
                  }
                  contactMap.putIfAbsent(
                    contactId,
                    MutableContactBuilder(
                      id = contactId,
                      lookupKey = lookupKey,
                      displayName = displayName,
                      photoUri = photoUri,
                      isStarred = false,
                      customRingtoneUri = null,
                    ),
                  )
                }
              }
            }
          }
        for ((cid, fallbackNumbers) in whatsAppFallbacks) {
          val builder = contactMap[cid] ?: continue
          if (builder.numbers.isEmpty()) {
            builder.numbers.addAll(fallbackNumbers)
          }
        }
      } catch (_: Throwable) {
        if (!phoneQuerySucceeded) return@withContext emptyList()
      }

      if (!phoneQuerySucceeded) return@withContext emptyList()

      contactMap.values.mapNotNull { builder ->
        val primary = builder.numbers.firstOrNull()?.number ?: return@mapNotNull null
        ContactItem(
          id = builder.id,
          lookupKey = builder.lookupKey,
          displayName = builder.displayName,
          primaryNumber = primary,
          allNumbers = builder.numbers,
          photoUri = builder.photoUri,
          isStarred = builder.isStarred,
          googleAccountNames = googleAccountsByContactId[builder.id]?.toSet() ?: emptySet(),
          allAccountNames = allAccountsByContactId[builder.id]?.toSet() ?: emptySet(),
          customRingtoneUri = builder.customRingtoneUri,
        )
      }
    }

  @SuppressLint("MissingPermission")
  suspend fun doesContactExist(contactId: String): Boolean =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().readContacts || contactId.isBlank()) return@withContext false
      try {
        context.contentResolver
          .query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID),
            "${ContactsContract.Contacts._ID} = ?",
            arrayOf(contactId),
            null,
          )
          ?.use { it.moveToFirst() } == true
      } catch (_: Throwable) {
        false
      }
    }

  @SuppressLint("MissingPermission")
  suspend fun lookupContactByNumber(rawNumber: String): ContactItem? =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().readContacts || rawNumber.isBlank()) return@withContext null
      try {
        val lookupUri =
          Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(rawNumber.trim()),
          )
        context.contentResolver
          .query(
            lookupUri,
            arrayOf(
              ContactsContract.PhoneLookup._ID,
              ContactsContract.PhoneLookup.LOOKUP_KEY,
              ContactsContract.PhoneLookup.DISPLAY_NAME,
              ContactsContract.PhoneLookup.NUMBER,
              ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI,
              ContactsContract.PhoneLookup.STARRED,
              ContactsContract.PhoneLookup.CUSTOM_RINGTONE,
            ),
            null,
            null,
            null,
          )
          ?.use { cursor ->
            if (cursor.moveToFirst()) {
              val idIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup._ID)
              val keyIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.LOOKUP_KEY)
              val nameIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
              val numIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.NUMBER)
              val photoIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI)
              val starIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.STARRED)
              val ringIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.CUSTOM_RINGTONE)

              val id = if (idIdx >= 0) cursor.getString(idIdx) else null
              val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } else null
              val num = if (numIdx >= 0) cursor.getString(numIdx)?.takeIf { it.isNotBlank() } else rawNumber
              if (!id.isNullOrBlank()) {
                return@withContext ContactItem(
                  id = id,
                  lookupKey = (if (keyIdx >= 0) cursor.getString(keyIdx) else null) ?: id,
                  displayName = name ?: rawNumber,
                  primaryNumber = num ?: rawNumber,
                  allNumbers =
                    listOf(
                      PhoneNumberEntry(
                        number = num ?: rawNumber,
                        normalizedNumber = PhoneNumberUtilsEx.normalize(num ?: rawNumber),
                        label = "Mobile",
                      )
                    ),
                  photoUri = if (photoIdx >= 0) cursor.getString(photoIdx) else null,
                  isStarred = starIdx >= 0 && cursor.getInt(starIdx) == 1,
                  customRingtoneUri = if (ringIdx >= 0) cursor.getString(ringIdx) else null,
                )
              }
            }
          }
      } catch (_: Throwable) {
        // Fallback below if PhoneLookup is unavailable
      }
      null
    }

  @SuppressLint("MissingPermission")
  suspend fun loadCallLog(
    contactsByNormalized: Map<String, ContactItem> = emptyMap(),
  ): List<CallLogEntry> =
    queryCallLogInternal(
      contactsByNormalized = contactsByNormalized,
      selection = null,
      selectionArgs = null,
      maxEntries = 300,
    )

  @SuppressLint("MissingPermission")
  suspend fun loadCallLogInRange(
    startMillis: Long,
    endMillis: Long,
    contactsByNormalized: Map<String, ContactItem> = emptyMap(),
  ): List<CallLogEntry> =
    queryCallLogInternal(
      contactsByNormalized = contactsByNormalized,
      selection = "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} <= ?",
      selectionArgs = arrayOf(startMillis.toString(), endMillis.toString()),
      maxEntries = 2500,
    )

  @SuppressLint("MissingPermission")
  private suspend fun queryCallLogInternal(
    contactsByNormalized: Map<String, ContactItem>,
    selection: String?,
    selectionArgs: Array<String>?,
    maxEntries: Int,
  ): List<CallLogEntry> =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().readCallLog) return@withContext emptyList()

      val entries = mutableListOf<CallLogEntry>()
      val canLookupContacts = getPermissionStatus().readContacts
      val lookupCache = HashMap<String, ContactItem?>(64)
      val projection =
        arrayOf(
          CallLog.Calls._ID,
          CallLog.Calls.NUMBER,
          CallLog.Calls.CACHED_NAME,
          CallLog.Calls.TYPE,
          CallLog.Calls.DATE,
          CallLog.Calls.DURATION,
          CallLog.Calls.PHONE_ACCOUNT_ID,
        )

      try {
        context.contentResolver
          .query(
            CallLog.Calls.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${CallLog.Calls.DATE} DESC",
          )
          ?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
            val numIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val nameIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
            val typeIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
            val dateIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
            val durIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            val acctIdx = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)

            while (cursor.moveToNext() && entries.size < maxEntries) {
              val id = cursor.getLong(idIdx)
              val rawNumber = cursor.getString(numIdx)?.trim().orEmpty()
              val normalized = PhoneNumberUtilsEx.normalize(rawNumber)
              var matchedContact =
                contactsByNormalized[normalized]
                  ?: if (contactsByNormalized.isNotEmpty()) {
                    contactsByNormalized.entries
                      .firstOrNull { (key, _) ->
                        key.length >= 7 && normalized.endsWith(key.takeLast(7))
                      }
                      ?.value
                  } else {
                    null
                  }

              if (matchedContact == null && canLookupContacts && rawNumber.isNotBlank()) {
                matchedContact =
                  if (lookupCache.containsKey(normalized)) {
                    lookupCache[normalized]
                  } else {
                    val found = lookupContactByNumber(rawNumber)
                    lookupCache[normalized] = found
                    found
                  }
              }

              val cachedName =
                matchedContact?.displayName ?: cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }

              val callType =
                when (cursor.getInt(typeIdx)) {
                  CallLog.Calls.INCOMING_TYPE -> CallType.INCOMING
                  CallLog.Calls.OUTGOING_TYPE -> CallType.OUTGOING
                  CallLog.Calls.MISSED_TYPE -> CallType.MISSED
                  CallLog.Calls.REJECTED_TYPE -> CallType.REJECTED
                  CallLog.Calls.BLOCKED_TYPE -> CallType.BLOCKED
                  CallLog.Calls.VOICEMAIL_TYPE -> CallType.VOICEMAIL
                  else -> CallType.UNKNOWN
                }

              val formatted =
                if (rawNumber.isBlank()) "Private Number"
                else PhoneNumberUtilsEx.formatDisplayNumber(rawNumber)

              val accountId = if (acctIdx >= 0) cursor.getString(acctIdx) else null

              entries.add(
                CallLogEntry(
                  id = id,
                  number = rawNumber,
                  normalizedNumber = normalized,
                  formattedNumber = formatted,
                  cachedName = cachedName,
                  type = callType,
                  timestampMillis = cursor.getLong(dateIdx),
                  durationSeconds = cursor.getLong(durIdx),
                  simLabel = accountId?.takeIf { it.isNotBlank() && it.length <= 12 },
                  photoUri = matchedContact?.photoUri,
                )
              )
            }
          }
      } catch (_: SecurityException) {
        return@withContext emptyList()
      } catch (_: Throwable) {
        return@withContext emptyList()
      }

      entries
    }

  suspend fun deleteCallLogEntry(entryId: Long): Boolean =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().writeCallLog) return@withContext false
      try {
        val deleted =
          context.contentResolver.delete(
            CallLog.Calls.CONTENT_URI,
            "${CallLog.Calls._ID} = ?",
            arrayOf(entryId.toString()),
          )
        deleted > 0
      } catch (_: Throwable) {
        false
      }
    }

  suspend fun clearAllCallLog(): Boolean =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().writeCallLog) return@withContext false
      try {
        context.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
        true
      } catch (_: Throwable) {
        false
      }
    }

  @SuppressLint("MissingPermission")
  fun getAvailablePhoneAccounts(): List<PhoneAccountOption> {
    if (!getPermissionStatus().readPhoneState) return emptyList()
    return try {
      val tm = telecomManager ?: return emptyList()
      val defaultHandle =
        runCatching { tm.getDefaultOutgoingPhoneAccount(PhoneAccount.SCHEME_TEL) }.getOrNull()
      val handles: List<PhoneAccountHandle> = tm.callCapablePhoneAccounts
      handles.mapIndexed { index, handle ->
        val acct = tm.getPhoneAccount(handle)
        val label = acct?.label?.toString()?.takeIf { it.isNotBlank() } ?: "SIM ${index + 1}"
        val address = acct?.address?.schemeSpecificPart.orEmpty()
        PhoneAccountOption(
          id = handle.id,
          label = label,
          subAddress = address,
          slotIndex = index + 1,
          isDefaultOutgoing = defaultHandle?.id == handle.id,
        )
      }
    } catch (_: Throwable) {
      emptyList()
    }
  }

  /**
   * Places an outgoing call using Android TelecomManager.placeCall(...) for default dialers.
   * Never crashes when permissions or default role are missing, and never launches an external
   * dialer silently when A-Dailer holds ROLE_DIALER and CALL_PHONE.
   */
  @SuppressLint("MissingPermission")
  fun placeCall(rawNumber: String, preferredAccountId: String = ""): CallPlacementResult {
    val cleanNumber = rawNumber.trim()
    if (cleanNumber.isEmpty()) return CallPlacementResult.Failed("Enter a phone number to call.")
    val uri = Uri.fromParts("tel", cleanNumber, null)

    if (!getPermissionStatus().callPhone) {
      return if (openSystemDialer(cleanNumber)) {
        CallPlacementResult.OpenedDialFallback
      } else {
        CallPlacementResult.Failed("Grant Phone permission to place calls directly.")
      }
    }

    val tm = telecomManager
    if (tm != null) {
      try {
        val extras = Bundle()
        if (preferredAccountId.isNotBlank() && getPermissionStatus().readPhoneState) {
          val handle =
            runCatching { tm.callCapablePhoneAccounts.firstOrNull { it.id == preferredAccountId } }
              .getOrNull()
          if (handle != null) {
            extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
          }
        }
        tm.placeCall(uri, extras)
        return CallPlacementResult.PlacedViaTelecom
      } catch (se: SecurityException) {
        return CallPlacementResult.Failed(
          se.message ?: "Phone permission or Default Dialer role required."
        )
      } catch (_: Throwable) {
        // Only fall back to ACTION_DIAL if TelecomManager cannot initiate on this hardware
      }
    }

    return if (openSystemDialer(cleanNumber)) {
      CallPlacementResult.OpenedDialFallback
    } else {
      CallPlacementResult.Failed("Calling is unavailable on this device.")
    }
  }

  fun callVoicemail(): CallPlacementResult = placeCall("voicemail:")

  private fun openSystemDialer(number: String): Boolean {
    return try {
      val dialIntent =
        Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(dialIntent)
      true
    } catch (_: Throwable) {
      false
    }
  }

  fun openSmsIntent(number: String): Boolean {
    val clean = number.trim()
    if (clean.isEmpty()) return false
    return try {
      val intent =
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(clean)}")).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
      true
    } catch (_: Throwable) {
      false
    }
  }

  fun shareContact(name: String, number: String) {
    try {
      val shareText = if (name.isNotBlank()) "$name\n$number" else number
      val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_TEXT, shareText)
        }
      val chooser =
        Intent.createChooser(sendIntent, "Share contact").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(chooser)
    } catch (_: Throwable) {}
  }

  /**
   * Requests Android's Google Contacts SyncAdapter to immediately push dirty RawContact changes
   * to Google Cloud so edits/creations/deletions sync across devices.
   */
  fun requestGoogleContactsSync(accountNames: Collection<String>): GoogleSyncResult {
    val cleanAccounts = accountNames.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    if (cleanAccounts.isEmpty()) return GoogleSyncResult()

    val requested = linkedSetOf<String>()
    var autoSyncOk =
      runCatching { ContentResolver.getMasterSyncAutomatically() }.getOrDefault(true)

    for (acctName in cleanAccounts) {
      val account = Account(acctName, GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE)
      val acctSyncOn =
        runCatching { ContentResolver.getSyncAutomatically(account, ContactsContract.AUTHORITY) }
          .getOrDefault(true)
      if (!acctSyncOn) {
        autoSyncOk = false
      }
      runCatching {
        val extras =
          Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
          }
        ContentResolver.requestSync(account, ContactsContract.AUTHORITY, extras)
        requested.add(acctName)
      }
    }
    return GoogleSyncResult(requestedAccounts = requested, autoSyncEnabled = autoSyncOk)
  }

  private fun splitFirstAndLastName(fullName: String): Pair<String, String> {
    val trimmed = fullName.trim()
    val spaceIdx = trimmed.lastIndexOf(' ')
    return if (spaceIdx > 0) {
      trimmed.substring(0, spaceIdx).trim() to trimmed.substring(spaceIdx + 1).trim()
    } else {
      trimmed to ""
    }
  }

  private data class RawContactInfo(
    val rawContactId: Long,
    val accountType: String?,
    val accountName: String?,
  )

  private fun queryRawContactsForContact(contactId: String): List<RawContactInfo> {
    val result = mutableListOf<RawContactInfo>()
    try {
      context.contentResolver
        .query(
          ContactsContract.RawContacts.CONTENT_URI,
          arrayOf(
            ContactsContract.RawContacts._ID,
            ContactsContract.RawContacts.ACCOUNT_TYPE,
            ContactsContract.RawContacts.ACCOUNT_NAME,
          ),
          "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
          arrayOf(contactId),
          "${ContactsContract.RawContacts._ID} ASC",
        )
        ?.use { cursor ->
          val idIdx = cursor.getColumnIndex(ContactsContract.RawContacts._ID)
          val typeIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
          val nameIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
          while (cursor.moveToNext()) {
            val rawId = if (idIdx >= 0) cursor.getLong(idIdx) else continue
            val type = if (typeIdx >= 0) cursor.getString(typeIdx) else null
            val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
            result.add(RawContactInfo(rawId, type, name))
          }
        }
    } catch (_: Throwable) {}
    return result
  }

  suspend fun createContact(
    displayName: String,
    phoneNumber: String,
    googleAccountName: String?,
    email: String? = null,
    company: String? = null,
  ): Boolean =
    createContactWithSync(displayName, phoneNumber, googleAccountName, email, company).success

  suspend fun createContactWithSync(
    displayName: String,
    phoneNumber: String,
    googleAccountName: String?,
    email: String? = null,
    company: String? = null,
  ): ContactWriteResult =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().writeContacts) return@withContext ContactWriteResult(false)
      val cleanName = displayName.trim()
      val (givenName, familyName) = splitFirstAndLastName(cleanName)
      val ops = ArrayList<ContentProviderOperation>()
      val rawInsert = ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
      if (!googleAccountName.isNullOrBlank()) {
        rawInsert
          .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE)
          .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, googleAccountName.trim())
      } else {
        rawInsert
          .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
          .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
      }
      ops.add(rawInsert.build())

      val nameOp =
        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
          .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
          .withValue(
            ContactsContract.Data.MIMETYPE,
            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
          )
          .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
          .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, givenName)
      if (familyName.isNotEmpty()) {
        nameOp.withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, familyName)
      }
      ops.add(nameOp.build())

      ops.add(
        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
          .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
          .withValue(
            ContactsContract.Data.MIMETYPE,
            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
          )
          .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phoneNumber.trim())
          .withValue(
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
          )
          .build()
      )

      if (!email.isNullOrBlank()) {
        ops.add(
          ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(
              ContactsContract.Data.MIMETYPE,
              ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
            )
            .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.trim())
            .withValue(
              ContactsContract.CommonDataKinds.Email.TYPE,
              ContactsContract.CommonDataKinds.Email.TYPE_WORK,
            )
            .build()
        )
      }

      if (!company.isNullOrBlank()) {
        ops.add(
          ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(
              ContactsContract.Data.MIMETYPE,
              ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
            )
            .withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, company.trim())
            .withValue(
              ContactsContract.CommonDataKinds.Organization.TYPE,
              ContactsContract.CommonDataKinds.Organization.TYPE_WORK,
            )
            .build()
        )
      }

      try {
        context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        val syncResult =
          if (!googleAccountName.isNullOrBlank()) {
            requestGoogleContactsSync(listOf(googleAccountName))
          } else {
            GoogleSyncResult()
          }
        ContactWriteResult(
          success = true,
          syncedGoogleAccounts = syncResult.requestedAccounts,
          autoSyncEnabled = syncResult.autoSyncEnabled,
        )
      } catch (_: Throwable) {
        ContactWriteResult(false)
      }
    }

  suspend fun updateContact(
    contact: ContactItem,
    newName: String,
    newNumber: String,
    newEmail: String? = contact.email,
    newCompany: String? = contact.company,
  ): Boolean =
    updateContactWithSync(contact, newName, newNumber, newEmail, newCompany).success

  /**
   * Edits the underlying Google RawContact(s) directly (updating or inserting Data rows without
   * CALLER_IS_SYNCADAPTER so Android flags DIRTY=1) and requests immediate Google Contacts sync.
   */
  suspend fun updateContactWithSync(
    contact: ContactItem,
    newName: String,
    newNumber: String,
    newEmail: String? = contact.email,
    newCompany: String? = contact.company,
  ): ContactWriteResult =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().writeContacts) return@withContext ContactWriteResult(false)
      val cleanName = newName.trim()
      val cleanNumber = newNumber.trim()
      val cleanEmail = newEmail?.trim().orEmpty()
      val cleanCompany = newCompany?.trim().orEmpty()
      val (givenName, familyName) = splitFirstAndLastName(cleanName)

      val rawContacts = queryRawContactsForContact(contact.id)
      val googleRaws =
        rawContacts.filter { it.accountType == GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE }
      val targetRaws =
        if (googleRaws.isNotEmpty()) googleRaws
        else if (rawContacts.isNotEmpty()) listOf(rawContacts.first())
        else emptyList()

      try {
        val ops = ArrayList<ContentProviderOperation>()
        if (targetRaws.isEmpty()) {
          // Fallback if RawContacts rows couldn't be enumerated
          ops.add(
            ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
              .withSelection(
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(
                  contact.id,
                  ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                ),
              )
              .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
              .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, givenName)
              .withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, familyName)
              .build()
          )
          ops.add(
            ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
              .withSelection(
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.Phone.NUMBER} = ?",
                arrayOf(
                  contact.id,
                  ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                  contact.primaryNumber,
                ),
              )
              .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanNumber)
              .build()
          )
        } else {
          val oldNormalizedPrimary = PhoneNumberUtilsEx.normalize(contact.primaryNumber)
          for (raw in targetRaws) {
            val rawIdStr = raw.rawContactId.toString()

            var nameRowId: Long? = null
            var matchingPhoneRowId: Long? = null
            var firstPhoneRowId: Long? = null
            var emailRowId: Long? = null
            var orgRowId: Long? = null

            context.contentResolver
              .query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                  ContactsContract.Data._ID,
                  ContactsContract.Data.MIMETYPE,
                  ContactsContract.Data.DATA1,
                ),
                "${ContactsContract.Data.RAW_CONTACT_ID} = ?",
                arrayOf(rawIdStr),
                null,
              )
              ?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Data._ID)
                val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
                val d1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
                while (cursor.moveToNext()) {
                  val rowId = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                  val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                  val data1 = if (d1Idx >= 0) cursor.getString(d1Idx).orEmpty() else ""
                  when (mime) {
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE ->
                      if (nameRowId == null) nameRowId = rowId
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                      if (firstPhoneRowId == null) firstPhoneRowId = rowId
                      if (
                        matchingPhoneRowId == null &&
                          (data1 == contact.primaryNumber ||
                            (oldNormalizedPrimary.isNotEmpty() &&
                              PhoneNumberUtilsEx.normalize(data1) == oldNormalizedPrimary))
                      ) {
                        matchingPhoneRowId = rowId
                      }
                    }
                    ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE ->
                      if (emailRowId == null) emailRowId = rowId
                    ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE ->
                      if (orgRowId == null) orgRowId = rowId
                  }
                }
              }

            // 1. Update or insert StructuredName on this Google RawContact
            if (nameRowId != null) {
              ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                  .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(nameRowId.toString()))
                  .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                  .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, givenName)
                  .withValue(
                    ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME,
                    familyName,
                  )
                  .build()
              )
            } else {
              ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                  .withValue(ContactsContract.Data.RAW_CONTACT_ID, raw.rawContactId)
                  .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                  )
                  .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                  .withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, givenName)
                  .withValue(
                    ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME,
                    familyName,
                  )
                  .build()
              )
            }

            // 2. Update or insert primary Phone number on this Google RawContact
            val targetPhoneId = matchingPhoneRowId ?: firstPhoneRowId
            if (targetPhoneId != null) {
              ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                  .withSelection(
                    "${ContactsContract.Data._ID} = ?",
                    arrayOf(targetPhoneId.toString()),
                  )
                  .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanNumber)
                  .build()
              )
            } else {
              ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                  .withValue(ContactsContract.Data.RAW_CONTACT_ID, raw.rawContactId)
                  .withValue(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                  )
                  .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanNumber)
                  .withValue(
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                  )
                  .build()
              )
            }

            // 3. Update/insert Email if changed or newly provided
            if (newEmail != null && cleanEmail != (contact.email ?: "")) {
              if (emailRowId != null && cleanEmail.isEmpty()) {
                ops.add(
                  ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                      "${ContactsContract.Data._ID} = ?",
                      arrayOf(emailRowId.toString()),
                    )
                    .build()
                )
              } else if (emailRowId != null && cleanEmail.isNotEmpty()) {
                ops.add(
                  ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                      "${ContactsContract.Data._ID} = ?",
                      arrayOf(emailRowId.toString()),
                    )
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, cleanEmail)
                    .build()
                )
              } else if (cleanEmail.isNotEmpty()) {
                ops.add(
                  ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, raw.rawContactId)
                    .withValue(
                      ContactsContract.Data.MIMETYPE,
                      ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, cleanEmail)
                    .withValue(
                      ContactsContract.CommonDataKinds.Email.TYPE,
                      ContactsContract.CommonDataKinds.Email.TYPE_WORK,
                    )
                    .build()
                )
              }
            }

            // 4. Update/insert Company if changed or newly provided
            if (newCompany != null && cleanCompany != (contact.company ?: "")) {
              if (orgRowId != null && cleanCompany.isEmpty()) {
                ops.add(
                  ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                    .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(orgRowId.toString()))
                    .build()
                )
              } else if (orgRowId != null && cleanCompany.isNotEmpty()) {
                ops.add(
                  ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(orgRowId.toString()))
                    .withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, cleanCompany)
                    .build()
                )
              } else if (cleanCompany.isNotEmpty()) {
                ops.add(
                  ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, raw.rawContactId)
                    .withValue(
                      ContactsContract.Data.MIMETYPE,
                      ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.Organization.COMPANY, cleanCompany)
                    .withValue(
                      ContactsContract.CommonDataKinds.Organization.TYPE,
                      ContactsContract.CommonDataKinds.Organization.TYPE_WORK,
                    )
                    .build()
                )
              }
            }
          }
        }

        context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        val affectedGoogleAccounts =
          (googleRaws.mapNotNull { it.accountName } + contact.googleAccountNames)
            .filter { it.isNotBlank() }
            .toSet()
        val syncRes = requestGoogleContactsSync(affectedGoogleAccounts)
        ContactWriteResult(
          success = true,
          syncedGoogleAccounts = syncRes.requestedAccounts,
          autoSyncEnabled = syncRes.autoSyncEnabled,
        )
      } catch (_: Throwable) {
        ContactWriteResult(false)
      }
    }

  suspend fun deleteContact(contact: ContactItem): Boolean =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().writeContacts) return@withContext false
      val contactIdLong = contact.id.toLongOrNull() ?: return@withContext false
      try {
        val lookupUri =
          ContactsContract.Contacts.getLookupUri(contactIdLong, contact.lookupKey)
        var deleted =
          if (lookupUri != null) {
            context.contentResolver.delete(lookupUri, null, null) > 0
          } else {
            false
          }
        if (!deleted) {
          deleted =
            context.contentResolver.delete(
              ContactsContract.RawContacts.CONTENT_URI,
              "${ContactsContract.RawContacts.CONTACT_ID} = ?",
              arrayOf(contact.id),
            ) > 0
        }
        if (deleted && contact.googleAccountNames.isNotEmpty()) {
          requestGoogleContactsSync(contact.googleAccountNames)
        }
        deleted
      } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
      } catch (_: Throwable) {
        false
      }
    }

  suspend fun setContactCustomRingtone(contact: ContactItem, ringtoneUri: String?): Boolean =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().writeContacts) return@withContext false
      val contactIdLong = contact.id.toLongOrNull() ?: return@withContext false
      val lookupUri =
        ContactsContract.Contacts.getLookupUri(contactIdLong, contact.lookupKey)
          ?: return@withContext false
      return@withContext try {
        val values =
          ContentValues().apply {
            if (ringtoneUri.isNullOrBlank()) {
              putNull(ContactsContract.Contacts.CUSTOM_RINGTONE)
            } else {
              put(ContactsContract.Contacts.CUSTOM_RINGTONE, ringtoneUri)
            }
          }
        context.contentResolver.update(lookupUri, values, null, null)
        // Verify write directly from Contacts Provider (never fake success)
        var verified: String? = null
        context.contentResolver
          .query(
            lookupUri,
            arrayOf(ContactsContract.Contacts.CUSTOM_RINGTONE),
            null,
            null,
            null,
          )
          ?.use { cursor ->
            if (cursor.moveToFirst()) {
              verified = cursor.getString(0)
            }
          }
        if (ringtoneUri.isNullOrBlank()) verified.isNullOrBlank()
        else verified == ringtoneUri
      } catch (_: Throwable) {
        false
      }
    }

  suspend fun updateContactPhoto(contact: ContactItem, imageUri: Uri): Boolean =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().writeContacts) return@withContext false
      val rawInfo = findPreferredRawContact(contact.id) ?: return@withContext false
      val rawContactId = rawInfo.rawContactId
      return@withContext try {
        val decoded =
          context.contentResolver.openInputStream(imageUri)?.use { input ->
            BitmapFactory.decodeStream(input)
          } ?: return@withContext false
        val maxDim = 512
        val scale = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height, 1f)
        val scaled =
          if (scale < 1f) {
            Bitmap.createScaledBitmap(
              decoded,
              (decoded.width * scale).toInt().coerceAtLeast(1),
              (decoded.height * scale).toInt().coerceAtLeast(1),
              true,
            )
          } else {
            decoded
          }
        val bos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 85, bos)
        val bytes = bos.toByteArray()
        if (scaled != decoded) scaled.recycle()
        decoded.recycle()

        var existingPhotoRowId: Long? = null
        context.contentResolver
          .query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID),
            "${ContactsContract.Data.RAW_CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
            arrayOf(
              rawContactId.toString(),
              ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE,
            ),
            null,
          )
          ?.use { c ->
            if (c.moveToFirst()) existingPhotoRowId = c.getLong(0)
          }

        val values =
          ContentValues().apply {
            put(ContactsContract.CommonDataKinds.Photo.PHOTO, bytes)
            put(ContactsContract.CommonDataKinds.Photo.IS_SUPER_PRIMARY, 1)
          }
        val ok =
          if (existingPhotoRowId != null) {
            context.contentResolver.update(
              ContactsContract.Data.CONTENT_URI,
              values,
              "${ContactsContract.Data._ID} = ?",
              arrayOf(existingPhotoRowId.toString()),
            ) > 0
          } else {
            values.put(ContactsContract.Data.RAW_CONTACT_ID, rawContactId)
            values.put(
              ContactsContract.Data.MIMETYPE,
              ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE,
            )
            context.contentResolver.insert(ContactsContract.Data.CONTENT_URI, values) != null
          }
        if (ok) {
          val googleAccts =
            (listOfNotNull(
              rawInfo.accountName?.takeIf {
                rawInfo.accountType == GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE
              }
            ) + contact.googleAccountNames)
              .toSet()
          requestGoogleContactsSync(googleAccts)
        }
        ok
      } catch (_: Throwable) {
        false
      }
    }

  suspend fun addNumberToExistingContact(contactId: String, rawNumber: String): Boolean =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().writeContacts) return@withContext false
      val rawInfo = findPreferredRawContact(contactId) ?: return@withContext false
      return@withContext try {
        val values =
          ContentValues().apply {
            put(ContactsContract.Data.RAW_CONTACT_ID, rawInfo.rawContactId)
            put(
              ContactsContract.Data.MIMETYPE,
              ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
            )
            put(ContactsContract.CommonDataKinds.Phone.NUMBER, rawNumber.trim())
            put(
              ContactsContract.CommonDataKinds.Phone.TYPE,
              ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
            )
          }
        val ok = context.contentResolver.insert(ContactsContract.Data.CONTENT_URI, values) != null
        if (
          ok &&
            rawInfo.accountType == GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE &&
            !rawInfo.accountName.isNullOrBlank()
        ) {
          requestGoogleContactsSync(listOf(rawInfo.accountName))
        }
        ok
      } catch (_: Throwable) {
        false
      }
    }

  suspend fun mergeContacts(primary: ContactItem, duplicate: ContactItem): Boolean =
    withContext(Dispatchers.IO) {
      if (!getPermissionStatus().writeContacts || primary.id == duplicate.id) return@withContext false
      try {
        val existingNormalized = primary.allNumbers.map { it.normalizedNumber }.toSet()
        val extraNumbers =
          duplicate.allNumbers.filter { it.normalizedNumber !in existingNormalized }
        for (entry in extraNumbers) {
          val copied = addNumberToExistingContact(primary.id, entry.number)
          if (!copied) {
            return@withContext false
          }
        }
        val deleted = deleteContact(duplicate)
        if (deleted) {
          requestGoogleContactsSync(primary.googleAccountNames + duplicate.googleAccountNames)
        }
        deleted
      } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
      } catch (_: Throwable) {
        false
      }
    }

  private fun findPreferredRawContact(contactId: String): RawContactInfo? {
    val all = queryRawContactsForContact(contactId)
    return all.firstOrNull { it.accountType == GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE }
      ?: all.firstOrNull()
  }

  fun openAddContactIntent(number: String, name: String = "") {
    try {
      val intent =
        Intent(ContactsContract.Intents.Insert.ACTION).apply {
          type = ContactsContract.RawContacts.CONTENT_TYPE
          if (number.isNotBlank()) putExtra(ContactsContract.Intents.Insert.PHONE, number)
          if (name.isNotBlank()) putExtra(ContactsContract.Intents.Insert.NAME, name)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(intent)
    } catch (_: Throwable) {}
  }

  fun openContactDetailIntent(contact: ContactItem) {
    try {
      val lookupUri = ContactsContract.Contacts.getLookupUri(contact.id.toLong(), contact.lookupKey)
      val intent =
        Intent(Intent.ACTION_VIEW, lookupUri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
      context.startActivity(intent)
    } catch (_: Throwable) {}
  }

  fun createMainActivityCallIntent(
    rawNumber: String,
    displayName: String? = null,
    clearMissedNotification: Boolean = false,
  ): Intent {
    return Intent(context, MainActivity::class.java).apply {
      action = ACTION_EXTERNAL_PLACE_CALL
      putExtra(EXTRA_CALL_NUMBER, rawNumber)
      if (!displayName.isNullOrBlank()) {
        putExtra(EXTRA_CALL_NAME, displayName)
      }
      if (clearMissedNotification) {
        putExtra(EXTRA_CLEAR_MISSED_CALL_NOTIFICATION, true)
      }
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }
  }

  @SuppressLint("MissingPermission")
  suspend fun clearMissedCallNotificationState() =
    withContext(Dispatchers.IO) {
      com.example.telecom.CallNotificationManager.cancelMissedCallNotification(context)
      runCatching { telecomManager?.cancelMissedCallsNotification() }
      if (!getPermissionStatus().writeCallLog) return@withContext
      try {
        val values =
          ContentValues().apply {
            put(CallLog.Calls.NEW, 0)
            put(CallLog.Calls.IS_READ, 1)
          }
        context.contentResolver.update(
          CallLog.Calls.CONTENT_URI,
          values,
          "${CallLog.Calls.TYPE} = ? AND (${CallLog.Calls.NEW} = 1 OR ${CallLog.Calls.IS_READ} = 0)",
          arrayOf(CallLog.Calls.MISSED_TYPE.toString()),
        )
      } catch (_: Throwable) {}
    }

  suspend fun syncBlockedNumberWithSystem(number: String, shouldBlock: Boolean) =
    withContext(Dispatchers.IO) {
      if (!isDefaultDialer()) return@withContext
      try {
        if (shouldBlock) {
          val values =
            ContentValues().apply {
              put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number)
            }
          context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values)
        } else {
          BlockedNumberContract.unblock(context, number)
        }
      } catch (_: Throwable) {}
    }

  companion object {
    const val ACTION_EXTERNAL_PLACE_CALL = "com.example.action.EXTERNAL_PLACE_CALL"
    const val ACTION_OPEN_KEYPAD_FROM_WIDGET = "com.example.action.OPEN_KEYPAD_WIDGET"
    const val ACTION_OPEN_REMINDERS = "com.example.action.OPEN_REMINDERS"
    const val ACTION_OPEN_MISSED_CALLS = "com.example.action.OPEN_MISSED_CALLS"
    const val EXTRA_CALL_NUMBER = "extra_call_number"
    const val EXTRA_CALL_NAME = "extra_call_name"
    const val EXTRA_CLEAR_MISSED_CALL_NOTIFICATION = "extra_clear_missed_call_notification"

    fun detectDuplicates(contacts: List<ContactItem>): List<DuplicateContactGroup> {
      val groups = linkedMapOf<String, MutableList<ContactItem>>()
      for (contact in contacts) {
        for (num in contact.allNumbers) {
          val digits = num.normalizedNumber.filter { it.isDigit() }
          if (digits.length >= 7) {
            val key = digits.takeLast(10)
            val list = groups.getOrPut(key) { mutableListOf() }
            if (list.none { it.id == contact.id }) {
              list.add(contact)
            }
          }
        }
      }
      return groups.entries
        .filter { it.value.size > 1 }
        .map { (key, list) ->
          DuplicateContactGroup(
            normalizedNumber = key,
            displayNumber = PhoneNumberUtilsEx.formatDisplayNumber(list.first().primaryNumber),
            contacts = list,
          )
        }
    }
  }

  private data class MutableContactBuilder(
    val id: String,
    val lookupKey: String,
    val displayName: String,
    val photoUri: String?,
    val isStarred: Boolean,
    val customRingtoneUri: String? = null,
    val numbers: MutableList<PhoneNumberEntry> = mutableListOf(),
  )
}
