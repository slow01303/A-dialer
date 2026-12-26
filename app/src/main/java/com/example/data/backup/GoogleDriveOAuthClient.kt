package com.example.data.backup

import android.accounts.Account
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed class DriveAuthOutcome {
  data class Authorized(val accessToken: String) : DriveAuthOutcome()

  data class NeedsConsent(val intentSender: IntentSender) : DriveAuthOutcome()

  data class Error(
    val message: String,
    val isTransient: Boolean = false,
  ) : DriveAuthOutcome()
}

class GoogleDriveOAuthClient(private val context: Context) {

  companion object {
    const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
    const val SCOPE_USER_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
    private const val GOOGLE_ACCOUNT_TYPE = "com.google"

    val REQUIRED_SCOPES: List<Scope> =
      listOf(Scope(SCOPE_DRIVE_FILE), Scope(SCOPE_USER_EMAIL))
  }

  suspend fun requestAuthorization(accountEmail: String? = null): DriveAuthOutcome {
    return try {
      val builder = AuthorizationRequest.builder().setRequestedScopes(REQUIRED_SCOPES)
      val trimmedEmail = accountEmail?.trim().orEmpty()
      if (trimmedEmail.isNotEmpty()) {
        builder.setAccount(Account(trimmedEmail, GOOGLE_ACCOUNT_TYPE))
      }
      val authResult =
        awaitTask(Identity.getAuthorizationClient(context).authorize(builder.build()))
      mapAuthorizationResult(authResult)
    } catch (apiEx: ApiException) {
      val transient =
        apiEx.statusCode == CommonStatusCodes.NETWORK_ERROR ||
          apiEx.statusCode == CommonStatusCodes.TIMEOUT ||
          apiEx.statusCode == CommonStatusCodes.INTERRUPTED
      DriveAuthOutcome.Error(
        message = friendlyApiError(apiEx),
        isTransient = transient,
      )
    } catch (t: Throwable) {
      DriveAuthOutcome.Error(
        message = t.message ?: "Unable to connect to Google authorization services.",
        isTransient = false,
      )
    }
  }

  fun extractResultFromActivityIntent(data: Intent?): DriveAuthOutcome {
    if (data == null) {
      return DriveAuthOutcome.Error("Google Drive authorization was canceled.")
    }
    return try {
      val authResult =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
      mapAuthorizationResult(authResult)
    } catch (apiEx: ApiException) {
      DriveAuthOutcome.Error(friendlyApiError(apiEx))
    } catch (t: Throwable) {
      DriveAuthOutcome.Error(t.message ?: "Google Drive authorization failed.")
    }
  }

  private fun mapAuthorizationResult(authResult: AuthorizationResult): DriveAuthOutcome {
    if (authResult.hasResolution()) {
      val pendingIntent = authResult.pendingIntent
      if (pendingIntent != null) {
        return DriveAuthOutcome.NeedsConsent(pendingIntent.intentSender)
      }
      return DriveAuthOutcome.Error("Google Drive consent prompt is unavailable.")
    }
    val token = authResult.accessToken?.trim().orEmpty()
    if (token.isNotEmpty()) {
      return DriveAuthOutcome.Authorized(token)
    }
    return DriveAuthOutcome.Error("Google Drive did not return an access token.")
  }

  private fun friendlyApiError(apiEx: ApiException): String =
    when (apiEx.statusCode) {
      CommonStatusCodes.CANCELED -> "Google Drive sign-in was canceled."
      CommonStatusCodes.NETWORK_ERROR -> "Network unavailable while contacting Google."
      CommonStatusCodes.SIGN_IN_REQUIRED -> "Please sign in with a Google account to enable Drive backup."
      CommonStatusCodes.DEVELOPER_ERROR ->
        "Google Drive OAuth configuration mismatch for this signing certificate."
      else -> apiEx.localizedMessage ?: "Google authorization error (${apiEx.statusCode})."
    }

  private suspend fun <T> awaitTask(task: Task<T>): T =
    suspendCancellableCoroutine { cont ->
      task.addOnCompleteListener { completed ->
        if (!cont.isActive) return@addOnCompleteListener
        val ex = completed.exception
        if (completed.isSuccessful && ex == null) {
          cont.resume(completed.result)
        } else {
          cont.resumeWithException(ex ?: IllegalStateException("Task canceled or failed"))
        }
      }
    }
}
