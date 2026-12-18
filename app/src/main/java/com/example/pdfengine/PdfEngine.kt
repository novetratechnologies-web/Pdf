package com.example.pdfengine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

data class ImportedPdfInfo(
    val title: String,
    val file: File,
    val pageCount: Int,
    val fileSizeFormatted: String
)

sealed class PdfImportResult {
    data class Success(val info: ImportedPdfInfo) : PdfImportResult()
    data class Error(val message: String) : PdfImportResult()
}

object PdfEngine {

    private const val TAG = "PdfEngine"

    fun sha256(input: String): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = bytes / 1024.0
        return if (kb < 1024.0) {
            "${kb.toInt().coerceAtLeast(1)} KB"
        } else {
            String.format(Locale.US, "%.1f MB", kb / 1024.0)
        }
    }

    private fun getPdfsDir(context: Context): File {
        val dir = File(context.filesDir, "pdfs")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Copies a real PDF document selected by the user via SAF / ACTION_VIEW into app storage,
     * verifies it can be opened by PdfRenderer, and extracts real metadata.
     */
    fun importPdfFromUri(context: Context, uri: Uri): PdfImportResult {
        val resolver = context.contentResolver
        var displayName = "Document_${System.currentTimeMillis()}.pdf"
        var reportedSize = -1L

        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        val name = cursor.getString(nameIdx)
                        if (!name.isNullOrBlank()) displayName = name
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query metadata for $uri", e)
        }

        val sanitizedName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val uniqueName = "${System.currentTimeMillis()}_$sanitizedName".let {
            if (it.lowercase(Locale.US).endsWith(".pdf")) it else "$it.pdf"
        }
        val destFile = File(getPdfsDir(context), uniqueName)

        try {
            val inputStream = resolver.openInputStream(uri)
                ?: return PdfImportResult.Error("Cannot open selected file. Permission may have been revoked.")
            inputStream.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
        } catch (e: Exception) {
            destFile.delete()
            return PdfImportResult.Error("Failed to read PDF file: ${e.localizedMessage ?: "I/O error"}")
        }

        if (!destFile.exists() || destFile.length() == 0L) {
            destFile.delete()
            return PdfImportResult.Error("Selected file is empty.")
        }

        return try {
            val fd = ParcelFileDescriptor.open(destFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(fd)
            val pageCount = renderer.pageCount
            renderer.close()
            fd.close()

            if (pageCount <= 0) {
                destFile.delete()
                return PdfImportResult.Error("Selected PDF has no readable pages.")
            }

            val actualBytes = if (reportedSize > 0) reportedSize else destFile.length()
            val cleanTitle = displayName.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "Untitled PDF" }

            PdfImportResult.Success(
                ImportedPdfInfo(
                    title = cleanTitle,
                    file = destFile,
                    pageCount = pageCount,
                    fileSizeFormatted = formatFileSize(actualBytes)
                )
            )
        } catch (e: SecurityException) {
            destFile.delete()
            PdfImportResult.Error("This PDF is password-protected at the file level and cannot be rendered by Android PdfRenderer.")
        } catch (e: Exception) {
            destFile.delete()
            PdfImportResult.Error("Selected file is not a valid PDF document.")
        }
    }

    fun exportFileToUri(context: Context, sourceFile: File, targetUri: Uri): Boolean {
        if (!sourceFile.exists()) return false
        return try {
            context.contentResolver.openOutputStream(targetUri)?.use { output ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(output)
                }
            } ?: return false
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed exporting PDF to $targetUri", e)
            false
        }
    }

    /**
     * Renders a specific page of a PDF file to a Bitmap.
     */
    fun renderPageToBitmap(pdfFile: File, pageIndex: Int, targetWidth: Int = 1080): Bitmap? {
        if (!pdfFile.exists()) return null
        return try {
            val fileDescriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(fileDescriptor)
            if (pageIndex < 0 || pageIndex >= renderer.pageCount) {
                renderer.close()
                fileDescriptor.close()
                return null
            }
            val page = renderer.openPage(pageIndex)
            val pageRatio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
            val targetHeight = (targetWidth * pageRatio).toInt().coerceAtLeast(1)

            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            renderer.close()
            fileDescriptor.close()
            bitmap
        } catch (e: Exception) {
            Log.e(TAG, "Error rendering page to bitmap", e)
            null
        }
    }

    /**
     * Returns total page count for a PDF file.
     */
    fun getPageCount(pdfFile: File): Int {
        if (!pdfFile.exists()) return 0
        return try {
            val fileDescriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(fileDescriptor)
            val count = renderer.pageCount
            renderer.close()
            fileDescriptor.close()
            count
        } catch (e: Exception) {
            0
        }
    }

    /**
     * Applies visual enhancement filters to scanned bitmaps.
     */
    fun applyFilterToBitmap(source: Bitmap, filter: String): Bitmap {
        if (filter == "ORIGINAL") return source
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val paint = Paint()
        val matrix = ColorMatrix()

        when (filter) {
            "B_W" -> {
                matrix.setSaturation(0f)
                val contrast = 1.4f
                val translate = (-0.5f * contrast + 0.5f) * 255f
                matrix.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, translate,
                            0f, contrast, 0f, 0f, translate,
                            0f, 0f, contrast, 0f, translate,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            "HIGH_CONTRAST" -> {
                val contrast = 1.6f
                val translate = (-0.5f * contrast + 0.5f) * 255f
                matrix.set(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, translate,
                        0f, contrast, 0f, 0f, translate,
                        0f, 0f, contrast, 0f, translate,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }
            "DOCUMENT_CLEAN" -> {
                matrix.setSaturation(0.2f)
                val contrast = 1.2f
                val brightness = 15f
                matrix.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, brightness,
                            0f, contrast, 0f, 0f, brightness,
                            0f, 0f, contrast, 0f, brightness,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
        }

        paint.colorFilter = ColorMatrixColorFilter(matrix)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return result
    }

    /**
     * Creates a new PDF file from a list of bitmaps (e.g. from OCR scanner).
     */
    fun createPdfFromBitmaps(context: Context, bitmaps: List<Bitmap>, outputFileName: String): File {
        val pdfDocument = PdfDocument()
        for (i in bitmaps.indices) {
            val bitmap = bitmaps[i]
            val pageInfo = PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, i + 1).create()
            val page = pdfDocument.startPage(pageInfo)
            page.canvas.drawBitmap(bitmap, 0f, 0f, null)
            pdfDocument.finishPage(page)
        }
        val safeName = outputFileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val outputFile = File(getPdfsDir(context), "${System.currentTimeMillis()}_$safeName")
        FileOutputStream(outputFile).use { fos ->
            pdfDocument.writeTo(fos)
        }
        pdfDocument.close()
        return outputFile
    }

    /**
     * Merges multiple PDF files into one combined PDF file.
     */
    fun mergePdfs(context: Context, sourceFiles: List<File>, outputFileName: String): File? {
        val pdfDocument = PdfDocument()
        var newPageIndex = 1

        for (sourceFile in sourceFiles) {
            if (!sourceFile.exists()) continue
            try {
                val fd = ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(fd)

                for (i in 0 until renderer.pageCount) {
                    val page = renderer.openPage(i)
                    val width = page.width
                    val height = page.height

                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()

                    val pageInfo = PdfDocument.PageInfo.Builder(width, height, newPageIndex++).create()
                    val newPage = pdfDocument.startPage(pageInfo)
                    newPage.canvas.drawBitmap(bitmap, 0f, 0f, null)
                    pdfDocument.finishPage(newPage)
                    bitmap.recycle()
                }

                renderer.close()
                fd.close()
            } catch (e: Exception) {
                Log.e(TAG, "Error merging file: ${sourceFile.name}", e)
            }
        }

        if (newPageIndex == 1) {
            pdfDocument.close()
            return null
        }

        val safeName = outputFileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val outputFile = File(getPdfsDir(context), "${System.currentTimeMillis()}_$safeName")
        FileOutputStream(outputFile).use { fos ->
            pdfDocument.writeTo(fos)
        }
        pdfDocument.close()
        return outputFile
    }
}
