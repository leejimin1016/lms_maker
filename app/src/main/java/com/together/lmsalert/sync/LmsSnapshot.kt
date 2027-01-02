package com.together.lmsalert.sync

import androidx.room.*
import com.together.lmsalert.lms.model.LmsFetchResult
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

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
        val data = json.decodeFromString<LmsFetchResult>(payload)
        require(account == key(data))
        return SyncState(data = data, lastSuccess = lastSuccess?.let(Instant::parse))
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private fun key(data: LmsFetchResult) = "${data.provider.name}:${data.accountId ?: "session"}"

        fun from(school: String, session: String, state: SyncState): LmsSnapshot {
            val data = requireNotNull(state.data)
            return LmsSnapshot(school, session, key(data), json.encodeToString(data), state.lastSuccess?.toString())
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
