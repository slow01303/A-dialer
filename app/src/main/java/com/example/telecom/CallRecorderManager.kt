package com.example.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.data.local.ADailerDatabase
import com.example.data.local.CallRecordingEntity
import com.example.data.local.DialerPreferences
import com.example.domain.model.AutoRecordRule
import com.example.util.PhoneNumberUtilsEx
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class CallRecordingUiState(
  val isRecording: Boolean = false,
  val isPaused: Boolean = false,
  val isPreparing: Boolean = false,
  val startedAtElapsedRealtime: Long = 0L,
  val startedAtEpochMillis: Long = 0L,
  val elapsedSeconds: Long = 0L,
  val activeFilePath: String? = null,
  val callerName: String = "",
  val callerNumber: String = "",
  val callDirection: String = "INCOMING",
  val errorMessage: String? = null,
  val statusNotice: String? = null,
)

interface CallRecorderEngine {
  fun start(outputFile: File)

  fun pause()

  fun resume()

  fun stop()

  fun release()
}

interface ResolvingCallRecorderEngine : CallRecorderEngine {
  fun actualOutputFile(): File?

  fun didStopCleanly(): Boolean

  fun minimumValidBytes(): Long
}

private data class RecorderProfile(
  val audioSource: Int,
  val outputFormat: Int,
  val audioEncoder: Int,
  val sampleRate: Int,
  val bitRate: Int,
  val extension: String,
)

private class AndroidMediaRecorderEngine(private val context: Context) : ResolvingCallRecorderEngine {
  private var recorder: MediaRecorder? = null
  private var wavRecorder: AudioRecordWavFallback? = null
  private var resolvedFile: File? = null
  private var stopCleanly: Boolean = false

  override fun actualOutputFile(): File? = resolvedFile

  override fun didStopCleanly(): Boolean = stopCleanly

  override fun minimumValidBytes(): Long = 128L

  override fun start(outputFile: File) {
    stopCleanly = false
    resolvedFile = null
    val parentDir = outputFile.parentFile?.apply { mkdirs() }
    val baseName = outputFile.nameWithoutExtension
    val m4aFile = outputFile
    val threeGpFile = File(parentDir, "$baseName.3gp")
    val wavFile = File(parentDir, "$baseName.wav")

    val profiles =
      listOf(
        RecorderProfile(
          audioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION,
          outputFormat = MediaRecorder.OutputFormat.MPEG_4,
          audioEncoder = MediaRecorder.AudioEncoder.AAC,
          sampleRate = 44_100,
          bitRate = 96_000,
          extension = "m4a",
        ),
        RecorderProfile(
          audioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION,
          outputFormat = MediaRecorder.OutputFormat.MPEG_4,
          audioEncoder = MediaRecorder.AudioEncoder.AAC,
          sampleRate = 16_000,
          bitRate = 32_000,
          extension = "m4a",
        ),
        RecorderProfile(
          audioSource = MediaRecorder.AudioSource.MIC,
          outputFormat = MediaRecorder.OutputFormat.MPEG_4,
          audioEncoder = MediaRecorder.AudioEncoder.AAC,
          sampleRate = 44_100,
          bitRate = 96_000,
          extension = "m4a",
        ),
        RecorderProfile(
          audioSource = MediaRecorder.AudioSource.MIC,
          outputFormat = MediaRecorder.OutputFormat.MPEG_4,
          audioEncoder = MediaRecorder.AudioEncoder.AAC,
          sampleRate = 16_000,
          bitRate = 32_000,
          extension = "m4a",
        ),
        RecorderProfile(
          audioSource = MediaRecorder.AudioSource.VOICE_RECOGNITION,
          outputFormat = MediaRecorder.OutputFormat.MPEG_4,
          audioEncoder = MediaRecorder.AudioEncoder.AAC,
          sampleRate = 16_000,
          bitRate = 32_000,
          extension = "m4a",
        ),
        RecorderProfile(
          audioSource = MediaRecorder.AudioSource.DEFAULT,
          outputFormat = MediaRecorder.OutputFormat.MPEG_4,
          audioEncoder = MediaRecorder.AudioEncoder.AAC,
          sampleRate = 16_000,
          bitRate = 32_000,
          extension = "m4a",
        ),
        RecorderProfile(
          audioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION,
          outputFormat = MediaRecorder.OutputFormat.THREE_GPP,
          audioEncoder = MediaRecorder.AudioEncoder.AMR_NB,
          sampleRate = 8_000,
          bitRate = 12_200,
          extension = "3gp",
        ),
        RecorderProfile(
          audioSource = MediaRecorder.AudioSource.MIC,
          outputFormat = MediaRecorder.OutputFormat.THREE_GPP,
          audioEncoder = MediaRecorder.AudioEncoder.AMR_NB,
          sampleRate = 8_000,
          bitRate = 12_200,
          extension = "3gp",
        ),
        RecorderProfile(
          audioSource = MediaRecorder.AudioSource.DEFAULT,
          outputFormat = MediaRecorder.OutputFormat.THREE_GPP,
          audioEncoder = MediaRecorder.AudioEncoder.AMR_NB,
          sampleRate = 8_000,
          bitRate = 12_200,
          extension = "3gp",
        ),
      )

    var lastError: Throwable? = null
    for (profile in profiles) {
      val target = if (profile.extension == "3gp") threeGpFile else m4aFile
      runCatching { target.delete() }
      val candidate = createRecorderInstance()
      try {
        candidate.setAudioSource(profile.audioSource)
        candidate.setOutputFormat(profile.outputFormat)
        candidate.setAudioEncoder(profile.audioEncoder)
        candidate.setAudioChannels(1)
        candidate.setAudioSamplingRate(profile.sampleRate)
        candidate.setAudioEncodingBitRate(profile.bitRate)
        FileOutputStream(target).use { fos ->
          candidate.setOutputFile(fos.fd)
          candidate.prepare()
        }
        candidate.start()
        recorder = candidate
        resolvedFile = target
        return
      } catch (t: Throwable) {
        lastError = t
        runCatching { candidate.reset() }
        runCatching { candidate.release() }
        runCatching { target.delete() }
      }
    }

    // Fallback to raw PCM -> WAV via AudioRecord when hardware MediaRecorder codecs fail
    val wavFallback = AudioRecordWavFallback()
    try {
      wavFallback.start(wavFile)
      wavRecorder = wavFallback
      resolvedFile = wavFile
      return
    } catch (t: Throwable) {
      lastError = t
      runCatching { wavFallback.release() }
      runCatching { wavFile.delete() }
    }

    throw IllegalStateException("Unable to start call audio recorder", lastError)
  }

