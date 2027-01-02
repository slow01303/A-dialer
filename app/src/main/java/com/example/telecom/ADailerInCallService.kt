package com.example.telecom

import android.content.Intent
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import com.example.data.local.ADailerDatabase
import com.example.data.local.DialerPreferences
import com.example.data.local.DialerPreferencesRepository
import com.example.ui.incall.InCallActivity
import com.example.util.PhoneNumberUtilsEx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ADailerInCallService : InCallService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  override fun onCreate() {
    super.onCreate()
    CallManager.attachService(this)
    CallNotificationManager.ensureChannels(this)
  }

  override fun onDestroy() {
    CallManager.detachService()
    CallNotificationManager.cancelCallNotification(this)
    serviceScope.cancel()
    super.onDestroy()
  }

  override fun onCallAdded(call: Call) {
    super.onCallAdded(call)
    CallManager.registerPendingIncomingCall(call)
    val rawNumber = call.details?.handle?.schemeSpecificPart.orEmpty()
    val normalized = PhoneNumberUtilsEx.normalize(rawNumber)

    serviceScope.launch {
      val prefs =
        try {
          DialerPreferencesRepository(applicationContext).preferencesFlow.first()
        } catch (_: Throwable) {
          DialerPreferences()
        }

      val stateCompat = getCompatCallState(call)
      val presentation = call.details?.handlePresentation ?: android.telecom.TelecomManager.PRESENTATION_ALLOWED
      val isPrivateOrHidden =
        rawNumber.isBlank() ||
          presentation == android.telecom.TelecomManager.PRESENTATION_RESTRICTED ||
          presentation == android.telecom.TelecomManager.PRESENTATION_UNKNOWN ||
          presentation == android.telecom.TelecomManager.PRESENTATION_PAYPHONE
      if (stateCompat == Call.STATE_RINGING) {
        val isBlocked =
          (isPrivateOrHidden && prefs.blockPrivateNumbers) ||
            (normalized.isNotEmpty() &&
              try {
                ADailerDatabase.getInstance(applicationContext).dialerDao().isBlocked(normalized)
              } catch (_: Throwable) {
                false
              })
        if (isBlocked) {
          CallManager.clearPendingIncomingCall(call)
          runCatching { call.reject(false, null) }
          return@launch
        }
      }

      if (getCompatCallState(call) == Call.STATE_DISCONNECTED) {
        CallManager.clearPendingIncomingCall(call)
        return@launch
      }

      CallManager.onCallAdded(call, applicationContext)

      if (getCompatCallState(call) == Call.STATE_RINGING) {
        val callerContext =
          withContext(Dispatchers.IO) {
            CallManager.getAlertController()?.lookupCallerAlertContext(rawNumber)
              ?: CallerAlertContext()
          }
        CallManager.startIncomingAlertIfStillRinging(
          call = call,
          prefs = prefs,
          callerContext = callerContext,
        )
      }

      if (prefs.autoSpeakerOnCall && stateCompat != Call.STATE_RINGING) {
        @Suppress("DEPRECATION") runCatching { setAudioRoute(CallAudioState.ROUTE_SPEAKER) }
      }

      CallManager.callState.value?.let { uiState ->
        CallNotificationManager.showOrUpdateCallNotification(applicationContext, uiState)
      }

      try {
        val inCallIntent =
          Intent(this@ADailerInCallService, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
          }
        startActivity(inCallIntent)
      } catch (_: Throwable) {
        // Fallback to high-priority call notification if BAL prevents direct launch
      }
    }
  }

  override fun onCallRemoved(call: Call) {
    super.onCallRemoved(call)
    CallManager.onCallRemoved(call)
    val remainingState = CallManager.callState.value
    if (remainingState == null || remainingState.state == CallLifecycleState.DISCONNECTED) {
      CallNotificationManager.cancelCallNotification(applicationContext)
    } else {
      CallNotificationManager.showOrUpdateCallNotification(applicationContext, remainingState)
    }
  }

  fun onCallStateUpdated(call: Call, state: Int) {
    val uiState = CallManager.callState.value ?: return
    if (state == Call.STATE_DISCONNECTED) {
      if (!CallManager.hasOtherLiveCall(excluding = call)) {
        CallNotificationManager.cancelCallNotification(applicationContext)
      }
    } else {
      CallNotificationManager.showOrUpdateCallNotification(applicationContext, uiState)
    }
  }

  override fun onSilenceRinger() {
    super.onSilenceRinger()
    // Android Telecom invokes onSilenceRinger() when the user presses Volume/Power while ringing,
    // even when InCallActivity is not in the foreground or the OS intercepts the key event.
    CallManager.silenceIncomingCall(notifyTelecom = false)
  }

  @Deprecated("Deprecated in API 34")
  override fun onCallAudioStateChanged(audioState: CallAudioState?) {
    @Suppress("DEPRECATION") super.onCallAudioStateChanged(audioState)
    if (audioState != null) {
      CallManager.onAudioStateChanged(audioState)
    }
  }

  override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
    super.onCallEndpointChanged(callEndpoint)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      CallManager.onCallEndpointChanged(callEndpoint)
    }
  }

  override fun onAvailableCallEndpointsChanged(availableEndpoints: MutableList<CallEndpoint>) {
    super.onAvailableCallEndpointsChanged(availableEndpoints)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      CallManager.onAvailableCallEndpointsChanged(availableEndpoints)
    }
  }

  override fun onMuteStateChanged(isMuted: Boolean) {
    super.onMuteStateChanged(isMuted)
    CallManager.onMuteStateChanged(isMuted)
  }

  @Suppress("DEPRECATION")
  private fun getCompatCallState(call: Call): Int {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      call.details.state
    } else {
      call.state
    }
  }
}
