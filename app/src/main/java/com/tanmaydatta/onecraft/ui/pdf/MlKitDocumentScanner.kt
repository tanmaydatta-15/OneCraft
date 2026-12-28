/*
 * OneCraft — Document Scanner Stub
 * External document scanner SDK is not bundled in this slim build.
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
            "Document scanner is not bundled in this build. " +
                "Import a PDF or convert camera images to PDF instead."
        )
    }
}
