package com.example.ui.incall

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.telecom.CallAudioState
import android.view.KeyEvent
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.ThemeMode
import com.example.telecom.ActiveCallUiState
import com.example.telecom.CallLifecycleState
import com.example.telecom.CallManager
import com.example.telecom.CallRecorderManager
import com.example.telecom.CallRecordingUiState
import com.example.ui.components.ContactAvatar
import com.example.ui.theme.LocalADailerColors
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.util.PhoneNumberUtilsEx
import kotlinx.coroutines.delay

class InCallActivity : ComponentActivity() {

  private var consumedSilenceKeyDown: Int? = null

  private val screenOffSilenceReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action == Intent.ACTION_SCREEN_OFF && CallManager.hasRingingCall()) {
          CallManager.silenceIncomingCall()
        }
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      setShowWhenLocked(true)
      setTurnScreenOn(true)
    } else {
      @Suppress("DEPRECATION")
      window.addFlags(
        WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
          WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
          WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
      )
    }
    enableEdgeToEdge()
    volumeControlStream = AudioManager.STREAM_RING

    runCatching {
      ContextCompat.registerReceiver(
        this,
        screenOffSilenceReceiver,
        IntentFilter(Intent.ACTION_SCREEN_OFF),
        ContextCompat.RECEIVER_NOT_EXPORTED,
      )
    }

    setContent {
      MyApplicationTheme(themeMode = ThemeMode.DARK) {
        val context = LocalContext.current
        val callState by CallManager.callState.collectAsStateWithLifecycle()
        val recordingState by CallRecorderManager.recordingState.collectAsStateWithLifecycle()
        var pendingRecordAfterPermission by remember { mutableStateOf(false) }

        val recordAudioPermissionLauncher =
          rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && pendingRecordAfterPermission) {
              pendingRecordAfterPermission = false
              CallManager.toggleRecording(context)
            } else {
              pendingRecordAfterPermission = false
            }
          }

        LaunchedEffect(callState?.state) {
          if (callState == null || callState?.state == CallLifecycleState.DISCONNECTED) {
            delay(550)
            val latest = CallManager.callState.value
            if (latest == null || latest.state == CallLifecycleState.DISCONNECTED) {
              finish()
            }
          }
        }

        InCallScreen(
          callState = callState,
          recordingState = recordingState,
          onAnswer = { CallManager.answerCall() },
          onDecline = { CallManager.rejectCall() },
          onSilence = { CallManager.silenceIncomingCall() },
          onDisconnect = { CallManager.disconnectCall() },
          onToggleMute = { CallManager.toggleMute() },
          onToggleSpeaker = { CallManager.toggleSpeaker() },
          onToggleBluetooth = { CallManager.toggleBluetooth() },
          onToggleHold = { CallManager.toggleHold() },
          onToggleRecord = {
            if (recordingState.isRecording) {
              CallManager.toggleRecording(context)
            } else if (CallRecorderManager.hasRecordAudioPermission(context)) {
              CallManager.toggleRecording(context)
            } else {
              pendingRecordAfterPermission = true
              recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
          },
          onToggleRecordPause = { CallManager.toggleRecordingPause() },
          onDismissRecordError = {
            CallRecorderManager.clearError()
            CallRecorderManager.clearNotice()
          },
          onDtmfDigit = { digit ->
            CallManager.playDtmf(digit)
            CallManager.stopDtmf()
          },
        )
      }
    }
  }

  override fun dispatchKeyEvent(event: KeyEvent): Boolean {
    if (handleHardwareSilenceKey(event)) {
      return true
    }
    return super.dispatchKeyEvent(event)
  }

  override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
    if (event != null && handleHardwareSilenceKey(event)) {
      return true
    }
    return super.onKeyDown(keyCode, event)
  }

  private fun handleHardwareSilenceKey(event: KeyEvent): Boolean {
    val isActivelyAlerting = CallManager.getAlertController()?.isAlerting == true
    if (!CallManager.hasRingingCall() && !isActivelyAlerting) return false
    val keyCode = event.keyCode
    if (keyCode == KeyEvent.KEYCODE_UNKNOWN || keyCode == KeyEvent.KEYCODE_ENDCALL) {
      return false
    }

    val isVolumeOrNavKey =
      keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
        keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
        keyCode == KeyEvent.KEYCODE_VOLUME_MUTE ||
        keyCode == KeyEvent.KEYCODE_MUTE ||
        keyCode == KeyEvent.KEYCODE_POWER ||
        keyCode == KeyEvent.KEYCODE_SLEEP ||
        keyCode == KeyEvent.KEYCODE_WAKEUP ||
        keyCode == KeyEvent.KEYCODE_BACK ||
        keyCode == KeyEvent.KEYCODE_MENU ||
        keyCode == KeyEvent.KEYCODE_CAMERA ||
        keyCode == KeyEvent.KEYCODE_FOCUS ||
        keyCode == KeyEvent.KEYCODE_HEADSETHOOK ||
        keyCode == KeyEvent.KEYCODE_MEDIA_PLAY ||
        keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE ||
        keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
        keyCode == KeyEvent.KEYCODE_MEDIA_STOP ||
        keyCode == KeyEvent.KEYCODE_MEDIA_NEXT ||
        keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS ||
        keyCode == KeyEvent.KEYCODE_APP_SWITCH ||
        keyCode == KeyEvent.KEYCODE_ASSIST ||
        keyCode == KeyEvent.KEYCODE_VOICE_ASSIST ||
        keyCode == KeyEvent.KEYCODE_CALL

    val alreadySilenced =
      CallManager.callState.value?.isRingerSilenced == true && !isActivelyAlerting

    if (event.action == KeyEvent.ACTION_DOWN) {
      if (!alreadySilenced && event.repeatCount == 0) {
        CallManager.silenceIncomingCall()
        consumedSilenceKeyDown = keyCode
        return true
      }
      // Keep volume/navigation keys from adjusting system volume or closing the call screen.
      if (isVolumeOrNavKey) {
        consumedSilenceKeyDown = keyCode
        return true
      }
    } else if (event.action == KeyEvent.ACTION_UP) {
      if (consumedSilenceKeyDown == keyCode) {
        consumedSilenceKeyDown = null
        return true
      }
      if (!alreadySilenced) {
        CallManager.silenceIncomingCall()
        return true
      }
      if (isVolumeOrNavKey) {
        return true
      }
    }
    return false
  }

  override fun onDestroy() {
    runCatching { unregisterReceiver(screenOffSilenceReceiver) }
    super.onDestroy()
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InCallScreen(
  callState: ActiveCallUiState?,
  onAnswer: () -> Unit,
  onDecline: () -> Unit,
  onDisconnect: () -> Unit,
  onToggleMute: () -> Unit,
  onToggleSpeaker: () -> Unit,
  onToggleBluetooth: () -> Unit,
  onToggleHold: () -> Unit,
  onDtmfDigit: (Char) -> Unit,
  onSilence: () -> Unit = {},
  recordingState: CallRecordingUiState = CallRecordingUiState(),
  onToggleRecord: () -> Unit = {},
  onToggleRecordPause: () -> Unit = {},
  onDismissRecordError: () -> Unit = {},
) {
  val semantic = LocalADailerColors.current
  var showDtmfPad by remember { mutableStateOf(false) }
  var dtmfSequence by remember { mutableStateOf("") }
  var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

  LaunchedEffect(callState?.state, callState?.connectedAtElapsedRealtime) {
    while (callState?.state == CallLifecycleState.ACTIVE) {
      nowElapsed = SystemClock.elapsedRealtime()
      delay(1000L)
    }
  }

  val isRingingGlobal = callState?.state == CallLifecycleState.RINGING

  Box(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.Center,
  ) {
    IncomingCallerPhotoBackdrop(
      photoUri = callState?.callerPhotoUri,
      isRinging = isRingingGlobal,
    )

    Box(
      modifier =
        Modifier.fillMaxSize()
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(horizontal = 24.dp, vertical = 16.dp),
      contentAlignment = Alignment.Center,
    ) {
    if (callState == null) {
      Text(
        text = "Call Ended",
        style = MaterialTheme.typography.headlineMedium,
        color = Color.White,
      )
    } else {
      val isRinging = callState.state == CallLifecycleState.RINGING
      val isPulsing =
        isRinging ||
          callState.state == CallLifecycleState.DIALING ||
          callState.state == CallLifecycleState.CONNECTING

      Column(
        modifier = Modifier.fillMaxSize().widthIn(max = 460.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        // Top Caller Info
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
          modifier = Modifier.weight(1f, fill = false).padding(top = 12.dp, bottom = 8.dp),
        ) {
          val statusLabel =
            when (callState.state) {
              CallLifecycleState.RINGING -> "Incoming Call"
              CallLifecycleState.DIALING -> "Dialing..."
              CallLifecycleState.CONNECTING -> "Connecting..."
              CallLifecycleState.HOLDING -> "On Hold"
              CallLifecycleState.DISCONNECTING -> "Ending..."
              CallLifecycleState.DISCONNECTED -> "Call Ended"
              CallLifecycleState.ACTIVE -> {
                val start = callState.connectedAtElapsedRealtime
                if (start != null) PhoneNumberUtilsEx.formatChronometer(nowElapsed - start)
                else "Connected"
              }
              CallLifecycleState.IDLE -> ""
            }

          LaunchedEffect(recordingState.statusNotice) {
            if (!recordingState.statusNotice.isNullOrBlank()) {
              delay(2400L)
              onDismissRecordError()
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(50),
              color = Color.White.copy(alpha = 0.1f),
            ) {
              Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelLarge,
                fontFamily = SpaceGroteskFontFamily,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
              )
            }

            if (recordingState.isPreparing) {
              Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.16f),
              ) {
                Text(
                  text = "Starting...",
                  style = MaterialTheme.typography.labelMedium,
                  fontFamily = SpaceGroteskFontFamily,
                  color = Color.White,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
              }
            } else if (recordingState.isRecording) {
              RecordingTimerBadge(
                elapsedSeconds = recordingState.elapsedSeconds,
                isPaused = recordingState.isPaused,
              )
            }
          }

          AnimatedVisibility(visible = !recordingState.statusNotice.isNullOrBlank()) {
            Column {
              Spacer(Modifier.height(8.dp))
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = semantic.callGreen.copy(alpha = 0.24f),
                border = BorderStroke(1.dp, semantic.callGreen.copy(alpha = 0.65f)),
                modifier = Modifier.clickable(onClick = onDismissRecordError),
              ) {
                Text(
                  text = recordingState.statusNotice.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = Color.White,
                  textAlign = TextAlign.Center,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
              }
            }
          }

          AnimatedVisibility(visible = !recordingState.errorMessage.isNullOrBlank()) {
            Column {
              Spacer(Modifier.height(8.dp))
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = semantic.missedCoral.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, semantic.missedCoral.copy(alpha = 0.6f)),
                modifier = Modifier.clickable(onClick = onDismissRecordError),
              ) {
                Text(
                  text = recordingState.errorMessage.orEmpty(),
                  style = MaterialTheme.typography.bodySmall,
                  color = Color.White,
                  textAlign = TextAlign.Center,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
              }
            }
          }

          Spacer(Modifier.height(20.dp))

          PulsingCallerAvatar(
            name = callState.callerName.ifBlank { callState.callerNumber },
            photoUri = callState.callerPhotoUri,
            isPulsing = isPulsing,
            isRinging = isRinging,
          )

          Spacer(Modifier.height(16.dp))

          Text(
            text = callState.callerName.ifBlank { "Unknown" },
            style = MaterialTheme.typography.displayMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )

          if (callState.callerNumber.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
              text = PhoneNumberUtilsEx.formatDisplayNumber(callState.callerNumber),
              style = MaterialTheme.typography.titleMedium,
              fontFamily = SpaceGroteskFontFamily,
              color = Color.White.copy(alpha = 0.72f),
            )
          }
        }

        // Optional DTMF Pad
        AnimatedVisibility(visible = showDtmfPad && !isRinging) {
          InCallDtmfPad(
            enteredDigits = dtmfSequence,
            onDigit = { ch ->
              dtmfSequence += ch
              onDtmfDigit(ch)
            },
          )
        }

        // Bottom Controls
        if (isRinging) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            Surface(
              onClick = { if (!callState.isRingerSilenced) onSilence() },
              shape = RoundedCornerShape(50),
              color =
                if (callState.isRingerSilenced) Color.White.copy(alpha = 0.08f)
                else Color.White.copy(alpha = 0.16f),
              border =
                BorderStroke(
                  1.dp,
                  if (callState.isRingerSilenced) Color.White.copy(alpha = 0.16f)
                  else Color.White.copy(alpha = 0.35f),
                ),
              modifier = Modifier.testTag("incall_silence_button"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector =
                    if (callState.isRingerSilenced) Icons.Rounded.NotificationsOff
                    else Icons.AutoMirrored.Rounded.VolumeOff,
                  contentDescription = stringResource(R.string.cd_silence_call),
                  tint = if (callState.isRingerSilenced) Color.White.copy(alpha = 0.72f) else Color.White,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text =
                    if (callState.isRingerSilenced) "Silenced for this call"
                    else "Silence • Press any button",
                  style = MaterialTheme.typography.labelLarge,
                  fontFamily = SpaceGroteskFontFamily,
                  color = if (callState.isRingerSilenced) Color.White.copy(alpha = 0.72f) else Color.White,
                )
              }
            }
            IncomingCallSlideControls(
              onAnswer = onAnswer,
              onDecline = onDecline,
            )
          }
        } else {
          Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(22.dp),
          ) {
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
              verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
              InCallToggleAction(
                icon = if (callState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                label = if (callState.isMuted) "Unmute" else "Mute",
                active = callState.isMuted,
                contentDescription = stringResource(R.string.cd_mute),
                onClick = onToggleMute,
              )
              InCallToggleAction(
                icon = Icons.Rounded.Dialpad,
                label = "Keypad",
                active = showDtmfPad,
                contentDescription = stringResource(R.string.cd_keypad_toggle),
                onClick = { showDtmfPad = !showDtmfPad },
              )
              val speakerOn = callState.audioRoute == CallAudioState.ROUTE_SPEAKER
              InCallToggleAction(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                label = "Speaker",
                active = speakerOn,
                contentDescription = stringResource(R.string.cd_speaker),
                onClick = onToggleSpeaker,
              )
              InCallToggleAction(
                icon =
                  if (recordingState.isRecording || recordingState.isPreparing) Icons.Rounded.Stop
                  else Icons.Rounded.FiberManualRecord,
                label =
                  when {
                    recordingState.isPreparing -> "Starting"
                    recordingState.isRecording -> "Stop Rec"
                    else -> "Record"
                  },
                active = recordingState.isRecording || recordingState.isPreparing,
                activeContainerColor = semantic.missedCoral,
                activeContentColor = Color.White,
                contentDescription =
                  if (recordingState.isRecording) stringResource(R.string.cd_stop_recording)
                  else stringResource(R.string.cd_record_call),
                onClick = onToggleRecord,
                modifier = Modifier.testTag("incall_record_button"),
              )
              if (recordingState.isRecording) {
                InCallToggleAction(
                  icon =
                    if (recordingState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                  label = if (recordingState.isPaused) "Resume" else "Pause Rec",
                  active = recordingState.isPaused,
                  contentDescription =
                    if (recordingState.isPaused) "Resume recording" else "Pause recording",
                  onClick = onToggleRecordPause,
                  modifier = Modifier.testTag("incall_record_pause_button"),
                )
              }
              if (callState.isBluetoothAvailable) {
                InCallToggleAction(
                  icon =
                    if (callState.isBluetoothActive) Icons.Rounded.BluetoothAudio
                    else Icons.Rounded.Bluetooth,
                  label = "Bluetooth",
                  active = callState.isBluetoothActive,
                  contentDescription = stringResource(R.string.cd_bluetooth),
                  onClick = onToggleBluetooth,
                )
              }
              if (callState.canHold) {
                val onHold = callState.state == CallLifecycleState.HOLDING
                InCallToggleAction(
                  icon = if (onHold) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                  label = if (onHold) "Resume" else "Hold",
                  active = onHold,
                  contentDescription = stringResource(R.string.cd_hold),
                  onClick = onToggleHold,
                )
              }
            }

            FloatingActionButton(
              onClick = onDisconnect,
              containerColor = semantic.missedCoral,
              contentColor = Color.White,
              shape = CircleShape,
              modifier = Modifier.size(72.dp).testTag("incall_hangup_button"),
            ) {
              Icon(
                Icons.Rounded.CallEnd,
                contentDescription = stringResource(R.string.cd_end_call),
                modifier = Modifier.size(30.dp),
              )
            }
          }
        }
      }
    }
    }
  }
}

