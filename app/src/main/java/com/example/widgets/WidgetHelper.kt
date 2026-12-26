package com.example.widgets

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.CallLog
import com.example.MainActivity
import com.example.data.local.ADailerDatabase
import com.example.data.local.DialerPreferencesRepository
import com.example.data.system.CallPlacementResult
import com.example.data.system.DialerSystemRepository
import com.example.domain.model.CallType
import com.example.security.SecurityCrypto
import com.example.util.PhoneNumberUtilsEx
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

object WidgetKeys {
  val PARAM_PHONE_NUMBER = ActionParameters.Key<String>("phone_number")
  val PARAM_DISPLAY_NAME = ActionParameters.Key<String>("display_name")
  val PARAM_ACTION_ROUTE = ActionParameters.Key<String>("action_route")
}

data class WidgetFavoriteRow(
  val displayName: String,
  val phoneNumber: String,
  val formattedNumber: String,
  val avatarBitmap: Bitmap?,
)

data class WidgetSpeedDialCell(
  val slot: Int,
  val displayName: String,
  val phoneNumber: String,
  val avatarBitmap: Bitmap?,
)

data class WidgetRecentRow(
  val displayName: String,
  val phoneNumber: String,
  val typeLabel: String,
  val timeLabel: String,
  val isMissed: Boolean,
)

data class WidgetQuickDialData(
  val latestContactName: String?,
  val latestContactNumber: String?,
)

object WidgetUpdater {
  suspend fun refreshAllWidgets(context: Context) {
    runCatching { FavoritesWidget().updateAll(context) }
    runCatching { SpeedDialWidget().updateAll(context) }
    runCatching { QuickDialWidget().updateAll(context) }
    runCatching { RecentCallsWidget().updateAll(context) }
  }
}

object WidgetDataLoader {
  fun decodeThumbnailBitmap(context: Context, uriString: String?, maxSizePx: Int = 84): Bitmap? {
    if (uriString.isNullOrBlank()) return null
    return try {
      val uri = Uri.parse(uriString)
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
      }
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
      var sampleSize = 1
      while (bounds.outWidth / sampleSize > maxSizePx || bounds.outHeight / sampleSize > maxSizePx) {
        sampleSize *= 2
      }
      val decodeOpts =
        BitmapFactory.Options().apply {
          inSampleSize = sampleSize
          inPreferredConfig = Bitmap.Config.RGB_565
        }
      context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, decodeOpts)
      }
    } catch (_: Throwable) {
      null
    }
  }

  suspend fun loadFavoritesForWidget(context: Context): Pair<Boolean, List<WidgetFavoriteRow>> =
    withContext(Dispatchers.IO) {
      val systemRepo = DialerSystemRepository(context)
      val hasCallPerm = systemRepo.getPermissionStatus().callPhone
      val dao = ADailerDatabase.getInstance(context).dialerDao()
      val privates = dao.getPrivateContactsList()
      val privateIds = privates.map { it.contactId }.toSet()
      val privateHashes = privates.map { it.blindNormalizedHash }.toSet()

      val favs =
        dao
          .getFavoritesList()
          .filterNot { fav ->
            fav.contactId in privateIds ||
              SecurityCrypto.blindPhoneHash(fav.normalizedNumber) in privateHashes
          }
          .take(8)
          .map { fav ->
            WidgetFavoriteRow(
              displayName = fav.displayName,
              phoneNumber = fav.phoneNumber,
              formattedNumber = PhoneNumberUtilsEx.formatDisplayNumber(fav.phoneNumber),
              avatarBitmap = decodeThumbnailBitmap(context, fav.photoUri),
            )
          }
      hasCallPerm to favs
    }

  suspend fun loadSpeedDialsForWidget(context: Context): List<WidgetSpeedDialCell> =
    withContext(Dispatchers.IO) {
      val dao = ADailerDatabase.getInstance(context).dialerDao()
      val privates = dao.getPrivateContactsList()
      val privateIds = privates.map { it.contactId }.toSet()
      val privateHashes = privates.map { it.blindNormalizedHash }.toSet()

      val existing =
        dao
          .getSpeedDialsList()
          .filterNot { sd ->
            (sd.contactId != null && sd.contactId in privateIds) ||
              SecurityCrypto.blindPhoneHash(sd.phoneNumber) in privateHashes
          }
          .associateBy { it.slot }

      (1..9).map { slot ->
        val item = existing[slot]
        WidgetSpeedDialCell(
          slot = slot,
          displayName = item?.displayName ?: if (slot == 1) "Voicemail" else "Empty",
          phoneNumber = item?.phoneNumber ?: if (slot == 1) "voicemail:" else "",
          avatarBitmap = decodeThumbnailBitmap(context, item?.photoUri, 72),
        )
      }
    }

  suspend fun loadRecentCallsForWidget(context: Context): Triple<Boolean, Boolean, List<WidgetRecentRow>> =
    withContext(Dispatchers.IO) {
      val systemRepo = DialerSystemRepository(context)
      val perms = systemRepo.getPermissionStatus()
      if (!perms.readCallLog) {
        return@withContext Triple(false, perms.callPhone, emptyList())
      }
      val dao = ADailerDatabase.getInstance(context).dialerDao()
      val privateHashes = dao.getPrivateContactsList().map { it.blindNormalizedHash }.toSet()

      val logs =
        systemRepo
          .loadCallLog(emptyMap())
          .filterNot { entry ->
            SecurityCrypto.blindPhoneHash(entry.normalizedNumber.ifBlank { entry.number }) in
              privateHashes
          }
          .take(6)
          .map { entry ->
            val label =
              when (entry.type) {
                CallType.MISSED -> "Missed"
                CallType.REJECTED -> "Declined"
                CallType.INCOMING -> "Incoming"
                CallType.OUTGOING -> "Outgoing"
                else -> "Call"
              }
            WidgetRecentRow(
              displayName = entry.cachedName ?: entry.formattedNumber,
              phoneNumber = entry.number,
              typeLabel = label,
              timeLabel = PhoneNumberUtilsEx.formatRelativeTimestamp(entry.timestampMillis),
              isMissed = entry.type == CallType.MISSED || entry.type == CallType.REJECTED,
            )
          }

      Triple(true, perms.callPhone, logs)
    }

  suspend fun loadQuickDialData(context: Context): WidgetQuickDialData =
    withContext(Dispatchers.IO) {
      val dao = ADailerDatabase.getInstance(context).dialerDao()
      val privateHashes = dao.getPrivateContactsList().map { it.blindNormalizedHash }.toSet()
      val fav =
        dao.getFavoritesList().firstOrNull {
          SecurityCrypto.blindPhoneHash(it.normalizedNumber) !in privateHashes
        }
      if (fav != null) {
        return@withContext WidgetQuickDialData(fav.displayName, fav.phoneNumber)
      }
      val (_, _, recents) = loadRecentCallsForWidget(context)
      val topRecent = recents.firstOrNull { it.phoneNumber.isNotBlank() }
      WidgetQuickDialData(topRecent?.displayName, topRecent?.phoneNumber)
    }
}

