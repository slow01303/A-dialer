package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DialerDao {
  // --- Speed Dial ---
  @Query("SELECT * FROM speed_dials ORDER BY slot ASC")
  fun observeSpeedDials(): Flow<List<SpeedDialEntity>>

  @Query("SELECT * FROM speed_dials ORDER BY slot ASC")
  suspend fun getSpeedDialsList(): List<SpeedDialEntity>

  @Query("SELECT * FROM speed_dials WHERE slot = :slot LIMIT 1")
  suspend fun getSpeedDialBySlot(slot: Int): SpeedDialEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSpeedDial(entry: SpeedDialEntity)

  @Query("DELETE FROM speed_dials WHERE slot = :slot")
  suspend fun deleteSpeedDial(slot: Int)

  @Query("DELETE FROM speed_dials")
  suspend fun clearAllSpeedDials()

  // --- Blocked Numbers ---
  @Query("SELECT * FROM blocked_numbers ORDER BY blockedAtMillis DESC")
  fun observeBlockedNumbers(): Flow<List<BlockedNumberEntity>>

  @Query("SELECT * FROM blocked_numbers ORDER BY blockedAtMillis DESC")
  suspend fun getBlockedNumbersList(): List<BlockedNumberEntity>

  @Query("SELECT EXISTS(SELECT 1 FROM blocked_numbers WHERE normalizedNumber = :normalizedNumber)")
  suspend fun isBlocked(normalizedNumber: String): Boolean

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBlockedNumber(entry: BlockedNumberEntity)

  @Query("DELETE FROM blocked_numbers WHERE normalizedNumber = :normalizedNumber")
  suspend fun deleteBlockedNumber(normalizedNumber: String)

  @Query("DELETE FROM blocked_numbers")
  suspend fun clearAllBlockedNumbers()

  // --- Call Notes ---
  @Query("SELECT * FROM call_notes ORDER BY updatedAtMillis DESC")
  fun observeCallNotes(): Flow<List<CallNoteEntity>>

  @Query("SELECT * FROM call_notes ORDER BY updatedAtMillis DESC")
  suspend fun getCallNotesList(): List<CallNoteEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCallNote(note: CallNoteEntity)

  @Query("DELETE FROM call_notes WHERE normalizedNumber = :normalizedNumber")
  suspend fun deleteCallNote(normalizedNumber: String)

  @Query("DELETE FROM call_notes")
  suspend fun clearAllCallNotes()

  // --- Favorites ---
  @Query("SELECT * FROM favorites ORDER BY sortOrder ASC, addedAtMillis ASC")
  fun observeFavorites(): Flow<List<FavoriteEntity>>

  @Query("SELECT * FROM favorites ORDER BY sortOrder ASC, addedAtMillis ASC")
  suspend fun getFavoritesList(): List<FavoriteEntity>

  @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE normalizedNumber = :normalizedNumber)")
  suspend fun isFavorite(normalizedNumber: String): Boolean

  @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM favorites")
  suspend fun getNextFavoriteOrder(): Int

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertFavoriteIfAbsent(favorite: FavoriteEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertFavorite(favorite: FavoriteEntity)

  @Query("DELETE FROM favorites WHERE normalizedNumber = :normalizedNumber")
  suspend fun deleteFavorite(normalizedNumber: String)

  @Query("DELETE FROM favorites")
  suspend fun clearAllFavorites()

  @Query("UPDATE favorites SET sortOrder = :sortOrder WHERE normalizedNumber = :normalizedNumber")
  suspend fun updateFavoriteOrder(normalizedNumber: String, sortOrder: Int)

  @Transaction
  suspend fun saveFavoriteOrder(orderedNormalizedNumbers: List<String>) {
    orderedNormalizedNumbers.forEachIndexed { index, normalized ->
      updateFavoriteOrder(normalized, index)
    }
  }

  // --- Contact Groups ---
  @Query("SELECT * FROM contact_groups ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
  fun observeContactGroups(): Flow<List<ContactGroupEntity>>

  @Query("SELECT * FROM contact_groups ORDER BY sortOrder ASC, name COLLATE NOCASE ASC")
  suspend fun getContactGroupsList(): List<ContactGroupEntity>

  @Query("SELECT * FROM contact_groups WHERE LOWER(name) = LOWER(:name) LIMIT 1")
  suspend fun getContactGroupByName(name: String): ContactGroupEntity?

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertContactGroup(group: ContactGroupEntity): Long

  @Update
  suspend fun updateContactGroup(group: ContactGroupEntity)

  @Query("DELETE FROM contact_groups WHERE id = :groupId")
  suspend fun deleteContactGroup(groupId: Long)

  @Query("DELETE FROM contact_groups")
  suspend fun clearAllContactGroups()

  @Query("SELECT * FROM contact_group_members ORDER BY addedAtMillis DESC")
  fun observeAllGroupMembers(): Flow<List<ContactGroupMemberEntity>>

  @Query("SELECT * FROM contact_group_members ORDER BY addedAtMillis DESC")
  suspend fun getAllGroupMembersList(): List<ContactGroupMemberEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertGroupMember(member: ContactGroupMemberEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertGroupMembers(members: List<ContactGroupMemberEntity>)

  @Query("DELETE FROM contact_group_members WHERE groupId = :groupId AND contactId = :contactId")
  suspend fun removeGroupMember(groupId: Long, contactId: String)

  @Query("DELETE FROM contact_group_members WHERE contactId = :contactId")
  suspend fun removeContactFromAllGroups(contactId: String)

  @Transaction
  suspend fun setContactGroupsForContact(
    contactId: String,
    lookupKey: String,
    displayName: String,
    phoneNumber: String,
    photoUri: String?,
    selectedGroupIds: Set<Long>,
  ) {
    removeContactFromAllGroups(contactId)
    val members =
      selectedGroupIds.map { gid ->
        ContactGroupMemberEntity(
          groupId = gid,
          contactId = contactId,
          lookupKey = lookupKey,
          cachedDisplayName = displayName,
          cachedPhoneNumber = phoneNumber,
          cachedPhotoUri = photoUri,
        )
      }
    if (members.isNotEmpty()) {
      upsertGroupMembers(members)
    }
  }

  // --- Call Back Reminders ---
  @Query("SELECT * FROM callback_reminders ORDER BY scheduledAtMillis ASC")
  fun observeReminders(): Flow<List<CallBackReminderEntity>>

  @Query("SELECT * FROM callback_reminders ORDER BY scheduledAtMillis ASC")
  suspend fun getRemindersList(): List<CallBackReminderEntity>

  @Query("SELECT * FROM callback_reminders WHERE id = :id LIMIT 1")
  suspend fun getReminderById(id: Long): CallBackReminderEntity?

  @Query("SELECT * FROM callback_reminders WHERE status != 'COMPLETED'")
  suspend fun getActiveRemindersList(): List<CallBackReminderEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertReminder(reminder: CallBackReminderEntity): Long

  @Query("DELETE FROM callback_reminders WHERE id = :id")
  suspend fun deleteReminder(id: Long)

  @Query("DELETE FROM callback_reminders")
  suspend fun clearAllReminders()

  // --- Custom Contact Ringtones ---
  @Query("SELECT * FROM contact_ringtones ORDER BY updatedAtMillis DESC")
  fun observeContactRingtones(): Flow<List<ContactRingtoneEntity>>

  @Query("SELECT * FROM contact_ringtones")
  suspend fun getContactRingtonesList(): List<ContactRingtoneEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertContactRingtone(entry: ContactRingtoneEntity)

  @Query("DELETE FROM contact_ringtones WHERE contactId = :contactId")
  suspend fun deleteContactRingtone(contactId: String)

  @Query("DELETE FROM contact_ringtones")
  suspend fun clearAllContactRingtones()

  // --- Private Contacts ---
  @Query("SELECT * FROM private_contacts ORDER BY addedAtMillis DESC")
  fun observePrivateContacts(): Flow<List<PrivateContactEntity>>

  @Query("SELECT * FROM private_contacts ORDER BY addedAtMillis DESC")
  suspend fun getPrivateContactsList(): List<PrivateContactEntity>

  @Query("SELECT EXISTS(SELECT 1 FROM private_contacts WHERE blindNormalizedHash = :hash)")
  suspend fun isPrivatePhoneHash(hash: String): Boolean

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPrivateContact(entity: PrivateContactEntity)

  @Query("DELETE FROM private_contacts WHERE contactId = :contactId")
  suspend fun deletePrivateContact(contactId: String)

  @Query("DELETE FROM private_contacts")
  suspend fun clearAllPrivateContacts()

  // --- App Lock Config ---
  @Query("SELECT * FROM app_lock_config WHERE id = 1 LIMIT 1")
  fun observeAppLockConfig(): Flow<AppLockConfigEntity?>

  @Query("SELECT * FROM app_lock_config WHERE id = 1 LIMIT 1")
  suspend fun getAppLockConfig(): AppLockConfigEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAppLockConfig(config: AppLockConfigEntity)

  // --- Backup Metadata History ---
  @Query("SELECT * FROM backup_history ORDER BY createdAtMillis DESC LIMIT 20")
  fun observeBackupHistory(): Flow<List<BackupMetadataEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBackupMetadata(meta: BackupMetadataEntity): Long

  // --- Call Recordings ---
  @Query("SELECT * FROM call_recordings ORDER BY startedAtMillis DESC")
  fun observeCallRecordings(): Flow<List<CallRecordingEntity>>

  @Query("SELECT * FROM call_recordings ORDER BY startedAtMillis DESC")
  suspend fun getCallRecordingsList(): List<CallRecordingEntity>

  @Query("SELECT * FROM call_recordings WHERE id = :id LIMIT 1")
  suspend fun getCallRecordingById(id: Long): CallRecordingEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCallRecording(recording: CallRecordingEntity): Long

  @Query("UPDATE call_recordings SET isStarred = :starred WHERE id = :id")
  suspend fun updateCallRecordingStarred(id: Long, starred: Boolean)

  @Query("UPDATE call_recordings SET notes = :notes WHERE id = :id")
  suspend fun updateCallRecordingNotes(id: Long, notes: String)

  @Query("DELETE FROM call_recordings WHERE id = :id")
  suspend fun deleteCallRecording(id: Long)

  @Query("DELETE FROM call_recordings")
  suspend fun clearAllCallRecordings()

  // --- Custom Contact Metadata (color, note, birthday, emergency) ---
  @Query("SELECT * FROM contact_custom_meta")
  fun observeAllContactCustomMeta(): Flow<List<ContactCustomMetaEntity>>

  @Query("SELECT * FROM contact_custom_meta WHERE contactId = :contactId LIMIT 1")
  suspend fun getContactCustomMeta(contactId: String): ContactCustomMetaEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertContactCustomMeta(meta: ContactCustomMetaEntity)

  @Query("DELETE FROM contact_custom_meta WHERE contactId = :contactId")
  suspend fun deleteContactCustomMeta(contactId: String)
}
