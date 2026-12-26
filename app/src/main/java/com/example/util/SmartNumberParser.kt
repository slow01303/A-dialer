package com.example.util

import com.example.domain.model.ContactItem
import com.example.domain.model.SmartNumberMatch
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.Phonenumber
import java.util.Locale

/**
 * Smart phone-number extraction, validation, and normalization built on Google's libphonenumber,
 * with specialized support for Bangladesh numbers (+8801XXXXXXXXX / 8801XXXXXXXXX / 01XXXXXXXXX)
 * as well as international numbers.
 */
object SmartNumberParser {

  private val phoneUtil: PhoneNumberUtil by lazy { PhoneNumberUtil.getInstance() }
  private val candidateRegex = Regex("""(?<!\d)(\+?\d[\d\s\-().]{6,20}\d)(?!\d)""")
  private val bdOperatorPrefixRegex = Regex("""^01[3-9]\d{8}$""")

  fun extractPhoneNumbers(
    rawText: String,
    contacts: List<ContactItem> = emptyList(),
    defaultRegion: String = inferDefaultRegion(),
  ): List<SmartNumberMatch> {
    if (rawText.isBlank()) return emptyList()
    val results = mutableListOf<SmartNumberMatch>()
    val seenE164 = mutableSetOf<String>()

    // 1. Run libphonenumber's PhoneNumberMatcher across multiple likely regions (BD + device locale)
    val regionsToScan = listOf("BD", defaultRegion, "US").distinct()
    for (region in regionsToScan) {
      val matches =
        runCatching {
            phoneUtil.findNumbers(rawText, region, PhoneNumberUtil.Leniency.POSSIBLE, Long.MAX_VALUE)
          }
          .getOrNull() ?: continue
      for (match in matches) {
        val parsed = match.number()
        val evaluated = evaluateParsedNumber(match.rawString(), parsed, contacts)
        if (evaluated != null && evaluated.isValid && seenE164.add(evaluated.e164Normalized)) {
          results.add(evaluated)
        }
      }
    }

    // 2. Fallback regex pass for unspaced BD local / 8801... variants embedded in text
    candidateRegex.findAll(rawText).forEach { m ->
      val token = m.value.trim()
      val single = parseSingleNumber(token, contacts, defaultRegion)
      if (single != null && single.isValid && seenE164.add(single.e164Normalized)) {
        results.add(single)
      }
    }

    return results
  }

  fun parseSingleNumber(
    rawInput: String,
    contacts: List<ContactItem> = emptyList(),
    defaultRegion: String = inferDefaultRegion(),
  ): SmartNumberMatch? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null

    // Handle explicit Bangladesh without '+' such as 8801712345678
    val compact = trimmed.filter { it.isDigit() || it == '+' }
    val normalizedAttempt =
      when {
        compact.startsWith("8801") && compact.length == 13 -> "+$compact"
        else -> trimmed
      }

    // Try BD first if it looks like BD (starts with +880, 8801, or 01...)
    val isLikelyBd =
      compact.startsWith("+880") ||
        (compact.startsWith("8801") && compact.length == 13) ||
        (compact.startsWith("01") && compact.length == 11)

    val region = if (isLikelyBd) "BD" else defaultRegion
    val parsed =
      runCatching { phoneUtil.parse(normalizedAttempt, region) }.getOrNull() ?: return null
    return evaluateParsedNumber(trimmed, parsed, contacts)
  }

  private fun evaluateParsedNumber(
    originalText: String,
    parsed: Phonenumber.PhoneNumber,
    contacts: List<ContactItem>,
  ): SmartNumberMatch? {
    val regionCode = phoneUtil.getRegionCodeForNumber(parsed).orEmpty()
    val e164 = phoneUtil.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)
    val isBd = parsed.countryCode == 880 || regionCode == "BD"

    val isValid =
      if (isBd) {
        val national = phoneUtil.format(parsed, PhoneNumberUtil.PhoneNumberFormat.NATIONAL).filter { it.isDigit() }
        phoneUtil.isValidNumberForRegion(parsed, "BD") && bdOperatorPrefixRegex.matches(national)
      } else {
        phoneUtil.isValidNumber(parsed)
      }

    if (!isValid) return null

    val numberType = phoneUtil.getNumberType(parsed)
    val typeLabel =
      when (numberType) {
        PhoneNumberUtil.PhoneNumberType.MOBILE -> "Mobile"
        PhoneNumberUtil.PhoneNumberType.FIXED_LINE -> "Landline"
        PhoneNumberUtil.PhoneNumberType.FIXED_LINE_OR_MOBILE -> "Phone"
        PhoneNumberUtil.PhoneNumberType.TOLL_FREE -> "Toll-Free"
        else -> "Number"
      }

    val display =
      if (isBd && originalText.filter { it.isDigit() }.startsWith("01")) {
        phoneUtil.format(parsed, PhoneNumberUtil.PhoneNumberFormat.NATIONAL)
      } else {
        phoneUtil.format(parsed, PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL)
      }

    val digitsTail = e164.filter { it.isDigit() }.takeLast(10)
    val matchedContact =
      contacts.firstOrNull { contact ->
        contact.allNumbers.any { entry ->
          val entryDigits = entry.normalizedNumber.filter { it.isDigit() }
          entry.normalizedNumber == e164 ||
            (digitsTail.length >= 7 && entryDigits.endsWith(digitsTail))
        }
      }

    return SmartNumberMatch(
      originalText = originalText,
      displayFormatted = display.ifBlank { originalText },
      e164Normalized = e164,
      regionCode = regionCode.ifBlank { if (isBd) "BD" else "" },
      isValid = true,
      isBangladeshNumber = isBd,
      numberTypeLabel = typeLabel,
      matchedContact = matchedContact,
    )
  }

  private fun inferDefaultRegion(): String {
    val c = Locale.getDefault().country
    return if (c.length == 2) c.uppercase(Locale.US) else "BD"
  }
}
