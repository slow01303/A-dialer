package com.example.telecom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.OutcomeReceiver
import android.os.SystemClock
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.example.data.local.ADailerDatabase
import com.example.data.local.DialerPreferences
import com.example.data.local.DialerPreferencesRepository
import com.example.security.SecurityCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CallLifecycleState {
  IDLE,
  RINGING,
  DIALING,
  CONNECTING,
  ACTIVE,
  HOLDING,
  DISCONNECTING,
  DISCONNECTED,
}

data class ActiveCallUiState(
  val callerName: String = "",
  val callerNumber: String = "",
  val callerPhotoUri: String? = null,
  val state: CallLifecycleState = CallLifecycleState.IDLE,
  val connectedAtElapsedRealtime: Long? = null,
  val isMuted: Boolean = false,
  val audioRoute: Int = CallAudioState.ROUTE_EARPIECE,
  val supportedAudioRoutes: Int = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER,
  val canHold: Boolean = false,
  val isBluetoothAvailable: Boolean = false,
  val isBluetoothActive: Boolean = false,
  val activeCallCount: Int = 1,
  val isPrivateCaller: Boolean = false,
  val isKnownContact: Boolean = false,
  val callDirection: String = "INCOMING",
  val isRingerSilenced: Boolean = false,
)

object CallManager {
  private val callManagerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private var inCallService: ADailerInCallService? = null
  private var alertController: IncomingCallAlertController? = null
  private val trackedCalls = mutableListOf<Call>()
  private data class CallCallerIdentity(
    val displayName: String,
    val number: String,
    val photoUri: String?,
    val isPrivate: Boolean,
  )

  private val callDirections = mutableMapOf<Int, String>()
  private val callIdentities = mutableMapOf<Int, CallCallerIdentity>()
  private val knownContactCalls = mutableMapOf<Int, Boolean>()
  private val autoRecordedCalls = mutableSetOf<Int>()
  private val silencedCallIds = mutableSetOf<Int>()
  private val pendingRingingCallIds = mutableSetOf<Int>()
  private var primaryCall: Call? = null
  private var availableEndpoints: List<CallEndpoint> = emptyList()
  private var currentEndpoint: CallEndpoint? = null

  private val _isServiceBound = MutableStateFlow(false)
  val isServiceBound: StateFlow<Boolean> = _isServiceBound.asStateFlow()

  private val _callState = MutableStateFlow<ActiveCallUiState?>(null)
  val callState: StateFlow<ActiveCallUiState?> = _callState.asStateFlow()

  private val callCallback =
    object : Call.Callback() {
      override fun onStateChanged(call: Call, state: Int) {
        if (state != Call.STATE_RINGING && !hasAnyRingingCall()) {
          alertController?.stopAlert()
        }
        val appCtx = inCallService?.applicationContext
        if (state == Call.STATE_ACTIVE && appCtx != null) {
          triggerTransitionHaptic(appCtx, isConnect = true)
          maybeAutoStartRecording(call, appCtx)
        } else if (
          (state == Call.STATE_DISCONNECTING || state == Call.STATE_DISCONNECTED) &&
            appCtx != null &&
            !hasAnyOngoingActiveOrHoldingCall(excluding = call)
        ) {
          if (state == Call.STATE_DISCONNECTED) {
            triggerTransitionHaptic(appCtx, isConnect = false)
          }
          CallRecorderManager.stopRecordingAsync(appCtx)
        }
        if (call == primaryCall) {
          updateFromCall(call)
          inCallService?.onCallStateUpdated(call, state)
        }
      }

      override fun onDetailsChanged(call: Call, details: Call.Details) {
        if (call == primaryCall) {
          updateFromCall(call)
        }
      }
    }

  fun attachService(service: ADailerInCallService) {
    inCallService = service
    alertController =
      IncomingCallAlertController(service.applicationContext) {
        silenceIncomingCall(notifyTelecom = true)
      }
    _isServiceBound.value = true
  }

