package com.example

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.backup.BackupRestoreRepository
import com.example.data.backup.DriveTransientException
import com.example.data.backup.DriveUnauthorizedException
import com.example.data.backup.GoogleDriveApiClient
import com.example.data.backup.GoogleDriveBackupRepository
import com.example.data.backup.GoogleDriveBackupScheduler
import com.example.data.contacts.ContactsPaginationRepository
import com.example.data.local.ADailerDatabase
import com.example.data.local.DialerPreferences
import com.example.data.local.DialerPreferencesRepository
import com.example.data.local.FavoriteEntity
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.GoogleDriveBackupFile
import com.example.ui.screens.BackupRestoreScreen
import com.example.ui.theme.MyApplicationTheme
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoogleDriveBackupRobolectricTest {

  @get:Rule val composeRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: ADailerDatabase
  private lateinit var prefsRepo: DialerPreferencesRepository
  private lateinit var mockWebServer: MockWebServer

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, ADailerDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    prefsRepo = DialerPreferencesRepository(context)
    mockWebServer = MockWebServer()
    mockWebServer.start()

    runCatching {
      WorkManager.initialize(
        context,
        Configuration.Builder().setMinimumLoggingLevel(Log.DEBUG).build(),
      )
    }
  }

  @After
  fun tearDown() {
    runCatching { mockWebServer.shutdown() }
    runCatching { db.close() }
  }

  @Test
  fun `drive api client creates folder uploads multipart zip and prunes old snapshots`() = runTest {
    val api = GoogleDriveApiClient(baseUrl = mockWebServer.url("/").toString())

    // 1. Folder lookup -> empty
    mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[]}"""))
    // 2. Folder creation -> folder-123
    mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"folder-123"}"""))
    // 3. Multipart upload -> file-new
    mockWebServer.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """{"id":"file_new_1","name":"adailer_weekly_backup_20261211_2130.zip","modifiedTime":"2026-12-12T05:30:00.000Z","size":"4096"}"""
        )
    )
    // 4. Prune listing -> 3 files, keep 2 -> delete oldest
    mockWebServer.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody(
          """{"files":[
            {"id":"file_new_1","name":"adailer_weekly_backup_20261211_2130.zip","modifiedTime":"2026-12-12T05:30:00.000Z","size":"4096"},
            {"id":"file_mid_2","name":"adailer_weekly_backup_20261204_2130.zip","modifiedTime":"2026-12-05T05:30:00.000Z","size":"3800"},
            {"id":"file_old_3","name":"adailer_weekly_backup_20261127_2130.zip","modifiedTime":"2026-11-28T05:30:00.000Z","size":"3500"}
          ]}"""
        )
    )
    // 5. Delete oldest file
    mockWebServer.enqueue(MockResponse().setResponseCode(204))

    val uploaded =
      api.uploadBackupZip(
        accessToken = "tok_test_123",
        fileName = "adailer_weekly_backup_20261211_2130.zip",
        zipBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04),
      )
    assertEquals("file_new_1", uploaded.id)
    assertEquals(4096L, uploaded.sizeBytes)

    val deletedCount = api.pruneOldBackups(accessToken = "tok_test_123", keepLatestCount = 2)
    assertEquals(1, deletedCount)

    // Verify requests hit expected paths & headers
    val folderSearchReq = mockWebServer.takeRequest()
    assertEquals("Bearer tok_test_123", folderSearchReq.getHeader("Authorization"))
    assertTrue(folderSearchReq.path!!.contains("/drive/v3/files"))

    val folderCreateReq = mockWebServer.takeRequest()
    assertEquals("POST", folderCreateReq.method)
    assertTrue(folderCreateReq.body.readUtf8().contains("A-Dailer Backups"))

    val uploadReq = mockWebServer.takeRequest()
    assertEquals("POST", uploadReq.method)
    assertTrue(uploadReq.path!!.startsWith("/upload/drive/v3/files?uploadType=multipart"))
    assertTrue(uploadReq.getHeader("Content-Type")!!.startsWith("multipart/related; boundary="))
    val uploadBody = uploadReq.body.readUtf8()
    assertTrue(uploadBody.contains("folder-123"))
    assertTrue(uploadBody.contains("adailer_weekly_backup_20261211_2130.zip"))

    mockWebServer.takeRequest() // prune list
    val deleteReq = mockWebServer.takeRequest()
    assertEquals("DELETE", deleteReq.method)
    assertTrue(deleteReq.path!!.endsWith("/drive/v3/files/file_old_3"))
  }

  @Test
  fun `drive api client distinguishes auth error transient error and rejects invalid file ids`() =
    runTest {
      val api = GoogleDriveApiClient(baseUrl = mockWebServer.url("/").toString())

      mockWebServer.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Expired"}}"""))
      var gotAuthError = false
      try {
        api.listBackupFiles("expired_token")
      } catch (_: DriveUnauthorizedException) {
        gotAuthError = true
      }
      assertTrue(gotAuthError)

      mockWebServer.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"message":"Busy"}}"""))
      var gotTransientError = false
      try {
        api.listBackupFiles("good_token")
      } catch (_: DriveTransientException) {
        gotTransientError = true
      }
      assertTrue(gotTransientError)

      var rejectedTraversal = false
      try {
        api.downloadBackupFile("good_token", "../evil/path")
      } catch (_: IllegalArgumentException) {
        rejectedTraversal = true
      }
      assertTrue(rejectedTraversal)
    }

  @Test
  fun `backup repository uploads zip to drive records metadata and restores preview roundtrip`() =
    runTest {
      val dao = db.dialerDao()
      dao.upsertFavorite(
        FavoriteEntity(
          normalizedNumber = "+8801711000111",
          displayName = "Alice Drive",
          phoneNumber = "01711000111",
        )
      )
      prefsRepo.setGoogleDriveIncludeContacts(false)

      val backupRepo =
        BackupRestoreRepository(
          context = context,
          dao = dao,
          prefsRepo = prefsRepo,
          systemRepo = DialerSystemRepository(context),
        )
      val driveApi = GoogleDriveApiClient(baseUrl = mockWebServer.url("/").toString())
      val fixedNow = 1_765_400_000_000L
      val driveRepo =
        GoogleDriveBackupRepository(
          backupRepo = backupRepo,
          contactsRepo = ContactsPaginationRepository(context),
          dao = dao,
          prefsRepo = prefsRepo,
          driveApi = driveApi,
          nowMillisProvider = { fixedNow },
        )

      // Expected sequence: userinfo -> folder search -> folder create -> upload -> list(prune)
      mockWebServer.enqueue(
        MockResponse().setResponseCode(200).setBody("""{"email":"slow01303@gmail.com"}""")
      )
      mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[{"id":"fld_1"}]}"""))
      mockWebServer.enqueue(
        MockResponse()
          .setResponseCode(200)
          .setBody(
            """{"id":"drv_zip_99","name":"adailer_weekly_backup_test.zip","modifiedTime":"2026-12-12T05:30:00.000Z","size":"2048"}"""
          )
      )
      mockWebServer.enqueue(
        MockResponse()
          .setResponseCode(200)
          .setBody("""{"files":[{"id":"drv_zip_99","name":"adailer_weekly_backup_test.zip"}]}""")
      )

      val uploadRes =
        driveRepo.performBackup(accessToken = "tok_abc", triggerLabel = "Weekly Auto")
      assertTrue(uploadRes.isSuccess)

      // Drain those 4 requests & extract uploaded ZIP payload from request #3
      mockWebServer.takeRequest() // userinfo
      mockWebServer.takeRequest() // folder search
      val uploadReq = mockWebServer.takeRequest()
      mockWebServer.takeRequest() // prune list

      val rawMultipart = uploadReq.body.readByteArray()
      val pkIndex =
        (0 until rawMultipart.size - 1).firstOrNull { i ->
          rawMultipart[i] == 0x50.toByte() && rawMultipart[i + 1] == 0x4B.toByte()
        }
      assertNotNull(pkIndex)
      val closingSuffix = "\r\n--adailer_drive_".toByteArray(Charsets.UTF_8)
      var zipEnd = rawMultipart.size
      for (i in (rawMultipart.size - closingSuffix.size) downTo pkIndex!!) {
        var matched = true
        for (j in closingSuffix.indices) {
          if (rawMultipart[i + j] != closingSuffix[j]) {
            matched = false
            break
          }
        }
        if (matched) {
          zipEnd = i
          break
        }
      }
      val pureZipBytes = rawMultipart.copyOfRange(pkIndex, zipEnd)

      val prefsAfter = prefsRepo.preferencesFlow.first()
      assertEquals(fixedNow, prefsAfter.gdriveLastBackupMillis)
      assertEquals("slow01303@gmail.com", prefsAfter.gdriveAccountEmail)
      assertEquals("adailer_weekly_backup_test.zip", prefsAfter.gdriveLastBackupFileName)

      val history = dao.observeBackupHistory().first()
      assertEquals("GDRIVE_ZIP", history.first().backupType)
      assertTrue(history.first().locationLabel.contains("slow01303@gmail.com"))

      // Now test download & inspect from Google Drive
      mockWebServer.enqueue(
        MockResponse().setResponseCode(200).setBody(Buffer().write(pureZipBytes))
      )
      val previewRes =
        driveRepo.downloadAndInspectBackup(
          accessToken = "tok_abc",
          file = GoogleDriveBackupFile("drv_zip_99", "adailer_weekly_backup_test.zip", fixedNow, pureZipBytes.size.toLong()),
        )
      assertTrue("Preview failed: ${previewRes.exceptionOrNull()}", previewRes.isSuccess)
      assertEquals(1, previewRes.getOrThrow().favoritesCount)
    }

  @Test
  fun `weekly scheduler configures 7 day workmanager job wifi constraint and cancels when disabled`() {
    val scheduler = GoogleDriveBackupScheduler(context)

    scheduler.scheduleWeeklyBackup(wifiOnly = true, updateExisting = true)
    val statesWifi = scheduler.getScheduledWorkStates()
    assertEquals(1, statesWifi.size)
    val wifiInfo = statesWifi.first()
    assertEquals(WorkInfo.State.ENQUEUED, wifiInfo.state)
    assertEquals(
      TimeUnit.DAYS.toMillis(7),
      wifiInfo.periodicityInfo?.repeatIntervalMillis,
    )
    assertEquals(NetworkType.UNMETERED, wifiInfo.constraints.requiredNetworkType)

    scheduler.scheduleWeeklyBackup(wifiOnly = false, updateExisting = true)
    val statesAnyNet = scheduler.getScheduledWorkStates()
    assertEquals(NetworkType.CONNECTED, statesAnyNet.first().constraints.requiredNetworkType)

    scheduler.cancelWeeklyBackup()
    val cancelledStates = scheduler.getScheduledWorkStates()
    assertTrue(cancelledStates.isEmpty() || cancelledStates.first().state == WorkInfo.State.CANCELLED)
  }

  @Test
  fun `backup restore screen displays weekly gdrive controls and drive snapshot picker`() {
    var toggledWeekly = false
    var backedUpNow = false
    var selectedSnapshot: GoogleDriveBackupFile? = null

    val sampleDriveFile =
      GoogleDriveBackupFile(
        id = "drv_1",
        name = "adailer_weekly_backup_20261211.zip",
        modifiedTimeMillis = 1_765_400_000_000L,
        sizeBytes = 12_400L,
      )

    composeRule.setContent {
      MyApplicationTheme {
        BackupRestoreScreen(
          isBusy = false,
          backupHistory = emptyList(),
          pendingPreview = null,
          googleAccounts = emptyList(),
          preferences =
            DialerPreferences(
              gdriveAutoBackupEnabled = true,
              gdriveAccountEmail = "slow01303@gmail.com",
              gdriveLastBackupMillis = 1_765_400_000_000L,
              gdriveLastBackupStatus = "Backed up (Weekly Auto)",
            ),
          driveBackups = listOf(sampleDriveFile),
          onToggleGoogleDriveAutoBackup = { toggledWeekly = true },
          onBackupToGoogleDriveNow = { backedUpNow = true },
          onSelectGoogleDriveBackup = { selectedSnapshot = it },
          onExportJson = {},
          onExportZip = {},
          onExportVcf = {},
          onPickRestoreFile = {},
          onConfirmRestore = { _, _ -> },
          onDismissPreview = {},
          onBack = {},
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("gdrive_account_label").assertIsDisplayed()
    composeRule.onNodeWithText("Every 7 Days").assertIsDisplayed()
    composeRule.onNodeWithTag("gdrive_weekly_switch").performScrollTo().performClick()
    composeRule.waitForIdle()
    assertTrue(toggledWeekly)

    composeRule.onNodeWithTag("gdrive_backup_now_button").performScrollTo().performClick()
    composeRule.waitForIdle()
    assertTrue(backedUpNow)

    composeRule.onNodeWithTag("gdrive_restore_button").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("gdrive_backup_item_drv_1").assertIsDisplayed()
    composeRule.onNodeWithTag("gdrive_backup_item_drv_1").performClick()
    composeRule.waitForIdle()
    assertEquals("drv_1", selectedSnapshot?.id)
  }
}
