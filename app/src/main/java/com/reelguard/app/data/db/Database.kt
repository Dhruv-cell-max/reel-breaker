package com.reelguard.app.data.db

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "days")
data class DayEntity(
    @PrimaryKey val epochDay: Long,
    val usedMillis: Long,
    val allowanceMillis: Long,
    val warned80: Boolean,
    val warned95: Boolean,
    val limitReachedAt: Long?,
    val protectionSeen: Boolean,
    val blockedAttempts: Int,
)

@Entity(tableName = "sessions", indices = [Index("epochDay")])
data class SessionEntity(
    @PrimaryKey val startedAt: Long,
    val epochDay: Long,
    val durationMillis: Long,
)

@Entity(tableName = "allowance_changes")
data class AllowanceChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val atMillis: Long,
    val epochDay: Long,
    val fromMinutes: Int?,
    val toMinutes: Int,
    val type: String,
    val effectiveEpochDay: Long,
)

@Entity(tableName = "increase_attempts")
data class IncreaseAttemptEntity(
    @PrimaryKey val atMillis: Long,
    val epochDay: Long,
    val requestedMinutes: Int,
    val outcome: String,
)

@Dao
interface ReelGuardDao {
    @Query("SELECT * FROM days")
    suspend fun allDays(): List<DayEntity>

    @Query("SELECT * FROM days ORDER BY epochDay DESC")
    fun observeDays(): Flow<List<DayEntity>>

    @Upsert
    suspend fun upsertDay(day: DayEntity)

    @Upsert
    suspend fun upsertSession(session: SessionEntity)

    @Query("SELECT * FROM sessions WHERE durationMillis > 0 ORDER BY startedAt DESC")
    fun observeSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE durationMillis > 0 ORDER BY startedAt DESC")
    suspend fun allSessions(): List<SessionEntity>

    @Insert
    suspend fun insertChange(change: AllowanceChangeEntity)

    @Query("SELECT * FROM allowance_changes ORDER BY atMillis DESC")
    fun observeChanges(): Flow<List<AllowanceChangeEntity>>

    @Query("SELECT * FROM allowance_changes ORDER BY atMillis DESC")
    suspend fun allChanges(): List<AllowanceChangeEntity>

    @Upsert
    suspend fun upsertAttempt(attempt: IncreaseAttemptEntity)

    @Query("SELECT * FROM increase_attempts ORDER BY atMillis DESC")
    fun observeAttempts(): Flow<List<IncreaseAttemptEntity>>

    @Query("SELECT * FROM increase_attempts ORDER BY atMillis DESC")
    suspend fun allAttempts(): List<IncreaseAttemptEntity>

    @Query("DELETE FROM days WHERE epochDay != :keepEpochDay")
    suspend fun deleteDaysExcept(keepEpochDay: Long)

    @Query("DELETE FROM sessions")
    suspend fun deleteSessions()

    @Query("DELETE FROM allowance_changes")
    suspend fun deleteChanges()

    @Query("DELETE FROM increase_attempts")
    suspend fun deleteAttempts()
}

@Database(
    entities = [DayEntity::class, SessionEntity::class, AllowanceChangeEntity::class, IncreaseAttemptEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class ReelGuardDatabase : RoomDatabase() {
    abstract fun dao(): ReelGuardDao

    companion object {
        const val NAME = "reelguard.db"
    }
}
