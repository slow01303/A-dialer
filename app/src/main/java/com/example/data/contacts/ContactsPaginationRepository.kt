package com.example.data.contacts

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import android.util.LruCache
import androidx.core.content.ContextCompat
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.example.domain.model.ContactItem
import com.example.domain.model.ContactSortOrder
import com.example.domain.model.ContactSourceFilter
import com.example.domain.model.ContactsLoadingSummary
import com.example.domain.model.DuplicateContactGroup
import com.example.domain.model.GoogleAccountInfo
import com.example.domain.model.PhoneNumberEntry
import com.example.domain.model.T9SearchResult
import com.example.util.PhoneNumberUtilsEx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.Locale
import kotlin.coroutines.coroutineContext

data class AccountScopeKey(
  val sourceFilter: ContactSourceFilter,
  val selectedGoogleAccounts: Set<String>,
  val sortOrder: ContactSortOrder,
) {
  val normalizedAccounts: Set<String> =
    selectedGoogleAccounts.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }.toSet()

  fun displayLabel(): String =
    when {
      sourceFilter == ContactSourceFilter.ALL_CONTACTS -> "All Accounts"
      selectedGoogleAccounts.isEmpty() -> "No Google account selected"
      selectedGoogleAccounts.size == 1 -> selectedGoogleAccounts.first()
      else -> "${selectedGoogleAccounts.size} Google accounts"
    }
}

data class IndexedContactStub(
  val id: String,
  val displayName: String,
  val usageCount: Int = 0,
  val lastUsedMillis: Long = 0L,
)

private data class NumberUsageMetrics(
  var callCount: Int = 0,
  var lastCalledMillis: Long = 0L,
)

private data class UsageSnapshot(
  val byNormalized: Map<String, NumberUsageMetrics>,
  val byTail10: Map<String, NumberUsageMetrics>,
  val latestCallTimestamp: Long,
  val totalCallRows: Int,
) {
  fun metricsForNumber(rawOrNorm: String): Pair<Int, Long> {
    val norm = PhoneNumberUtilsEx.normalize(rawOrNorm)
    if (norm.isEmpty()) return 0 to 0L
    val digits = norm.filter { it.isDigit() }
    if (digits.length >= 7) {
      val tail = digits.takeLast(minOf(10, digits.length))
      byTail10[tail]?.let { return it.callCount to it.lastCalledMillis }
    }
    return byNormalized[norm]?.let { it.callCount to it.lastCalledMillis } ?: (0 to 0L)
  }
}

private class MutableStubAccumulator(
  val id: String,
  var displayName: String,
  var usageCount: Int = 0,
  var lastUsedMillis: Long = 0L,
  var seenFirstKey: String? = null,
  var extraSeenKeys: HashSet<String>? = null,
) {
  fun markKeySeen(key: String): Boolean {
    val first = seenFirstKey
    if (first == null) {
      seenFirstKey = key
      return true
    }
    if (first == key) return false
    val set = extraSeenKeys ?: HashSet<String>(4).also { extraSeenKeys = it }
    return set.add(key)
  }
}

private data class CachedAccountIndex(
  val stubs: List<IndexedContactStub>,
  val createdAtMillis: Long,
)

private data class T9PhoneEntry(
  val rawNumber: String,
  val normalizedNumber: String,
  val digitOnlyNumber: String,
)

private data class T9ContactStub(
  val id: String,
  val displayName: String,
  val primaryNumber: String,
  val photoUri: String?,
  val isStarred: Boolean,
  val usageCount: Int,
  val t9NameDigits: String,
  val indexedCharPositions: IntArray,
  val phones: List<T9PhoneEntry>,
)

/**
 * High-performance paged & cached Contacts Provider repository designed for 15,000+ contacts.
 *
 * - Never loads 15,000+ full ContactItem objects + photos + labels at once.
 * - Caches lightweight sorted ID stubs per account selection key (instant back-switching).
 * - Hydrates ONLY the active Paging 3 page (60 contacts) using 3 small batch queries (no N+1).
 * - Observes Contacts Provider via ContentObserver (no polling) and invalidates cache + paging cleanly.
 * - Supports debounced multi-field search (full/first/last name, phone, email, company) and fast T9.
 */
