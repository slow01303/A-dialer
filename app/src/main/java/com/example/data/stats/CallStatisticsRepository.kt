package com.example.data.stats

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.domain.model.CallLogEntry
import com.example.domain.model.CallStatisticsSummary
import com.example.domain.model.CallType
import com.example.domain.model.ContactCallStat
import com.example.domain.model.DailyCallStat
import com.example.domain.model.StatsDateFilter
import com.example.util.PhoneNumberUtilsEx
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CallStatisticsRepository(private val context: Context) {

  suspend fun exportStatsCsvToUri(
    uri: Uri,
    summary: CallStatisticsSummary,
    filterLabel: String,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val sb = StringBuilder()
        sb.appendLine("A-Dailer Call Statistics Report,$filterLabel")
        sb.appendLine("Metric,Value")
        sb.appendLine("Total Calls,${summary.totalCalls}")
        sb.appendLine("Incoming Calls,${summary.incomingCalls}")
        sb.appendLine("Outgoing Calls,${summary.outgoingCalls}")
        sb.appendLine("Missed Calls,${summary.missedCalls}")
        sb.appendLine("Rejected Calls,${summary.rejectedCalls}")
        sb.appendLine(
          "Total Duration,${PhoneNumberUtilsEx.formatCallDuration(summary.totalDurationSeconds)}"
        )
        sb.appendLine(
          "Incoming Total Duration,${PhoneNumberUtilsEx.formatCallDuration(summary.incomingDurationSeconds)}"
        )
        sb.appendLine(
          "Outgoing Total Duration,${PhoneNumberUtilsEx.formatCallDuration(summary.outgoingDurationSeconds)}"
        )
        summary.highestIncomingCall?.let { hi ->
          val who = (hi.cachedName?.takeIf { it.isNotBlank() } ?: hi.formattedNumber).replace("\"", "\"\"")
          sb.appendLine(
            "Highest Incoming Call,${PhoneNumberUtilsEx.formatCallDuration(hi.durationSeconds)} with \"$who\""
          )
        }
        summary.highestOutgoingCall?.let { ho ->
          val who = (ho.cachedName?.takeIf { it.isNotBlank() } ?: ho.formattedNumber).replace("\"", "\"\"")
          sb.appendLine(
            "Highest Outgoing Call,${PhoneNumberUtilsEx.formatCallDuration(ho.durationSeconds)} with \"$who\""
          )
        }
        sb.appendLine(
          "Average Duration,${PhoneNumberUtilsEx.formatCallDuration(summary.averageDurationSeconds)}"
        )
        sb.appendLine("Peak Calling Day,${summary.peakCallingDay} (${summary.peakCallingDayCount})")
        sb.appendLine()
        sb.appendLine("Top Contact,Number,Total Calls,Incoming,Outgoing,Missed,Total Duration,Avg Duration")
        summary.frequentContacts.forEach { c ->
          val escapedName = "\"${c.displayName.replace("\"", "\"\"")}\""
          sb.appendLine(
            "$escapedName,${c.phoneNumber},${c.totalCalls},${c.incomingCalls},${c.outgoingCalls},${c.missedCalls},${PhoneNumberUtilsEx.formatCallDuration(c.totalDurationSeconds)},${PhoneNumberUtilsEx.formatCallDuration(c.averageDurationSeconds)}"
          )
        }
        context.contentResolver.openOutputStream(uri)?.use { out ->
          out.write(sb.toString().toByteArray(Charsets.UTF_8))
          out.flush()
        } ?: error("Unable to open CSV output stream.")
        "Exported call statistics CSV."
      }
    }

  suspend fun exportStatsPdfToUri(
    uri: Uri,
    summary: CallStatisticsSummary,
    filterLabel: String,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint =
          Paint().apply {
            color = Color.parseColor("#1A73E8")
            textSize = 20f
            isFakeBoldText = true
          }
        val headerPaint =
          Paint().apply {
            color = Color.parseColor("#111827")
            textSize = 14f
            isFakeBoldText = true
          }
        val bodyPaint =
          Paint().apply {
            color = Color.parseColor("#374151")
            textSize = 11.5f
          }

        var y = 48f
        canvas.drawText("A-Dailer Call Statistics", 36f, y, titlePaint)
        y += 22f
        canvas.drawText("Period: $filterLabel", 36f, y, bodyPaint)
        y += 28f

        canvas.drawText("Overview", 36f, y, headerPaint)
        y += 18f
        val highestInLabel =
          summary.highestIncomingCall?.let { hi ->
            val who = hi.cachedName?.takeIf { it.isNotBlank() } ?: hi.formattedNumber
            "${PhoneNumberUtilsEx.formatCallDuration(hi.durationSeconds)} ($who)"
          } ?: "—"
        val highestOutLabel =
          summary.highestOutgoingCall?.let { ho ->
            val who = ho.cachedName?.takeIf { it.isNotBlank() } ?: ho.formattedNumber
            "${PhoneNumberUtilsEx.formatCallDuration(ho.durationSeconds)} ($who)"
          } ?: "—"
        val lines =
          listOf(
            "Total Calls: ${summary.totalCalls}   |   Answered: ${summary.answeredCalls}",
            "Incoming: ${summary.incomingCalls} (${PhoneNumberUtilsEx.formatCallDuration(summary.incomingDurationSeconds)})   |   Outgoing: ${summary.outgoingCalls} (${PhoneNumberUtilsEx.formatCallDuration(summary.outgoingDurationSeconds)})",
            "Missed: ${summary.missedCalls}   |   Rejected: ${summary.rejectedCalls}",
            "Total Duration: ${PhoneNumberUtilsEx.formatCallDuration(summary.totalDurationSeconds)}   |   Average: ${PhoneNumberUtilsEx.formatCallDuration(summary.averageDurationSeconds)}",
            "Highest Incoming: $highestInLabel",
            "Highest Outgoing: $highestOutLabel",
            "Peak Calling Day: ${summary.peakCallingDay} (${summary.peakCallingDayCount} calls)",
          )
        lines.forEach { line ->
          canvas.drawText(line, 36f, y, bodyPaint)
          y += 18f
        }

        y += 14f
        canvas.drawText("Top Contacted People", 36f, y, headerPaint)
        y += 18f
        summary.frequentContacts.take(15).forEachIndexed { idx, stat ->
          val rowText =
            "${idx + 1}. ${stat.displayName} (${stat.phoneNumber}) — ${stat.totalCalls} calls • ${PhoneNumberUtilsEx.formatCallDuration(stat.totalDurationSeconds)}"
          canvas.drawText(rowText, 36f, y, bodyPaint)
          y += 16f
        }

        doc.finishPage(page)
        context.contentResolver.openOutputStream(uri)?.use { out ->
          doc.writeTo(out)
          out.flush()
        } ?: error("Unable to open PDF output stream.")
        doc.close()
        "Exported call statistics PDF."
      }
    }

  companion object {
    fun dateRangeMillis(
      filter: StatsDateFilter,
      customStartMillis: Long?,
      customEndMillis: Long?,
      nowMillis: Long = System.currentTimeMillis(),
    ): Pair<Long, Long> {
      val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
      fun startOfDay(c: Calendar): Calendar =
        (c.clone() as Calendar).apply {
          set(Calendar.HOUR_OF_DAY, 0)
          set(Calendar.MINUTE, 0)
          set(Calendar.SECOND, 0)
          set(Calendar.MILLISECOND, 0)
        }

      fun endOfDay(c: Calendar): Calendar =
        (c.clone() as Calendar).apply {
          set(Calendar.HOUR_OF_DAY, 23)
          set(Calendar.MINUTE, 59)
          set(Calendar.SECOND, 59)
          set(Calendar.MILLISECOND, 999)
        }

      return when (filter) {
        StatsDateFilter.TODAY -> startOfDay(cal).timeInMillis to nowMillis
        StatsDateFilter.YESTERDAY -> {
          val yCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
          startOfDay(yCal).timeInMillis to endOfDay(yCal).timeInMillis
        }
        StatsDateFilter.LAST_7_DAYS -> {
          val s = startOfDay(cal).apply { add(Calendar.DAY_OF_YEAR, -6) }
          s.timeInMillis to nowMillis
        }
        StatsDateFilter.LAST_30_DAYS -> {
          val s = startOfDay(cal).apply { add(Calendar.DAY_OF_YEAR, -29) }
          s.timeInMillis to nowMillis
        }
        StatsDateFilter.THIS_MONTH -> {
          val s = startOfDay(cal).apply { set(Calendar.DAY_OF_MONTH, 1) }
          s.timeInMillis to nowMillis
        }
        StatsDateFilter.PREVIOUS_MONTH -> {
          val prev =
            startOfDay(cal).apply {
              add(Calendar.MONTH, -1)
              set(Calendar.DAY_OF_MONTH, 1)
            }
          val prevEnd =
            endOfDay(prev).apply {
              set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
            }
          prev.timeInMillis to prevEnd.timeInMillis
        }
        StatsDateFilter.THIS_YEAR -> {
          val s = startOfDay(cal).apply { set(Calendar.DAY_OF_YEAR, 1) }
          s.timeInMillis to nowMillis
        }
        StatsDateFilter.CUSTOM -> {
          val s = customStartMillis ?: startOfDay(cal).apply { add(Calendar.DAY_OF_YEAR, -6) }.timeInMillis
          val e = customEndMillis ?: nowMillis
          minOf(s, e) to maxOf(s, e)
        }
      }
    }

    fun computeStatistics(
      entries: List<CallLogEntry>,
      startMillis: Long,
      endMillis: Long,
    ): CallStatisticsSummary {
      val scoped = entries.filter { it.timestampMillis in startMillis..endMillis }
      if (scoped.isEmpty()) return CallStatisticsSummary()

      var incoming = 0
      var outgoing = 0
      var missed = 0
      var rejected = 0
      var totalDuration = 0L
      var incomingDuration = 0L
      var outgoingDuration = 0L
      var highestIncoming: CallLogEntry? = null
      var highestOutgoing: CallLogEntry? = null

      val contactAccum = linkedMapOf<String, MutableList<CallLogEntry>>()
      val dayFmt = SimpleDateFormat("MMM d", Locale.getDefault())
      val weekdayFmt = SimpleDateFormat("EEE", Locale.getDefault())
      val monthFmt = SimpleDateFormat("MMM yyyy", Locale.getDefault())

      val dailyMap = linkedMapOf<String, MutableList<CallLogEntry>>()
      val weeklyMap = linkedMapOf<String, MutableList<CallLogEntry>>()
      val monthlyMap = linkedMapOf<String, MutableList<CallLogEntry>>()
      val dayOfWeekTotals = mutableMapOf<String, Int>()

      for (entry in scoped) {
        val safeDur = entry.durationSeconds.coerceAtLeast(0L)
        when (entry.type) {
          CallType.INCOMING -> {
            incoming++
            incomingDuration += safeDur
            if (safeDur > 0L) {
              val prev = highestIncoming
              if (
                prev == null ||
                  safeDur > prev.durationSeconds ||
                  (safeDur == prev.durationSeconds && entry.timestampMillis > prev.timestampMillis)
              ) {
                highestIncoming = entry
              }
            }
          }
          CallType.OUTGOING -> {
            outgoing++
            outgoingDuration += safeDur
            if (safeDur > 0L) {
              val prev = highestOutgoing
              if (
                prev == null ||
                  safeDur > prev.durationSeconds ||
                  (safeDur == prev.durationSeconds && entry.timestampMillis > prev.timestampMillis)
              ) {
                highestOutgoing = entry
              }
            }
          }
          CallType.MISSED -> missed++
          CallType.REJECTED -> rejected++
          else -> Unit
        }
        totalDuration += safeDur

        val key =
          entry.normalizedNumber.takeIf { it.isNotBlank() } ?: entry.formattedNumber
        contactAccum.getOrPut(key) { mutableListOf() }.add(entry)

        val date = Date(entry.timestampMillis)
        val dayKey = dayFmt.format(date)
        dailyMap.getOrPut(dayKey) { mutableListOf() }.add(entry)

        val weekKey = weekdayFmt.format(date)
        weeklyMap.getOrPut(weekKey) { mutableListOf() }.add(entry)
        dayOfWeekTotals[dayKey] = (dayOfWeekTotals[dayKey] ?: 0) + 1

        val monthKey = monthFmt.format(date)
        monthlyMap.getOrPut(monthKey) { mutableListOf() }.add(entry)
      }

      val answered = incoming + outgoing
      val durationDivisor = scoped.count { it.durationSeconds > 0 }.coerceAtLeast(1)
      val avgDuration = totalDuration / durationDivisor

      val peakEntry = dayOfWeekTotals.maxByOrNull { it.value }

      val contactStats =
        contactAccum.entries
          .map { (key, list) ->
            val first = list.first()
            val cTotalDur = list.sumOf { it.durationSeconds.coerceAtLeast(0L) }
            val cAnsweredDurCount = list.count { it.durationSeconds > 0 }.coerceAtLeast(1)
            ContactCallStat(
              key = key,
              displayName = first.cachedName ?: first.formattedNumber,
              phoneNumber = first.formattedNumber,
              totalCalls = list.size,
              incomingCalls = list.count { it.type == CallType.INCOMING },
              outgoingCalls = list.count { it.type == CallType.OUTGOING },
              missedCalls = list.count { it.type == CallType.MISSED || it.type == CallType.REJECTED },
              totalDurationSeconds = cTotalDur,
              averageDurationSeconds = cTotalDur / cAnsweredDurCount,
            )
          }
          .sortedWith(
            compareByDescending<ContactCallStat> { it.totalCalls }
              .thenByDescending { it.totalDurationSeconds }
          )

      fun toBuckets(map: Map<String, List<CallLogEntry>>): List<DailyCallStat> =
        map.entries.map { (label, list) ->
          DailyCallStat(
            label = label,
            totalCalls = list.size,
            incomingCalls = list.count { it.type == CallType.INCOMING },
            outgoingCalls = list.count { it.type == CallType.OUTGOING },
            missedCalls = list.count { it.type == CallType.MISSED || it.type == CallType.REJECTED },
            durationSeconds = list.sumOf { it.durationSeconds.coerceAtLeast(0L) },
          )
        }

      return CallStatisticsSummary(
        totalCalls = scoped.size,
        incomingCalls = incoming,
        outgoingCalls = outgoing,
        missedCalls = missed,
        rejectedCalls = rejected,
        answeredCalls = answered,
        totalDurationSeconds = totalDuration,
        incomingDurationSeconds = incomingDuration,
        outgoingDurationSeconds = outgoingDuration,
        averageDurationSeconds = avgDuration,
        peakCallingDay = peakEntry?.key ?: "—",
        peakCallingDayCount = peakEntry?.value ?: 0,
        highestIncomingCall = highestIncoming,
        highestOutgoingCall = highestOutgoing,
        frequentContacts = contactStats.take(25),
        longestCalls = scoped.filter { it.durationSeconds > 0 }.sortedByDescending { it.durationSeconds }.take(10),
        dailyStats = toBuckets(dailyMap).reversed().takeLast(14),
        weeklyStats = toBuckets(weeklyMap),
        monthlyStats = toBuckets(monthlyMap).reversed().takeLast(12),
      )
    }
  }
}
