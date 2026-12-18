package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.PdfDocumentEntity
import com.example.ui.PdfViewModel
import com.example.ui.theme.FavoriteGold
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WarningAmber
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentsScreen(
    viewModel: PdfViewModel,
    onOpenPdf: (PdfDocumentEntity) -> Unit,
    onOpenScanner: () -> Unit,
    onOpenVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val documents by viewModel.allDocuments.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val isImporting by viewModel.isImporting.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val unlockedPasswords by viewModel.unlockedDocPasswords.collectAsState()

    var isGridView by remember { mutableStateOf(false) }
    var showMergeDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var showUnlockDialog by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var docPendingDelete by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var docPendingExport by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var importCategory by remember { mutableStateOf("Work") }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Real Android Storage Access Framework (SAF) PDF picker
    val pdfPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val cat = if (selectedCategory in listOf("Work", "Legal", "Finance", "Scans")) {
                selectedCategory
            } else {
                importCategory
            }
            viewModel.importPdfsFromUris(uris, category = cat, openFirst = uris.size == 1 && documents.isEmpty())
        }
    }

    // Real SAF document creator for saving a copy to device storage
    val saveCopyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val doc = docPendingExport
        if (uri != null && doc != null) {
            viewModel.exportDocumentToUri(doc, uri)
        }
        docPendingExport = null
    }

    fun shareDocument(doc: PdfDocumentEntity) {
        val file = File(doc.filePath)
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, doc.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share PDF"))
    }

    val categories = listOf("All", "Work", "Legal", "Finance", "Scans", "Favorites")

    val filteredDocs = remember(documents, searchQuery, selectedCategory) {
        documents.filter { doc ->
            val matchesSearch = doc.title.contains(searchQuery, ignoreCase = true) ||
                doc.category.contains(searchQuery, ignoreCase = true)
            val matchesCategory = when (selectedCategory) {
                "All" -> true
                "Favorites" -> doc.isFavorite
                else -> doc.category.equals(selectedCategory, ignoreCase = true)
            }
            matchesSearch && matchesCategory
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "PDF Pro Workspace",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        Text(
                            if (isImporting) "Importing selected PDF..."
                            else "${documents.size} document${if (documents.size == 1) "" else "s"} on device",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isImporting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.testTag("open_file_picker_action")
                    ) {
                        Icon(
                            Icons.Outlined.FolderOpen,
                            contentDescription = "Open PDF from Device"
                        )
                    }
                    IconButton(
                        onClick = { isGridView = !isGridView },
                        modifier = Modifier.testTag("toggle_view_button")
                    ) {
                        Icon(
                            if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            contentDescription = "Toggle View"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (documents.size >= 2) {
                    SmallFloatingActionButton(
                        onClick = { showMergeDialog = true },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.testTag("merge_pdf_fab")
                    ) {
                        Icon(Icons.Default.Merge, contentDescription = "Merge PDFs")
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }
                ExtendedFloatingActionButton(
                    onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                    icon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                    text = { Text("Select PDF") },
                    modifier = Modifier.testTag("import_pdf_fab")
                )
            }
        },
        modifier = modifier
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (isImporting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Hero Banner Asset
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(modifier = Modifier.height(110.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hero_banner_1784749397271),
                        contentDescription = "PDF Workspace Banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Read, Annotate & Scan PDFs",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                "Open files from device storage or capture pages with camera",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onOpenScanner,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("hero_ocr_scan_button")
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scan", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                placeholder = { Text("Search your PDFs...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("document_search_input")
            )

            // Category Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { viewModel.setCategory(cat) },
                        label = { Text(cat) },
                        leadingIcon = if (selectedCategory == cat) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        modifier = Modifier.testTag("category_chip_$cat")
                    )
                }
            }

            // Document Count Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${filteredDocs.size} Document${if (filteredDocs.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextButton(onClick = onOpenVault) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Secure Vault")
                }
            }

            // Documents Grid / List / Real Empty State
            if (filteredDocs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Outlined.PictureAsPdf,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (documents.isEmpty()) "No PDF Files Selected Yet" else "No Matching Documents",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (documents.isEmpty()) {
                                "Choose one or more PDF files from your device storage or scan a physical page using your camera."
                            } else {
                                "Try clearing your search or switching category filters."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (documents.isEmpty()) {
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = { pdfPickerLauncher.launch(arrayOf("application/pdf")) },
                                modifier = Modifier.testTag("empty_select_pdf_button")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Choose PDF from Device")
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onOpenScanner,
                                modifier = Modifier.testTag("empty_scan_camera_button")
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Scan with Camera")
                            }
                        }
                    }
                }
            } else if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredDocs, key = { it.id }) { doc ->
                        PdfCardItemGrid(
                            doc = doc,
                            isUnlocked = unlockedPasswords.contains(doc.id),
                            onOpen = {
                                if (doc.isEncrypted && !unlockedPasswords.contains(doc.id)) {
                                    showUnlockDialog = doc
                                } else {
                                    onOpenPdf(doc)
                                }
                            },
                            onToggleFav = { viewModel.toggleFavorite(doc) },
                            onPasswordClick = { showPasswordDialog = doc },
                            onShare = { shareDocument(doc) },
                            onSaveCopy = {
                                docPendingExport = doc
                                saveCopyLauncher.launch("${doc.title}.pdf")
                            },
                            onDelete = { docPendingDelete = doc }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(filteredDocs, key = { it.id }) { doc ->
                        PdfCardItemList(
                            doc = doc,
                            isUnlocked = unlockedPasswords.contains(doc.id),
                            onOpen = {
                                if (doc.isEncrypted && !unlockedPasswords.contains(doc.id)) {
                                    showUnlockDialog = doc
                                } else {
                                    onOpenPdf(doc)
                                }
                            },
                            onToggleFav = { viewModel.toggleFavorite(doc) },
                            onPasswordClick = { showPasswordDialog = doc },
                            onShare = { shareDocument(doc) },
                            onSaveCopy = {
                                docPendingExport = doc
                                saveCopyLauncher.launch("${doc.title}.pdf")
                            },
                            onDelete = { docPendingDelete = doc }
                        )
                    }
                }
            }
        }
    }

    // Dialogs
    if (showMergeDialog) {
        PdfMergerDialog(
            documents = documents,
            onDismiss = { showMergeDialog = false },
            onMerge = { selectedIds, title ->
                viewModel.mergeSelectedDocuments(selectedIds, title)
                showMergeDialog = false
            }
        )
    }

    showPasswordDialog?.let { doc ->
        PasswordProtectionDialog(
            doc = doc,
            onDismiss = { showPasswordDialog = null },
            onSavePassword = { password ->
                viewModel.setDocumentPassword(doc.id, password)
                showPasswordDialog = null
            }
        )
    }

    showUnlockDialog?.let { doc ->
        UnlockPasswordDialog(
            docTitle = doc.title,
            onDismiss = { showUnlockDialog = null },
            onUnlock = { pwd ->
                val success = viewModel.unlockDocumentPassword(doc.id, pwd)
                if (success) {
                    showUnlockDialog = null
                    onOpenPdf(doc)
                }
                success
            }
        )
    }

    docPendingDelete?.let { doc ->
        AlertDialog(
            onDismissRequest = { docPendingDelete = null },
            title = { Text("Remove PDF?") },
            text = { Text("Remove \"${doc.title}\" from your PDF Pro workspace? Any original file outside the app remains untouched.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteDocument(doc)
                        docPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { docPendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun PdfCardItemList(
    doc: PdfDocumentEntity,
    isUnlocked: Boolean,
    onOpen: () -> Unit,
    onToggleFav: () -> Unit,
    onPasswordClick: () -> Unit,
    onShare: () -> Unit,
    onSaveCopy: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("doc_item_${doc.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.PictureAsPdf,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = doc.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (doc.isEncrypted) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            if (isUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                            contentDescription = "Encrypted",
                            tint = if (isUnlocked) SuccessGreen else WarningAmber,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable(onClick = onPasswordClick)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    SuggestionChip(
                        onClick = {},
                        label = { Text(doc.category, fontSize = 10.sp) },
                        modifier = Modifier.height(24.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "${doc.pageCount} pgs  •  ${doc.fileSizeFormatted}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(onClick = onToggleFav) {
                Icon(
                    if (doc.isFavorite) Icons.Default.Star else Icons.Outlined.StarOutline,
                    contentDescription = "Favorite",
                    tint = if (doc.isFavorite) FavoriteGold else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Document options")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (doc.isEncrypted) "Change/Remove Password" else "Lock with Password") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onPasswordClick()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share PDF") },
                        leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onShare()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Save Copy to Device") },
                        leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onSaveCopy()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Remove from Workspace") },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun PdfCardItemGrid(
    doc: PdfDocumentEntity,
    isUnlocked: Boolean,
    onOpen: () -> Unit,
    onToggleFav: () -> Unit,
    onPasswordClick: () -> Unit,
    onShare: () -> Unit,
    onSaveCopy: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("doc_item_grid_${doc.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(100.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.PictureAsPdf,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(42.dp)
                )
                if (doc.isEncrypted) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                            .padding(4.dp)
                    ) {
                        Icon(
                            if (isUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                            contentDescription = null,
                            tint = if (isUnlocked) SuccessGreen else WarningAmber,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = doc.title,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${doc.pageCount} pgs",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row {
                    IconButton(onClick = onToggleFav) {
                        Icon(
                            if (doc.isFavorite) Icons.Default.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Favorite",
                            tint = if (doc.isFavorite) FavoriteGold else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Options", modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Password Lock") },
                                onClick = { menuExpanded = false; onPasswordClick() }
                            )
                            DropdownMenuItem(
                                text = { Text("Share") },
                                onClick = { menuExpanded = false; onShare() }
                            )
                            DropdownMenuItem(
                                text = { Text("Save Copy") },
                                onClick = { menuExpanded = false; onSaveCopy() }
                            )
                            DropdownMenuItem(
                                text = { Text("Remove") },
                                onClick = { menuExpanded = false; onDelete() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PdfMergerDialog(
    documents: List<PdfDocumentEntity>,
    onDismiss: () -> Unit,
    onMerge: (List<Long>, String) -> Unit
) {
    val selectedDocIds = remember { mutableStateListOf<Long>() }
    var mergedTitle by remember { mutableStateOf("Merged_Document") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Merge PDF Documents") },
        text = {
            Column {
                OutlinedTextField(
                    value = mergedTitle,
                    onValueChange = { mergedTitle = it },
                    label = { Text("Merged Document Title") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("merge_title_input")
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text("Select at least 2 documents to merge:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.height(200.dp)) {
                    items(documents) { doc ->
                        val isSelected = selectedDocIds.contains(doc.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isSelected) selectedDocIds.remove(doc.id) else selectedDocIds.add(doc.id)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = {
                                    if (it) selectedDocIds.add(doc.id) else selectedDocIds.remove(doc.id)
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(doc.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onMerge(selectedDocIds.toList(), mergedTitle) },
                enabled = selectedDocIds.size >= 2 && mergedTitle.isNotBlank(),
                modifier = Modifier.testTag("confirm_merge_button")
            ) {
                Text("Merge ${selectedDocIds.size} Files")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun PasswordProtectionDialog(
    doc: PdfDocumentEntity,
    onDismiss: () -> Unit,
    onSavePassword: (String) -> Unit
) {
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Document Password Lock") },
        text = {
            Column {
                Text("Protect '${doc.title}' inside your workspace with a password.", fontSize = 13.sp)
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (Leave blank to remove)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pdf_password_input")
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSavePassword(password) }, modifier = Modifier.testTag("save_password_button")) {
                Text(if (password.isBlank()) "Remove Lock" else "Lock PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun UnlockPasswordDialog(
    docTitle: String,
    onDismiss: () -> Unit,
    onUnlock: (String) -> Boolean
) {
    var passwordInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Password Protected File") },
        text = {
            Column {
                Text("'$docTitle' requires your password to open.", fontSize = 13.sp)
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = {
                        passwordInput = it
                        errorMessage = null
                    },
                    label = { Text("Enter Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    isError = errorMessage != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("unlock_password_input")
                )
                errorMessage?.let {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val success = onUnlock(passwordInput)
                    if (!success) errorMessage = "Incorrect password."
                },
                modifier = Modifier.testTag("confirm_unlock_button")
            ) {
                Text("Unlock")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