class ContactsPaginationRepository(private val context: Context) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val indexMutex = Mutex()
  private val t9Mutex = Mutex()
  private val usageMutex = Mutex()

  private val accountIndexCache = LruCache<String, CachedAccountIndex>(8)
  private val t9IndexCache = LruCache<String, List<T9ContactStub>>(4)

  @Volatile private var cachedUsageSnapshot: UsageSnapshot? = null

  private val activePagingSources =
    Collections.synchronizedList(mutableListOf<WeakReference<ContactsPagingSource>>())

  private val _contactsRevision = MutableStateFlow(0L)
  val contactsRevision: StateFlow<Long> = _contactsRevision.asStateFlow()

  private val _loadingSummary = MutableStateFlow(ContactsLoadingSummary())
  val loadingSummary: StateFlow<ContactsLoadingSummary> = _loadingSummary.asStateFlow()

  private var observerJob: Job? = null
  private var callLogObserverJob: Job? = null
  private var observerRegistered = false
  private var callLogObserverRegistered = false

  private val contentObserver =
    object : ContentObserver(Handler(Looper.getMainLooper())) {
      override fun onChange(selfChange: Boolean) {
        onChange(selfChange, null)
      }

      override fun onChange(selfChange: Boolean, uri: Uri?) {
        scheduleObserverInvalidation()
      }
    }

  private val callLogObserver =
    object : ContentObserver(Handler(Looper.getMainLooper())) {
      override fun onChange(selfChange: Boolean) {
        onChange(selfChange, null)
      }

      override fun onChange(selfChange: Boolean, uri: Uri?) {
        scheduleCallLogObserverInvalidation()
      }
    }

  init {
    ensureContactsObserverRegistered()
    ensureCallLogObserverRegistered()
  }

  fun ensureContactsObserverRegistered() {
    if (observerRegistered || !hasReadContactsPermission()) return
    runCatching {
      context.contentResolver.registerContentObserver(
        ContactsContract.Contacts.CONTENT_URI,
        true,
        contentObserver,
      )
      context.contentResolver.registerContentObserver(
        ContactsContract.RawContacts.CONTENT_URI,
        true,
        contentObserver,
      )
      observerRegistered = true
    }
  }

  fun ensureCallLogObserverRegistered() {
    if (callLogObserverRegistered || !hasReadCallLogPermission()) return
    runCatching {
      context.contentResolver.registerContentObserver(
        CallLog.Calls.CONTENT_URI,
        true,
        callLogObserver,
      )
      callLogObserverRegistered = true
    }
  }

  private fun scheduleObserverInvalidation() {
    observerJob?.cancel()
    observerJob =
      scope.launch {
        delay(600L)
        invalidateCacheAndPaging()
      }
  }

  private fun scheduleCallLogObserverInvalidation() {
    callLogObserverJob?.cancel()
    callLogObserverJob =
      scope.launch {
        delay(500L)
        invalidateUsageRankingAndPaging()
      }
  }

  fun invalidateUsageRankingAndPaging() {
    cachedUsageSnapshot = null
    accountIndexCache.evictAll()
    _contactsRevision.value = _contactsRevision.value + 1L
    notifyPagingSourcesInvalidated()
  }

  fun invalidateCacheAndPaging() {
    cachedUsageSnapshot = null
    accountIndexCache.evictAll()
    t9IndexCache.evictAll()
    _contactsRevision.value = _contactsRevision.value + 1L
    notifyPagingSourcesInvalidated()
  }

  private fun notifyPagingSourcesInvalidated() {
    val snapshot =
      synchronized(activePagingSources) {
        val refs = ArrayList<ContactsPagingSource>(activePagingSources.size)
        val iter = activePagingSources.iterator()
        while (iter.hasNext()) {
          val ps = iter.next().get()
          if (ps == null) {
            iter.remove()
          } else {
            refs.add(ps)
          }
        }
        refs
      }
    for (ps in snapshot) {
      ps.invalidate()
    }
  }

  fun hasReadContactsPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
      PackageManager.PERMISSION_GRANTED

  fun hasReadCallLogPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) ==
      PackageManager.PERMISSION_GRANTED

  fun createContactsPagerFlow(
    accountScope: AccountScopeKey,
    privateContactIds: Set<String>,
    searchQuery: String,
    publishSummary: Boolean = true,
    pageSize: Int = DEFAULT_PAGE_SIZE,
  ): Flow<PagingData<ContactItem>> {
    if (publishSummary) {
      _loadingSummary.value =
        ContactsLoadingSummary(
          isLoading = true,
          activeAccountLabel = accountScope.displayLabel(),
          totalAvailableCount = _loadingSummary.value.totalAvailableCount,
          loadedCount = 0,
          isFromCache = isAccountCached(accountScope),
          errorMessage = null,
        )
    }

    return Pager(
        config =
          PagingConfig(
            pageSize = pageSize,
            initialLoadSize = pageSize,
            prefetchDistance = PREFETCH_DISTANCE,
            enablePlaceholders = false,
          ),
        pagingSourceFactory = {
          ContactsPagingSource(
              repo = this,
              accountScope = accountScope,
              privateContactIds = privateContactIds,
              searchQuery = searchQuery,
              publishSummary = publishSummary,
            )
            .also { source ->
              synchronized(activePagingSources) {
                activePagingSources.removeAll { it.get() == null }
                activePagingSources.add(WeakReference(source))
              }
            }
        },
      )
      .flow
  }

  fun isAccountCached(accountScope: AccountScopeKey): Boolean {
    return accountIndexCache.get(cacheKeyFor(accountScope)) != null
  }

  private fun cacheKeyFor(accountScope: AccountScopeKey): String {
    val accts = accountScope.normalizedAccounts.sorted().joinToString(",")
    return "${accountScope.sourceFilter.name}|${accountScope.sortOrder.name}|$accts"
  }

  @SuppressLint("MissingPermission")
  internal suspend fun getOrBuildAccountIndex(
    accountScope: AccountScopeKey,
  ): Pair<List<IndexedContactStub>, Boolean> =
    withContext(Dispatchers.IO) {
      if (!hasReadContactsPermission()) return@withContext emptyList<IndexedContactStub>() to false
      ensureContactsObserverRegistered()
      if (
        accountScope.sourceFilter == ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS &&
          accountScope.normalizedAccounts.isEmpty()
      ) {
        return@withContext emptyList<IndexedContactStub>() to true
      }

      val key = cacheKeyFor(accountScope)
      accountIndexCache.get(key)?.let { cached ->
        return@withContext cached.stubs to true
      }

      indexMutex.withLock {
        coroutineContext.ensureActive()
        accountIndexCache.get(key)?.let { cached ->
          return@withLock cached.stubs to true
        }

        val matchingContactIds: Set<String>? =
          if (accountScope.sourceFilter == ContactSourceFilter.SELECTED_GOOGLE_ACCOUNTS) {
            queryContactIdsForGoogleAccounts(accountScope.normalizedAccounts)
          } else {
            null
          }

        if (matchingContactIds != null && matchingContactIds.isEmpty()) {
          // Do not cache empty results so transient sync/permission timing never hides contacts.
          return@withLock emptyList<IndexedContactStub>() to false
        }

        val isMostUsed = accountScope.sortOrder == ContactSortOrder.MOST_USED
        val usageSnapshot = if (isMostUsed) getOrBuildUsageSnapshot() else null
        val timesContactedMap = if (isMostUsed) queryContactsTimesContacted() else emptyMap()

        val accumulators = LinkedHashMap<String, MutableStubAccumulator>(512)
        val phoneProjection =
          if (isMostUsed) {
            arrayOf(
              ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
              ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
              ContactsContract.CommonDataKinds.Phone.NUMBER,
              ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
            )
          } else {
            arrayOf(
              ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
              ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
            )
          }

        var primaryQuerySucceeded = false
        try {
          context.contentResolver
            .query(
              ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
              phoneProjection,
              null,
              null,
              "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC",
            )
            ?.use { cursor ->
              primaryQuerySucceeded = true
              val idIdx =
                cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
              val nameIdx =
                cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
              val numIdx =
                if (isMostUsed) {
                  cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                } else {
                  -1
                }
              val normNumIdx =
                if (isMostUsed) {
                  cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                } else {
                  -1
                }
              var rowCounter = 0
              while (cursor.moveToNext()) {
                if ((++rowCounter and 255) == 0) {
                  coroutineContext.ensureActive()
                }
                val cid = if (idIdx >= 0) cursor.getString(idIdx) else null
                if (cid.isNullOrBlank()) continue
                if (matchingContactIds != null && cid !in matchingContactIds) continue
                val acc =
                  accumulators.getOrPut(cid) {
                    val displayName =
                      if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: "Unknown"
                      } else {
                        "Unknown"
                      }
                    MutableStubAccumulator(id = cid, displayName = displayName)
                  }
                if (isMostUsed && usageSnapshot != null) {
                  val rawNum =
                    (if (numIdx >= 0) cursor.getString(numIdx)?.trim() else null)
                      .takeIf { !it.isNullOrBlank() }
                      ?: (if (normNumIdx >= 0) cursor.getString(normNumIdx)?.trim() else null)
                      .orEmpty()
                  if (rawNum.isNotEmpty()) {
                    val norm = PhoneNumberUtilsEx.normalize(rawNum)
                    if (norm.isNotEmpty()) {
                      val digits = norm.filter { it.isDigit() }
                      val dedupKey =
                        if (digits.length >= 7) digits.takeLast(minOf(10, digits.length)) else norm
                      if (acc.markKeySeen(dedupKey)) {
                        val (numCount, numLast) = usageSnapshot.metricsForNumber(norm)
                        if (numCount > 0) {
                          acc.usageCount += numCount
                          if (numLast > acc.lastUsedMillis) {
                            acc.lastUsedMillis = numLast
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
          throw ce
        } catch (_: Throwable) {
          // Continue to Data.CONTENT_URI recovery scan below.
        }

        // Recovery scan: some OEM ROMs hide mail/synced contacts from Phone.CONTENT_URI
        // (e.g. via IN_VISIBLE_GROUP) while keeping them in ContactsContract.Data.CONTENT_URI.
        try {
          val recoverySelection = "${ContactsContract.Data.MIMETYPE} IN (?,?,?)"
          val recoveryArgs =
            arrayOf(
              ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
              GoogleAccountInfo.WHATSAPP_PROFILE_MIME,
              GoogleAccountInfo.WHATSAPP_VOIP_CALL_MIME,
            )
          context.contentResolver
            .query(
              ContactsContract.Data.CONTENT_URI,
              arrayOf(
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.Data.DISPLAY_NAME_PRIMARY,
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1,
                ContactsContract.Data.DATA4,
              ),
              recoverySelection,
              recoveryArgs,
              null,
            )
            ?.use { cursor ->
              primaryQuerySucceeded = true
              val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
              val nameIdx = cursor.getColumnIndex(ContactsContract.Data.DISPLAY_NAME_PRIMARY)
              val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
              val d1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
              val d4Idx = cursor.getColumnIndex(ContactsContract.Data.DATA4)
              var rowCounter = 0
              while (cursor.moveToNext()) {
                if ((++rowCounter and 255) == 0) {
                  coroutineContext.ensureActive()
                }
                val cid = if (idIdx >= 0) cursor.getString(idIdx) else null
                if (cid.isNullOrBlank()) continue
                if (matchingContactIds != null && cid !in matchingContactIds) continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                val d1 = if (d1Idx >= 0) cursor.getString(d1Idx)?.trim().orEmpty() else ""
                val d4 = if (d4Idx >= 0) cursor.getString(d4Idx)?.trim().orEmpty() else ""
                val rawNum =
                  when (mime) {
                    ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE ->
                      d1.ifBlank { d4 }
                    GoogleAccountInfo.WHATSAPP_PROFILE_MIME,
                    GoogleAccountInfo.WHATSAPP_VOIP_CALL_MIME ->
                      GoogleAccountInfo.extractPhoneFromWhatsAppJid(d1).orEmpty()
                    else -> ""
                  }
                if (rawNum.isEmpty()) continue
                val displayName =
                  if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: "Unknown"
                  } else {
                    "Unknown"
                  }
                val existing = accumulators[cid]
                val acc =
                  if (existing != null) {
                    if (existing.displayName == "Unknown" && displayName != "Unknown") {
                      existing.displayName = displayName
                    }
                    existing
                  } else {
                    MutableStubAccumulator(id = cid, displayName = displayName).also {
                      accumulators[cid] = it
                    }
                  }
                if (isMostUsed && usageSnapshot != null) {
                  val norm = PhoneNumberUtilsEx.normalize(rawNum)
                  if (norm.isNotEmpty()) {
                    val digits = norm.filter { it.isDigit() }
                    val dedupKey =
                      if (digits.length >= 7) digits.takeLast(minOf(10, digits.length)) else norm
                    if (acc.markKeySeen(dedupKey)) {
                      val (numCount, numLast) = usageSnapshot.metricsForNumber(norm)
                      if (numCount > 0) {
                        acc.usageCount += numCount
                        if (numLast > acc.lastUsedMillis) {
                          acc.lastUsedMillis = numLast
                        }
                      }
                    }
                  }
                }
              }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
          throw ce
        } catch (_: Throwable) {
          if (!primaryQuerySucceeded) {
            return@withLock emptyList<IndexedContactStub>() to false
          }
        }

        if (!primaryQuerySucceeded && accumulators.isEmpty()) {
          return@withLock emptyList<IndexedContactStub>() to false
        }

        coroutineContext.ensureActive()

        val sorted =
          when (accountScope.sortOrder) {
            ContactSortOrder.MOST_USED -> {
              accumulators.values
                .map { acc ->
                  val tc = timesContactedMap[acc.id]
                  val finalCount =
                    if (tc != null) maxOf(acc.usageCount, tc.first) else acc.usageCount
                  val finalLast =
                    if (tc != null) maxOf(acc.lastUsedMillis, tc.second) else acc.lastUsedMillis
                  IndexedContactStub(
                    id = acc.id,
                    displayName = acc.displayName,
                    usageCount = finalCount,
                    lastUsedMillis = finalLast,
                  )
                }
                .sortedWith(
                  Comparator { a, b ->
                    val aUsed = a.usageCount > 0
                    val bUsed = b.usageCount > 0
                    if (aUsed != bUsed) {
                      if (aUsed) -1 else 1
                    } else if (aUsed) {
                      val countCmp = b.usageCount.compareTo(a.usageCount)
                      if (countCmp != 0) countCmp
                      else {
                        val recencyCmp = b.lastUsedMillis.compareTo(a.lastUsedMillis)
                        if (recencyCmp != 0) recencyCmp
                        else {
                          a.displayName
                            .lowercase(Locale.US)
                            .compareTo(b.displayName.lowercase(Locale.US))
                        }
                      }
                    } else {
                      a.displayName
                        .lowercase(Locale.US)
                        .compareTo(b.displayName.lowercase(Locale.US))
                    }
                  }
                )
            }
            ContactSortOrder.FIRST_NAME ->
              accumulators.values
                .map { IndexedContactStub(id = it.id, displayName = it.displayName) }
                .sortedBy { it.displayName.lowercase(Locale.US) }
            ContactSortOrder.LAST_NAME ->
              accumulators.values
                .map { IndexedContactStub(id = it.id, displayName = it.displayName) }
                .sortedBy { stub ->
                  val trimmed = stub.displayName.trim()
                  val lastSpace = trimmed.lastIndexOf(' ')
                  if (lastSpace >= 0 && lastSpace + 1 < trimmed.length) {
                    trimmed.substring(lastSpace + 1).lowercase(Locale.US)
                  } else {
                    trimmed.lowercase(Locale.US)
                  }
                }
          }

        if (sorted.isNotEmpty()) {
          accountIndexCache.put(key, CachedAccountIndex(sorted, System.currentTimeMillis()))
        }
        sorted to false
      }
    }

  /**
   * Checks whether call log count or latest timestamp changed since the cached usage snapshot,
   * refreshing MOST_USED ordering only when actual call history changed.
   */
  @SuppressLint("MissingPermission")
  suspend fun syncCallLogUsageChanges() =
    withContext(Dispatchers.IO) {
      ensureContactsObserverRegistered()
      ensureCallLogObserverRegistered()
      val cached = cachedUsageSnapshot ?: return@withContext
      if (!hasReadCallLogPermission()) return@withContext
      val currentSig =
        runCatching {
          context.contentResolver
            .query(
              CallLog.Calls.CONTENT_URI,
              arrayOf(CallLog.Calls.DATE),
              null,
              null,
              "${CallLog.Calls.DATE} DESC",
            )
            ?.use { cursor ->
              val total = cursor.count.coerceAtMost(MAX_CALL_LOG_SCAN_ROWS)
              val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
              val latest =
                if (dateIdx >= 0 && cursor.moveToFirst()) cursor.getLong(dateIdx) else 0L
              total to latest
            }
        }
          .getOrNull() ?: return@withContext
      if (currentSig.first != cached.totalCallRows || currentSig.second != cached.latestCallTimestamp) {
        invalidateUsageRankingAndPaging()
      }
    }

  @SuppressLint("MissingPermission")
  private suspend fun getOrBuildUsageSnapshot(): UsageSnapshot =
    withContext(Dispatchers.IO) {
      ensureCallLogObserverRegistered()
      cachedUsageSnapshot?.let { return@withContext it }

      usageMutex.withLock {
        coroutineContext.ensureActive()
        cachedUsageSnapshot?.let { return@withLock it }

        if (!hasReadCallLogPermission()) {
          return@withLock UsageSnapshot(emptyMap(), emptyMap(), 0L, 0).also {
            cachedUsageSnapshot = it
          }
        }

        val byNormalized = HashMap<String, NumberUsageMetrics>(256)
        val byTail10 = HashMap<String, NumberUsageMetrics>(256)
        var latestTimestamp = 0L
        var rowCount = 0

        runCatching {
          context.contentResolver
            .query(
              CallLog.Calls.CONTENT_URI,
              arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE),
              null,
              null,
              "${CallLog.Calls.DATE} DESC",
            )
            ?.use { cursor ->
              val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
              val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
              while (cursor.moveToNext() && rowCount < MAX_CALL_LOG_SCAN_ROWS) {
                if ((++rowCount and 255) == 0) {
                  coroutineContext.ensureActive()
                }
                val date = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                if (date > latestTimestamp) latestTimestamp = date
                val rawNum = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                if (rawNum.isEmpty()) continue
                val norm = PhoneNumberUtilsEx.normalize(rawNum)
                if (norm.isEmpty()) continue

                val normMetrics = byNormalized.getOrPut(norm) { NumberUsageMetrics() }
                normMetrics.callCount += 1
                if (date > normMetrics.lastCalledMillis) {
                  normMetrics.lastCalledMillis = date
                }

                val digits = norm.filter { it.isDigit() }
                if (digits.length >= 7) {
                  val tail = digits.takeLast(minOf(10, digits.length))
                  val tailMetrics = byTail10.getOrPut(tail) { NumberUsageMetrics() }
                  tailMetrics.callCount += 1
                  if (date > tailMetrics.lastCalledMillis) {
                    tailMetrics.lastCalledMillis = date
                  }
                }
              }
            }
        }

        UsageSnapshot(
          byNormalized = byNormalized,
          byTail10 = byTail10,
          latestCallTimestamp = latestTimestamp,
          totalCallRows = rowCount,
        ).also { cachedUsageSnapshot = it }
      }
    }

  @Suppress("DEPRECATION")
  @SuppressLint("MissingPermission")
  private fun queryContactsTimesContacted(): Map<String, Pair<Int, Long>> {
    if (!hasReadContactsPermission()) return emptyMap()
    val map = HashMap<String, Pair<Int, Long>>(64)
    runCatching {
      context.contentResolver
        .query(
          ContactsContract.Contacts.CONTENT_URI,
          arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.TIMES_CONTACTED,
            ContactsContract.Contacts.LAST_TIME_CONTACTED,
          ),
          "${ContactsContract.Contacts.TIMES_CONTACTED} > 0",
          null,
          null,
        )
        ?.use { cursor ->
          val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
          val timesIdx = cursor.getColumnIndex(ContactsContract.Contacts.TIMES_CONTACTED)
          val lastIdx = cursor.getColumnIndex(ContactsContract.Contacts.LAST_TIME_CONTACTED)
          while (cursor.moveToNext()) {
            val id = if (idIdx >= 0) cursor.getString(idIdx) else null
            val times = if (timesIdx >= 0) cursor.getInt(timesIdx) else 0
            val last = if (lastIdx >= 0) cursor.getLong(lastIdx) else 0L
            if (!id.isNullOrBlank() && times > 0) {
              map[id] = times to last
            }
          }
        }
    }
    return map
  }

  @SuppressLint("MissingPermission")
  private suspend fun queryContactIdsForGoogleAccounts(
    normalizedAccounts: Set<String>,
  ): Set<String> {
    if (normalizedAccounts.isEmpty()) return emptySet()
    val result = HashSet<String>(512)
    try {
      context.contentResolver
        .query(
          ContactsContract.RawContacts.CONTENT_URI,
          arrayOf(
            ContactsContract.RawContacts.CONTACT_ID,
            ContactsContract.RawContacts.ACCOUNT_TYPE,
            ContactsContract.RawContacts.ACCOUNT_NAME,
          ),
          "${ContactsContract.RawContacts.DELETED} = 0",
          null,
          null,
        )
        ?.use { cursor ->
          val cidIdx = cursor.getColumnIndex(ContactsContract.RawContacts.CONTACT_ID)
          val typeIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
          val acctIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
          var rowCounter = 0
          while (cursor.moveToNext()) {
            if ((++rowCounter and 255) == 0) {
              coroutineContext.ensureActive()
            }
            val cid = if (cidIdx >= 0) cursor.getString(cidIdx)?.trim().orEmpty() else ""
            val acctType = if (typeIdx >= 0) cursor.getString(typeIdx)?.trim().orEmpty() else ""
            val acct =
              if (acctIdx >= 0) cursor.getString(acctIdx)?.trim()?.lowercase(Locale.US).orEmpty()
              else ""
            if (cid.isEmpty() || acct !in normalizedAccounts) continue
            val isGoogleOrMail =
              GoogleAccountInfo.isGoogleOrMailAccountType(acctType) ||
                (GoogleAccountInfo.isEmailLikeAccountName(acct) &&
                  !acctType.contains("whatsapp", ignoreCase = true) &&
                  !acctType.contains("telegram", ignoreCase = true))
            if (isGoogleOrMail) {
              result.add(cid)
            }
          }
        }
    } catch (ce: kotlinx.coroutines.CancellationException) {
      throw ce
    } catch (_: Throwable) {
      return emptySet()
    }
    return result
  }

  /**
   * Searches across ALL 15,000+ contacts in the active account scope by:
   * - Full name, First name, Last name
   * - Phone number & partial/normalized digits
   * - Email address
   * - Company / Organization
   */
  @SuppressLint("MissingPermission")
  internal suspend fun searchContactStubs(
    accountScope: AccountScopeKey,
    privateContactIds: Set<String>,
    query: String,
  ): Pair<List<IndexedContactStub>, Boolean> =
    withContext(Dispatchers.IO) {
      val (baseStubs, fromCache) = getOrBuildAccountIndex(accountScope)
      val trimmed = query.trim()
      if (trimmed.isEmpty()) {
        val visible =
          if (privateContactIds.isEmpty()) baseStubs
          else baseStubs.filterNot { it.id in privateContactIds }
        return@withContext visible to fromCache
      }

      if (baseStubs.isEmpty()) return@withContext emptyList<IndexedContactStub>() to fromCache

      val allowedIds = HashSet<String>(baseStubs.size)
      for (stub in baseStubs) {
        if (stub.id !in privateContactIds) {
          allowedIds.add(stub.id)
        }
      }
      if (allowedIds.isEmpty()) return@withContext emptyList<IndexedContactStub>() to fromCache

      val matchedIds = HashSet<String>(128)
      val lowerQuery = trimmed.lowercase(Locale.US)
      val queryDigits = trimmed.filter { it.isDigit() }

      // 1. Direct display-name match against cached stubs (instant, no DB overhead)
      for (stub in baseStubs) {
        if (stub.id in allowedIds && stub.displayName.lowercase(Locale.US).contains(lowerQuery)) {
          matchedIds.add(stub.id)
        }
      }

      coroutineContext.ensureActive()

      // 2. Provider SQL query for First Name, Last Name, Full Name, Email, and Company
      val likeArg = "%$trimmed%"
      try {
        val selection =
          "(${ContactsContract.Data.MIMETYPE} = ? AND (" +
            "${ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME} LIKE ? OR " +
            "${ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME} LIKE ? OR " +
            "${ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME} LIKE ?)) OR " +
            "(${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.Email.ADDRESS} LIKE ?) OR " +
            "(${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.Organization.COMPANY} LIKE ?)"
        val args =
          arrayOf(
            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
            likeArg,
            likeArg,
            likeArg,
            ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
            likeArg,
            ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
            likeArg,
          )
        context.contentResolver
          .query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.CONTACT_ID),
            selection,
            args,
            null,
          )
          ?.use { cursor ->
            val cidIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
            var count = 0
            while (cursor.moveToNext()) {
              if ((++count and 255) == 0) coroutineContext.ensureActive()
              val cid = if (cidIdx >= 0) cursor.getString(cidIdx) else null
              if (cid != null && cid in allowedIds) {
                matchedIds.add(cid)
              }
            }
          }
      } catch (_: Throwable) {
        // Ignore if provider rejects complex OR/LIKE and fall back gracefully
      }

      coroutineContext.ensureActive()

      // 3. Phone number & partial/normalized digit matching
      if (queryDigits.isNotEmpty() || trimmed.any { it == '+' || it == '*' || it == '#' }) {
        val normalizedQuery = PhoneNumberUtilsEx.normalize(trimmed)
        try {
          context.contentResolver
            .query(
              ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
              arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
              ),
              null,
              null,
              null,
            )
            ?.use { cursor ->
              val cidIdx =
                cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
              val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
              val normNumIdx =
                cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
              var count = 0
              while (cursor.moveToNext()) {
                if ((++count and 255) == 0) coroutineContext.ensureActive()
                val cid = if (cidIdx >= 0) cursor.getString(cidIdx) else null
                if (cid == null || cid !in allowedIds || cid in matchedIds) continue
                val rawNum =
                  (if (numIdx >= 0) cursor.getString(numIdx)?.trim() else null)
                    .takeIf { !it.isNullOrBlank() }
                    ?: (if (normNumIdx >= 0) cursor.getString(normNumIdx)?.trim() else null)
                    .orEmpty()
                if (rawNum.isEmpty()) continue
                val normNum = PhoneNumberUtilsEx.normalize(rawNum)
                val digitNum = normNum.filter { it.isDigit() }
                val matches =
                  rawNum.lowercase(Locale.US).contains(lowerQuery) ||
                    (normalizedQuery.isNotEmpty() && normNum.contains(normalizedQuery)) ||
                    (queryDigits.isNotEmpty() && digitNum.contains(queryDigits))
                if (matches) {
                  matchedIds.add(cid)
                }
              }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
          throw ce
        } catch (_: Throwable) {}
      }

      val orderedMatches = baseStubs.filter { it.id in matchedIds }
      orderedMatches to fromCache
    }

  /**
   * Hydrates ONLY the requested slice of contact IDs (typically 60 contacts per page) using
   * at most 3 small batch queries per chunk — zero N+1 queries and no huge SQL IN clauses.
   */
  @SuppressLint("MissingPermission")
  suspend fun hydrateContactsBatch(
    contactIds: List<String>,
    fallbackNamesById: Map<String, String> = emptyMap(),
    fallbackUsageById: Map<String, Pair<Int, Long>> = emptyMap(),
  ): List<ContactItem> =
    withContext(Dispatchers.IO) {
      if (contactIds.isEmpty() || !hasReadContactsPermission()) return@withContext emptyList()
      val usageSnapshot = getOrBuildUsageSnapshot()
      val uniqueOrderedIds = contactIds.distinct()
      val builders = LinkedHashMap<String, BatchContactBuilder>(uniqueOrderedIds.size)
      for (id in uniqueOrderedIds) {
        builders[id] =
          BatchContactBuilder(
            id = id,
            lookupKey = id,
            displayName = fallbackNamesById[id]?.takeIf { it.isNotBlank() } ?: "Unknown",
          )
      }

      for (chunk in uniqueOrderedIds.chunked(BATCH_SQL_CHUNK_SIZE)) {
        coroutineContext.ensureActive()
        val placeholders = chunk.joinToString(",") { "?" }
        val args = chunk.toTypedArray()

        // Query 1: Aggregate Contacts metadata (photo thumbnail URI, lookup key, starred, ringtone)
        runCatching {
          context.contentResolver
            .query(
              ContactsContract.Contacts.CONTENT_URI,
              arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.LOOKUP_KEY,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                ContactsContract.Contacts.STARRED,
                ContactsContract.Contacts.CUSTOM_RINGTONE,
              ),
              "${ContactsContract.Contacts._ID} IN ($placeholders)",
              args,
              null,
            )
            ?.use { cursor ->
              val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
              val lookupIdx = cursor.getColumnIndex(ContactsContract.Contacts.LOOKUP_KEY)
              val nameIdx =
                cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
              val photoIdx =
                cursor.getColumnIndex(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI)
              val starredIdx = cursor.getColumnIndex(ContactsContract.Contacts.STARRED)
              val ringtoneIdx = cursor.getColumnIndex(ContactsContract.Contacts.CUSTOM_RINGTONE)

              while (cursor.moveToNext()) {
                val id = if (idIdx >= 0) cursor.getString(idIdx) else null
                val b = id?.let { builders[it] } ?: continue
                if (lookupIdx >= 0) {
                  cursor.getString(lookupIdx)?.takeIf { it.isNotBlank() }?.let { b.lookupKey = it }
                }
                if (nameIdx >= 0) {
                  cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { b.displayName = it }
                }
                if (photoIdx >= 0) {
                  cursor.getString(photoIdx)?.takeIf { it.isNotBlank() }?.let { b.photoUri = it }
                }
                if (starredIdx >= 0) {
                  b.isStarred = cursor.getInt(starredIdx) == 1
                }
                if (ringtoneIdx >= 0) {
                  b.customRingtoneUri =
                    cursor.getString(ringtoneIdx)?.takeIf { it.isNotBlank() }
                }
              }
            }
        }

        // Query 2: Data table (Phone, StructuredName, Email, Organization, WhatsApp JID fallback)
        val mimePlaceholders = "?,?,?,?,?,?"
        val dataArgs =
          args +
            arrayOf(
              ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
              ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
              ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
              ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE,
              GoogleAccountInfo.WHATSAPP_PROFILE_MIME,
              GoogleAccountInfo.WHATSAPP_VOIP_CALL_MIME,
            )
        val whatsAppFallbackNumbers = mutableMapOf<String, MutableList<PhoneNumberEntry>>()

        runCatching {
          context.contentResolver
            .query(
              ContactsContract.Data.CONTENT_URI,
              arrayOf(
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1,
                ContactsContract.Data.DATA2,
                ContactsContract.Data.DATA3,
                ContactsContract.Data.DATA4,
              ),
              "${ContactsContract.Data.CONTACT_ID} IN ($placeholders) AND ${ContactsContract.Data.MIMETYPE} IN ($mimePlaceholders)",
              dataArgs,
              null,
            )
            ?.use { cursor ->
              val cidIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
              val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
              val d1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
              val d2Idx = cursor.getColumnIndex(ContactsContract.Data.DATA2)
              val d3Idx = cursor.getColumnIndex(ContactsContract.Data.DATA3)
              val d4Idx = cursor.getColumnIndex(ContactsContract.Data.DATA4)

              while (cursor.moveToNext()) {
                val cid = if (cidIdx >= 0) cursor.getString(cidIdx) else null
                val b = cid?.let { builders[it] } ?: continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                val data1 = if (d1Idx >= 0) cursor.getString(d1Idx)?.trim().orEmpty() else ""
                val data4 = if (d4Idx >= 0) cursor.getString(d4Idx)?.trim().orEmpty() else ""

                when (mime) {
                  ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                    val rawNumber = data1.ifBlank { data4 }
                    if (rawNumber.isNotEmpty()) {
                      val norm = PhoneNumberUtilsEx.normalize(rawNumber)
                      if (b.numbers.none { it.normalizedNumber == norm }) {
                        val phoneType =
                          if (d2Idx >= 0) cursor.getInt(d2Idx)
                          else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                        val customLabel = if (d3Idx >= 0) cursor.getString(d3Idx) else null
                        val label =
                          ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                              context.resources,
                              phoneType,
                              customLabel,
                            )
                            .toString()
                        b.numbers.add(PhoneNumberEntry(rawNumber, norm, label))
                      }
                    }
                  }
                  GoogleAccountInfo.WHATSAPP_PROFILE_MIME,
                  GoogleAccountInfo.WHATSAPP_VOIP_CALL_MIME -> {
                    val extracted = GoogleAccountInfo.extractPhoneFromWhatsAppJid(data1)
                    if (!extracted.isNullOrBlank()) {
                      val norm = PhoneNumberUtilsEx.normalize(extracted)
                      val list = whatsAppFallbackNumbers.getOrPut(cid) { mutableListOf() }
                      if (list.none { it.normalizedNumber == norm }) {
                        list.add(PhoneNumberEntry(extracted, norm, "Mobile"))
                      }
                    }
                  }
                  ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE -> {
                    if (data1.isNotEmpty() && b.displayName == "Unknown") {
                      b.displayName = data1
                    }
                    val given = if (d2Idx >= 0) cursor.getString(d2Idx)?.trim() else null
                    val family = if (d3Idx >= 0) cursor.getString(d3Idx)?.trim() else null
                    if (!given.isNullOrBlank() && b.firstName == null) b.firstName = given
                    if (!family.isNullOrBlank() && b.lastName == null) b.lastName = family
                  }
                  ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE -> {
                    if (data1.isNotEmpty() && b.email == null) b.email = data1
                  }
                  ContactsContract.CommonDataKinds.Organization.CONTENT_ITEM_TYPE -> {
                    if (data1.isNotEmpty() && b.company == null) b.company = data1
                  }
                }
              }
            }
        }

        // Per-contact fallback: query Phone.CONTENT_URI specifically for any contact in this chunk
        // that did not receive a phone number from Data.CONTENT_URI.
        val missingPhoneIds = chunk.filter { builders[it]?.numbers.isNullOrEmpty() }
        if (missingPhoneIds.isNotEmpty()) {
          val missingPlaceholders = missingPhoneIds.joinToString(",") { "?" }
          val missingArgs = missingPhoneIds.toTypedArray()
          runCatching {
            context.contentResolver
              .query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                  ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                  ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                  ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                  ContactsContract.CommonDataKinds.Phone.NUMBER,
                  ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
                  ContactsContract.CommonDataKinds.Phone.TYPE,
                  ContactsContract.CommonDataKinds.Phone.LABEL,
                  ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
                  ContactsContract.CommonDataKinds.Phone.STARRED,
                  ContactsContract.CommonDataKinds.Phone.CUSTOM_RINGTONE,
                ),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} IN ($missingPlaceholders)",
                missingArgs,
                null,
              )
              ?.use { cursor ->
                val cidIdx =
                  cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val lookupIdx =
                  cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY)
                val nameIdx =
                  cursor.getColumnIndex(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY
                  )
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val normNumIdx =
                  cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                val photoIdx =
                  cursor.getColumnIndex(
                    ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
                  )
                val starredIdx =
                  cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
                val ringIdx =
                  cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CUSTOM_RINGTONE)

                while (cursor.moveToNext()) {
                  val cid = if (cidIdx >= 0) cursor.getString(cidIdx) else null
                  val b = cid?.let { builders[it] } ?: continue
                  if (lookupIdx >= 0) {
                    cursor.getString(lookupIdx)?.takeIf { it.isNotBlank() }?.let { b.lookupKey = it }
                  }
                  if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let {
                      if (b.displayName == "Unknown") b.displayName = it
                    }
                  }
                  if (photoIdx >= 0 && b.photoUri == null) {
                    b.photoUri = cursor.getString(photoIdx)?.takeIf { it.isNotBlank() }
                  }
                  if (starredIdx >= 0 && !b.isStarred) {
                    b.isStarred = cursor.getInt(starredIdx) == 1
                  }
                  if (ringIdx >= 0 && b.customRingtoneUri == null) {
                    b.customRingtoneUri = cursor.getString(ringIdx)?.takeIf { it.isNotBlank() }
                  }
                  val rawNumber =
                    (if (numIdx >= 0) cursor.getString(numIdx)?.trim() else null)
                      .takeIf { !it.isNullOrBlank() }
                      ?: (if (normNumIdx >= 0) cursor.getString(normNumIdx)?.trim() else null)
                      .orEmpty()
                  if (rawNumber.isNotEmpty()) {
                    val norm = PhoneNumberUtilsEx.normalize(rawNumber)
                    if (b.numbers.none { it.normalizedNumber == norm }) {
                      val pType =
                        if (typeIdx >= 0) cursor.getInt(typeIdx)
                        else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                      val cLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                      val label =
                        ContactsContract.CommonDataKinds.Phone.getTypeLabel(
                            context.resources,
                            pType,
                            cLabel,
                          )
                          .toString()
                      b.numbers.add(PhoneNumberEntry(rawNumber, norm, label))
                    }
                  }
                }
              }
          }
        }

        // Apply WhatsApp JID numbers only for contacts that still lack any regular Phone row.
        for (cid in missingPhoneIds) {
          val b = builders[cid] ?: continue
          if (b.numbers.isEmpty()) {
            val fallbackList = whatsAppFallbackNumbers[cid]
            if (!fallbackList.isNullOrEmpty()) {
              b.numbers.addAll(fallbackList)
            }
          }
        }

        // Query 3: RawContacts account ownership for this page's IDs
        runCatching {
          context.contentResolver
            .query(
              ContactsContract.RawContacts.CONTENT_URI,
              arrayOf(
                ContactsContract.RawContacts.CONTACT_ID,
                ContactsContract.RawContacts.ACCOUNT_TYPE,
                ContactsContract.RawContacts.ACCOUNT_NAME,
              ),
              "${ContactsContract.RawContacts.DELETED} = 0 AND ${ContactsContract.RawContacts.CONTACT_ID} IN ($placeholders)",
              args,
              null,
            )
            ?.use { cursor ->
              val cidIdx = cursor.getColumnIndex(ContactsContract.RawContacts.CONTACT_ID)
              val typeIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE)
              val nameIdx = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_NAME)
              while (cursor.moveToNext()) {
                val cid = if (cidIdx >= 0) cursor.getString(cidIdx) else null
                val b = cid?.let { builders[it] } ?: continue
                val type = if (typeIdx >= 0) cursor.getString(typeIdx)?.trim().orEmpty() else ""
                val acctName = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                if (acctName.isNotEmpty()) {
                  b.allAccounts.add(acctName)
                  val isGoogleOrMail =
                    GoogleAccountInfo.isGoogleOrMailAccountType(type) ||
                      (GoogleAccountInfo.isEmailLikeAccountName(acctName) &&
                        !type.contains("whatsapp", ignoreCase = true) &&
                        !type.contains("telegram", ignoreCase = true))
                  if (isGoogleOrMail) {
                    b.googleAccounts.add(acctName)
                  }
                }
              }
            }
        }
      }

      uniqueOrderedIds.mapNotNull { id ->
        val b = builders[id] ?: return@mapNotNull null
        if (b.numbers.isEmpty()) return@mapNotNull null

        if (b.numbers.size > 1 && usageSnapshot.byNormalized.isNotEmpty()) {
          val sortedNumbers =
            b.numbers.sortedWith { n1, n2 ->
              val (c1, t1) = usageSnapshot.metricsForNumber(n1.normalizedNumber)
              val (c2, t2) = usageSnapshot.metricsForNumber(n2.normalizedNumber)
              val countCmp = c2.compareTo(c1)
              if (countCmp != 0) countCmp else t2.compareTo(t1)
            }
          b.numbers.clear()
          b.numbers.addAll(sortedNumbers)
        }

        var sumCalls = 0
        var latestCalled = 0L
        if (usageSnapshot.byNormalized.isNotEmpty()) {
          for (entry in b.numbers) {
            val (c, t) = usageSnapshot.metricsForNumber(entry.normalizedNumber)
            if (c > 0) sumCalls += c
            if (t > latestCalled) latestCalled = t
          }
        }
        val fallbackUsage = fallbackUsageById[id]
        val finalCallCount =
          if (fallbackUsage != null) maxOf(sumCalls, fallbackUsage.first) else sumCalls
        val finalLastCalled =
          if (fallbackUsage != null) maxOf(latestCalled, fallbackUsage.second) else latestCalled

        val primary = b.numbers.first().number
        ContactItem(
          id = b.id,
          lookupKey = b.lookupKey,
          displayName = b.displayName,
          primaryNumber = primary,
          allNumbers = b.numbers,
          photoUri = b.photoUri,
          isStarred = b.isStarred,
          googleAccountNames = b.googleAccounts.toSet(),
          allAccountNames = b.allAccounts.toSet(),
          customRingtoneUri = b.customRingtoneUri,
          firstName = b.firstName,
          lastName = b.lastName,
          email = b.email,
          company = b.company,
          callCount = finalCallCount,
          lastCalledMillis = finalLastCalled,
        )
      }
    }

  /**
   * Fast background T9 search across ALL 15,000+ contacts in the active account scope.
   * Uses a compact cached T9 index and hydrates full ContactItem rows ONLY for the top matches.
   */
  @SuppressLint("MissingPermission")
  suspend fun searchT9(
    accountScope: AccountScopeKey,
    privateContactIds: Set<String>,
    queryDigits: String,
    maxResults: Int = 60,
  ): List<T9SearchResult> =
    withContext(Dispatchers.Default) {
      val cleanQuery = queryDigits.filter { it.isDigit() || it == '+' }
      if (cleanQuery.isEmpty() || !hasReadContactsPermission()) return@withContext emptyList()
      val pureDigits = cleanQuery.filter { it.isDigit() }

      val index = getOrBuildT9Index(accountScope)
      if (index.isEmpty()) return@withContext emptyList()

      data class ScoredCandidate(
        val stub: T9ContactStub,
        val matchedNumber: String,
        val score: Int,
        val matchedNameRange: IntRange?,
        val matchedNumberRange: IntRange?,
      )

      val candidates = ArrayList<ScoredCandidate>(minOf(maxResults * 2, 128))
      var rowCount = 0
      for (stub in index) {
        if ((++rowCount and 511) == 0) coroutineContext.ensureActive()
        if (stub.id in privateContactIds) continue

        var bestScore = -1
        var bestNumber = stub.primaryNumber
        var bestNameRange: IntRange? = null
        var bestNumberRange: IntRange? = null

        if (pureDigits.isNotEmpty() && !cleanQuery.startsWith("+")) {
          val matchPos = stub.t9NameDigits.indexOf(pureDigits)
          if (matchPos >= 0 && matchPos + pureDigits.length <= stub.indexedCharPositions.size) {
            val startOrig = stub.indexedCharPositions[matchPos]
            val endOrig = stub.indexedCharPositions[matchPos + pureDigits.length - 1]
            bestNameRange = startOrig..endOrig
            bestScore = (if (matchPos == 0) 100 else 75) + (if (stub.isStarred) 10 else 0)
          }
        }

        for (phone in stub.phones) {
          val idx = phone.normalizedNumber.indexOf(cleanQuery)
          val digitIdx =
            if (idx < 0 && pureDigits.isNotEmpty()) phone.digitOnlyNumber.indexOf(pureDigits)
            else -1
          if (idx >= 0 || digitIdx >= 0) {
            val effectiveIdx = if (idx >= 0) idx else digitIdx
            val candidateScore =
              (if (effectiveIdx == 0) 90 else 60) + (if (stub.isStarred) 10 else 0)
            if (candidateScore > bestScore) {
              bestScore = candidateScore
              bestNumber = phone.rawNumber
              bestNumberRange =
                if (idx >= 0) idx until (idx + cleanQuery.length)
                else digitIdx until (digitIdx + pureDigits.length)
            } else if (bestNumberRange == null) {
              bestNumberRange =
                if (idx >= 0) idx until (idx + cleanQuery.length)
                else digitIdx until (digitIdx + pureDigits.length)
            }
          }
        }

        if (bestScore >= 0) {
          candidates.add(
            ScoredCandidate(
              stub = stub,
              matchedNumber = bestNumber,
              score = bestScore,
              matchedNameRange = bestNameRange,
              matchedNumberRange = bestNumberRange,
            )
          )
        }
      }

      if (candidates.isEmpty()) return@withContext emptyList()

      val top =
        candidates
          .sortedWith(
            compareByDescending<ScoredCandidate> { it.score }
              .thenByDescending { it.stub.usageCount }
              .thenBy { it.stub.displayName }
          )
          .take(maxResults)

      val hydratedById =
        hydrateContactsBatch(
            contactIds = top.map { it.stub.id },
            fallbackNamesById = top.associate { it.stub.id to it.stub.displayName },
          )
          .associateBy { it.id }

      top.mapNotNull { c ->
        val contact = hydratedById[c.stub.id] ?: return@mapNotNull null
        T9SearchResult(
          contact = contact,
          matchedNumber = c.matchedNumber,
          matchScore = c.score,
          matchedNameRange = c.matchedNameRange,
          matchedNumberRange = c.matchedNumberRange,
        )
      }
    }

  @SuppressLint("MissingPermission")
  private suspend fun getOrBuildT9Index(accountScope: AccountScopeKey): List<T9ContactStub> =
    withContext(Dispatchers.IO) {
      val key =
        "${accountScope.sourceFilter.name}|${accountScope.normalizedAccounts.sorted().joinToString(",")}"
      t9IndexCache.get(key)?.let { return@withContext it }

      t9Mutex.withLock {
        coroutineContext.ensureActive()
        t9IndexCache.get(key)?.let { return@withLock it }

        val (accountStubs, _) = getOrBuildAccountIndex(accountScope)
        if (accountStubs.isEmpty()) {
          // Do not cache empty T9 indexes permanently.
          return@withLock emptyList()
        }

        val allowedIds = HashSet<String>(accountStubs.size)
        for (stub in accountStubs) allowedIds.add(stub.id)

        val phonesById = HashMap<String, MutableList<T9PhoneEntry>>(accountStubs.size)
        val starredById = HashMap<String, Boolean>(accountStubs.size / 4)
        val photoById = HashMap<String, String?>(accountStubs.size / 4)

        try {
          context.contentResolver
            .query(
              ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
              arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER,
                ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
                ContactsContract.CommonDataKinds.Phone.STARRED,
              ),
              null,
              null,
              null,
            )
            ?.use { cursor ->
              val idIdx =
                cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
              val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
              val normNumIdx =
                cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
              val photoIdx =
                cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)
              val starIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.STARRED)
              var count = 0
              while (cursor.moveToNext()) {
                if ((++count and 255) == 0) coroutineContext.ensureActive()
                val cid = if (idIdx >= 0) cursor.getString(idIdx) else null
                if (cid == null || cid !in allowedIds) continue
                val rawNum =
                  (if (numIdx >= 0) cursor.getString(numIdx)?.trim() else null)
                    .takeIf { !it.isNullOrBlank() }
                    ?: (if (normNumIdx >= 0) cursor.getString(normNumIdx)?.trim() else null)
                    .orEmpty()
                if (rawNum.isEmpty()) continue
                val norm = PhoneNumberUtilsEx.normalize(rawNum)
                val digits = norm.filter { it.isDigit() }
                val list = phonesById.getOrPut(cid) { mutableListOf() }
                if (list.none { it.normalizedNumber == norm }) {
                  list.add(T9PhoneEntry(rawNum, norm, digits))
                }
                if (starIdx >= 0 && cursor.getInt(starIdx) == 1) {
                  starredById[cid] = true
                }
                if (photoIdx >= 0 && !photoById.containsKey(cid)) {
                  photoById[cid] = cursor.getString(photoIdx)?.takeIf { it.isNotBlank() }
                }
              }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
          throw ce
        } catch (_: Throwable) {
          // Continue to recovery query for missing contacts below.
        }

        // Recover T9 phone entries for contacts hidden from Phone.CONTENT_URI (e.g. mail/WhatsApp).
        val missingForT9 = allowedIds.filter { phonesById[it].isNullOrEmpty() }
        if (missingForT9.isNotEmpty()) {
          val waFallbacks = HashMap<String, MutableList<T9PhoneEntry>>()
          for (chunk in missingForT9.chunked(90)) {
            coroutineContext.ensureActive()
            val placeholders = chunk.joinToString(",") { "?" }
            val queryArgs =
              chunk.toTypedArray() +
                arrayOf(
                  ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                  GoogleAccountInfo.WHATSAPP_PROFILE_MIME,
                  GoogleAccountInfo.WHATSAPP_VOIP_CALL_MIME,
                )
            runCatching {
              context.contentResolver
                .query(
                  ContactsContract.Data.CONTENT_URI,
                  arrayOf(
                    ContactsContract.Data.CONTACT_ID,
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.Data.DATA1,
                    ContactsContract.Data.DATA4,
                  ),
                  "${ContactsContract.Data.CONTACT_ID} IN ($placeholders) AND ${ContactsContract.Data.MIMETYPE} IN (?,?,?)",
                  queryArgs,
                  null,
                )
                ?.use { cursor ->
                  val idIdx = cursor.getColumnIndex(ContactsContract.Data.CONTACT_ID)
                  val mimeIdx = cursor.getColumnIndex(ContactsContract.Data.MIMETYPE)
                  val d1Idx = cursor.getColumnIndex(ContactsContract.Data.DATA1)
                  val d4Idx = cursor.getColumnIndex(ContactsContract.Data.DATA4)
                  while (cursor.moveToNext()) {
                    val cid = if (idIdx >= 0) cursor.getString(idIdx) else null
                    if (cid == null || cid !in allowedIds) continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val d1 = if (d1Idx >= 0) cursor.getString(d1Idx)?.trim().orEmpty() else ""
                    val d4 = if (d4Idx >= 0) cursor.getString(d4Idx)?.trim().orEmpty() else ""
                    when (mime) {
                      ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE -> {
                        val rawNum = d1.ifBlank { d4 }
                        if (rawNum.isEmpty()) continue
                        val norm = PhoneNumberUtilsEx.normalize(rawNum)
                        val digits = norm.filter { it.isDigit() }
                        val list = phonesById.getOrPut(cid) { mutableListOf() }
                        if (list.none { it.normalizedNumber == norm }) {
                          list.add(T9PhoneEntry(rawNum, norm, digits))
                        }
                      }
                      GoogleAccountInfo.WHATSAPP_PROFILE_MIME,
                      GoogleAccountInfo.WHATSAPP_VOIP_CALL_MIME -> {
                        val extracted = GoogleAccountInfo.extractPhoneFromWhatsAppJid(d1) ?: continue
                        val norm = PhoneNumberUtilsEx.normalize(extracted)
                        val digits = norm.filter { it.isDigit() }
                        val list = waFallbacks.getOrPut(cid) { mutableListOf() }
                        if (list.none { it.normalizedNumber == norm }) {
                          list.add(T9PhoneEntry(extracted, norm, digits))
                        }
                      }
                    }
                  }
                }
            }
          }
          for ((cid, list) in waFallbacks) {
            if (phonesById[cid].isNullOrEmpty()) {
              phonesById[cid] = list
            }
          }
        }

        coroutineContext.ensureActive()

        val result =
          accountStubs.mapNotNull { stub ->
            val phones = phonesById[stub.id] ?: return@mapNotNull null
            val positions = ArrayList<Int>(stub.displayName.length)
            val t9Digits =
              buildString(stub.displayName.length) {
                for (i in stub.displayName.indices) {
                  val d = PhoneNumberUtilsEx.charToT9Digit(stub.displayName[i])
                  if (d != null) {
                    positions.add(i)
                    append(d)
                  }
                }
              }
            T9ContactStub(
              id = stub.id,
              displayName = stub.displayName,
              primaryNumber = phones.first().rawNumber,
              photoUri = photoById[stub.id],
              isStarred = starredById[stub.id] == true,
              usageCount = stub.usageCount,
              t9NameDigits = t9Digits,
              indexedCharPositions = positions.toIntArray(),
              phones = phones,
            )
          }

        if (result.isNotEmpty()) {
          t9IndexCache.put(key, result)
        }
        result
      }
    }

  suspend fun loadStarredContacts(
    accountScope: AccountScopeKey,
    privateContactIds: Set<String>,
    limit: Int = 25,
  ): List<ContactItem> =
    withContext(Dispatchers.IO) {
      if (!hasReadContactsPermission()) return@withContext emptyList()
      val (stubs, _) = getOrBuildAccountIndex(accountScope)
      if (stubs.isEmpty()) return@withContext emptyList()
      val allowedIds = stubs.asSequence().map { it.id }.filter { it !in privateContactIds }.toHashSet()
      val starredIds = ArrayList<String>(limit)
      runCatching {
        context.contentResolver
          .query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts._ID),
            "${ContactsContract.Contacts.STARRED} = 1",
            null,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC",
          )
          ?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
            while (cursor.moveToNext() && starredIds.size < limit) {
              val cid = if (idIdx >= 0) cursor.getString(idIdx) else null
              if (cid != null && cid in allowedIds) {
                starredIds.add(cid)
              }
            }
          }
      }
      if (starredIds.isEmpty()) return@withContext emptyList()
      hydrateContactsBatch(starredIds)
    }

  suspend fun loadAllContactsForExport(
    accountScope: AccountScopeKey,
    privateContactIds: Set<String>,
  ): List<ContactItem> =
    withContext(Dispatchers.IO) {
      val (stubs, _) = getOrBuildAccountIndex(accountScope)
      val visible = stubs.filterNot { it.id in privateContactIds }
      if (visible.isEmpty()) return@withContext emptyList()
      val result = ArrayList<ContactItem>(visible.size)
      for (chunk in visible.chunked(BATCH_SQL_CHUNK_SIZE)) {
        coroutineContext.ensureActive()
        result.addAll(
          hydrateContactsBatch(
            contactIds = chunk.map { it.id },
            fallbackNamesById = chunk.associate { it.id to it.displayName },
          )
        )
      }
      result
    }

  @SuppressLint("MissingPermission")
  suspend fun findDuplicateGroups(
    accountScope: AccountScopeKey,
    privateContactIds: Set<String>,
  ): List<DuplicateContactGroup> =
    withContext(Dispatchers.IO) {
      if (!hasReadContactsPermission()) return@withContext emptyList()
      val (stubs, _) = getOrBuildAccountIndex(accountScope)
      if (stubs.isEmpty()) return@withContext emptyList()
      val allowedIds =
        stubs.asSequence().map { it.id }.filter { it !in privateContactIds }.toHashSet()
      if (allowedIds.isEmpty()) return@withContext emptyList()

      val groupsByKey = LinkedHashMap<String, LinkedHashSet<String>>()
      try {
        context.contentResolver
          .query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
              ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
              ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            null,
            null,
            null,
          )
          ?.use { cursor ->
            val cidIdx =
              cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            var rowCount = 0
            while (cursor.moveToNext()) {
              if ((++rowCount and 255) == 0) coroutineContext.ensureActive()
              val cid = if (cidIdx >= 0) cursor.getString(cidIdx) else null
              if (cid == null || cid !in allowedIds) continue
              val raw = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
              val digits = PhoneNumberUtilsEx.normalize(raw).filter { it.isDigit() }
              if (digits.length >= 7) {
                val key = digits.takeLast(10)
                groupsByKey.getOrPut(key) { linkedSetOf() }.add(cid)
              }
            }
          }
      } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
      } catch (_: Throwable) {
        return@withContext emptyList()
      }

      val dupEntries = groupsByKey.entries.filter { it.value.size > 1 }
      if (dupEntries.isEmpty()) return@withContext emptyList()

      val allDupIds = dupEntries.flatMap { it.value }.distinct()
      val allDupIdSet = allDupIds.toHashSet()
      val fallbackNames =
        stubs.asSequence().filter { it.id in allDupIdSet }.associate { it.id to it.displayName }
      val hydratedById = hydrateContactsBatch(allDupIds, fallbackNames).associateBy { it.id }

      dupEntries.mapNotNull { (key, idSet) ->
        val items = idSet.mapNotNull { hydratedById[it] }
        if (items.size > 1) {
          DuplicateContactGroup(
            normalizedNumber = key,
            displayNumber = PhoneNumberUtilsEx.formatDisplayNumber(items.first().primaryNumber),
            contacts = items,
          )
        } else {
          null
        }
      }
    }

  internal fun publishLoadingSummary(summary: ContactsLoadingSummary) {
    _loadingSummary.value = summary
  }

  fun dispose() {
    observerJob?.cancel()
    callLogObserverJob?.cancel()
    if (observerRegistered) {
      runCatching { context.contentResolver.unregisterContentObserver(contentObserver) }
      observerRegistered = false
    }
    if (callLogObserverRegistered) {
      runCatching { context.contentResolver.unregisterContentObserver(callLogObserver) }
      callLogObserverRegistered = false
    }
    scope.cancel()
  }

  private data class BatchContactBuilder(
    val id: String,
    var lookupKey: String,
    var displayName: String,
    var photoUri: String? = null,
    var isStarred: Boolean = false,
    var customRingtoneUri: String? = null,
    var firstName: String? = null,
    var lastName: String? = null,
    var email: String? = null,
    var company: String? = null,
    val numbers: MutableList<PhoneNumberEntry> = mutableListOf(),
    val googleAccounts: LinkedHashSet<String> = linkedSetOf(),
    val allAccounts: LinkedHashSet<String> = linkedSetOf(),
  )

  companion object {
    const val DEFAULT_PAGE_SIZE = 60
    const val PREFETCH_DISTANCE = 20
    private const val BATCH_SQL_CHUNK_SIZE = 100
    private const val MAX_CALL_LOG_SCAN_ROWS = 10_000
  }
}

