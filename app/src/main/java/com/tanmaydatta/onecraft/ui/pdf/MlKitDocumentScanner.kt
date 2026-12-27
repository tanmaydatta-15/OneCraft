/*
 * OneCraft — Document Scanner Stub (FOSS Build)
 * Proprietary Google Play Services ML Kit Document Scanner is excluded in this FOSS build.
 */
package com.tanmaydatta.onecraft.ui.pdf

import android.net.Uri
import androidx.compose.runtime.Composable

@Composable
fun rememberMlKitDocumentScannerLauncher(
    onPdfSavedAndOpen: (Uri, String) -> Unit,
    onMessage: (String) -> Unit,
): () -> Unit {
    return {
        onMessage(
            "Google Document Scanner is not available in this FOSS build. " +
                "Import a PDF or convert camera images to PDF instead."
        )
    }
}
