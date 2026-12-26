package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities =
    [
      SpeedDialEntity::class,
      BlockedNumberEntity::class,
      CallNoteEntity::class,
      FavoriteEntity::class,
      ContactGroupEntity::class,
      ContactGroupMemberEntity::class,
      CallBackReminderEntity::class,
      ContactRingtoneEntity::class,
      PrivateContactEntity::class,
      AppLockConfigEntity::class,
      BackupMetadataEntity::class,
      CallRecordingEntity::class,
      ContactCustomMetaEntity::class,
    ],
  version = 6,
  exportSchema = false,
)
abstract class ADailerDatabase : RoomDatabase() {
  abstract fun dialerDao(): DialerDao

  companion object {
    @Volatile private var instance: ADailerDatabase? = null
    @Volatile private var instanceAppRef: java.lang.ref.WeakReference<Context>? = null

    val MIGRATION_1_2 =
      object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `favorites` (
              `normalizedNumber` TEXT NOT NULL,
              `contactId` TEXT NOT NULL,
              `displayName` TEXT NOT NULL,
              `phoneNumber` TEXT NOT NULL,
              `photoUri` TEXT,
              `sortOrder` INTEGER NOT NULL,
              `addedAtMillis` INTEGER NOT NULL,
              PRIMARY KEY(`normalizedNumber`)
            )
            """.trimIndent()
          )
        }
      }

    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `contact_groups` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `name` TEXT NOT NULL,
              `colorHex` INTEGER NOT NULL,
              `iconName` TEXT NOT NULL,
              `isDefault` INTEGER NOT NULL,
              `sortOrder` INTEGER NOT NULL,
              `createdAtMillis` INTEGER NOT NULL
            )
            """.trimIndent()
          )
          db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_contact_groups_name` ON `contact_groups` (`name`)"
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `contact_group_members` (
              `groupId` INTEGER NOT NULL,
              `contactId` TEXT NOT NULL,
              `lookupKey` TEXT NOT NULL,
              `cachedDisplayName` TEXT NOT NULL,
              `cachedPhoneNumber` TEXT NOT NULL,
              `cachedPhotoUri` TEXT,
              `addedAtMillis` INTEGER NOT NULL,
              PRIMARY KEY(`groupId`, `contactId`),
              FOREIGN KEY(`groupId`) REFERENCES `contact_groups`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_contact_group_members_groupId` ON `contact_group_members` (`groupId`)"
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_contact_group_members_contactId` ON `contact_group_members` (`contactId`)"
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `callback_reminders` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `contactName` TEXT NOT NULL,
              `phoneNumber` TEXT NOT NULL,
              `normalizedNumber` TEXT NOT NULL,
              `scheduledAtMillis` INTEGER NOT NULL,
              `note` TEXT NOT NULL,
              `priority` TEXT NOT NULL,
              `status` TEXT NOT NULL,
              `createdAtMillis` INTEGER NOT NULL,
              `completedAtMillis` INTEGER
            )
            """.trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_callback_reminders_scheduledAtMillis` ON `callback_reminders` (`scheduledAtMillis`)"
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_callback_reminders_normalizedNumber` ON `callback_reminders` (`normalizedNumber`)"
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `contact_ringtones` (
              `contactId` TEXT NOT NULL,
              `lookupKey` TEXT NOT NULL,
              `displayName` TEXT NOT NULL,
              `ringtoneUri` TEXT,
              `ringtoneTitle` TEXT NOT NULL,
              `updatedAtMillis` INTEGER NOT NULL,
              PRIMARY KEY(`contactId`)
            )
            """.trimIndent()
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `private_contacts` (
              `contactId` TEXT NOT NULL,
              `lookupKey` TEXT NOT NULL,
              `encryptedPayload` TEXT NOT NULL,
              `blindNormalizedHash` TEXT NOT NULL,
              `isVaultOnly` INTEGER NOT NULL,
              `hideCallDetailsInApp` INTEGER NOT NULL,
              `addedAtMillis` INTEGER NOT NULL,
              PRIMARY KEY(`contactId`)
            )
            """.trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_private_contacts_blindNormalizedHash` ON `private_contacts` (`blindNormalizedHash`)"
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `app_lock_config` (
              `id` INTEGER NOT NULL,
              `isEnabled` INTEGER NOT NULL,
              `pinSaltBase64` TEXT NOT NULL,
              `pinHashBase64` TEXT NOT NULL,
              `biometricEnabled` INTEGER NOT NULL,
              `autoLockTimeoutSeconds` INTEGER NOT NULL,
              `lockEntireApp` INTEGER NOT NULL,
              `lockPrivateContacts` INTEGER NOT NULL,
              `lockBackupRestore` INTEGER NOT NULL,
              `lockCallHistory` INTEGER NOT NULL,
              `lockSettings` INTEGER NOT NULL,
              `updatedAtMillis` INTEGER NOT NULL,
              PRIMARY KEY(`id`)
            )
            """.trimIndent()
          )

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `backup_history` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `backupType` TEXT NOT NULL,
              `createdAtMillis` INTEGER NOT NULL,
              `appVersion` TEXT NOT NULL,
              `itemSummary` TEXT NOT NULL,
              `locationLabel` TEXT NOT NULL
            )
            """.trimIndent()
          )
        }
      }

    val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE `speed_dials` ADD COLUMN `accountName` TEXT")
          db.execSQL(
            "ALTER TABLE `speed_dials` ADD COLUMN `assignedAtMillis` INTEGER NOT NULL DEFAULT 0"
          )
        }
      }

    val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `call_recordings` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `contactName` TEXT NOT NULL,
              `phoneNumber` TEXT NOT NULL,
              `normalizedNumber` TEXT NOT NULL,
              `callDirection` TEXT NOT NULL,
              `filePath` TEXT NOT NULL,
              `durationSeconds` INTEGER NOT NULL,
              `fileSizeBytes` INTEGER NOT NULL,
              `startedAtMillis` INTEGER NOT NULL,
              `notes` TEXT NOT NULL,
              `isStarred` INTEGER NOT NULL
            )
            """.trimIndent()
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_call_recordings_startedAtMillis` ON `call_recordings` (`startedAtMillis`)"
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_call_recordings_normalizedNumber` ON `call_recordings` (`normalizedNumber`)"
          )
        }
      }

    val MIGRATION_5_6 =
      object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `contact_custom_meta` (
              `contactId` TEXT NOT NULL,
              `colorHex` INTEGER,
              `note` TEXT NOT NULL,
              `birthday` TEXT NOT NULL,
              `isEmergency` INTEGER NOT NULL,
              `updatedAtMillis` INTEGER NOT NULL,
              PRIMARY KEY(`contactId`)
            )
            """.trimIndent()
          )
        }
      }

    fun getInstance(context: Context): ADailerDatabase {
      val appCtx = context.applicationContext ?: context
      val existing = instance
      if (existing != null && instanceAppRef?.get() === appCtx) {
        return existing
      }
      return synchronized(this) {
        val current = instance
        if (current != null && instanceAppRef?.get() === appCtx) {
          current
        } else {
          Room.databaseBuilder(
              appCtx,
              ADailerDatabase::class.java,
              "a_dailer.db",
            )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            .build()
            .also {
              instance = it
              instanceAppRef = java.lang.ref.WeakReference(appCtx)
            }
        }
      }
    }
  }
}
