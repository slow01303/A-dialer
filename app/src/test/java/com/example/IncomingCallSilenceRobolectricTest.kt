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
}
