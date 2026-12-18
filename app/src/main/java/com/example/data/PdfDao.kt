package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PdfDao {
    // Documents
    @Query("SELECT * FROM pdf_documents ORDER BY lastOpenedTimestamp DESC")
    fun getAllDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE isFavorite = 1 ORDER BY lastOpenedTimestamp DESC")
    fun getFavoriteDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE id = :id")
    suspend fun getDocumentById(id: Long): PdfDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(doc: PdfDocumentEntity): Long

    @Update
    suspend fun updateDocument(doc: PdfDocumentEntity)

    @Delete
    suspend fun deleteDocument(doc: PdfDocumentEntity)

    @Query("UPDATE pdf_documents SET isFavorite = :isFav WHERE id = :id")
    suspend fun setFavorite(id: Long, isFav: Boolean)

    @Query("UPDATE pdf_documents SET isEncrypted = :isEncrypted, passwordHash = :passwordHash WHERE id = :id")
    suspend fun setEncryption(id: Long, isEncrypted: Boolean, passwordHash: String)

    @Query("UPDATE pdf_documents SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: Long, status: String)

    // Annotations
    @Query("SELECT * FROM pdf_annotations WHERE docId = :docId ORDER BY createdAtTimestamp ASC")
    fun getAnnotationsForDoc(docId: Long): Flow<List<AnnotationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnnotation(annotation: AnnotationEntity): Long

    @Delete
    suspend fun deleteAnnotation(annotation: AnnotationEntity)

    @Query("DELETE FROM pdf_annotations WHERE docId = :docId")
    suspend fun deleteAllAnnotationsForDoc(docId: Long)

    // Signatures
    @Query("SELECT * FROM saved_signatures ORDER BY isDefault DESC, createdAtTimestamp DESC")
    fun getAllSignatures(): Flow<List<SignatureEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSignature(signature: SignatureEntity): Long

    @Delete
    suspend fun deleteSignature(signature: SignatureEntity)

    // Comments
    @Query("SELECT * FROM pdf_comments WHERE docId = :docId ORDER BY timestamp ASC")
    fun getCommentsForDoc(docId: Long): Flow<List<CommentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertComment(comment: CommentEntity): Long

    @Query("UPDATE pdf_comments SET isResolved = :isResolved WHERE id = :commentId")
    suspend fun setCommentResolved(commentId: Long, isResolved: Boolean)

    @Delete
    suspend fun deleteComment(comment: CommentEntity)

    @Query("DELETE FROM pdf_comments WHERE docId = :docId")
    suspend fun deleteCommentsForDoc(docId: Long)

    // Activity Logs
    @Query("SELECT * FROM activity_logs ORDER BY timestamp DESC LIMIT 100")
    fun getAllActivityLogs(): Flow<List<ActivityLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivityLog(log: ActivityLogEntity): Long

    // Sync Devices
    @Query("SELECT * FROM sync_devices ORDER BY isCurrentDevice DESC, lastActiveTime DESC")
    fun getAllSyncDevices(): Flow<List<SyncDeviceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncDevice(device: SyncDeviceEntity)

    @Query("DELETE FROM sync_devices")
    suspend fun clearSyncDevices()
}
