package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.pdfengine.PdfEngine
import com.example.pdfengine.PdfImportResult
import com.example.service.AiOperationResult
import com.example.service.GeminiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed class UiState<out T> {
    object Idle : UiState<Nothing>()
    object Loading : UiState<Nothing>()
    data class Success<T>(val data: T) : UiState<T>()
    data class Error(val message: String) : UiState<Nothing>()
}

@OptIn(ExperimentalCoroutinesApi::class)
class PdfViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: PdfRepository
    private val vaultPrefs = application.getSharedPreferences("pdf_pro_vault", Context.MODE_PRIVATE)

    val allDocuments: StateFlow<List<PdfDocumentEntity>>
    val favoriteDocuments: StateFlow<List<PdfDocumentEntity>>
    val allSignatures: StateFlow<List<SignatureEntity>>
    val activityLogs: StateFlow<List<ActivityLogEntity>>
    val syncDevices: StateFlow<List<SyncDeviceEntity>>

    // Active Opened Document State
    private val _selectedDoc = MutableStateFlow<PdfDocumentEntity?>(null)
    val selectedDoc: StateFlow<PdfDocumentEntity?> = _selectedDoc.asStateFlow()

    private val _currentPageIndex = MutableStateFlow(0)
    val currentPageIndex: StateFlow<Int> = _currentPageIndex.asStateFlow()

    private val _pageBitmap = MutableStateFlow<Bitmap?>(null)
    val pageBitmap: StateFlow<Bitmap?> = _pageBitmap.asStateFlow()

    private val _pageRenderError = MutableStateFlow<String?>(null)
    val pageRenderError: StateFlow<String?> = _pageRenderError.asStateFlow()

    private val _isNightMode = MutableStateFlow(false)
    val isNightMode: StateFlow<Boolean> = _isNightMode.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    // Status message for user feedback (Snackbar)
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Annotations & Comments for currently selected doc
    val currentDocAnnotations: StateFlow<List<AnnotationEntity>>
    val currentDocComments: StateFlow<List<CommentEntity>>

    // OCR Scanner State
    private val _capturedBitmap = MutableStateFlow<Bitmap?>(null)
    val capturedBitmap: StateFlow<Bitmap?> = _capturedBitmap.asStateFlow()

    private val _ocrFilter = MutableStateFlow("DOCUMENT_CLEAN")
    val ocrFilter: StateFlow<String> = _ocrFilter.asStateFlow()

    private val _filteredBitmap = MutableStateFlow<Bitmap?>(null)
    val filteredBitmap: StateFlow<Bitmap?> = _filteredBitmap.asStateFlow()

    private val _ocrExtractedText = MutableStateFlow<String?>(null)
    val ocrExtractedText: StateFlow<String?> = _ocrExtractedText.asStateFlow()

    private val _ocrError = MutableStateFlow<String?>(null)
    val ocrError: StateFlow<String?> = _ocrError.asStateFlow()

    private val _isOcrProcessing = MutableStateFlow(false)
    val isOcrProcessing: StateFlow<Boolean> = _isOcrProcessing.asStateFlow()

    // Gemini AI Summary
    private val _aiSummary = MutableStateFlow<String?>(null)
    val aiSummary: StateFlow<String?> = _aiSummary.asStateFlow()

    private val _aiSummaryError = MutableStateFlow<String?>(null)
    val aiSummaryError: StateFlow<String?> = _aiSummaryError.asStateFlow()

    private val _isAiSummarizing = MutableStateFlow(false)
    val isAiSummarizing: StateFlow<Boolean> = _isAiSummarizing.asStateFlow()

    // Local Storage Status
    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    // Password Vault State
    private val _hasVaultPin = MutableStateFlow(vaultPrefs.contains("vault_pin_hash"))
    val hasVaultPin: StateFlow<Boolean> = _hasVaultPin.asStateFlow()

    private val _vaultUnlocked = MutableStateFlow(false)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _unlockedDocPasswords = MutableStateFlow<Set<Long>>(emptySet())
    val unlockedDocPasswords: StateFlow<Set<Long>> = _unlockedDocPasswords.asStateFlow()

    init {
        val database = PdfDatabase.getDatabase(application)
        repository = PdfRepository(database.pdfDao())

        allDocuments = repository.allDocuments.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
        favoriteDocuments = repository.favoriteDocuments.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
        allSignatures = repository.allSignatures.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
        activityLogs = repository.activityLogs.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
        syncDevices = repository.syncDevices.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

        currentDocAnnotations = _selectedDoc.flatMapLatest { doc ->
            if (doc != null) repository.getAnnotationsForDoc(doc.id) else flowOf(emptyList())
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

        currentDocComments = _selectedDoc.flatMapLatest { doc ->
            if (doc != null) repository.getCommentsForDoc(doc.id) else flowOf(emptyList())
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

        registerCurrentDevice()
    }

    private fun registerCurrentDevice() {
        viewModelScope.launch(Dispatchers.IO) {
            val deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".trim()
            repository.clearSyncDevices()
            repository.insertSyncDevice(
                SyncDeviceEntity(
                    deviceId = "current_android_device",
                    deviceName = deviceName.ifBlank { "Android Device" },
                    deviceType = "MOBILE",
                    isCurrentDevice = true
                )
            )
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun importPdfsFromUris(
        uris: List<Uri>,
        category: String = "Work",
        openFirst: Boolean = false
    ) {
        if (uris.isEmpty()) return
        val context = getApplication<Application>()
        _isImporting.value = true

        viewModelScope.launch(Dispatchers.IO) {
            var importedCount = 0
            var lastError: String? = null
            var firstDoc: PdfDocumentEntity? = null

            for (uri in uris) {
                when (val result = PdfEngine.importPdfFromUri(context, uri)) {
                    is PdfImportResult.Success -> {
                        val info = result.info
                        val entity = PdfDocumentEntity(
                            title = info.title,
                            filePath = info.file.absolutePath,
                            pageCount = info.pageCount,
                            fileSizeFormatted = info.fileSizeFormatted,
                            category = category,
                            syncStatus = "LOCAL",
                            author = "Device Storage"
                        )
                        val newId = repository.insertDocument(entity)
                        val inserted = entity.copy(id = newId)
                        if (firstDoc == null) firstDoc = inserted
                        repository.logActivity(
                            newId,
                            info.title,
                            "CREATED",
                            "Imported ${info.pageCount}-page PDF (${info.fileSizeFormatted}) from device."
                        )
                        importedCount++
                    }
                    is PdfImportResult.Error -> {
                        lastError = result.message
                    }
                }
            }

            _isImporting.value = false
            _statusMessage.value = when {
                importedCount > 0 && lastError == null ->
                    if (importedCount == 1) "Imported \"${firstDoc?.title}\"" else "Imported $importedCount PDF files"
                importedCount > 0 && lastError != null ->
                    "Imported $importedCount file(s). Some failed: $lastError"
                else -> lastError ?: "Could not import selected file."
            }

            if (openFirst && firstDoc != null) {
                withContext(Dispatchers.Main) {
                    selectDocument(firstDoc)
                }
            }
        }
    }

    fun deleteDocument(doc: PdfDocumentEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val file = File(doc.filePath)
            if (file.exists()) {
                file.delete()
            }
            if (_selectedDoc.value?.id == doc.id) {
                withContext(Dispatchers.Main) {
                    selectDocument(null)
                }
            }
            repository.deleteDocument(doc)
            repository.logActivity(doc.id, doc.title, "DELETED", "Removed PDF from workspace.")
            _statusMessage.value = "Removed \"${doc.title}\""
        }
    }

    fun exportDocumentToUri(doc: PdfDocumentEntity, targetUri: Uri) {
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val success = PdfEngine.exportFileToUri(context, File(doc.filePath), targetUri)
            if (success) {
                repository.logActivity(doc.id, doc.title, "SYNCED", "Exported PDF copy to device storage.")
                _statusMessage.value = "Saved copy of \"${doc.title}\""
            } else {
                _statusMessage.value = "Failed to save PDF copy."
            }
        }
    }

    fun selectDocument(doc: PdfDocumentEntity?) {
        _selectedDoc.value = doc
        _currentPageIndex.value = 0
        _aiSummary.value = null
        _aiSummaryError.value = null
        _pageRenderError.value = null
        if (doc != null) {
            renderPage(doc, 0)
            viewModelScope.launch(Dispatchers.IO) {
                repository.updateDocument(doc.copy(lastOpenedTimestamp = System.currentTimeMillis()))
            }
        } else {
            _pageBitmap.value = null
        }
    }

    fun changePage(index: Int) {
        val doc = _selectedDoc.value ?: return
        if (index in 0 until doc.pageCount) {
            _currentPageIndex.value = index
            renderPage(doc, index)
        }
    }

    private fun renderPage(doc: PdfDocumentEntity, pageIndex: Int) {
        _pageRenderError.value = null
        _pageBitmap.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val file = File(doc.filePath)
            if (!file.exists()) {
                _pageRenderError.value = "PDF file could not be found on device storage."
                return@launch
            }
            val bitmap = PdfEngine.renderPageToBitmap(file, pageIndex)
            if (bitmap == null) {
                _pageRenderError.value = "Unable to render page ${pageIndex + 1}."
            } else {
                _pageBitmap.value = bitmap
            }
        }
    }

    fun toggleNightMode() {
        _isNightMode.value = !_isNightMode.value
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setCategory(category: String) {
        _selectedCategory.value = category
    }

    fun toggleFavorite(doc: PdfDocumentEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.toggleFavorite(doc.id, doc.isFavorite)
        }
    }

    fun unlockDocumentPassword(docId: Long, passwordInput: String): Boolean {
        val hash = PdfEngine.sha256(passwordInput)
        val doc = allDocuments.value.find { it.id == docId } ?: return false
        if (doc.passwordHash.isEmpty() || doc.passwordHash == hash) {
            _unlockedDocPasswords.value = _unlockedDocPasswords.value + docId
            return true
        }
        return false
    }

    fun setDocumentPassword(docId: Long, newPassword: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val hash = if (newPassword.isBlank()) "" else PdfEngine.sha256(newPassword)
            val isEnc = newPassword.isNotBlank()
            repository.setEncryption(docId, isEnc, hash)
            if (!isEnc) {
                _unlockedDocPasswords.value = _unlockedDocPasswords.value - docId
            }
            val doc = repository.getDocumentById(docId)
            if (doc != null) {
                repository.logActivity(docId, doc.title, "ENCRYPTED", if (isEnc) "Password lock enabled" else "Password lock removed")
            }
        }
    }

    fun addAnnotation(
        type: String,
        colorHex: String,
        strokeWidth: Float,
        pointsJson: String,
        textContent: String,
        boundsJson: String
    ) {
        val doc = _selectedDoc.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val ann = AnnotationEntity(
                docId = doc.id,
                pageIndex = _currentPageIndex.value,
                type = type,
                colorHex = colorHex,
                strokeWidth = strokeWidth,
                pointsJson = pointsJson,
                textContent = textContent,
                boundsJson = boundsJson
            )
            repository.insertAnnotation(ann)
            repository.logActivity(doc.id, doc.title, "EDITED", "Added $type annotation on page ${_currentPageIndex.value + 1}")
        }
    }

    fun deleteAnnotation(annotation: AnnotationEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteAnnotation(annotation)
        }
    }

    fun saveNewSignature(title: String, svgPathData: String, sealType: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val sig = SignatureEntity(
                title = title,
                svgPathData = svgPathData,
                sealType = sealType
            )
            repository.insertSignature(sig)
        }
    }

    fun deleteSignature(signature: SignatureEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteSignature(signature)
        }
    }

    fun addComment(docId: Long, commentText: String) {
        val doc = _selectedDoc.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val comment = CommentEntity(
                docId = docId,
                pageIndex = _currentPageIndex.value,
                authorName = "You",
                commentText = commentText
            )
            repository.insertComment(comment)
            repository.logActivity(doc.id, doc.title, "COMMENTED", "Added note: '$commentText'")
        }
    }

    fun toggleCommentResolved(comment: CommentEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setCommentResolved(comment.id, !comment.isResolved)
        }
    }

    // OCR Scanner
    fun setCapturedBitmap(bitmap: Bitmap?) {
        _capturedBitmap.value = bitmap
        _ocrExtractedText.value = null
        _ocrError.value = null
        updateFilteredBitmap(bitmap, _ocrFilter.value)
    }

    fun setOcrFilter(filter: String) {
        _ocrFilter.value = filter
        updateFilteredBitmap(_capturedBitmap.value, filter)
    }

    private fun updateFilteredBitmap(source: Bitmap?, filter: String) {
        if (source == null) {
            _filteredBitmap.value = null
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            val processed = PdfEngine.applyFilterToBitmap(source, filter)
            _filteredBitmap.value = processed
        }
    }

    fun updateOcrExtractedText(text: String) {
        _ocrExtractedText.value = text
    }

    fun processOcr() {
        val bitmap = _filteredBitmap.value ?: _capturedBitmap.value ?: return
        _isOcrProcessing.value = true
        _ocrError.value = null
        viewModelScope.launch {
            when (val result = GeminiService.performOcrOnBitmap(bitmap)) {
                is AiOperationResult.Success -> _ocrExtractedText.value = result.text
                is AiOperationResult.Error -> _ocrError.value = result.message
            }
            _isOcrProcessing.value = false
        }
    }

    fun saveCapturedImageAsPdf(title: String, onSaved: (Long) -> Unit = {}) {
        val bitmap = _filteredBitmap.value ?: _capturedBitmap.value ?: return
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val fileName = "${title.ifBlank { "Scanned_Document" }.replace(" ", "_")}.pdf"
            val file = PdfEngine.createPdfFromBitmaps(context, listOf(bitmap), fileName)
            val docEntity = PdfDocumentEntity(
                title = title.ifBlank { "Scanned Document" },
                filePath = file.absolutePath,
                pageCount = 1,
                fileSizeFormatted = PdfEngine.formatFileSize(file.length()),
                category = "Scans",
                syncStatus = "LOCAL",
                author = "Camera Scan"
            )
            val newId = repository.insertDocument(docEntity)
            repository.logActivity(newId, docEntity.title, "CREATED", "Saved scanned page as PDF.")
            _statusMessage.value = "Saved scan \"${docEntity.title}\" as PDF"
            withContext(Dispatchers.Main) {
                onSaved(newId)
            }
        }
    }

    fun saveOcrTextAsPdf(title: String, onSaved: (Long) -> Unit = {}) {
        val text = _ocrExtractedText.value ?: return
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val width = 595
            val height = 842
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            val pHeader = Paint().apply {
                color = Color.parseColor("#0F172A")
                textSize = 18f
                isFakeBoldText = true
            }
            val pText = Paint().apply {
                color = Color.parseColor("#334155")
                textSize = 11f
            }

            val cleanTitle = title.ifBlank { "OCR_Document" }
            canvas.drawText(cleanTitle, 40f, 50f, pHeader)

            var y = 86f
            val maxLineWidth = width - 80f
            for (rawLine in text.split("\n")) {
                var remaining = rawLine
                while (remaining.isNotEmpty() && y <= height - 40f) {
                    val count = pText.breakText(remaining, true, maxLineWidth, null).coerceAtLeast(1)
                    canvas.drawText(remaining.substring(0, count), 40f, y, pText)
                    remaining = remaining.substring(count)
                    y += 18f
                }
                if (rawLine.isEmpty()) y += 10f
                if (y > height - 40f) break
            }

            val fileName = "${cleanTitle.replace(" ", "_")}.pdf"
            val file = PdfEngine.createPdfFromBitmaps(context, listOf(bitmap), fileName)

            val docEntity = PdfDocumentEntity(
                title = cleanTitle,
                filePath = file.absolutePath,
                pageCount = 1,
                fileSizeFormatted = PdfEngine.formatFileSize(file.length()),
                category = "Scans",
                syncStatus = "LOCAL",
                author = "OCR Scanner"
            )
            val newId = repository.insertDocument(docEntity)
            repository.logActivity(newId, cleanTitle, "CREATED", "Exported OCR text as PDF.")
            _statusMessage.value = "Saved OCR PDF \"$cleanTitle\""
            withContext(Dispatchers.Main) {
                onSaved(newId)
            }
        }
    }

    // PDF Merger
    fun mergeSelectedDocuments(selectedDocIds: List<Long>, newTitle: String) {
        if (selectedDocIds.size < 2) {
            _statusMessage.value = "Select at least 2 PDFs to merge."
            return
        }
        val context = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val docsToMerge = selectedDocIds.mapNotNull { id -> repository.getDocumentById(id) }
            val filesToMerge = docsToMerge.map { File(it.filePath) }

            val fileName = "Merged_${newTitle.replace(" ", "_")}.pdf"
            val mergedFile = PdfEngine.mergePdfs(context, filesToMerge, fileName)
            if (mergedFile == null) {
                _statusMessage.value = "Unable to merge selected PDFs."
                return@launch
            }
            val pageCount = PdfEngine.getPageCount(mergedFile)

            val newDoc = PdfDocumentEntity(
                title = newTitle,
                filePath = mergedFile.absolutePath,
                pageCount = pageCount,
                fileSizeFormatted = PdfEngine.formatFileSize(mergedFile.length()),
                category = "Work",
                syncStatus = "LOCAL",
                author = "PDF Merger"
            )
            val id = repository.insertDocument(newDoc)
            repository.logActivity(id, newTitle, "MERGED", "Merged ${docsToMerge.size} PDF files.")
            _statusMessage.value = "Created merged PDF \"$newTitle\" ($pageCount pages)"
        }
    }

    // Gemini AI Summary
    fun generateAiSummary() {
        val doc = _selectedDoc.value ?: return
        _isAiSummarizing.value = true
        _aiSummaryError.value = null
        _aiSummary.value = null
        viewModelScope.launch {
            val metadata = "Title: ${doc.title}\nCategory: ${doc.category}\nPage: ${_currentPageIndex.value + 1} of ${doc.pageCount}\nSize: ${doc.fileSizeFormatted}"
            when (val result = GeminiService.summarizePdfPage(doc.title, metadata, _pageBitmap.value)) {
                is AiOperationResult.Success -> _aiSummary.value = result.text
                is AiOperationResult.Error -> _aiSummaryError.value = result.message
            }
            _isAiSummarizing.value = false
        }
    }

    // Real User-Configured Vault PIN
    fun createOrUpdateVaultPin(pin: String): Boolean {
        if (pin.length < 4) return false
        vaultPrefs.edit().putString("vault_pin_hash", PdfEngine.sha256(pin)).apply()
        _hasVaultPin.value = true
        _vaultUnlocked.value = true
        return true
    }

    fun unlockVault(pin: String): Boolean {
        val storedHash = vaultPrefs.getString("vault_pin_hash", null) ?: return false
        if (storedHash == PdfEngine.sha256(pin)) {
            _vaultUnlocked.value = true
            return true
        }
        return false
    }

    fun lockVault() {
        _vaultUnlocked.value = false
    }
}
