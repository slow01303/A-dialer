package com.example

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DialerPreferences
import com.example.telecom.ActiveCallUiState
import com.example.telecom.CallLifecycleState
import com.example.telecom.CallNotificationManager
import com.example.telecom.CallerAlertContext
import com.example.telecom.IncomingCallAlertController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IncomingCallSilenceRobolectricTest {

  @Test
  fun `silencing one incoming call keeps only that call silent and allows future calls to alert`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(AudioManager::class.java)
    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL

    val notificationManager = context.getSystemService(NotificationManager::class.java)
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)

    val controller = IncomingCallAlertController(context)
    val prefs = DialerPreferences()
    val caller = CallerAlertContext(isKnownContact = true, isStarredContact = false)

    try {
      // First call arrives
      val initialPolicy = controller.startIncomingAlert("call_1", prefs, caller)
      assertTrue(initialPolicy.shouldRing)
      assertFalse(controller.isCallSilenced("call_1"))

      // User presses any hardware button -> silence only call_1
      assertTrue(controller.silenceCall("call_1"))
      assertTrue(controller.isCallSilenced("call_1"))

      // Re-evaluating alert for the SAME call must remain silenced
      val retrySameCall = controller.startIncomingAlert("call_1", prefs, caller)
      assertFalse(retrySameCall.shouldRing)
      assertFalse(retrySameCall.shouldVibrate)

      // A DIFFERENT incoming call must NOT be silenced
      assertFalse(controller.isCallSilenced("call_2"))
      val secondCallPolicy = controller.startIncomingAlert("call_2", prefs, caller)
      assertTrue(secondCallPolicy.shouldRing)

      // System ringer mode was never mutated
      assertEquals(AudioManager.RINGER_MODE_NORMAL, audioManager.ringerMode)

      // Stopping call_1 clears its silenced state cleanly
      controller.stopAlert("call_1")
      assertFalse(controller.isCallSilenced("call_1"))
    } finally {
      controller.release()
    }
  }

  @Test
  fun `incoming call notification shows Silence action until ringer is silenced`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val nm = context.getSystemService(NotificationManager::class.java)

    val ringingState =
      ActiveCallUiState(
        state = CallLifecycleState.RINGING,
        callerName = "Jordan",
        callerNumber = "+15551234567",
        isRingerSilenced = false,
      )
    CallNotificationManager.showOrUpdateCallNotification(context, ringingState)

    val activeUnsilenced = shadowOf(nm).allNotifications.firstOrNull { it.actions != null }
    assertNotNull(activeUnsilenced)
    assertTrue(
      activeUnsilenced!!.actions.any {
        it.title?.toString() == context.getString(R.string.action_silence)
      }
    )

    CallNotificationManager.showOrUpdateCallNotification(
      context,
      ringingState.copy(isRingerSilenced = true),
    )

    val activeSilenced = shadowOf(nm).allNotifications.firstOrNull { it.actions != null }
    assertNotNull(activeSilenced)
    assertFalse(
      activeSilenced!!.actions.any {
        it.title?.toString() == context.getString(R.string.action_silence)
      }
    )
    assertTrue(
      activeSilenced.extras
        .getCharSequence(android.app.Notification.EXTRA_TEXT)
        ?.toString()
        ?.startsWith("Ringer silenced") == true
    )

    CallNotificationManager.cancelCallNotification(context)
  }

  @Test
  fun `hardware screen off broadcast silences active incoming call via external callback`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(AudioManager::class.java)
    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL

    val notificationManager = context.getSystemService(NotificationManager::class.java)
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)

    var callbackCount = 0
    val controller = IncomingCallAlertController(context) { callbackCount++ }
    try {
      controller.startIncomingAlert(
        callToken = "call_hw_power",
        prefs = DialerPreferences(),
        callerContext = CallerAlertContext(isKnownContact = true),
      )
      assertFalse(controller.isCallSilenced("call_hw_power"))

      context.sendBroadcast(android.content.Intent(android.content.Intent.ACTION_SCREEN_OFF))
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

      assertTrue(controller.isCallSilenced("call_hw_power"))
      assertEquals(1, callbackCount)
    } finally {
      controller.release()
    }
  }

  @Test
  fun `volume change broadcast silences ringing call for ring stream but ignores alarm stream`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(AudioManager::class.java)
    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL

    val notificationManager = context.getSystemService(NotificationManager::class.java)
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)

    var callbackCount = 0
    val controller = IncomingCallAlertController(context) { callbackCount++ }
    try {
      controller.startIncomingAlert(
        callToken = "call_hw_vol",
        prefs = DialerPreferences(),
        callerContext = CallerAlertContext(isKnownContact = true),
      )

      // Advance past the 150ms sticky-broadcast guard window
      org.robolectric.shadows.ShadowSystemClock.advanceBy(
        java.time.Duration.ofMillis(250)
      )

      // Unrelated alarm stream should NOT silence the incoming call
      context.sendBroadcast(
        android.content.Intent(IncomingCallAlertController.ACTION_VOLUME_CHANGED).apply {
          putExtra(IncomingCallAlertController.EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_ALARM)
        }
      )
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      assertFalse(controller.isCallSilenced("call_hw_vol"))
      assertEquals(0, callbackCount)

      // Ring stream volume button press MUST silence the incoming call immediately
      context.sendBroadcast(
        android.content.Intent(IncomingCallAlertController.ACTION_VOLUME_CHANGED).apply {
          putExtra(IncomingCallAlertController.EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_RING)
        }
      )
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
      assertTrue(controller.isCallSilenced("call_hw_vol"))
      assertEquals(1, callbackCount)
    } finally {
      controller.release()
    }
  }

  @Test
  fun `immediate volume change with distinct prev and new values silences without guard delay`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(AudioManager::class.java)
    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL

    val notificationManager = context.getSystemService(NotificationManager::class.java)
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)

    var callbackCount = 0
    val controller = IncomingCallAlertController(context) { callbackCount++ }
    try {
      controller.startIncomingAlert(
        callToken = "call_hw_vol_instant",
        prefs = DialerPreferences(),
        callerContext = CallerAlertContext(isKnownContact = true),
      )

      // No clock advance: genuine volume change (prev=5 -> new=4) MUST silence immediately.
      context.sendBroadcast(
        android.content.Intent(IncomingCallAlertController.ACTION_VOLUME_CHANGED).apply {
          putExtra(IncomingCallAlertController.EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_RING)
          putExtra(IncomingCallAlertController.EXTRA_PREV_VOLUME_STREAM_VALUE, 5)
          putExtra(IncomingCallAlertController.EXTRA_VOLUME_STREAM_VALUE, 4)
        }
      )
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

      assertTrue(controller.isCallSilenced("call_hw_vol_instant"))
      assertEquals(1, callbackCount)
    } finally {
      controller.release()
    }
  }

  @Test
  fun `settings volume observer silences ringing call when AudioService skips broadcast`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(AudioManager::class.java)
    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
    val initialVol = audioManager.getStreamVolume(AudioManager.STREAM_RING)
    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(2)
    if (initialVol == 0) {
      audioManager.setStreamVolume(AudioManager.STREAM_RING, maxVol, 0)
    }
    val beforeVol = audioManager.getStreamVolume(AudioManager.STREAM_RING)
    val nextVol = if (beforeVol > 1) beforeVol - 1 else beforeVol + 1

    val notificationManager = context.getSystemService(NotificationManager::class.java)
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)

    var callbackCount = 0
    val controller = IncomingCallAlertController(context) { callbackCount++ }
    try {
      controller.startIncomingAlert(
        callToken = "call_hw_vol_observer",
        prefs = DialerPreferences(),
        callerContext = CallerAlertContext(isKnownContact = true),
      )
      assertFalse(controller.isCallSilenced("call_hw_vol_observer"))

      audioManager.setStreamVolume(AudioManager.STREAM_RING, nextVol, 0)
      context.contentResolver.notifyChange(android.provider.Settings.System.CONTENT_URI, null)
      org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

      assertTrue(controller.isCallSilenced("call_hw_vol_observer"))
      assertEquals(1, callbackCount)
    } finally {
      audioManager.setStreamVolume(AudioManager.STREAM_RING, beforeVol, 0)
      controller.release()
    }
  }

  @Test
  fun `InCallActivity dispatchKeyEvent consumes volume down and silences ringing call`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val audioManager = context.getSystemService(AudioManager::class.java)
    audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
    val notificationManager = context.getSystemService(NotificationManager::class.java)
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)

    val callStateField =
      com.example.telecom.CallManager::class.java.getDeclaredField("_callState").apply {
        isAccessible = true
      }
    @Suppress("UNCHECKED_CAST")
    val callStateFlow =
      callStateField.get(com.example.telecom.CallManager)
        as kotlinx.coroutines.flow.MutableStateFlow<ActiveCallUiState?>
    val previousState = callStateFlow.value
    callStateFlow.value =
      ActiveCallUiState(
        state = CallLifecycleState.RINGING,
        callerName = "Taylor",
        callerNumber = "+15559876543",
        isRingerSilenced = false,
      )
    val activityController =
      org.robolectric.Robolectric.buildActivity(com.example.ui.incall.InCallActivity::class.java)
        .create()
    try {
      val consumedDown =
        activityController.get().dispatchKeyEvent(
          android.view.KeyEvent(
            android.view.KeyEvent.ACTION_DOWN,
            android.view.KeyEvent.KEYCODE_VOLUME_DOWN,
          )
        )
      val consumedUp =
        activityController.get().dispatchKeyEvent(
          android.view.KeyEvent(
            android.view.KeyEvent.ACTION_UP,
            android.view.KeyEvent.KEYCODE_VOLUME_DOWN,
          )
        )

      assertTrue(consumedDown)
      assertTrue(consumedUp)
      assertTrue(com.example.telecom.CallManager.callState.value?.isRingerSilenced == true)
    } finally {
      callStateFlow.value = previousState
      activityController.destroy()
    }
  }
}
