package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.example.ui.PdfViewModel
import com.example.ui.screens.CollaborationScreen
import com.example.ui.screens.DocumentsScreen
import com.example.ui.screens.OcrScannerScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.VaultAndSyncScreen
import com.example.ui.theme.PdfProTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PdfViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            PdfProTheme {
                val selectedDoc by viewModel.selectedDoc.collectAsState()
                var selectedTab by remember { mutableIntStateOf(0) }

                BackHandler(enabled = selectedDoc != null) {
                    viewModel.selectDocument(null)
                }

                if (selectedDoc != null) {
                    PdfViewerScreen(
                        viewModel = viewModel,
                        doc = selectedDoc!!,
                        onBack = { viewModel.selectDocument(null) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Scaffold(
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = {
                                        Icon(
                                            if (selectedTab == 0) Icons.Default.Description else Icons.Outlined.Description,
                                            contentDescription = "Documents"
                                        )
                                    },
                                    label = { Text("Documents") },
                                    modifier = Modifier.testTag("nav_documents")
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    icon = {
                                        Icon(
                                            if (selectedTab == 1) Icons.Default.CameraAlt else Icons.Outlined.CameraAlt,
                                            contentDescription = "OCR Scanner"
                                        )
                                    },
                                    label = { Text("OCR Scan") },
                                    modifier = Modifier.testTag("nav_ocr_scan")
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    icon = {
                                        Icon(
                                            if (selectedTab == 2) Icons.Default.Groups else Icons.Outlined.Groups,
                                            contentDescription = "Review & Activity"
                                        )
                                    },
                                    label = { Text("Review") },
                                    modifier = Modifier.testTag("nav_collaboration")
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 3,
                                    onClick = { selectedTab = 3 },
                                    icon = {
                                        Icon(
                                            if (selectedTab == 3) Icons.Default.Lock else Icons.Outlined.Lock,
                                            contentDescription = "Vault & Storage"
                                        )
                                    },
                                    label = { Text("Vault") },
                                    modifier = Modifier.testTag("nav_vault_sync")
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    ) { innerPadding ->
                        val screenModifier = Modifier.padding(innerPadding)
                        when (selectedTab) {
                            0 -> DocumentsScreen(
                                viewModel = viewModel,
                                onOpenPdf = { doc -> viewModel.selectDocument(doc) },
                                onOpenScanner = { selectedTab = 1 },
                                onOpenVault = { selectedTab = 3 },
                                modifier = screenModifier
                            )
                            1 -> OcrScannerScreen(
                                viewModel = viewModel,
                                onOpenPdf = { docId ->
                                    val doc = viewModel.allDocuments.value.find { it.id == docId }
                                    if (doc != null) viewModel.selectDocument(doc)
                                },
                                modifier = screenModifier
                            )
                            2 -> CollaborationScreen(
                                viewModel = viewModel,
                                onOpenPdf = { doc -> viewModel.selectDocument(doc) },
                                modifier = screenModifier
                            )
                            3 -> VaultAndSyncScreen(
                                viewModel = viewModel,
                                onOpenPdf = { doc -> viewModel.selectDocument(doc) },
                                modifier = screenModifier
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val uri: Uri? = intent.data ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) {
                viewModel.importPdfsFromUris(listOf(uri), category = "Work", openFirst = true)
            }
        }
    }
}
