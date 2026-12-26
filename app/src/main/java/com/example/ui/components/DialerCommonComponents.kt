package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.domain.model.ContactItem
import com.example.domain.model.DefaultDialerStatus
import com.example.domain.model.PhoneAccountOption
import com.example.telecom.ActiveCallUiState
import com.example.telecom.CallLifecycleState
import com.example.ui.PendingCallConfirmation
import com.example.ui.SimSelectionPrompt
import com.example.ui.theme.LocalADailerColors
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ContactAvatar(
  name: String,
  photoUri: String?,
  size: Dp = 44.dp,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val sizePx = remember(size, density) { with(density) { size.toPx().roundToInt().coerceAtLeast(48) } }

  val index = remember(name) { abs(name.hashCode()) % 3 }
  val containerColor =
    when (index) {
      0 -> MaterialTheme.colorScheme.primaryContainer
      1 -> MaterialTheme.colorScheme.tertiaryContainer
      else -> MaterialTheme.colorScheme.secondaryContainer
    }
  val contentColor =
    when (index) {
      0 -> MaterialTheme.colorScheme.onPrimaryContainer
      1 -> MaterialTheme.colorScheme.onTertiaryContainer
      else -> MaterialTheme.colorScheme.onSecondaryContainer
    }
  val initials =
    remember(name) {
      name
        .trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifEmpty { "#" }
    }

  Box(
    modifier = modifier.size(size).clip(CircleShape).background(containerColor),
    contentAlignment = Alignment.Center,
  ) {
    // Always draw initials behind the image so loading/missing thumbnails fail gracefully without flicker.
    Text(
      text = initials,
      style = MaterialTheme.typography.titleMedium,
      color = contentColor,
      fontWeight = FontWeight.Bold,
    )
    if (!photoUri.isNullOrBlank()) {
      val request =
        remember(photoUri, sizePx, context) {
          ImageRequest.Builder(context)
            .data(photoUri)
            .memoryCacheKey("${photoUri}_$sizePx")
            .size(sizePx)
            .crossfade(120)
            .build()
        }
      AsyncImage(
        model = request,
        contentDescription = name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(CircleShape),
      )
    }
  }
}

@Composable
fun PagedContactPickerList(
  pagedContacts: LazyPagingItems<ContactItem>?,
  fallbackContacts: List<ContactItem>,
  emptyMessage: String,
  modifier: Modifier = Modifier,
  itemContent: @Composable (ContactItem) -> Unit,
) {
  if (pagedContacts != null) {
    val refresh = pagedContacts.loadState.refresh
    when {
      refresh is LoadState.Loading && pagedContacts.itemCount == 0 -> {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            Text(
              text = "Loading contacts...",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      refresh is LoadState.Error && pagedContacts.itemCount == 0 -> {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Could not load contacts.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
            )
            OutlinedButton(onClick = { pagedContacts.retry() }) {
              Text("Retry")
            }
          }
        }
      }
      refresh is LoadState.NotLoading && pagedContacts.itemCount == 0 -> {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
          Text(
            text = emptyMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      else -> {
        LazyColumn(
          modifier = modifier,
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          items(
            count = pagedContacts.itemCount,
            key = pagedContacts.itemKey { it.id },
            contentType = { "contact_picker_row" },
          ) { idx ->
            pagedContacts[idx]?.let { item ->
              itemContent(item)
            }
          }
          when (pagedContacts.loadState.append) {
            is LoadState.Loading -> {
              item(key = "picker_append_loading", contentType = "picker_loading") {
                Box(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
              }
            }
            is LoadState.Error -> {
              item(key = "picker_append_error", contentType = "picker_error") {
                Box(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  TextButton(onClick = { pagedContacts.retry() }) {
                    Text("Load more failed • Retry")
                  }
                }
              }
            }
            else -> Unit
          }
        }
      }
    }
  } else {
    if (fallbackContacts.isEmpty()) {
      Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
          text = emptyMessage,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        items(
          items = fallbackContacts,
          key = { it.id },
          contentType = { "contact_picker_row" },
        ) { contact ->
          itemContent(contact)
        }
      }
    }
  }
}

@Composable
fun ActiveCallBanner(
  activeCall: ActiveCallUiState?,
  onReturnToCall: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val semantic = LocalADailerColors.current
  AnimatedVisibility(visible = activeCall != null, modifier = modifier) {
    if (activeCall != null) {
      val stateLabel =
        when (activeCall.state) {
          CallLifecycleState.RINGING -> "Incoming call"
          CallLifecycleState.DIALING,
          CallLifecycleState.CONNECTING -> "Dialing..."
          CallLifecycleState.HOLDING -> "On hold"
          CallLifecycleState.ACTIVE -> "Ongoing call"
          else -> "Call active"
        }
      Surface(
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onReturnToCall)
            .testTag("active_call_banner"),
        color = semantic.callGreen,
        contentColor = semantic.onCallGreen,
        tonalElevation = 4.dp,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.PhoneInTalk,
            contentDescription = stateLabel,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = activeCall.callerName.ifBlank { activeCall.callerNumber },
              style = MaterialTheme.typography.titleMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "$stateLabel • Tap to open call controls",
              style = MaterialTheme.typography.bodyMedium,
              color = Color.White.copy(alpha = 0.88f),
            )
          }
        }
      }
    }
  }
}

