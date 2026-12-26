package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.CallLog
import android.telecom.TelecomManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ADailerDatabase
import com.example.data.privatecontacts.PrivateContactsRepository
import com.example.data.system.DialerSystemRepository
import com.example.telecom.CallNotificationActionReceiver
import com.example.telecom.CallNotificationManager
import com.example.telecom.MissedCallNotificationReceiver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class MissedCallNotificationRobolectricTest {

  @get:Rule val composeTestRule = createEmptyComposeRule()

  @Test
  fun `manifest registers missed call receiver and call log view filter on MainActivity`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pm = context.packageManager

    val receiverMatches =
      pm.queryBroadcastReceivers(
        Intent(TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION).setPackage(context.packageName),
        0,
      )
    assertTrue(
      "Expected MissedCallNotificationReceiver to handle ACTION_SHOW_MISSED_CALLS_NOTIFICATION",
      receiverMatches.any { it.activityInfo.name == MissedCallNotificationReceiver::class.java.name },
    )

    val viewCallLogIntent =
      Intent(Intent.ACTION_VIEW)
        .setType(CallLog.Calls.CONTENT_TYPE)
        .setPackage(context.packageName)
    val activityMatches = pm.queryIntentActivities(viewCallLogIntent, 0)
    assertTrue(
      "Expected MainActivity to handle vnd.android.cursor.dir/calls VIEW intents",
      activityMatches.any { it.activityInfo.name == MainActivity::class.java.name },
    )
  }

  @Test
  fun `missed call broadcast posts notification targeting MainActivity and cancels on zero count`() =
    runBlocking {
      val app = ApplicationProvider.getApplicationContext<Application>()
      shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
      val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

      val receiver = MissedCallNotificationReceiver()
      receiver.onReceive(
        app,
        Intent(TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION).apply {
          putExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 1)
          putExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER, "+14155550199")
        },
      )

      var posted: Notification? = null
      repeat(100) {
        shadowOf(app.mainLooper).idle()
        posted = shadowOf(nm).getNotification(CallNotificationManager.MISSED_CALL_NOTIFICATION_ID)
        if (posted != null) return@repeat
        kotlinx.coroutines.delay(50)
      }

      val notif = posted
      assertNotNull("Expected missed call notification to be posted", notif)
      assertEquals("Missed call", notif!!.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())

      val contentIntent = shadowOf(notif.contentIntent).savedIntent
      assertEquals(contextPackage(app), contentIntent.component?.packageName)
      assertEquals(MainActivity::class.java.name, contentIntent.component?.className)
      assertEquals(DialerSystemRepository.ACTION_OPEN_MISSED_CALLS, contentIntent.action)

      val deleteIntent = shadowOf(notif.deleteIntent).savedIntent
      assertEquals(CallNotificationActionReceiver::class.java.name, deleteIntent.component?.className)
      assertEquals(CallNotificationManager.ACTION_DISMISS_MISSED_CALLS, deleteIntent.action)

      // Telecom sends count=0 to clear the notification when calls are marked seen
      receiver.onReceive(
        app,
        Intent(TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION).apply {
          putExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        },
      )
      repeat(100) {
        shadowOf(app.mainLooper).idle()
        if (shadowOf(nm).getNotification(CallNotificationManager.MISSED_CALL_NOTIFICATION_ID) == null) {
          return@repeat
        }
        kotlinx.coroutines.delay(50)
      }
      assertNull(shadowOf(nm).getNotification(CallNotificationManager.MISSED_CALL_NOTIFICATION_ID))
    }

  @Test
  fun `missed call notification masks private callers and hides callback action`() = runBlocking {
    val app = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val dao = ADailerDatabase.getInstance(app).dialerDao()
    PrivateContactsRepository(dao).createVaultOnlyContact("Secret Caller", "+14155550177", "")

    CallNotificationManager.handleMissedCallsBroadcast(
      context = app,
      countExtra = 1,
      phoneExtra = "+14155550177",
    )

    val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val notif = shadowOf(nm).getNotification(CallNotificationManager.MISSED_CALL_NOTIFICATION_ID)
    assertNotNull(notif)
    assertEquals("Private Contact", notif!!.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
    assertEquals(Notification.VISIBILITY_PRIVATE, notif.visibility)
    assertTrue("Expected no Call Back action for private caller", notif.actions.isNullOrEmpty())
  }

  @Test
  fun `launching MainActivity from missed call notification or call log view intent opens Recents Missed tab`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val missedViewIntent =
      Intent(context, MainActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        type = CallLog.Calls.CONTENT_TYPE
        putExtra(CallLog.Calls.EXTRA_CALL_TYPE_FILTER, CallLog.Calls.MISSED_TYPE)
      }

    ActivityScenario.launch<MainActivity>(missedViewIntent).use {
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("recents_search_input").assertIsDisplayed()
      composeTestRule.onNodeWithTag("nav_tab_recents").assertIsSelected()
      composeTestRule.onNodeWithTag("recents_filter_missed").assertIsDisplayed().assertIsSelected()
    }

    val openMissedIntent =
      Intent(context, MainActivity::class.java).apply {
        action = DialerSystemRepository.ACTION_OPEN_MISSED_CALLS
      }

    ActivityScenario.launch<MainActivity>(openMissedIntent).use {
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("recents_search_input").assertIsDisplayed()
      composeTestRule.onNodeWithTag("nav_tab_recents").assertIsSelected()
      composeTestRule.onNodeWithTag("recents_filter_missed").assertIsDisplayed().assertIsSelected()
    }
  }

  private fun contextPackage(context: Context): String = context.packageName
}