@Composable
private fun RecordingTimerBadge(
  elapsedSeconds: Long,
  isPaused: Boolean,
) {
  val semantic = LocalADailerColors.current
  val pulseTransition = rememberInfiniteTransition(label = "rec_dot_pulse")
  val dotAlpha by
    pulseTransition.animateFloat(
      initialValue = 1f,
      targetValue = if (isPaused) 1f else 0.25f,
      animationSpec = infiniteRepeatable(animation = tween(700), repeatMode = RepeatMode.Reverse),
      label = "rec_dot_alpha",
    )
  val formatted = PhoneNumberUtilsEx.formatChronometer(elapsedSeconds * 1000L)
  Surface(
    shape = RoundedCornerShape(50),
    color = semantic.missedCoral.copy(alpha = 0.22f),
    border = BorderStroke(1.dp, semantic.missedCoral.copy(alpha = 0.7f)),
    modifier = Modifier.testTag("incall_recording_badge"),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box(
        modifier =
          Modifier.size(8.dp)
            .graphicsLayer { alpha = dotAlpha }
            .clip(CircleShape)
            .background(if (isPaused) Color(0xFFFBBF24) else semantic.missedCoral)
      )
      Text(
        text = if (isPaused) "PAUSED $formatted" else "REC $formatted",
        style = MaterialTheme.typography.labelMedium,
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        color = Color.White,
      )
    }
  }
}

