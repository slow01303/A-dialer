package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "speed_dials")
data class SpeedDialEntity(
  @PrimaryKey val slot: Int, // 1..9
  val displayName: String,
  val phoneNumber: String,
  val contactId: String? = null,
  val photoUri: String? = null,
  val accountName: String? = null,
  val assignedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "blocked_numbers")
data class BlockedNumberEntity(
  @PrimaryKey val normalizedNumber: String,
  val displayNumber: String,
  val reason: String = "",
  val blockedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "call_notes")
data class CallNoteEntity(
  @PrimaryKey val normalizedNumber: String,
  val displayNumber: String,
  val noteText: String,
  val tag: String = "",
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
  @PrimaryKey val normalizedNumber: String,
  val contactId: String = "",
  val displayName: String,
  val phoneNumber: String,
  val photoUri: String? = null,
  val sortOrder: Int = 0,
  val addedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "contact_groups",
  indices = [Index(value = ["name"], unique = true)],
)
data class ContactGroupEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val name: String,
  val colorHex: Long = 0xFF1A73E8L,
  val iconName: String = "group",
  val isDefault: Boolean = false,
  val sortOrder: Int = 0,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "contact_group_members",
  primaryKeys = ["groupId", "contactId"],
  foreignKeys =
    [
      ForeignKey(
        entity = ContactGroupEntity::class,
        parentColumns = ["id"],
        childColumns = ["groupId"],
        onDelete = ForeignKey.CASCADE,
      )
    ],
  indices = [Index(value = ["groupId"]), Index(value = ["contactId"])],
)
data class ContactGroupMemberEntity(
  val groupId: Long,
  val contactId: String,
  val lookupKey: String = "",
  val cachedDisplayName: String = "",
  val cachedPhoneNumber: String = "",
  val cachedPhotoUri: String? = null,
  val addedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "callback_reminders",
  indices = [Index(value = ["scheduledAtMillis"]), Index(value = ["normalizedNumber"])],
)
data class CallBackReminderEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val contactName: String,
  val phoneNumber: String,
  val normalizedNumber: String,
  val scheduledAtMillis: Long,
  val note: String = "",
  val priority: String = "NORMAL",
  val status: String = "UPCOMING",
  val createdAtMillis: Long = System.currentTimeMillis(),
  val completedAtMillis: Long? = null,
)

@Entity(tableName = "contact_ringtones")
data class ContactRingtoneEntity(
  @PrimaryKey val contactId: String,
  val lookupKey: String = "",
  val displayName: String,
  val ringtoneUri: String? = null,
  val ringtoneTitle: String = "Default Ringtone",
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "private_contacts",
  indices = [Index(value = ["blindNormalizedHash"])],
)
data class PrivateContactEntity(
  @PrimaryKey val contactId: String,
  val lookupKey: String = "",
  val encryptedPayload: String,
  val blindNormalizedHash: String,
  val isVaultOnly: Boolean = false,
  val hideCallDetailsInApp: Boolean = true,
  val addedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "app_lock_config")
data class AppLockConfigEntity(
  @PrimaryKey val id: Int = 1,
  val isEnabled: Boolean = false,
  val pinSaltBase64: String = "",
  val pinHashBase64: String = "",
  val biometricEnabled: Boolean = true,
  val autoLockTimeoutSeconds: Int = 30,
  val lockEntireApp: Boolean = false,
  val lockPrivateContacts: Boolean = true,
  val lockBackupRestore: Boolean = true,
  val lockCallHistory: Boolean = false,
  val lockSettings: Boolean = false,
  val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Entity(tableName = "backup_history")
data class BackupMetadataEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val backupType: String,
  val createdAtMillis: Long = System.currentTimeMillis(),
  val appVersion: String,
  val itemSummary: String,
  val locationLabel: String = "",
)

@Entity(
  tableName = "call_recordings",
  indices = [Index(value = ["startedAtMillis"]), Index(value = ["normalizedNumber"])],
)
data class CallRecordingEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val contactName: String,
  val phoneNumber: String,
  val normalizedNumber: String,
  val callDirection: String = "INCOMING",
  val filePath: String,
  val durationSeconds: Long = 0L,
  val fileSizeBytes: Long = 0L,
  val startedAtMillis: Long = System.currentTimeMillis(),
  val notes: String = "",
  val isStarred: Boolean = false,
)

@Entity(tableName = "contact_custom_meta")
data class ContactCustomMetaEntity(
  @PrimaryKey val contactId: String,
  val colorHex: Long? = null,
  val note: String = "",
  val birthday: String = "",
  val isEmergency: Boolean = false,
  val updatedAtMillis: Long = System.currentTimeMillis(),
)
