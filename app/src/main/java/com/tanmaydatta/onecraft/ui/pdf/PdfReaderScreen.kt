/*
 * OneCraft — 1-to-1 pdfcraft-android Docs / PDF Studio Entry Point
 * Wraps ONLY Docs / PDF Studio in PdfcraftTheme with statusBarsPadding + navigationBarsPadding.
 * Keeps a clean Back button back to OneCraft's main shell without touching OneCraft's theme/dock.
 */
package com.tanmaydatta.onecraft.ui.pdf

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tanmaydatta.onecraft.pdfcraft.core.PdfCraftRuntime
import com.tanmaydatta.onecraft.pdfcraft.ui.AppRoot
import com.tanmaydatta.onecraft.pdfcraft.ui.AppViewModel
import com.tanmaydatta.onecraft.pdfcraft.ui.PdfcraftTheme
import com.tanmaydatta.onecraft.pdfcraft.ui.ThemeChoice
import com.tanmaydatta.onecraft.pdfcraft.ui.pdfColors
import com.tanmaydatta.onecraft.ui.studio.PdfStudioInitialAction

@Composable
fun PdfReaderScreen(
    initialUri: Uri?,
    initialPdfAction: PdfStudioInitialAction,
    defaultEInkMode: Boolean,
    onBack: () -> Unit,
    onDocumentSaved: (Uri, String) -> Unit,
) {
    if (initialPdfAction == PdfStudioInitialAction.TRUST_STORE) {
        TrustStoreInspectorScreen(
            onBack = onBack,
            eInkMode = defaultEInkMode,
        )
        return
    }

    val context = LocalContext.current
    remember(context) {
        PdfCraftRuntime.init(context)
        true
    }
    val vm: AppViewModel = viewModel()

    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            vm.open(uri)
        }
    }

    val pickSignatureImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            vm.importSignatureImage(uri)
        }
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null) {
            vm.open(initialUri)
        }
    }

    val atRoot = vm.document == null && vm.toolScreen == null && vm.signaturePad == null &&
        vm.certSign == null && !vm.idCreate && !vm.settingsOpen && !vm.showLicences
    BackHandler(enabled = atRoot) {
        onBack()
    }

    PdfcraftTheme(
        choice = if (defaultEInkMode) ThemeChoice.Light else ThemeChoice.System,
        eInk = defaultEInkMode,
    ) {
        val c = pdfColors
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(c.surface)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            AppRoot(
                vm = vm,
                onBrowse = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                onPickSignatureImage = {
                    pickSignatureImageLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
            )
            if (atRoot) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = c.surfaceRaised,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 12.dp, top = 8.dp)
                        .testTag("pdfcraft_back_to_onecraft"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to OneCraft",
                            tint = c.icon,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "OneCraft",
                            color = c.text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}
