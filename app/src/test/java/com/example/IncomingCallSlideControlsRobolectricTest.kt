package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import com.example.telecom.ActiveCallUiState
import com.example.telecom.CallLifecycleState
import com.example.ui.incall.InCallScreen
import com.example.ui.theme.MyApplicationTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IncomingCallSlideControlsRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun createTestPhotoUri(context: Context): Pair<File, Uri> {
    val file = File(context.cacheDir, "incoming_caller_photo_test.png")
    val bmp = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    try {
      bmp.eraseColor(Color.rgb(59, 130, 246))
      FileOutputStream(file).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 100, fos) }
    } finally {
      bmp.recycle()
    }
    return file to Uri.fromFile(file)
  }

  private fun ringingState(photoUri: String? = null) =
    ActiveCallUiState(
      callerName = "Sara Ahmed",
      callerNumber = "+8801712345678",
      callerPhotoUri = photoUri,
      state = CallLifecycleState.RINGING,
    )

  @Test
  fun `incoming call renders animated photo backdrop, pulsing avatar, and directional slider tracks`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (photoFile, photoUri) = createTestPhotoUri(context)
    try {
      composeTestRule.setContent {
        MyApplicationTheme {
          InCallScreen(
            callState = ringingState(photoUri.toString()),
            onAnswer = {},
            onDecline = {},
            onDisconnect = {},
            onToggleMute = {},
            onToggleSpeaker = {},
            onToggleBluetooth = {},
            onToggleHold = {},
            onDtmfDigit = {},
          )
        }
      }

      composeTestRule.onNodeWithTag("incall_backdrop_photo_layer").assertIsDisplayed()
      composeTestRule.onNodeWithTag("incall_caller_avatar").assertIsDisplayed()
      composeTestRule.onNodeWithTag("incall_answer_slider").assertIsDisplayed()
      composeTestRule.onNodeWithTag("incall_answer_thumb").assertIsDisplayed()
      composeTestRule.onNodeWithTag("incall_decline_slider").assertIsDisplayed()
      composeTestRule.onNodeWithTag("incall_decline_thumb").assertIsDisplayed()
      composeTestRule.onNodeWithText("Slide right to answer").assertIsDisplayed()
      composeTestRule.onNodeWithText("Slide left to decline").assertIsDisplayed()

      val answerSliderBounds =
        composeTestRule.onNodeWithTag("incall_answer_slider").getUnclippedBoundsInRoot()
      val answerThumbBounds =
        composeTestRule.onNodeWithTag("incall_answer_thumb").getUnclippedBoundsInRoot()
      val declineSliderBounds =
        composeTestRule.onNodeWithTag("incall_decline_slider").getUnclippedBoundsInRoot()
      val declineThumbBounds =
        composeTestRule.onNodeWithTag("incall_decline_thumb").getUnclippedBoundsInRoot()

      val answerSliderMid = (answerSliderBounds.left + answerSliderBounds.right) / 2f
      val answerThumbMid = (answerThumbBounds.left + answerThumbBounds.right) / 2f
      assertTrue("Answer thumb should start on the left side", answerThumbMid < answerSliderMid)

      val declineSliderMid = (declineSliderBounds.left + declineSliderBounds.right) / 2f
      val declineThumbMid = (declineThumbBounds.left + declineThumbBounds.right) / 2f
      assertTrue("Decline thumb should start on the right side", declineThumbMid > declineSliderMid)
    } finally {
      photoFile.delete()
    }
  }

  @Test
  fun `sliding left to right answers call and wrong direction does not`() {
    var answered = false
    var declined = false

    composeTestRule.setContent {
      MyApplicationTheme {
        InCallScreen(
          callState = ringingState(),
          onAnswer = { answered = true },
          onDecline = { declined = true },
          onDisconnect = {},
          onToggleMute = {},
          onToggleSpeaker = {},
          onToggleBluetooth = {},
          onToggleHold = {},
          onDtmfDigit = {},
        )
      }
    }

    // Wrong direction (right to left) on answer slider must NOT answer
    composeTestRule.onNodeWithTag("incall_answer_slider").performTouchInput { swipeLeft() }
    composeTestRule.waitForIdle()
    assertFalse(answered)
    assertFalse(declined)

    // Short incomplete drag (25% width) must snap back without answering
    composeTestRule.onNodeWithTag("incall_answer_slider").performTouchInput {
      down(Offset(width * 0.1f, centerY))
      moveBy(Offset(width * 0.25f, 0f))
      up()
    }
    composeTestRule.waitForIdle()
    assertFalse(answered)

    // Full left-to-right slide answers the call
    composeTestRule.onNodeWithTag("incall_answer_slider").performTouchInput { swipeRight() }
    composeTestRule.waitUntil(timeoutMillis = 3_000) { answered }
    assertTrue(answered)
    assertFalse(declined)
  }

  @Test
  fun `sliding right to left rejects call and wrong direction does not`() {
    var answered = false
    var declined = false

    composeTestRule.setContent {
      MyApplicationTheme {
        InCallScreen(
          callState = ringingState(),
          onAnswer = { answered = true },
          onDecline = { declined = true },
          onDisconnect = {},
          onToggleMute = {},
          onToggleSpeaker = {},
          onToggleBluetooth = {},
          onToggleHold = {},
          onDtmfDigit = {},
        )
      }
    }

    // Wrong direction (left to right) on decline slider must NOT reject
    composeTestRule.onNodeWithTag("incall_decline_slider").performTouchInput { swipeRight() }
    composeTestRule.waitForIdle()
    assertFalse(declined)
    assertFalse(answered)

    // Full right-to-left slide rejects the call
    composeTestRule.onNodeWithTag("incall_decline_slider").performTouchInput { swipeLeft() }
    composeTestRule.waitUntil(timeoutMillis = 3_000) { declined }
    assertTrue(declined)
    assertFalse(answered)
  }
}
