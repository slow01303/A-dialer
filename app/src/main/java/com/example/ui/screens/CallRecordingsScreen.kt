package com.example.ui.screens

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CallRecordingEntity
import com.example.data.recordings.RecordingPlaybackState
import com.example.ui.theme.LocalADailerColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.util.PhoneNumberUtilsEx

enum class RecordingLibraryFilter(val label: String) {
  ALL("All"),
  STARRED("Starred"),
  INCOMING("Incoming"),
  OUTGOING("Outgoing"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallRecordingsScreen(
  recordings: List<CallRecordingEntity>,
  playbackState: RecordingPlaybackState,
  autoRecordEnabled: Boolean,
  hasRecordAudioPermission: Boolean,
  onTogglePlayPause: (CallRecordingEntity) -> Unit,
  onSeekTo: (Long) -> Unit,
  onCycleSpeed: () -> Unit,
  onStopPlayback: () -> Unit,
  onToggleStarred: (CallRecordingEntity) -> Unit,
  onUpdateNotes: (Long, String) -> Unit,
  onDeleteRecording: (CallRecordingEntity) -> Unit,
  onShareRecording: (CallRecordingEntity) -> Unit,
  onCallBack: (String, String?) -> Unit,
  onRequestRecordAudioPermission: () -> Unit,
  onOpenSettings: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  onSkipBy: (Long) -> Unit = {},
  onDismissPlaybackError: () -> Unit = {},
) {
  val context = LocalContext.current
  val semantic = LocalADailerColors.current
  var searchQuery by remember { mutableStateOf("") }
  var selectedFilter by remember { mutableStateOf(RecordingLibraryFilter.ALL) }
  var pendingDelete by remember { mutableStateOf<CallRecordingEntity?>(null) }
  var notesTarget by remember { mutableStateOf<CallRecordingEntity?>(null) }

  val filteredRecordings =
    remember(recordings, searchQuery, selectedFilter) {
      val q = searchQuery.trim().lowercase()
      val digits = q.filter { it.isDigit() }
      recordings.filter { rec ->
        val matchesFilter =
          when (selectedFilter) {
            RecordingLibraryFilter.ALL -> true
            RecordingLibraryFilter.STARRED -> rec.isStarred
            RecordingLibraryFilter.INCOMING -> rec.callDirection == "INCOMING"
            RecordingLibraryFilter.OUTGOING -> rec.callDirection == "OUTGOING"
          }
        val matchesQuery =
          q.isEmpty() ||
            rec.contactName.lowercase().contains(q) ||
            rec.phoneNumber.lowercase().contains(q) ||
            rec.notes.lowercase().contains(q) ||
            (digits.isNotEmpty() && rec.normalizedNumber.contains(digits))
        matchesFilter && matchesQuery
      }
    }

  val activeRecording =
    remember(recordings, playbackState.playingRecordingId) {
      playbackState.playingRecordingId?.let { id -> recordings.firstOrNull { it.id == id } }
    }

  val totalBytes = remember(recordings) { recordings.sumOf { it.fileSizeBytes.coerceAtLeast(0L) } }
  val totalSeconds = remember(recordings) { recordings.sumOf { it.durationSeconds.coerceAtLeast(0L) } }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.title_call_recordings)) },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("recordings_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Navigate back")
          }
        },
        actions = {
          IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("recordings_settings_button")) {
            Icon(Icons.Rounded.Settings, contentDescription = "Call recorder settings")
          }
        },
      )
    },
    bottomBar = {
      AnimatedVisibility(
        visible = activeRecording != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
      ) {
        activeRecording?.let { rec ->
          NowPlayingBottomBar(
            recording = rec,
            playbackState = playbackState,
            onTogglePlayPause = { onTogglePlayPause(rec) },
            onSkipBy = onSkipBy,
            onCycleSpeed = onCycleSpeed,
            onStopPlayback = onStopPlayback,
          )
        }
      }
    },
  ) { innerPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      AnimatedVisibility(visible = !hasRecordAudioPermission) {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
              Text("Microphone permission needed", style = MaterialTheme.typography.titleSmall)
              Text(
                "Grant microphone access to record active calls.",
                style = MaterialTheme.typography.bodySmall,
              )
            }
            Button(
              onClick = onRequestRecordAudioPermission,
              modifier = Modifier.testTag("recordings_grant_mic_button"),
            ) {
              Text("Allow")
            }
          }
        }
      }

      AnimatedVisibility(visible = !playbackState.errorMessage.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          contentColor = MaterialTheme.colorScheme.onErrorContainer,
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 6.dp)
              .testTag("recordings_playback_error_banner"),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
              text = playbackState.errorMessage.orEmpty(),
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = onDismissPlaybackError,
              modifier = Modifier.minimumInteractiveComponentSize().testTag("recordings_dismiss_error_button"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Dismiss error", modifier = Modifier.size(18.dp))
            }
          }
        }
      }

      // Summary card
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Surface(
              modifier = Modifier.size(40.dp),
              shape = CircleShape,
              color = semantic.missedCoral.copy(alpha = 0.14f),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  Icons.Rounded.FiberManualRecord,
                  contentDescription = null,
                  tint = semantic.missedCoral,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
            Column {
              Text(
                text = "${recordings.size} Recording${if (recordings.size == 1) "" else "s"}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text =
                  "${PhoneNumberUtilsEx.formatChronometer(totalSeconds * 1000L)} • ${
                    Formatter.formatShortFileSize(context, totalBytes)
                  }",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = SpaceGroteskFontFamily,
              )
            }
          }
          Surface(
            shape = RoundedCornerShape(10.dp),
            color =
              if (autoRecordEnabled) semantic.callGreen.copy(alpha = 0.14f)
              else MaterialTheme.colorScheme.surfaceVariant,
          ) {
            Text(
              text = if (autoRecordEnabled) "Auto ON" else "Manual",
              style = MaterialTheme.typography.labelMedium,
              color =
                if (autoRecordEnabled) semantic.callGreen
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
          }
        }
      }

      // Search & filters
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("Search name, number, or note") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("recordings_search_input"),
      )

      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(RecordingLibraryFilter.entries) { filter ->
          FilterChip(
            selected = selectedFilter == filter,
            onClick = { selectedFilter = filter },
            label = { Text(filter.label) },
            modifier = Modifier.testTag("recordings_filter_${filter.name.lowercase()}"),
          )
        }
      }

      if (filteredRecordings.isEmpty()) {
        Box(
          modifier = Modifier.weight(1f).fillMaxWidth().padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Surface(
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                  )
                }
              }
              Text(
                text =
                  if (recordings.isEmpty()) "No Call Recordings Yet"
                  else "No Matching Recordings",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
              )
              Text(
                text =
                  if (recordings.isEmpty()) {
                    "Tap Record during any active call, or turn on Auto-Record Calls in Dialer Settings."
                  } else {
                    "Try a different search query or filter."
                  },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
              if (recordings.isEmpty()) {
                OutlinedButton(onClick = onOpenSettings) {
                  Text("Configure Auto-Record")
                }
              }
            }
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.weight(1f).fillMaxWidth().testTag("recordings_list"),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(filteredRecordings, key = { it.id }) { item ->
            val isThisItem = playbackState.playingRecordingId == item.id
            CallRecordingCard(
              recording = item,
              isThisSelected = isThisItem,
              isPlaying = isThisItem && playbackState.isPlaying,
              isPreparing = isThisItem && playbackState.isPreparing,
              positionMillis = if (isThisItem) playbackState.positionMillis else 0L,
              durationMillis =
                if (isThisItem && playbackState.durationMillis > 0L) playbackState.durationMillis
                else (item.durationSeconds * 1000L).coerceAtLeast(1000L),
              playbackSpeed = playbackState.playbackSpeed,
              onTogglePlayPause = { onTogglePlayPause(item) },
              onSeekTo = onSeekTo,
              onSkipBy = onSkipBy,
              onCycleSpeed = onCycleSpeed,
              onStopPlayback = onStopPlayback,
              onToggleStarred = { onToggleStarred(item) },
              onEditNotes = { notesTarget = item },
              onShare = { onShareRecording(item) },
              onCallBack = {
                if (item.phoneNumber.isNotBlank()) {
                  onCallBack(item.phoneNumber, item.contactName)
                }
              },
              onDelete = { pendingDelete = item },
              modifier = Modifier.animateItem(),
            )
          }
        }
      }
    }
  }

  pendingDelete?.let { target ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text("Delete Recording?") },
      text = {
        Text(
          "Delete the call recording with ${
            target.contactName.ifBlank { target.phoneNumber.ifBlank { "Unknown" } }
          }? This permanently removes the audio file from this device."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            if (playbackState.playingRecordingId == target.id) {
              onStopPlayback()
            }
            onDeleteRecording(target)
            pendingDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_delete_recording_button"),
        ) {
          Text("Delete")
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
      },
    )
  }

  notesTarget?.let { target ->
    var notesInput by remember(target.id) { mutableStateOf(target.notes) }
    AlertDialog(
      onDismissRequest = { notesTarget = null },
      title = { Text("Recording Note") },
      text = {
        OutlinedTextField(
          value = notesInput,
          onValueChange = { notesInput = it },
          label = { Text("Note for ${target.contactName.ifBlank { target.phoneNumber }}") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth().testTag("recording_notes_input"),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            onUpdateNotes(target.id, notesInput)
            notesTarget = null
          },
          modifier = Modifier.testTag("save_recording_notes_button"),
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { notesTarget = null }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun NowPlayingBottomBar(
  recording: CallRecordingEntity,
  playbackState: RecordingPlaybackState,
  onTogglePlayPause: () -> Unit,
  onSkipBy: (Long) -> Unit,
  onCycleSpeed: () -> Unit,
  onStopPlayback: () -> Unit,
) {
  val title =
    playbackState.currentTitle.ifBlank {
      recording.contactName.ifBlank {
        PhoneNumberUtilsEx.formatDisplayNumber(recording.phoneNumber).ifBlank { "Recording" }
      }
    }
  val dur = playbackState.durationMillis.coerceAtLeast(1000L)
  val progress = (playbackState.positionMillis.toFloat() / dur.toFloat()).coerceIn(0f, 1f)

  Surface(
    tonalElevation = 8.dp,
    shadowElevation = 8.dp,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    modifier =
      Modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.navigationBars)
        .testTag("recordings_now_playing_bar"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(3.dp),
      )
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.GraphicEq,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          val statePrefix =
            when {
              playbackState.isPreparing -> "Loading"
              playbackState.isPlaying -> "Playing"
              else -> "Paused"
            }
          Text(
            text = "$statePrefix • $title",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              "${PhoneNumberUtilsEx.formatChronometer(playbackState.positionMillis)} / ${
                PhoneNumberUtilsEx.formatChronometer(dur)
              }",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = SpaceGroteskFontFamily,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = { onSkipBy(-10_000L) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("now_playing_replay10"),
        ) {
          Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds")
        }
        IconButton(
          onClick = onTogglePlayPause,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("now_playing_play_pause"),
        ) {
          if (playbackState.isPreparing) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
          } else {
            Icon(
              imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
            )
          }
        }
        IconButton(
          onClick = { onSkipBy(10_000L) },
          modifier = Modifier.minimumInteractiveComponentSize().testTag("now_playing_forward10"),
        ) {
          Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds")
        }
        Surface(
          onClick = onCycleSpeed,
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("now_playing_speed"),
        ) {
          val label =
            when (playbackState.playbackSpeed) {
              1.5f -> "1.5x"
              2f -> "2x"
              else -> "1x"
            }
          Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
              text = label,
              style = MaterialTheme.typography.labelMedium,
              fontFamily = SpaceGroteskFontFamily,
              fontWeight = FontWeight.Bold,
            )
          }
        }
        IconButton(
          onClick = onStopPlayback,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("now_playing_stop"),
        ) {
          Icon(Icons.Rounded.Stop, contentDescription = "Stop playback")
        }
      }
    }
  }
}