  override fun pause() {
    wavRecorder?.let {
      it.pause()
      return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      runCatching { recorder?.pause() }
    }
  }

  override fun resume() {
    wavRecorder?.let {
      it.resume()
      return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      runCatching { recorder?.resume() }
    }
  }

  override fun stop() {
    val wav = wavRecorder
    if (wav != null) {
      stopCleanly = wav.stopAndFinalize()
      return
    }
    val mr = recorder ?: return
    stopCleanly =
      try {
        mr.stop()
        true
      } catch (_: Throwable) {
        false
      }
  }

  override fun release() {
    runCatching { wavRecorder?.release() }
    wavRecorder = null
    runCatching { recorder?.reset() }
    runCatching { recorder?.release() }
    recorder = null
  }

  private fun createRecorderInstance(): MediaRecorder {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      MediaRecorder(context)
    } else {
      @Suppress("DEPRECATION") MediaRecorder()
    }
  }
}

private class AudioRecordWavFallback {
  private var audioRecord: AudioRecord? = null
  private var writerThread: Thread? = null
  private var outputFile: File? = null
  private val running = AtomicBoolean(false)
  private val paused = AtomicBoolean(false)
  @Volatile private var totalAudioBytes: Long = 0L

  @SuppressLint("MissingPermission")
  fun start(targetFile: File) {
    val sampleRate = 16_000
    val channelConfig = AudioFormat.CHANNEL_IN_MONO
    val audioFormat = AudioFormat.ENCODING_PCM_16BIT
    val minBuffer = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
    if (minBuffer <= 0) {
      throw IllegalStateException("Invalid AudioRecord minBufferSize: $minBuffer")
    }
    val bufferSize = maxOf(minBuffer * 2, 4096)
    val sources =
      listOf(
        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        MediaRecorder.AudioSource.MIC,
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        MediaRecorder.AudioSource.DEFAULT,
      )

    var selectedRecord: AudioRecord? = null
    for (source in sources) {
      var candidate: AudioRecord? = null
      try {
        candidate = AudioRecord(source, sampleRate, channelConfig, audioFormat, bufferSize)
        if (candidate.state == AudioRecord.STATE_INITIALIZED) {
          candidate.startRecording()
          if (candidate.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
            selectedRecord = candidate
            break
          }
        }
        runCatching { candidate.release() }
      } catch (_: Throwable) {
        runCatching { candidate?.release() }
      }
    }

    val activeRecord =
      selectedRecord ?: throw IllegalStateException("Could not initialize AudioRecord fallback")

    runCatching { targetFile.delete() }
    outputFile = targetFile
    audioRecord = activeRecord
    totalAudioBytes = 0L
    paused.set(false)
    running.set(true)

    val fos = FileOutputStream(targetFile)
    fos.write(buildWavHeader(sampleRate = sampleRate, channels = 1, bitsPerSample = 16, dataBytes = 0L))
    fos.flush()

    val thread =
      Thread(
          {
            val buffer = ByteArray(bufferSize)
            try {
              while (running.get()) {
                val read = activeRecord.read(buffer, 0, buffer.size)
                if (read > 0 && !paused.get()) {
                  fos.write(buffer, 0, read)
                  totalAudioBytes += read.toLong()
                }
              }
              fos.flush()
            } catch (_: Throwable) {
              // Stop cleanly on IO/AudioRecord shutdown
            } finally {
              runCatching { fos.close() }
            }
          },
          "ADailerWavRecorder",
        )
        .apply { isDaemon = true }
    writerThread = thread
    thread.start()
  }

