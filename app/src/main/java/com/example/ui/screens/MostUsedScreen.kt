package com.example.ui.screens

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.CallLogEntry
import com.example.domain.model.CallType
import com.example.domain.model.PermissionStatus
import com.example.ui.components.ContactAvatar
import com.example.ui.components.PermissionPromptCard
import com.example.ui.theme.LocalADailerColors
import com.example.util.PhoneNumberUtilsEx

data class MostUsedContactItem(
  val key: String,
  val displayName: String,
  val phoneNumber: String,
  val formattedNumber: String,
  val photoUri: String?,
  val outgoingCallCount: Int,
  val totalDurationSeconds: Long,
  val lastCalledMillis: Long,
)

@Composable
fun MostUsedScreen(
  callLog: List<CallLogEntry>,
  permissionStatus: PermissionStatus,
  onCallContact: (phoneNumber: String, displayName: String?) -> Unit,
  onOpenCallStats: () -> Unit,
  onRequestCallLogPermission: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val mostUsedList =
    remember(callLog) {
      callLog
        .asSequence()
        .filter { it.type == CallType.OUTGOING && it.number.isNotBlank() }
        .groupBy { entry ->
          entry.normalizedNumber.takeIf { it.isNotBlank() }
            ?: PhoneNumberUtilsEx.normalize(entry.number).takeIf { it.isNotBlank() }
            ?: entry.formattedNumber
        }
        .map { (key, entries) ->
          val latest = entries.maxByOrNull { it.timestampMillis } ?: entries.first()
          val resolvedName =
            entries
              .asSequence()
              .sortedByDescending { it.timestampMillis }
              .mapNotNull { it.cachedName?.takeIf { n -> n.isNotBlank() } }
              .firstOrNull()
              ?: latest.formattedNumber.ifBlank { latest.number }
          val resolvedPhoto =
            entries
              .asSequence()
              .sortedByDescending { it.timestampMillis }
              .mapNotNull { it.photoUri?.takeIf { p -> p.isNotBlank() } }
              .firstOrNull()
          MostUsedContactItem(
            key = key,
            displayName = resolvedName,
            phoneNumber = latest.number,
            formattedNumber = latest.formattedNumber.ifBlank { latest.number },
            photoUri = resolvedPhoto,
            outgoingCallCount = entries.size,
            totalDurationSeconds = entries.sumOf { it.durationSeconds.coerceAtLeast(0L) },
            lastCalledMillis = latest.timestampMillis,
          )
        }
        .sortedWith(
          compareByDescending<MostUsedContactItem> { it.outgoingCallCount }
            .thenByDescending { it.totalDurationSeconds }
            .thenByDescending { it.lastCalledMillis }
        )
        .toList()
    }

  val totalOutgoingCalls = remember(mostUsedList) { mostUsedList.sumOf { it.outgoingCallCount } }
  val totalOutgoingDuration =
    remember(mostUsedList) { mostUsedList.sumOf { it.totalDurationSeconds } }

  Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    // Clean header matching Recents / Contacts style
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Most Used",
          style = MaterialTheme.typography.headlineMedium,
          modifier = Modifier.testTag("most_used_screen_title"),
        )
        if (permissionStatus.readCallLog && mostUsedList.isNotEmpty()) {
          val durText =
            if (totalOutgoingDuration > 0L)
              " • ${PhoneNumberUtilsEx.formatCallDuration(totalOutgoingDuration)}"
            else ""
          Text(
            text = "${mostUsedList.size} contacts • $totalOutgoingCalls outgoing$durText",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      IconButton(
        onClick = onOpenCallStats,
        modifier = Modifier.testTag("most_used_stats_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Analytics,
          contentDescription = "Open call statistics",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    when {
      !permissionStatus.readCallLog -> {
        Spacer(Modifier.height(8.dp))
        PermissionPromptCard(
          title = "Call History Access Needed",
          description =
            "Allow A-Dailer to read your call history so it can calculate your most frequently dialed contacts.",
          onGrantClick = onRequestCallLogPermission,
        )
      }

      mostUsedList.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 32.dp),
          ) {
            Surface(
              modifier = Modifier.size(64.dp),
              shape = CircleShape,
              color = MaterialTheme.colorScheme.primaryContainer,
              contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.TrendingUp,
                  contentDescription = null,
                  modifier = Modifier.size(30.dp),
                )
              }
            }
            Text(
              text = "No Outgoing Calls Yet",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              textAlign = TextAlign.Center,
            )
            Text(
              text =
                "Contacts you dial most frequently will automatically appear here with call counts, duration, and last called time.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        }
      }

      else -> {
        LazyColumn(
          modifier = Modifier.fillMaxSize().testTag("most_used_list"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        ) {
          itemsIndexed(
            items = mostUsedList,
            key = { _, item -> item.key },
            contentType = { _, _ -> "most_used_row" },
          ) { index, item ->
            MostUsedContactRow(
              rank = index + 1,
              item = item,
              onCall = { onCallContact(item.phoneNumber, item.displayName) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MostUsedContactRow(
  rank: Int,
  item: MostUsedContactItem,
  onCall: () -> Unit,
) {
  val semantic = LocalADailerColors.current
  val callsLabel = if (item.outgoingCallCount == 1) "1 call" else "${item.outgoingCallCount} calls"
  val durationLabel =
    if (item.totalDurationSeconds > 0L)
      PhoneNumberUtilsEx.formatCallDuration(item.totalDurationSeconds)
    else "0s"
  val lastCalledLabel = PhoneNumberUtilsEx.formatRelativeTimestamp(item.lastCalledMillis)

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onCall)
        .testTag("most_used_item_$rank"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(contentAlignment = Alignment.BottomEnd) {
        ContactAvatar(
          name = item.displayName,
          photoUri = item.photoUri,
          size = 46.dp,
        )
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = "$rank",
              fontSize = 10.sp,
              lineHeight = 11.sp,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimary,
            )
          }
        }
      }
      Spacer(Modifier.width(12.dp))
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = item.displayName,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "$callsLabel • $durationLabel",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "Last called $lastCalledLabel",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onCall,
        modifier = Modifier.testTag("most_used_call_button_$rank"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Call,
          contentDescription = "Call ${item.displayName}",
          tint = semantic.callGreen,
        )
      }
    }
  }
}
