package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ADailerDatabase
import com.example.data.local.CallRecordingEntity
import com.example.data.local.DialerPreferences
import com.example.data.recordings.CallRecordingPlayer
import com.example.data.recordings.CallRecordingRepository
import com.example.data.recordings.RecordingPlaybackState
import com.example.domain.model.AutoRecordRule
import com.example.telecom.ActiveCallUiState
import com.example.telecom.CallLifecycleState
import com.example.telecom.CallRecorderEngine
import com.example.telecom.CallRecorderManager
import com.example.telecom.CallRecordingUiState
import com.example.telecom.ResolvingCallRecorderEngine
import com.example.ui.incall.InCallScreen
import com.example.ui.screens.CallRecordingsScreen
import com.example.ui.theme.MyApplicationTheme
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CallRecorderRobolectricTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private class FakeCallRecorderEngine : CallRecorderEngine {
    var startedFile: File? = null
    var pauseCount = 0
    var resumeCount = 0
    var stopCalled = false
    var releaseCalled = false

    override fun start(outputFile: File) {
      startedFile = outputFile
      outputFile.parentFile?.mkdirs()
      outputFile.writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x04))
    }

    override fun pause() {
      pauseCount++
    }

    override fun resume() {
      resumeCount++
    }

    override fun stop() {
      stopCalled = true
    }

    override fun release() {
      releaseCalled = true
    }
  }

  @Before
  fun setUp() {
    CallRecorderManager.resetForTesting()
    CallRecorderManager.setEngineFactoryForTesting(null)
  }

  @After
  fun tearDown() {
    CallRecorderManager.resetForTesting()
    CallRecorderManager.setEngineFactoryForTesting(null)
  }

  @Test
  fun `migration 4 to 5 creates call_recordings table and supports CRUD`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "rec_migration_${System.nanoTime()}.db"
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
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
          }
        )
        .build()
    FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()

    val db =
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
      val dao = db.dialerDao()
      assertTrue(dao.getCallRecordingsList().isEmpty())

      val insertedId =
        dao.insertCallRecording(
          CallRecordingEntity(
            contactName = "Tariq Hasan",
            phoneNumber = "+8801712345678",
            normalizedNumber = "+8801712345678",
            callDirection = "INCOMING",
            filePath = "/tmp/fake_rec.m4a",
            durationSeconds = 42L,
            fileSizeBytes = 12345L,
            startedAtMillis = 1_700_000_000_000L,
          )
        )
      assertTrue(insertedId > 0L)

      dao.updateCallRecordingStarred(insertedId, true)
      dao.updateCallRecordingNotes(insertedId, "Follow up next week")

      val stored = dao.getCallRecordingById(insertedId)!!
      assertTrue(stored.isStarred)
      assertEquals("Follow up next week", stored.notes)
      assertEquals("Tariq Hasan", stored.contactName)

      dao.deleteCallRecording(insertedId)
      assertNull(dao.getCallRecordingById(insertedId))
    } finally {
      db.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun `auto record rules filter correctly across all, unknown only, and contacts only`() {
    val allPrefs = DialerPreferences(autoRecordCalls = true, autoRecordRule = AutoRecordRule.ALL_CALLS)
    assertTrue(CallRecorderManager.shouldAutoRecord(allPrefs, isKnownContact = false, isPrivateCaller = false))
    assertTrue(CallRecorderManager.shouldAutoRecord(allPrefs, isKnownContact = true, isPrivateCaller = false))

    val unknownOnly =
      DialerPreferences(autoRecordCalls = true, autoRecordRule = AutoRecordRule.UNKNOWN_ONLY)
    assertTrue(CallRecorderManager.shouldAutoRecord(unknownOnly, isKnownContact = false, isPrivateCaller = false))
    assertFalse(CallRecorderManager.shouldAutoRecord(unknownOnly, isKnownContact = true, isPrivateCaller = false))
    assertFalse(CallRecorderManager.shouldAutoRecord(unknownOnly, isKnownContact = false, isPrivateCaller = true))

    val contactsOnly =
      DialerPreferences(autoRecordCalls = true, autoRecordRule = AutoRecordRule.CONTACTS_ONLY)
    assertFalse(CallRecorderManager.shouldAutoRecord(contactsOnly, isKnownContact = false, isPrivateCaller = false))
    assertTrue(CallRecorderManager.shouldAutoRecord(contactsOnly, isKnownContact = true, isPrivateCaller = false))
    assertTrue(CallRecorderManager.shouldAutoRecord(contactsOnly, isKnownContact = false, isPrivateCaller = true))

    val disabled = DialerPreferences(autoRecordCalls = false, autoRecordRule = AutoRecordRule.ALL_CALLS)
    assertFalse(CallRecorderManager.shouldAutoRecord(disabled, isKnownContact = true, isPrivateCaller = false))
  }

  @Test
  fun `recorder manager enforces mic permission, records, pauses, saves entity, and deletes file`() =
    runBlocking {
      val app = ApplicationProvider.getApplicationContext<Application>()
      val shadowApp = Shadows.shadowOf(app)
      shadowApp.denyPermissions(Manifest.permission.RECORD_AUDIO)

      val fakeEngine = FakeCallRecorderEngine()
      CallRecorderManager.setEngineFactoryForTesting { fakeEngine }

      val deniedStart =
        CallRecorderManager.startRecording(
          context = app,
          callerName = "Ayesha",
          callerNumber = "+8801811223344",
          callDirection = "OUTGOING",
        )
      assertFalse(deniedStart)
      assertNotNull(CallRecorderManager.recordingState.value.errorMessage)
      assertFalse(CallRecorderManager.recordingState.value.isRecording)

      shadowApp.grantPermissions(Manifest.permission.RECORD_AUDIO)
      val started =
        CallRecorderManager.startRecording(
          context = app,
          callerName = "Ayesha",
          callerNumber = "+8801811223344",
          callDirection = "OUTGOING",
        )
      assertTrue(started)
      assertTrue(CallRecorderManager.recordingState.value.isRecording)
      assertFalse(CallRecorderManager.recordingState.value.isPaused)
      assertNotNull(fakeEngine.startedFile)
      assertTrue(fakeEngine.startedFile!!.exists())

      CallRecorderManager.togglePauseResume()
      assertEquals(1, fakeEngine.pauseCount)
      assertTrue(CallRecorderManager.recordingState.value.isPaused)

      CallRecorderManager.togglePauseResume()
      assertEquals(1, fakeEngine.resumeCount)
      assertFalse(CallRecorderManager.recordingState.value.isPaused)

      val saved = CallRecorderManager.stopRecordingAndSave(app)
      assertNotNull(saved)
      assertTrue(fakeEngine.stopCalled)
      assertTrue(fakeEngine.releaseCalled)
      assertFalse(CallRecorderManager.recordingState.value.isRecording)
      assertEquals("Ayesha", saved!!.contactName)
      assertEquals("OUTGOING", saved.callDirection)
      assertTrue(File(saved.filePath).exists())

      val dao = ADailerDatabase.getInstance(app).dialerDao()
      val repo = CallRecordingRepository(app, dao)
      assertNotNull(dao.getCallRecordingById(saved.id))

      repo.deleteRecording(saved)
      assertNull(dao.getCallRecordingById(saved.id))
      assertFalse(File(saved.filePath).exists())
    }

  @Test
  fun `incall screen renders record and pause controls with live REC badge`() {
    var recordClicks = 0
    var pauseClicks = 0

    composeTestRule.setContent {
      MyApplicationTheme {
        InCallScreen(
          callState =
            ActiveCallUiState(
              callerName = "Nadia Karim",
              callerNumber = "+8801712345678",
              state = CallLifecycleState.ACTIVE,
            ),
          recordingState =
            CallRecordingUiState(
              isRecording = true,
              isPaused = false,
              elapsedSeconds = 65L,
            ),
          onAnswer = {},
          onDecline = {},
          onDisconnect = {},
          onToggleMute = {},
          onToggleSpeaker = {},
          onToggleBluetooth = {},
          onToggleHold = {},
          onDtmfDigit = {},
          onToggleRecord = { recordClicks++ },
          onToggleRecordPause = { pauseClicks++ },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("incall_recording_badge").assertIsDisplayed()
    composeTestRule.onNodeWithText("REC 01:05").assertIsDisplayed()
    composeTestRule.onNodeWithTag("incall_record_button").performClick()
    composeTestRule.onNodeWithTag("incall_record_pause_button").performClick()
    assertEquals(1, recordClicks)
    assertEquals(1, pauseClicks)
  }

  @Test
  fun `call recordings screen searches, filters starred, and confirms delete`() {
    val rec1 =
      CallRecordingEntity(
        id = 1L,
        contactName = "Farhan Ahmed",
        phoneNumber = "+8801711000111",
        normalizedNumber = "+8801711000111",
        callDirection = "INCOMING",
        filePath = "/tmp/one.m4a",
        durationSeconds = 35L,
        fileSizeBytes = 10240L,
        startedAtMillis = System.currentTimeMillis() - 60_000L,
        isStarred = true,
        notes = "Project update",
      )
    val rec2 =
      CallRecordingEntity(
        id = 2L,
        contactName = "Sadia Noor",
        phoneNumber = "+8801911222333",
        normalizedNumber = "+8801911222333",
        callDirection = "OUTGOING",
        filePath = "/tmp/two.m4a",
        durationSeconds = 80L,
        fileSizeBytes = 20480L,
        startedAtMillis = System.currentTimeMillis() - 120_000L,
        isStarred = false,
      )
    var deletedId: Long? = null

    composeTestRule.setContent {
      MyApplicationTheme {
        CallRecordingsScreen(
          recordings = listOf(rec1, rec2),
          playbackState = RecordingPlaybackState(playingRecordingId = 1L, isPlaying = false, durationMillis = 35_000L),
          autoRecordEnabled = true,
          hasRecordAudioPermission = true,
          onTogglePlayPause = {},
          onSeekTo = {},
          onCycleSpeed = {},
          onStopPlayback = {},
          onToggleStarred = {},
          onUpdateNotes = { _, _ -> },
          onDeleteRecording = { deletedId = it.id },
          onShareRecording = {},
          onCallBack = { _, _ -> },
          onRequestRecordAudioPermission = {},
          onOpenSettings = {},
          onBack = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Farhan Ahmed").assertIsDisplayed()

    composeTestRule.onNodeWithTag("recordings_filter_starred").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Farhan Ahmed").assertIsDisplayed()
    composeTestRule.onNodeWithText("Sadia Noor").assertDoesNotExist()

    composeTestRule.onNodeWithTag("recordings_filter_all").performClick()
    composeTestRule.onNodeWithTag("recordings_search_input").performTextInput("Sadia")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Sadia Noor").assertIsDisplayed()

    composeTestRule.onNodeWithTag("recording_delete_2").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("confirm_delete_recording_button").performClick()
    assertEquals(2L, deletedId)
  }

  @Test
  fun `empty or failed recording is discarded without inserting corrupt entry`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    Shadows.shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)

    var createdFile: File? = null
    CallRecorderManager.setEngineFactoryForTesting {
      object : ResolvingCallRecorderEngine {
        override fun actualOutputFile(): File? = createdFile

        override fun didStopCleanly(): Boolean = false

        override fun minimumValidBytes(): Long = 128L

        override fun start(outputFile: File) {
          outputFile.parentFile?.mkdirs()
          outputFile.writeBytes(byteArrayOf(0x00, 0x01))
          createdFile = outputFile
        }

        override fun pause() = Unit

        override fun resume() = Unit

        override fun stop() = Unit

        override fun release() = Unit
      }
    }

    assertTrue(
      CallRecorderManager.startRecording(
        context = app,
        callerName = "Corrupt Check",
        callerNumber = "+8801700000000",
      )
    )
    val saved = CallRecorderManager.stopRecordingAndSave(app)
    assertNull(saved)
    assertNotNull(createdFile)
    assertFalse(createdFile!!.exists())
  }

  @Test
  fun `recording player validates missing files, plays wav files, seeks, and cycles speed`() =
    runBlocking {
      val app = ApplicationProvider.getApplicationContext<Application>()
      val player = CallRecordingPlayer(app, Dispatchers.Main.immediate)

      val missingRec =
        CallRecordingEntity(
          id = 91L,
          contactName = "Missing",
          phoneNumber = "123",
          normalizedNumber = "123",
          callDirection = "INCOMING",
          filePath = File(app.cacheDir, "does_not_exist_${System.nanoTime()}.wav").absolutePath,
          durationSeconds = 5L,
          fileSizeBytes = 100L,
          startedAtMillis = System.currentTimeMillis(),
        )

      player.togglePlayPause(missingRec)
      ShadowLooper.idleMainLooper()
      assertFalse(player.state.value.isPlaying)
      assertNotNull(player.state.value.errorMessage)
      player.clearError()
      assertNull(player.state.value.errorMessage)

      val wavFile = File(app.cacheDir, "test_playback_${System.nanoTime()}.wav")
      try {
        wavFile.writeBytes(createMinimalWavBytes(durationMs = 4000))
        ShadowMediaPlayer.addMediaInfo(
          DataSource.toDataSource(wavFile.absolutePath),
          ShadowMediaPlayer.MediaInfo(4000, 0),
        )
        // Also ensure fd-based DataSource in Robolectric resolves cleanly when needed
        val validRec =
          CallRecordingEntity(
            id = 92L,
            contactName = "Valid Audio",
            phoneNumber = "+8801712345678",
            normalizedNumber = "+8801712345678",
            callDirection = "INCOMING",
            filePath = wavFile.absolutePath,
            durationSeconds = 4L,
            fileSizeBytes = wavFile.length(),
            startedAtMillis = System.currentTimeMillis(),
          )

        player.togglePlayPause(validRec)
        ShadowLooper.idleMainLooper()

        assertEquals(92L, player.state.value.playingRecordingId)
        assertTrue(player.state.value.isPlaying)
        assertNull(player.state.value.errorMessage)

        player.seekTo(1500L)
        assertEquals(1500L, player.state.value.positionMillis)

        player.skipBy(1000L)
        assertEquals(2500L, player.state.value.positionMillis)

        player.cycleSpeed()
        assertEquals(1.5f, player.state.value.playbackSpeed)
        player.cycleSpeed()
        assertEquals(2f, player.state.value.playbackSpeed)
        player.cycleSpeed()
        assertEquals(1f, player.state.value.playbackSpeed)

        player.stop()
        assertNull(player.state.value.playingRecordingId)
        assertFalse(player.state.value.isPlaying)
      } finally {
        wavFile.delete()
      }
    }

  @Test
  fun `call recordings screen shows sticky now playing bar and dismissible error banner`() {
    val rec =
      CallRecordingEntity(
        id = 11L,
        contactName = "Nabil Rahman",
        phoneNumber = "+8801712345678",
        normalizedNumber = "+8801712345678",
        callDirection = "INCOMING",
        filePath = "/tmp/nabil.m4a",
        durationSeconds = 45L,
        fileSizeBytes = 16000L,
        startedAtMillis = System.currentTimeMillis(),
      )
    var dismissedError = false
    var skippedDelta: Long? = null

    composeTestRule.setContent {
      MyApplicationTheme {
        CallRecordingsScreen(
          recordings = listOf(rec),
          playbackState =
            RecordingPlaybackState(
              playingRecordingId = 11L,
              currentTitle = "Nabil Rahman",
              isPlaying = true,
              positionMillis = 12_000L,
              durationMillis = 45_000L,
              errorMessage = "Audio file is missing or empty.",
            ),
          autoRecordEnabled = false,
          hasRecordAudioPermission = true,
          onTogglePlayPause = {},
          onSeekTo = {},
          onSkipBy = { skippedDelta = it },
          onCycleSpeed = {},
          onStopPlayback = {},
          onDismissPlaybackError = { dismissedError = true },
          onToggleStarred = {},
          onUpdateNotes = { _, _ -> },
          onDeleteRecording = {},
          onShareRecording = {},
          onCallBack = { _, _ -> },
          onRequestRecordAudioPermission = {},
          onOpenSettings = {},
          onBack = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("recordings_now_playing_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("recordings_playback_error_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("now_playing_forward10").performClick()
    composeTestRule.onNodeWithTag("recordings_dismiss_error_button").performClick()
    assertEquals(10_000L, skippedDelta)
    assertTrue(dismissedError)
  }

  private fun createMinimalWavBytes(durationMs: Int): ByteArray {
    val sampleRate = 8000
    val numSamples = (sampleRate * durationMs) / 1000
    val dataSize = numSamples * 2
    val buffer = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
    buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
    buffer.putInt(36 + dataSize)
    buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
    buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
    buffer.putInt(16)
    buffer.putShort(1)
    buffer.putShort(1)
    buffer.putInt(sampleRate)
    buffer.putInt(sampleRate * 2)
    buffer.putShort(2)
    buffer.putShort(16)
    buffer.put("data".toByteArray(Charsets.US_ASCII))
    buffer.putInt(dataSize)
    return buffer.array()
  }
}
