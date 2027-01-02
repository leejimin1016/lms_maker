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
) {
    private val lock = Mutex()
    private val current = MutableStateFlow(SyncState())
    val state: StateFlow<SyncState> = current
    private var active: Deferred<SyncPhase>? = null
    private var activeSchool: String? = null
    private var generation = 0L

    suspend fun reset() = lock.withLock { clearSession() }

    private suspend fun clearSession() {
        generation++
        active?.cancel()
        active = null
        activeSchool = null
        current.value = SyncState()
        withContext(NonCancellable) { clearDeadlines() }
    }

    suspend fun refresh(): SyncPhase {
        val request = lock.withLock {
            val base = school()
            if (activeSchool != null && activeSchool != base) clearSession()
            active?.takeUnless { it.isCompleted } ?: run {
                val epoch = generation
                val previous = current.value
                activeSchool = base
                current.value = previous.copy(phase = SyncPhase.RUNNING)
                scope.async(start = CoroutineStart.LAZY) {
                    load(base, epoch, previous)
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

    private suspend fun load(base: String, epoch: Long, previous: SyncState): SyncPhase {
        val result = try {
            check(school() == base)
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
            if (school() != base) {
                current.value = SyncState()
                return@withLock SyncPhase.IDLE
            }
            val next = try {
                val fresh = result.getOrThrow()
                val merged = previous.accept(fresh, Instant.now())
                // The scheduler has its own persisted fallback. Cached UI rows are not fresh evidence.
                updateDeadlines(base, fresh)
                merged
            } catch (e: CancellationException) {
                current.value = previous
                throw e
            } catch (_: LmsAuthException) {
                previous.copy(phase = SyncPhase.EXPIRED)
            } catch (_: Exception) {
                previous.copy(phase = SyncPhase.FAILED)
            }
            if (school() != base) {
                clearDeadlines()
                current.value = SyncState()
            } else {
                current.value = next
            }
            current.value.phase
        }
    }
}