@Composable
private fun PulsingCallerAvatar(
  name: String,
  photoUri: String?,
  isPulsing: Boolean,
  isRinging: Boolean,
) {
  val semantic = LocalADailerColors.current
  val infiniteTransition = rememberInfiniteTransition(label = "call_pulse")
  val pulseScale by
    infiniteTransition.animateFloat(
      initialValue = 1f,
      targetValue = if (isPulsing) 1.24f else 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(1200),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "pulse_scale",
    )
  val rippleProgress by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2200, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "ring_ripple",
    )
  val avatarBreath by
    infiniteTransition.animateFloat(
      initialValue = 1f,
      targetValue = if (isRinging) 1.045f else 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1400),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "avatar_breath",
    )

  val avatarSize = if (isRinging) 114.dp else 104.dp
  Box(contentAlignment = Alignment.Center) {
    if (isRinging) {
      listOf(0f, 0.5f).forEach { phaseOffset ->
        val p = (rippleProgress + phaseOffset) % 1f
        val ringScale = 1f + p * 0.58f
        val ringAlpha = (1f - p) * 0.42f
        Box(
          modifier =
            Modifier.size(avatarSize)
              .graphicsLayer {
                scaleX = ringScale
                scaleY = ringScale
                alpha = ringAlpha
              }
              .border(
                BorderStroke(2.dp, semantic.callGreen.copy(alpha = 0.75f)),
                CircleShape,
              )
        )
      }
    }
    if (isPulsing) {
      Box(
        modifier =
          Modifier.size(avatarSize + 16.dp)
            .scale(pulseScale)
            .clip(CircleShape)
            .background(Color(0xFF3B82F6).copy(alpha = 0.22f))
      )
    }
    ContactAvatar(
      name = name,
      photoUri = photoUri,
      size = avatarSize,
      modifier =
        Modifier.graphicsLayer {
            scaleX = avatarBreath
            scaleY = avatarBreath
          }
          .border(
            BorderStroke(
              width = if (isRinging) 2.5.dp else 1.dp,
              color = Color.White.copy(alpha = if (isRinging) 0.55f else 0.2f),
            ),
            CircleShape,
          )
          .testTag("incall_caller_avatar"),
    )
  }
}

