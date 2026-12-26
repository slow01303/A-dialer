package com.example.util

import android.telephony.PhoneNumberUtils
import com.example.domain.model.ContactItem
import com.example.domain.model.T9SearchResult
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object PhoneNumberUtilsEx {

  fun normalize(raw: String): String {
    if (raw.isBlank()) return ""
    val trimmed = raw.trim()
    val hasLeadingPlus = trimmed.startsWith("+")
    val digitsOnly = buildString {
      trimmed.forEach { ch ->
        if (ch.isDigit() || ch == '*' || ch == '#') append(ch)
      }
    }
    return if (hasLeadingPlus && digitsOnly.isNotEmpty()) "+$digitsOnly" else digitsOnly
  }

  fun formatDisplayNumber(raw: String): String {
    if (raw.isBlank()) return ""
    return try {
      PhoneNumberUtils.formatNumber(raw, Locale.getDefault().country) ?: raw
    } catch (_: Throwable) {
      raw
    }
  }

  fun charToT9Digit(ch: Char): Char? =
    when (ch.uppercaseChar()) {
      'A', 'B', 'C' -> '2'
      'D', 'E', 'F' -> '3'
      'G', 'H', 'I' -> '4'
      'J', 'K', 'L' -> '5'
      'M', 'N', 'O' -> '6'
      'P', 'Q', 'R', 'S' -> '7'
      'T', 'U', 'V' -> '8'
      'W', 'X', 'Y', 'Z' -> '9'
      in '0'..'9' -> ch
      else -> null
    }

  fun textToT9Digits(text: String): String =
    buildString(text.length) {
      for (ch in text) {
        val mapped = charToT9Digit(ch)
        if (mapped != null) append(mapped)
      }
    }

  fun searchT9(contacts: List<ContactItem>, queryDigits: String): List<T9SearchResult> {
    val cleanQuery = queryDigits.filter { it.isDigit() || it == '+' }
    if (cleanQuery.isEmpty()) return emptyList()
    val pureDigits = cleanQuery.filter { it.isDigit() }

    val results = mutableListOf<T9SearchResult>()

    for (contact in contacts) {
      var bestResult: T9SearchResult? = null

      // 1. Match against contact name T9 mapping (excluding '+' queries)
      if (pureDigits.isNotEmpty() && !cleanQuery.startsWith("+")) {
        val nameT9Match = findNameT9Match(contact.displayName, pureDigits)
        if (nameT9Match != null) {
          val score = if (nameT9Match.first == 0) 100 else 75
          bestResult =
            T9SearchResult(
              contact = contact,
              matchedNumber = contact.primaryNumber,
              matchScore = score + (if (contact.isStarred) 10 else 0),
              matchedNameRange = nameT9Match,
            )
        }
      }

      // 2. Match against contact phone numbers
      for (numEntry in contact.allNumbers) {
        val norm = numEntry.normalizedNumber
        val idx = norm.indexOf(cleanQuery)
        val digitNorm = norm.filter { it.isDigit() }
        val digitIdx = if (idx < 0 && pureDigits.isNotEmpty()) digitNorm.indexOf(pureDigits) else -1
        if (idx >= 0 || digitIdx >= 0) {
          val effectiveIdx = if (idx >= 0) idx else digitIdx
          val score = if (effectiveIdx == 0) 90 else 60
          val candidate =
            T9SearchResult(
              contact = contact,
              matchedNumber = numEntry.number,
              matchScore = score + (if (contact.isStarred) 10 else 0),
              matchedNameRange = bestResult?.matchedNameRange,
              matchedNumberRange =
                if (idx >= 0) idx until (idx + cleanQuery.length)
                else digitIdx until (digitIdx + pureDigits.length),
            )
          if (bestResult == null || candidate.matchScore > bestResult.matchScore) {
            bestResult = candidate
          }
        }
      }

      if (bestResult != null) {
        results.add(bestResult)
      }
    }

    return results.sortedWith(
      compareByDescending<T9SearchResult> { it.matchScore }.thenBy { it.contact.displayName }
    )
  }

  private fun findNameT9Match(name: String, queryDigits: String): IntRange? {
    // Map each searchable char in `name` to its original string index + T9 digit
    val indexedDigits = mutableListOf<Pair<Int, Char>>()
    for (i in name.indices) {
      val digit = charToT9Digit(name[i])
      if (digit != null) {
        indexedDigits.add(i to digit)
      }
    }
    if (indexedDigits.size < queryDigits.length) return null
    val t9String = buildString(indexedDigits.size) { indexedDigits.forEach { append(it.second) } }
    val matchIndex = t9String.indexOf(queryDigits)
    if (matchIndex < 0) return null
    val startOrig = indexedDigits[matchIndex].first
    val endOrig = indexedDigits[matchIndex + queryDigits.length - 1].first
    return startOrig..endOrig
  }

  fun formatCallDuration(seconds: Long): String {
    if (seconds <= 0L) return "0s"
    val hrs = seconds / 3600
    val mins = (seconds % 3600) / 60
    val secs = seconds % 60
    return when {
      hrs > 0 -> String.format(Locale.getDefault(), "%dh %02dm %02ds", hrs, mins, secs)
      mins > 0 -> String.format(Locale.getDefault(), "%dm %02ds", mins, secs)
      else -> "${secs}s"
    }
  }

  fun formatChronometer(elapsedMillis: Long): String {
    val totalSeconds = (elapsedMillis.coerceAtLeast(0L)) / 1000L
    val hrs = totalSeconds / 3600
    val mins = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hrs > 0) {
      String.format(Locale.getDefault(), "%d:%02d:%02d", hrs, mins, secs)
    } else {
      String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
    }
  }

  fun formatRelativeTimestamp(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    val diff = nowMillis - timestampMillis
    if (diff < 60_000L) return "Just now"
    if (diff < 3_600_000L) return "${diff / 60_000L}m ago"

    val calNow = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val calThen = Calendar.getInstance().apply { timeInMillis = timestampMillis }
    val sameDay =
      calNow.get(Calendar.YEAR) == calThen.get(Calendar.YEAR) &&
        calNow.get(Calendar.DAY_OF_YEAR) == calThen.get(Calendar.DAY_OF_YEAR)

    return if (sameDay) {
      SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMillis))
    } else {
      val yesterday = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        add(Calendar.DAY_OF_YEAR, -1)
      }
      val isYesterday =
        yesterday.get(Calendar.YEAR) == calThen.get(Calendar.YEAR) &&
          yesterday.get(Calendar.DAY_OF_YEAR) == calThen.get(Calendar.DAY_OF_YEAR)
      if (isYesterday) {
        "Yesterday"
      } else {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMillis))
      }
    }
  }
}