@Composable
fun DefaultDialerRecoveryBanner(
  status: DefaultDialerStatus,
  onSetDefault: () -> Unit,
  onGrantPhonePermission: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val needsDefault = !status.isDefaultDialer
  val needsCallPerm = !status.hasCallPhonePermission
  if (!needsDefault && !needsCallPerm) return

  Surface(
    modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Rounded.WarningAmber,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
      )
      Spacer(Modifier.width(10.dp))
      Text(
        text =
          if (needsDefault) "Set A-Dailer as Default Phone app for in-app calling"
          else "Phone permission required for direct calling",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.weight(1f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.width(8.dp))
      TextButton(
        onClick = if (needsDefault) onSetDefault else onGrantPhonePermission,
        modifier = Modifier.testTag("recovery_action_button"),
      ) {
        Text(if (needsDefault) "Set Default" else "Grant")
      }
    }
  }
}

@Composable
fun PermissionPromptCard(
  title: String,
  description: String,
  onGrantClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier =
            Modifier.size(40.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.LockOpen,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Text(
        text = description,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Button(
        onClick = onGrantClick,
        modifier = Modifier.testTag("grant_permission_button"),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text(text = stringResource(R.string.grant_permission))
      }
    }
  }
}

@Composable
fun DefaultDialerChip(
  isDefault: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val container =
    if (isDefault) MaterialTheme.colorScheme.tertiaryContainer
    else MaterialTheme.colorScheme.primaryContainer
  val content =
    if (isDefault) MaterialTheme.colorScheme.onTertiaryContainer
    else MaterialTheme.colorScheme.onPrimaryContainer

  Surface(
    modifier =
      modifier
        .clip(RoundedCornerShape(50))
        .clickable(enabled = !isDefault, onClick = onClick)
        .testTag("default_dialer_chip"),
    color = container,
    contentColor = content,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Rounded.Shield,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text =
          stringResource(
            if (isDefault) R.string.default_dialer_active else R.string.default_dialer_prompt
          ),
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun CallConfirmationDialog(
  pending: PendingCallConfirmation?,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  if (pending == null) return
  val semantic = LocalADailerColors.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(text = "Place Call?") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!pending.displayName.isNullOrBlank()) {
          Text(text = pending.displayName, style = MaterialTheme.typography.titleMedium)
        }
        Text(
          text = pending.rawNumber,
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirm,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = semantic.callGreen,
            contentColor = semantic.onCallGreen,
          ),
      ) {
        Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Call")
      }
    },
    dismissButton = {
      OutlinedButton(onClick = onDismiss) {
        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Cancel")
      }
    },
  )
}

@Composable
fun SimSelectionDialog(
  prompt: SimSelectionPrompt?,
  accounts: List<PhoneAccountOption>,
  onSelectSim: (accountId: String, rememberChoice: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  if (prompt == null || accounts.isEmpty()) return
  var rememberSim by remember(prompt) { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Select SIM to Call") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = prompt.displayName?.takeIf { it.isNotBlank() } ?: prompt.rawNumber,
          style = MaterialTheme.typography.titleMedium,
        )
        accounts.forEach { account ->
          Surface(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { onSelectSim(account.id, rememberSim) },
            color = MaterialTheme.colorScheme.surfaceVariant,
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                Icons.Rounded.SimCard,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "SIM ${account.slotIndex} • ${account.label}",
                  style = MaterialTheme.typography.titleMedium,
                )
                if (account.subAddress.isNotBlank()) {
                  Text(
                    text = account.subAddress,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth().clickable { rememberSim = !rememberSim },
        ) {
          Checkbox(checked = rememberSim, onCheckedChange = { rememberSim = it })
          Text("Remember my SIM choice", style = MaterialTheme.typography.bodyMedium)
        }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
