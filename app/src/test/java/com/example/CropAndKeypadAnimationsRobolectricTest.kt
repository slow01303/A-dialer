package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.domain.model.ContactItem
import com.example.domain.model.DefaultDialerStatus
import com.example.domain.model.PhoneNumberEntry
import com.example.ui.components.ProfilePhotoCropDialog
import com.example.ui.screens.KeypadScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.ImageCropUtils
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class CropAndKeypadAnimationsRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun `computeCropBounds calculates cover scale and pan bounds across zoom and rotation`() {
    val landscape1x =
      ImageCropUtils.computeCropBounds(
        bitmapWidth = 400,
        bitmapHeight = 200,
        rotationDegrees = 0,
        cropDiameterPx = 200f,
        zoom = 1f,
      )
    assertEquals(1f, landscape1x.baseScale, 0.001f)
    assertEquals(100f, landscape1x.maxOffsetX, 0.01f)
    assertEquals(0f, landscape1x.maxOffsetY, 0.01f)

    val rotated90Zoom2x =
      ImageCropUtils.computeCropBounds(
        bitmapWidth = 400,
        bitmapHeight = 200,
        rotationDegrees = 90,
        cropDiameterPx = 200f,
        zoom = 2f,
      )
    assertEquals(1f, rotated90Zoom2x.baseScale, 0.001f)
    assertEquals(2f, rotated90Zoom2x.totalScale, 0.001f)
    // After 90 deg rotation, width=200 -> 400px (maxOffsetX = 100), height=400 -> 800px (maxOffsetY = 300)
    assertEquals(100f, rotated90Zoom2x.maxOffsetX, 0.01f)
    assertEquals(300f, rotated90Zoom2x.maxOffsetY, 0.01f)
  }

  @Test
  fun `cropToSquareBitmap extracts panned and rotated regions into 512x512 output`() {
    val source = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
    try {
      val canvas = Canvas(source)
      val leftPaint = Paint().apply { color = Color.RED }
      val rightPaint = Paint().apply { color = Color.BLUE }
      canvas.drawRect(0f, 0f, 200f, 200f, leftPaint)
      canvas.drawRect(200f, 0f, 400f, 200f, rightPaint)

      // Pan right (+100px pulls left red half into crop center)
      val redCropped =
        ImageCropUtils.cropToSquareBitmap(
          source = source,
          cropDiameterPx = 200f,
          zoom = 1f,
          offsetX = 100f,
          offsetY = 0f,
          rotationDegrees = 0,
          outputSize = 512,
        )
      assertEquals(512, redCropped.width)
      assertEquals(512, redCropped.height)
      val redCenter = redCropped.getPixel(256, 256)
      assertTrue("Expected red pixel at center", Color.red(redCenter) > 200 && Color.blue(redCenter) < 50)
      redCropped.recycle()

      // Rotate 90 degrees clockwise (left red half moves to top; pan down +100px pulls top red half to center)
      val rotatedRed =
        ImageCropUtils.cropToSquareBitmap(
          source = source,
          cropDiameterPx = 200f,
          zoom = 1f,
          offsetX = 0f,
          offsetY = 100f,
          rotationDegrees = 90,
          outputSize = 512,
        )
      val rotatedCenter = rotatedRed.getPixel(256, 256)
      assertTrue(
        "Expected red pixel after 90 deg rotation + downward pan",
        Color.red(rotatedCenter) > 200 && Color.blue(rotatedCenter) < 50,
      )
      rotatedRed.recycle()
    } finally {
      source.recycle()
    }
  }

  @Test
  fun `profile photo crop dialog rotates resets and emits cropped 512x512 jpeg uri`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val inputFile = File(context.cacheDir, "test_crop_input.png")
    val bitmap = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
    try {
      bitmap.eraseColor(Color.rgb(34, 139, 230))
      FileOutputStream(inputFile).use { fos ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
      }
    } finally {
      bitmap.recycle()
    }

    val contact =
      ContactItem(
        id = "c99",
        lookupKey = "k99",
        displayName = "Amina Rahman",
        primaryNumber = "+8801712345678",
        allNumbers = listOf(PhoneNumberEntry("+8801712345678", "+8801712345678", "Mobile")),
      )
    var croppedResultUri: Uri? = null

    composeTestRule.setContent {
      MyApplicationTheme {
        ProfilePhotoCropDialog(
          contact = contact,
          imageUri = Uri.fromFile(inputFile),
          onDismiss = {},
          onCroppedUriReady = { croppedResultUri = it },
        )
      }
    }

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      runCatching {
        composeTestRule.onNodeWithTag("crop_photo_confirm_button").assertIsEnabled()
        true
      }.getOrDefault(false)
    }

    composeTestRule.onNodeWithTag("profile_photo_crop_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("crop_photo_viewport").assertIsDisplayed()
    composeTestRule.onNodeWithTag("crop_photo_zoom_slider").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("crop_photo_rotate_button").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("crop_photo_reset_button").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("crop_photo_confirm_button").performScrollTo().performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) { croppedResultUri != null }

    val outUri = croppedResultUri!!
    val decoded = context.contentResolver.openInputStream(outUri)?.use { BitmapFactory.decodeStream(it) }
    assertNotNull(decoded)
    assertEquals(512, decoded!!.width)
    assertEquals(512, decoded.height)
    decoded.recycle()
    inputFile.delete()
  }

  @Test
  fun `keypad tap animations and backspace keep digits and call action responsive`() {
    var dialed by mutableStateOf("")
    var calledNumber: String? = null

    composeTestRule.setContent {
      MyApplicationTheme {
        KeypadScreen(
          dialedNumber = dialed,
          t9Results = emptyList(),
          speedDials = emptyList(),
          starredContacts = emptyList(),
          defaultDialerStatus =
            DefaultDialerStatus(
              isDefaultDialer = true,
              isRoleAvailable = true,
              hasCallPhonePermission = true,
              currentDefaultPackage = "com.example",
            ),
          hapticsEnabled = true,
          availableAccounts = emptyList(),
          selectedAccountId = "",
          onBack = {},
          onDigitPress = { d -> dialed += d },
          onPasteNumber = { p -> dialed = p },
          onBackspace = { if (dialed.isNotEmpty()) dialed = dialed.dropLast(1) },
          onClearAll = { dialed = "" },
          onCallClick = { num, _ -> calledNumber = num },
          onSpeedDialLongPress = {},
          onAddContact = {},
          onRequestDefaultDialer = {},
          onRequestPhonePermission = {},
          onSelectAccount = {},
          onOpenSettings = {},
        )
      }
    }

    composeTestRule.onNodeWithTag("keypad_digit_0").performTouchInput { longClick() }
    composeTestRule.onNodeWithTag("keypad_digit_1").performClick()
    composeTestRule.onNodeWithTag("keypad_digit_7").performClick()
    composeTestRule.onNodeWithTag("keypad_digit_star").performClick()
    composeTestRule.onNodeWithTag("keypad_digit_hash").performClick()
    composeTestRule.waitForIdle()
    assertEquals("+17*#", dialed)

    composeTestRule.onNodeWithTag("keypad_backspace").performClick()
    composeTestRule.waitForIdle()
    assertEquals("+17*", dialed)
    composeTestRule.onNodeWithText("+17*").assertIsDisplayed()

    composeTestRule.onNodeWithTag("dial_call_button").assertIsEnabled().performClick()
    assertEquals("+17*", calledNumber)
  }
}
