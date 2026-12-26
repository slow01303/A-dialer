package com.example.data.backup

import android.content.Context
import android.net.Uri
import com.example.BuildConfig
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.BlockedNumberEntity
import com.example.data.local.CallBackReminderEntity
import com.example.data.local.CallNoteEntity
import com.example.data.local.ContactGroupEntity
import com.example.data.local.ContactGroupMemberEntity
import com.example.data.local.ContactRingtoneEntity
import com.example.data.local.DialerDao
import com.example.data.local.DialerPreferencesRepository
import com.example.data.local.FavoriteEntity
import com.example.data.local.PrivateContactEntity
import com.example.data.local.SpeedDialEntity
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.BackupPreview
import com.example.domain.model.ContactItem
import com.example.domain.model.ContactSortOrder
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.GroupSortOrder
import com.example.domain.model.RestoreSelection
import com.example.domain.model.ThemeMode
import com.example.domain.model.VibrationPattern
import com.example.util.PhoneNumberUtilsEx
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class BackupRestoreRepository(
  private val context: Context,
  private val dao: DialerDao,
  private val prefsRepo: DialerPreferencesRepository,
  private val systemRepo: DialerSystemRepository,
) {
  companion object {
    const val CURRENT_SCHEMA_VERSION = 2
    const val MAGIC_FORMAT_TAG = "A-DAILER-BACKUP"
    private const val ZIP_JSON_ENTRY = "adailer_backup.json"
    private const val ZIP_VCF_ENTRY = "contacts.vcf"
  }

  suspend fun buildJsonBackup(): String =
    withContext(Dispatchers.IO) {
      val prefs = prefsRepo.preferencesFlow.first()
      val favorites = dao.getFavoritesList()
      val speedDials = dao.getSpeedDialsList()
      val blocked = dao.getBlockedNumbersList()
      val notes = dao.getCallNotesList()
      val groups = dao.getContactGroupsList()
      val members = dao.getAllGroupMembersList()
      val reminders = dao.getRemindersList()
      val ringtones = dao.getContactRingtonesList()
      val privateContacts = dao.getPrivateContactsList()

      val root = JSONObject()
      root.put("format", MAGIC_FORMAT_TAG)
      root.put("schemaVersion", CURRENT_SCHEMA_VERSION)
      root.put("appVersion", BuildConfig.VERSION_NAME)
      root.put("createdAtMillis", System.currentTimeMillis())

      val prefsObj =
        JSONObject().apply {
          put("dialpadTonesEnabled", prefs.dialpadTonesEnabled)
          put("hapticFeedbackEnabled", prefs.hapticFeedbackEnabled)
          put("confirmBeforeCall", prefs.confirmBeforeCall)
          put("autoSpeakerOnCall", prefs.autoSpeakerOnCall)
          put("preferredPhoneAccountId", prefs.preferredPhoneAccountId)
          put("selectedGoogleAccounts", JSONArray(prefs.selectedGoogleAccounts.toList()))
          put("knownGoogleAccounts", JSONArray(prefs.knownGoogleAccounts.toList()))
          put("contactSourceFilter", prefs.contactSourceFilter.name)
          put("themeMode", prefs.themeMode.name)
          put("contactSortOrder", prefs.contactSortOrder.name)
          put("favoritesGridLayout", prefs.favoritesGridLayout)
          put("groupSortOrder", prefs.groupSortOrder.name)
          put("hidePrivateCallsInRecents", prefs.hidePrivateCallsInRecents)
          put("clipboardNumberDetectionEnabled", prefs.clipboardNumberDetectionEnabled)
          put("incomingCallVibrationEnabled", prefs.incomingCallVibrationEnabled)
          put("vibrateInVibrateModeEnabled", prefs.vibrateInVibrateModeEnabled)
          put("incomingCallVibrationPattern", prefs.incomingCallVibrationPattern.name)
          put("gdriveAutoBackupEnabled", prefs.gdriveAutoBackupEnabled)
          put("gdriveIncludeContacts", prefs.gdriveIncludeContacts)
          put("gdriveWifiOnly", prefs.gdriveWifiOnly)
        }
      root.put("preferences", prefsObj)

      root.put(
        "favorites",
        JSONArray().apply {
          favorites.forEach {
            put(
              JSONObject().apply {
                put("normalizedNumber", it.normalizedNumber)
                put("contactId", it.contactId)
                put("displayName", it.displayName)
                put("phoneNumber", it.phoneNumber)
                put("photoUri", it.photoUri ?: JSONObject.NULL)
                put("sortOrder", it.sortOrder)
                put("addedAtMillis", it.addedAtMillis)
              }
            )
          }
        },
      )

      root.put(
        "speedDials",
        JSONArray().apply {
          speedDials.forEach {
            put(
              JSONObject().apply {
                put("slot", it.slot)
                put("displayName", it.displayName)
                put("phoneNumber", it.phoneNumber)
                put("contactId", it.contactId ?: JSONObject.NULL)
                put("photoUri", it.photoUri ?: JSONObject.NULL)
                put("accountName", it.accountName ?: JSONObject.NULL)
                put("assignedAtMillis", it.assignedAtMillis)
              }
            )
          }
        },
      )

      root.put(
        "blockedNumbers",
        JSONArray().apply {
          blocked.forEach {
            put(
              JSONObject().apply {
                put("normalizedNumber", it.normalizedNumber)
                put("displayNumber", it.displayNumber)
                put("reason", it.reason)
                put("blockedAtMillis", it.blockedAtMillis)
              }
            )
          }
        },
      )

      root.put(
        "callNotes",
        JSONArray().apply {
          notes.forEach {
            put(
              JSONObject().apply {
                put("normalizedNumber", it.normalizedNumber)
                put("displayNumber", it.displayNumber)
                put("noteText", it.noteText)
                put("tag", it.tag)
                put("updatedAtMillis", it.updatedAtMillis)
              }
            )
          }
        },
      )

      root.put(
        "contactGroups",
        JSONArray().apply {
          groups.forEach {
            put(
              JSONObject().apply {
                put("id", it.id)
                put("name", it.name)
                put("colorHex", it.colorHex)
                put("iconName", it.iconName)
                put("isDefault", it.isDefault)
                put("sortOrder", it.sortOrder)
                put("createdAtMillis", it.createdAtMillis)
              }
            )
          }
        },
      )

      root.put(
        "contactGroupMembers",
        JSONArray().apply {
          members.forEach {
            put(
              JSONObject().apply {
                put("groupId", it.groupId)
                put("contactId", it.contactId)
                put("lookupKey", it.lookupKey)
                put("cachedDisplayName", it.cachedDisplayName)
                put("cachedPhoneNumber", it.cachedPhoneNumber)
                put("cachedPhotoUri", it.cachedPhotoUri ?: JSONObject.NULL)
                put("addedAtMillis", it.addedAtMillis)
              }
            )
          }
        },
      )

      root.put(
        "reminders",
        JSONArray().apply {
          reminders.forEach {
            put(
              JSONObject().apply {
                put("contactName", it.contactName)
                put("phoneNumber", it.phoneNumber)
                put("normalizedNumber", it.normalizedNumber)
                put("scheduledAtMillis", it.scheduledAtMillis)
                put("note", it.note)
                put("priority", it.priority)
                put("status", it.status)
                put("createdAtMillis", it.createdAtMillis)
                put("completedAtMillis", it.completedAtMillis ?: JSONObject.NULL)
              }
            )
          }
        },
      )

      root.put(
        "ringtones",
        JSONArray().apply {
          ringtones.forEach {
            put(
              JSONObject().apply {
                put("contactId", it.contactId)
                put("lookupKey", it.lookupKey)
                put("displayName", it.displayName)
                put("ringtoneUri", it.ringtoneUri ?: JSONObject.NULL)
                put("ringtoneTitle", it.ringtoneTitle)
                put("updatedAtMillis", it.updatedAtMillis)
              }
            )
          }
        },
      )

      root.put(
        "privateContacts",
        JSONArray().apply {
          privateContacts.forEach {
            put(
              JSONObject().apply {
                put("contactId", it.contactId)
                put("lookupKey", it.lookupKey)
                put("encryptedPayload", it.encryptedPayload)
                put("blindNormalizedHash", it.blindNormalizedHash)
                put("isVaultOnly", it.isVaultOnly)
                put("hideCallDetailsInApp", it.hideCallDetailsInApp)
                put("addedAtMillis", it.addedAtMillis)
              }
            )
          }
        },
      )

      root.toString(2)
    }

  fun buildVcfExport(contacts: List<ContactItem>): String {
    val sb = StringBuilder()
    contacts.forEach { contact ->
      sb.appendLine("BEGIN:VCARD")
      sb.appendLine("VERSION:3.0")
      val escapedName = contact.displayName.replace(";", "\\;").replace("\n", " ")
      sb.appendLine("FN:$escapedName")
      sb.appendLine("N:$escapedName;;;;")
      contact.allNumbers.forEach { entry ->
        val labelUpper = entry.label.uppercase().takeIf { it in setOf("HOME", "WORK", "CELL") } ?: "CELL"
        sb.appendLine("TEL;TYPE=$labelUpper:${entry.number}")
      }
      sb.appendLine("END:VCARD")
    }
    return sb.toString()
  }

  suspend fun exportJsonToUri(uri: Uri, locationLabel: String = "Selected Document"): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val json = buildJsonBackup()
        context.contentResolver.openOutputStream(uri)?.use { out ->
          out.write(json.toByteArray(Charsets.UTF_8))
          out.flush()
        } ?: error("Unable to open output stream for selected file.")
        val summary = "JSON Backup (${json.length / 1024 + 1} KB)"
        dao.insertBackupMetadata(
          BackupMetadataEntity(
            backupType = "JSON",
            appVersion = BuildConfig.VERSION_NAME,
            itemSummary = summary,
            locationLabel = locationLabel,
          )
        )
        "Saved JSON backup ($summary)."
      }
    }

  suspend fun buildZipBackupBytes(
    contacts: List<ContactItem>,
    includeVcf: Boolean,
  ): ByteArray =
    withContext(Dispatchers.IO) {
      val json = buildJsonBackup()
      val bos = ByteArrayOutputStream()
      ZipOutputStream(bos).use { zos ->
        zos.putNextEntry(ZipEntry(ZIP_JSON_ENTRY))
        zos.write(json.toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        if (includeVcf && contacts.isNotEmpty()) {
          val vcf = buildVcfExport(contacts)
          zos.putNextEntry(ZipEntry(ZIP_VCF_ENTRY))
          zos.write(vcf.toByteArray(Charsets.UTF_8))
          zos.closeEntry()
        }
      }
      bos.toByteArray()
    }

  suspend fun exportZipToUri(
    uri: Uri,
    contacts: List<ContactItem>,
    includeVcf: Boolean,
    locationLabel: String = "Selected Archive",
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val bytes = buildZipBackupBytes(contacts, includeVcf)
        context.contentResolver.openOutputStream(uri)?.use { out ->
          out.write(bytes)
          out.flush()
        } ?: error("Unable to open output stream for ZIP archive.")
        val summary =
          if (includeVcf) "ZIP (App Data + ${contacts.size} VCF contacts)" else "ZIP (App Data)"
        dao.insertBackupMetadata(
          BackupMetadataEntity(
            backupType = "ZIP",
            appVersion = BuildConfig.VERSION_NAME,
            itemSummary = summary,
            locationLabel = locationLabel,
          )
        )
        "Saved $summary."
      }
    }

  suspend fun exportVcfToUri(uri: Uri, contacts: List<ContactItem>): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val vcf = buildVcfExport(contacts)
        context.contentResolver.openOutputStream(uri)?.use { out ->
          out.write(vcf.toByteArray(Charsets.UTF_8))
          out.flush()
        } ?: error("Unable to open output stream for VCF export.")
        dao.insertBackupMetadata(
          BackupMetadataEntity(
            backupType = "VCF",
            appVersion = BuildConfig.VERSION_NAME,
            itemSummary = "${contacts.size} Contacts exported",
            locationLabel = "Selected VCF",
          )
        )
        "Exported ${contacts.size} contacts to VCF."
      }
    }

  suspend fun inspectBackupUri(uri: Uri): Result<BackupPreview> =
    withContext(Dispatchers.IO) {
      runCatching {
        val bytes =
          context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read selected backup file.")
        inspectBackupBytes(bytes).getOrThrow()
      }
    }

  suspend fun inspectBackupBytes(bytes: ByteArray): Result<BackupPreview> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (bytes.isEmpty()) error("Selected backup file is empty.")

        // Detect ZIP magic header (PK)
        val isZip = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        var jsonText: String? = null
        var vcfText: String? = null

        if (isZip) {
          ZipInputStream(bytes.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
              when {
                entry.name.endsWith(".json", ignoreCase = true) -> {
                  jsonText = zis.readBytes().toString(Charsets.UTF_8)
                }
                entry.name.endsWith(".vcf", ignoreCase = true) -> {
                  vcfText = zis.readBytes().toString(Charsets.UTF_8)
                }
              }
              zis.closeEntry()
              entry = zis.nextEntry
            }
          }
        } else {
          val text = bytes.toString(Charsets.UTF_8)
          if (text.trimStart().startsWith("BEGIN:VCARD", ignoreCase = true)) {
            vcfText = text
          } else {
            jsonText = text
          }
        }

        if (jsonText != null) {
          parseBackupPreview(
            rawJson = jsonText!!,
            rawVcf = vcfText,
            formatLabel = if (isZip) "ZIP Archive" else "JSON Backup",
          )
        } else if (vcfText != null) {
          val vcfParsed = parseVcfContacts(vcfText!!)
          BackupPreview(
            formatLabel = "VCF Contacts",
            schemaVersion = 1,
            appVersion = "vCard",
            createdAtMillis = System.currentTimeMillis(),
            favoritesCount = 0,
            speedDialsCount = 0,
            blockedNumbersCount = 0,
            callNotesCount = 0,
            groupsCount = 0,
            groupMembersCount = 0,
            remindersCount = 0,
            ringtonesCount = 0,
            privateContactsCount = 0,
            hasPreferences = false,
            hasVcfContacts = vcfParsed.isNotEmpty(),
            duplicateItemsEstimate = 0,
            rawJsonPayload = "{}",
            rawVcfPayload = vcfText,
          )
        } else {
          error("Unrecognized or corrupted backup file.")
        }
      }
    }

  suspend fun parseBackupPreview(
    rawJson: String,
    rawVcf: String? = null,
    formatLabel: String = "JSON Backup",
  ): BackupPreview {
    val obj = JSONObject(rawJson)
    val format = obj.optString("format", "")
    val schemaVersion = obj.optInt("schemaVersion", 0)
    if (format != MAGIC_FORMAT_TAG || schemaVersion <= 0) {
      throw IllegalArgumentException("Invalid or incompatible A-Dailer backup format.")
    }
    if (schemaVersion > CURRENT_SCHEMA_VERSION) {
      throw IllegalArgumentException(
        "Backup version ($schemaVersion) is newer than this app supports ($CURRENT_SCHEMA_VERSION)."
      )
    }

    val existingFavs = dao.getFavoritesList().map { it.normalizedNumber }.toSet()
    val existingGroups = dao.getContactGroupsList().map { it.name.lowercase() }.toSet()
    val existingBlocked = dao.getBlockedNumbersList().map { it.normalizedNumber }.toSet()

    val favArr = obj.optJSONArray("favorites") ?: JSONArray()
    val sdArr = obj.optJSONArray("speedDials") ?: JSONArray()
    val blockedArr = obj.optJSONArray("blockedNumbers") ?: JSONArray()
    val notesArr = obj.optJSONArray("callNotes") ?: JSONArray()
    val groupsArr = obj.optJSONArray("contactGroups") ?: JSONArray()
    val membersArr = obj.optJSONArray("contactGroupMembers") ?: JSONArray()
    val remindersArr = obj.optJSONArray("reminders") ?: JSONArray()
    val ringtonesArr = obj.optJSONArray("ringtones") ?: JSONArray()
    val privateArr = obj.optJSONArray("privateContacts") ?: JSONArray()

    var duplicateCount = 0
    for (i in 0 until favArr.length()) {
      val norm = favArr.optJSONObject(i)?.optString("normalizedNumber").orEmpty()
      if (norm in existingFavs) duplicateCount++
    }
    for (i in 0 until groupsArr.length()) {
      val gName = groupsArr.optJSONObject(i)?.optString("name").orEmpty().lowercase()
      if (gName in existingGroups) duplicateCount++
    }
    for (i in 0 until blockedArr.length()) {
      val bNum = blockedArr.optJSONObject(i)?.optString("normalizedNumber").orEmpty()
      if (bNum in existingBlocked) duplicateCount++
    }

    return BackupPreview(
      formatLabel = formatLabel,
      schemaVersion = schemaVersion,
      appVersion = obj.optString("appVersion", "1.0"),
      createdAtMillis = obj.optLong("createdAtMillis", 0L),
      favoritesCount = favArr.length(),
      speedDialsCount = sdArr.length(),
      blockedNumbersCount = blockedArr.length(),
      callNotesCount = notesArr.length(),
      groupsCount = groupsArr.length(),
      groupMembersCount = membersArr.length(),
      remindersCount = remindersArr.length(),
      ringtonesCount = ringtonesArr.length(),
      privateContactsCount = privateArr.length(),
      hasPreferences = obj.has("preferences"),
      hasVcfContacts = !rawVcf.isNullOrBlank(),
      duplicateItemsEstimate = duplicateCount,
      rawJsonPayload = rawJson,
      rawVcfPayload = rawVcf,
    )
  }

  suspend fun restoreFromPreview(
    preview: BackupPreview,
    selection: RestoreSelection,
    targetGoogleAccountForVcf: String?,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        var restoredItems = 0
        if (preview.rawJsonPayload != "{}") {
          val root = JSONObject(preview.rawJsonPayload)

          if (selection.includePreferences && root.has("preferences")) {
            restorePreferences(root.getJSONObject("preferences"))
            restoredItems++
          }

          if (selection.includeFavorites && root.has("favorites")) {
            if (selection.overwriteExisting) dao.clearAllFavorites()
            val arr = root.getJSONArray("favorites")
            for (i in 0 until arr.length()) {
              val item = arr.getJSONObject(i)
              val entity =
                FavoriteEntity(
                  normalizedNumber = item.getString("normalizedNumber"),
                  contactId = item.optString("contactId", ""),
                  displayName = item.getString("displayName"),
                  phoneNumber = item.getString("phoneNumber"),
                  photoUri = item.optString("photoUri").takeIf { it.isNotBlank() && it != "null" },
                  sortOrder = item.optInt("sortOrder", i),
                  addedAtMillis = item.optLong("addedAtMillis", System.currentTimeMillis()),
                )
              if (selection.overwriteExisting) {
                dao.upsertFavorite(entity)
                restoredItems++
              } else {
                if (dao.insertFavoriteIfAbsent(entity) != -1L) restoredItems++
              }
            }
          }

          if (selection.includeSpeedDials && root.has("speedDials")) {
            if (selection.overwriteExisting) dao.clearAllSpeedDials()
            val arr = root.getJSONArray("speedDials")
            for (i in 0 until arr.length()) {
              val item = arr.getJSONObject(i)
              val slot = item.getInt("slot")
              if (selection.overwriteExisting || dao.getSpeedDialBySlot(slot) == null) {
                dao.upsertSpeedDial(
                  SpeedDialEntity(
                    slot = slot,
                    displayName = item.getString("displayName"),
                    phoneNumber = item.getString("phoneNumber"),
                    contactId = item.optString("contactId").takeIf { it.isNotBlank() && it != "null" },
                    photoUri = item.optString("photoUri").takeIf { it.isNotBlank() && it != "null" },
                    accountName = item.optString("accountName").takeIf { it.isNotBlank() && it != "null" },
                    assignedAtMillis = item.optLong("assignedAtMillis", System.currentTimeMillis()),
                  )
                )
                restoredItems++
              }
            }
          }

          if (selection.includeBlockedNumbers && root.has("blockedNumbers")) {
            if (selection.overwriteExisting) dao.clearAllBlockedNumbers()
            val arr = root.getJSONArray("blockedNumbers")
            for (i in 0 until arr.length()) {
              val item = arr.getJSONObject(i)
              val norm = item.getString("normalizedNumber")
              if (selection.overwriteExisting || !dao.isBlocked(norm)) {
                dao.upsertBlockedNumber(
                  BlockedNumberEntity(
                    normalizedNumber = norm,
                    displayNumber = item.optString("displayNumber", norm),
                    reason = item.optString("reason", ""),
                    blockedAtMillis = item.optLong("blockedAtMillis", System.currentTimeMillis()),
                  )
                )
                restoredItems++
              }
            }
          }

          if (selection.includeCallNotes && root.has("callNotes")) {
            if (selection.overwriteExisting) dao.clearAllCallNotes()
            val arr = root.getJSONArray("callNotes")
            val existingNotes = dao.getCallNotesList().map { it.normalizedNumber }.toSet()
            for (i in 0 until arr.length()) {
              val item = arr.getJSONObject(i)
              val norm = item.getString("normalizedNumber")
              if (selection.overwriteExisting || norm !in existingNotes) {
                dao.upsertCallNote(
                  CallNoteEntity(
                    normalizedNumber = norm,
                    displayNumber = item.optString("displayNumber", norm),
                    noteText = item.optString("noteText", ""),
                    tag = item.optString("tag", ""),
                    updatedAtMillis = item.optLong("updatedAtMillis", System.currentTimeMillis()),
                  )
                )
                restoredItems++
              }
            }
          }

          if (selection.includeGroups && root.has("contactGroups")) {
            if (selection.overwriteExisting) dao.clearAllContactGroups()
            val groupArr = root.getJSONArray("contactGroups")
            val idMap = mutableMapOf<Long, Long>()
            for (i in 0 until groupArr.length()) {
              val item = groupArr.getJSONObject(i)
              val oldId = item.optLong("id", -1L)
              val name = item.getString("name")
              val existing = dao.getContactGroupByName(name)
              val newId =
                if (existing != null) {
                  existing.id
                } else {
                  dao.insertContactGroup(
                    ContactGroupEntity(
                      name = name,
                      colorHex = item.optLong("colorHex", 0xFF1A73E8L),
                      iconName = item.optString("iconName", "group"),
                      isDefault = item.optBoolean("isDefault", false),
                      sortOrder = item.optInt("sortOrder", i),
                      createdAtMillis = item.optLong("createdAtMillis", System.currentTimeMillis()),
                    )
                  )
                }
              if (oldId > 0L && newId > 0L) idMap[oldId] = newId
              restoredItems++
            }
            if (root.has("contactGroupMembers")) {
              val mArr = root.getJSONArray("contactGroupMembers")
              val toInsert = mutableListOf<ContactGroupMemberEntity>()
              for (i in 0 until mArr.length()) {
                val item = mArr.getJSONObject(i)
                val targetGroupId = idMap[item.getLong("groupId")] ?: continue
                toInsert.add(
                  ContactGroupMemberEntity(
                    groupId = targetGroupId,
                    contactId = item.getString("contactId"),
                    lookupKey = item.optString("lookupKey", ""),
                    cachedDisplayName = item.optString("cachedDisplayName", ""),
                    cachedPhoneNumber = item.optString("cachedPhoneNumber", ""),
                    cachedPhotoUri =
                      item.optString("cachedPhotoUri").takeIf { it.isNotBlank() && it != "null" },
                    addedAtMillis = item.optLong("addedAtMillis", System.currentTimeMillis()),
                  )
                )
              }
              if (toInsert.isNotEmpty()) {
                dao.upsertGroupMembers(toInsert)
                restoredItems += toInsert.size
              }
            }
          }

          if (selection.includeReminders && root.has("reminders")) {
            if (selection.overwriteExisting) dao.clearAllReminders()
            val arr = root.getJSONArray("reminders")
            val existingKeys =
              dao.getRemindersList().map { "${it.normalizedNumber}:${it.scheduledAtMillis}" }.toSet()
            for (i in 0 until arr.length()) {
              val item = arr.getJSONObject(i)
              val norm = item.getString("normalizedNumber")
              val sched = item.getLong("scheduledAtMillis")
              if (selection.overwriteExisting || "$norm:$sched" !in existingKeys) {
                dao.upsertReminder(
                  CallBackReminderEntity(
                    contactName = item.optString("contactName", ""),
                    phoneNumber = item.getString("phoneNumber"),
                    normalizedNumber = norm,
                    scheduledAtMillis = sched,
                    note = item.optString("note", ""),
                    priority = item.optString("priority", "NORMAL"),
                    status = item.optString("status", "UPCOMING"),
                    createdAtMillis = item.optLong("createdAtMillis", System.currentTimeMillis()),
                    completedAtMillis =
                      if (item.isNull("completedAtMillis")) null
                      else item.optLong("completedAtMillis"),
                  )
                )
                restoredItems++
              }
            }
          }

          if (selection.includeRingtones && root.has("ringtones")) {
            if (selection.overwriteExisting) dao.clearAllContactRingtones()
            val arr = root.getJSONArray("ringtones")
            val existingIds = dao.getContactRingtonesList().map { it.contactId }.toSet()
            for (i in 0 until arr.length()) {
              val item = arr.getJSONObject(i)
              val cid = item.getString("contactId")
              if (selection.overwriteExisting || cid !in existingIds) {
                dao.upsertContactRingtone(
                  ContactRingtoneEntity(
                    contactId = cid,
                    lookupKey = item.optString("lookupKey", ""),
                    displayName = item.optString("displayName", ""),
                    ringtoneUri =
                      item.optString("ringtoneUri").takeIf { it.isNotBlank() && it != "null" },
                    ringtoneTitle = item.optString("ringtoneTitle", "Default Ringtone"),
                    updatedAtMillis = item.optLong("updatedAtMillis", System.currentTimeMillis()),
                  )
                )
                restoredItems++
              }
            }
          }

          if (selection.includePrivateContacts && root.has("privateContacts")) {
            if (selection.overwriteExisting) dao.clearAllPrivateContacts()
            val arr = root.getJSONArray("privateContacts")
            val existingIds = dao.getPrivateContactsList().map { it.contactId }.toSet()
            for (i in 0 until arr.length()) {
              val item = arr.getJSONObject(i)
              val cid = item.getString("contactId")
              if (selection.overwriteExisting || cid !in existingIds) {
                dao.upsertPrivateContact(
                  PrivateContactEntity(
                    contactId = cid,
                    lookupKey = item.optString("lookupKey", ""),
                    encryptedPayload = item.getString("encryptedPayload"),
                    blindNormalizedHash = item.getString("blindNormalizedHash"),
                    isVaultOnly = item.optBoolean("isVaultOnly", false),
                    hideCallDetailsInApp = item.optBoolean("hideCallDetailsInApp", true),
                    addedAtMillis = item.optLong("addedAtMillis", System.currentTimeMillis()),
                  )
                )
                restoredItems++
              }
            }
          }
        }

        if (selection.includeVcfContacts && !preview.rawVcfPayload.isNullOrBlank()) {
          val vcfContacts = parseVcfContacts(preview.rawVcfPayload)
          val existingNumbers =
            systemRepo
              .loadContacts()
              .flatMap { c -> c.allNumbers.map { it.normalizedNumber } }
              .toSet()
          vcfContacts.forEach { (name, numbers) ->
            val primary = numbers.firstOrNull().orEmpty()
            val norm = PhoneNumberUtilsEx.normalize(primary)
            if (primary.isNotBlank() && (selection.overwriteExisting || norm !in existingNumbers)) {
              if (systemRepo.createContact(name, primary, targetGoogleAccountForVcf)) {
                restoredItems++
              }
            }
          }
        }

        "Restored $restoredItems item(s) successfully."
      }
    }

  private suspend fun restorePreferences(prefsObj: JSONObject) {
    if (prefsObj.has("dialpadTonesEnabled")) {
      prefsRepo.setDialpadTones(prefsObj.getBoolean("dialpadTonesEnabled"))
    }
    if (prefsObj.has("hapticFeedbackEnabled")) {
      prefsRepo.setHapticFeedback(prefsObj.getBoolean("hapticFeedbackEnabled"))
    }
    if (prefsObj.has("confirmBeforeCall")) {
      prefsRepo.setConfirmBeforeCall(prefsObj.getBoolean("confirmBeforeCall"))
    }
    if (prefsObj.has("autoSpeakerOnCall")) {
      prefsRepo.setAutoSpeakerOnCall(prefsObj.getBoolean("autoSpeakerOnCall"))
    }
    if (prefsObj.has("preferredPhoneAccountId")) {
      prefsRepo.setPreferredPhoneAccountId(prefsObj.getString("preferredPhoneAccountId"))
    }
    if (prefsObj.has("favoritesGridLayout")) {
      prefsRepo.setFavoritesGridLayout(prefsObj.getBoolean("favoritesGridLayout"))
    }
    if (prefsObj.has("hidePrivateCallsInRecents")) {
      prefsRepo.setHidePrivateCallsInRecents(prefsObj.getBoolean("hidePrivateCallsInRecents"))
    }
    if (prefsObj.has("clipboardNumberDetectionEnabled")) {
      prefsRepo.setClipboardNumberDetection(prefsObj.getBoolean("clipboardNumberDetectionEnabled"))
    }
    if (prefsObj.has("incomingCallVibrationEnabled")) {
      prefsRepo.setIncomingCallVibrationEnabled(prefsObj.getBoolean("incomingCallVibrationEnabled"))
    }
    if (prefsObj.has("vibrateInVibrateModeEnabled")) {
      prefsRepo.setVibrateInVibrateModeEnabled(prefsObj.getBoolean("vibrateInVibrateModeEnabled"))
    }
    prefsObj.optString("incomingCallVibrationPattern").takeIf { it.isNotBlank() }?.let { raw ->
      runCatching { VibrationPattern.valueOf(raw) }.getOrNull()?.let {
        prefsRepo.setIncomingCallVibrationPattern(it)
      }
    }
    prefsObj.optString("themeMode").takeIf { it.isNotBlank() }?.let { raw ->
      runCatching { ThemeMode.valueOf(raw) }.getOrNull()?.let { prefsRepo.setThemeMode(it) }
    }
    prefsObj.optString("contactSortOrder").takeIf { it.isNotBlank() }?.let { raw ->
      runCatching { ContactSortOrder.valueOf(raw) }.getOrNull()?.let {
        prefsRepo.setContactSortOrder(it)
      }
    }
    prefsObj.optString("groupSortOrder").takeIf { it.isNotBlank() }?.let { raw ->
      runCatching { GroupSortOrder.valueOf(raw) }.getOrNull()?.let {
        prefsRepo.setGroupSortOrder(it)
      }
    }
    if (prefsObj.has("selectedGoogleAccounts")) {
      val arr = prefsObj.getJSONArray("selectedGoogleAccounts")
      val set = buildSet {
        for (i in 0 until arr.length()) add(arr.getString(i))
      }
      prefsRepo.setSelectedGoogleAccounts(set)
    }
    prefsObj.optString("contactSourceFilter").takeIf { it.isNotBlank() }?.let { raw ->
      runCatching { ContactSourceFilter.valueOf(raw) }.getOrNull()?.let {
        prefsRepo.setContactSourceFilter(it)
      }
    }
    if (prefsObj.has("gdriveIncludeContacts")) {
      prefsRepo.setGoogleDriveIncludeContacts(prefsObj.getBoolean("gdriveIncludeContacts"))
    }
    if (prefsObj.has("gdriveWifiOnly")) {
      prefsRepo.setGoogleDriveWifiOnly(prefsObj.getBoolean("gdriveWifiOnly"))
    }
  }

  fun parseVcfContacts(vcfText: String): List<Pair<String, List<String>>> {
    val result = mutableListOf<Pair<String, List<String>>>()
    var currentName = ""
    val currentNumbers = mutableListOf<String>()
    var inCard = false

    vcfText.lineSequence().forEach { rawLine ->
      val line = rawLine.trim()
      when {
        line.equals("BEGIN:VCARD", ignoreCase = true) -> {
          inCard = true
          currentName = ""
          currentNumbers.clear()
        }
        line.equals("END:VCARD", ignoreCase = true) -> {
          if (inCard && currentNumbers.isNotEmpty()) {
            val safeName = currentName.ifBlank { currentNumbers.first() }
            result.add(safeName to currentNumbers.toList())
          }
          inCard = false
        }
        inCard && line.startsWith("FN:", ignoreCase = true) -> {
          currentName = line.substringAfter(":").replace("\\;", ";").trim()
        }
        inCard && line.uppercase().startsWith("TEL") -> {
          val num = line.substringAfter(":", "").trim()
          if (num.isNotEmpty()) currentNumbers.add(num)
        }
      }
    }
    return result
  }
}