  fun detachService() {
    val appCtx = inCallService?.applicationContext
    alertController?.release()
    alertController = null
    inCallService = null
    _isServiceBound.value = false
    trackedCalls.forEach { runCatching { it.unregisterCallback(callCallback) } }
    trackedCalls.clear()
    callDirections.clear()
    callIdentities.clear()
    knownContactCalls.clear()
    autoRecordedCalls.clear()
    silencedCallIds.clear()
    pendingRingingCallIds.clear()
    primaryCall = null
    _callState.value = null
    if (appCtx != null) {
      CallRecorderManager.stopRecordingAsync(appCtx)
    }
  }

  fun getAlertController(): IncomingCallAlertController? = alertController

  fun registerPendingIncomingCall(call: Call) {
    if (getCompatCallState(call) == Call.STATE_RINGING) {
      pendingRingingCallIds.add(System.identityHashCode(call))
    }
  }

  fun clearPendingIncomingCall(call: Call) {
    pendingRingingCallIds.remove(System.identityHashCode(call))
  }

  fun isCallTrackedAndRinging(call: Call): Boolean =
    trackedCalls.contains(call) && getCompatCallState(call) == Call.STATE_RINGING

  fun hasRingingCall(): Boolean =
    hasAnyRingingCall() ||
      pendingRingingCallIds.isNotEmpty() ||
      _callState.value?.state == CallLifecycleState.RINGING

  /**
   * Immediately silences ringing, vibration, and flash alert ONLY for the current incoming call(s),
   * without changing the phone's ring volume or affecting future calls.
   */
  @SuppressLint("MissingPermission")
  fun silenceIncomingCall(notifyTelecom: Boolean = true): Boolean {
    val ringingCalls = trackedCalls.filter { getCompatCallState(it) == Call.STATE_RINGING }
    val hasPendingRinging = pendingRingingCallIds.isNotEmpty()
    val isUiRinging = _callState.value?.state == CallLifecycleState.RINGING
    val isActivelyAlerting = alertController?.isAlerting == true
    if (ringingCalls.isEmpty() && !hasPendingRinging && !isUiRinging && !isActivelyAlerting) {
      return false
    }

    val wasAlreadySilenced = _callState.value?.isRingerSilenced == true && !isActivelyAlerting

    ringingCalls.forEach { call ->
      val token = System.identityHashCode(call)
      silencedCallIds.add(token)
      alertController?.silenceCall(token.toString())
    }
    pendingRingingCallIds.forEach { token ->
      silencedCallIds.add(token)
      alertController?.silenceCall(token.toString())
    }
    // Always silence the active alert controller token too, in case Telecom state already shifted.
    alertController?.silenceCall(null)

    val appCtx = inCallService?.applicationContext
    if (notifyTelecom && appCtx != null && !wasAlreadySilenced) {
      // Also ask Android Telecom to silence any system-managed ringer for this call only.
      runCatching {
        val tm = appCtx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        tm?.silenceRinger()
      }
    }

    val updatedState = _callState.value?.copy(isRingerSilenced = true)
    if (updatedState != null && (!wasAlreadySilenced || _callState.value != updatedState)) {
      _callState.value = updatedState
      if (appCtx != null) {
        CallNotificationManager.showOrUpdateCallNotification(appCtx, updatedState)
      }
    }
    return true
  }

  fun startIncomingAlertIfStillRinging(
    call: Call,
    prefs: DialerPreferences,
    callerContext: CallerAlertContext,
  ) {
    if (!isCallTrackedAndRinging(call)) return
    val token = System.identityHashCode(call)
    if (token in silencedCallIds) return
    val hasOngoing =
      trackedCalls.any { other ->
        other != call && getCompatCallState(other) !in setOf(Call.STATE_RINGING, Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING)
      }
    alertController?.startIncomingAlert(
      callToken = token.toString(),
      prefs = prefs,
      callerContext = callerContext,
      hasOngoingNonRingingCall = hasOngoing,
    )
  }

  private fun hasAnyRingingCall(): Boolean =
    trackedCalls.any { getCompatCallState(it) == Call.STATE_RINGING }

