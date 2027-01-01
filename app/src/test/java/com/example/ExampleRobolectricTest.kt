package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupRestoreRepository
import com.example.data.groups.ContactGroupRepository
import com.example.data.local.ADailerDatabase
import com.example.data.local.DialerPreferencesRepository
import com.example.data.local.FavoriteEntity
import com.example.data.privatecontacts.PrivateContactsRepository
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.AppLockSection
import com.example.domain.model.ContactItem
import com.example.domain.model.PhoneNumberEntry
import com.example.domain.model.RestoreSelection
import com.example.security.AppLockManager
import com.example.security.SecurityCrypto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("A-Dailer", appName)
  }

  @Test
  fun `app launches to favorites first, opens keypad on tap, preserves digits and switches tabs cleanly`() {
    composeTestRule.waitForIdle()
    // Starts on Favorites home screen (never auto-opens Keypad)
    composeTestRule.onNodeWithText("A-Dailer").assertIsDisplayed()
    composeTestRule.onNodeWithText("Your Favorite Contacts").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_favorites").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_groups").assertIsDisplayed()
    composeTestRule.onNodeWithTag("nav_tab_settings").assertIsDisplayed()
    composeTestRule.onNodeWithTag("open_keypad_button").assertIsDisplayed()

    // Tap Open Keypad
    composeTestRule.onNodeWithTag("open_keypad_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dialed_number_display").assertIsDisplayed()

    // Enter digits
    composeTestRule.onNodeWithTag("keypad_digit_4").performClick()
    composeTestRule.onNodeWithTag("keypad_digit_1").performClick()
    composeTestRule.onNodeWithTag("keypad_digit_5").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("415").assertIsDisplayed()

    // Return back to Favorites cleanly
    composeTestRule.onNodeWithTag("keypad_back_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("open_keypad_button").assertIsDisplayed()

    // Re-opening Keypad preserves entered digits
    composeTestRule.onNodeWithTag("open_keypad_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("415").assertIsDisplayed()
    composeTestRule.onNodeWithTag("keypad_back_button").performClick()
    composeTestRule.waitForIdle()

    // Navigate to Groups tab and Speed Dial tab
    composeTestRule.onNodeWithTag("nav_tab_groups").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Contact Groups").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_tab_settings").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Dialer Settings").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("settings_lazy_list")
      .performScrollToNode(hasTestTag("settings_open_speed_dial"))
    composeTestRule.onNodeWithTag("settings_open_speed_dial").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Speed Dial (1–9)").assertIsDisplayed()
    composeTestRule.onNodeWithTag("add_speed_dial_button").assertIsDisplayed()
  }

  @Test
  fun `room favorites dao prevents duplicates and persists order`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, ADailerDatabase::class.java).allowMainThreadQueries().build()
    try {
      val dao = db.dialerDao()
      val firstInsert =
        dao.insertFavoriteIfAbsent(
          FavoriteEntity(
            normalizedNumber = "4155550101",
            contactId = "1",
            displayName = "Alice",
            phoneNumber = "415-555-0101",
            sortOrder = 0,
          )
        )
      val duplicateInsert =
        dao.insertFavoriteIfAbsent(
          FavoriteEntity(
            normalizedNumber = "4155550101",
            contactId = "1",
            displayName = "Alice Duplicate",
            phoneNumber = "4155550101",
            sortOrder = 1,
          )
        )
      dao.insertFavoriteIfAbsent(
        FavoriteEntity(
          normalizedNumber = "2125550199",
          contactId = "2",
          displayName = "Bob",
          phoneNumber = "212-555-0199",
          sortOrder = 1,
        )
      )

      assertTrue(firstInsert != -1L)
      assertEquals(-1L, duplicateInsert)

      dao.saveFavoriteOrder(listOf("2125550199", "4155550101"))
      val ordered = dao.getFavoritesList()
      assertEquals(listOf("Bob", "Alice"), ordered.map { it.displayName })
    } finally {
      db.close()
    }
  }

  @Test
  fun `database migration 2 to 3 preserves existing data and creates all new tables`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_test_${System.nanoTime()}.db"
    context.deleteDatabase(dbName)

    val config =
      SupportSQLiteOpenHelper.Configuration.builder(context)
        .name(dbName)
        .callback(
          object : SupportSQLiteOpenHelper.Callback(2) {
            override fun onCreate(db: SupportSQLiteDatabase) {
              db.execSQL(
                "CREATE TABLE IF NOT EXISTS `favorites` (`normalizedNumber` TEXT NOT NULL, `contactId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `phoneNumber` TEXT NOT NULL, `photoUri` TEXT, `sortOrder` INTEGER NOT NULL, `addedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`normalizedNumber`))"
              )
              db.execSQL(
                "CREATE TABLE IF NOT EXISTS `speed_dials` (`slot` INTEGER NOT NULL, `displayName` TEXT NOT NULL, `phoneNumber` TEXT NOT NULL, `contactId` TEXT, `photoUri` TEXT, PRIMARY KEY(`slot`))"
              )
              db.execSQL(
                "CREATE TABLE IF NOT EXISTS `blocked_numbers` (`normalizedNumber` TEXT NOT NULL, `displayNumber` TEXT NOT NULL, `reason` TEXT NOT NULL, `blockedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`normalizedNumber`))"
              )
              db.execSQL(
                "CREATE TABLE IF NOT EXISTS `call_notes` (`normalizedNumber` TEXT NOT NULL, `displayNumber` TEXT NOT NULL, `noteText` TEXT NOT NULL, `tag` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL, PRIMARY KEY(`normalizedNumber`))"
              )
              db.execSQL(
                "INSERT INTO favorites VALUES ('4155550101', 'c1', 'Preserved Alice', '415-555-0101', NULL, 0, 1000)"
              )
              db.execSQL(
                "INSERT INTO speed_dials VALUES (2, 'Preserved Mom', '+8801711111111', 'c2', NULL)"
              )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
          }
        )
        .build()

    FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()

    val migratedDb =
      Room.databaseBuilder(context, ADailerDatabase::class.java, dbName)
        .addMigrations(
          ADailerDatabase.MIGRATION_1_2,
          ADailerDatabase.MIGRATION_2_3,
          ADailerDatabase.MIGRATION_3_4,
          ADailerDatabase.MIGRATION_4_5,
          ADailerDatabase.MIGRATION_5_6,
        )
        .allowMainThreadQueries()
        .build()
    try {
      val favs = migratedDb.dialerDao().getFavoritesList()
      assertEquals(1, favs.size)
      assertEquals("Preserved Alice", favs.first().displayName)
      val speedDials = migratedDb.dialerDao().getSpeedDialsList()
      assertEquals(1, speedDials.size)
      assertEquals("Preserved Mom", speedDials.first().displayName)
      assertEquals(0L, speedDials.first().assignedAtMillis)
      assertTrue(migratedDb.dialerDao().getContactGroupsList().isEmpty())
      assertTrue(migratedDb.dialerDao().getCallRecordingsList().isEmpty())
    } finally {
      migratedDb.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun `contact groups seed defaults assign multiple groups and delete non destructively`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    composeTestRule.waitForIdle()
    // MainActivity launches DialerViewModel which seeds the 6 default groups into the app database
    // and sets defaultGroupsSeeded=true in DataStore.
    assertEquals(
      listOf("Family", "Friends", "Office", "Business", "Personal", "Emergency"),
      ContactGroupRepository.DEFAULT_GROUPS.map { it.name },
    )
    val liveDao = ADailerDatabase.getInstance(context).dialerDao()
    var liveGroups = liveDao.getContactGroupsList()
    var attempts = 0
    while (liveGroups.size < 6 && attempts < 40) {
      composeTestRule.waitForIdle()
      kotlinx.coroutines.delay(50)
      liveGroups = liveDao.getContactGroupsList()
      attempts++
    }
    assertTrue(
      "Expected 6 seeded groups in liveDao, got ${liveGroups.size}: ${liveGroups.map { it.name }}",
      liveGroups.map { it.name }.containsAll(listOf("Family", "Friends", "Office", "Business", "Personal", "Emergency")),
    )

    val db = Room.inMemoryDatabaseBuilder(context, ADailerDatabase::class.java).allowMainThreadQueries().build()
    val prefsRepo = DialerPreferencesRepository(context)
    val repo = ContactGroupRepository(db.dialerDao(), prefsRepo)
    try {
      val familyId = repo.createGroup("Family", 0xFFDB2777L, "family").getOrThrow()
      val vipGroupId = repo.createGroup("VIP Clients", 0xFF00897BL, "star").getOrThrow()

      val contact =
        ContactItem(
          id = "c10",
          lookupKey = "lk10",
          displayName = "Samira Khan",
          primaryNumber = "+8801712345678",
          allNumbers = listOf(PhoneNumberEntry("+8801712345678", "+8801712345678", "Mobile")),
        )
      repo.setGroupsForContact(contact, setOf(familyId, vipGroupId))
      assertEquals(2, db.dialerDao().getAllGroupMembersList().size)

      repo.deleteGroup(vipGroupId)
      val remainingMembers = db.dialerDao().getAllGroupMembersList()
      assertEquals(1, remainingMembers.size)
      assertEquals(familyId, remainingMembers.first().groupId)
    } finally {
      db.close()
    }
  }

  @Test
  fun `app lock hashes pin verifies disables and gates sections properly`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, ADailerDatabase::class.java).allowMainThreadQueries().build()
    val manager = AppLockManager(db.dialerDao())
    try {
      val invalid = manager.setPinAndEnable("12")
      assertTrue(invalid.isFailure)

      val created = manager.setPinAndEnable("2580")
      assertTrue(created.isSuccess)
      val cfg = db.dialerDao().getAppLockConfig()!!
      assertTrue(cfg.isEnabled)
      assertFalse(cfg.pinHashBase64.contains("2580"))

      manager.lockNow()
      assertTrue(
        AppLockManager.requiresUnlockForSection(AppLockSection.PRIVATE_CONTACTS, cfg, manager.isSessionUnlocked.value)
      )
      assertFalse(manager.verifyAndUnlockWithPin("0000"))
      assertTrue(manager.verifyAndUnlockWithPin("2580"))
      assertFalse(
        AppLockManager.requiresUnlockForSection(AppLockSection.PRIVATE_CONTACTS, cfg, manager.isSessionUnlocked.value)
      )

      val disabled = manager.disableWithPin("2580")
      assertTrue(disabled.isSuccess)
      assertFalse(db.dialerDao().getAppLockConfig()!!.isEnabled)
    } finally {
      db.close()
    }
  }

  @Test
  fun `private contacts encrypt payload and match normalized blind hash across formats`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, ADailerDatabase::class.java).allowMainThreadQueries().build()
    val repo = PrivateContactsRepository(db.dialerDao())
    try {
      repo.createVaultOnlyContact("Secret Agent", "+8801712345678", "Classified")
      val storedEntity = db.dialerDao().getPrivateContactsList().first()
      assertFalse(storedEntity.encryptedPayload.contains("Secret Agent"))
      assertFalse(storedEntity.encryptedPayload.contains("1712345678"))
      assertEquals(
        SecurityCrypto.blindPhoneHash("+8801712345678"),
        SecurityCrypto.blindPhoneHash("01712345678"),
      )

      val decrypted = repo.decryptEntity(storedEntity)
      assertNotNull(decrypted)
      assertEquals("Secret Agent", decrypted!!.displayName)
      assertEquals("+8801712345678", decrypted.phoneNumber)
      assertEquals("Classified", decrypted.note)
    } finally {
      db.close()
    }
  }

  @Test
  fun `backup export inspect preview selective restore duplicate handling and vcf parse work`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, ADailerDatabase::class.java).allowMainThreadQueries().build()
    val prefsRepo = DialerPreferencesRepository(context)
    val systemRepo = DialerSystemRepository(context)
    val backupRepo = BackupRestoreRepository(context, db.dialerDao(), prefsRepo, systemRepo)
    try {
      val dao = db.dialerDao()
      dao.insertFavoriteIfAbsent(
        FavoriteEntity("4155550101", "1", "Alice", "415-555-0101", null, 0)
      )
      val json = backupRepo.buildJsonBackup()
      assertFalse(json.contains("pinHashBase64"))

      val preview = backupRepo.parseBackupPreview(json)
      assertEquals(1, preview.favoritesCount)
      assertEquals(1, preview.duplicateItemsEstimate)

      // Clear and restore selectively
      dao.clearAllFavorites()
      val res = backupRepo.restoreFromPreview(preview, RestoreSelection(includeFavorites = true), null)
      assertTrue(res.isSuccess)
      assertEquals(1, dao.getFavoritesList().size)

      // Reject newer schema version & corrupted JSON
      val futureJson = json.replace("\"schemaVersion\": 2", "\"schemaVersion\": 99")
      val futureErr = runCatching { backupRepo.parseBackupPreview(futureJson) }.exceptionOrNull()
      assertNotNull(futureErr)

      val corruptErr = runCatching { backupRepo.parseBackupPreview("{not-valid") }.exceptionOrNull()
      assertNotNull(corruptErr)

      // VCF roundtrip parse
      val vcf =
        backupRepo.buildVcfExport(
          listOf(
            ContactItem(
              id = "10",
              lookupKey = "k10",
              displayName = "Nadia Karim",
              primaryNumber = "+8801812345678",
              allNumbers = listOf(PhoneNumberEntry("+8801812345678", "+8801812345678", "Mobile")),
            )
          )
        )
      val parsedVcf = backupRepo.parseVcfContacts(vcf)
      assertEquals(1, parsedVcf.size)
      assertEquals("Nadia Karim", parsedVcf.first().first)
      assertEquals("+8801812345678", parsedVcf.first().second.first())
    } finally {
      db.close()
    }
  }
}
