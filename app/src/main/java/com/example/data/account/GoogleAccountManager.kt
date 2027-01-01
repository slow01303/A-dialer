package com.example.data.account

import android.Manifest
import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.domain.model.GoogleAccountInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Discovers Google accounts on the device using both ContactsContract.RawContacts
 * (ACCOUNT_TYPE = "com.google") and AccountManager, plus system-mediated
 * AccountManager.newChooseAccountIntent for Android 8+ account visibility compliance.
 */
class GoogleAccountManager(private val context: Context) {

  fun hasContactsPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
      PackageManager.PERMISSION_GRANTED

  fun hasGetAccountsPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.GET_ACCOUNTS) ==
      PackageManager.PERMISSION_GRANTED

  @SuppressLint("MissingPermission")
  suspend fun detectGoogleAccounts(knownSavedAccounts: Set<String> = emptySet()): List<GoogleAccountInfo> =
    withContext(Dispatchers.IO) {
      val countsByAccount = linkedMapOf<String, Int>()
      val visibleInAccountManager = linkedSetOf<String>()

      // 1. Discover Google accounts from AccountManager (respecting Android 8+ visibility rules)
      try {
        val am = AccountManager.get(context)
        val accounts = am.getAccountsByType(GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE)
        for (acct in accounts) {
          if (acct.name.isNotBlank()) {
            visibleInAccountManager.add(acct.name)
            countsByAccount.putIfAbsent(acct.name, 0)
          }
        }
      } catch (_: SecurityException) {
        // Account visibility restricted; fallback to RawContacts + system account chooser
      } catch (_: Throwable) {
        // Ignore unavailable AccountManager in headless/test environments
      }

      // 2. Discover Google & mail accounts from ContactsContract.RawContacts
      if (hasContactsPermission()) {
        val contactIdsByAccount = mutableMapOf<String, MutableSet<String>>()
        val canonicalNameByLower = mutableMapOf<String, String>()
        countsByAccount.keys.forEach { canonicalNameByLower[it.trim().lowercase()] = it }
        try {
          context.contentResolver
            .query(
              ContactsContract.RawContacts.CONTENT_URI,
              arrayOf(
                ContactsContract.RawContacts.ACCOUNT_NAME,
                ContactsContract.RawContacts.ACCOUNT_TYPE,
                ContactsContract.RawContacts.CONTACT_ID,
              ),
              "${ContactsContract.RawContacts.DELETED} = 0",
              null,
              null,
            )
            ?.use { cursor ->
              val nameIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
              val typeIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
              val contactIdIdx = cursor.getColumnIndex(ContactsContract.RawContacts.CONTACT_ID)
              while (cursor.moveToNext()) {
                val acctName = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                val acctType = if (typeIdx >= 0) cursor.getString(typeIdx)?.trim().orEmpty() else ""
                val contactId =
                  if (contactIdIdx >= 0) cursor.getString(contactIdIdx)?.trim().orEmpty() else ""
                if (acctName.isEmpty()) continue
                val isMailOrGoogle =
                  GoogleAccountInfo.isGoogleOrMailAccountType(acctType) ||
                    (acctType != "com.whatsapp" &&
                      GoogleAccountInfo.isEmailLikeAccountName(acctName) &&
                      !acctType.contains("whatsapp", ignoreCase = true) &&
                      !acctType.contains("telegram", ignoreCase = true))
                if (!isMailOrGoogle) continue
                val lower = acctName.lowercase()
                val canonical = canonicalNameByLower.getOrPut(lower) { acctName }
                val set = contactIdsByAccount.getOrPut(canonical) { mutableSetOf() }
                if (contactId.isNotEmpty()) {
                  set.add(contactId)
                }
              }
            }
          for ((acctName, ids) in contactIdsByAccount) {
            countsByAccount[acctName] = ids.size
          }
        } catch (_: SecurityException) {
          // Contacts permission denied
        } catch (_: Throwable) {
          // Ignore provider errors
        }
      }

      // 3. Include user-authorized accounts chosen via system AccountManager picker even if 0 contacts
      for (saved in knownSavedAccounts) {
        if (saved.isNotBlank()) {
          countsByAccount.putIfAbsent(saved, 0)
        }
      }

      countsByAccount.entries
        .map { (name, count) ->
          GoogleAccountInfo(
            name = name,
            type = GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE,
            contactCount = count,
            isVisibleToAccountManager = name in visibleInAccountManager,
          )
        }
        .sortedBy { it.name.lowercase() }
    }

  /**
   * Builds a system-mediated account picker Intent that lets the user select/authorize any
   * Google account on the device without requesting passwords or bypassing Android visibility rules.
   */
  fun createChooseGoogleAccountIntent(selectedHint: String? = null): Intent {
    @Suppress("DEPRECATION")
    return AccountManager.newChooseAccountIntent(
      null,
      null,
      arrayOf(GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE),
      true,
      null,
      null,
      null,
      null,
    )
  }

  /**
   * Pure filtering logic: returns contacts belonging to at least one selected Google account
   * (handling aggregate contacts with multiple RawContacts cleanly).
   */
  companion object {
    fun filterContactsBySelectedAccounts(
      contacts: List<com.example.domain.model.ContactItem>,
      selectedGoogleAccounts: Set<String>,
      sourceFilter: com.example.domain.model.ContactSourceFilter,
    ): List<com.example.domain.model.ContactItem> {
      if (sourceFilter == com.example.domain.model.ContactSourceFilter.ALL_CONTACTS) {
        return contacts
      }
      if (selectedGoogleAccounts.isEmpty()) {
        return emptyList()
      }
      val normalizedSelection = selectedGoogleAccounts.map { it.trim().lowercase() }.toSet()
      return contacts.filter { contact ->
        contact.googleAccountNames.any { acct -> acct.trim().lowercase() in normalizedSelection }
      }
    }
  }
}
