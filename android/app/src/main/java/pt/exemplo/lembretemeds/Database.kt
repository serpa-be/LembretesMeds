package pt.exemplo.lembretemeds

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MedicationDao {
    @Query("SELECT * FROM medications ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<Medication>>

    @Query("SELECT * FROM medications")
    suspend fun getAll(): List<Medication>

    @Query("SELECT * FROM medications WHERE id = :id")
    suspend fun getById(id: Long): Medication?

    @Insert
    suspend fun insert(m: Medication): Long

    @Update
    suspend fun update(m: Medication)

    @Delete
    suspend fun delete(m: Medication)
}

@Dao
interface DoseLogDao {
    @Query("SELECT * FROM dose_logs WHERE scheduledAt >= :since ORDER BY scheduledAt DESC")
    fun observeSince(since: Long): Flow<List<DoseLog>>

    @Query("SELECT * FROM dose_logs WHERE medicationId = :medId AND scheduledAt = :at LIMIT 1")
    suspend fun find(medId: Long, at: Long): DoseLog?

    @Query("SELECT * FROM dose_logs WHERE medicationId = :medId AND scheduledAt >= :since")
    suspend fun forMedSince(medId: Long, since: Long): List<DoseLog>

    @Query("SELECT * FROM dose_logs WHERE scheduledAt >= :now AND status IN ('taken', 'skipped')")
    suspend fun futureHandled(now: Long): List<DoseLog>

    @Query("SELECT * FROM dose_logs WHERE status = 'snoozed'")
    suspend fun snoozed(): List<DoseLog>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(log: DoseLog): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(logs: List<DoseLog>)

    @Update
    suspend fun update(log: DoseLog)

    @Delete
    suspend fun delete(log: DoseLog)
}

@Database(entities = [Medication::class, DoseLog::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun medicationDao(): MedicationDao
    abstract fun doseLogDao(): DoseLogDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(ctx: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    ctx.applicationContext, AppDatabase::class.java, "lembretemeds.db"
                ).build().also { instance = it }
            }
    }
}
