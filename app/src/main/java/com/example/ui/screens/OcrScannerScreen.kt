package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.ui.PdfViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrScannerScreen(
    viewModel: PdfViewModel,
    onOpenPdf: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val capturedBitmap by viewModel.capturedBitmap.collectAsState()
    val filteredBitmap by viewModel.filteredBitmap.collectAsState()
    val ocrFilter by viewModel.ocrFilter.collectAsState()
    val extractedText by viewModel.ocrExtractedText.collectAsState()
    val ocrError by viewModel.ocrError.collectAsState()
    val isOcrProcessing by viewModel.isOcrProcessing.collectAsState()

    var showSaveTextPdfDialog by remember { mutableStateOf(false) }
    var showSaveImagePdfDialog by remember { mutableStateOf(false) }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var cameraPermissionDenied by remember { mutableStateOf(false) }

    val hasCameraPermission = {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    fun decodeUriToBitmap(uri: Uri): android.graphics.Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxDim = 1600
                    val w = info.size.width
                    val h = info.size.height
                    if (w > maxDim || h > maxDim) {
                        val scale = maxDim.toFloat() / maxOf(w, h)
                        decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                    }
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingPhotoUri
        if (success && uri != null) {
            decodeUriToBitmap(uri)?.let { bmp ->
                viewModel.setCapturedBitmap(bmp)
            }
        }
    }

    fun launchCameraCapture() {
        val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val photoFile = File(cameraDir, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            photoFile
        )
        pendingPhotoUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraPermissionDenied = !granted
        if (granted) {
            launchCameraCapture()
        }
    }

    // Zero-permission Android Photo Picker for selecting an existing document photo
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            decodeUriToBitmap(uri)?.let { bmp ->
                viewModel.setCapturedBitmap(bmp)
            }
        }
    }

    val displayBitmap = filteredBitmap ?: capturedBitmap

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Document & OCR Scanner", fontWeight = FontWeight.Bold) },
                actions = {
                    if (displayBitmap != null) {
                        IconButton(
                            onClick = { viewModel.processOcr() },
                            enabled = !isOcrProcessing,
                            modifier = Modifier.testTag("ocr_process_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = "Run OCR", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            )
        },
        modifier = modifier
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // Scanner Frame / Preview Box
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (displayBitmap != null) {
                        Image(
                            bitmap = displayBitmap.asImageBitmap(),
                            contentDescription = "Scanned Document Preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.DocumentScanner,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                "Capture or Choose a Page",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Take a photo with your camera or pick an image to convert to PDF or extract text.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    // Target Frame Overlay
                    Box(
                        modifier = Modifier
                            .fillMaxSize(0.9f)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Camera Permission Denied Notice
            if (cameraPermissionDenied) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "Camera Permission Required",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "Allow camera access to scan physical documents, or pick an existing photo from your library.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                Text("Grant Camera")
                            }
                            TextButton(onClick = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                                context.startActivity(intent)
                            }) {
                                Text("App Settings")
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Real Capture / Pick Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (hasCameraPermission()) {
                            cameraPermissionDenied = false
                            launchCameraCapture()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("capture_photo_button")
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Camera Scan")
                }

                OutlinedButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pick_image_button")
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Choose Photo")
                }
            }

            if (displayBitmap != null) {
                Spacer(modifier = Modifier.height(16.dp))

                // Contrast Filter Controls
                Text("Enhance Filter", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("DOCUMENT_CLEAN", "HIGH_CONTRAST", "B_W", "ORIGINAL")) { filter ->
                        FilterChip(
                            selected = ocrFilter == filter,
                            onClick = { viewModel.setOcrFilter(filter) },
                            label = { Text(filter.replace("_", " ")) },
                            modifier = Modifier.testTag("filter_chip_$filter")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Save Scanned Image directly as PDF (works offline)
                OutlinedButton(
                    onClick = { showSaveImagePdfDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_scan_image_pdf_button")
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save Scan Image as PDF")
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Extract Text with AI OCR
                Button(
                    onClick = { viewModel.processOcr() },
                    enabled = !isOcrProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_ai_ocr_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    if (isOcrProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Extracting Text...")
                    } else {
                        Icon(Icons.Default.DocumentScanner, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Extract Text (Gemini OCR)")
                    }
                }
            }

            ocrError?.let { errorMsg ->
                Spacer(modifier = Modifier.height(16.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        text = errorMsg,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Extracted Text Result Card
            extractedText?.let { text ->
                Spacer(modifier = Modifier.height(20.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Extracted Text", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Button(
                                onClick = { showSaveTextPdfDialog = true },
                                modifier = Modifier.testTag("export_ocr_pdf_button")
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Export PDF", fontSize = 12.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = text,
                            onValueChange = { viewModel.updateOcrExtractedText(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .testTag("ocr_text_output")
                        )
                    }
                }
            }
        }
    }

    if (showSaveImagePdfDialog) {
        var pdfTitle by remember { mutableStateOf("Scan_${System.currentTimeMillis() / 1000}") }
        AlertDialog(
            onDismissRequest = { showSaveImagePdfDialog = false },
            title = { Text("Save Scan as PDF") },
            text = {
                OutlinedTextField(
                    value = pdfTitle,
                    onValueChange = { pdfTitle = it },
                    label = { Text("PDF Document Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("scan_save_title_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveCapturedImageAsPdf(pdfTitle) { newId ->
                            onOpenPdf(newId)
                        }
                        showSaveImagePdfDialog = false
                    },
                    enabled = pdfTitle.isNotBlank()
                ) {
                    Text("Save PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveImagePdfDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSaveTextPdfDialog) {
        var pdfTitle by remember { mutableStateOf("OCR_Document_${System.currentTimeMillis() / 1000}") }
        AlertDialog(
            onDismissRequest = { showSaveTextPdfDialog = false },
            title = { Text("Save OCR Text as PDF") },
            text = {
                OutlinedTextField(
                    value = pdfTitle,
                    onValueChange = { pdfTitle = it },
                    label = { Text("PDF Document Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ocr_save_title_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveOcrTextAsPdf(pdfTitle) { newId ->
                            onOpenPdf(newId)
                        }
                        showSaveTextPdfDialog = false
                    },
                    enabled = pdfTitle.isNotBlank(),
                    modifier = Modifier.testTag("confirm_save_ocr_pdf")
                ) {
                    Text("Create PDF")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveTextPdfDialog = false }) { Text("Cancel") }
            }
        )
    }
}
