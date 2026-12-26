package com.example.ui.screens

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Voicemail
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.SpeedDialEntity
import com.example.domain.model.ContactItem
import com.example.domain.model.DefaultDialerStatus
import com.example.domain.model.PhoneAccountOption
import com.example.domain.model.SmartNumberMatch
import com.example.domain.model.T9SearchResult
import com.example.ui.components.ContactAvatar
import com.example.ui.components.DefaultDialerChip
import com.example.ui.components.DefaultDialerRecoveryBanner
import com.example.ui.theme.LocalADailerColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.util.PhoneNumberUtilsEx
import kotlinx.coroutines.delay

private data class DialKeySpec(
  val primary: String,
  val secondary: String,
  val tag: String,
  val longPressSymbol: String? = null,
  val speedDialSlot: Int? = null,
)

private val DIAL_ROWS =
  listOf(
    listOf(
      DialKeySpec("1", "VM", "1", speedDialSlot = 1),
      DialKeySpec("2", "ABC", "2", speedDialSlot = 2),
      DialKeySpec("3", "DEF", "3", speedDialSlot = 3),
    ),
    listOf(
      DialKeySpec("4", "GHI", "4", speedDialSlot = 4),
      DialKeySpec("5", "JKL", "5", speedDialSlot = 5),
      DialKeySpec("6", "MNO", "6", speedDialSlot = 6),
    ),
    listOf(
      DialKeySpec("7", "PQRS", "7", speedDialSlot = 7),
      DialKeySpec("8", "TUV", "8", speedDialSlot = 8),
      DialKeySpec("9", "WXYZ", "9", speedDialSlot = 9),
    ),
    listOf(
      DialKeySpec("*", "", "star"),
      DialKeySpec("0", "+", "0", longPressSymbol = "+"),
      DialKeySpec("#", "", "hash"),
    ),
  )

