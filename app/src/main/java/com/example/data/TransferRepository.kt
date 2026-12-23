package com.example.data

import com.example.transfer.TransferProgressEvent
import kotlinx.coroutines.flow.Flow
import java.io.File

class TransferRepository(private val database: BeamDropDatabase) {
    private val transferDao = database.transferDao()
    private val peerDao = database.trustedPeerDao()

    val allTransfers: Flow<List<TransferRecordEntity>> = transferDao.observeAll()
    val activeAndResumable: Flow<List<TransferRecordEntity>> = transferDao.observeActiveAndResumable()
    val receivedVault: Flow<List<TransferRecordEntity>> = transferDao.observeReceivedCompleted()
    val trustedPeers: Flow<List<TrustedPeerEntity>> = peerDao.observePeers()

    suspend fun recordOutgoing(record: TransferRecordEntity) {
        transferDao.upsert(record)
    }

    suspend fun applyProgressEvent(event: TransferProgressEvent, direction: String, peerIp: String? = null, peerPort: Int = 45821) {
        val existing = transferDao.getById(event.transferId)
        if (existing == null) {
            transferDao.upsert(
                TransferRecordEntity(
                    id = event.transferId,
                    batchId = event.batchId,
                    fileName = event.fileName,
                    localPath = event.localPath,
                    mimeType = event.mimeType,
                    categoryId = event.category.id,
                    direction = direction,
                    totalBytes = event.totalBytes,
                    transferredBytes = event.transferredBytes,
                    status = event.status,
                    peerName = event.peerName,
                    peerIp = peerIp,
                    peerPort = peerPort,
                    peerFingerprint = event.peerFingerprint,
                    sha256Hex = event.sha256Hex,
                    speedBytesPerSec = event.speedBytesPerSec,
                    errorMessage = event.errorMessage,
                    encrypted = true
                )
            )
        } else {
            transferDao.updateProgress(
                id = event.transferId,
                transferredBytes = event.transferredBytes,
                speedBytesPerSec = event.speedBytesPerSec,
                status = event.status,
                localPath = event.localPath,
                sha256Hex = event.sha256Hex,
                fingerprint = event.peerFingerprint,
                errorMessage = event.errorMessage
            )
        }
    }

    suspend fun getTransferById(id: String): TransferRecordEntity? = transferDao.getById(id)

    suspend fun setStatus(id: String, status: String) {
        transferDao.updateStatus(id, status)
    }

    suspend fun deleteTransfer(record: TransferRecordEntity, deleteFile: Boolean) {
        if (deleteFile && !record.localPath.isNullOrBlank()) {
            runCatching {
                val file = File(record.localPath)
                if (file.exists()) file.delete()
            }
        }
        transferDao.deleteById(record.id)
    }

    suspend fun clearCompleted() {
        transferDao.clearCompleted()
    }

    suspend fun saveTrustedPeer(peer: TrustedPeerEntity) {
        peerDao.upsertPeer(peer)
    }

    suspend fun removeTrustedPeer(id: String) {
        peerDao.deletePeer(id)
    }
}
