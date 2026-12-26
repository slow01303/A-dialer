package com.example.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.data.local.AppLockConfigEntity
import com.example.data.local.DialerDao
import com.example.domain.model.AppLockSection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

enum class BiometricCapability {
  AVAILABLE_STRONG_OR_WEAK,
  DEVICE_CREDENTIAL_ONLY,
  NONE_ENROLLED,
  HARDWARE_UNAVAILABLE,
}

class AppLockManager(private val dao: DialerDao) {

  val configFlow: Flow<AppLockConfigEntity> =
    dao.observeAppLockConfig().map { it ?: AppLockConfigEntity() }

  private val _isSessionUnlocked = MutableStateFlow(false)
  val isSessionUnlocked: StateFlow<Boolean> = _isSessionUnlocked.asStateFlow()

  @Volatile private var lastBackgroundedAtMillis: Long = 0L

  suspend fun setPinAndEnable(
    newPin: String,
    currentPin: String? = null,
  ): Result<Unit> {
    val cleanNew = newPin.trim()
    if (cleanNew.length !in 4..8 || cleanNew.any { !it.isDigit() }) {
      return Result.failure(IllegalArgumentException("PIN must be 4 to 8 digits."))
    }
    val existing = dao.getAppLockConfig()
    if (existing != null && existing.isEnabled && existing.pinHashBase64.isNotBlank()) {
      val currentOk =
        !currentPin.isNullOrBlank() &&
          SecurityCrypto.verifyPin(currentPin, existing.pinSaltBase64, existing.pinHashBase64)
      if (!currentOk) {
        return Result.failure(IllegalArgumentException("Current PIN is incorrect."))
      }
    }
    val hashed = SecurityCrypto.hashPin(cleanNew)
    val base = existing ?: AppLockConfigEntity()
    dao.upsertAppLockConfig(
      base.copy(
        isEnabled = true,
        pinSaltBase64 = hashed.saltBase64,
        pinHashBase64 = hashed.hashBase64,
        updatedAtMillis = System.currentTimeMillis(),
      )
    )
    _isSessionUnlocked.value = true
    return Result.success(Unit)
  }

  suspend fun disableWithPin(pin: String): Result<Unit> {
    val existing = dao.getAppLockConfig() ?: return Result.success(Unit)
    if (existing.isEnabled && existing.pinHashBase64.isNotBlank()) {
      if (!SecurityCrypto.verifyPin(pin, existing.pinSaltBase64, existing.pinHashBase64)) {
        return Result.failure(IllegalArgumentException("Incorrect PIN."))
      }
    }
    dao.upsertAppLockConfig(
      existing.copy(
        isEnabled = false,
        pinSaltBase64 = "",
        pinHashBase64 = "",
        lockEntireApp = false,
        updatedAtMillis = System.currentTimeMillis(),
      )
    )
    _isSessionUnlocked.value = true
    return Result.success(Unit)
  }

  suspend fun updateProtectionSettings(
    biometricEnabled: Boolean? = null,
    autoLockTimeoutSeconds: Int? = null,
    lockEntireApp: Boolean? = null,
    lockPrivateContacts: Boolean? = null,
    lockBackupRestore: Boolean? = null,
    lockCallHistory: Boolean? = null,
    lockSettings: Boolean? = null,
  ) {
    val current = dao.getAppLockConfig() ?: AppLockConfigEntity()
    dao.upsertAppLockConfig(
      current.copy(
        biometricEnabled = biometricEnabled ?: current.biometricEnabled,
        autoLockTimeoutSeconds = autoLockTimeoutSeconds ?: current.autoLockTimeoutSeconds,
        lockEntireApp = lockEntireApp ?: current.lockEntireApp,
        lockPrivateContacts = lockPrivateContacts ?: current.lockPrivateContacts,
        lockBackupRestore = lockBackupRestore ?: current.lockBackupRestore,
        lockCallHistory = lockCallHistory ?: current.lockCallHistory,
        lockSettings = lockSettings ?: current.lockSettings,
        updatedAtMillis = System.currentTimeMillis(),
      )
    )
  }