@Composable
fun KeypadScreen(
  dialedNumber: String,
  t9Results: List<T9SearchResult>,
  speedDials: List<SpeedDialEntity>,
  starredContacts: List<ContactItem>,
  defaultDialerStatus: DefaultDialerStatus,
  hapticsEnabled: Boolean,
  availableAccounts: List<PhoneAccountOption>,
  selectedAccountId: String,
  onBack: () -> Unit,
  onDigitPress: (String) -> Unit,
  onPasteNumber: (String) -> Unit,
  onBackspace: () -> Unit,
  onClearAll: () -> Unit,
  onCallClick: (String, String?) -> Unit,
  onSpeedDialLongPress: (Int) -> Unit,
  onAddContact: (String) -> Unit,
  onRequestDefaultDialer: () -> Unit,
  onRequestPhonePermission: () -> Unit,
  onSelectAccount: (String) -> Unit,
  onOpenSettings: () -> Unit,
  clipboardDetectedNumber: SmartNumberMatch? = null,
  onUseClipboardMatch: (SmartNumberMatch) -> Unit = {},
  onDismissClipboardMatch: () -> Unit = {},
  onOpenSmartScanner: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val clipboard = LocalClipboardManager.current

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val isWide = maxWidth >= 600.dp

    if (isWide) {
      Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
      ) {
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
          KeypadHeaderBar(
            defaultDialerStatus = defaultDialerStatus,
            availableAccounts = availableAccounts,
            selectedAccountId = selectedAccountId,
            onBack = onBack,
            onRequestDefaultDialer = onRequestDefaultDialer,
            onSelectAccount = onSelectAccount,
            onOpenSettings = onOpenSettings,
            onOpenSmartScanner = { onOpenSmartScanner(dialedNumber) },
          )
          DefaultDialerRecoveryBanner(
            status = defaultDialerStatus,
            onSetDefault = onRequestDefaultDialer,
            onGrantPhonePermission = onRequestPhonePermission,
          )
          Spacer(Modifier.height(8.dp))
          SmartSearchAndSpeedDialPanel(
            dialedNumber = dialedNumber,
            t9Results = t9Results,
            speedDials = speedDials,
            starredContacts = starredContacts,
            onCallContact = { num, name -> onCallClick(num, name) },
            onFillNumber = {
              onClearAll()
              onDigitPress(it)
            },
            onAddContact = onAddContact,
            modifier = Modifier.weight(1f),
          )
        }
        Column(
          modifier = Modifier.widthIn(max = 380.dp).weight(1f).fillMaxHeight(),
          verticalArrangement = Arrangement.Bottom,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          ClipboardMatchBanner(
            match = clipboardDetectedNumber,
            onUse = onUseClipboardMatch,
            onOpenScanner = { onOpenSmartScanner(it.originalText) },
            onDismiss = onDismissClipboardMatch,
          )
          DialedNumberDisplay(
            dialedNumber = dialedNumber,
            onCopy = { clipboard.setText(AnnotatedString(dialedNumber)) },
            onPaste = {
              val clip = clipboard.getText()?.text.orEmpty()
              if (clip.isNotBlank()) onPasteNumber(clip)
            },
            onBackspace = {
              if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
              onBackspace()
            },
            onClearAll = {
              if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
              onClearAll()
            },
          )
          Spacer(Modifier.height(12.dp))
          DialPadGrid(
            hapticsEnabled = hapticsEnabled,
            onDigitPress = onDigitPress,
            onSpeedDialLongPress = onSpeedDialLongPress,
          )
          Spacer(Modifier.height(16.dp))
          DialActionRow(
            dialedNumber = dialedNumber,
            onCallClick = {
              onCallClick(dialedNumber, t9Results.firstOrNull()?.contact?.displayName)
            },
          )
          Spacer(Modifier.height(8.dp))
        }
      }
    } else {
      Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        KeypadHeaderBar(
          defaultDialerStatus = defaultDialerStatus,
          availableAccounts = availableAccounts,
          selectedAccountId = selectedAccountId,
          onBack = onBack,
          onRequestDefaultDialer = onRequestDefaultDialer,
          onSelectAccount = onSelectAccount,
          onOpenSettings = onOpenSettings,
          onOpenSmartScanner = { onOpenSmartScanner(dialedNumber) },
        )
        DefaultDialerRecoveryBanner(
          status = defaultDialerStatus,
          onSetDefault = onRequestDefaultDialer,
          onGrantPhonePermission = onRequestPhonePermission,
        )
        Spacer(Modifier.height(6.dp))
        SmartSearchAndSpeedDialPanel(
          dialedNumber = dialedNumber,
          t9Results = t9Results,
          speedDials = speedDials,
          starredContacts = starredContacts,
          onCallContact = { num, name -> onCallClick(num, name) },
          onFillNumber = {
            onClearAll()
            onDigitPress(it)
          },
          onAddContact = onAddContact,
          modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        ClipboardMatchBanner(
          match = clipboardDetectedNumber,
          onUse = onUseClipboardMatch,
          onOpenScanner = { onOpenSmartScanner(it.originalText) },
          onDismiss = onDismissClipboardMatch,
        )
        Spacer(Modifier.height(8.dp))
        DialedNumberDisplay(
          dialedNumber = dialedNumber,
          onCopy = { clipboard.setText(AnnotatedString(dialedNumber)) },
          onPaste = {
            val clip = clipboard.getText()?.text.orEmpty()
            if (clip.isNotBlank()) onPasteNumber(clip)
          },
          onBackspace = {
            if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onBackspace()
          },
          onClearAll = {
            if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onClearAll()
          },
        )
        Spacer(Modifier.height(10.dp))
        DialPadGrid(
          hapticsEnabled = hapticsEnabled,
          onDigitPress = onDigitPress,
          onSpeedDialLongPress = onSpeedDialLongPress,
          modifier = Modifier.widthIn(max = 360.dp),
        )
        Spacer(Modifier.height(14.dp))
        DialActionRow(
          dialedNumber = dialedNumber,
          onCallClick = {
            onCallClick(dialedNumber, t9Results.firstOrNull()?.contact?.displayName)
          },
        )
        Spacer(Modifier.height(6.dp))
      }
    }
  }
}

