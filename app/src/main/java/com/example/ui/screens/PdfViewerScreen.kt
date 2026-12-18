package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.graphics.toColorInt
import com.example.data.PdfDocumentEntity
import com.example.ui.PdfViewModel
import com.example.ui.theme.SuccessGreen
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    viewModel: PdfViewModel,
    doc: PdfDocumentEntity,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pageBitmap by viewModel.pageBitmap.collectAsState()
    val pageRenderError by viewModel.pageRenderError.collectAsState()
    val currentPageIndex by viewModel.currentPageIndex.collectAsState()
    val isNightMode by viewModel.isNightMode.collectAsState()
    val annotations by viewModel.currentDocAnnotations.collectAsState()
    val comments by viewModel.currentDocComments.collectAsState()
    val signatures by viewModel.allSignatures.collectAsState()
    val aiSummary by viewModel.aiSummary.collectAsState()
    val aiSummaryError by viewModel.aiSummaryError.collectAsState()
    val isAiSummarizing by viewModel.isAiSummarizing.collectAsState()

    var activeTool by remember { mutableStateOf("VIEW") }
    var strokeColor by remember { mutableStateOf(Color.Red) }
    var strokeWidth by remember { mutableStateOf(6f) }

    var showSignaturesSheet by remember { mutableStateOf(false) }
    var showDrawSignatureDialog by remember { mutableStateOf(false) }
    var showAiSummarySheet by remember { mutableStateOf(false) }
    var showCommentDrawer by remember { mutableStateOf(false) }
    var showAddCommentDialog by remember { mutableStateOf(false) }

    val currentPath = remember { mutableStateListOf<Offset>() }

    fun shareCurrentPdf() {
        val file = File(doc.filePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, doc.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share PDF"))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            doc.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1
                        )
                        Text(
                            "Page ${currentPageIndex + 1} of ${doc.pageCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("pdf_viewer_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { shareCurrentPdf() },
                        modifier = Modifier.testTag("share_pdf_button")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share PDF")
                    }
                    IconButton(
                        onClick = {
                            showAiSummarySheet = true
                            viewModel.generateAiSummary()
                        },
                        modifier = Modifier.testTag("ai_summary_button")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "AI Summary", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(
                        onClick = { viewModel.toggleNightMode() },
                        modifier = Modifier.testTag("night_mode_button")
                    ) {
                        Icon(
                            if (isNightMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Night Mode"
                        )
                    }
                    IconButton(onClick = { showCommentDrawer = true }) {
                        BadgedBox(
                            badge = {
                                if (comments.isNotEmpty()) {
                                    Badge { Text("${comments.size}") }
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Comment, contentDescription = "Comments")
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    AnimatedVisibility(visible = activeTool == "PEN" || activeTool == "HIGHLIGHT") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(Color.Red, Color.Yellow, Color.Green, Color.Blue, Color.Black).forEach { c ->
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(c)
                                            .border(
                                                width = if (strokeColor == c) 2.dp else 0.dp,
                                                color = MaterialTheme.colorScheme.primary,
                                                shape = CircleShape
                                            )
                                            .clickable { strokeColor = c }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(4f, 8f, 16f).forEach { w ->
                                    FilterChip(
                                        selected = strokeWidth == w,
                                        onClick = { strokeWidth = w },
                                        label = { Text("${w.toInt()}pt") }
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { activeTool = "VIEW" },
                            modifier = Modifier.testTag("tool_view")
                        ) {
                            Icon(
                                Icons.Default.PanTool,
                                contentDescription = "Pan/View",
                                tint = if (activeTool == "VIEW") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { activeTool = "PEN" },
                            modifier = Modifier.testTag("tool_pen")
                        ) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Ink Pen",
                                tint = if (activeTool == "PEN") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { activeTool = "HIGHLIGHT" },
                            modifier = Modifier.testTag("tool_highlight")
                        ) {
                            Icon(
                                Icons.Default.Highlight,
                                contentDescription = "Highlight",
                                tint = if (activeTool == "HIGHLIGHT") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { showSignaturesSheet = true },
                            modifier = Modifier.testTag("tool_signature")
                        ) {
                            Icon(
                                Icons.Default.Draw,
                                contentDescription = "Digital Signature",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                        IconButton(
                            onClick = { showAddCommentDialog = true },
                            modifier = Modifier.testTag("tool_add_comment")
                        ) {
                            Icon(
                                Icons.Default.AddComment,
                                contentDescription = "Add Note",
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { viewModel.changePage(currentPageIndex - 1) },
                            enabled = currentPageIndex > 0,
                            modifier = Modifier.testTag("prev_page")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Previous Page")
                        }

                        Text(
                            "Page ${currentPageIndex + 1} / ${doc.pageCount}",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )

                        IconButton(
                            onClick = { viewModel.changePage(currentPageIndex + 1) },
                            enabled = currentPageIndex < doc.pageCount - 1,
                            modifier = Modifier.testTag("next_page")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next Page")
                        }
                    }
                }
            }
        },
        modifier = modifier
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(if (isNightMode) Color(0xFF121212) else Color(0xFFE2E8F0)),
            contentAlignment = Alignment.Center
        ) {
            when {
                pageRenderError != null -> {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = pageRenderError ?: "Unable to open PDF",
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(onClick = onBack) {
                            Text("Return to Documents")
                        }
                    }
                }
                pageBitmap != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = pageBitmap!!.asImageBitmap(),
                            contentDescription = "PDF Page ${currentPageIndex + 1}",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                        )

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(activeTool) {
                                    if (activeTool == "PEN" || activeTool == "HIGHLIGHT") {
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                currentPath.clear()
                                                currentPath.add(offset)
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                currentPath.add(change.position)
                                            },
                                            onDragEnd = {
                                                if (currentPath.isNotEmpty()) {
                                                    val pointsStr = currentPath.joinToString(";") { "${it.x},${it.y}" }
                                                    viewModel.addAnnotation(
                                                        type = activeTool,
                                                        colorHex = "#${strokeColor.toArgb().toUInt().toString(16)}",
                                                        strokeWidth = strokeWidth,
                                                        pointsJson = pointsStr,
                                                        textContent = "",
                                                        boundsJson = ""
                                                    )
                                                    currentPath.clear()
                                                }
                                            }
                                        )
                                    }
                                }
                        ) {
                            annotations.filter { it.pageIndex == currentPageIndex }.forEach { ann ->
                                if (ann.pointsJson.isNotBlank()) {
                                    val points = ann.pointsJson.split(";").mapNotNull { p ->
                                        val coords = p.split(",")
                                        if (coords.size == 2) {
                                            Offset(coords[0].toFloatOrNull() ?: 0f, coords[1].toFloatOrNull() ?: 0f)
                                        } else null
                                    }
                                    if (points.size > 1) {
                                        val path = androidx.compose.ui.graphics.Path().apply {
                                            moveTo(points[0].x, points[0].y)
                                            for (i in 1 until points.size) {
                                                lineTo(points[i].x, points[i].y)
                                            }
                                        }
                                        val col = try {
                                            Color(ann.colorHex.toColorInt())
                                        } catch (_: Exception) {
                                            Color.Red
                                        }
                                        drawPath(
                                            path = path,
                                            color = if (ann.type == "HIGHLIGHT") col.copy(alpha = 0.4f) else col,
                                            style = Stroke(width = ann.strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                        )
                                    }
                                }
                            }

                            if (currentPath.size > 1) {
                                val path = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(currentPath[0].x, currentPath[0].y)
                                    for (i in 1 until currentPath.size) {
                                        lineTo(currentPath[i].x, currentPath[i].y)
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = if (activeTool == "HIGHLIGHT") strokeColor.copy(alpha = 0.4f) else strokeColor,
                                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }

                        val hasSignature = annotations.any { it.type == "SIGNATURE" }
                        if (hasSignature) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = SuccessGreen.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Digitally Signed", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                else -> {
                    CircularProgressIndicator()
                }
            }
        }
    }

    if (showSignaturesSheet) {
        ModalBottomSheet(onDismissRequest = { showSignaturesSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text("Saved Digital Signatures", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))

                if (signatures.isEmpty()) {
                    Text("No signatures saved yet. Draw your signature to sign documents.", fontSize = 13.sp)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(signatures) { sig ->
                            Card(
                                modifier = Modifier
                                    .width(180.dp)
                                    .clickable {
                                        viewModel.addAnnotation(
                                            type = "SIGNATURE",
                                            colorHex = "#1E40AF",
                                            strokeWidth = 6f,
                                            pointsJson = sig.svgPathData,
                                            textContent = sig.title,
                                            boundsJson = "20,20,150,60"
                                        )
                                        showSignaturesSheet = false
                                    },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Icon(Icons.Default.Draw, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(sig.title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("Seal: ${sig.sealType}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        showSignaturesSheet = false
                        showDrawSignatureDialog = true
                    },
                    modifier = Modifier.fillMaxWidth().testTag("create_new_signature_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Draw New Digital Signature")
                }
            }
        }
    }

    if (showDrawSignatureDialog) {
        DrawSignatureModal(
            onDismiss = { showDrawSignatureDialog = false },
            onSave = { title, pathData ->
                viewModel.saveNewSignature(title, pathData, "OFFICIAL_CERTIFIED")
                showDrawSignatureDialog = false
            }
        )
    }

    if (showAiSummarySheet) {
        ModalBottomSheet(onDismissRequest = { showAiSummarySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI Page Summary", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(16.dp))

                when {
                    isAiSummarizing -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Analyzing page ${currentPageIndex + 1}...")
                        }
                    }
                    aiSummaryError != null -> {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                        ) {
                            Text(
                                text = aiSummaryError ?: "",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                    else -> {
                        Text(
                            aiSummary ?: "No summary available.",
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 22.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                Button(onClick = { showAiSummarySheet = false }, modifier = Modifier.fillMaxWidth()) {
                    Text("Close")
                }
            }
        }
    }

    if (showCommentDrawer) {
        ModalBottomSheet(onDismissRequest = { showCommentDrawer = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Document Notes (${comments.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(onClick = {
                        showCommentDrawer = false
                        showAddCommentDialog = true
                    }) {
                        Text("Add Note")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                if (comments.isEmpty()) {
                    Text("No notes added to this PDF yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    comments.forEach { c ->
                        CommentItemCard(
                            comment = c,
                            onToggleResolved = { viewModel.toggleCommentResolved(c) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }

    if (showAddCommentDialog) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCommentDialog = false },
            title = { Text("Add Document Note") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Note for Page ${currentPageIndex + 1}") },
                    modifier = Modifier.fillMaxWidth().testTag("comment_text_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.addComment(doc.id, text)
                        showAddCommentDialog = false
                    },
                    enabled = text.isNotBlank(),
                    modifier = Modifier.testTag("submit_comment_button")
                ) {
                    Text("Save Note")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCommentDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun DrawSignatureModal(
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var title by remember { mutableStateOf("My Signature") }
    val pathPoints = remember { mutableStateListOf<Offset>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw Digital Signature") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Signature Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("sig_title_input")
                )

                Spacer(modifier = Modifier.height(12.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, Color.Gray, RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset -> pathPoints.add(offset) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    pathPoints.add(change.position)
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (pathPoints.size > 1) {
                            val p = androidx.compose.ui.graphics.Path().apply {
                                moveTo(pathPoints[0].x, pathPoints[0].y)
                                for (i in 1 until pathPoints.size) {
                                    lineTo(pathPoints[i].x, pathPoints[i].y)
                                }
                            }
                            drawPath(p, color = Color.Blue, style = Stroke(width = 6f, cap = StrokeCap.Round))
                        }
                    }
                    if (pathPoints.isEmpty()) {
                        Text(
                            "Sign with finger inside box",
                            color = Color.Gray,
                            fontSize = 12.sp,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val pathData = pathPoints.joinToString(";") { "${it.x},${it.y}" }
                    onSave(title, pathData)
                },
                enabled = pathPoints.isNotEmpty() && title.isNotBlank(),
                modifier = Modifier.testTag("save_signature_button")
            ) {
                Text("Save Signature")
            }
        },
        dismissButton = {
            TextButton(onClick = { pathPoints.clear() }) { Text("Clear") }
        }
    )
}
