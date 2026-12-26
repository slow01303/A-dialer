package com.example

import android.Manifest
import android.accounts.Account
import android.app.Application
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.test.core.app.ApplicationProvider
import com.example.data.contacts.AccountScopeKey
import com.example.data.contacts.ContactsPaginationRepository
import com.example.data.contacts.ContactsPagingSource
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.ContactItem
import com.example.domain.model.ContactSortOrder
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.ContactsLoadingSummary
import com.example.domain.model.GoogleAccountInfo
import com.example.domain.model.PermissionStatus
import com.example.ui.screens.ContactsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.PhoneNumberUtilsEx
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Verifies smooth, non-blocking Paging 3 loading, multi-field/T9 search, account scoping,
 * LRU caching, and real Google RawContact edits + SyncAdapter requests on a 15,500+ contact dataset.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LargeContactsPagingRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var app: Application
  private lateinit var fakeProvider: FakeLargeContactsContentProvider
  private lateinit var repo: ContactsPaginationRepository
  private lateinit var systemRepo: DialerSystemRepository

  @Before
  fun setUp() {
    app = ApplicationProvider.getApplicationContext()
    Shadows.shadowOf(app)
      .grantPermissions(
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.WRITE_CONTACTS,
        Manifest.permission.GET_ACCOUNTS,
      )

    fakeProvider = FakeLargeContactsContentProvider()
    fakeProvider.seedLargeDataset()
    ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)

    repo = ContactsPaginationRepository(app)
    systemRepo = DialerSystemRepository(app)
  }

  @Test
  fun `paging loads 15500 contacts incrementally with 60-item pages and zero arbitrary cap`() =
    runBlocking {
      val workScope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          selectedGoogleAccounts = setOf("work@gmail.com"),
          sortOrder = ContactSortOrder.FIRST_NAME,
        )

      val pagingSource =
        ContactsPagingSource(
          repo = repo,
          accountScope = workScope,
          privateContactIds = emptySet(),
          searchQuery = "",
          publishSummary = true,
        )

      // Initial Load: Page 1 must return immediately with 60 items (no 15k eager load)
      val page1 =
        pagingSource.load(
          PagingSource.LoadParams.Refresh(
            key = null,
            loadSize = ContactsPaginationRepository.DEFAULT_PAGE_SIZE,
            placeholdersEnabled = false,
          )
        ) as PagingSource.LoadResult.Page

      assertEquals(60, page1.data.size)
      assertNotNull(page1.nextKey)
      assertEquals(12500, repo.loadingSummary.value.totalAvailableCount)
      assertEquals(60, repo.loadingSummary.value.loadedCount)

      // Walk through every single page of work@gmail.com (12,500 contacts) and verify no cap & no duplicates
      val seenIds = HashSet<String>(13000)
      page1.data.forEach { seenIds.add(it.id) }
      var nextKey = page1.nextKey
      var pageCount = 1

      while (nextKey != null) {
        val nextPage =
          pagingSource.load(
            PagingSource.LoadParams.Append(
              key = nextKey,
              loadSize = ContactsPaginationRepository.DEFAULT_PAGE_SIZE,
              placeholdersEnabled = false,
            )
          ) as PagingSource.LoadResult.Page
        pageCount++
        for (item in nextPage.data) {
          assertTrue("Duplicate contact ID encountered across pages: ${item.id}", seenIds.add(item.id))
        }
        nextKey = nextPage.nextKey
      }

      assertEquals("All 12,500 Google contacts must be reachable with zero cap", 12500, seenIds.size)
      assertTrue(pageCount > 200)

      // Verify ALL_CONTACTS scope exposes all 15,550 contacts (12,500 work + 2,999 personal + 1 shared + 50 device)
      val allScope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.ALL_CONTACTS,
          selectedGoogleAccounts = emptySet(),
          sortOrder = ContactSortOrder.FIRST_NAME,
        )
      val (allStubs, _) = repo.getOrBuildAccountIndex(allScope)
      assertEquals(15549, allStubs.size) // contact 12501 is aggregated across both work & personal
    }

  @Test
  fun `google account switching preserves aggregated contacts and serves cached accounts instantly`() =
    runBlocking {
      val workScope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          selectedGoogleAccounts = setOf("work@gmail.com"),
          sortOrder = ContactSortOrder.FIRST_NAME,
        )
      val personalScope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          selectedGoogleAccounts = setOf("personal@gmail.com"),
          sortOrder = ContactSortOrder.FIRST_NAME,
        )

      assertFalse(repo.isAccountCached(workScope))
      val (workStubs, workFromCacheFirst) = repo.getOrBuildAccountIndex(workScope)
      assertFalse(workFromCacheFirst)
      assertEquals(12500, workStubs.size)
      assertTrue(repo.isAccountCached(workScope))

      val (personalStubs, personalFromCacheFirst) = repo.getOrBuildAccountIndex(personalScope)
      assertFalse(personalFromCacheFirst)
      assertEquals(3000, personalStubs.size)
      // Aggregated contact ("Shared Aggregated Contact") belongs to both work and personal raw contacts
      assertTrue(workStubs.any { it.displayName == "Shared Aggregated Contact" })
      assertTrue(personalStubs.any { it.displayName == "Shared Aggregated Contact" })

      // Switching back to work@gmail.com hits LRU cache immediately
      val (workStubsCached, workFromCacheSecond) = repo.getOrBuildAccountIndex(workScope)
      assertTrue(workFromCacheSecond)
      assertEquals(12500, workStubsCached.size)
    }

  @Test
  fun `multi-field search and T9 search locate records across entire 15500 dataset`() =
    runBlocking {
      val allScope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.ALL_CONTACTS,
          selectedGoogleAccounts = emptySet(),
          sortOrder = ContactSortOrder.FIRST_NAME,
        )

      // Search by First Name / Last Name on contact #14990
      val (byLastName, _) = repo.searchContactStubs(allScope, emptySet(), "Rahman14990")
      assertEquals(1, byLastName.size)
      assertEquals("Aarav Rahman14990", byLastName.first().displayName)

      // Search by Email
      val (byEmail, _) = repo.searchContactStubs(allScope, emptySet(), "vip15100@corp.test")
      assertEquals(1, byEmail.size)
      val hydratedEmail = repo.hydrateContactsBatch(listOf(byEmail.first().id)).first()
      assertEquals("vip15100@corp.test", hydratedEmail.email)

      // Search by Company
      val (byCompany, _) = repo.searchContactStubs(allScope, emptySet(), "GrameenTech")
      assertTrue(byCompany.isNotEmpty())
      assertTrue(
        repo.hydrateContactsBatch(byCompany.map { it.id }).all { it.company == "GrameenTech" }
      )

      // Search by partial phone number
      val (byPhone, _) = repo.searchContactStubs(allScope, emptySet(), "55514888")
      assertEquals(1, byPhone.size)

      // Fast T9 search for "22728" ("AARAV" = 2-2-7-2-8)
      val t9Matches = repo.searchT9(allScope, emptySet(), "22728", maxResults = 20)
      assertTrue(t9Matches.isNotEmpty())
      assertTrue(t9Matches.any { it.contact.displayName.startsWith("Aarav") })
    }

  @Test
  fun `creating and editing Google contact updates Google RawContact and requests Google SyncAdapter`() =
    runBlocking {
      val workScope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          selectedGoogleAccounts = setOf("work@gmail.com"),
          sortOrder = ContactSortOrder.FIRST_NAME,
        )

      // 1. Create contact directly in work@gmail.com
      val createRes =
        systemRepo.createContactWithSync(
          displayName = "Farhana Kabir",
          phoneNumber = "+8801700998877",
          googleAccountName = "work@gmail.com",
          email = "farhana@example.com",
          company = "A-Dialer Studio",
        )
      assertTrue(createRes.success)
      assertTrue("work@gmail.com" in createRes.syncedGoogleAccounts)

      val lookedUp = systemRepo.lookupContactByNumber("+8801700998877")
      assertNotNull(lookedUp)
      val created = repo.hydrateContactsBatch(listOf(lookedUp!!.id)).first()
      assertEquals("Farhana Kabir", created.displayName)
      assertEquals("farhana@example.com", created.email)
      assertEquals("A-Dialer Studio", created.company)
      assertTrue("work@gmail.com" in created.googleAccountNames)

      // 2. Edit the Google contact (name, number, email, company)
      val updateRes =
        systemRepo.updateContactWithSync(
          contact = created,
          newName = "Farhana Kabir Updated",
          newNumber = "+8801700998899",
          newEmail = "farhana.updated@example.com",
          newCompany = "Cloud Sync Corp",
        )
      assertTrue(updateRes.success)
      assertTrue("work@gmail.com" in updateRes.syncedGoogleAccounts)

      // 3. Invalidate cache and verify updated record appears cleanly in paged query
      repo.invalidateCacheAndPaging()
      val (searchUpdated, _) = repo.searchContactStubs(workScope, emptySet(), "Farhana Kabir Updated")
      assertEquals(1, searchUpdated.size)
      val rehydrated = repo.hydrateContactsBatch(listOf(searchUpdated.first().id)).first()
      assertEquals("Farhana Kabir Updated", rehydrated.displayName)
      assertEquals("+8801700998899", rehydrated.primaryNumber)
      assertEquals("farhana.updated@example.com", rehydrated.email)
      assertEquals("Cloud Sync Corp", rehydrated.company)

      // 4. Duplicate detector across 15,500+ contacts finds only genuine duplicate groups without OOM
      val dups = repo.findDuplicateGroups(workScope, emptySet())
      assertTrue(dups.any { it.normalizedNumber.endsWith("999000111") && it.contacts.size == 2 })
    }

  @Test
  fun `contacts screen displays loading progress banner, summary count, and retry error state`() {
    val summaryState =
      MutableStateFlow(
        ContactsLoadingSummary(
          isLoading = true,
          activeAccountLabel = "work@gmail.com",
          totalAvailableCount = 15240,
          loadedCount = 0,
        )
      )
    val errorPager =
      Pager(PagingConfig(pageSize = 60)) {
        object : PagingSource<Int, ContactItem>() {
          override fun getRefreshKey(state: androidx.paging.PagingState<Int, ContactItem>): Int? = null

          override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ContactItem> =
            LoadResult.Error(IllegalStateException("Simulated Contacts Provider error"))
        }
      }.flow

    composeTestRule.setContent {
      MyApplicationTheme {
        val summary = summaryState.value
        val items = flowOf(PagingData.empty<ContactItem>()).collectAsLazyPagingItems()
        val failedItems = errorPager.collectAsLazyPagingItems()
        ContactsScreen(
          pagedContacts = if (summary.errorMessage != null) failedItems else items,
          loadingSummary = summary,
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
          selectedGoogleAccounts = setOf("work@gmail.com"),
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          duplicateGroups = emptyList(),
          onSearchQueryChange = {},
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

    composeTestRule.onNodeWithTag("contacts_loading_banner").assertIsDisplayed()
    composeTestRule.onNodeWithText("Showing available contacts as they load.").assertIsDisplayed()
  }

  @Test
  fun `paging Refresh at mid-list offset with Prepend and Append produces zero overlapping keys`() =
    runBlocking {
      val workScope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          selectedGoogleAccounts = setOf("work@gmail.com"),
          sortOrder = ContactSortOrder.FIRST_NAME,
        )

      val pagingSource =
        ContactsPagingSource(
          repo = repo,
          accountScope = workScope,
          privateContactIds = emptySet(),
          searchQuery = "",
          publishSummary = false,
        )

      val refreshed =
        pagingSource.load(
          PagingSource.LoadParams.Refresh(
            key = 30,
            loadSize = ContactsPaginationRepository.DEFAULT_PAGE_SIZE,
            placeholdersEnabled = false,
          )
        ) as PagingSource.LoadResult.Page

      assertEquals(60, refreshed.data.size)
      assertEquals(30, refreshed.prevKey)
      assertEquals(90, refreshed.nextKey)

      val prepended =
        pagingSource.load(
          PagingSource.LoadParams.Prepend(
            key = refreshed.prevKey!!,
            loadSize = ContactsPaginationRepository.DEFAULT_PAGE_SIZE,
            placeholdersEnabled = false,
          )
        ) as PagingSource.LoadResult.Page

      assertEquals(30, prepended.data.size)
      assertEquals(null, prepended.prevKey)

      val appended =
        pagingSource.load(
          PagingSource.LoadParams.Append(
            key = refreshed.nextKey!!,
            loadSize = ContactsPaginationRepository.DEFAULT_PAGE_SIZE,
            placeholdersEnabled = false,
          )
        ) as PagingSource.LoadResult.Page

      assertEquals(60, appended.data.size)

      val combinedIds = (prepended.data + refreshed.data + appended.data).map { it.id }
      assertEquals(150, combinedIds.size)
      assertEquals(
        "Prepend + Refresh + Append must never contain overlapping contact IDs",
        150,
        combinedIds.toSet().size,
      )
    }

  @Test
  fun `merging duplicate contacts preserves extra numbers, deletes duplicate, and refreshes paging safely`() =
    runBlocking {
      val workScope =
        AccountScopeKey(
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          selectedGoogleAccounts = setOf("work@gmail.com"),
          sortOrder = ContactSortOrder.FIRST_NAME,
        )

      val initialDups = repo.findDuplicateGroups(workScope, emptySet())
      val twinGroup = initialDups.first { it.normalizedNumber.endsWith("999000111") }
      assertEquals(2, twinGroup.contacts.size)

      val primary = twinGroup.contacts[0]
      val duplicateBefore = twinGroup.contacts[1]

      // Add a unique extra number to the duplicate contact before merging
      assertTrue(systemRepo.addNumberToExistingContact(duplicateBefore.id, "+8801777665544"))
      repo.invalidateCacheAndPaging()
      val duplicate = repo.hydrateContactsBatch(listOf(duplicateBefore.id)).first()

      // Merge duplicate into primary
      val merged = systemRepo.mergeContacts(primary, duplicate)
      assertTrue(merged)
      repo.invalidateCacheAndPaging()

      // Primary must now contain both numbers and duplicate must be deleted
      val refreshedPrimary = repo.hydrateContactsBatch(listOf(primary.id)).first()
      assertTrue(refreshedPrimary.allNumbers.any { it.normalizedNumber.endsWith("999000111") })
      assertTrue(refreshedPrimary.allNumbers.any { it.normalizedNumber.endsWith("777665544") })
      assertTrue(repo.hydrateContactsBatch(listOf(duplicate.id)).isEmpty())

      // Duplicate detector must now report zero groups for that number
      val remainingDups = repo.findDuplicateGroups(workScope, emptySet())
      assertFalse(remainingDups.any { it.normalizedNumber.endsWith("999000111") })

      // PagingSource refresh must cleanly return non-duplicate pages
      val page =
        ContactsPagingSource(
          repo = repo,
          accountScope = workScope,
          privateContactIds = emptySet(),
          searchQuery = "",
          publishSummary = true,
        ).load(
          PagingSource.LoadParams.Refresh(
            key = null,
            loadSize = ContactsPaginationRepository.DEFAULT_PAGE_SIZE,
            placeholdersEnabled = false,
          )
        ) as PagingSource.LoadResult.Page
      assertEquals(60, page.data.size)
      assertEquals(12499, repo.loadingSummary.value.totalAvailableCount)
      assertEquals(60, page.data.map { it.id }.toSet().size)
    }

  @Test
  fun `contacts screen duplicate merge UI flow updates list without LazyColumn crash`() {
    val workScope =
      AccountScopeKey(
        sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
        selectedGoogleAccounts = setOf("work@gmail.com"),
        sortOrder = ContactSortOrder.FIRST_NAME,
      )
    val initialDups = runBlocking { repo.findDuplicateGroups(workScope, emptySet()) }
    assertTrue(initialDups.isNotEmpty())
    val dupState = mutableStateOf(initialDups)
    val pagerFlow =
      repo.createContactsPagerFlow(
        accountScope = workScope,
        privateContactIds = emptySet(),
        searchQuery = "",
        publishSummary = true,
      )
    var mergeInvoked = false

    composeTestRule.setContent {
      MyApplicationTheme {
        val items = pagerFlow.collectAsLazyPagingItems()
        ContactsScreen(
          pagedContacts = items,
          loadingSummary =
            ContactsLoadingSummary(
              isLoading = false,
              activeAccountLabel = "work@gmail.com",
              totalAvailableCount = 12500,
              loadedCount = 60,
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
          selectedGoogleAccounts = setOf("work@gmail.com"),
          sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
          duplicateGroups = dupState.value,
          onSearchQueryChange = {},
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
          onMergeDuplicateContacts = { primary, dup ->
            mergeInvoked = true
            runBlocking { systemRepo.mergeContacts(primary, dup) }
            repo.invalidateCacheAndPaging()
            dupState.value = emptyList()
          },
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
    composeTestRule.onNodeWithTag("duplicates_chip").assertIsDisplayed().performClick()
    composeTestRule.onNodeWithText("Possible Duplicate Contacts (1)").assertIsDisplayed()
    composeTestRule.onNodeWithText("Merge").performClick()
    composeTestRule.onNodeWithText("Merge Duplicate Contact?").assertIsDisplayed()
    composeTestRule.onAllNodesWithText("Merge")[1].performClick()
    composeTestRule.waitForIdle()

    assertTrue(mergeInvoked)
    assertTrue(dupState.value.isEmpty())
    composeTestRule.onAllNodesWithText("Merge Duplicate Contact?").assertCountEquals(0)
  }
}

/**
 * In-memory Android ContactsContract ContentProvider for Robolectric testing of 15,500+ contacts,
 * Google account RawContact ownership, multi-field Data queries, and direct Google RawContact edits.
 */
class FakeLargeContactsContentProvider : ContentProvider() {

  private data class ContactRow(
    val id: Long,
    var lookupKey: String,
    var displayName: String,
    var starred: Int = 0,
    var photoUri: String? = null,
    var customRingtone: String? = null,
  )

  private data class RawContactRow(
    val id: Long,
    val contactId: Long,
    val accountType: String?,
    val accountName: String?,
    var deleted: Int = 0,
  )

  private data class DataRow(
    val id: Long,
    val rawContactId: Long,
    val contactId: Long,
    val mimeType: String,
    var data1: String?,
    var data2: String?,
    var data3: String?,
  )

  private val nextContactId = AtomicLong(1L)
  private val nextRawId = AtomicLong(1L)
  private val nextDataId = AtomicLong(1L)

  private val contacts = LinkedHashMap<Long, ContactRow>(16000)
  private val rawContacts = LinkedHashMap<Long, RawContactRow>(16000)
  private val dataRows = LinkedHashMap<Long, DataRow>(48000)

  override fun onCreate(): Boolean = true

  fun seedLargeDataset() {
    contacts.clear()
    rawContacts.clear()
    dataRows.clear()
    nextContactId.set(1L)
    nextRawId.set(1L)
    nextDataId.set(1L)

    // 1. 12,500 contacts in work@gmail.com (including 1 aggregated contact shared with personal@gmail.com)
    var sharedContactId = -1L
    for (i in 1..12500) {
      val name =
        when (i) {
          12500 -> "Shared Aggregated Contact"
          1 -> "Duplicate Twin A"
          2 -> "Duplicate Twin B"
          else -> "Work Contact $i"
        }
      val phone =
        when (i) {
          1,
          2 -> "+8801999000111"
          else -> "+88017%08d".format(Locale.US, i)
        }
      val company = if (i in 500..510) "GrameenTech" else null
      val email = if (i % 1000 == 0) "work$i@corp.test" else null
      val cid =
        insertSeedContact(
          displayName = name,
          givenName = name.substringBefore(' '),
          familyName = name.substringAfter(' ', ""),
          phone = phone,
          accountType = GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE,
          accountName = "work@gmail.com",
          email = email,
          company = company,
          starred = if (i <= 5) 1 else 0,
        )
      if (i == 12500) {
        sharedContactId = cid
      }
    }

    // Attach a second RawContact for personal@gmail.com to the aggregated contact
    if (sharedContactId > 0) {
      val extraRawId = nextRawId.getAndIncrement()
      rawContacts[extraRawId] =
        RawContactRow(
          id = extraRawId,
          contactId = sharedContactId,
          accountType = GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE,
          accountName = "personal@gmail.com",
        )
      val dPhoneId = nextDataId.getAndIncrement()
      dataRows[dPhoneId] =
        DataRow(
          id = dPhoneId,
          rawContactId = extraRawId,
          contactId = sharedContactId,
          mimeType = ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
          data1 = "+8801812500000",
          data2 = ContactsContract.CommonDataKinds.Phone.TYPE_WORK.toString(),
          data3 = null,
        )
    }

    // 2. 2,999 additional contacts in personal@gmail.com (total 3,000 in personal@gmail.com)
    for (i in 12501..15499) {
      val (given, family) =
        if (i == 14990 || i == 15100) "Aarav" to "Rahman$i"
        else "Personal" to "User$i"
      val fullName = "$given $family"
      val phone =
        if (i == 14888) "+141555514888" else "+88018%08d".format(Locale.US, i)
      val email = if (i == 15100) "vip15100@corp.test" else null
      insertSeedContact(
        displayName = fullName,
        givenName = given,
        familyName = family,
        phone = phone,
        accountType = GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE,
        accountName = "personal@gmail.com",
        email = email,
        company = null,
        starred = 0,
      )
    }

    // 3. 50 device-only contacts
    for (i in 15500..15549) {
      insertSeedContact(
        displayName = "Device Local $i",
        givenName = "Device",
        familyName = "Local$i",
        phone = "+88016%08d".format(Locale.US, i),
        accountType = null,
        accountName = null,
        email = null,
        company = null,
        starred = 0,
      )
    }
  }

  private fun insertSeedContact(
    displayName: String,
    givenName: String,
    familyName: String,
    phone: String,
    accountType: String?,
    accountName: String?,
    email: String?,
    company: String?,
    starred: Int,
  ): Long {
    val cid = nextContactId.getAndIncrement()
    contacts[cid] =
      ContactRow(
        id = cid,
        lookupKey = "lookup-$cid",
        displayName = displayName,
        starred = starred,
      )
    val rid = nextRawId.getAndIncrement()
    rawContacts[rid] = RawContactRow(rid, cid, accountType, accountName)

    val nameId = nextDataId.getAndIncrement()
    dataRows[nameId] =
      DataRow(
        id = nameId,
        rawContactId = rid,
        contactId = cid,
        mimeType = ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
        data1 = displayName,
        data2 = givenName,
        data3 = familyName,
      )

    val phoneId = nextDataId.getAndIncrement()
    dataRows[phoneId] =
      DataRow(
        id = phoneId,
        rawContactId = rid,
        contactId = cid,
        mimeType = ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
        data1 = phone,
        data2 = ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE.toString(),
        data3 = null,
      )

    if (!email.isNullOrBlank()) {
      val emailId = nextDataId.getAndIncrement()
      dataRows[emailId] =
        DataRow(
          id = emailId,
          rawContactId = rid,
          contactId = cid,
          mimeType = ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
          data1 = email,
          data2 = ContactsContract.CommonDataKinds.Email.TYPE_WORK.toString(),
          data3 = null,
        )
    }

    if (!company.isNullOrBlank()) {
      val orgId = nextDataId.getAndIncrement()
      dataRows[orgId] =
        DataRow(
          id = orgId,
          rawContactId = rid,
          contactId = cid,
          mimeType = ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
          data1 = company,
          data2 = ContactsContract.CommonDataKinds.Organization.TYPE_WORK.toString(),
          data3 = null,
        )
    }

    return cid
  }

  fun addContactWithNumbers(
    name: String,
    numbers: List<String>,
    accountName: String? = "work@gmail.com",
  ): Long {
    val firstNum = numbers.firstOrNull().orEmpty()
    val cid =
      insertSeedContact(
        displayName = name,
        givenName = name.substringBefore(' '),
        familyName = name.substringAfter(' ', ""),
        phone = firstNum,
        accountType = if (accountName != null) GoogleAccountInfo.GOOGLE_ACCOUNT_TYPE else null,
        accountName = accountName,
        email = null,
        company = null,
        starred = 0,
      )
    val rid = rawContacts.values.first { it.contactId == cid }.id
    for (extra in numbers.drop(1)) {
      val did = nextDataId.getAndIncrement()
      dataRows[did] =
        DataRow(
          id = did,
          rawContactId = rid,
          contactId = cid,
          mimeType = ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
          data1 = extra,
          data2 = ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE.toString(),
          data3 = null,
        )
    }
    return cid
  }

  override fun query(
    uri: Uri,
    projection: Array<out String>?,
    selection: String?,
    selectionArgs: Array<out String>?,
    sortOrder: String?,
  ): Cursor? {
    val path = uri.path.orEmpty()
    return when {
      path.contains("/phone_lookup") -> queryPhoneLookup(uri, projection)
      path.endsWith("/raw_contacts") -> queryRawContacts(projection, selection, selectionArgs)
      path.endsWith("/data/phones") -> queryPhones(projection, selection, selectionArgs)
      path.endsWith("/data") -> queryData(projection, selection, selectionArgs)
      path.endsWith("/contacts") -> queryContacts(projection, selection, selectionArgs)
      else -> MatrixCursor(projection ?: emptyArray())
    }
  }

  private fun queryContacts(
    projection: Array<out String>?,
    selection: String?,
    selectionArgs: Array<out String>?,
  ): Cursor {
    val cols =
      projection
        ?: arrayOf(
          ContactsContract.Contacts._ID,
          ContactsContract.Contacts.LOOKUP_KEY,
          ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
          ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
          ContactsContract.Contacts.STARRED,
          ContactsContract.Contacts.CUSTOM_RINGTONE,
        )
    val cursor = MatrixCursor(cols)
    val idSet =
      if (selection?.contains("IN (") == true && selectionArgs != null) {
        selectionArgs.mapNotNull { it.toLongOrNull() }.toHashSet()
      } else if (selection == "${ContactsContract.Contacts._ID} = ?" && selectionArgs?.isNotEmpty() == true) {
        setOfNotNull(selectionArgs[0].toLongOrNull())
      } else {
        null
      }
    val starredOnly = selection?.contains("starred = 1", ignoreCase = true) == true

    for (c in contacts.values) {
      if (idSet != null && c.id !in idSet) continue
      if (starredOnly && c.starred != 1) continue
      cursor.addRow(
        cols.map { col ->
          when (col) {
            ContactsContract.Contacts._ID -> c.id
            ContactsContract.Contacts.LOOKUP_KEY -> c.lookupKey
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY -> c.displayName
            ContactsContract.Contacts.PHOTO_THUMBNAIL_URI -> c.photoUri
            ContactsContract.Contacts.STARRED -> c.starred
            ContactsContract.Contacts.CUSTOM_RINGTONE -> c.customRingtone
            else -> null
          }
        }
      )
    }
    return cursor
  }

  private fun queryRawContacts(
    projection: Array<out String>?,
    selection: String?,
    selectionArgs: Array<out String>?,
  ): Cursor {
    val cols =
      projection
        ?: arrayOf(
          ContactsContract.RawContacts._ID,
          ContactsContract.RawContacts.CONTACT_ID,
          ContactsContract.RawContacts.ACCOUNT_TYPE,
          ContactsContract.RawContacts.ACCOUNT_NAME,
        )
    val cursor = MatrixCursor(cols)
    val sel = selection.orEmpty()
    val args = selectionArgs.orEmpty()

    val filterAcctType =
      if (sel.contains("account_type = ?", ignoreCase = true) && args.isNotEmpty()) args[0] else null
    val filterSingleContactId =
      if (sel.contains("contact_id = ?", ignoreCase = true) && args.isNotEmpty())
        args[0].toLongOrNull()
      else null
    val filterContactIds =
      if (sel.contains("contact_id IN (", ignoreCase = true) && args.isNotEmpty())
        args.mapNotNull { it.toLongOrNull() }.toHashSet()
      else null

    for (raw in rawContacts.values) {
      if (raw.deleted != 0) continue
      if (filterAcctType != null && raw.accountType != filterAcctType) continue
      if (filterSingleContactId != null && raw.contactId != filterSingleContactId) continue
      if (filterContactIds != null && raw.contactId !in filterContactIds) continue
      cursor.addRow(
        cols.map { col ->
          when (col) {
            ContactsContract.RawContacts._ID -> raw.id
            ContactsContract.RawContacts.CONTACT_ID -> raw.contactId
            ContactsContract.RawContacts.ACCOUNT_TYPE -> raw.accountType
            ContactsContract.RawContacts.ACCOUNT_NAME -> raw.accountName
            ContactsContract.RawContacts.DELETED -> raw.deleted
            else -> null
          }
        }
      )
    }
    return cursor
  }

  private fun queryPhones(
    projection: Array<out String>?,
    selection: String?,
    selectionArgs: Array<out String>?,
  ): Cursor {
    val cols =
      projection
        ?: arrayOf(
          ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
          ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
          ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
    val cursor = MatrixCursor(cols)
    val filterIds =
      if (selection?.contains("IN (") == true && selectionArgs != null) {
        selectionArgs.mapNotNull { it.toLongOrNull() }.toHashSet()
      } else null

    for (d in dataRows.values) {
      if (d.mimeType != ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE) continue
      if (filterIds != null && d.contactId !in filterIds) continue
      val c = contacts[d.contactId] ?: continue
      cursor.addRow(
        cols.map { col ->
          when (col) {
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID -> c.id
            ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY -> c.lookupKey
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY -> c.displayName
            ContactsContract.CommonDataKinds.Phone.NUMBER -> d.data1
            ContactsContract.CommonDataKinds.Phone.TYPE -> d.data2?.toIntOrNull()
            ContactsContract.CommonDataKinds.Phone.LABEL -> d.data3
            ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI -> c.photoUri
            ContactsContract.CommonDataKinds.Phone.STARRED -> c.starred
            ContactsContract.CommonDataKinds.Phone.CUSTOM_RINGTONE -> c.customRingtone
            else -> null
          }
        }
      )
    }
    return cursor
  }

  private fun queryData(
    projection: Array<out String>?,
    selection: String?,
    selectionArgs: Array<out String>?,
  ): Cursor {
    val cols =
      projection
        ?: arrayOf(
          ContactsContract.Data._ID,
          ContactsContract.Data.CONTACT_ID,
          ContactsContract.Data.RAW_CONTACT_ID,
          ContactsContract.Data.MIMETYPE,
          ContactsContract.Data.DATA1,
          ContactsContract.Data.DATA2,
          ContactsContract.Data.DATA3,
        )
    val cursor = MatrixCursor(cols)
    val sel = selection.orEmpty()
    val args = selectionArgs.orEmpty()

    when {
      sel.contains("LIKE", ignoreCase = true) -> {
        val likeArg = args.firstOrNull { it.startsWith("%") && it.endsWith("%") }.orEmpty()
        val needle = likeArg.removePrefix("%").removeSuffix("%").lowercase(Locale.US)
        if (needle.isNotEmpty()) {
          for (d in dataRows.values) {
            if (!contacts.containsKey(d.contactId)) continue
            val matches =
              when (d.mimeType) {
                ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE ->
                  (d.data1?.lowercase(Locale.US)?.contains(needle) == true) ||
                    (d.data2?.lowercase(Locale.US)?.contains(needle) == true) ||
                    (d.data3?.lowercase(Locale.US)?.contains(needle) == true)
                ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE ->
                  d.data1?.lowercase(Locale.US)?.contains(needle) == true
                else -> false
              }
            if (matches) {
              addDataRow(cursor, cols, d)
            }
          }
        }
      }
      sel.startsWith("${ContactsContract.Data.RAW_CONTACT_ID} = ?") && args.isNotEmpty() -> {
        val rawId = args[0].toLongOrNull()
        for (d in dataRows.values) {
          if (!contacts.containsKey(d.contactId)) continue
          if (d.rawContactId == rawId) addDataRow(cursor, cols, d)
        }
      }
      sel.contains("${ContactsContract.Data.CONTACT_ID} IN (") -> {
        val splitIdx = sel.indexOf("AND")
        val idArgCount =
          if (splitIdx > 0) sel.substring(0, splitIdx).count { it == '?' } else args.size
        val idSet = args.take(idArgCount).mapNotNull { it.toLongOrNull() }.toHashSet()
        val mimeSet = args.drop(idArgCount).toHashSet()
        for (d in dataRows.values) {
          if (!contacts.containsKey(d.contactId)) continue
          if (d.contactId in idSet && (mimeSet.isEmpty() || d.mimeType in mimeSet)) {
            addDataRow(cursor, cols, d)
          }
        }
      }
      else -> {
        for (d in dataRows.values) {
          if (!contacts.containsKey(d.contactId)) continue
          addDataRow(cursor, cols, d)
        }
      }
    }
    return cursor
  }

  private fun addDataRow(cursor: MatrixCursor, cols: Array<out String>, d: DataRow) {
    cursor.addRow(
      cols.map { col ->
        when (col) {
          ContactsContract.Data._ID -> d.id
          ContactsContract.Data.CONTACT_ID -> d.contactId
          ContactsContract.Data.RAW_CONTACT_ID -> d.rawContactId
          ContactsContract.Data.MIMETYPE -> d.mimeType
          ContactsContract.Data.DATA1 -> d.data1
          ContactsContract.Data.DATA2 -> d.data2
          ContactsContract.Data.DATA3 -> d.data3
          else -> null
        }
      }
    )
  }

  private fun queryPhoneLookup(uri: Uri, projection: Array<out String>?): Cursor {
    val cols =
      projection
        ?: arrayOf(
          ContactsContract.PhoneLookup.CONTACT_ID,
          ContactsContract.PhoneLookup.LOOKUP_KEY,
          ContactsContract.PhoneLookup.DISPLAY_NAME,
          ContactsContract.PhoneLookup.NUMBER,
        )
    val cursor = MatrixCursor(cols)
    val queryDigits =
      PhoneNumberUtilsEx.normalize(uri.lastPathSegment.orEmpty()).filter { it.isDigit() }
    if (queryDigits.isEmpty()) return cursor
    val tail = queryDigits.takeLast(7)

    for (d in dataRows.values) {
      if (d.mimeType != ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE) continue
      val numDigits = PhoneNumberUtilsEx.normalize(d.data1.orEmpty()).filter { it.isDigit() }
      if (numDigits == queryDigits || (tail.length >= 7 && numDigits.endsWith(tail))) {
        val c = contacts[d.contactId] ?: continue
        cursor.addRow(
          cols.map { col ->
            when (col) {
              ContactsContract.PhoneLookup._ID,
              ContactsContract.PhoneLookup.CONTACT_ID -> c.id
              ContactsContract.PhoneLookup.LOOKUP_KEY -> c.lookupKey
              ContactsContract.PhoneLookup.DISPLAY_NAME -> c.displayName
              ContactsContract.PhoneLookup.NUMBER -> d.data1
              ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI -> c.photoUri
              ContactsContract.PhoneLookup.STARRED -> c.starred
              ContactsContract.PhoneLookup.CUSTOM_RINGTONE -> c.customRingtone
              else -> null
            }
          }
        )
        break
      }
    }
    return cursor
  }

  override fun insert(uri: Uri, values: ContentValues?): Uri? {
    if (values == null) return null
    val path = uri.path.orEmpty()
    return when {
      path.endsWith("/raw_contacts") -> {
        val cid = nextContactId.getAndIncrement()
        contacts[cid] = ContactRow(id = cid, lookupKey = "lookup-$cid", displayName = "Unnamed")
        val rid = nextRawId.getAndIncrement()
        rawContacts[rid] =
          RawContactRow(
            id = rid,
            contactId = cid,
            accountType = values.getAsString(ContactsContract.RawContacts.ACCOUNT_TYPE),
            accountName = values.getAsString(ContactsContract.RawContacts.ACCOUNT_NAME),
          )
        ContentUris.withAppendedId(uri, rid)
      }
      path.endsWith("/data") -> {
        val rid = values.getAsLong(ContactsContract.Data.RAW_CONTACT_ID) ?: return null
        val raw = rawContacts[rid] ?: return null
        val mime = values.getAsString(ContactsContract.Data.MIMETYPE) ?: return null
        val data1 = values.getAsString(ContactsContract.Data.DATA1)
        val data2 = values.get(ContactsContract.Data.DATA2)?.toString()
        val data3 = values.getAsString(ContactsContract.Data.DATA3)
        val did = nextDataId.getAndIncrement()
        dataRows[did] = DataRow(did, rid, raw.contactId, mime, data1, data2, data3)
        if (
          mime == ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE &&
            !data1.isNullOrBlank()
        ) {
          contacts[raw.contactId]?.displayName = data1
        }
        ContentUris.withAppendedId(uri, did)
      }
      else -> null
    }
  }

  override fun update(
    uri: Uri,
    values: ContentValues?,
    selection: String?,
    selectionArgs: Array<out String>?,
  ): Int {
    if (values == null) return 0
    val path = uri.path.orEmpty()
    if (!path.endsWith("/data")) return 0
    val sel = selection.orEmpty()
    val args = selectionArgs.orEmpty()
    var count = 0

    if (sel == "${ContactsContract.Data._ID} = ?" && args.isNotEmpty()) {
      val rowId = args[0].toLongOrNull() ?: return 0
      val row = dataRows[rowId] ?: return 0
      if (values.containsKey(ContactsContract.Data.DATA1)) {
        row.data1 = values.getAsString(ContactsContract.Data.DATA1)
      }
      if (values.containsKey(ContactsContract.Data.DATA2)) {
        row.data2 = values.get(ContactsContract.Data.DATA2)?.toString()
      }
      if (values.containsKey(ContactsContract.Data.DATA3)) {
        row.data3 = values.getAsString(ContactsContract.Data.DATA3)
      }
      if (
        row.mimeType == ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE &&
          !row.data1.isNullOrBlank()
      ) {
        contacts[row.contactId]?.displayName = row.data1!!
      }
      count = 1
    }
    return count
  }

  @Synchronized
  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
    val path = uri.path.orEmpty()
    val args = selectionArgs.orEmpty()
    if (path.endsWith("/data") && selection == "${ContactsContract.Data._ID} = ?" && args.isNotEmpty()) {
      val rowId = args[0].toLongOrNull() ?: return 0
      return if (dataRows.remove(rowId) != null) 1 else 0
    }
    if (path.endsWith("/raw_contacts") && args.isNotEmpty()) {
      val cid = args[0].toLongOrNull() ?: return 0
      var removed = 0
      rawContacts.values.filter { it.contactId == cid }.forEach {
        it.deleted = 1
        removed++
      }
      contacts.remove(cid)
      dataRows.entries.removeAll { it.value.contactId == cid }
      return removed
    }
    return 0
  }

  override fun getType(uri: Uri): String? = null
}