  private fun hasAnyOngoingActiveOrHoldingCall(excluding: Call?): Boolean =
    trackedCalls.any { other ->
      other != excluding &&
        getCompatCallState(other) in setOf(Call.STATE_ACTIVE, Call.STATE_HOLDING)
    }

  fun hasOtherLiveCall(excluding: Call?): Boolean =
    trackedCalls.any { other ->
      other != excluding &&
        getCompatCallState(other) !in setOf(Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING)
    }

  suspend fun onCallAdded(call: Call, context: Context) {
    if (!trackedCalls.contains(call)) {
      trackedCalls.add(call)
      runCatching { call.registerCallback(callCallback) }
    }
    primaryCall = call

    val token = System.identityHashCode(call)
    pendingRingingCallIds.remove(token)
    val initialCompatState = getCompatCallState(call)
    val direction = if (initialCompatState == Call.STATE_RINGING) "INCOMING" else "OUTGOING"
    callDirections[token] = direction

    val rawNumber = call.details?.handle?.schemeSpecificPart.orEmpty()
    val isPrivate =
      withContext(Dispatchers.IO) {
        val hash = SecurityCrypto.blindPhoneHash(rawNumber)
        if (hash.isBlank()) false
        else runCatching {
          ADailerDatabase.getInstance(context).dialerDao().isPrivatePhoneHash(hash)
        }.getOrDefault(false)
      }
    val contactMatch =
      if (isPrivate) null to null
      else withContext(Dispatchers.IO) { lookupCallerInfo(context, rawNumber) }
    val isKnownContact = contactMatch.first != null
    knownContactCalls[token] = isKnownContact
    val displayName =
      if (isPrivate) "Private Contact"
      else {
        contactMatch.first
          ?: call.details?.callerDisplayName?.takeIf { it.isNotBlank() }
          ?: if (rawNumber.isBlank()) "Private Number" else rawNumber
      }

    val mappedState = mapTelecomState(initialCompatState)
    val connectedAt =
      if (mappedState == CallLifecycleState.ACTIVE) SystemClock.elapsedRealtime() else null

    val callerNumber = if (isPrivate) "" else rawNumber
    val callerPhotoUri = if (isPrivate) null else contactMatch.second
    callIdentities[token] =
      CallCallerIdentity(
        displayName = displayName,
        number = callerNumber,
        photoUri = callerPhotoUri,
        isPrivate = isPrivate,
      )

    val capabilities = call.details?.callCapabilities ?: 0
    val canHold = (capabilities and Call.Details.CAPABILITY_HOLD) != 0

    val existing = _callState.value
    _callState.value =
      ActiveCallUiState(
        callerName = displayName,
        callerNumber = callerNumber,
        callerPhotoUri = callerPhotoUri,
        state = mappedState,
        connectedAtElapsedRealtime = connectedAt,
        isMuted = existing?.isMuted ?: false,
        audioRoute = existing?.audioRoute ?: CallAudioState.ROUTE_EARPIECE,
        supportedAudioRoutes =
          existing?.supportedAudioRoutes
            ?: (CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER),
        canHold = canHold,
        isBluetoothAvailable = existing?.isBluetoothAvailable ?: false,
        isBluetoothActive = existing?.isBluetoothActive ?: false,
        activeCallCount = trackedCalls.size,
        isPrivateCaller = isPrivate,
        isKnownContact = isKnownContact,
        callDirection = direction,
        isRingerSilenced = token in silencedCallIds,
      )

    if (mappedState == CallLifecycleState.ACTIVE) {
      maybeAutoStartRecording(call, context.applicationContext ?: context)
    }
  }

