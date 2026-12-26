package com.example.data.recordings

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import androidx.core.content.FileProvider
import com.example.data.local.CallRecordingEntity
import com.example.data.local.DialerDao
import com.example.telecom.CallManager
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RecordingPlaybackState(
  val playingRecordingId: Long? = null,
  val currentTitle: String = "",
  val isPlaying: Boolean = false,
  val isPreparing: Boolean = false,
  val positionMillis: Long = 0L,
  val durationMillis: Long = 0L,
  val playbackSpeed: Float = 1f,
  val errorMessage: String? = null,
)

class CallRecordingRepository(
  private val context: Context,
  private val dao: DialerDao,
) {
  val recordingsFlow: Flow<List<CallRecordingEntity>> = dao.observeCallRecordings()

  suspend fun toggleStarred(recording: CallRecordingEntity) {
    dao.updateCallRecordingStarred(recording.id, !recording.isStarred)
  }

  suspend fun updateNotes(recordingId: Long, notes: String) {
    dao.updateCallRecordingNotes(recordingId, notes.trim())
  }

  suspend fun deleteRecording(recording: CallRecordingEntity) {
    withContext(Dispatchers.IO) {
      runCatching {
        val file = resolveRecordingFile(context, recording.filePath)
        if (file.exists()) file.delete()
      }
    }
    dao.deleteCallRecording(recording.id)
  }

  fun shareRecording(recording: CallRecordingEntity): Boolean {
    val file = resolveRecordingFile(context, recording.filePath)
    if (!file.exists() || file.length() <= 0L) return false
    val mimeType =
      when (file.extension.lowercase()) {
        "m4a",
        "mp4" -> "audio/mp4"
        "3gp",
        "3gpp" -> "audio/3gpp"
        "wav" -> "audio/wav"
        else -> "audio/*"
      }
    return try {
      val authority = "${context.packageName}.fileprovider"
      val contentUri = FileProvider.getUriForFile(context, authority, file)
      val intent =
        Intent(Intent.ACTION_SEND).apply {
          type = mimeType
          putExtra(Intent.EXTRA_STREAM, contentUri)
          putExtra(
            Intent.EXTRA_SUBJECT,
            "Call recording - ${recording.contactName.ifBlank { recording.phoneNumber }}",
          )
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(
        Intent.createChooser(intent, "Share Call Recording").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      )
      true
    } catch (_: Throwable) {
      false
    }
  }
}

fun resolveRecordingFile(context: Context?, filePath: String): File {
  val direct = File(filePath)
  if (direct.exists() || context == null) return direct
  val fallback = File(File(context.filesDir, "call_recordings"), direct.name)
  return if (fallback.exists()) fallback else direct
}

class CallRecordingPlayer(
  private val context: Context? = null,
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  private val appContext: Context? = context?.applicationContext ?: context
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var mediaPlayer: MediaPlayer? = null
  private var prepareJob: Job? = null
  private var progressJob: Job? = null
  private var generation: Long = 0L
  private var speedWasModifiedOnPlayer: Boolean = false
  private var activeFocusRequest: AudioFocusRequest? = null

  private val audioManager: AudioManager? =
    appContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

  private val focusChangeListener =
    AudioManager.OnAudioFocusChangeListener { focusChange ->
      when (focusChange) {
        AudioManager.AUDIOFOCUS_LOSS,
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pauseIfPlaying()
        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
          runCatching { mediaPlayer?.setVolume(0.25f, 0.25f) }
        }
        AudioManager.AUDIOFOCUS_GAIN -> {
          runCatching { mediaPlayer?.setVolume(1f, 1f) }
        }
      }
    }

  private val _state = MutableStateFlow(RecordingPlaybackState())
  val state: StateFlow<RecordingPlaybackState> = _state.asStateFlow()

  fun togglePlayPause(recording: CallRecordingEntity) {
    val current = _state.value
    if (current.playingRecordingId == recording.id && current.isPreparing) {
      return
    }
    if (current.playingRecordingId == recording.id && mediaPlayer != null) {
      val mp = mediaPlayer!!
      val currentlyPlaying = runCatching { mp.isPlaying }.getOrDefault(current.isPlaying)
      if (currentlyPlaying) {
        runCatching { mp.pause() }
        abandonAudioFocus()
        progressJob?.cancel()
        val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(current.positionMillis)
        _state.value = current.copy(isPlaying = false, positionMillis = pos.coerceAtLeast(0L))
      } else {
        requestAudioFocus()
        ensureNormalPlaybackAudioMode()
        val startedOk =
          runCatching {
            mp.start()
            if (current.playbackSpeed != 1f || speedWasModifiedOnPlayer) {
              applySpeed(mp, current.playbackSpeed)
            }
            true
          }.getOrDefault(false)
        if (startedOk) {
          _state.value = current.copy(isPlaying = true, errorMessage = null)
          startProgressLoop()
        } else {
          loadAndStart(recording)
        }
      }
      return
    }

    loadAndStart(recording)
  }

  private fun loadAndStart(recording: CallRecordingEntity) {
    stopInternal(clearSelection = false)
    val myGen = ++generation
    val file = resolveRecordingFile(appContext, recording.filePath)
    if (!file.exists() || !file.canRead() || file.length() <= 0L) {
      _state.value =
        RecordingPlaybackState(
          playingRecordingId = null,
          playbackSpeed = _state.value.playbackSpeed,
          errorMessage = "Audio file is missing or empty.",
        )
      return
    }

    val title = recording.contactName.ifBlank { recording.phoneNumber.ifBlank { "Recording" } }
    val estimatedDurationMs = (recording.durationSeconds * 1000L).coerceAtLeast(1_000L)
    _state.value =
      RecordingPlaybackState(
        playingRecordingId = recording.id,
        currentTitle = title,
        isPlaying = false,
        isPreparing = true,
        positionMillis = 0L,
        durationMillis = estimatedDurationMs,
        playbackSpeed = _state.value.playbackSpeed,
        errorMessage = null,
      )

    prepareJob =
      scope.launch {
        val preparedPlayer =
          withContext(ioDispatcher) {
            val mp = MediaPlayer()
            try {
              mp.setAudioAttributes(
                AudioAttributes.Builder()
                  .setUsage(AudioAttributes.USAGE_MEDIA)
                  .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                  .build()
              )
              val preparedViaFd =
                try {
                  FileInputStream(file).use { fis ->
                    mp.setDataSource(fis.fd)
                    mp.prepare()
                  }
                  true
                } catch (_: Throwable) {
                  false
                }
              if (!preparedViaFd) {
                runCatching { mp.reset() }
                mp.setAudioAttributes(
                  AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                )
                mp.setDataSource(file.absolutePath)
                mp.prepare()
              }
              Result.success(mp)
            } catch (ce: CancellationException) {
              runCatching { mp.release() }
              throw ce
            } catch (t: Throwable) {
              runCatching { mp.release() }
              Result.failure(t)
            }
          }

        if (myGen != generation) {
          preparedPlayer.getOrNull()?.let { stale -> runCatching { stale.release() } }
          return@launch
        }

        val mp =
          preparedPlayer.getOrElse {
            _state.value =
              RecordingPlaybackState(
                playingRecordingId = null,
                playbackSpeed = _state.value.playbackSpeed,
                errorMessage = "Could not play this call recording (${file.extension.uppercase().ifBlank { "audio" }}).",
              )
            return@launch
          }

        speedWasModifiedOnPlayer = false
        mp.setOnCompletionListener {
          if (myGen != generation) return@setOnCompletionListener
          progressJob?.cancel()
          abandonAudioFocus()
          _state.value =
            _state.value.copy(
              isPlaying = false,
              positionMillis = 0L,
            )
          runCatching { mp.seekTo(0) }
        }
        mp.setOnErrorListener { _, _, _ ->
          if (myGen != generation) return@setOnErrorListener true
          progressJob?.cancel()
          abandonAudioFocus()
          runCatching { mp.release() }
          if (mediaPlayer === mp) {
            mediaPlayer = null
          }
          _state.value =
            RecordingPlaybackState(
              playingRecordingId = null,
              playbackSpeed = _state.value.playbackSpeed,
              errorMessage = "Playback failed for this call recording.",
            )
          true
        }

        requestAudioFocus()
        ensureNormalPlaybackAudioMode()

        val started =
          try {
            mp.start()
            val targetSpeed = _state.value.playbackSpeed
            if (targetSpeed != 1f) {
              applySpeed(mp, targetSpeed)
            }
            true
          } catch (_: Throwable) {
            false
          }

        if (!started) {
          abandonAudioFocus()
          runCatching { mp.release() }
          _state.value =
            RecordingPlaybackState(
              playingRecordingId = null,
              playbackSpeed = _state.value.playbackSpeed,
              errorMessage = "Could not start audio playback on this device.",
            )
          return@launch
        }

        mediaPlayer = mp
        val rawDur = runCatching { mp.duration.toLong() }.getOrDefault(0L)
        val finalDuration = if (rawDur > 0L) rawDur else estimatedDurationMs
        _state.value =
          RecordingPlaybackState(
            playingRecordingId = recording.id,
            currentTitle = title,
            isPlaying = true,
            isPreparing = false,
            positionMillis = 0L,
            durationMillis = finalDuration,
            playbackSpeed = _state.value.playbackSpeed,
            errorMessage = null,
          )
        startProgressLoop()
      }
  }

  fun seekTo(positionMillis: Long) {
    val current = _state.value
    val maxDur = current.durationMillis.coerceAtLeast(0L)
    val clamped = positionMillis.coerceIn(0L, maxDur)
    mediaPlayer?.let { mp ->
      runCatching { mp.seekTo(clamped.toInt()) }
    }
    _state.value = current.copy(positionMillis = clamped)
  }

  fun skipBy(deltaMillis: Long) {
    if (_state.value.playingRecordingId == null) return
    seekTo(_state.value.positionMillis + deltaMillis)
  }

  fun cycleSpeed() {
    val next =
      when (_state.value.playbackSpeed) {
        1f -> 1.5f
        1.5f -> 2f
        else -> 1f
      }
    _state.value = _state.value.copy(playbackSpeed = next)
    mediaPlayer?.let { mp ->
      val playing = runCatching { mp.isPlaying }.getOrDefault(false)
      if (playing && (next != 1f || speedWasModifiedOnPlayer)) {
        applySpeed(mp, next)
      }
    }
  }

  fun pauseIfPlaying() {
    val current = _state.value
    val mp = mediaPlayer ?: return
    if (runCatching { mp.isPlaying }.getOrDefault(current.isPlaying)) {
      runCatching { mp.pause() }
      progressJob?.cancel()
      abandonAudioFocus()
      val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(current.positionMillis)
      _state.value = current.copy(isPlaying = false, positionMillis = pos.coerceAtLeast(0L))
    }
  }

  fun stop() {
    stopInternal(clearSelection = true)
  }

  private fun stopInternal(clearSelection: Boolean) {
    generation++
    prepareJob?.cancel()
    prepareJob = null
    progressJob?.cancel()
    progressJob = null
    abandonAudioFocus()
    val mp = mediaPlayer
    mediaPlayer = null
    speedWasModifiedOnPlayer = false
    if (mp != null) {
      runCatching { mp.stop() }
      runCatching { mp.release() }
    }
    if (clearSelection) {
      _state.value = RecordingPlaybackState(playbackSpeed = _state.value.playbackSpeed)
    }
  }

  fun clearError() {
    _state.value = _state.value.copy(errorMessage = null)
  }

  private fun applySpeed(mp: MediaPlayer, speed: Float) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      runCatching {
        mp.playbackParams = mp.playbackParams.setSpeed(speed)
        speedWasModifiedOnPlayer = speed != 1f
      }
    }
  }

  private fun ensureNormalPlaybackAudioMode() {
    val am = audioManager ?: return
    if (CallManager.callState.value == null) {
      runCatching {
        if (am.mode != AudioManager.MODE_NORMAL) {
          am.mode = AudioManager.MODE_NORMAL
        }
      }
    }
  }

  private fun requestAudioFocus() {
    val am = audioManager ?: return
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val attrs =
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req =
          AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
        activeFocusRequest = req
        am.requestAudioFocus(req)
      } else {
        @Suppress("DEPRECATION")
        am.requestAudioFocus(
          focusChangeListener,
          AudioManager.STREAM_MUSIC,
          AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
        )
      }
    }
  }

  private fun abandonAudioFocus() {
    val am = audioManager ?: return
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        activeFocusRequest?.let { req -> am.abandonAudioFocusRequest(req) }
        activeFocusRequest = null
      } else {
        @Suppress("DEPRECATION")
        am.abandonAudioFocus(focusChangeListener)
      }
    }
  }

  private fun startProgressLoop() {
    progressJob?.cancel()
    progressJob =
      scope.launch {
        while (_state.value.isPlaying) {
          val mp = mediaPlayer ?: break
          val pos =
            runCatching { mp.currentPosition.toLong() }
              .getOrDefault(_state.value.positionMillis)
              .coerceAtLeast(0L)
          val rawDur = runCatching { mp.duration.toLong() }.getOrDefault(0L)
          val dur =
            if (rawDur > 0L) rawDur.coerceAtLeast(pos)
            else _state.value.durationMillis.coerceAtLeast(pos)
          _state.value = _state.value.copy(positionMillis = pos, durationMillis = dur)
          delay(150L)
        }
      }
  }
}