  fun pause() {
    paused.set(true)
  }

  fun resume() {
    paused.set(false)
  }

  fun stopAndFinalize(): Boolean {
    running.set(false)
    runCatching { audioRecord?.stop() }
    runCatching { writerThread?.join(2_000L) }
    val file = outputFile
    val written = totalAudioBytes
    if (file != null && file.exists() && written > 0L) {
      runCatching {
        RandomAccessFile(file, "rw").use { raf ->
          val totalDataLen = written + 36L
          val riffBytes =
            ByteBuffer.allocate(4)
              .order(ByteOrder.LITTLE_ENDIAN)
              .putInt(totalDataLen.toInt())
              .array()
          val dataBytes =
            ByteBuffer.allocate(4)
              .order(ByteOrder.LITTLE_ENDIAN)
              .putInt(written.toInt())
              .array()
          raf.seek(4L)
          raf.write(riffBytes)
          raf.seek(40L)
          raf.write(dataBytes)
        }
      }
      return true
    }
    return false
  }

  fun release() {
    running.set(false)
    runCatching { audioRecord?.stop() }
    runCatching { audioRecord?.release() }
    audioRecord = null
    runCatching { writerThread?.join(500L) }
    writerThread = null
  }

  private fun buildWavHeader(
    sampleRate: Int,
    channels: Int,
    bitsPerSample: Int,
    dataBytes: Long,
  ): ByteArray {
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val blockAlign = (channels * bitsPerSample / 8).toShort()
    val totalDataLen = dataBytes + 36L
    return ByteBuffer.allocate(44)
      .order(ByteOrder.LITTLE_ENDIAN)
      .apply {
        put("RIFF".toByteArray(Charsets.US_ASCII))
        putInt(totalDataLen.toInt())
        put("WAVE".toByteArray(Charsets.US_ASCII))
        put("fmt ".toByteArray(Charsets.US_ASCII))
        putInt(16) // PCM subchunk size
        putShort(1) // PCM format
        putShort(channels.toShort())
        putInt(sampleRate)
        putInt(byteRate)
        putShort(blockAlign)
        putShort(bitsPerSample.toShort())
        put("data".toByteArray(Charsets.US_ASCII))
        putInt(dataBytes.toInt())
      }
      .array()
  }
}

object CallRecorderManager {
  private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val lifecycleMutex = Mutex()

  private var engineFactory: (Context) -> CallRecorderEngine = { ctx ->
    AndroidMediaRecorderEngine(ctx.applicationContext)
  }

  private var activeEngine: CallRecorderEngine? = null
  private var activeFile: File? = null
  private var tickerJob: Job? = null
  private var pendingStartJob: Job? = null
  private var cancelPendingStartRequested: Boolean = false
  private var accumulatedActiveMs: Long = 0L
  private var segmentStartElapsedMs: Long = 0L

