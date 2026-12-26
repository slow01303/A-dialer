package com.example.telecom

import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import com.example.data.local.ADailerDatabase
import com.example.data.local.DialerPreferencesRepository
import com.example.util.PhoneNumberUtilsEx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ADailerCallScreeningService : CallScreeningService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onScreenCall(callDetails: Call.Details) {
    val rawNumber = callDetails.handle?.schemeSpecificPart.orEmpty()
    val normalized = PhoneNumberUtilsEx.normalize(rawNumber)
    val presentation = callDetails.handlePresentation
    val isPrivateOrHidden =
      rawNumber.isBlank() ||
        presentation == TelecomManager.PRESENTATION_RESTRICTED ||
        presentation == TelecomManager.PRESENTATION_UNKNOWN ||
        presentation == TelecomManager.PRESENTATION_PAYPHONE

    serviceScope.launch {
      val blockPrivate =
        if (isPrivateOrHidden) {
          runCatching {
            DialerPreferencesRepository(applicationContext).preferencesFlow.first().blockPrivateNumbers
          }.getOrDefault(false)
        } else {
          false
        }

      val blocked =
        blockPrivate ||
          if (normalized.isNotEmpty()) {
            try {
              ADailerDatabase.getInstance(applicationContext).dialerDao().isBlocked(normalized)
            } catch (_: Throwable) {
              false
            }
          } else {
            false
          }

      val response =
        if (blocked) {
          CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSkipCallLog(false)
            .setSkipNotification(true)
            .build()
        } else {
          CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSilenceCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
        }
      runCatching { respondToCall(callDetails, response) }
    }
  }

  override fun onDestroy() {
    serviceScope.cancel()
    super.onDestroy()
  }
}