  suspend fun verifyAndUnlockWithPin(pin: String): Boolean {
    val config = dao.getAppLockConfig() ?: return true
    if (!config.isEnabled || config.pinHashBase64.isBlank()) {
      _isSessionUnlocked.value = true
      return true
    }
    val ok = SecurityCrypto.verifyPin(pin, config.pinSaltBase64, config.pinHashBase64)
    if (ok) {
      _isSessionUnlocked.value = true
    }
    return ok
  }

  fun unlockFromBiometric() {
    _isSessionUnlocked.value = true
  }

  fun lockNow() {
    _isSessionUnlocked.value = false
  }

  fun onAppBackgrounded() {
    lastBackgroundedAtMillis = System.currentTimeMillis()
  }

  suspend fun checkRelockOnForeground() {
    val config = dao.getAppLockConfig() ?: return
    if (!config.isEnabled) return
    val bgAt = lastBackgroundedAtMillis
    if (bgAt <= 0L) return
    val elapsedMs = System.currentTimeMillis() - bgAt
    val timeoutMs = config.autoLockTimeoutSeconds.coerceAtLeast(0) * 1000L
    if (elapsedMs >= timeoutMs) {
      _isSessionUnlocked.value = false
    }
  }

  companion object {
    fun requiresUnlockForSection(
      section: AppLockSection?,
      config: AppLockConfigEntity,
      isSessionUnlocked: Boolean,
    ): Boolean {
      if (!config.isEnabled || isSessionUnlocked) return false
      if (config.lockEntireApp) return true
      return when (section) {
        AppLockSection.ENTIRE_APP -> config.lockEntireApp
        AppLockSection.PRIVATE_CONTACTS -> config.lockPrivateContacts
        AppLockSection.BACKUP_RESTORE -> config.lockBackupRestore
        AppLockSection.CALL_HISTORY -> config.lockCallHistory
        AppLockSection.SETTINGS -> config.lockSettings
        null -> false
      }
    }

    fun checkBiometricCapability(context: Context): BiometricCapability {
      val manager = BiometricManager.from(context)
      val bioAuth =
        manager.canAuthenticate(
          BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
      if (bioAuth == BiometricManager.BIOMETRIC_SUCCESS) {
        return BiometricCapability.AVAILABLE_STRONG_OR_WEAK
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val credAuth =
          manager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        if (credAuth == BiometricManager.BIOMETRIC_SUCCESS) {
          return BiometricCapability.DEVICE_CREDENTIAL_ONLY
        }
      }
      return when (bioAuth) {
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricCapability.NONE_ENROLLED
        else -> BiometricCapability.HARDWARE_UNAVAILABLE
      }
    }

    fun showBiometricPrompt(
      activity: FragmentActivity,
      title: String = "Unlock A-Dailer",
      subtitle: String = "Authenticate with biometrics or your device screen lock",
      allowDeviceCredential: Boolean = true,
      onSuccess: () -> Unit,
      onError: (String) -> Unit,
    ) {
      val executor = ContextCompat.getMainExecutor(activity)
      val callback =
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            super.onAuthenticationSucceeded(result)
            onSuccess()
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            super.onAuthenticationError(errorCode, errString)
            if (
              errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                errorCode != BiometricPrompt.ERROR_CANCELED
            ) {
              onError(errString.toString())
            }
          }
        }

      val prompt = BiometricPrompt(activity, executor, callback)
      val builder =
        BiometricPrompt.PromptInfo.Builder()
          .setTitle(title)
          .setSubtitle(subtitle)

      // Official Android constraint: DEVICE_CREDENTIAL must NOT be combined with setNegativeButtonText.
      if (allowDeviceCredential && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        builder.setAllowedAuthenticators(
          BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
      } else {
        builder.setAllowedAuthenticators(
          BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        )
        builder.setNegativeButtonText("Use PIN")
      }

      runCatching { prompt.authenticate(builder.build()) }
        .onFailure { onError(it.message ?: "Biometric prompt unavailable.") }
    }
  }
}
