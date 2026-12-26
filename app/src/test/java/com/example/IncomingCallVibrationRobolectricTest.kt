package com.example

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DialerPreferences
import com.example.data.local.DialerPreferencesRepository
import com.example.domain.model.DefaultDialerStatus
import com.example.domain.model.PermissionStatus
import com.example.domain.model.VibrationPattern
import com.example.telecom.CallNotificationManager
import com.example.telecom.CallerAlertContext
import com.example.telecom.IncomingCallAlertController
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IncomingCallVibrationRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `policy respects Normal, Vibrate, Silent, DND, Ongoing Call, and No-Vibrator modes`() {
    val defaultPrefs = DialerPreferences()
    val unknownCaller = CallerAlertContext(isKnownContact = false, isStarredContact = false)
    val starredCaller = CallerAlertContext(isKnownContact = true, isStarredContact = true)

    // 1. Vibrate mode: MUST vibrate WITHOUT ringtone, even when VIBRATE_WHEN_RINGING=0 for Normal mode
    val vibrateMode =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_VIBRATE,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
        dndPolicy = null,
        prefs = defaultPrefs,
        callerContext = unknownCaller,
        hasOngoingNonRingingCall = false,
        hasVibratorHardware = true,
        systemVibrateWhenRingingNormal = false,
        systemRingVibrationIntensityZero = false,
      )
    assertFalse(vibrateMode.shouldRing)
    assertTrue(vibrateMode.shouldVibrate)

    // 2. Normal/Ring mode with vibrate-when-ringing ON -> rings & vibrates
    val normalWithVibrate =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_NORMAL,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
        dndPolicy = null,
        prefs = defaultPrefs,
        callerContext = unknownCaller,
        hasOngoingNonRingingCall = false,
        hasVibratorHardware = true,
        systemVibrateWhenRingingNormal = true,
        systemRingVibrationIntensityZero = false,
      )
    assertTrue(normalWithVibrate.shouldRing)
    assertTrue(normalWithVibrate.shouldVibrate)

    // 3. Normal/Ring mode with system vibrate-when-ringing OFF -> rings only
    val normalNoSystemVibrate =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_NORMAL,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
        dndPolicy = null,
        prefs = defaultPrefs,
        callerContext = unknownCaller,
        hasOngoingNonRingingCall = false,
        hasVibratorHardware = true,
        systemVibrateWhenRingingNormal = false,
        systemRingVibrationIntensityZero = false,
      )
    assertTrue(normalNoSystemVibrate.shouldRing)
    assertFalse(normalNoSystemVibrate.shouldVibrate)

    // 4. Silent mode -> neither ringtone nor vibration
    val silentMode =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_SILENT,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
        dndPolicy = null,
        prefs = defaultPrefs,
        callerContext = unknownCaller,
        hasOngoingNonRingingCall = false,
        hasVibratorHardware = true,
        systemVibrateWhenRingingNormal = true,
        systemRingVibrationIntensityZero = false,
      )
    assertFalse(silentMode.shouldRing)
    assertFalse(silentMode.shouldVibrate)

    // 5. DND Total Silence blocks vibration even in Vibrate mode
    val dndTotalSilence =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_VIBRATE,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_NONE,
        dndPolicy = null,
        prefs = defaultPrefs,
        callerContext = starredCaller,
        hasOngoingNonRingingCall = false,
        hasVibratorHardware = true,
        systemVibrateWhenRingingNormal = true,
        systemRingVibrationIntensityZero = false,
      )
    assertFalse(dndTotalSilence.shouldRing)
    assertFalse(dndTotalSilence.shouldVibrate)

    // 6. DND Priority Only allowing Starred Contacts permits starred caller & blocks unknown
    val priorityStarredPolicy =
      NotificationManager.Policy(
        NotificationManager.Policy.PRIORITY_CATEGORY_CALLS,
        NotificationManager.Policy.PRIORITY_SENDERS_STARRED,
        NotificationManager.Policy.PRIORITY_SENDERS_ANY,
      )
    val dndStarredAllowed =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_VIBRATE,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_PRIORITY,
        dndPolicy = priorityStarredPolicy,
        prefs = defaultPrefs,
        callerContext = starredCaller,
        hasOngoingNonRingingCall = false,
        hasVibratorHardware = true,
        systemVibrateWhenRingingNormal = true,
        systemRingVibrationIntensityZero = false,
      )
    assertFalse(dndStarredAllowed.shouldRing)
    assertTrue(dndStarredAllowed.shouldVibrate)

    val dndUnknownBlocked =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_VIBRATE,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_PRIORITY,
        dndPolicy = priorityStarredPolicy,
        prefs = defaultPrefs,
        callerContext = unknownCaller,
        hasOngoingNonRingingCall = false,
        hasVibratorHardware = true,
        systemVibrateWhenRingingNormal = true,
        systemRingVibrationIntensityZero = false,
      )
    assertFalse(dndUnknownBlocked.shouldRing)
    assertFalse(dndUnknownBlocked.shouldVibrate)

    // 7. User turned off Vibrate in Vibrate Mode -> no vibration
    val prefDisabled =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_VIBRATE,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
        dndPolicy = null,
        prefs = defaultPrefs.copy(vibrateInVibrateModeEnabled = false),
        callerContext = unknownCaller,
        hasOngoingNonRingingCall = false,
        hasVibratorHardware = true,
        systemVibrateWhenRingingNormal = true,
        systemRingVibrationIntensityZero = false,
      )
    assertFalse(prefDisabled.shouldVibrate)

    // 8. Ongoing active call suppresses full incoming alert; no hardware vibrator degrades gracefully
    val duringActiveCall =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_VIBRATE,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
        dndPolicy = null,
        prefs = defaultPrefs,
        callerContext = unknownCaller,
        hasOngoingNonRingingCall = true,
        hasVibratorHardware = true,
        systemVibrateWhenRingingNormal = true,
        systemRingVibrationIntensityZero = false,
      )
    assertFalse(duringActiveCall.shouldRing)
    assertFalse(duringActiveCall.shouldVibrate)

    val noHardware =
      IncomingCallAlertController.evaluateIncomingAlertPolicy(
        ringerMode = AudioManager.RINGER_MODE_VIBRATE,
        interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
        dndPolicy = null,
        prefs = defaultPrefs,
        callerContext = unknownCaller,
        hasOngoingNonRingingCall = false,
        hasVibratorHardware = false,
        systemVibrateWhenRingingNormal = true,
        systemRingVibrationIntensityZero = false,
      )
    assertFalse(noHardware.shouldVibrate)
  }

  @Test
  fun `alert controller vibrates in Vibrate mode, prevents duplicates, and cancels immediately on stop`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE

    val vibrator: Vibrator =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
      }
    shadowOf(vibrator).setHasVibrator(true)

    val controller = IncomingCallAlertController(context)
    val prefs =
      DialerPreferences(
        incomingCallVibrationEnabled = true,
        vibrateInVibrateModeEnabled = true,
        incomingCallVibrationPattern = VibrationPattern.HEARTBEAT,
      )

    val policy =
      controller.startIncomingAlert(
        callToken = "call-1",
        prefs = prefs,
        callerContext = CallerAlertContext(),
        hasOngoingNonRingingCall = false,
      )
    assertFalse(policy.shouldRing)
    assertTrue(policy.shouldVibrate)
    assertTrue(controller.isVibratingNow)
    assertFalse(controller.isRingingNow)
    assertTrue(shadowOf(vibrator).isVibrating)

    // Duplicate call token or overlapping incoming call must not break or start a second loop
    val duplicatePolicy =
      controller.startIncomingAlert(
        callToken = "call-2",
        prefs = prefs,
        callerContext = CallerAlertContext(),
        hasOngoingNonRingingCall = false,
      )
    assertTrue(duplicatePolicy.shouldVibrate)
    assertTrue(shadowOf(vibrator).isVibrating)

    // Stopping alert immediately cancels vibrator (answer/reject/disconnect/destroy)
    controller.stopAlert()
    assertFalse(controller.isAlerting)
    assertFalse(controller.isVibratingNow)
    assertFalse(shadowOf(vibrator).isVibrating)
    assertTrue(shadowOf(vibrator).isCancelled)
  }

  @Test
  fun `incoming call notification channel avoids duplicate sound and vibration`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    CallNotificationManager.ensureChannels(context)
    val nm = context.getSystemService(NotificationManager::class.java)
    val incomingChannel = nm.getNotificationChannel("a_dailer_incoming_calls_v3")
    assertEquals(NotificationManager.IMPORTANCE_HIGH, incomingChannel.importance)
    assertNull(incomingChannel.sound)
    assertFalse(incomingChannel.shouldVibrate())
  }

  @Test
  @Config(sdk = [29])
  fun `alert controller vibrates via legacy Vibrator service on Android 10 API 29`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE

    @Suppress("DEPRECATION")
    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    shadowOf(vibrator).setHasVibrator(true)

    val controller = IncomingCallAlertController(context)
    val policy =
      controller.startIncomingAlert(
        callToken = "api29-call",
        prefs = DialerPreferences(),
        callerContext = CallerAlertContext(),
        hasOngoingNonRingingCall = false,
      )

    assertFalse(policy.shouldRing)
    assertTrue(policy.shouldVibrate)
    assertTrue(controller.isVibratingNow)
    assertTrue(shadowOf(vibrator).isVibrating)

    controller.stopAlert()
    assertFalse(controller.isVibratingNow)
    assertFalse(shadowOf(vibrator).isVibrating)
    assertTrue(shadowOf(vibrator).isCancelled)
  }

  @Test
  fun `vibration preferences persist in DataStore and render in SettingsScreen`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = DialerPreferencesRepository(context)
    repo.setIncomingCallVibrationEnabled(true)
    repo.setVibrateInVibrateModeEnabled(false)
    repo.setIncomingCallVibrationPattern(VibrationPattern.RAPID)

    val loaded = repo.preferencesFlow.first()
    assertTrue(loaded.incomingCallVibrationEnabled)
    assertFalse(loaded.vibrateInVibrateModeEnabled)
    assertEquals(VibrationPattern.RAPID, loaded.incomingCallVibrationPattern)

    var selectedPattern = loaded.incomingCallVibrationPattern
    var previewedPattern: VibrationPattern? = null
    var vibrateModeToggled: Boolean? = null

    composeTestRule.setContent {
      MyApplicationTheme {
        SettingsScreen(
          defaultDialerStatus = DefaultDialerStatus(isDefaultDialer = true),
          preferences = loaded,
          permissionStatus = PermissionStatus(callPhone = true, readCallLog = true, readContacts = true, readPhoneState = true),
          availableAccounts = emptyList(),
          googleAccounts = emptyList(),
          speedDials = emptyList(),
          blockedNumbers = emptyList(),
          onBack = {},
          onRequestDefaultDialer = {},
          onToggleGoogleAccount = {},
          onSelectAllGoogleAccounts = {},
          onDeselectAllGoogleAccounts = {},
          onSourceFilterChange = {},
          onOpenSystemAccountPicker = {},
          onThemeModeChange = {},
          onSortOrderChange = {},
          onFavoritesLayoutChange = {},
          onToggleDialpadTones = {},
          onToggleHaptics = {},
          onToggleConfirmBeforeCall = {},
          onToggleAutoSpeaker = {},
          onSelectAccount = {},
          onRemoveSpeedDial = {},
          onAddBlockedNumber = { _, _ -> },
          onUnblockNumber = { _, _ -> },
          onRequestAllPermissions = {},
          onToggleVibrateInVibrateMode = { vibrateModeToggled = it },
          onSelectVibrationPattern = { selectedPattern = it },
          onPreviewVibrationPattern = { previewedPattern = it },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithTag("settings_lazy_list")
      .performScrollToNode(hasTestTag("vibration_pattern_heartbeat"))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("switch_incoming_vibration").assertIsDisplayed()
    composeTestRule.onNodeWithTag("switch_vibrate_in_vibrate_mode").performClick()
    composeTestRule.onNodeWithTag("vibration_pattern_heartbeat").performClick()
    composeTestRule.onNodeWithTag("test_vibration_pattern_button").performClick()
    composeTestRule.waitForIdle()

    assertEquals(true, vibrateModeToggled)
    assertEquals(VibrationPattern.HEARTBEAT, selectedPattern)
    assertEquals(VibrationPattern.RAPID, previewedPattern)
  }
}
