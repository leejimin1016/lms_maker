package com.together.lmsalert.sync

import com.together.lmsalert.lms.api.LmsAuthException
import com.together.lmsalert.lms.model.LmsFetchResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

/**
 * One instance per application. A UI refresh and a periodic worker await the same request.
 * Only the commit step is serialized with session changes, never the network round trip.
 */
class LmsRepository(
    private val scope: CoroutineScope,
    private val school: () -> String,
    private val fetch: suspend () -> LmsFetchResult,
    private val updateDeadlines: suspend (String, LmsFetchResult) -> Unit,
    private val clearDeadlines: suspend () -> Unit,
    private val snapshots: SnapshotDao? = null,
    private val sessionId: () -> String = { "" },
    private val notifyChanges: (List<AssignmentChange>) -> Unit = {},
    private val noticeAlertsEnabled: () -> Boolean = { true },
    private val notifyNotice: (NoticeAlert) -> Unit = {},
) {
    private val lock = Mutex()
    private val current = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = current
    private var active: Deferred<SyncPhase>? = null
    private var activeKey: Pair<String, String>? = null
    private var generation = 0L

    suspend fun reset() = lock.withLock { clearSession() }

    private suspend fun clearSession() {
        generation++
        active?.cancel()
        active = null
        activeKey = null
        current.value = SyncState()
        withContext(NonCancellable) {
            try {
                snapshots?.clear()
            } finally {
                clearDeadlines()
            }
        }
    }

    private suspend fun readCache(base: String, session: String): SyncState? = try {
        snapshots?.read(base, session)?.restore()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    // A worker or a newer login always wins over a slow offline read.
    suspend fun restoreOffline() {
        val key = school() to sessionId()
        val epoch = lock.withLock {
            if (activeKey != null && activeKey != key) clearSession()
            if (current.value.data != null || active?.isActive == true) return
            activeKey = key
            generation
        }
        val cached = readCache(key.first, key.second) ?: return
        lock.withLock {
            if (epoch == generation && key == (school() to sessionId()) &&
                current.value.data == null && active?.isActive != true
            ) current.value = cached
        }
    }

    suspend fun refresh(): SyncPhase {
        val request = lock.withLock {
            val base = school()
            val key = base to sessionId()
            if (activeKey != null && activeKey != key) clearSession()
            active?.takeUnless { it.isCompleted } ?: run {
                val epoch = generation
                val previous = current.value
                activeKey = key
                current.value = previous.copy(phase = SyncPhase.RUNNING)
                scope.async(start = CoroutineStart.LAZY) {
                    load(base, key.second, epoch, previous)
                }.also {
                    active = it
                    it.start()
                }
            }
        }
        return try {
            request.await()
        } catch (e: CancellationException) {
            // A session reset invalidates the shared task. A cancelled caller must still exit.
            currentCoroutineContext().ensureActive()
            SyncPhase.IDLE
        }
    }

    private suspend fun load(base: String, session: String, epoch: Long, initial: SyncState): SyncPhase {
        fun matches() = school() == base && sessionId() == session
        var previous = initial
        val result = try {
            if (initial.data == null && snapshots != null) {
                val cached = readCache(base, session)
                lock.withLock {
                    if (generation != epoch) return SyncPhase.IDLE
                    if (!matches()) {
                        current.value = SyncState()
                        return SyncPhase.IDLE
                    }
                    if (cached != null) {
                        previous = cached
                        current.value = cached.copy(phase = SyncPhase.RUNNING)
                    }
                }
            }
            check(matches())
            Result.success(fetch())
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                lock.withLock {
                    if (generation == epoch) current.value = previous
                }
            }
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        return lock.withLock {
            if (epoch != generation) return@withLock SyncPhase.IDLE
            if (!matches()) {
                current.value = SyncState()
                return@withLock SyncPhase.IDLE
            }
            val next = try {
                val fresh = result.getOrThrow()
                if (previous.data?.let { it.accountId != fresh.accountId || it.provider != fresh.provider } == true) {
                    previous = SyncState()
                    current.value = SyncState(SyncPhase.RUNNING)
                    snapshots?.clear()
                    clearDeadlines()
                }
                val accepted = previous.accept(fresh, Instant.now())
                val comparison = AssignmentChangeDetector.compare(previous, fresh, checkNotNull(accepted.data))
                val news = compareNotices(previous, fresh)
                val merged = accepted.copy(history = comparison.history, seenNotices = news.seen)
                previous = merged
                val saved = try {
                    snapshots?.save(LmsSnapshot.from(base, session, merged))
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false // Still publish fresh data and schedule reminders, then let the worker retry.
                }
                // Commit the baseline before delivery so a worker retry cannot announce it twice.
                if (saved && matches() && comparison.changes.isNotEmpty()) {
                    try {
                        notifyChanges(comparison.changes)
                    } catch (_: SecurityException) {
                        // Notification permission can be revoked while a sync is running.
                    }
                }
                if (saved && news.added.isNotEmpty() && noticeAlertsEnabled()) {
                    for (notice in news.added) {
                        if (!matches()) break
                        try {
                            notifyNotice(NoticeAlert(noticeToken(base, session, fresh, notice), notice))
                        } catch (_: SecurityException) {
                            break // Revoked notification permission must not interrupt deadline scheduling.
                        }
                    }
                }
                // The scheduler has its own persisted fallback. Cached UI rows are not fresh evidence.
                updateDeadlines(base, fresh)
                if (saved) merged else merged.copy(phase = SyncPhase.FAILED)
            } catch (e: CancellationException) {
                current.value = previous
                throw e
            } catch (_: LmsAuthException) {
                previous.copy(phase = SyncPhase.EXPIRED)
            } catch (_: Exception) {
                previous.copy(phase = SyncPhase.FAILED)
            }
            if (!matches()) {
                clearDeadlines()
                current.value = SyncState()
            } else {
                current.value = next
            }
            current.value.phase
        }
    }
}