@Composable
private fun InCallToggleAction(
  icon: ImageVector,
  label: String,
  active: Boolean,
  contentDescription: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  activeContainerColor: Color = Color.White,
  activeContentColor: Color = Color(0xFF090D16),
) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Surface(
      modifier = modifier.size(56.dp).clip(CircleShape).clickable(onClick = onClick),
      shape = CircleShape,
      color = if (active) activeContainerColor else Color.White.copy(alpha = 0.14f),
      contentColor = if (active) activeContentColor else Color.White,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(imageVector = icon, contentDescription = contentDescription, modifier = Modifier.size(24.dp))
      }
    }
    Spacer(Modifier.height(6.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = Color.White.copy(alpha = 0.85f),
    )
  }
}

@Composable
private fun InCallDtmfPad(
  enteredDigits: String,
  onDigit: (Char) -> Unit,
) {
  val rows =
    listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9'), listOf('*', '0', '#'))
  Surface(
    shape = RoundedCornerShape(22.dp),
    color = Color.White.copy(alpha = 0.08f),
    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (enteredDigits.isNotEmpty()) {
        Text(
          text = enteredDigits,
          fontFamily = SpaceGroteskFontFamily,
          fontSize = 18.sp,
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      rows.forEach { row ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          row.forEach { ch ->
            Surface(
              modifier =
                Modifier.weight(1f)
                  .height(48.dp)
                  .clip(RoundedCornerShape(14.dp))
                  .clickable { onDigit(ch) },
              color = Color.White.copy(alpha = 0.12f),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(
                  text = ch.toString(),
                  fontFamily = SpaceGroteskFontFamily,
                  fontWeight = FontWeight.SemiBold,
                  fontSize = 20.sp,
                  color = Color.White,
                )
              }
            }
          }
        }
      }
    }
  }
}
