package com.example.telecom

import android.Manifest
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.data.local.ADailerDatabase
import com.example.data.local.DialerPreferences
import com.example.domain.model.VibrationPattern
import com.example.util.PhoneNumberUtilsEx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class IncomingAlertPolicy(
  val shouldRing: Boolean,
  val shouldVibrate: Boolean,
  val reason: String,
)

data class CallerAlertContext(
  val isKnownContact: Boolean = false,
  val isStarredContact: Boolean = false,
  val customRingtoneUri: String? = null,
)

class IncomingCallAlertController(
  private val appContext: Context,
  private val onExternalSilenceRequested: (() -> Unit)? = null,
) {

  private var activeCallToken: String? = null
  private val silencedCallTokens = mutableSetOf<String>()
  private var activeRingtone: Ringtone? = null
  private var isCurrentlyRinging: Boolean = false
  private var isCurrentlyVibrating: Boolean = false
  private var alertStartedElapsedMs: Long = 0L
  private var lastObservedRingerMode: Int? = null
  private var initialStreamVolumes: Map<Int, Int> = emptyMap()
  private var lastKnownPrefs: DialerPreferences = DialerPreferences()
  private var lastCallerContext: CallerAlertContext = CallerAlertContext()
  private var ringerModeReceiver: BroadcastReceiver? = null
  private var volumeChangedReceiver: BroadcastReceiver? = null
  private var volumeSettingsObserver: ContentObserver? = null
  private val flashScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var flashJob: Job? = null
  private var flashCameraId: String? = null

  val isAlerting: Boolean
    get() =
      activeCallToken != null &&
        (isCurrentlyRinging || isCurrentlyVibrating || flashJob?.isActive == true)

  val isVibratingNow: Boolean
    get() = isCurrentlyVibrating

  val isRingingNow: Boolean
    get() = isCurrentlyRinging

  fun startIncomingAlert(
    callToken: String,
    prefs: DialerPreferences,
    callerContext: CallerAlertContext,
    hasOngoingNonRingingCall: Boolean = false,
  ): IncomingAlertPolicy {
    if (callToken in silencedCallTokens) {
      return IncomingAlertPolicy(
        shouldRing = false,
        shouldVibrate = false,
        reason = "Call $callToken was silenced by user",
      )
    }

    if (activeCallToken == callToken && (isCurrentlyRinging || isCurrentlyVibrating)) {
      return IncomingAlertPolicy(
        shouldRing = isCurrentlyRinging,
        shouldVibrate = isCurrentlyVibrating,
        reason = "Already alerting for call $callToken",
      )
    }

    if (activeCallToken != null && activeCallToken != callToken && (isCurrentlyRinging || isCurrentlyVibrating)) {
      return IncomingAlertPolicy(
        shouldRing = isCurrentlyRinging,
        shouldVibrate = isCurrentlyVibrating,
        reason = "Another ringing call already owns active alert",
      )
    }

    activeCallToken = callToken
    alertStartedElapsedMs = SystemClock.elapsedRealtime()
    val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    lastObservedRingerMode = audioManager?.ringerMode
    initialStreamVolumes = captureStreamVolumes(audioManager)
    lastKnownPrefs = prefs
    lastCallerContext = callerContext

    val policy =
      evaluatePolicyForCurrentEnvironment(
        prefs = prefs,
        callerContext = callerContext,
        hasOngoingNonRingingCall = hasOngoingNonRingingCall,
      )

    applyPolicy(policy, prefs, callerContext)
    registerRingerModeObserver()
    return policy
  }

  /**
   * Immediately stops ringtone, vibration, and camera flash alert ONLY for this call token,
   * without changing the device ring volume or silencing future calls.
   */
  fun silenceCall(callToken: String? = activeCallToken): Boolean {
    val targetToken = callToken ?: activeCallToken
    if (targetToken != null) {
      silencedCallTokens.add(targetToken)
    }
    val wasAlerting = isCurrentlyRinging || isCurrentlyVibrating || flashJob?.isActive == true
    if (callToken == null || activeCallToken == null || activeCallToken == callToken) {
      unregisterRingerModeObserver()
      stopRingtone()
      stopVibration()
      stopFlashAlert()
    }
    return wasAlerting || targetToken != null
  }

  fun isCallSilenced(callToken: String? = activeCallToken): Boolean =
    callToken != null && callToken in silencedCallTokens

  fun stopAlert(callToken: String? = null) {
    if (callToken != null && activeCallToken != null && activeCallToken != callToken) {
      silencedCallTokens.remove(callToken)
      return
    }
    if (callToken != null) {
      silencedCallTokens.remove(callToken)
    } else {
      silencedCallTokens.clear()
    }
    activeCallToken = null
    lastObservedRingerMode = null
    initialStreamVolumes = emptyMap()
    unregisterRingerModeObserver()
    stopRingtone()
    stopVibration()
    stopFlashAlert()
  }

  fun release() {
    stopAlert(null)
    flashScope.cancel()
  }

  fun previewPattern(pattern: VibrationPattern): Boolean {
    stopVibration()
    val vibrator = resolveVibrator() ?: return false
    if (!vibrator.hasVibrator()) return false
    return startVibratorEffect(vibrator, pattern, repeat = false)
  }

  fun evaluatePolicyForCurrentEnvironment(
    prefs: DialerPreferences,
    callerContext: CallerAlertContext,
    hasOngoingNonRingingCall: Boolean,
  ): IncomingAlertPolicy {
    val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
    val notificationManager =
      appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    val interruptionFilter =
      notificationManager?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
    val dndPolicy = runCatching { notificationManager?.notificationPolicy }.getOrNull()

    return evaluateIncomingAlertPolicy(
      ringerMode = ringerMode,
      interruptionFilter = interruptionFilter,
      dndPolicy = dndPolicy,
      prefs = prefs,
      callerContext = callerContext,
      hasOngoingNonRingingCall = hasOngoingNonRingingCall,
      hasVibratorHardware = hasVibratorHardware(),
      systemVibrateWhenRingingNormal = isSystemVibrateWhenRingingEnabled(),
      systemRingVibrationIntensityZero = isSystemRingVibrationIntensityExplicitlyZero(),
    )
  }

  private fun applyPolicy(
    policy: IncomingAlertPolicy,
    prefs: DialerPreferences,
    callerContext: CallerAlertContext,
  ) {
    if (policy.shouldRing) {
      if (!isCurrentlyRinging) {
        startRingtone(callerContext.customRingtoneUri)
      }
    } else {
      stopRingtone()
    }

    if (policy.shouldVibrate) {
      if (!isCurrentlyVibrating) {
        val vibrator = resolveVibrator()
        if (vibrator != null && vibrator.hasVibrator()) {
          isCurrentlyVibrating =
            startVibratorEffect(
              vibrator = vibrator,
              pattern = prefs.incomingCallVibrationPattern,
              repeat = true,
            )
        } else {
          isCurrentlyVibrating = false
        }
      }
    } else {
      stopVibration()
    }

    if (prefs.flashOnIncomingCall && (policy.shouldRing || policy.shouldVibrate)) {
      startFlashAlert()
    } else {
      stopFlashAlert()
    }
  }

  private fun startFlashAlert() {
    if (flashJob?.isActive == true) return
    val cameraManager =
      appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
    val cameraId =
      flashCameraId
        ?: runCatching {
          cameraManager.cameraIdList.firstOrNull { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
              chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
          } ?: cameraManager.cameraIdList.firstOrNull { id ->
            cameraManager.getCameraCharacteristics(id)
              .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
          }
        }.getOrNull()?.also { flashCameraId = it }
        ?: return

    flashJob =
      flashScope.launch {
        var torchOn = false
        try {
          while (isActive) {
            torchOn = !torchOn
            runCatching { cameraManager.setTorchMode(cameraId, torchOn) }
            delay(if (torchOn) 280L else 420L)
          }
        } finally {
          runCatching { cameraManager.setTorchMode(cameraId, false) }
        }
      }
  }

  private fun stopFlashAlert() {
    val active = flashJob
    flashJob = null
    active?.cancel()
    val camId = flashCameraId
    if (camId != null) {
      val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
      runCatching { cameraManager?.setTorchMode(camId, false) }
    }
  }

  fun pulseHaptic(durationMs: Long = 55L) {
    val vibrator = resolveVibrator() ?: return
    if (!vibrator.hasVibrator()) return
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(
          VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
        )
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(durationMs)
      }
    }
  }

  private fun startRingtone(customUriString: String?) {
    stopRingtone()
    val uri =
      customUriString?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        ?: runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) }.getOrNull()
        ?: return
    try {
      val ringtone = RingtoneManager.getRingtone(appContext, uri) ?: return
      ringtone.audioAttributes =
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        ringtone.isLooping = true
      }
      ringtone.play()
      activeRingtone = ringtone
      isCurrentlyRinging = true
    } catch (_: Throwable) {
      activeRingtone = null
      isCurrentlyRinging = false
    }
  }

  private fun stopRingtone() {
    val ringtone = activeRingtone
    activeRingtone = null
    isCurrentlyRinging = false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      runCatching { ringtone?.volume = 0f }
    }
    // Always invoke stop() unconditionally: Ringtone.isPlaying can report false during IPC startup.
    runCatching { ringtone?.stop() }
  }

  private fun startVibratorEffect(
    vibrator: Vibrator,
    pattern: VibrationPattern,
    repeat: Boolean,
  ): Boolean {
    return try {
      val repeatIndex = if (repeat) 0 else -1
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val effect =
          if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(pattern.timings, pattern.amplitudes, repeatIndex)
          } else {
            VibrationEffect.createWaveform(pattern.timings, repeatIndex)
          }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          val attrs =
            VibrationAttributes.Builder()
              .setUsage(VibrationAttributes.USAGE_RINGTONE)
              .build()
          vibrator.vibrate(effect, attrs)
        } else {
          val audioAttrs =
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
              .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
              .build()
          @Suppress("DEPRECATION")
          vibrator.vibrate(effect, audioAttrs)
        }
      } else {
        @Suppress("DEPRECATION")
        vibrator.vibrate(pattern.timings, repeatIndex)
      }
      true
    } catch (_: Throwable) {
      false
    }
  }

  private fun stopVibration() {
    runCatching { resolveVibrator()?.cancel() }
    isCurrentlyVibrating = false
  }

  fun hasVibratorHardware(): Boolean = runCatching { resolveVibrator()?.hasVibrator() == true }.getOrDefault(false)

  private fun resolveVibrator(): Vibrator? {
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = appContext.getSystemService(VibratorManager::class.java)
        manager?.defaultVibrator
      } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
      }
    } catch (_: Throwable) {
      null
    }
  }

  private fun isSystemVibrateWhenRingingEnabled(): Boolean {
    return try {
      @Suppress("DEPRECATION")
      val value = Settings.System.getInt(appContext.contentResolver, Settings.System.VIBRATE_WHEN_RINGING, -1)
      when {
        value == 0 -> false
        value > 0 -> true
        else -> !isSystemRingVibrationIntensityExplicitlyZero()
      }
    } catch (_: Throwable) {
      true
    }
  }

  private fun isSystemRingVibrationIntensityExplicitlyZero(): Boolean {
    return try {
      val intensity = Settings.System.getInt(appContext.contentResolver, "ring_vibration_intensity", -1)
      intensity == 0
    } catch (_: Throwable) {
      false
    }
  }

  private fun captureStreamVolumes(audioManager: AudioManager?): Map<Int, Int> {
    if (audioManager == null) return emptyMap()
    val snapshot = mutableMapOf<Int, Int>()
    for (stream in WATCHED_VOLUME_STREAMS) {
      runCatching { snapshot[stream] = audioManager.getStreamVolume(stream) }
    }
    return snapshot
  }

  private fun hasAnyWatchedVolumeChanged(): Boolean {
    if (initialStreamVolumes.isEmpty()) return false
    val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
    return initialStreamVolumes.any { (stream, initialVol) ->
      runCatching { audioManager.getStreamVolume(stream) != initialVol }.getOrDefault(false)
    }
  }

  private fun silenceForHardwareEvent(currentToken: String) {
    silenceCall(currentToken)
    onExternalSilenceRequested?.invoke()
  }

  private fun registerRingerModeObserver() {
    if (ringerModeReceiver == null) {
      val systemReceiver =
        object : BroadcastReceiver() {
          override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            val currentToken = activeCallToken ?: return
            if (currentToken in silencedCallTokens) return

            when (action) {
              Intent.ACTION_SCREEN_OFF -> {
                // Power / side hardware button pressed while ringing (even if InCallActivity isn't focused).
                silenceForHardwareEvent(currentToken)
              }

              AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                val currentMode =
                  (appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.ringerMode
                val previousMode = lastObservedRingerMode
                lastObservedRingerMode = currentMode
                // If the user toggled the hardware silent/vibrate switch or pressed volume down to
                // vibrate/silent during ringing, silence only this incoming call immediately.
                if (previousMode != null && currentMode != null && currentMode != previousMode) {
                  silenceForHardwareEvent(currentToken)
                  return
                }
                val updatedPolicy =
                  evaluatePolicyForCurrentEnvironment(
                    prefs = lastKnownPrefs,
                    callerContext = lastCallerContext,
                    hasOngoingNonRingingCall = false,
                  )
                applyPolicy(updatedPolicy, lastKnownPrefs, lastCallerContext)
              }
            }
          }
        }
      runCatching {
        val systemFilter =
          IntentFilter().apply {
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(Intent.ACTION_SCREEN_OFF)
          }
        ContextCompat.registerReceiver(
          appContext,
          systemReceiver,
          systemFilter,
          ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ringerModeReceiver = systemReceiver
      }
    }

    if (volumeChangedReceiver == null) {
      val volReceiver =
        object : BroadcastReceiver() {
          override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_VOLUME_CHANGED) return
            val currentToken = activeCallToken ?: return
            if (currentToken in silencedCallTokens) return

            val streamType = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
            val isRelevantStream = streamType == -1 || streamType in WATCHED_VOLUME_STREAMS
            if (!isRelevantStream) return

            val newVol = intent.getIntExtra(EXTRA_VOLUME_STREAM_VALUE, -1)
            val prevVol = intent.getIntExtra(EXTRA_PREV_VOLUME_STREAM_VALUE, -1)
            val volumeActuallyChanged = newVol != -1 && prevVol != -1 && newVol != prevVol
            val elapsedSinceStart = SystemClock.elapsedRealtime() - alertStartedElapsedMs
            if (volumeActuallyChanged || elapsedSinceStart >= VOLUME_BROADCAST_GUARD_MS) {
              silenceForHardwareEvent(currentToken)
            }
          }
        }
      runCatching {
        // ACTION_VOLUME_CHANGED is an unprotected AudioService broadcast and MUST be registered
        // with RECEIVER_EXPORTED on Android 13+ (API 33-36) or the OS silently drops it.
        ContextCompat.registerReceiver(
          appContext,
          volReceiver,
          IntentFilter(ACTION_VOLUME_CHANGED),
          ContextCompat.RECEIVER_EXPORTED,
        )
        volumeChangedReceiver = volReceiver
      }
    }

    if (volumeSettingsObserver == null) {
      val observer =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
          override fun onChange(selfChange: Boolean) {
            val currentToken = activeCallToken ?: return
            if (currentToken in silencedCallTokens) return
            if (hasAnyWatchedVolumeChanged()) {
              silenceForHardwareEvent(currentToken)
            }
          }
        }
      runCatching {
        appContext.contentResolver.registerContentObserver(
          Settings.System.CONTENT_URI,
          true,
          observer,
        )
        volumeSettingsObserver = observer
      }
    }
  }

  private fun unregisterRingerModeObserver() {
    ringerModeReceiver?.let { receiver ->
      ringerModeReceiver = null
      runCatching { appContext.unregisterReceiver(receiver) }
    }
    volumeChangedReceiver?.let { receiver ->
      volumeChangedReceiver = null
      runCatching { appContext.unregisterReceiver(receiver) }
    }
    volumeSettingsObserver?.let { observer ->
      volumeSettingsObserver = null
      runCatching { appContext.contentResolver.unregisterContentObserver(observer) }
    }
  }

  suspend fun lookupCallerAlertContext(rawNumber: String): CallerAlertContext {
    if (rawNumber.isBlank()) return CallerAlertContext()
    var isKnown = false
    var isStarred = false
    var customRingtone: String? = null
    var contactId: String? = null

    if (
      ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED
    ) {
      runCatching {
        val uri =
          Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(rawNumber))
        appContext.contentResolver
          .query(
            uri,
            arrayOf(
              ContactsContract.PhoneLookup.CONTACT_ID,
              ContactsContract.PhoneLookup.STARRED,
              ContactsContract.PhoneLookup.CUSTOM_RINGTONE,
            ),
            null,
            null,
            null,
          )
          ?.use { cursor ->
            if (cursor.moveToFirst()) {
              isKnown = true
              contactId = cursor.getString(0)
              isStarred = cursor.getInt(1) == 1
              customRingtone = cursor.getString(2)?.takeIf { it.isNotBlank() }
            }
          }
      }
    }

    if (customRingtone == null && contactId != null) {
      runCatching {
        val ringtones = ADailerDatabase.getInstance(appContext).dialerDao().getContactRingtonesList()
        customRingtone = ringtones.firstOrNull { it.contactId == contactId }?.ringtoneUri
      }
    }

    return CallerAlertContext(
      isKnownContact = isKnown,
      isStarredContact = isStarred,
      customRingtoneUri = customRingtone,
    )
  }

  companion object {
    const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
    const val EXTRA_VOLUME_STREAM_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
    const val EXTRA_PREV_VOLUME_STREAM_VALUE = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"
    private const val VOLUME_BROADCAST_GUARD_MS = 50L
    private val WATCHED_VOLUME_STREAMS =
      intArrayOf(
        AudioManager.STREAM_RING,
        AudioManager.STREAM_NOTIFICATION,
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_VOICE_CALL,
        AudioManager.STREAM_SYSTEM,
      )

    fun evaluateIncomingAlertPolicy(
      ringerMode: Int,
      interruptionFilter: Int,
      dndPolicy: NotificationManager.Policy?,
      prefs: DialerPreferences,
      callerContext: CallerAlertContext,
      hasOngoingNonRingingCall: Boolean,
      hasVibratorHardware: Boolean,
      systemVibrateWhenRingingNormal: Boolean,
      systemRingVibrationIntensityZero: Boolean,
    ): IncomingAlertPolicy {
      if (hasOngoingNonRingingCall) {
        return IncomingAlertPolicy(
          shouldRing = false,
          shouldVibrate = false,
          reason = "Suppressed full alert during active call",
        )
      }

      if (!isAllowedByDoNotDisturb(interruptionFilter, dndPolicy, callerContext)) {
        return IncomingAlertPolicy(
          shouldRing = false,
          shouldVibrate = false,
          reason = "Suppressed by Do Not Disturb",
        )
      }

      return when (ringerMode) {
        AudioManager.RINGER_MODE_SILENT ->
          IncomingAlertPolicy(
            shouldRing = false,
            shouldVibrate = false,
            reason = "Phone is in Silent mode",
          )

        AudioManager.RINGER_MODE_VIBRATE -> {
          val canVibrate =
            hasVibratorHardware &&
              prefs.incomingCallVibrationEnabled &&
              prefs.vibrateInVibrateModeEnabled &&
              !systemRingVibrationIntensityZero
          IncomingAlertPolicy(
            shouldRing = false,
            shouldVibrate = canVibrate,
            reason =
              if (canVibrate) "Vibrate mode active: vibrating without audible ringtone"
              else "Vibrate mode active: vibration disabled by settings or hardware",
          )
        }

        AudioManager.RINGER_MODE_NORMAL -> {
          val canVibrate =
            hasVibratorHardware &&
              prefs.incomingCallVibrationEnabled &&
              systemVibrateWhenRingingNormal &&
              !systemRingVibrationIntensityZero
          IncomingAlertPolicy(
            shouldRing = true,
            shouldVibrate = canVibrate,
            reason =
              if (canVibrate) "Normal mode: ringing and vibrating"
              else "Normal mode: ringing only",
          )
        }

        else ->
          IncomingAlertPolicy(
            shouldRing = false,
            shouldVibrate = false,
            reason = "Unknown ringer mode ($ringerMode)",
          )
      }
    }

    fun isAllowedByDoNotDisturb(
      interruptionFilter: Int,
      dndPolicy: NotificationManager.Policy?,
      callerContext: CallerAlertContext,
    ): Boolean {
      return when (interruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_NONE,
        NotificationManager.INTERRUPTION_FILTER_ALARMS -> false

        NotificationManager.INTERRUPTION_FILTER_PRIORITY -> {
          val policy = dndPolicy ?: return false
          val callsAllowed =
            (policy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_CALLS) != 0
          if (!callsAllowed) return false
          when (policy.priorityCallSenders) {
            NotificationManager.Policy.PRIORITY_SENDERS_ANY -> true
            NotificationManager.Policy.PRIORITY_SENDERS_CONTACTS -> callerContext.isKnownContact
            NotificationManager.Policy.PRIORITY_SENDERS_STARRED -> callerContext.isStarredContact
            else -> false
          }
        }

        else -> true
      }
    }
  }
}