  private val _recordingState = MutableStateFlow(CallRecordingUiState())
  val recordingState: StateFlow<CallRecordingUiState> = _recordingState.asStateFlow()

  fun setEngineFactoryForTesting(factory: ((Context) -> CallRecorderEngine)?) {
    engineFactory =
      factory ?: { ctx -> AndroidMediaRecorderEngine(ctx.applicationContext) }
  }

  fun hasRecordAudioPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  fun shouldAutoRecord(
    prefs: DialerPreferences,
    isKnownContact: Boolean,
    isPrivateCaller: Boolean,
  ): Boolean {
    if (!prefs.autoRecordCalls) return false
    return when (prefs.autoRecordRule) {
      AutoRecordRule.ALL_CALLS -> true
      AutoRecordRule.UNKNOWN_ONLY -> !isKnownContact && !isPrivateCaller
      AutoRecordRule.CONTACTS_ONLY -> isKnownContact || isPrivateCaller
    }
  }

  fun startRecording(
    context: Context,
    callerName: String,
    callerNumber: String,
    callDirection: String = "INCOMING",
  ): Boolean {
    val appCtx = context.applicationContext ?: context
    if (!hasRecordAudioPermission(appCtx)) {
      _recordingState.value =
        _recordingState.value.copy(
          errorMessage = "Microphone permission is required to record calls."
        )
      return false
    }
    if (_recordingState.value.isRecording) {
      return true
    }

    val dir = File(appCtx.filesDir, "call_recordings").apply { mkdirs() }
    val nowEpoch = System.currentTimeMillis()
    val safeDigits = callerNumber.filter { it.isDigit() }.takeLast(10).ifBlank { "unknown" }
    val outFile = File(dir, "rec_${nowEpoch}_$safeDigits.m4a")
    val displayCaller = callerName.ifBlank { callerNumber.ifBlank { "Unknown" } }

    val engine = engineFactory(appCtx)
    return try {
      engine.start(outFile)
      val actualFile = (engine as? ResolvingCallRecorderEngine)?.actualOutputFile() ?: outFile
      activeEngine = engine
      activeFile = actualFile
      val nowElapsed = SystemClock.elapsedRealtime()
      accumulatedActiveMs = 0L
      segmentStartElapsedMs = nowElapsed
      CallRecordingForegroundService.start(appCtx, displayCaller)
      _recordingState.value =
        CallRecordingUiState(
          isRecording = true,
          isPaused = false,
          isPreparing = false,
          startedAtElapsedRealtime = nowElapsed,
          startedAtEpochMillis = nowEpoch,
          elapsedSeconds = 0L,
          activeFilePath = actualFile.absolutePath,
          callerName = displayCaller,
          callerNumber = callerNumber,
          callDirection = callDirection,
          errorMessage = null,
          statusNotice = null,
        )
      startTicker()
      true
    } catch (_: Throwable) {
      runCatching { engine.release() }
      runCatching { outFile.delete() }
      CallRecordingForegroundService.stop(appCtx)
      activeEngine = null
      activeFile = null
      _recordingState.value =
        CallRecordingUiState(
          isRecording = false,
          errorMessage = "Could not start call recording on this audio device.",
        )
      false
    }
  }