@Composable
private fun CallRecordingCard(
  recording: CallRecordingEntity,
  isThisSelected: Boolean,
  isPlaying: Boolean,
  isPreparing: Boolean,
  positionMillis: Long,
  durationMillis: Long,
  playbackSpeed: Float,
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSkipBy: (Long) -> Unit,
  onCycleSpeed: () -> Unit,
  onStopPlayback: () -> Unit,
  onToggleStarred: () -> Unit,
  onEditNotes: () -> Unit,
  onShare: () -> Unit,
  onCallBack: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val semantic = LocalADailerColors.current
  val title =
    recording.contactName.ifBlank {
      PhoneNumberUtilsEx.formatDisplayNumber(recording.phoneNumber).ifBlank { "Unknown" }
    }
  val isIncoming = recording.callDirection == "INCOMING"

  var scrubbingPosition by remember(recording.id, isThisSelected) { mutableStateOf<Float?>(null) }

  Card(
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border =
      BorderStroke(
        width = if (isThisSelected) 1.5.dp else 1.dp,
        color =
          if (isThisSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
          else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
      ),
    elevation = CardDefaults.cardElevation(defaultElevation = if (isThisSelected) 3.dp else 1.dp),
    modifier =
      modifier
        .fillMaxWidth()
        .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
        .testTag("recording_card_${recording.id}"),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onTogglePlayPause,
          modifier = Modifier.size(48.dp).testTag("recording_play_${recording.id}"),
        ) {
          Surface(
            modifier = Modifier.size(40.dp),
            shape = CircleShape,
            color =
              if (isPlaying) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.primaryContainer,
            contentColor =
              if (isPlaying) MaterialTheme.colorScheme.onPrimary
              else MaterialTheme.colorScheme.primary,
          ) {
            Box(contentAlignment = Alignment.Center) {
              if (isPreparing) {
                CircularProgressIndicator(
                  modifier = Modifier.size(20.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.primary,
                )
              } else {
                Icon(
                  imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription = if (isPlaying) "Pause recording" else "Play recording",
                )
              }
            }
          }
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector =
                if (isIncoming) Icons.AutoMirrored.Rounded.CallReceived
                else Icons.AutoMirrored.Rounded.CallMade,
              contentDescription = if (isIncoming) "Incoming" else "Outgoing",
              tint = if (isIncoming) MaterialTheme.colorScheme.primary else semantic.callGreen,
              modifier = Modifier.size(14.dp),
            )
            Text(
              text =
                "${PhoneNumberUtilsEx.formatRelativeTimestamp(recording.startedAtMillis)} • ${
                  PhoneNumberUtilsEx.formatChronometer(recording.durationSeconds * 1000L)
                }",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              fontFamily = SpaceGroteskFontFamily,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (recording.fileSizeBytes > 0L) {
            Text(
              text = Formatter.formatShortFileSize(context, recording.fileSizeBytes),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        IconButton(
          onClick = onToggleStarred,
          modifier = Modifier.size(48.dp).testTag("recording_star_${recording.id}"),
        ) {
          Icon(
            imageVector = if (recording.isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
            contentDescription = if (recording.isStarred) "Unstar recording" else "Star recording",
            tint =
              if (recording.isStarred) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (recording.notes.isNotBlank()) {
        Spacer(Modifier.height(6.dp))
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = recording.notes,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      AnimatedVisibility(visible = isThisSelected) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Spacer(Modifier.height(8.dp))
          val safeMax = durationMillis.coerceAtLeast(1000L).toFloat()
          val displayedPositionMs = scrubbingPosition?.toLong() ?: positionMillis
          Slider(
            value = displayedPositionMs.coerceIn(0L, safeMax.toLong()).toFloat(),
            onValueChange = { scrubbingPosition = it },
            onValueChangeFinished = {
              scrubbingPosition?.let { target ->
                onSeekTo(target.toLong())
              }
              scrubbingPosition = null
            },
            valueRange = 0f..safeMax,
            modifier = Modifier.fillMaxWidth().testTag("recording_slider_${recording.id}"),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text =
                "${PhoneNumberUtilsEx.formatChronometer(displayedPositionMs)} / ${
                  PhoneNumberUtilsEx.formatChronometer(durationMillis)
                }",
              style = MaterialTheme.typography.labelSmall,
              fontFamily = SpaceGroteskFontFamily,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              IconButton(
                onClick = { onSkipBy(-10_000L) },
                modifier = Modifier.size(48.dp),
              ) {
                Icon(Icons.Rounded.Replay10, contentDescription = "Rewind 10 seconds", modifier = Modifier.size(20.dp))
              }
              IconButton(
                onClick = { onSkipBy(10_000L) },
                modifier = Modifier.size(48.dp),
              ) {
                Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", modifier = Modifier.size(20.dp))
              }
              Surface(
                onClick = onCycleSpeed,
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.testTag("recording_speed_${recording.id}"),
              ) {
                val speedLabel =
                  when (playbackSpeed) {
                    1.5f -> "1.5x"
                    2f -> "2x"
                    else -> "1x"
                  }
                Text(
                  text = speedLabel,
                  style = MaterialTheme.typography.labelMedium,
                  fontFamily = SpaceGroteskFontFamily,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
              }
              IconButton(
                onClick = onStopPlayback,
                modifier = Modifier.size(48.dp).testTag("recording_stop_${recording.id}"),
              ) {
                Icon(Icons.Rounded.Stop, contentDescription = "Stop playback", modifier = Modifier.size(20.dp))
              }
            }
          }
        }
      }

      Spacer(Modifier.height(4.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (recording.phoneNumber.isNotBlank()) {
          IconButton(
            onClick = onCallBack,
            modifier = Modifier.size(48.dp).testTag("recording_call_${recording.id}"),
          ) {
            Icon(
              Icons.Rounded.Call,
              contentDescription = "Call back",
              tint = semantic.callGreen,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        IconButton(
          onClick = onEditNotes,
          modifier = Modifier.size(48.dp).testTag("recording_note_${recording.id}"),
        ) {
          Icon(
            Icons.Rounded.EditNote,
            contentDescription = "Edit recording note",
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onShare,
          modifier = Modifier.size(48.dp).testTag("recording_share_${recording.id}"),
        ) {
          Icon(
            Icons.Rounded.Share,
            contentDescription = "Share recording",
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onDelete,
          modifier = Modifier.size(48.dp).testTag("recording_delete_${recording.id}"),
        ) {
          Icon(
            Icons.Rounded.DeleteOutline,
            contentDescription = "Delete recording",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}