class ContactsPagingSource(
  private val repo: ContactsPaginationRepository,
  private val accountScope: AccountScopeKey,
  private val privateContactIds: Set<String>,
  private val searchQuery: String,
  private val publishSummary: Boolean = true,
) : PagingSource<Int, ContactItem>() {

  override fun getRefreshKey(state: PagingState<Int, ContactItem>): Int? {
    val anchor = state.anchorPosition ?: return null
    val closestPage = state.closestPageToPosition(anchor) ?: return null
    return closestPage.prevKey ?: 0
  }

  override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ContactItem> {
    val pageSize = params.loadSize.coerceIn(20, 120)

    if (!repo.hasReadContactsPermission()) {
      if (publishSummary) {
        repo.publishLoadingSummary(
          ContactsLoadingSummary(
            isLoading = false,
            activeAccountLabel = accountScope.displayLabel(),
            totalAvailableCount = 0,
            loadedCount = 0,
            isFromCache = false,
            errorMessage = null,
          )
        )
      }
      return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
    }

    return try {
      if (publishSummary && params is LoadParams.Refresh) {
        repo.publishLoadingSummary(
          ContactsLoadingSummary(
            isLoading = true,
            activeAccountLabel = accountScope.displayLabel(),
            totalAvailableCount = repo.loadingSummary.value.totalAvailableCount,
            loadedCount = 0,
            isFromCache = repo.isAccountCached(accountScope),
            errorMessage = null,
          )
        )
      }

      val (orderedStubs, fromCache) =
        if (searchQuery.isBlank()) {
          val (allStubs, cached) = repo.getOrBuildAccountIndex(accountScope)
          val visible =
            if (privateContactIds.isEmpty()) allStubs
            else allStubs.filterNot { it.id in privateContactIds }
          visible to cached
        } else {
          repo.searchContactStubs(accountScope, privateContactIds, searchQuery)
        }

      val totalCount = orderedStubs.size
      if (totalCount == 0) {
        if (publishSummary) {
          repo.publishLoadingSummary(
            ContactsLoadingSummary(
              isLoading = false,
              activeAccountLabel = accountScope.displayLabel(),
              totalAvailableCount = 0,
              loadedCount = 0,
              isFromCache = fromCache,
              errorMessage = null,
            )
          )
        }
        return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
      }

      val frequentCount = orderedStubs.count { it.usageCount > 0 }
      val (startIndex, endIndex) =
        when (params) {
          is LoadParams.Prepend -> {
            val end = params.key.coerceIn(0, totalCount)
            if (end <= 0) {
              return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
            }
            val start = (end - pageSize).coerceAtLeast(0)
            start to end
          }
          is LoadParams.Refresh,
          is LoadParams.Append -> {
            val rawStart = (params.key ?: 0).coerceAtLeast(0)
            val start =
              if (params is LoadParams.Refresh && rawStart >= totalCount) {
                ((totalCount - 1) / pageSize) * pageSize
              } else {
                rawStart
              }
            if (start >= totalCount) {
              if (publishSummary) {
                repo.publishLoadingSummary(
                  ContactsLoadingSummary(
                    isLoading = false,
                    activeAccountLabel = accountScope.displayLabel(),
                    totalAvailableCount = totalCount,
                    loadedCount = totalCount,
                    isFromCache = fromCache,
                    errorMessage = null,
                    frequentCount = frequentCount,
                  )
                )
              }
              return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
            }
            start to minOf(start + pageSize, totalCount)
          }
        }

      val slice = orderedStubs.subList(startIndex, endIndex)
      val fallbackNames = slice.associate { it.id to it.displayName }
      val fallbackUsage = slice.associate { it.id to (it.usageCount to it.lastUsedMillis) }
      val hydrated =
        repo.hydrateContactsBatch(slice.map { it.id }, fallbackNames, fallbackUsage).distinctBy {
          it.id
        }

      if (publishSummary) {
        repo.publishLoadingSummary(
          ContactsLoadingSummary(
            isLoading = false,
            activeAccountLabel = accountScope.displayLabel(),
            totalAvailableCount = totalCount,
            loadedCount = endIndex,
            isFromCache = fromCache,
            errorMessage = null,
            frequentCount = frequentCount,
          )
        )
      }

      LoadResult.Page(
        data = hydrated,
        prevKey = if (startIndex <= 0) null else startIndex,
        nextKey = if (endIndex >= totalCount) null else endIndex,
      )
    } catch (ce: kotlinx.coroutines.CancellationException) {
      throw ce
    } catch (t: Throwable) {
      if (publishSummary) {
        repo.publishLoadingSummary(
          ContactsLoadingSummary(
            isLoading = false,
            activeAccountLabel = accountScope.displayLabel(),
            totalAvailableCount = 0,
            loadedCount = 0,
            isFromCache = false,
            errorMessage = t.message ?: "Unable to load contacts",
          )
        )
      }
      LoadResult.Error(t)
    }
  }
}