  fun onCallRemoved(call: Call) {
    val appCtx = inCallService?.applicationContext
    val token = System.identityHashCode(call)
    callDirections.remove(token)
    callIdentities.remove(token)
    knownContactCalls.remove(token)
    autoRecordedCalls.remove(token)
    silencedCallIds.remove(token)
    pendingRingingCallIds.remove(token)
    runCatching { call.unregisterCallback(callCallback) }
    trackedCalls.remove(call)
    alertController?.stopAlert(token.toString())
    if (!hasAnyRingingCall()) {
      alertController?.stopAlert()
    }
    if (!hasAnyOngoingActiveOrHoldingCall(excluding = null) && appCtx != null) {
      CallRecorderManager.stopRecordingAsync(appCtx)
    }
    if (primaryCall == call) {
      val fallback =
        trackedCalls.lastOrNull {
          getCompatCallState(it) !in setOf(Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING)
        } ?: trackedCalls.lastOrNull()
      primaryCall = fallback
      if (fallback == null) {
        _callState.value = null
      } else {
        updateFromCall(fallback)
      }
    } else {
      _callState.value = _callState.value?.copy(activeCallCount = trackedCalls.size)
    }
  }

  @Suppress("DEPRECATION")
  fun onAudioStateChanged(audioState: CallAudioState) {
    val current = _callState.value ?: return
    val btSupported = (audioState.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH) != 0
    val btActive = audioState.route == CallAudioState.ROUTE_BLUETOOTH
    _callState.value =
      current.copy(
        isMuted = audioState.isMuted,
        audioRoute = audioState.route,
        supportedAudioRoutes = audioState.supportedRouteMask,
        isBluetoothAvailable = btSupported,
        isBluetoothActive = btActive,
      )
  }

  @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
  fun onCallEndpointChanged(endpoint: CallEndpoint) {
    currentEndpoint = endpoint
    val current = _callState.value ?: return
    val mappedRoute = mapEndpointTypeToRoute(endpoint.endpointType)
    _callState.value =
      current.copy(
        audioRoute = mappedRoute,
        isBluetoothActive = endpoint.endpointType == CallEndpoint.TYPE_BLUETOOTH,
      )
  }

  @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
  fun onAvailableCallEndpointsChanged(endpoints: List<CallEndpoint>) {
    availableEndpoints = endpoints
    val current = _callState.value ?: return
    val btAvailable = endpoints.any { it.endpointType == CallEndpoint.TYPE_BLUETOOTH }
    var mask = 0
    endpoints.forEach { mask = mask or mapEndpointTypeToRoute(it.endpointType) }
    _callState.value =
      current.copy(
        supportedAudioRoutes = mask,
        isBluetoothAvailable = btAvailable,
      )
  }

  fun onMuteStateChanged(isMuted: Boolean) {
    val current = _callState.value ?: return
    _callState.value = current.copy(isMuted = isMuted)
  }

  fun answerCall() {
    alertController?.stopAlert()
    runCatching { primaryCall?.answer(VideoProfile.STATE_AUDIO_ONLY) }
  }

  fun rejectCall() {
    alertController?.stopAlert()
    val call = primaryCall ?: return
    runCatching {
      if (getCompatCallState(call) == Call.STATE_RINGING) {
        call.reject(false, null)
      } else {
        call.disconnect()
      }
    }
  }

  fun disconnectCall() {
    alertController?.stopAlert()
    runCatching { primaryCall?.disconnect() }
  }

  fun toggleMute() {
    val current = _callState.value ?: return
    val nextMuted = !current.isMuted
    runCatching { inCallService?.setMuted(nextMuted) }
    _callState.value = current.copy(isMuted = nextMuted)
  }

