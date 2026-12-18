package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pdf_documents")
data class PdfDocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val filePath: String,
    val pageCount: Int,
    val fileSizeFormatted: String,
    val category: String = "General", // Work, Legal, Finance, Scans
    val isFavorite: Boolean = false,
    val isEncrypted: Boolean = false,
    val passwordHash: String = "",
    val syncStatus: String = "SYNCED", // SYNCED, SYNCING, OFFLINE_MODIFIED
    val cloudDriveId: String = "",
    val lastOpenedTimestamp: Long = System.currentTimeMillis(),
    val createdAtTimestamp: Long = System.currentTimeMillis(),
    val author: String = "Current User"
)

@Entity(tableName = "pdf_annotations")
data class AnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val docId: Long,
    val pageIndex: Int,
    val type: String, // HIGHLIGHT, UNDERLINE, STRIKETHROUGH, INK, NOTE, STAMP, SIGNATURE, SHAPE, TEXT_CALLOUT
    val colorHex: String = "#FFEB3B",
    val strokeWidth: Float = 4f,
    val pointsJson: String = "", // Array of coordinates for ink/highlights
    val textContent: String = "", // Sticky note or callout text
    val boundsJson: String = "", // x, y, width, height normalized percentages
    val authorName: String = "You",
    val createdAtTimestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_signatures")
data class SignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val svgPathData: String,
    val sealType: String = "STANDARD", // STANDARD, OFFICIAL_CERTIFIED, VERIFIED_DIGITAL
    val isDefault: Boolean = false,
    val createdAtTimestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "pdf_comments")
data class CommentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val docId: Long,
    val pageIndex: Int,
    val authorName: String,
    val authorAvatarUrl: String = "",
    val commentText: String,
    val isResolved: Boolean = false,
    val parentCommentId: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "activity_logs")
data class ActivityLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val docId: Long,
    val docTitle: String,
    val actionType: String, // CREATED, EDITED, MERGED, SIGNED, COMMENTED, ENCRYPTED, SYNCED
    val user: String,
    val description: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_devices")
data class SyncDeviceEntity(
    @PrimaryKey val deviceId: String,
    val deviceName: String,
    val deviceType: String, // MOBILE, TABLET, DESKTOP_WEB, MAC_OS, WINDOWS
    val lastActiveTime: Long = System.currentTimeMillis(),
    val isCurrentDevice: Boolean = false
)