  fun startRecordingAsync(
    context: Context,
    callerName: String,
    callerNumber: String,
    callDirection: String = "INCOMING",
    onResult: (Boolean) -> Unit = {},
  ) {
    val appCtx = context.applicationContext ?: context
    if (!hasRecordAudioPermission(appCtx)) {
      _recordingState.value =
        _recordingState.value.copy(
          errorMessage = "Microphone permission is required to record calls."
        )
      onResult(false)
      return
    }
    if (_recordingState.value.isRecording || _recordingState.value.isPreparing) {
      onResult(true)
      return
    }

    cancelPendingStartRequested = false
    val displayCaller = callerName.ifBlank { callerNumber.ifBlank { "Unknown" } }
    _recordingState.value =
      CallRecordingUiState(
        isRecording = false,
        isPreparing = true,
        callerName = displayCaller,
        callerNumber = callerNumber,
        callDirection = callDirection,
      )
    CallRecordingForegroundService.start(appCtx, displayCaller)

    pendingStartJob =
      managerScope.launch {
        var success = false
        lifecycleMutex.withLock {
          if (cancelPendingStartRequested || _recordingState.value.isRecording) {
            if (!_recordingState.value.isRecording) {
              CallRecordingForegroundService.stop(appCtx)
              _recordingState.value = CallRecordingUiState()
            }
            return@withLock
          }

          val dir = File(appCtx.filesDir, "call_recordings").apply { mkdirs() }
          val nowEpoch = System.currentTimeMillis()
          val safeDigits = callerNumber.filter { it.isDigit() }.takeLast(10).ifBlank { "unknown" }
          val requestedOutFile = File(dir, "rec_${nowEpoch}_$safeDigits.m4a")
          val engine = engineFactory(appCtx)

          val startError =
            withContext(Dispatchers.IO) {
              try {
                engine.start(requestedOutFile)
                null
              } catch (t: Throwable) {
                t
              }
            }

          if (startError == null && !cancelPendingStartRequested) {
            val actualFile =
              (engine as? ResolvingCallRecorderEngine)?.actualOutputFile() ?: requestedOutFile
            activeEngine = engine
            activeFile = actualFile
            val nowElapsed = SystemClock.elapsedRealtime()
            accumulatedActiveMs = 0L
            segmentStartElapsedMs = nowElapsed
            _recordingState.value =
              CallRecordingUiState(
                isRecording = true,
                isPaused = false,
                isPreparing = false,
                startedAtElapsedRealtime = nowElapsed,
                startedAtEpochMillis = nowEpoch,
                elapsedSeconds = 0L,
                activeFilePath = actualFile.absolutePath,
                callerName = displayCaller,
                callerNumber = callerNumber,
                callDirection = callDirection,
                errorMessage = null,
                statusNotice = null,
              )
            startTicker()
            CallManager.callState.value?.let { uiState ->
              CallNotificationManager.showOrUpdateCallNotification(appCtx, uiState)
            }
            success = true
          } else {
            withContext(Dispatchers.IO) {
              runCatching { engine.stop() }
              runCatching { engine.release() }
              runCatching {
                (engine as? ResolvingCallRecorderEngine)?.actualOutputFile()?.delete()
              }
              runCatching { requestedOutFile.delete() }
            }
            CallRecordingForegroundService.stop(appCtx)
            activeEngine = null
            activeFile = null
            _recordingState.value =
              if (cancelPendingStartRequested) {
                CallRecordingUiState()
              } else {
                CallRecordingUiState(
                  isRecording = false,
                  isPreparing = false,
                  errorMessage = "Could not start call recording on this audio device.",
                )
              }
          }
        }
        onResult(success)
      }
  }

  fun togglePauseResume() {
    val current = _recordingState.value
    if (!current.isRecording) return
    val engine = activeEngine ?: return
    val nowElapsed = SystemClock.elapsedRealtime()
    if (current.isPaused) {
      engine.resume()
      segmentStartElapsedMs = nowElapsed
      _recordingState.value = current.copy(isPaused = false)
    } else {
      accumulatedActiveMs += (nowElapsed - segmentStartElapsedMs).coerceAtLeast(0L)
      engine.pause()
      _recordingState.value =
        current.copy(
          isPaused = true,
          elapsedSeconds = (accumulatedActiveMs / 1000L),
        )
    }
  }