  fun toggleSpeaker() {
    val current = _callState.value ?: return
    val wantSpeaker = current.audioRoute != CallAudioState.ROUTE_SPEAKER
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && availableEndpoints.isNotEmpty()) {
      val targetType =
        if (wantSpeaker) CallEndpoint.TYPE_SPEAKER else CallEndpoint.TYPE_EARPIECE
      val targetEndpoint =
        availableEndpoints.firstOrNull { it.endpointType == targetType }
          ?: availableEndpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_WIRED_HEADSET }
      if (targetEndpoint != null) {
        requestEndpoint(targetEndpoint)
        return
      }
    }
    val targetRoute =
      if (wantSpeaker) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE
    @Suppress("DEPRECATION") runCatching { inCallService?.setAudioRoute(targetRoute) }
    _callState.value =
      current.copy(audioRoute = targetRoute, isBluetoothActive = false)
  }

  fun toggleBluetooth() {
    val current = _callState.value ?: return
    if (!current.isBluetoothAvailable) return
    val wantBt = !current.isBluetoothActive
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && availableEndpoints.isNotEmpty()) {
      val targetType =
        if (wantBt) CallEndpoint.TYPE_BLUETOOTH else CallEndpoint.TYPE_EARPIECE
      val targetEndpoint = availableEndpoints.firstOrNull { it.endpointType == targetType }
      if (targetEndpoint != null) {
        requestEndpoint(targetEndpoint)
        return
      }
    }
    val targetRoute =
      if (wantBt) CallAudioState.ROUTE_BLUETOOTH else CallAudioState.ROUTE_EARPIECE
    @Suppress("DEPRECATION") runCatching { inCallService?.setAudioRoute(targetRoute) }
    _callState.value = current.copy(audioRoute = targetRoute, isBluetoothActive = wantBt)
  }

  @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
  private fun requestEndpoint(endpoint: CallEndpoint) {
    val service = inCallService ?: return
    runCatching {
      service.requestCallEndpointChange(
        endpoint,
        service.mainExecutor,
        object : OutcomeReceiver<Void, android.telecom.CallEndpointException> {
          override fun onResult(result: Void?) {
            onCallEndpointChanged(endpoint)
          }
        },
      )
    }
  }

  fun toggleHold() {
    val call = primaryCall ?: return
    val currentState = getCompatCallState(call)
    runCatching {
      if (currentState == Call.STATE_HOLDING) {
        call.unhold()
      } else if (currentState == Call.STATE_ACTIVE) {
        call.hold()
      }
    }
  }

  fun playDtmf(digit: Char) {
    runCatching { primaryCall?.playDtmfTone(digit) }
  }

  fun stopDtmf() {
    runCatching { primaryCall?.stopDtmfTone() }
  }

  fun toggleRecording(context: Context): Boolean {
    val appCtx = context.applicationContext ?: context
    val recState = CallRecorderManager.recordingState.value
    if (recState.isRecording || recState.isPreparing) {
      CallRecorderManager.stopRecordingAsync(appCtx)
      _callState.value?.let { CallNotificationManager.showOrUpdateCallNotification(appCtx, it) }
      return false
    }
    val current = _callState.value ?: return false
    CallRecorderManager.startRecordingAsync(
      context = appCtx,
      callerName = current.callerName,
      callerNumber = current.callerNumber,
      callDirection = current.callDirection,
    ) { started ->
      if (started) {
        _callState.value?.let { CallNotificationManager.showOrUpdateCallNotification(appCtx, it) }
      }
    }
    return true
  }

  fun toggleRecordingPause() {
    CallRecorderManager.togglePauseResume()
  }

  private fun maybeAutoStartRecording(call: Call, context: Context) {
    val token = System.identityHashCode(call)
    if (!autoRecordedCalls.add(token)) return
    val appCtx = context.applicationContext ?: context
    callManagerScope.launch {
      val prefs =
        runCatching { DialerPreferencesRepository(appCtx).preferencesFlow.first() }
          .getOrDefault(DialerPreferences())
      val isKnown = knownContactCalls[token] == true
      val isPrivate = _callState.value?.isPrivateCaller == true
      val compatState = getCompatCallState(call)
      if (compatState != Call.STATE_ACTIVE && compatState != Call.STATE_HOLDING) return@launch
      val recState = CallRecorderManager.recordingState.value
      if (
        CallRecorderManager.shouldAutoRecord(prefs, isKnownContact = isKnown, isPrivateCaller = isPrivate) &&
          CallRecorderManager.hasRecordAudioPermission(appCtx) &&
          !recState.isRecording &&
          !recState.isPreparing
      ) {
        val uiState = _callState.value
        CallRecorderManager.startRecordingAsync(
          context = appCtx,
          callerName = uiState?.callerName.orEmpty(),
          callerNumber = uiState?.callerNumber.orEmpty(),
          callDirection = callDirections[token] ?: uiState?.callDirection ?: "INCOMING",
        ) { started ->
          if (started) {
            _callState.value?.let { CallNotificationManager.showOrUpdateCallNotification(appCtx, it) }
          }
        }
      }
    }
  }

  private fun triggerTransitionHaptic(context: Context, isConnect: Boolean) {
    val appCtx = context.applicationContext ?: context
    callManagerScope.launch {
      val prefs =
        runCatching { DialerPreferencesRepository(appCtx).preferencesFlow.first() }
          .getOrDefault(DialerPreferences())
      val shouldPulse =
        if (isConnect) prefs.vibrateOnCallConnect else prefs.vibrateOnCallDisconnect
      if (shouldPulse) {
        alertController?.pulseHaptic(if (isConnect) 50L else 85L)
      }
    }
  }

  private fun updateFromCall(call: Call) {
    val current = _callState.value ?: return
    val token = System.identityHashCode(call)
    val mapped = mapTelecomState(getCompatCallState(call))
    val connectedAt =
      current.connectedAtElapsedRealtime
        ?: if (mapped == CallLifecycleState.ACTIVE) SystemClock.elapsedRealtime() else null
    val capabilities = call.details?.callCapabilities ?: 0
    val canHold = (capabilities and Call.Details.CAPABILITY_HOLD) != 0

    val identity = callIdentities[token]
    _callState.value =
      current.copy(
        callerName = identity?.displayName ?: current.callerName,
        callerNumber = identity?.number ?: current.callerNumber,
        callerPhotoUri = if (identity != null) identity.photoUri else current.callerPhotoUri,
        isPrivateCaller = identity?.isPrivate ?: current.isPrivateCaller,
        state = mapped,
        connectedAtElapsedRealtime = connectedAt,
        canHold = canHold,
        activeCallCount = trackedCalls.size,
        isKnownContact = knownContactCalls[token] ?: current.isKnownContact,
        callDirection = callDirections[token] ?: current.callDirection,
        isRingerSilenced = token in silencedCallIds,
      )
  }

  @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
  private fun mapEndpointTypeToRoute(type: Int): Int =
    when (type) {
      CallEndpoint.TYPE_SPEAKER -> CallAudioState.ROUTE_SPEAKER
      CallEndpoint.TYPE_BLUETOOTH -> CallAudioState.ROUTE_BLUETOOTH
      CallEndpoint.TYPE_WIRED_HEADSET -> CallAudioState.ROUTE_WIRED_HEADSET
      else -> CallAudioState.ROUTE_EARPIECE
    }

  @Suppress("DEPRECATION")
  private fun getCompatCallState(call: Call): Int {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      call.details.state
    } else {
      call.state
    }
  }

  private fun mapTelecomState(state: Int): CallLifecycleState =
    when (state) {
      Call.STATE_RINGING -> CallLifecycleState.RINGING
      Call.STATE_DIALING -> CallLifecycleState.DIALING
      Call.STATE_CONNECTING -> CallLifecycleState.CONNECTING
      Call.STATE_ACTIVE -> CallLifecycleState.ACTIVE
      Call.STATE_HOLDING -> CallLifecycleState.HOLDING
      Call.STATE_DISCONNECTING -> CallLifecycleState.DISCONNECTING
      Call.STATE_DISCONNECTED -> CallLifecycleState.DISCONNECTED
      else -> CallLifecycleState.CONNECTING
    }

  private fun lookupCallerInfo(context: Context, number: String): Pair<String?, String?> {
    if (number.isBlank()) return null to null
    if (
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
        PackageManager.PERMISSION_GRANTED
    ) {
      return null to null
    }
    return try {
      val uri =
        Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
      context.contentResolver
        .query(
          uri,
          arrayOf(
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI,
          ),
          null,
          null,
          null,
        )
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            cursor.getString(0) to cursor.getString(1)
          } else {
            null to null
          }
        } ?: (null to null)
    } catch (_: Throwable) {
      null to null
    }
  }
}
