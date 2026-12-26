package com.example.data.ringtone

import android.content.Context
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import com.example.data.local.ContactRingtoneEntity
import com.example.data.local.DialerDao
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.ContactItem
import kotlinx.coroutines.flow.Flow

class RingtoneRepository(
  private val context: Context,
  private val dao: DialerDao,
  private val systemRepo: DialerSystemRepository,
) {
  private var previewRingtone: Ringtone? = null

  val configuredRingtones: Flow<List<ContactRingtoneEntity>> = dao.observeContactRingtones()

  fun createRingtonePickerIntent(existingUri: String?, contactName: String): Intent {
    return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
      putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
      putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Ringtone for $contactName")
      putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
      putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
      val current =
        existingUri?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
          ?: runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) }.getOrNull()
      if (current != null) {
        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
      }
    }
  }

  fun resolveRingtoneTitle(uriString: String?): String {
    if (uriString.isNullOrBlank()) return "Default Ringtone"
    return try {
      val uri = Uri.parse(uriString)
      val ringtone = RingtoneManager.getRingtone(context, uri)
      ringtone?.getTitle(context)?.takeIf { it.isNotBlank() } ?: "Custom Ringtone"
    } catch (_: Throwable) {
      "Custom Ringtone"
    }
  }

  fun playPreview(uriString: String?): Boolean {
    stopPreview()
    return try {
      val uri =
        uriString?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
          ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
          ?: return false
      val ringtone = RingtoneManager.getRingtone(context, uri) ?: return false
      previewRingtone = ringtone
      ringtone.play()
      true
    } catch (_: Throwable) {
      false
    }
  }

  fun stopPreview() {
    try {
      if (previewRingtone?.isPlaying == true) {
        previewRingtone?.stop()
      }
    } catch (_: Throwable) {}
    previewRingtone = null
  }

  suspend fun assignCustomRingtone(contact: ContactItem, uriString: String?): Result<String> {
    if (uriString.isNullOrBlank()) {
      return restoreDefaultRingtone(contact)
    }
    if (!systemRepo.getPermissionStatus().writeContacts) {
      return Result.failure(
        IllegalStateException("Grant Write Contacts permission to assign a per-contact ringtone.")
      )
    }
    val ok = systemRepo.setContactCustomRingtone(contact, uriString)
    if (!ok) {
      return Result.failure(
        IllegalStateException(
          "Your device's Contacts Provider did not persist this ringtone. System directory/read-only contacts cannot store custom ringtones."
        )
      )
    }
    val title = resolveRingtoneTitle(uriString)
    dao.upsertContactRingtone(
      ContactRingtoneEntity(
        contactId = contact.id,
        lookupKey = contact.lookupKey,
        displayName = contact.displayName,
        ringtoneUri = uriString,
        ringtoneTitle = title,
      )
    )
    return Result.success("Set ringtone \"$title\" for ${contact.displayName}.")
  }

  suspend fun restoreDefaultRingtone(contact: ContactItem): Result<String> {
    if (!systemRepo.getPermissionStatus().writeContacts) {
      return Result.failure(
        IllegalStateException("Grant Write Contacts permission to restore the default ringtone.")
      )
    }
    val ok = systemRepo.setContactCustomRingtone(contact, null)
    if (!ok) {
      return Result.failure(
        IllegalStateException("Unable to clear custom ringtone on Contacts Provider.")
      )
    }
    dao.deleteContactRingtone(contact.id)
    return Result.success("Restored default ringtone for ${contact.displayName}.")
  }
}