  suspend fun stopRecordingAndSave(context: Context): CallRecordingEntity? {
    val appCtx = context.applicationContext ?: context
    cancelPendingStartRequested = true
    pendingStartJob?.let { job ->
      if (job.isActive) {
        runCatching { job.join() }
      }
    }
    pendingStartJob = null

    return lifecycleMutex.withLock {
      val current = _recordingState.value
      val engine = activeEngine
      val outFile = activeFile
      if (!current.isRecording && engine == null) {
        if (current.isPreparing) {
          _recordingState.value = CallRecordingUiState()
        }
        CallRecordingForegroundService.stop(appCtx)
        return@withLock null
      }

      tickerJob?.cancel()
      tickerJob = null

      val nowElapsed = SystemClock.elapsedRealtime()
      val totalMs =
        if (current.isPaused) accumulatedActiveMs
        else accumulatedActiveMs + (nowElapsed - segmentStartElapsedMs).coerceAtLeast(0L)

      activeEngine = null
      activeFile = null
      accumulatedActiveMs = 0L
      segmentStartElapsedMs = 0L

      val stopClean =
        withContext(Dispatchers.IO) {
          val stopOk = runCatching { engine?.stop() }.isSuccess
          val resolved = (engine as? ResolvingCallRecorderEngine)
          val engineClean = resolved?.didStopCleanly() ?: true
          runCatching { engine?.release() }
          stopOk && engineClean
        }

      CallRecordingForegroundService.stop(appCtx)

      val finalFile = (engine as? ResolvingCallRecorderEngine)?.actualOutputFile() ?: outFile
      val minBytes = (engine as? ResolvingCallRecorderEngine)?.minimumValidBytes() ?: 1L
      val fileSize = finalFile?.takeIf { it.exists() }?.length() ?: 0L

      if (!stopClean || finalFile == null || !finalFile.exists() || fileSize < minBytes) {
        withContext(Dispatchers.IO) {
          runCatching { finalFile?.delete() }
        }
        _recordingState.value =
          CallRecordingUiState(
            errorMessage =
              if (totalMs >= 1_500L) "No call audio could be captured by this device."
              else null,
          )
        CallManager.callState.value?.let { uiState ->
          CallNotificationManager.showOrUpdateCallNotification(appCtx, uiState)
        }
        return@withLock null
      }

      val probedDurationMs =
        withContext(Dispatchers.IO) { probeAudioDurationMillis(finalFile) }
      val durationSec =
        maxOf(probedDurationMs ?: 0L, totalMs).let { (it / 1000L).coerceAtLeast(1L) }

      val entity =
        CallRecordingEntity(
          contactName = current.callerName.ifBlank { current.callerNumber.ifBlank { "Unknown" } },
          phoneNumber = current.callerNumber,
          normalizedNumber = PhoneNumberUtilsEx.normalize(current.callerNumber),
          callDirection = current.callDirection,
          filePath = finalFile.absolutePath,
          durationSeconds = durationSec,
          fileSizeBytes = fileSize,
          startedAtMillis =
            current.startedAtEpochMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
        )

      val saved =
        withContext(Dispatchers.IO) {
          val insertedId =
            ADailerDatabase.getInstance(appCtx).dialerDao().insertCallRecording(entity)
          entity.copy(id = insertedId)
        }

      _recordingState.value = CallRecordingUiState(statusNotice = "Call recording saved")
      CallManager.callState.value?.let { uiState ->
        CallNotificationManager.showOrUpdateCallNotification(appCtx, uiState)
      }
      saved
    }
  }

  fun stopRecordingAsync(context: Context) {
    val cur = _recordingState.value
    if (!cur.isRecording && !cur.isPreparing && activeEngine == null) return
    val appCtx = context.applicationContext ?: context
    cancelPendingStartRequested = true
    managerScope.launch { stopRecordingAndSave(appCtx) }
  }

  fun clearError() {
    val cur = _recordingState.value
    if (cur.errorMessage != null) {
      _recordingState.value = cur.copy(errorMessage = null)
    }
  }

  fun clearNotice() {
    val cur = _recordingState.value
    if (cur.statusNotice != null) {
      _recordingState.value = cur.copy(statusNotice = null)
    }
  }

  fun resetForTesting() {
    tickerJob?.cancel()
    tickerJob = null
    pendingStartJob?.cancel()
    pendingStartJob = null
    cancelPendingStartRequested = false
    runCatching { activeEngine?.release() }
    activeEngine = null
    activeFile = null
    accumulatedActiveMs = 0L
    segmentStartElapsedMs = 0L
    _recordingState.value = CallRecordingUiState()
  }

  private fun probeAudioDurationMillis(file: File): Long? {
    val mmr = MediaMetadataRetriever()
    return try {
      mmr.setDataSource(file.absolutePath)
      mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
    } catch (_: Throwable) {
      null
    } finally {
      runCatching { mmr.release() }
    }
  }

  private fun startTicker() {
    tickerJob?.cancel()
    tickerJob =
      managerScope.launch {
        while (_recordingState.value.isRecording) {
          val cur = _recordingState.value
          if (!cur.isPaused) {
            val activeMs =
              accumulatedActiveMs +
                (SystemClock.elapsedRealtime() - segmentStartElapsedMs).coerceAtLeast(0L)
            val secs = activeMs / 1000L
            if (secs != cur.elapsedSeconds) {
              _recordingState.value = cur.copy(elapsedSeconds = secs)
            }
          }
          delay(500L)
        }
      }
  }
}
