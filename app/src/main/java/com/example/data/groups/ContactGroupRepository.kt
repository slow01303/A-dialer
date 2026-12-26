package com.example.data.groups

import com.example.data.local.ContactGroupEntity
import com.example.data.local.ContactGroupMemberEntity
import com.example.data.local.DialerDao
import com.example.data.local.DialerPreferencesRepository
import com.example.domain.model.CallLogEntry
import com.example.domain.model.ContactItem
import com.example.domain.model.GroupSortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

data class ResolvedGroupMember(
  val member: ContactGroupMemberEntity,
  val liveContact: ContactItem?,
  val displayName: String,
  val phoneNumber: String,
  val photoUri: String?,
  val callCount: Int,
  val isDeletedFromDevice: Boolean,
)

class ContactGroupRepository(
  private val dao: DialerDao,
  private val prefsRepo: DialerPreferencesRepository,
) {
  val groups: Flow<List<ContactGroupEntity>> = dao.observeContactGroups()
  val allMembers: Flow<List<ContactGroupMemberEntity>> = dao.observeAllGroupMembers()

  suspend fun ensureDefaultGroupsSeeded() =
    withContext(Dispatchers.IO) {
      val prefs = prefsRepo.preferencesFlow.first()
      if (prefs.defaultGroupsSeeded) return@withContext
      val existing = dao.getContactGroupsList()
      if (existing.isEmpty()) {
        DEFAULT_GROUPS.forEachIndexed { index, spec ->
          dao.insertContactGroup(
            ContactGroupEntity(
              name = spec.name,
              colorHex = spec.colorHex,
              iconName = spec.iconName,
              isDefault = true,
              sortOrder = index,
            )
          )
        }
      }
      prefsRepo.markDefaultGroupsSeeded()
    }

  suspend fun createGroup(name: String, colorHex: Long, iconName: String): Result<Long> {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Group name cannot be empty."))
    val existing = dao.getContactGroupByName(trimmed)
    if (existing != null) {
      return Result.failure(IllegalStateException("A group named \"$trimmed\" already exists."))
    }
    val nextSort = (dao.getContactGroupsList().maxOfOrNull { it.sortOrder } ?: -1) + 1
    val id =
      dao.insertContactGroup(
        ContactGroupEntity(
          name = trimmed,
          colorHex = colorHex,
          iconName = iconName,
          isDefault = false,
          sortOrder = nextSort,
        )
      )
    return if (id > 0L) Result.success(id)
    else Result.failure(IllegalStateException("Could not create group \"$trimmed\"."))
  }

  suspend fun renameGroup(group: ContactGroupEntity, newName: String, colorHex: Long, iconName: String): Result<Unit> {
    val trimmed = newName.trim()
    if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Group name cannot be empty."))
    val duplicate = dao.getContactGroupByName(trimmed)
    if (duplicate != null && duplicate.id != group.id) {
      return Result.failure(IllegalStateException("A group named \"$trimmed\" already exists."))
    }
    dao.updateContactGroup(group.copy(name = trimmed, colorHex = colorHex, iconName = iconName))
    return Result.success(Unit)
  }

  /** Deletes only the group & membership entries in Room — never deletes Android Contacts. */
  suspend fun deleteGroup(groupId: Long) {
    dao.deleteContactGroup(groupId)
  }

  suspend fun addContactsToGroup(groupId: Long, contacts: List<ContactItem>) {
    if (contacts.isEmpty()) return
    val entities =
      contacts.map { c ->
        ContactGroupMemberEntity(
          groupId = groupId,
          contactId = c.id,
          lookupKey = c.lookupKey,
          cachedDisplayName = c.displayName,
          cachedPhoneNumber = c.primaryNumber,
          cachedPhotoUri = c.photoUri,
        )
      }
    dao.upsertGroupMembers(entities)
  }

  suspend fun removeContactFromGroup(groupId: Long, contactId: String) {
    dao.removeGroupMember(groupId, contactId)
  }

  suspend fun setGroupsForContact(contact: ContactItem, selectedGroupIds: Set<Long>) {
    dao.setContactGroupsForContact(
      contactId = contact.id,
      lookupKey = contact.lookupKey,
      displayName = contact.displayName,
      phoneNumber = contact.primaryNumber,
      photoUri = contact.photoUri,
      selectedGroupIds = selectedGroupIds,
    )
  }

  companion object {
    data class DefaultGroupSpec(val name: String, val colorHex: Long, val iconName: String)

    val GROUP_COLOR_PALETTE =
      listOf(
        0xFF1A73E8L, // Cobalt Blue
        0xFF0D9488L, // Teal
        0xFFD93025L, // Crimson
        0xFF7C3AEDL, // Violet
        0xFFEA580CL, // Amber Orange
        0xFF16A34AL, // Emerald
        0xFFDB2777L, // Rose
        0xFF475569L, // Slate
      )

    val GROUP_ICON_NAMES =
      listOf("family", "friends", "work", "business", "person", "emergency", "star", "group")

    val DEFAULT_GROUPS =
      listOf(
        DefaultGroupSpec("Family", 0xFFDB2777L, "family"),
        DefaultGroupSpec("Friends", 0xFF16A34AL, "friends"),
        DefaultGroupSpec("Office", 0xFF1A73E8L, "work"),
        DefaultGroupSpec("Business", 0xFF7C3AEDL, "business"),
        DefaultGroupSpec("Personal", 0xFF0D9488L, "person"),
        DefaultGroupSpec("Emergency", 0xFFD93025L, "emergency"),
      )

    fun resolveGroupMembers(
      members: List<ContactGroupMemberEntity>,
      contactsById: Map<String, ContactItem>,
      callLog: List<CallLogEntry>,
      sortOrder: GroupSortOrder,
    ): List<ResolvedGroupMember> {
      val callCountByNormalized = mutableMapOf<String, Int>()
      for (entry in callLog) {
        if (entry.normalizedNumber.isNotEmpty()) {
          callCountByNormalized[entry.normalizedNumber] =
            (callCountByNormalized[entry.normalizedNumber] ?: 0) + 1
        }
      }

      val resolved =
        members.map { member ->
          val live = contactsById[member.contactId]
          val name = live?.displayName ?: member.cachedDisplayName.ifBlank { "Deleted Contact" }
          val number = live?.primaryNumber ?: member.cachedPhoneNumber
          val photo = live?.photoUri ?: member.cachedPhotoUri
          val freq =
            live?.allNumbers?.sumOf { callCountByNormalized[it.normalizedNumber] ?: 0 }
              ?: 0
          ResolvedGroupMember(
            member = member,
            liveContact = live,
            displayName = name,
            phoneNumber = number,
            photoUri = photo,
            callCount = freq,
            isDeletedFromDevice = live == null,
          )
        }

      return when (sortOrder) {
        GroupSortOrder.NAME -> resolved.sortedBy { it.displayName.lowercase() }
        GroupSortOrder.RECENTLY_ADDED -> resolved.sortedByDescending { it.member.addedAtMillis }
        GroupSortOrder.FREQUENTLY_CONTACTED ->
          resolved.sortedWith(
            compareByDescending<ResolvedGroupMember> { it.callCount }
              .thenBy { it.displayName.lowercase() }
          )
      }
    }
  }
}
