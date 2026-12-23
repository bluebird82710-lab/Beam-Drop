package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "transfer_records")
data class TransferRecordEntity(
    @PrimaryKey val id: String,
    val batchId: String,
    val fileName: String,
    val sourceUri: String? = null,
    val localPath: String? = null,
    val mimeType: String,
    val categoryId: String,
    val direction: String, // "SEND" or "RECEIVE"
    val totalBytes: Long,
    val transferredBytes: Long,
    val status: String, // QUEUED, TRANSFERRING, PAUSED, COMPLETED, FAILED, CANCELLED
    val peerName: String,
    val peerIp: String? = null,
    val peerPort: Int = 45821,
    val peerFingerprint: String = "",
    val sha256Hex: String? = null,
    val speedBytesPerSec: Long = 0L,
    val errorMessage: String? = null,
    val encrypted: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "trusted_peers")
data class TrustedPeerEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val lastIp: String,
    val lastPort: Int,
    val fingerprint: String,
    val lastSeenAt: Long = System.currentTimeMillis()
)

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfer_records ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<TransferRecordEntity>>

    @Query("SELECT * FROM transfer_records WHERE status IN ('QUEUED', 'TRANSFERRING', 'PAUSED', 'FAILED') ORDER BY updatedAt DESC")
    fun observeActiveAndResumable(): Flow<List<TransferRecordEntity>>

    @Query("SELECT * FROM transfer_records WHERE direction = 'RECEIVE' AND status = 'COMPLETED' ORDER BY updatedAt DESC")
    fun observeReceivedCompleted(): Flow<List<TransferRecordEntity>>

    @Query("SELECT * FROM transfer_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TransferRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: TransferRecordEntity)

    @Query(
        """
        UPDATE transfer_records 
        SET transferredBytes = :transferredBytes,
            speedBytesPerSec = :speedBytesPerSec,
            status = :status,
            localPath = COALESCE(:localPath, localPath),
            sha256Hex = COALESCE(:sha256Hex, sha256Hex),
            peerFingerprint = CASE WHEN :fingerprint != '' THEN :fingerprint ELSE peerFingerprint END,
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: String,
        transferredBytes: Long,
        speedBytesPerSec: Long,
        status: String,
        localPath: String?,
        sha256Hex: String?,
        fingerprint: String,
        errorMessage: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE transfer_records SET status = :status, speedBytesPerSec = 0, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM transfer_records WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM transfer_records WHERE status IN ('COMPLETED', 'CANCELLED')")
    suspend fun clearCompleted()
}

@Dao
interface TrustedPeerDao {
    @Query("SELECT * FROM trusted_peers ORDER BY lastSeenAt DESC")
    fun observePeers(): Flow<List<TrustedPeerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPeer(peer: TrustedPeerEntity)

    @Query("DELETE FROM trusted_peers WHERE id = :id")
    suspend fun deletePeer(id: String)
}

@Database(
    entities = [TransferRecordEntity::class, TrustedPeerEntity::class],
    version = 1,
    exportSchema = false
)
abstract class BeamDropDatabase : RoomDatabase() {
    abstract fun transferDao(): TransferDao
    abstract fun trustedPeerDao(): TrustedPeerDao

    companion object {
        @Volatile
        private var instance: BeamDropDatabase? = null

        fun getInstance(context: Context): BeamDropDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BeamDropDatabase::class.java,
                    "beamdrop_local.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