class WidgetCallActionCallback : ActionCallback {
  override suspend fun onAction(
    context: Context,
    glanceId: GlanceId,
    parameters: ActionParameters,
  ) {
    val number = parameters[WidgetKeys.PARAM_PHONE_NUMBER]?.trim().orEmpty()
    val name = parameters[WidgetKeys.PARAM_DISPLAY_NAME]
    if (number.isEmpty()) {
      openMainApp(context, DialerSystemRepository.ACTION_OPEN_KEYPAD_FROM_WIDGET)
      return
    }
    val systemRepo = DialerSystemRepository(context)
    val prefs =
      runCatching { DialerPreferencesRepository(context).preferencesFlow.first() }.getOrNull()
    if (prefs?.confirmBeforeCall == true || !systemRepo.getPermissionStatus().callPhone) {
      context.startActivity(systemRepo.createMainActivityCallIntent(number, name))
      return
    }
    val res = systemRepo.placeCall(number, prefs?.preferredPhoneAccountId.orEmpty())
    if (res is CallPlacementResult.Failed) {
      context.startActivity(systemRepo.createMainActivityCallIntent(number, name))
    }
  }

  private fun openMainApp(context: Context, action: String) {
    val intent =
      Intent(context, MainActivity::class.java).apply {
        this.action = action
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      }
    runCatching { context.startActivity(intent) }
  }
}

class WidgetNavigateActionCallback : ActionCallback {
  override suspend fun onAction(
    context: Context,
    glanceId: GlanceId,
    parameters: ActionParameters,
  ) {
    val routeAction =
      parameters[WidgetKeys.PARAM_ACTION_ROUTE]
        ?: DialerSystemRepository.ACTION_OPEN_KEYPAD_FROM_WIDGET
    val intent =
      Intent(context, MainActivity::class.java).apply {
        action = routeAction
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
      }
    runCatching { context.startActivity(intent) }
  }
}
