package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ADailerDatabase
import com.example.data.local.FavoriteEntity
import com.example.data.local.SpeedDialEntity
import com.example.domain.model.CallLogEntry
import com.example.domain.model.CallType
import com.example.domain.model.ContactItem
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.DefaultDialerStatus
import com.example.domain.model.GoogleAccountInfo
import com.example.domain.model.PhoneNumberEntry
import com.example.ui.screens.FavoritesScreen
import com.example.ui.screens.KeypadScreen
import com.example.ui.screens.SpeedDialScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeAndSpeedDialRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val sampleContacts =
    listOf(
      ContactItem(
        id = "c1",
        lookupKey = "k1",
        displayName = "Dr. Ananya Rahman Chowdhury Long Name Test",
        primaryNumber = "+8801712345678",
        allNumbers =
          listOf(
            PhoneNumberEntry("+8801712345678", "8801712345678", "Mobile"),
            PhoneNumberEntry("+8801812345679", "8801812345679", "Work"),
          ),
        googleAccountNames = setOf("user@gmail.com"),
      ),
      ContactItem(
        id = "c2",
        lookupKey = "k2",
        displayName = "Tariq Hasan",
        primaryNumber = "01911223344",
        allNumbers = listOf(PhoneNumberEntry("01911223344", "01911223344", "Mobile")),
      ),
    )

  @Test
  fun `home screen header title and favorites heading stay single line without overlap on narrow and wide screens`() {
    val favorites =
      listOf(
        FavoriteEntity(
          normalizedNumber = "8801712345678",
          contactId = "c1",
          displayName = "Dr. Ananya Rahman Chowdhury With An Extraordinarily Long Display Name",
          phoneNumber = "+8801712345678",
          sortOrder = 0,
        ),
        FavoriteEntity(
          normalizedNumber = "01911223344",
          contactId = "c2",
          displayName = "Tariq Hasan",
          phoneNumber = "01911223344",
          sortOrder = 1,
        ),
      )
    val latestCalls =
      mapOf(
        "8801712345678" to
          CallLogEntry(
            id = 1L,
            number = "+8801712345678",
            normalizedNumber = "8801712345678",
            formattedNumber = "+880 1712-345678",
            cachedName = "Ananya",
            type = CallType.OUTGOING,
            timestampMillis = System.currentTimeMillis() - 120_000L,
            durationSeconds = 45L,
          )
      )

    var widthDp by mutableStateOf(340.dp)
    composeTestRule.setContent {
      MyApplicationTheme {
        Box(modifier = Modifier.requiredWidth(widthDp)) {
          FavoritesScreen(
            favorites = favorites,
            contacts = sampleContacts,
            latestCallsByNormalized = latestCalls,
            isGridLayout = false,
            defaultDialerStatus =
              DefaultDialerStatus(isDefaultDialer = true, hasCallPhonePermission = true),
            googleAccounts = listOf(GoogleAccountInfo("user@gmail.com", contactCount = 1)),
            selectedGoogleAccounts = setOf("user@gmail.com"),
            sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
            hasContactsPermission = true,
            onToggleLayout = {},
            onCallFavorite = { _, _ -> },
            onSendSms = {},
            onShareContact = { _, _ -> },
            onAddFavorite = {},
            onRemoveFavorite = {},
            onMoveFavorite = { _, _ -> },
            onOpenKeypad = {},
            onOpenSettings = {},
            onRequestDefaultDialer = {},
            onRequestPermissions = {},
            onToggleGoogleAccount = {},
            onSelectAllGoogleAccounts = {},
            onDeselectAllGoogleAccounts = {},
            onSourceFilterChange = {},
            onOpenSystemAccountPicker = {},
            activeReminderCount = 2,
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    val titleBounds = composeTestRule.onNodeWithTag("home_app_title").fetchSemanticsNode().boundsInRoot
    val chipBounds =
      composeTestRule.onNodeWithTag("favorites_account_filter_chip").fetchSemanticsNode().boundsInRoot
    val headingBounds =
      composeTestRule.onNodeWithTag("favorites_section_heading").fetchSemanticsNode().boundsInRoot

    // Single-line compact height & no overlap between A-Dailer title and Google Account chip
    assertTrue("Title height=${titleBounds.height} should stay single line", titleBounds.height < 90f)
    assertTrue("Heading height=${headingBounds.height} should stay single line", headingBounds.height < 80f)
    assertTrue("Title right (${titleBounds.right}) must not overlap chip left (${chipBounds.left})", titleBounds.right <= chipBounds.left + 2f)

    // Quick action chips display and scroll cleanly
    composeTestRule.onNodeWithTag("quick_tool_reminders").assertIsDisplayed()
    composeTestRule.onNodeWithTag("quick_tool_stats").assertIsDisplayed()
    composeTestRule.onNodeWithTag("quick_tool_scanner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("quick_tool_applock").performScrollTo().assertIsDisplayed()

    // Open keypad button and favorite rows are displayed
    composeTestRule.onNodeWithTag("open_keypad_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("favorite_row_8801712345678").assertIsDisplayed()

    // Re-check on wide tablet width
    widthDp = 640.dp
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("toggle_favorites_layout_button").assertExists()
    composeTestRule.onNodeWithTag("open_settings_button").assertExists()
  }

  @Test
  fun `speed dial add search multi-number select edit and confirm removal work cleanly`() {
    var speedDials by mutableStateOf(emptyList<SpeedDialEntity>())
    var contactsLoaded by mutableStateOf(true)

    composeTestRule.setContent {
      MyApplicationTheme {
        SpeedDialScreen(
          speedDials = speedDials,
          contacts = sampleContacts,
          contactsLoaded = contactsLoaded,
          hasContactsPermission = true,
          onCallSlot = {},
          onAssignContact = { slot, contact, number ->
            speedDials =
              (speedDials.filterNot { it.slot == slot } +
                  SpeedDialEntity(
                    slot = slot,
                    displayName = contact.displayName,
                    phoneNumber = number,
                    contactId = contact.id,
                    photoUri = contact.photoUri,
                  ))
                .sortedBy { it.slot }
          },
          onRemoveSlot = { slot -> speedDials = speedDials.filterNot { it.slot == slot } },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("add_speed_dial_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("speed_dial_add_slot_1").assertIsDisplayed()

    // Tap "+ Add Speed Dial", search for Ananya, choose her 2nd (Work) number, assign to Slot 1
    composeTestRule.onNodeWithTag("add_speed_dial_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_contact_search").performTextInput("Ananya")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_picker_contact_c1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_number_option_1").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("speed_dial_choose_slot_1").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("speed_dial_confirm_assign_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(1, speedDials.size)
    assertEquals(1, speedDials.first().slot)
    assertEquals("+8801812345679", speedDials.first().phoneNumber)

    // Assign slot 5 using slot's "+" button to Tariq Hasan
    composeTestRule.onNodeWithTag("speed_dial_slots_list").performScrollToIndex(4)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_add_slot_5").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_picker_contact_c2").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_confirm_assign_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf(1, 5), speedDials.map { it.slot })

    // Edit slot 1 to switch back to Mobile number (+8801712345678)
    composeTestRule.onNodeWithTag("speed_dial_slots_list").performScrollToIndex(0)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_edit_slot_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_number_option_0").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("speed_dial_confirm_assign_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals("+8801712345678", speedDials.first { it.slot == 1 }.phoneNumber)

    // Remove slot 1 requires confirmation dialog
    composeTestRule.onNodeWithTag("speed_dial_slots_list").performScrollToIndex(0)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_remove_slot_1").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Remove Speed Dial #1?").assertIsDisplayed()
    composeTestRule.onNodeWithTag("confirm_remove_speed_dial_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(listOf(5), speedDials.map { it.slot })

    // Simulate deleted contact for slot 5 -> slot shows unavailable & assignable "+" button again
    speedDials =
      listOf(
        SpeedDialEntity(
          slot = 5,
          displayName = "Deleted Person",
          phoneNumber = "01700000000",
          contactId = "deleted_contact_id",
        )
      )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_slots_list").performScrollToIndex(4)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("speed_dial_add_slot_5").assertIsDisplayed()
  }

  @Test
  fun `speed dial persists in Room across database close and reopen`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "speed_dial_persist_${System.nanoTime()}.db"
    context.deleteDatabase(dbName)

    val db1 =
      Room.databaseBuilder(context, ADailerDatabase::class.java, dbName)
        .allowMainThreadQueries()
        .build()
    db1.dialerDao().upsertSpeedDial(
      SpeedDialEntity(
        slot = 3,
        displayName = "Tariq Hasan",
        phoneNumber = "01911223344",
        contactId = "c2",
        accountName = "user@gmail.com",
        assignedAtMillis = 123456789L,
      )
    )
    db1.close()

    val db2 =
      Room.databaseBuilder(context, ADailerDatabase::class.java, dbName)
        .allowMainThreadQueries()
        .build()
    try {
      val restored = db2.dialerDao().getSpeedDialBySlot(3)
      assertEquals("Tariq Hasan", restored?.displayName)
      assertEquals("01911223344", restored?.phoneNumber)
      assertEquals("user@gmail.com", restored?.accountName)
      assertEquals(123456789L, restored?.assignedAtMillis)
    } finally {
      db2.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun `keypad short press enters digits while long press triggers speed dial slot`() {
    var dialed by mutableStateOf("")
    val longPressedSlots = mutableListOf<Int>()

    composeTestRule.setContent {
      MyApplicationTheme {
        KeypadScreen(
          dialedNumber = dialed,
          t9Results = emptyList(),
          speedDials = emptyList(),
          starredContacts = emptyList(),
          defaultDialerStatus =
            DefaultDialerStatus(isDefaultDialer = true, hasCallPhonePermission = true),
          hapticsEnabled = false,
          availableAccounts = emptyList(),
          selectedAccountId = "",
          onBack = {},
          onDigitPress = { dialed += it },
          onPasteNumber = {},
          onBackspace = { dialed = dialed.dropLast(1) },
          onClearAll = { dialed = "" },
          onCallClick = { _, _ -> },
          onSpeedDialLongPress = { slot -> longPressedSlots.add(slot) },
          onAddContact = {},
          onRequestDefaultDialer = {},
          onRequestPhonePermission = {},
          onSelectAccount = {},
          onOpenSettings = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("keypad_digit_2").performClick()
    composeTestRule.onNodeWithTag("keypad_digit_7").performClick()
    assertEquals("27", dialed)

    composeTestRule.onNodeWithTag("keypad_digit_1").performTouchInput { longClick() }
    composeTestRule.onNodeWithTag("keypad_digit_9").performTouchInput { longClick() }
    composeTestRule.waitForIdle()
    assertEquals(listOf(1, 9), longPressedSlots)
    assertEquals("27", dialed)
  }
}
