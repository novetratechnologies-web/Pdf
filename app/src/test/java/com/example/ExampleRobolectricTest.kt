package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.PdfEngine
import com.example.pdfengine.PdfImportResult
import com.example.ui.PdfViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("PDF Pro", appName)
    }

    @Test
    fun `viewmodel starts with no mocked documents and requires user vault pin`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("pdf_pro_vault", Context.MODE_PRIVATE).edit().clear().commit()

        val viewModel = PdfViewModel(app)
        assertTrue(viewModel.allDocuments.value.isEmpty())
        assertFalse(viewModel.hasVaultPin.value)
        assertFalse(viewModel.unlockVault("1234"))
        assertFalse(viewModel.unlockVault("0000"))

        assertTrue(viewModel.createOrUpdateVaultPin("5678"))
        assertTrue(viewModel.hasVaultPin.value)
        assertTrue(viewModel.vaultUnlocked.value)
        viewModel.lockVault()
        assertFalse(viewModel.vaultUnlocked.value)
        assertFalse(viewModel.unlockVault("1234"))
        assertTrue(viewModel.unlockVault("5678"))
    }

    @Test
    fun `importPdfFromUri rejects empty or missing files and formats sizes cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val emptyFile = File(context.cacheDir, "empty.pdf").apply { writeBytes(ByteArray(0)) }
        val emptyResult = PdfEngine.importPdfFromUri(context, Uri.fromFile(emptyFile))
        assertTrue(emptyResult is PdfImportResult.Error)

        val missingResult = PdfEngine.importPdfFromUri(
            context,
            Uri.fromFile(File(context.cacheDir, "does_not_exist.pdf"))
        )
        assertTrue(missingResult is PdfImportResult.Error)

        assertEquals("500 KB", PdfEngine.formatFileSize(500 * 1024L))
        assertEquals("2.0 MB", PdfEngine.formatFileSize(2 * 1024 * 1024L))

        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawColor(Color.WHITE)
        }
        val filtered = PdfEngine.applyFilterToBitmap(bmp, "B_W")
        assertEquals(64, filtered.width)
        assertEquals(64, filtered.height)
    }
}
