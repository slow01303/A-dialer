package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.GoogleAccountInfo

@Composable
fun GoogleAccountManagerSection(
  googleAccounts: List<GoogleAccountInfo>,
  selectedAccounts: Set<String>,
  sourceFilter: ContactSourceFilter,
  hasContactsPermission: Boolean,
  onToggleAccount: (String) -> Unit,
  onSelectAll: () -> Unit,
  onDeselectAll: () -> Unit,
  onSourceFilterChange: (ContactSourceFilter) -> Unit,
  onOpenSystemAccountPicker: () -> Unit,
  onRequestContactsPermission: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = sourceFilter == ContactSourceFilter.ALL_CONTACTS,
        onClick = { onSourceFilterChange(ContactSourceFilter.ALL_CONTACTS) },
        label = { Text("All Contacts") },
        modifier = Modifier.testTag("source_filter_all"),
      )
      FilterChip(
        selected = sourceFilter == ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS,
        onClick = { onSourceFilterChange(ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS) },
        label = { Text("Google (${selectedAccounts.size})") },
        modifier = Modifier.testTag("source_filter_google"),
      )
    }

    if (!hasContactsPermission) {
      PermissionPromptCard(
        title = "Contacts Permission Required",
        description =
          "Grant Contacts access so A-Dailer can read Google RawContacts ownership and filter by your selected Gmail accounts.",
        onGrantClick = onRequestContactsPermission,
      )
    }

    if (googleAccounts.isEmpty()) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "No Google accounts detected directly",
            style = MaterialTheme.typography.titleMedium,
          )
          Text(
            text =
              "Due to Android account visibility rules, tap below to choose a Google account via the system account selector.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedButton(
            onClick = onOpenSystemAccountPicker,
            modifier = Modifier.testTag("choose_google_account_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Choose Google Account")
          }
        }
      }
    } else {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${selectedAccounts.size} of ${googleAccounts.size} selected",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          TextButton(
            onClick = onSelectAll,
            modifier = Modifier.testTag("google_accounts_select_all"),
          ) {
            Icon(Icons.Rounded.SelectAll, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Select All")
          }
          TextButton(
            onClick = onDeselectAll,
            modifier = Modifier.testTag("google_accounts_deselect_all"),
          ) {
            Icon(Icons.Rounded.Deselect, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Deselect All")
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        googleAccounts.forEach { account ->
          val isSelected = selectedAccounts.any { it.equals(account.name, ignoreCase = true) }
          Surface(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { onToggleAccount(account.name) }
                .testTag("google_account_row_${account.name}"),
            color =
              if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
              else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(
                checked = isSelected,
                onCheckedChange = { onToggleAccount(account.name) },
              )
              Spacer(Modifier.width(6.dp))
              Icon(
                imageVector = Icons.Rounded.AccountCircle,
                contentDescription = null,
                tint =
                  if (isSelected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
              )
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = account.name,
                  style = MaterialTheme.typography.titleMedium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "${account.contactCount} contacts • Google",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (isSelected) {
                Icon(
                  imageVector = Icons.Rounded.CheckCircle,
                  contentDescription = "Selected",
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }
        }
      }

      Spacer(Modifier.height(2.dp))
      HorizontalDivider()
      OutlinedButton(
        onClick = onOpenSystemAccountPicker,
        modifier = Modifier.fillMaxWidth().testTag("choose_google_account_button"),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Add / Authorize Another Google Account")
      }
    }
  }
}
