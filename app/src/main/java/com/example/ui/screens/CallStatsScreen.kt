package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CallStatisticsSummary
import com.example.domain.model.ContactCallStat
import com.example.domain.model.DailyCallStat
import com.example.domain.model.PermissionStatus
import com.example.domain.model.StatsDateFilter
import com.example.ui.components.PermissionPromptCard
import com.example.ui.theme.LocalADailerColors
import com.example.util.PhoneNumberUtilsEx

private enum class StatsChartGranularity(val label: String) {
  DAILY("Daily"),
  WEEKLY("Weekly"),
  MONTHLY("Monthly"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallStatsScreen(
  summary: CallStatisticsSummary,
  selectedFilter: StatsDateFilter,
  permissionStatus: PermissionStatus,
  onSelectFilter: (StatsDateFilter, Long?, Long?) -> Unit,
  onExportCsv: () -> Unit,
  onExportPdf: () -> Unit,
  onCallContact: (String, String?) -> Unit,
  onRequestCallLogPermission: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showExportMenu by remember { mutableStateOf(false) }
  var showCustomDateDialog by remember { mutableStateOf(false) }
  var granularity by remember { mutableStateOf(StatsChartGranularity.DAILY) }
  var inspectedContactStat by remember { mutableStateOf<ContactCallStat?>(null) }
  val semantic = LocalADailerColors.current

  Column(modifier = modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text("Call Statistics") },
      navigationIcon = {
        IconButton(onClick = onBack, modifier = Modifier.testTag("stats_back_button")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
      },
      actions = {
        Box {
          IconButton(onClick = { showExportMenu = true }, modifier = Modifier.testTag("stats_export_button")) {
            Icon(Icons.Rounded.Download, contentDescription = "Export statistics")
          }
          DropdownMenu(expanded = showExportMenu, onDismissRequest = { showExportMenu = false }) {
            DropdownMenuItem(
              text = { Text("Export CSV Report") },
              leadingIcon = { Icon(Icons.Rounded.TableChart, null) },
              onClick = {
                showExportMenu = false
                onExportCsv()
              },
            )
            DropdownMenuItem(
              text = { Text("Export PDF Summary") },
              leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, null) },
              onClick = {
                showExportMenu = false
                onExportPdf()
              },
            )
          }
        }
      },
    )

    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.padding(bottom = 8.dp),
    ) {
      items(StatsDateFilter.entries) { filter ->
        FilterChip(
          selected = selectedFilter == filter,
          onClick = {
            if (filter == StatsDateFilter.CUSTOM) {
              showCustomDateDialog = true
            } else {
              onSelectFilter(filter, null, null)
            }
          },
          label = { Text(filter.label) },
        )
      }
    }

    if (!permissionStatus.readCallLog) {
      PermissionPromptCard(
        title = "Call History Needed",
        description =
          "Allow A-Dailer to read call logs so you can view real-time call analytics, trends, and top contacts.",
        onGrantClick = onRequestCallLogPermission,
        modifier = Modifier.padding(16.dp),
      )
    } else if (summary.totalCalls == 0) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
          text = "No calls recorded in \"${selectedFilter.label}\".",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Quick Period Counts (Today / This Week / This Month)
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
              modifier = Modifier.weight(1f),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = summary.callsTodayCount.toString(),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                  text = "Today",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                  text = PhoneNumberUtilsEx.formatCallDuration(summary.todayDurationSeconds),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
              }
            }
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
              modifier = Modifier.weight(1f),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = summary.callsThisWeekCount.toString(),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                  text = "This Week",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                  text = PhoneNumberUtilsEx.formatCallDuration(summary.weekDurationSeconds),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                )
              }
            }
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
              modifier = Modifier.weight(1f),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = summary.callsThisMonthCount.toString(),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                  text = "This Month",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Text(
                  text = PhoneNumberUtilsEx.formatCallDuration(summary.monthDurationSeconds),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                )
              }
            }
          }
        }

        // Overview Metric Cards
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatMetricCard(
              title = "Total Calls",
              value = summary.totalCalls.toString(),
              subtitle = "${summary.answeredCalls} answered",
              modifier = Modifier.weight(1f),
            )
            StatMetricCard(
              title = "Total Talk Time",
              value = PhoneNumberUtilsEx.formatCallDuration(summary.totalDurationSeconds),
              subtitle = "Avg ${PhoneNumberUtilsEx.formatCallDuration(summary.averageDurationSeconds)}",
              modifier = Modifier.weight(1f),
            )
          }
        }
        item {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatMetricCard(
              title = "Missed / Declined",
              value = "${summary.missedCalls + summary.rejectedCalls}",
              subtitle = "${summary.missedCalls} missed • ${summary.rejectedCalls} declined",
              modifier = Modifier.weight(1f),
            )
            StatMetricCard(
              title = "Peak Day",
              value = summary.peakCallingDay,
              subtitle = "${summary.peakCallingDayCount} calls",
              modifier = Modifier.weight(1f),
            )
          }
        }

        // Detailed Talk Time Breakdown (Dialed vs Received)
        item {
          val totalDur = summary.totalDurationSeconds.coerceAtLeast(1L)
          val dialedShare = summary.outgoingDurationSeconds.toFloat() / totalDur
          val avgDialed =
            if (summary.outgoingCalls > 0) summary.outgoingDurationSeconds / summary.outgoingCalls else 0L
          val avgReceived =
            if (summary.incomingCalls > 0) summary.incomingDurationSeconds / summary.incomingCalls else 0L
          val totalCallsSafe = summary.totalCalls.coerceAtLeast(1)
          val answerRate = ((summary.answeredCalls * 100f) / totalCallsSafe).toInt()
          val missedRate = (((summary.missedCalls + summary.rejectedCalls) * 100f) / totalCallsSafe).toInt()

          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.testTag("call_stats_duration_breakdown_card"),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Call Time Analysis",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "$answerRate% answered",
                  style = MaterialTheme.typography.labelMedium,
                  color = semantic.callGreen,
                  fontWeight = FontWeight.SemiBold,
                )
              }

              // Proportional Dialed vs Received bar
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                  progress = { dialedShare.coerceIn(0f, 1f) },
                  modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                  color = MaterialTheme.colorScheme.primary,
                  trackColor = semantic.callGreen.copy(alpha = 0.75f),
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "Dialed ${(dialedShare * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                  Text(
                    text = "Received ${100 - (dialedShare * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.callGreen,
                  )
                }
              }

              // 2-column Dialed vs Received totals
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                  modifier = Modifier.weight(1f),
                ) {
                  Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                      Icon(
                        Icons.AutoMirrored.Rounded.CallMade,
                        contentDescription = "Dialed calls",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                      )
                      Text(
                        text = "Dialed Time",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                      )
                    }
                    Text(
                      text = PhoneNumberUtilsEx.formatCallDuration(summary.outgoingDurationSeconds),
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "${summary.outgoingCalls} calls • Avg ${PhoneNumberUtilsEx.formatCallDuration(avgDialed)}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                Surface(
                  shape = RoundedCornerShape(14.dp),
                  color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                  modifier = Modifier.weight(1f),
                ) {
                  Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                      Icon(
                        Icons.AutoMirrored.Rounded.CallReceived,
                        contentDescription = "Received calls",
                        tint = semantic.callGreen,
                        modifier = Modifier.size(16.dp),
                      )
                      Text(
                        text = "Received Time",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.callGreen,
                        fontWeight = FontWeight.SemiBold,
                      )
                    }
                    Text(
                      text = PhoneNumberUtilsEx.formatCallDuration(summary.incomingDurationSeconds),
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "${summary.incomingCalls} calls • Avg ${PhoneNumberUtilsEx.formatCallDuration(avgReceived)}",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              }

              // Longest Dialed / Received highlights + Missed rate
              if (summary.highestOutgoingCall != null || summary.highestIncomingCall != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                summary.highestOutgoingCall?.let { out ->
                  Row(
                    modifier =
                      Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onCallContact(out.number, out.cachedName) }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "Longest Dialed: ${out.cachedName ?: out.formattedNumber}",
                      style = MaterialTheme.typography.bodySmall,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f),
                    )
                    Text(
                      text = PhoneNumberUtilsEx.formatCallDuration(out.durationSeconds),
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.primary,
                      fontWeight = FontWeight.SemiBold,
                    )
                  }
                }
                summary.highestIncomingCall?.let { inc ->
                  Row(
                    modifier =
                      Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onCallContact(inc.number, inc.cachedName) }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "Longest Received: ${inc.cachedName ?: inc.formattedNumber}",
                      style = MaterialTheme.typography.bodySmall,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f),
                    )
                    Text(
                      text = PhoneNumberUtilsEx.formatCallDuration(inc.durationSeconds),
                      style = MaterialTheme.typography.labelMedium,
                      color = semantic.callGreen,
                      fontWeight = FontWeight.SemiBold,
                    )
                  }
                }
              }

              Text(
                text = "Answer rate $answerRate% • Missed/Declined rate $missedRate%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        // Donut Breakdown Chart (Incoming vs Outgoing vs Missed)
        item {
          val green = semantic.callGreen
          val blue = MaterialTheme.colorScheme.primary
          val coral = semantic.missedCoral

          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text(
                text = "Call Distribution",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
              ) {
                Canvas(modifier = Modifier.size(120.dp)) {
                  val total = (summary.incomingCalls + summary.outgoingCalls + summary.missedCalls + summary.rejectedCalls).coerceAtLeast(1)
                  val incSweep = 360f * summary.incomingCalls / total
                  val outSweep = 360f * summary.outgoingCalls / total
                  val missedSweep = 360f * (summary.missedCalls + summary.rejectedCalls) / total
                  val stroke = Stroke(width = 24.dp.toPx(), cap = StrokeCap.Butt)
                  val inset = 14.dp.toPx()
                  val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                  val topLeft = Offset(inset, inset)

                  var start = -90f
                  if (incSweep > 0f) {
                    drawArc(green, start, incSweep, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
                    start += incSweep
                  }
                  if (outSweep > 0f) {
                    drawArc(blue, start, outSweep, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
                    start += outSweep
                  }
                  if (missedSweep > 0f) {
                    drawArc(coral, start, missedSweep, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
                  }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                  LegendBarRow("Incoming", summary.incomingCalls, green)
                  LegendBarRow("Outgoing", summary.outgoingCalls, blue)
                  LegendBarRow("Missed / Rejected", summary.missedCalls + summary.rejectedCalls, coral)
                }
              }
            }
          }
        }

        // Daily / Weekly / Monthly Activity + Duration Trend Charts
        item {
          val buckets: List<DailyCallStat> =
            when (granularity) {
              StatsChartGranularity.DAILY -> summary.dailyStats
              StatsChartGranularity.WEEKLY -> summary.weeklyStats
              StatsChartGranularity.MONTHLY -> summary.monthlyStats
            }
          val barColor = MaterialTheme.colorScheme.primary
          val trendColor = semantic.callGreen

          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "Activity & Duration Trend",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                )
              }
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatsChartGranularity.entries.forEach { g ->
                  FilterChip(
                    selected = granularity == g,
                    onClick = { granularity = g },
                    label = { Text(g.label) },
                  )
                }
              }

              if (buckets.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxWidth().height(150.dp).padding(vertical = 8.dp)) {
                  val maxCount = buckets.maxOf { it.totalCalls }.coerceAtLeast(1)
                  val maxDur = buckets.maxOf { it.durationSeconds }.coerceAtLeast(1L)
                  val count = buckets.size
                  val stepX = size.width / count.coerceAtLeast(1)
                  val barWidth = (stepX * 0.45f).coerceAtLeast(8.dp.toPx())
                  val trendPath = Path()

                  buckets.forEachIndexed { index, bucket ->
                    val centerX = stepX * index + stepX / 2f
                    val barHeight = (bucket.totalCalls.toFloat() / maxCount) * (size.height * 0.85f)
                    drawRect(
                      color = barColor.copy(alpha = 0.78f),
                      topLeft = Offset(centerX - barWidth / 2f, size.height - barHeight),
                      size = Size(barWidth, barHeight),
                    )
                    val durY = size.height - ((bucket.durationSeconds.toFloat() / maxDur) * (size.height * 0.85f))
                    if (index == 0) trendPath.moveTo(centerX, durY)
                    else trendPath.lineTo(centerX, durY)
                  }

                  drawPath(
                    path = trendPath,
                    color = trendColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                  )
                }

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = buckets.first().label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = "Blue bars: Calls • Green line: Talk duration",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = buckets.last().label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }

        // Most Frequently Contacted People
        if (summary.frequentContacts.isNotEmpty()) {
          item {
            Text(
              text = "Most Frequent Contacts",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(top = 4.dp),
            )
          }
          val topMax = summary.frequentContacts.first().totalCalls.coerceAtLeast(1)
          items(summary.frequentContacts.take(10), key = { it.key }) { stat ->
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surface,
              tonalElevation = 1.dp,
              modifier = Modifier.fillMaxWidth().clickable { inspectedContactStat = stat },
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(stat.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                      text = "${stat.totalCalls} calls • ${PhoneNumberUtilsEx.formatCallDuration(stat.totalDurationSeconds)}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  if (stat.phoneNumber.isNotBlank()) {
                    IconButton(onClick = { onCallContact(stat.phoneNumber, stat.displayName) }) {
                      Icon(Icons.Rounded.Call, contentDescription = "Call ${stat.displayName}", tint = semantic.callGreen)
                    }
                  }
                }
                LinearProgressIndicator(
                  progress = { stat.totalCalls.toFloat() / topMax },
                  modifier = Modifier.fillMaxWidth().height(6.dp),
                )
              }
            }
          }
        }

        // Longest Calls Leaderboard
        if (summary.longestCalls.isNotEmpty()) {
          item {
            Text(
              text = "Longest Calls",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(top = 4.dp),
            )
          }
          items(summary.longestCalls.take(5), key = { "long_${it.id}" }) { entry ->
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surface,
              tonalElevation = 1.dp,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(entry.cachedName ?: entry.formattedNumber, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(PhoneNumberUtilsEx.formatRelativeTimestamp(entry.timestampMillis), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                  text = PhoneNumberUtilsEx.formatCallDuration(entry.durationSeconds),
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.SemiBold,
                )
              }
            }
          }
        }
      }
    }
  }

  if (showCustomDateDialog) {
    val state = rememberDateRangePickerState()
    AlertDialog(
      onDismissRequest = { showCustomDateDialog = false },
      title = { Text("Custom Date Range") },
      text = {
        Box(modifier = Modifier.height(360.dp)) {
          DateRangePicker(state = state)
        }
      },
      confirmButton = {
        Button(
          enabled = state.selectedStartDateMillis != null && state.selectedEndDateMillis != null,
          onClick = {
            onSelectFilter(
              StatsDateFilter.CUSTOM,
              state.selectedStartDateMillis,
              state.selectedEndDateMillis?.plus(86_399_000L),
            )
            showCustomDateDialog = false
          },
        ) {
          Text("Apply")
        }
      },
      dismissButton = {
        TextButton(onClick = { showCustomDateDialog = false }) { Text("Cancel") }
      },
    )
  }

  inspectedContactStat?.let { stat ->
    AlertDialog(
      onDismissRequest = { inspectedContactStat = null },
      title = { Text(stat.displayName) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Number: ${stat.phoneNumber}")
          Text("Total Calls: ${stat.totalCalls}")
          Text("Incoming: ${stat.incomingCalls} • Outgoing: ${stat.outgoingCalls} • Missed: ${stat.missedCalls}")
          Text("Total Talk Time: ${PhoneNumberUtilsEx.formatCallDuration(stat.totalDurationSeconds)}")
          Text("Average Duration: ${PhoneNumberUtilsEx.formatCallDuration(stat.averageDurationSeconds)}")
        }
      },
      confirmButton = {
        if (stat.phoneNumber.isNotBlank()) {
          Button(onClick = {
            onCallContact(stat.phoneNumber, stat.displayName)
            inspectedContactStat = null
          }) {
            Text("Call")
          }
        }
      },
      dismissButton = {
        TextButton(onClick = { inspectedContactStat = null }) { Text("Close") }
      },
    )
  }
}

@Composable
private fun StatMetricCard(
  title: String,
  value: String,
  subtitle: String,
  modifier: Modifier = Modifier,
) {
  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = modifier,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

@Composable
private fun LegendBarRow(label: String, count: Int, color: Color) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Surface(modifier = Modifier.size(12.dp), shape = RoundedCornerShape(4.dp), color = color) {}
    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    Text(count.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
  }
}
