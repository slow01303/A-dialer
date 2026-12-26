package com.example

import com.example.data.account.GoogleAccountManager
import com.example.data.groups.ContactGroupRepository
import com.example.data.local.ContactGroupMemberEntity
import com.example.data.stats.CallStatisticsRepository
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.CallLogEntry
import com.example.domain.model.CallType
import com.example.domain.model.ContactItem
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.GroupSortOrder
import com.example.domain.model.PhoneNumberEntry
import com.example.domain.model.StatsDateFilter
import com.example.util.PhoneNumberUtilsEx
import com.example.util.SmartNumberParser
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  private fun sampleContacts(): List<ContactItem> =
    listOf(
      ContactItem(
        id = "1",
        lookupKey = "k1",
        displayName = "Alice Mercer",
        primaryNumber = "415-555-0101",
        allNumbers = listOf(PhoneNumberEntry("415-555-0101", "4155550101", "Mobile")),
        isStarred = true,
        googleAccountNames = setOf("alice.personal@gmail.com"),
      ),
      ContactItem(
        id = "2",
        lookupKey = "k2",
        displayName = "Bob Carter",
        primaryNumber = "212-555-0188",
        allNumbers = listOf(PhoneNumberEntry("212-555-0188", "2125550188", "Work")),
        googleAccountNames = setOf("bob.work@gmail.com", "alice.personal@gmail.com"),
      ),
      ContactItem(
        id = "3",
        lookupKey = "k3",
        displayName = "Charlie Local",
        primaryNumber = "212-555-0188",
        allNumbers = listOf(PhoneNumberEntry("212-555-0188", "2125550188", "Mobile")),
        googleAccountNames = emptySet(),
      ),
      ContactItem(
        id = "4",
        lookupKey = "k4",
        displayName = "Tasnim Rahman",
        primaryNumber = "+8801712345678",
        allNumbers = listOf(PhoneNumberEntry("+8801712345678", "+8801712345678", "Mobile")),
        googleAccountNames = setOf("tasnim@gmail.com"),
      ),
    )

  @Test
  fun `normalize preserves leading plus and strips formatting`() {
    assertEquals("+14155550199", PhoneNumberUtilsEx.normalize("+1 (415) 555-0199"))
    assertEquals("5551234", PhoneNumberUtilsEx.normalize("555-1234"))
    assertEquals("*675551212", PhoneNumberUtilsEx.normalize("*67 555 1212"))
  }

  @Test
  fun `t9 search matches contact name and phone digits`() {
    val contacts = sampleContacts()

    // "254" -> A(2) L(5) I(4)
    val byName = PhoneNumberUtilsEx.searchT9(contacts, "254")
    assertEquals(1, byName.size)
    assertEquals("Alice Mercer", byName.first().contact.displayName)

    val byNumber = PhoneNumberUtilsEx.searchT9(contacts, "0188")
    assertTrue(byNumber.any { it.contact.displayName == "Bob Carter" })
  }

  @Test
  fun `google account filtering supports single multi aggregate and empty selection`() {
    val contacts = sampleContacts()

    val allMode =
      GoogleAccountManager.filterContactsBySelectedAccounts(
        contacts = contacts,
        selectedGoogleAccounts = emptySet(),
        sourceFilter = ContactSourceFilter.ALL_CONTACTS,
      )
    assertEquals(4, allMode.size)

    val emptySelected =
      GoogleAccountManager.filterContactsBySelectedAccounts(
        contacts = contacts,
        selectedGoogleAccounts = emptySet(),
        sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
      )
    assertEquals(0, emptySelected.size)

    // Aggregate contact Bob belongs to bob.work and alice.personal -> matches single selection
    val workOnly =
      GoogleAccountManager.filterContactsBySelectedAccounts(
        contacts = contacts,
        selectedGoogleAccounts = setOf("bob.work@gmail.com"),
        sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
      )
    assertEquals(listOf("Bob Carter"), workOnly.map { it.displayName })

    // Selecting alice.personal includes both Alice and aggregate Bob
    val personalSelected =
      GoogleAccountManager.filterContactsBySelectedAccounts(
        contacts = contacts,
        selectedGoogleAccounts = setOf("alice.personal@gmail.com"),
        sourceFilter = ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
      )
    assertEquals(listOf("Alice Mercer", "Bob Carter"), personalSelected.map { it.displayName })
  }

  @Test
  fun `duplicate detector groups contacts sharing normalized phone digits`() {
    val duplicates = DialerSystemRepository.detectDuplicates(sampleContacts())
    assertEquals(1, duplicates.size)
    assertEquals(
      listOf("Bob Carter", "Charlie Local"),
      duplicates.first().contacts.map { it.displayName },
    )
  }

  @Test
  fun `chronometer and duration formatters produce expected strings`() {
    assertEquals("02:05", PhoneNumberUtilsEx.formatChronometer(125_000L))
    assertEquals("1:01:01", PhoneNumberUtilsEx.formatChronometer(3_661_000L))
    assertEquals("2m 05s", PhoneNumberUtilsEx.formatCallDuration(125L))
  }

  @Test
  fun `smart number parser handles bangladesh and international formats and rejects invalid prefixes`() {
    val contacts = sampleContacts()

    val bdPlus = SmartNumberParser.parseSingleNumber("+8801712345678", contacts)
    assertNotNull(bdPlus)
    assertEquals("+8801712345678", bdPlus!!.e164Normalized)
    assertTrue(bdPlus.isBangladeshNumber)
    assertEquals("BD", bdPlus.regionCode)
    assertEquals("Tasnim Rahman", bdPlus.matchedContact?.displayName)

    val bdNoPlus = SmartNumberParser.parseSingleNumber("8801812345678", contacts)
    assertNotNull(bdNoPlus)
    assertEquals("+8801812345678", bdNoPlus!!.e164Normalized)

    val bdLocal = SmartNumberParser.parseSingleNumber("01912345678", contacts)
    assertNotNull(bdLocal)
    assertEquals("+8801912345678", bdLocal!!.e164Normalized)

    // Invalid BD operator 011
    val bdInvalid = SmartNumberParser.parseSingleNumber("01112345678", contacts)
    assertNull(bdInvalid)

    val usNumber = SmartNumberParser.parseSingleNumber("+1 202 456 1111", contacts, defaultRegion = "US")
    assertNotNull(usNumber)
    assertEquals("+12024561111", usNumber!!.e164Normalized)
    assertEquals("US", usNumber.regionCode)

    val multi =
      SmartNumberParser.extractPhoneNumbers(
        "Please call 01712345678 or +44 20 7946 0958, ignore ref 12345.",
        contacts,
      )
    assertEquals(2, multi.size)
    assertTrue(multi.any { it.e164Normalized == "+8801712345678" })
    assertTrue(multi.any { it.e164Normalized == "+442079460958" })
  }

  @Test
  fun `call statistics computes counts averages top contacts and date filters accurately`() {
    val now = 1_750_000_000_000L
    val entries =
      listOf(
        CallLogEntry(1L, "4155550101", "4155550101", "415-555-0101", "Alice", CallType.INCOMING, now - 10_000L, 120L),
        CallLogEntry(2L, "4155550101", "4155550101", "415-555-0101", "Alice", CallType.OUTGOING, now - 20_000L, 60L),
        CallLogEntry(3L, "2125550188", "2125550188", "212-555-0188", "Bob", CallType.MISSED, now - 30_000L, 0L),
        CallLogEntry(4L, "2125550188", "2125550188", "212-555-0188", "Bob", CallType.REJECTED, now - 40_000L, 0L),
        CallLogEntry(5L, "9999999999", "9999999999", "9999999999", null, CallType.OUTGOING, now - TimeUnit.DAYS.toMillis(20), 300L),
      )

    val (start7d, end7d) = CallStatisticsRepository.dateRangeMillis(StatsDateFilter.LAST_7_DAYS, null, null, now)
    val summary = CallStatisticsRepository.computeStatistics(entries, start7d, end7d)

    assertEquals(4, summary.totalCalls)
    assertEquals(1, summary.incomingCalls)
    assertEquals(1, summary.outgoingCalls)
    assertEquals(1, summary.missedCalls)
    assertEquals(1, summary.rejectedCalls)
    assertEquals(2, summary.answeredCalls)
    assertEquals(180L, summary.totalDurationSeconds)
    assertEquals(90L, summary.averageDurationSeconds)
    assertEquals("Alice", summary.frequentContacts.first().displayName)
    assertEquals(120L, summary.longestCalls.first().durationSeconds)
    assertTrue(summary.dailyStats.isNotEmpty())
  }

  @Test
  fun `contact group member resolution handles sorting and deleted contacts safely`() {
    val contacts = sampleContacts().associateBy { it.id }
    val members =
      listOf(
        ContactGroupMemberEntity(1L, "2", "k2", "Bob Carter", "212-555-0188", null, addedAtMillis = 100L),
        ContactGroupMemberEntity(1L, "1", "k1", "Alice Mercer", "415-555-0101", null, addedAtMillis = 300L),
        ContactGroupMemberEntity(1L, "999", "k999", "Deleted Friend", "555-0000", null, addedAtMillis = 200L),
      )
    val calls =
      listOf(
        CallLogEntry(1L, "2125550188", "2125550188", "212-555-0188", "Bob", CallType.OUTGOING, 1000L, 10L),
        CallLogEntry(2L, "2125550188", "2125550188", "212-555-0188", "Bob", CallType.INCOMING, 2000L, 20L),
      )

    val byName = ContactGroupRepository.resolveGroupMembers(members, contacts, calls, GroupSortOrder.NAME)
    assertEquals(listOf("Alice Mercer", "Bob Carter", "Deleted Friend"), byName.map { it.displayName })
    assertTrue(byName.last().isDeletedFromDevice)

    val byRecent = ContactGroupRepository.resolveGroupMembers(members, contacts, calls, GroupSortOrder.RECENTLY_ADDED)
    assertEquals("Alice Mercer", byRecent.first().displayName)

    val byFreq = ContactGroupRepository.resolveGroupMembers(members, contacts, calls, GroupSortOrder.FREQUENTLY_CONTACTED)
    assertEquals("Bob Carter", byFreq.first().displayName)
    assertEquals(2, byFreq.first().callCount)
  }
}
