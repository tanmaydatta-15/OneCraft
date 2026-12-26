/*
 * OneCraft — Google ML Kit Default Document Scanner Launcher
 * Launches Google Play Services' built-in Document Scanner (SCANNER_MODE_FULL, RESULT_FORMAT_PDF),
 * saves the scanned PDF into Download/OneCraft/, and opens it straight in PdfCraft.
 */
package com.tanmaydatta.onecraft.ui.pdf

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.tanmaydatta.onecraft.ui.studio.OneCraftStorageExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun rememberMlKitDocumentScannerLauncher(
    onPdfSavedAndOpen: (Uri, String) -> Unit,
    onMessage: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val scannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_CANCELED) {
            return@rememberLauncherForActivityResult
        }
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            onMessage("Scan cancelled")
            return@rememberLauncherForActivityResult
        }
        val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
        val pdfUri = scanResult?.pdf?.uri
        if (pdfUri == null) {
            onMessage("No PDF was returned by the document scanner")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(pdfUri)?.use { it.readBytes() }
                        ?: error("Unable to read scanned PDF")
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val displayName = "Scan_$stamp.pdf"
                    val uri = OneCraftStorageExporter.saveBytesToDocuments(
                        context = context,
                        displayName = displayName,
                        mimeType = "application/pdf",
                        bytes = bytes,
                    ).getOrThrow()
                    uri to displayName
                }
            }
            saved.onSuccess { (savedUri, fileName) ->
                onMessage("Saved $fileName to Download/OneCraft")
                onPdfSavedAndOpen(savedUri, fileName)
            }.onFailure { err ->
                onMessage("Could not save scanned PDF: ${err.message ?: "storage error"}")
            }
        }
    }

    return {
        val activity = context.findHostActivity()
        if (activity == null) {
            onMessage("Unable to launch Google Document Scanner from this context")
        } else {
            val options = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(30)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build()
            runCatching {
                GmsDocumentScanning.getClient(options)
                    .getStartScanIntent(activity)
                    .addOnSuccessListener { intentSender ->
                        runCatching {
                            scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                        }.onFailure { err ->
                            onMessage("Document scanner unavailable: ${err.message ?: "Play Services error"}")
                        }
                    }
                    .addOnFailureListener { err ->
                        onMessage("Google Document Scanner unavailable (check Play Services): ${err.message ?: "unsupported device"}")
                    }
            }.onFailure { err ->
                onMessage("Google Document Scanner unavailable: ${err.message ?: "Play Services error"}")
            }
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
