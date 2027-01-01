package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DialerPreferencesRepository
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.GoogleAccountInfo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ContactsMissingRecoveryRobolectricTest {

  @Test
  fun `isGoogleOrMailAccountType matches Google and mail providers while excluding messengers`() {
    assertTrue(GoogleAccountInfo.isGoogleOrMailAccountType("com.google"))
    assertTrue(GoogleAccountInfo.isGoogleOrMailAccountType("com.google.android.gm.exchange"))
    assertTrue(GoogleAccountInfo.isGoogleOrMailAccountType("com.google.android.gm.legacyimap"))
    assertTrue(GoogleAccountInfo.isGoogleOrMailAccountType("com.android.exchange"))
    assertTrue(GoogleAccountInfo.isGoogleOrMailAccountType("com.microsoft.office.outlook"))
    assertTrue(GoogleAccountInfo.isGoogleOrMailAccountType("org.davdroid"))

    assertFalse(GoogleAccountInfo.isGoogleOrMailAccountType("com.whatsapp"))
    assertFalse(GoogleAccountInfo.isGoogleOrMailAccountType("com.android.localphone"))
    assertFalse(GoogleAccountInfo.isGoogleOrMailAccountType(""))
  }

  @Test
  fun `extractPhoneFromWhatsAppJid parses valid phone JIDs and rejects invalid values`() {
    assertEquals(
      "+15551234567",
      GoogleAccountInfo.extractPhoneFromWhatsAppJid("15551234567@s.whatsapp.net"),
    )
    assertEquals(
      "+8801712345678",
      GoogleAccountInfo.extractPhoneFromWhatsAppJid("8801712345678@s.whatsapp.net"),
    )
    assertNull(GoogleAccountInfo.extractPhoneFromWhatsAppJid("1234@s.whatsapp.net"))
    assertNull(GoogleAccountInfo.extractPhoneFromWhatsAppJid("group@g.us"))
    assertNull(GoogleAccountInfo.extractPhoneFromWhatsAppJid(""))
  }

  @Test
  fun `reconcileRemovedGoogleAccounts matches case-insensitively and falls back to ALL_CONTACTS when empty`() =
    runBlocking {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val repo = DialerPreferencesRepository(context)

      // Case-insensitive retention
      repo.addKnownGoogleAccount("Alice@Gmail.com")
      repo.reconcileRemovedGoogleAccounts(setOf("alice@gmail.com"))
      val afterCaseMatch = repo.preferencesFlow.first()
      assertTrue(afterCaseMatch.selectedGoogleAccounts.contains("Alice@Gmail.com"))
      assertEquals(ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS, afterCaseMatch.contactSourceFilter)

      // When active device accounts no longer include the selected account, reset to ALL_CONTACTS
      repo.reconcileRemovedGoogleAccounts(setOf("other@gmail.com"))
      val afterRemoved = repo.preferencesFlow.first()
      assertTrue(afterRemoved.selectedGoogleAccounts.isEmpty())
      assertEquals(ContactSourceFilter.ALL_CONTACTS, afterRemoved.contactSourceFilter)
    }
}
