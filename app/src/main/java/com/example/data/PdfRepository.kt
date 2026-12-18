package com.example.data

import kotlinx.coroutines.flow.Flow

class PdfRepository(private val dao: PdfDao) {

    val allDocuments: Flow<List<PdfDocumentEntity>> = dao.getAllDocuments()
    val favoriteDocuments: Flow<List<PdfDocumentEntity>> = dao.getFavoriteDocuments()
    val allSignatures: Flow<List<SignatureEntity>> = dao.getAllSignatures()
    val activityLogs: Flow<List<ActivityLogEntity>> = dao.getAllActivityLogs()
    val syncDevices: Flow<List<SyncDeviceEntity>> = dao.getAllSyncDevices()

    suspend fun getDocumentById(id: Long): PdfDocumentEntity? = dao.getDocumentById(id)

    suspend fun insertDocument(doc: PdfDocumentEntity): Long = dao.insertDocument(doc)

    suspend fun updateDocument(doc: PdfDocumentEntity) = dao.updateDocument(doc)

    suspend fun deleteDocument(doc: PdfDocumentEntity) {
        dao.deleteAllAnnotationsForDoc(doc.id)
        dao.deleteCommentsForDoc(doc.id)
        dao.deleteDocument(doc)
    }

    suspend fun toggleFavorite(id: Long, currentFav: Boolean) {
        dao.setFavorite(id, !currentFav)
    }

    suspend fun setEncryption(id: Long, isEncrypted: Boolean, passwordHash: String) {
        dao.setEncryption(id, isEncrypted, passwordHash)
    }

    suspend fun updateSyncStatus(id: Long, status: String) {
        dao.updateSyncStatus(id, status)
    }

    fun getAnnotationsForDoc(docId: Long): Flow<List<AnnotationEntity>> =
        dao.getAnnotationsForDoc(docId)

    suspend fun insertAnnotation(annotation: AnnotationEntity): Long =
        dao.insertAnnotation(annotation)

    suspend fun deleteAnnotation(annotation: AnnotationEntity) =
        dao.deleteAnnotation(annotation)

    suspend fun insertSignature(signature: SignatureEntity): Long =
        dao.insertSignature(signature)

    suspend fun deleteSignature(signature: SignatureEntity) =
        dao.deleteSignature(signature)

    fun getCommentsForDoc(docId: Long): Flow<List<CommentEntity>> =
        dao.getCommentsForDoc(docId)

    suspend fun insertComment(comment: CommentEntity): Long =
        dao.insertComment(comment)

    suspend fun setCommentResolved(commentId: Long, isResolved: Boolean) =
        dao.setCommentResolved(commentId, isResolved)

    suspend fun logActivity(docId: Long, docTitle: String, actionType: String, description: String, user: String = "You") {
        dao.insertActivityLog(
            ActivityLogEntity(
                docId = docId,
                docTitle = docTitle,
                actionType = actionType,
                user = user,
                description = description
            )
        )
    }

    suspend fun insertSyncDevice(device: SyncDeviceEntity) = dao.insertSyncDevice(device)

    suspend fun clearSyncDevices() = dao.clearSyncDevices()
}