@Composable
private fun KeypadHeaderBar(
  defaultDialerStatus: DefaultDialerStatus,
  availableAccounts: List<PhoneAccountOption>,
  selectedAccountId: String,
  onBack: () -> Unit,
  onRequestDefaultDialer: () -> Unit,
  onSelectAccount: (String) -> Unit,
  onOpenSettings: () -> Unit,
  onOpenSmartScanner: () -> Unit,
) {
  var showSimMenu by remember { mutableStateOf(false) }

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.weight(1f),
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.size(48.dp).testTag("keypad_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
          contentDescription = "Back to Favorites",
        )
      }

      DefaultDialerChip(
        isDefault = defaultDialerStatus.isDefaultDialer,
        onClick = onRequestDefaultDialer,
      )

      if (availableAccounts.isNotEmpty()) {
        val selectedAcct =
          availableAccounts.firstOrNull { it.id == selectedAccountId }
            ?: availableAccounts.firstOrNull { it.isDefaultOutgoing }
            ?: availableAccounts.first()
        val currentLabel = "SIM ${selectedAcct.slotIndex}"
        Box {
          AssistChip(
            onClick = { if (availableAccounts.size > 1) showSimMenu = true },
            label = { Text(currentLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = {
              Icon(Icons.Rounded.SimCard, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            modifier = Modifier.testTag("keypad_sim_chip"),
          )
          DropdownMenu(expanded = showSimMenu, onDismissRequest = { showSimMenu = false }) {
            availableAccounts.forEach { account ->
              DropdownMenuItem(
                text = { Text("SIM ${account.slotIndex} • ${account.label}") },
                onClick = {
                  onSelectAccount(account.id)
                  showSimMenu = false
                },
              )
            }
          }
        }
      }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(
        onClick = onOpenSmartScanner,
        modifier = Modifier.size(48.dp).testTag("keypad_smart_scan_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.DocumentScanner,
          contentDescription = "Smart Number Scanner",
        )
      }
      IconButton(
        onClick = onOpenSettings,
        modifier = Modifier.size(48.dp).testTag("open_settings_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Settings,
          contentDescription = stringResource(R.string.cd_settings),
        )
      }
    }
  }
}

@Composable
private fun ClipboardMatchBanner(
  match: SmartNumberMatch?,
  onUse: (SmartNumberMatch) -> Unit,
  onOpenScanner: (SmartNumberMatch) -> Unit,
  onDismiss: () -> Unit,
) {
  var lastMatch by remember { mutableStateOf(match) }
  if (match != null) lastMatch = match

  AnimatedVisibility(
    visible = match != null,
    enter = expandVertically(tween(200)) + fadeIn(tween(180)),
    exit = shrinkVertically(tween(160)) + fadeOut(tween(140)),
  ) {
    val active = match ?: lastMatch ?: return@AnimatedVisibility
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.secondaryContainer,
      modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag("clipboard_number_banner"),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Detected ${active.displayFormatted}",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text =
              buildString {
                append(active.regionCode)
                append(" • ")
                append(active.numberTypeLabel)
                active.matchedContact?.let { append(" • ${it.displayName}") }
              },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        TextButton(onClick = { onUse(active) }) { Text("Use") }
        IconButton(onClick = { onOpenScanner(active) }, modifier = Modifier.size(36.dp)) {
          Icon(Icons.Rounded.DocumentScanner, contentDescription = "More actions", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
          Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
        }
      }
    }
  }
}

