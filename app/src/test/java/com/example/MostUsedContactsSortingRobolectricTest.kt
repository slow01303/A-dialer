package com.example

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ApplicationProvider
import com.example.data.contacts.AccountScopeKey
import com.example.data.contacts.ContactsPaginationRepository
import com.example.data.contacts.ContactsPagingSource
import com.example.data.local.DialerPreferences
import com.example.domain.model.ContactItem
import com.example.domain.model.ContactSortOrder
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.ContactsLoadingSummary
import com.example.domain.model.GoogleAccountInfo
import com.example.domain.model.PermissionStatus
import com.example.domain.model.PhoneNumberEntry
import com.example.ui.screens.ContactsScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MostUsedContactsSortingRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var app: Application
  private lateinit var contactsProvider: FakeLargeContactsContentProvider
  private lateinit var callLogProvider: FakeCallLogProvider
  private lateinit var repo: ContactsPaginationRepository

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    Shadows.shadowOf(app)
      .grantPermissions(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.GET_ACCOUNTS,
        Manifest.permission.READ_CALL_LOG,
      )

    contactsProvider = FakeLargeContactsContentProvider()
    contactsProvider.seedLargeDataset()
    ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, contactsProvider)

    callLogProvider = FakeCallLogProvider()
    ShadowContentResolver.registerProviderInternal(CallLog.AUTHORITY, callLogProvider)

    repo = ContactsPaginationRepository(app)
  }

  @Test
  fun `default contact sort order preference is MOST_USED`() {
    assertEquals(ContactSortOrder.MOST_USED, DialerPreferences().contactSortOrder)
  }

  @Test
  fun `most used contacts appear at the top across 15500 contacts followed by other contacts alphabetically`() =
    runBlocking {
      // Seed a multi-number contact near the end of the dataset
      val multiContactId =
        contactsProvider.addContactWithNumbers(
          name = "Zarif Multi",
          numbers = listOf("01811000001", "+8801711223344"),
          accountName = "work@gmail.com",
        )

      // Seed calls:
      // - Contact 12490 ("Work Contact 12490") -> +8801700012490 called 5 times
      // - Zarif Multi -> +8801711223344 called 3 times (using local 017 format in CallLog!)
      // - Contact 11000 -> +8801700011000 called 3 times, newer timestamp than Zarif Multi
      repeat(5) { i ->
        callLogProvider.addCall("+8801700012490", dateMillis = 1_000_000L + i)
      }
      repeat(3) { i ->
        callLogProvider.addCall("01711223344", dateMillis = 2_000_000L + i)
      }
      repeat(3) { i ->
        callLogProvider.addCall("+8801700011000", dateMillis = 5_000_000L + i)
      }

      val scope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          selectedGoogleAccounts = setOf("work@gmail.com"),
          sortOrder = ContactSortOrder.MOST_USED,
        )

      val pagingSource =
        ContactsPagingSource(
          repo = repo,
          accountScope = scope,
          privateContactIds = emptySet(),
          searchQuery = "",
          publishSummary = true,
        )

      val firstPage =
        pagingSource.load(
          PagingSource.LoadParams.Refresh(
            key = null,
            loadSize = ContactsPaginationRepository.DEFAULT_PAGE_SIZE,
            placeholdersEnabled = false,
          )
        ) as PagingSource.LoadResult.Page

      assertEquals(60, firstPage.data.size)

      // Top 3 must be the 3 called contacts in exact (count DESC, recency DESC) order
      assertEquals("Work Contact 12490", firstPage.data[0].displayName)
      assertEquals(5, firstPage.data[0].callCount)

      assertEquals("Work Contact 11000", firstPage.data[1].displayName)
      assertEquals(3, firstPage.data[1].callCount)

      assertEquals("Zarif Multi", firstPage.data[2].displayName)
      assertEquals(multiContactId.toString(), firstPage.data[2].id)
      assertEquals(3, firstPage.data[2].callCount)
      // Multi-number bubbling: the heavily used 01711223344 number must become primaryNumber
      assertEquals("+8801711223344", firstPage.data[2].primaryNumber)

      // Index 3 onward must be remaining contacts with 0 calls, sorted alphabetically
      assertEquals(0, firstPage.data[3].callCount)
      val remainingNames = firstPage.data.drop(3).map { it.displayName }
      assertEquals(remainingNames.sortedBy { it.lowercase() }, remainingNames)

      // Summary tracks frequentCount cleanly
      assertEquals(3, repo.loadingSummary.value.frequentCount)
    }

  @Test
  fun `syncCallLogUsageChanges promotes newly called contact to top of MOST_USED list`() =
    runBlocking {
      callLogProvider.addCall("+8801700000500", dateMillis = 1_000_000L)

      val scope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          selectedGoogleAccounts = setOf("work@gmail.com"),
          sortOrder = ContactSortOrder.MOST_USED,
        )
      val before =
        ContactsPagingSource(repo, scope, emptySet(), "", publishSummary = false)
          .load(PagingSource.LoadParams.Refresh(null, 60, false)) as PagingSource.LoadResult.Page
      assertEquals("Work Contact 500", before.data.first().displayName)

      // Simulate 4 new calls to Work Contact 9999
      repeat(4) { i ->
        callLogProvider.addCall("+8801700009999", dateMillis = 9_000_000L + i)
      }
      repo.syncCallLogUsageChanges()

      val after =
        ContactsPagingSource(repo, scope, emptySet(), "", publishSummary = false)
          .load(PagingSource.LoadParams.Refresh(null, 60, false)) as PagingSource.LoadResult.Page
      assertEquals("Work Contact 9999", after.data.first().displayName)
      assertEquals(4, after.data.first().callCount)
    }

  @Test
  fun `ContactsScreen shows Most Used header, call count pill, Other Contacts header, and sort selector`() {
    val sampleContacts =
      listOf(
        ContactItem(
          id = "1",
          lookupKey = "k1",
          displayName = "Zara Boss",
          primaryNumber = "+8801711000001",
          allNumbers = listOf(PhoneNumberEntry("+8801711000001", "+8801711000001", "Mobile")),
          callCount = 8,
          lastCalledMillis = 5_000_000L,
        ),
        ContactItem(
          id = "2",
          lookupKey = "k2",
          displayName = "Alice Unused",
          primaryNumber = "+8801811000002",
          allNumbers = listOf(PhoneNumberEntry("+8801811000002", "+8801811000002", "Mobile")),
          callCount = 0,
        ),
      )

    var selectedSort = ContactSortOrder.MOST_USED

    composeTestRule.setContent {
      MyApplicationTheme {
        val paged = flowOf(PagingData.from(sampleContacts)).collectAsLazyPagingItems()
        ContactsScreen(
          pagedContacts = paged,
          loadingSummary =
            ContactsLoadingSummary(
              isLoading = false,
              activeAccountLabel = "All Accounts",
              totalAvailableCount = 2,
              loadedCount = 2,
              frequentCount = 1,
            ),
          searchQuery = "",
          permissionStatus =
            PermissionStatus(
              readContacts = true,
              writeContacts = true,
              callPhone = true,
              readCallLog = true,
              writeCallLog = true,
              readPhoneState = true,
            ),
          favorites = emptyList(),
          speedDials = emptyList(),
          blockedNumbers = emptyList(),
          googleAccounts = listOf(GoogleAccountInfo("work@gmail.com")),
          selectedGoogleAccounts = emptySet(),
          sourceFilter = ContactSourceFilter.ALL_CONTACTS,
          sortOrder = selectedSort,
          duplicateGroups = emptyList(),
          onSearchQueryChange = {},
          onSortOrderChange = { selectedSort = it },
          onCallContact = { _, _ -> },
          onSendSms = {},
          onShareContact = { _, _ -> },
          onToggleFavorite = {},
          onCreateContact = { _, _, _, _, _, _ -> },
          onUpdateContact = { _, _, _, _, _ -> },
          onDeleteContact = {},
          onOpenContactSystem = {},
          onAssignSpeedDial = { _, _, _ -> },
          onToggleBlock = { _, _ -> },
          onToggleGoogleAccount = {},
          onSelectAllGoogleAccounts = {},
          onDeselectAllGoogleAccounts = {},
          onSourceFilterChange = {},
          onOpenSystemAccountPicker = {},
          onRequestContactsPermission = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.mainClock.advanceTimeBy(500L)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_section_most_used").assertIsDisplayed()
    composeTestRule.onNodeWithText("8 calls").assertIsDisplayed()
    composeTestRule.onNodeWithTag("contacts_section_other").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("contacts_sort_selector").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithTag("contacts_sort_option_first_name").performClick()
    assertEquals(ContactSortOrder.FIRST_NAME, selectedSort)
  }
}

private class FakeCallLogProvider : ContentProvider() {
  private data class CallRow(val id: Long, val number: String, val date: Long)

  private val rows = mutableListOf<CallRow>()
  private var nextId = 1L

  @Synchronized
  fun addCall(number: String, dateMillis: Long) {
    rows.add(CallRow(nextId++, number, dateMillis))
  }

  override fun onCreate(): Boolean = true

  @Synchronized
  override fun query(
    uri: Uri,
    projection: Array<out String>?,
    selection: String?,
    selectionArgs: Array<out String>?,
    sortOrder: String?,
  ): Cursor {
    val cols = projection ?: arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.DATE)
    val cursor = MatrixCursor(cols)
    val ordered =
      if (sortOrder?.contains("DESC", ignoreCase = true) == true) {
        rows.sortedByDescending { it.date }
      } else {
        rows.toList()
      }
    for (r in ordered) {
      cursor.addRow(
        cols.map { col ->
          when (col) {
            CallLog.Calls._ID -> r.id
            CallLog.Calls.NUMBER -> r.number
            CallLog.Calls.DATE -> r.date
            else -> null
          }
        }
      )
    }
    return cursor
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? = null

  override fun update(
    uri: Uri,
    values: ContentValues?,
    selection: String?,
    selectionArgs: Array<out String>?,
  ): Int = 0

  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

  override fun getType(uri: Uri): String? = null
}
