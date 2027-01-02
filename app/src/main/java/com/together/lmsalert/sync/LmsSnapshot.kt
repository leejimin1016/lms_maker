package com.together.lmsalert.sync

import androidx.room.*
import com.together.lmsalert.lms.model.LmsFetchResult
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import java.time.Instant

@kotlinx.serialization.Serializable
private data class StoredResult(
    val result: LmsFetchResult,
    val history: AssignmentHistory,
    val seenNotices: Set<String>? = null,
)

// Replace the whole merged result atomically, including successful empty sections.
// Each session has only one active account, even when a provider changes identity.
@Entity(
    tableName = "lms_snapshots",
    primaryKeys = ["school", "session", "account"],
    indices = [Index(value = ["school", "session"], unique = true)],
)
data class LmsSnapshot(
    val school: String,
    val session: String,
    val account: String,
    val payload: String,
    val lastSuccess: String?,
) {
    fun restore(): SyncState {
        val root = json.parseToJsonElement(payload).jsonObject
        // Snapshots saved before change tracking contain the raw LMS result.
        val stored = if ("result" in root) json.decodeFromJsonElement<StoredResult>(root)
            else StoredResult(json.decodeFromJsonElement<LmsFetchResult>(root), AssignmentHistory())
        val data = stored.result
        require(account == key(data))
        return SyncState(
            data = data, history = stored.history, seenNotices = stored.seenNotices,
            lastSuccess = lastSuccess?.let(Instant::parse),
        )
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private fun key(data: LmsFetchResult) = "${data.provider.name}:${data.accountId ?: "session"}"

        fun from(school: String, session: String, state: SyncState): LmsSnapshot {
            val data = requireNotNull(state.data)
            return LmsSnapshot(school, session, key(data), json.encodeToString(StoredResult(data, state.history, state.seenNotices)), state.lastSuccess?.toString())
        }
    }
}

@Dao
interface SnapshotDao {
    @Query("SELECT * FROM lms_snapshots WHERE school = :school AND session = :session LIMIT 1")
    suspend fun read(school: String, session: String): LmsSnapshot?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(snapshot: LmsSnapshot)

    @Query("DELETE FROM lms_snapshots")
    suspend fun clear()
}