@Composable
private fun SmartSearchAndSpeedDialPanel(
  dialedNumber: String,
  t9Results: List<T9SearchResult>,
  speedDials: List<SpeedDialEntity>,
  starredContacts: List<ContactItem>,
  onCallContact: (String, String?) -> Unit,
  onFillNumber: (String) -> Unit,
  onAddContact: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier) {
    if (dialedNumber.isNotEmpty()) {
      AnimatedVisibility(visible = t9Results.isEmpty()) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
          horizontalArrangement = Arrangement.Center,
        ) {
          AssistChip(
            onClick = { onAddContact(dialedNumber) },
            label = { Text("Save to Contacts") },
            leadingIcon = {
              Icon(
                Icons.Rounded.PersonAdd,
                contentDescription = stringResource(R.string.cd_add_contact),
                modifier = Modifier.size(18.dp),
              )
            },
            modifier = Modifier.testTag("add_contact_chip"),
          )
        }
      }

      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
      ) {
        items(
          items = t9Results,
          key = { it.contact.id },
          contentType = { "t9_result_row" },
        ) { match ->
          T9ResultRow(
            result = match,
            onCall = { onCallContact(match.matchedNumber, match.contact.displayName) },
            onSelect = { onFillNumber(match.matchedNumber) },
            modifier = Modifier.animateItem(),
          )
        }
      }
    } else {
      Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Bottom,
      ) {
        if (speedDials.isNotEmpty() || starredContacts.isNotEmpty()) {
          val filteredStarred =
            remember(starredContacts, speedDials) {
              val speedDialIds = speedDials.mapTo(hashSetOf()) { it.contactId }
              starredContacts.filter { it.id !in speedDialIds }
            }
          Text(
            text = if (speedDials.isNotEmpty()) "Speed Dial (1–9) & Starred" else "Starred Contacts",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp, start = 4.dp),
          )
          LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
          ) {
            items(
              items = speedDials,
              key = { "sd_${it.slot}" },
              contentType = { "quick_dial_pill" },
            ) { entry ->
              QuickDialPill(
                name = entry.displayName,
                badge = entry.slot.toString(),
                photoUri = entry.photoUri,
                onClick = { onCallContact(entry.phoneNumber, entry.displayName) },
                modifier = Modifier.animateItem(),
              )
            }
            items(
              items = filteredStarred,
              key = { "fav_${it.id}" },
              contentType = { "quick_dial_pill" },
            ) { contact ->
              QuickDialPill(
                name = contact.displayName,
                badge = null,
                photoUri = contact.photoUri,
                onClick = { onCallContact(contact.primaryNumber, contact.displayName) },
                modifier = Modifier.animateItem(),
              )
            }
          }
          Spacer(Modifier.height(10.dp))
        } else {
          Box(
            modifier = Modifier.fillMaxSize().padding(bottom = 12.dp),
            contentAlignment = Alignment.BottomCenter,
          ) {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Bolt,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = "Type digits for T9 search • Hold 1–9 for Speed Dial • Hold 0 for +",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun QuickDialPill(
  name: String,
  badge: String?,
  photoUri: String?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier =
      modifier
        .width(84.dp)
        .clip(RoundedCornerShape(18.dp))
        .clickable(onClick = onClick),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box {
        ContactAvatar(name = name, photoUri = photoUri, size = 44.dp)
        if (badge != null) {
          Surface(
            modifier = Modifier.align(Alignment.BottomEnd).size(18.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
      }
      Text(
        text = name,
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
private fun T9ResultRow(
  result: T9SearchResult,
  onCall: () -> Unit,
  onSelect: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val primaryColor = MaterialTheme.colorScheme.primary
  val nameAnnotated =
    remember(result.contact.displayName, result.matchedNameRange, primaryColor) {
      buildAnnotatedString {
        val name = result.contact.displayName
        val range = result.matchedNameRange
        if (range == null) {
          append(name)
        } else {
          val safeStart = range.first.coerceIn(0, name.length)
          val safeEnd = (range.last + 1).coerceIn(safeStart, name.length)
          append(name.substring(0, safeStart))
          withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.Bold)) {
            append(name.substring(safeStart, safeEnd))
          }
          append(name.substring(safeEnd))
        }
      }
    }
  val formattedNumber =
    remember(result.matchedNumber) { PhoneNumberUtilsEx.formatDisplayNumber(result.matchedNumber) }

  Surface(
    modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onSelect),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ContactAvatar(
        name = result.contact.displayName,
        photoUri = result.contact.photoUri,
        size = 42.dp,
      )
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = nameAnnotated,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = formattedNumber,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onCall, modifier = Modifier.size(48.dp)) {
        Icon(
          imageVector = Icons.Rounded.Call,
          contentDescription = "Call ${result.contact.displayName}",
          tint = LocalADailerColors.current.callGreen,
        )
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialedNumberDisplay(
  dialedNumber: String,
  onCopy: () -> Unit,
  onPaste: () -> Unit,
  onBackspace: () -> Unit,
  onClearAll: () -> Unit,
) {
  val formatted =
    remember(dialedNumber) {
      if (dialedNumber.isEmpty()) "" else PhoneNumberUtilsEx.formatDisplayNumber(dialedNumber)
    }
  val displayFontSize =
    when {
      formatted.isEmpty() -> 20.sp
      formatted.length > 16 -> 22.sp
      formatted.length > 11 -> 28.sp
      else -> 34.sp
    }
  val typingPopScale = remember { Animatable(1f) }
  var previousLength by remember { mutableIntStateOf(dialedNumber.length) }
  LaunchedEffect(dialedNumber.length) {
    val currentLength = dialedNumber.length
    if (currentLength > previousLength && currentLength > 0) {
      typingPopScale.snapTo(1.035f)
      typingPopScale.animateTo(
        targetValue = 1f,
        animationSpec =
          spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
          ),
      )
    }
    previousLength = currentLength
  }

  Surface(
    modifier =
      Modifier.fillMaxWidth()
        .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMedium)),
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (dialedNumber.isEmpty()) {
        IconButton(
          onClick = onPaste,
          modifier = Modifier.size(48.dp).testTag("keypad_paste_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.ContentPaste,
            contentDescription = "Paste number",
            tint = MaterialTheme.colorScheme.primary,
          )
        }
      } else {
        IconButton(
          onClick = onCopy,
          modifier = Modifier.size(48.dp).testTag("keypad_copy_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = "Copy number",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Box(
        modifier = Modifier.weight(1f).height(46.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = formatted.ifEmpty { "Enter number" },
          fontFamily = SpaceGroteskFontFamily,
          fontWeight = FontWeight.SemiBold,
          fontSize = displayFontSize,
          color =
            if (formatted.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.Center,
          modifier =
            Modifier.graphicsLayer {
                scaleX = typingPopScale.value
                scaleY = typingPopScale.value
              }
              .testTag("dialed_number_display"),
        )
      }
      if (dialedNumber.isNotEmpty()) {
        val backspaceInteraction = remember { MutableInteractionSource() }
        val isBackspacePressed by backspaceInteraction.collectIsPressedAsState()
        val backspaceScale by
          animateFloatAsState(
            targetValue = if (isBackspacePressed) 0.88f else 1f,
            animationSpec =
              spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessHigh,
              ),
            label = "backspaceScale",
          )
        Box(
          modifier =
            Modifier.size(48.dp)
              .graphicsLayer {
                scaleX = backspaceScale
                scaleY = backspaceScale
              }
              .clip(CircleShape)
              .combinedClickable(
                interactionSource = backspaceInteraction,
                indication = ripple(bounded = true, color = MaterialTheme.colorScheme.primary),
                onClick = onBackspace,
                onLongClick = onClearAll,
              )
              .testTag("keypad_backspace"),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.Backspace,
            contentDescription = stringResource(R.string.cd_backspace),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        Spacer(Modifier.size(48.dp))
      }
    }
  }
}

@Composable
private fun DialPadGrid(
  hapticsEnabled: Boolean,
  onDigitPress: (String) -> Unit,
  onSpeedDialLongPress: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    for (row in DIAL_ROWS) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        for (spec in row) {
          DialKeyButton(
            spec = spec,
            onClick = {
              if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
              onDigitPress(spec.primary)
            },
            onLongClick = {
              if (spec.longPressSymbol != null) {
                if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onDigitPress(spec.longPressSymbol)
              } else if (spec.speedDialSlot != null) {
                if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onSpeedDialLongPress(spec.speedDialSlot)
              }
            },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialKeyButton(
  spec: DialKeySpec,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  var tapPulseCounter by remember { mutableIntStateOf(0) }
  var pulseActive by remember { mutableStateOf(false) }

  LaunchedEffect(tapPulseCounter) {
    if (tapPulseCounter > 0) {
      pulseActive = true
      delay(120)
      pulseActive = false
    }
  }

  val activeVisual = isPressed || pulseActive
  // Single GPU-friendly animation drives scale + highlight tint (cuts per-key animation overhead by ~75%).
  val pressProgress by
    animateFloatAsState(
      targetValue = if (activeVisual) 1f else 0f,
      animationSpec =
        if (activeVisual) {
          tween(durationMillis = 65)
        } else {
          spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
          )
        },
      label = "dialKeyProgress",
    )
  val baseSurfaceColor = MaterialTheme.colorScheme.surface
  val activeHighlightColor = MaterialTheme.colorScheme.primaryContainer
  val primaryTextColor =
    if (activeVisual) MaterialTheme.colorScheme.onPrimaryContainer
    else MaterialTheme.colorScheme.onSurface
  val secondaryTextColor =
    if (activeVisual) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
    else MaterialTheme.colorScheme.onSurfaceVariant
  val borderColor =
    if (activeVisual) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    else MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)

  Surface(
    modifier =
      modifier
        .height(62.dp)
        .graphicsLayer {
          val scale = 1f - (0.09f * pressProgress.coerceIn(0f, 1.25f))
          scaleX = scale
          scaleY = scale
        }
        .clip(RoundedCornerShape(22.dp))
        .combinedClickable(
          interactionSource = interactionSource,
          indication = ripple(bounded = true, color = MaterialTheme.colorScheme.primary),
          onClick = {
            tapPulseCounter++
            onClick()
          },
          onLongClick = {
            tapPulseCounter++
            onLongClick()
          },
        )
        .testTag("keypad_digit_${spec.tag}"),
    shape = RoundedCornerShape(22.dp),
    color = baseSurfaceColor,
    border = BorderStroke(1.dp, borderColor),
    tonalElevation = if (activeVisual) 3.dp else 1.dp,
  ) {
    Column(
      modifier =
        Modifier.fillMaxSize().drawBehind {
          val overlayAlpha = pressProgress.coerceIn(0f, 1f)
          if (overlayAlpha > 0.01f) {
            drawRect(color = activeHighlightColor, alpha = overlayAlpha)
          }
        },
      verticalArrangement = Arrangement.Center,
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = spec.primary,
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 28.sp,
        color = primaryTextColor,
      )
      if (spec.primary == "1") {
        Icon(
          imageVector = Icons.Rounded.Voicemail,
          contentDescription = "Voicemail or Speed dial 1",
          tint = secondaryTextColor,
          modifier = Modifier.size(14.dp),
        )
      } else if (spec.secondary.isNotEmpty()) {
        Text(
          text = spec.secondary,
          style = MaterialTheme.typography.labelSmall,
          color = secondaryTextColor,
        )
      }
    }
  }
}

@Composable
private fun DialActionRow(
  dialedNumber: String,
  onCallClick: () -> Unit,
) {
  val semantic = LocalADailerColors.current
  val callInteraction = remember { MutableInteractionSource() }
  val isCallPressed by callInteraction.collectIsPressedAsState()
  val callScale by
    animateFloatAsState(
      targetValue = if (isCallPressed) 0.94f else 1f,
      animationSpec =
        spring(
          dampingRatio = Spring.DampingRatioMediumBouncy,
          stiffness = Spring.StiffnessHigh,
        ),
      label = "dialCallScale",
    )

  Button(
    onClick = onCallClick,
    enabled = dialedNumber.isNotBlank(),
    interactionSource = callInteraction,
    shape = RoundedCornerShape(28.dp),
    colors =
      ButtonDefaults.buttonColors(
        containerColor = semantic.callGreen,
        contentColor = semantic.onCallGreen,
        disabledContainerColor = semantic.callGreen.copy(alpha = 0.3f),
        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
      ),
    modifier =
      Modifier.widthIn(min = 156.dp)
        .height(58.dp)
        .graphicsLayer {
          scaleX = callScale
          scaleY = callScale
        }
        .testTag("dial_call_button"),
  ) {
    Icon(
      imageVector = Icons.Rounded.Call,
      contentDescription = stringResource(R.string.cd_call_button),
      modifier = Modifier.size(24.dp),
    )
    Spacer(Modifier.width(10.dp))
    Text(text = "Call", style = MaterialTheme.typography.titleMedium)
  }
}
