package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AppLockConfigEntity
import com.example.domain.model.ContactItem
import com.example.domain.model.PrivateContactDecrypted
import com.example.security.BiometricCapability
import com.example.ui.components.ContactAvatar
import com.example.ui.theme.LocalADailerColors
import com.example.util.PhoneNumberUtilsEx

@Composable
fun AppLockPinOverlay(
  sectionLabel: String,
  biometricAvailable: Boolean,
  biometricEnabled: Boolean,
  onVerifyPin: (pin: String, onResult: (Boolean) -> Unit) -> Unit,
  onRequestBiometric: () -> Unit,
  onCancelSectionBack: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  var enteredPin by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  Surface(
    modifier = modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Surface(
        modifier = Modifier.size(68.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            Icons.Rounded.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(34.dp),
          )
        }
      }
      Spacer(Modifier.height(16.dp))
      Text(text = "$sectionLabel Locked", style = MaterialTheme.typography.headlineSmall)
      Spacer(Modifier.height(6.dp))
      Text(
        text = "Enter your A-Dailer PIN to continue",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(20.dp))

      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val dots = enteredPin.length.coerceAtLeast(4)
        for (i in 0 until dots.coerceAtMost(8)) {
          val filled = i < enteredPin.length
          Surface(
            modifier = Modifier.size(16.dp),
            shape = CircleShape,
            color =
              if (filled) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.surfaceVariant,
          ) {}
        }
      }

      if (errorText != null) {
        Spacer(Modifier.height(10.dp))
        Text(
          text = errorText!!,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
        )
      }

      Spacer(Modifier.height(24.dp))

      val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
          Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            row.forEach { d ->
              Surface(
                modifier = Modifier.size(68.dp).clip(CircleShape),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                onClick = {
                  if (enteredPin.length < 8) {
                    enteredPin += d
                    errorText = null
                  }
                },
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(d, style = MaterialTheme.typography.headlineSmall)
                }
              }
            }
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
          if (biometricAvailable && biometricEnabled) {
            Surface(
              modifier = Modifier.size(68.dp).clip(CircleShape),
              color = MaterialTheme.colorScheme.primaryContainer,
              onClick = onRequestBiometric,
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Fingerprint, contentDescription = "Unlock with biometrics")
              }
            }
          } else {
            Spacer(Modifier.size(68.dp))
          }

          Surface(
            modifier = Modifier.size(68.dp).clip(CircleShape),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            onClick = {
              if (enteredPin.length < 8) {
                enteredPin += "0"
                errorText = null
              }
            },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Text("0", style = MaterialTheme.typography.headlineSmall)
            }
          }

          Surface(
            modifier = Modifier.size(68.dp).clip(CircleShape),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            onClick = {
              if (enteredPin.isNotEmpty()) {
                enteredPin = enteredPin.dropLast(1)
              }
            },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Backspace")
            }
          }
        }
      }

      Spacer(Modifier.height(20.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onCancelSectionBack != null) {
          OutlinedButton(onClick = onCancelSectionBack) { Text("Back") }
        }
        Button(
          enabled = enteredPin.length >= 4,
          onClick = {
            onVerifyPin(enteredPin) { ok ->
              if (!ok) {
                enteredPin = ""
                errorText = "Incorrect PIN. Try again."
              }
            }
          },
          modifier = Modifier.testTag("applock_unlock_button"),
        ) {
          Text("Unlock")
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLockSettingsScreen(
  config: AppLockConfigEntity,
  biometricCapability: BiometricCapability,
  onSetupOrChangePin: (newPin: String, currentPin: String?, onResult: (Result<Unit>) -> Unit) -> Unit,
  onDisableAppLock: (pin: String, onResult: (Result<Unit>) -> Unit) -> Unit,
  onUpdateSettings: (
    biometricEnabled: Boolean?,
    timeoutSeconds: Int?,
    lockEntireApp: Boolean?,
    lockPrivateContacts: Boolean?,
    lockBackupRestore: Boolean?,
    lockCallHistory: Boolean?,
    lockSettings: Boolean?,
  ) -> Unit,
  onLockNow: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showPinSetupDialog by remember { mutableStateOf(false) }
  var showDisableDialog by remember { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text("App Lock & Security") },
      navigationIcon = {
        IconButton(onClick = onBack, modifier = Modifier.testTag("applock_back_button")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
      },
    )

    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item {
        Card(
          shape = RoundedCornerShape(20.dp),
          colors =
            CardDefaults.cardColors(
              containerColor =
                if (config.isEnabled) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.surface
            ),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = if (config.isEnabled) Icons.Rounded.Shield else Icons.Rounded.LockOpen,
                contentDescription = null,
              )
              Spacer(Modifier.width(10.dp))
              Text(
                text = if (config.isEnabled) "App Lock Active" else "App Lock Off",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
            }
            Text(
              text =
                if (config.isEnabled)
                  "Protected sections require your PBKDF2-secured PIN or device biometrics."
                else "Set a 4–8 digit PIN to protect Private Contacts, Backup & Restore, or the entire app.",
              style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Button(
                onClick = { showPinSetupDialog = true },
                modifier = Modifier.testTag("setup_pin_button"),
              ) {
                Text(if (config.isEnabled) "Change PIN" else "Set Up PIN")
              }
              if (config.isEnabled) {
                OutlinedButton(onClick = { showDisableDialog = true }) {
                  Text("Disable")
                }
                OutlinedButton(onClick = onLockNow) {
                  Text("Lock Now")
                }
              }
            }
          }
        }
      }

      if (config.isEnabled) {
        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Text("Authentication & Auto-Lock", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
              val bioText =
                when (biometricCapability) {
                  BiometricCapability.AVAILABLE_STRONG_OR_WEAK -> "Biometric hardware ready (Fingerprint / Face)"
                  BiometricCapability.DEVICE_CREDENTIAL_ONLY -> "Device screen lock fallback available"
                  BiometricCapability.NONE_ENROLLED -> "No biometrics enrolled in Android Settings (PIN & screen lock active)"
                  BiometricCapability.HARDWARE_UNAVAILABLE -> "Biometric hardware unavailable on this device"
                }
              ListItem(
                headlineContent = { Text("Biometric Unlock") },
                supportingContent = { Text(bioText) },
                trailingContent = {
                  Switch(
                    checked = config.biometricEnabled,
                    onCheckedChange = { onUpdateSettings(it, null, null, null, null, null, null) },
                  )
                },
              )

              Text("Auto-Lock Timeout", style = MaterialTheme.typography.titleSmall)
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Immediate", 15 to "15s", 30 to "30s", 60 to "1m", 300 to "5m").forEach { (sec, label) ->
                  FilterChip(
                    selected = config.autoLockTimeoutSeconds == sec,
                    onClick = { onUpdateSettings(null, sec, null, null, null, null, null) },
                    label = { Text(label) },
                  )
                }
              }
            }
          }
        }

        item {
          Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
              Text(
                text = "Protected Sections",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
              )
              SectionLockSwitchRow("Entire Application", config.lockEntireApp) {
                onUpdateSettings(null, null, it, null, null, null, null)
              }
              SectionLockSwitchRow("Private Contacts Vault", config.lockPrivateContacts) {
                onUpdateSettings(null, null, null, it, null, null, null)
              }
              SectionLockSwitchRow("Backup & Restore", config.lockBackupRestore) {
                onUpdateSettings(null, null, null, null, it, null, null)
              }
              SectionLockSwitchRow("Call History & Call Statistics", config.lockCallHistory) {
                onUpdateSettings(null, null, null, null, null, it, null)
              }
              SectionLockSwitchRow("Dialer Settings", config.lockSettings) {
                onUpdateSettings(null, null, null, null, null, null, it)
              }
            }
          }
        }
      }
    }
  }

  if (showPinSetupDialog) {
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
      onDismissRequest = { showPinSetupDialog = false },
      title = { Text(if (config.isEnabled) "Change PIN" else "Create App Lock PIN") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (config.isEnabled) {
            OutlinedTextField(
              value = currentPin,
              onValueChange = { currentPin = it.filter(Char::isDigit).take(8) },
              label = { Text("Current PIN") },
              visualTransformation = PasswordVisualTransformation(),
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
          OutlinedTextField(
            value = newPin,
            onValueChange = { newPin = it.filter(Char::isDigit).take(8) },
            label = { Text("New PIN (4–8 digits)") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("new_pin_input"),
          )
          OutlinedTextField(
            value = confirmPin,
            onValueChange = { confirmPin = it.filter(Char::isDigit).take(8) },
            label = { Text("Confirm New PIN") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("confirm_pin_input"),
          )
          if (errorMsg != null) {
            Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            if (newPin.length !in 4..8) {
              errorMsg = "PIN must be 4 to 8 digits."
            } else if (newPin != confirmPin) {
              errorMsg = "PINs do not match."
            } else {
              onSetupOrChangePin(newPin, currentPin.takeIf { config.isEnabled }) { res ->
                res
                  .onSuccess { showPinSetupDialog = false }
                  .onFailure { errorMsg = it.message ?: "Failed to save PIN." }
              }
            }
          }
        ) {
          Text("Save PIN")
        }
      },
      dismissButton = { TextButton(onClick = { showPinSetupDialog = false }) { Text("Cancel") } },
    )
  }

  if (showDisableDialog) {
    var pinInput by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { showDisableDialog = false },
      title = { Text("Disable App Lock") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Enter your current PIN to turn off App Lock.")
          OutlinedTextField(
            value = pinInput,
            onValueChange = { pinInput = it.filter(Char::isDigit).take(8) },
            label = { Text("Current PIN") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (err != null) {
            Text(err!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        Button(onClick = {
          onDisableAppLock(pinInput) { res ->
            res
              .onSuccess { showDisableDialog = false }
              .onFailure { err = it.message ?: "Incorrect PIN." }
          }
        }) { Text("Disable") }
      },
      dismissButton = { TextButton(onClick = { showDisableDialog = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun SectionLockSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
  ListItem(
    headlineContent = { Text(title) },
    trailingContent = { Switch(checked = checked, onCheckedChange = onChange) },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateContactsScreen(
  privateContacts: List<PrivateContactDecrypted>,
  availablePublicContacts: List<ContactItem> = emptyList(),
  pagedPickerContacts: androidx.paging.compose.LazyPagingItems<ContactItem>? = null,
  pickerSearchQuery: String = "",
  onPickerSearchQueryChange: (String) -> Unit = {},
  hideCallDetailsPref: Boolean,
  onToggleHideCallDetailsPref: (Boolean) -> Unit,
  onCreateVaultContact: (name: String, number: String, note: String, hideCalls: Boolean) -> Unit,
  onMoveContactToPrivate: (ContactItem) -> Unit,
  onToggleContactCallHiding: (PrivateContactDecrypted, Boolean) -> Unit,
  onRemovePrivate: (String) -> Unit,
  onCall: (String, String?) -> Unit,
  onSendSms: (String) -> Unit,
  onOpenAppLockSettings: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showAddVaultDialog by remember { mutableStateOf(false) }
  var showMoveExistingPicker by remember { mutableStateOf(false) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = {
      TopAppBar(
        title = { Text("Private Contacts") },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("private_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
          }
        },
        actions = {
          IconButton(onClick = { showMoveExistingPicker = true }) {
            Icon(Icons.Rounded.PersonAdd, contentDescription = "Move existing contact to Private")
          }
          IconButton(onClick = onOpenAppLockSettings) {
            Icon(Icons.Rounded.Lock, contentDescription = "App Lock settings")
          }
        },
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = { showAddVaultDialog = true },
        modifier = Modifier.testTag("add_vault_contact_fab"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = "Add Vault-only Private Contact")
      }
    },
  ) { innerPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp)) {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.VisibilityOff, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("AES-256 Encrypted Private Vault", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
          }
          Text(
            text =
              "Private contacts are hidden from A-Dailer lists, Favorites, Speed Dial, T9, notifications, and widgets. Android keeps Google-synced contacts intact unless you create a Vault-only contact.",
            style = MaterialTheme.typography.bodySmall,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Mask private calls in Recents & Stats when locked", style = MaterialTheme.typography.bodySmall)
            Switch(checked = hideCallDetailsPref, onCheckedChange = onToggleHideCallDetailsPref)
          }
        }
      }

      if (privateContacts.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Shield, null, modifier = Modifier.size(54.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
            Text("No Private Contacts Yet", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "Create a Vault-only private contact (+) or move an existing contact into the encrypted vault.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Button(onClick = { showAddVaultDialog = true }) { Text("New Vault Contact") }
              OutlinedButton(onClick = { showMoveExistingPicker = true }) { Text("Hide Existing") }
            }
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          contentPadding = PaddingValues(bottom = 88.dp),
        ) {
          items(privateContacts, key = { it.contactId }) { item ->
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  ContactAvatar(name = item.displayName, photoUri = item.photoUri, size = 44.dp)
                  Spacer(Modifier.width(12.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(item.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(PhoneNumberUtilsEx.formatDisplayNumber(item.phoneNumber), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                      text = if (item.isVaultOnly) "Vault-only (Not in device/Google contacts)" else "Linked device contact (Hidden in A-Dailer)",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                  IconButton(onClick = { onSendSms(item.phoneNumber) }) {
                    Icon(Icons.AutoMirrored.Rounded.Message, contentDescription = "Message", tint = MaterialTheme.colorScheme.primary)
                  }
                  IconButton(onClick = { onCall(item.phoneNumber, item.displayName) }) {
                    Icon(Icons.Rounded.Call, contentDescription = "Call", tint = LocalADailerColors.current.callGreen)
                  }
                  IconButton(onClick = { onRemovePrivate(item.contactId) }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Remove from Private Vault", tint = MaterialTheme.colorScheme.error)
                  }
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text("Hide caller identity in logs", style = MaterialTheme.typography.bodySmall)
                  Switch(
                    checked = item.hideCallDetailsInApp,
                    onCheckedChange = { onToggleContactCallHiding(item, it) },
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showAddVaultDialog) {
    var name by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showAddVaultDialog = false },
      title = { Text("New Vault-Only Private Contact") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(
            value = number,
            onValueChange = { number = it },
            label = { Text("Phone Number") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Private Note (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
      },
      confirmButton = {
        Button(
          enabled = name.isNotBlank() && number.any { it.isDigit() },
          onClick = {
            onCreateVaultContact(name, number, note, true)
            showAddVaultDialog = false
          },
        ) { Text("Save to Vault") }
      },
      dismissButton = { TextButton(onClick = { showAddVaultDialog = false }) { Text("Cancel") } },
    )
  }

  if (showMoveExistingPicker) {
    ExistingContactPickerDialog(
      contacts = availablePublicContacts,
      pagedPickerContacts = pagedPickerContacts,
      pickerSearchQuery = pickerSearchQuery,
      onPickerSearchQueryChange = onPickerSearchQueryChange,
      title = "Move Contact to Private Vault",
      onPick = { c ->
        onMoveContactToPrivate(c)
        if (pagedPickerContacts != null) onPickerSearchQueryChange("")
        showMoveExistingPicker = false
      },
      onDismiss = {
        if (pagedPickerContacts != null) onPickerSearchQueryChange("")
        showMoveExistingPicker = false
      },
    )
  }
}
