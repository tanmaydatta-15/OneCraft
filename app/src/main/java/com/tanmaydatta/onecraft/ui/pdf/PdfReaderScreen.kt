/*
 * OneCraft — 1-to-1 pdfcraft-android Docs / PDF Studio Entry Point
 * Wraps ONLY Docs / PDF Studio in PdfcraftTheme with statusBarsPadding + navigationBarsPadding.
 * Passes an inline Back callback directly into PdfCraft's header Rows (zero overlapping pill).
 */
package com.tanmaydatta.onecraft.ui.pdf

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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

    val launchDocumentScanner = rememberMlKitDocumentScannerLauncher(
        onPdfSavedAndOpen = { savedUri, displayName ->
            onDocumentSaved(savedUri, displayName)
            vm.open(savedUri)
        },
        onMessage = { msg ->
            vm.tell(msg)
        },
    )

    androidx.compose.runtime.DisposableEffect(vm, launchDocumentScanner) {
        vm.externalScanLauncher = launchDocumentScanner
        onDispose {
            if (vm.externalScanLauncher === launchDocumentScanner) {
                vm.externalScanLauncher = null
            }
        }
    }

    LaunchedEffect(initialUri) {
        if (initialUri != null) {
            vm.open(initialUri)
        }
    }

    LaunchedEffect(vm, context) {
        for (intent in vm.intents) {
            runCatching {
                context.startActivity(intent)
            }.onFailure {
                vm.tell(context.getString(com.tanmaydatta.onecraft.R.string.main_error_no_app))
            }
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
                onExitToOneCraft = onBack,
                onDocumentSaved = onDocumentSaved,
            )
        }
    }
}
