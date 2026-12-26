package com.example.data.privatecontacts

import com.example.data.local.DialerDao
import com.example.data.local.PrivateContactEntity
import com.example.domain.model.ContactItem
import com.example.domain.model.PrivateContactDecrypted
import com.example.security.SecurityCrypto
import com.example.util.PhoneNumberUtilsEx
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

class PrivateContactsRepository(private val dao: DialerDao) {

  val privateEntitiesFlow: Flow<List<PrivateContactEntity>> = dao.observePrivateContacts()

  val privateContactIdsFlow: Flow<Set<String>> =
    privateEntitiesFlow.map { list -> list.map { it.contactId }.toSet() }

  /**
   * Maps blind hashed phone numbers -> hideCallDetailsInApp without exposing decrypted caller
   * details when the Private Vault is locked.
   */
  val privateHashPolicyFlow: Flow<Map<String, Boolean>> =
    privateEntitiesFlow.map { list ->
      list.associate { it.blindNormalizedHash to it.hideCallDetailsInApp }
    }

  suspend fun loadDecryptedPrivateContacts(): List<PrivateContactDecrypted> {
    return dao.getPrivateContactsList().mapNotNull { entity -> decryptEntity(entity) }
  }

  suspend fun markExistingContactPrivate(
    contact: ContactItem,
    hideCallDetailsInApp: Boolean = true,
    note: String = "",
  ) {
    val norm = PhoneNumberUtilsEx.normalize(contact.primaryNumber)
    val model =
      PrivateContactDecrypted(
        contactId = contact.id,
        lookupKey = contact.lookupKey,
        displayName = contact.displayName,
        phoneNumber = contact.primaryNumber,
        normalizedNumber = norm,
        photoUri = contact.photoUri,
        sourceAccountName = contact.googleAccountNames.firstOrNull(),
        isVaultOnly = false,
        hideCallDetailsInApp = hideCallDetailsInApp,
        note = note.trim(),
      )
    saveEncrypted(model)
  }

  suspend fun createVaultOnlyContact(
    displayName: String,
    phoneNumber: String,
    note: String = "",
    hideCallDetailsInApp: Boolean = true,
  ): PrivateContactDecrypted {
    val cleanNumber = phoneNumber.trim()
    val norm = PhoneNumberUtilsEx.normalize(cleanNumber)
    val model =
      PrivateContactDecrypted(
        contactId = "vault_${UUID.randomUUID()}",
        lookupKey = "",
        displayName = displayName.trim().ifBlank { PhoneNumberUtilsEx.formatDisplayNumber(cleanNumber) },
        phoneNumber = cleanNumber,
        normalizedNumber = norm,
        photoUri = null,
        sourceAccountName = null,
        isVaultOnly = true,
        hideCallDetailsInApp = hideCallDetailsInApp,
        note = note.trim(),
      )
    saveEncrypted(model)
    return model
  }

  suspend fun removeFromPrivateContacts(contactId: String) {
    dao.deletePrivateContact(contactId)
  }

  suspend fun toggleHideCallDetails(entity: PrivateContactDecrypted, hide: Boolean) {
    saveEncrypted(entity.copy(hideCallDetailsInApp = hide))
  }

  private suspend fun saveEncrypted(model: PrivateContactDecrypted) {
    val json =
      JSONObject().apply {
        put("contactId", model.contactId)
        put("lookupKey", model.lookupKey)
        put("displayName", model.displayName)
        put("phoneNumber", model.phoneNumber)
        put("normalizedNumber", model.normalizedNumber)
        put("photoUri", model.photoUri ?: JSONObject.NULL)
        put("sourceAccountName", model.sourceAccountName ?: JSONObject.NULL)
        put("isVaultOnly", model.isVaultOnly)
        put("hideCallDetailsInApp", model.hideCallDetailsInApp)
        put("note", model.note)
        put("addedAtMillis", model.addedAtMillis)
      }
    val encrypted = SecurityCrypto.encryptVaultText(json.toString())
    val hash = SecurityCrypto.blindPhoneHash(model.normalizedNumber.ifBlank { model.phoneNumber })
    dao.upsertPrivateContact(
      PrivateContactEntity(
        contactId = model.contactId,
        lookupKey = model.lookupKey,
        encryptedPayload = encrypted,
        blindNormalizedHash = hash,
        isVaultOnly = model.isVaultOnly,
        hideCallDetailsInApp = model.hideCallDetailsInApp,
        addedAtMillis = model.addedAtMillis,
      )
    )
  }

  fun decryptEntity(entity: PrivateContactEntity): PrivateContactDecrypted? {
    val raw = SecurityCrypto.decryptVaultText(entity.encryptedPayload) ?: return null
    return runCatching {
      val obj = JSONObject(raw)
      PrivateContactDecrypted(
        contactId = obj.getString("contactId"),
        lookupKey = obj.optString("lookupKey", entity.lookupKey),
        displayName = obj.getString("displayName"),
        phoneNumber = obj.getString("phoneNumber"),
        normalizedNumber = obj.optString("normalizedNumber", ""),
        photoUri = obj.optString("photoUri").takeIf { it.isNotBlank() && it != "null" },
        sourceAccountName =
          obj.optString("sourceAccountName").takeIf { it.isNotBlank() && it != "null" },
        isVaultOnly = obj.optBoolean("isVaultOnly", entity.isVaultOnly),
        hideCallDetailsInApp = obj.optBoolean("hideCallDetailsInApp", entity.hideCallDetailsInApp),
        note = obj.optString("note", ""),
        addedAtMillis = obj.optLong("addedAtMillis", entity.addedAtMillis),
      )
    }.getOrNull()
  }
}
