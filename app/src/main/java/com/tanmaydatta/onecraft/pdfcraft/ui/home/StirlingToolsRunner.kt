/*
 * OneCraft — Stirling-PDF Offline Tools Runner inside PdfCraft's Tools Tab
 * Exposes every offline operation from StirlingPdfExtendedEngine, StirlingPdfEngine,
 * and PdfToolsEngine directly from PdfCraft's Tools tab with real execution and zero stubs.
 */
package com.tanmaydatta.onecraft.pdfcraft.ui.home

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.tanmaydatta.onecraft.docs.PdfAcroFormFieldUi
import com.tanmaydatta.onecraft.docs.PdfBookmarkEntry
import com.tanmaydatta.onecraft.docs.PdfDetailedReport
import com.tanmaydatta.onecraft.docs.PdfToolsEngine
import com.tanmaydatta.onecraft.docs.StirlingPdfEngine
import com.tanmaydatta.onecraft.docs.StirlingPdfExtendedEngine
import com.tanmaydatta.onecraft.pdfcraft.ui.AppViewModel
import com.tanmaydatta.onecraft.pdfcraft.ui.LucideIcons
import com.tanmaydatta.onecraft.pdfcraft.ui.pdfColors
import com.tanmaydatta.onecraft.ui.studio.PdfCompareScreen
import com.tanmaydatta.onecraft.ui.studio.StirlingAcroFormDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingAdvancedSplitDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingBatesWatermarkDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingBookmarksEditorDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingCompressLevelDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingCropScaleDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingExportFormatDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingFlattenDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingMetadataDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingOddEvenMergeDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingPageNumbersDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingPatternRedactDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingProtectPdfDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingQrStampDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingRemoveBlankPagesDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingRotateDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingSanitizeDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingUnlockPdfDialog
import com.tanmaydatta.onecraft.ui.studio.StirlingWatermarkDialog
import kotlinx.coroutines.launch

/** PdfCraft-matching blue icon tint used across the Stirling-PDF section. */
val StirlingToolAccent = Color(0xFF1473E6)

enum class StirlingToolItem(
    val id: String,
    val title: String,
    val about: String,
    val icon: ImageVector,
    val categories: Set<String>,
) {
    // --- StirlingPdfExtendedEngine tools ---
    SPLIT_ADVANCED(
        "split_advanced",
        "Split PDF",
        "Ranges, parts, chapters, grid or max KB",
        Icons.Rounded.ContentCut,
        setOf("Edit"),
    ),
    ROTATE_PAGES(
        "rotate_pages",
        "Rotate / Auto-Rotate",
        "Rotate selected pages or detect direction",
        LucideIcons.RotateCw,
        setOf("Edit"),
    ),
    PAGE_NUMBERS(
        "page_numbers",
        "Page Numbers",
        "Custom {n}/{total} headers & footers",
        Icons.Rounded.FormatListNumbered,
        setOf("Edit"),
    ),
    REMOVE_BLANK(
        "remove_blank",
        "Remove Blank Pages",
        "Auto-detect and drop empty white pages",
        LucideIcons.Trash2,
        setOf("Edit"),
    ),
    REVERSE_PAGES(
        "reverse_pages",
        "Reverse Pages",
        "Flip PDF order from last page to first",
        LucideIcons.ArrowUpDown,
        setOf("Edit"),
    ),
    WATERMARK_PRO(
        "watermark_pro",
        "Watermark PDF",
        "Text or image, tiled, angle & opacity",
        Icons.Rounded.WaterDrop,
        setOf("Edit"),
    ),
    FLATTEN(
        "flatten",
        "Flatten PDF",
        "Flatten forms or full rasterize pages",
        Icons.Rounded.Layers,
        setOf("Edit", "Security"),
    ),
    REMOVE_IMAGES(
        "remove_images",
        "Remove Images",
        "Strip embedded images cleanly",
        Icons.Rounded.HideImage,
        setOf("Edit", "Convert"),
    ),
    METADATA_INFO(
        "metadata_info",
        "Metadata & Info",
        "Inspect fonts/perms & edit metadata",
        LucideIcons.Info,
        setOf("Read", "Edit"),
    ),
    BOOKMARKS_TOC(
        "bookmarks_toc",
        "Bookmarks / TOC",
        "Add, edit & save PDF outline entries",
        LucideIcons.Bookmark,
        setOf("Read", "Edit"),
    ),
    DECOMPRESS(
        "decompress",
        "Decompress Streams",
        "Expand stream compression filters",
        LucideIcons.FileArchive,
        setOf("Convert"),
    ),
    PROTECT_AES256(
        "protect_aes256",
        "Protect (AES-256)",
        "Password lock & granular permissions",
        LucideIcons.FileLock2,
        setOf("Security", "Edit"),
    ),
    EXPORT_FORMAT(
        "export_format",
        "Export Formats",
        "DOCX, RTF, HTML, MD, TXT, XLSX, PPTX",
        LucideIcons.FileOutput,
        setOf("Convert"),
    ),

    // --- StirlingPdfEngine tools ---
    MERGE_PDF(
        "merge_pdf",
        "Merge PDFs",
        "Combine multiple PDFs into one file",
        LucideIcons.Combine,
        setOf("Create", "Edit"),
    ),
    REORDER_DELETE(
        "reorder_delete",
        "Reorder & Delete",
        "Arrange, rotate or drop pages",
        LucideIcons.LayoutGrid,
        setOf("Edit"),
    ),
    ODD_EVEN_MERGE(
        "odd_even_merge",
        "Odd-Even Merge",
        "Interleave duplex front & back scans",
        LucideIcons.Combine,
        setOf("Create", "Edit"),
    ),
    CROP_SCALE(
        "crop_scale",
        "Crop & Scale",
        "Trim margins & resize to A4/Letter/A5",
        LucideIcons.Crop,
        setOf("Edit"),
    ),
    COMPRESS_LEVEL(
        "compress_level",
        "Compress (4 Levels)",
        "Shrink PDF with before/after size",
        LucideIcons.FileArchive,
        setOf("Convert"),
    ),
    UNLOCK(
        "unlock",
        "Unlock PDF",
        "Remove password protection offline",
        Icons.Rounded.LockOpen,
        setOf("Security", "Edit"),
    ),
    PATTERN_REDACT(
        "pattern_redact",
        "Auto-Redact Pattern",
        "Find & black-out text or regex matches",
        Icons.Rounded.Block,
        setOf("Security", "Edit"),
    ),
    SANITIZE(
        "sanitize",
        "Sanitize PDF",
        "Strip metadata, scripts, links & notes",
        LucideIcons.ShieldCheck,
        setOf("Security"),
    ),
    BATES_WATERMARK(
        "bates_watermark",
        "Bates Stamp",
        "Sequential legal numbering & mark",
        LucideIcons.FileText,
        setOf("Edit"),
    ),
    QR_STAMP(
        "qr_stamp",
        "QR Code Stamp",
        "Embed offline scannable QR code",
        Icons.Rounded.QrCode2,
        setOf("Edit"),
    ),
    ACROFORM(
        "acroform",
        "Fill Form Fields",
        "Edit interactive text & checkboxes",
        LucideIcons.FilePenLine,
        setOf("Edit"),
    ),
    EXTRACT_IMAGES(
        "extract_images",
        "Extract Images",
        "Save embedded images to gallery",
        LucideIcons.Images,
        setOf("Convert"),
    ),
    IMAGES_TO_PDF(
        "images_to_pdf",
        "Images → PDF",
        "Convert photos into a single PDF",
        LucideIcons.FilePlus2,
        setOf("Create", "Convert"),
    ),
    PDF_TO_IMAGES(
        "pdf_to_images",
        "PDF → Images",
        "Export every page as PNG images",
        LucideIcons.Image,
        setOf("Convert"),
    ),
    SEARCHABLE_OCR(
        "searchable_ocr",
        "Searchable OCR",
        "Add offline ML Kit text layer",
        LucideIcons.ScanText,
        setOf("OCR", "Convert"),
    ),
    EXTRACT_TEXT(
        "extract_text",
        "Extract Text (.txt)",
        "Export full selectable or OCR text",
        LucideIcons.FileText,
        setOf("OCR", "Convert"),
    ),
    COMPARE_PDF(
        "compare_pdf",
        "Compare PDFs",
        "Visual heatmap & line-by-line text diff",
        Icons.Rounded.Compare,
        setOf("Read", "OCR"),
    ),
}

private class StirlingRunnerState(
    val tool: StirlingToolItem,
    val uri: Uri,
    val name: String,
    val pageCount: Int,
)

@Composable
fun rememberStirlingToolsController(
    vm: AppViewModel,
    onDocumentSaved: ((Uri, String) -> Unit)? = null,
): (StirlingToolItem) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingTool by remember { mutableStateOf<StirlingToolItem?>(null) }
    var active by remember { mutableStateOf<StirlingRunnerState?>(null) }
    var busyMessage by remember { mutableStateOf<String?>(null) }
    var metadataReport by remember { mutableStateOf<PdfDetailedReport?>(null) }
    var loadedBookmarks by remember { mutableStateOf<List<PdfBookmarkEntry>>(emptyList()) }
    var acroFormFields by remember { mutableStateOf<List<PdfAcroFormFieldUi>>(emptyList()) }
    var compareUri by remember { mutableStateOf<Uri?>(null) }
    var compareName by remember { mutableStateOf<String?>(null) }
    var showCompare by remember { mutableStateOf(false) }
    var showOddEven by remember { mutableStateOf(false) }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    fun stemOf(name: String): String =
        name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "Document" }

    fun notifySaved(uri: Uri, name: String) {
        onDocumentSaved?.invoke(uri, name)
        vm.scanLocal(force = true)
    }

    fun dismissActive() {
        active = null
        metadataReport = null
        acroFormFields = emptyList()
        loadedBookmarks = emptyList()
        showOddEven = false
        showCompare = false
    }

    fun executeDirectForUri(tool: StirlingToolItem, uri: Uri, displayName: String) {
        val stem = stemOf(displayName)
        when (tool) {
            StirlingToolItem.REVERSE_PAGES -> scope.launch {
                busyMessage = "Reversing page order…"
                val outName = "${stem}_Reversed.pdf"
                StirlingPdfExtendedEngine.reversePdfPages(context, uri, outName)
                    .onSuccess { u ->
                        notifySaved(u, outName)
                        toast("Saved $outName")
                    }
                    .onFailure { toast("Reverse failed: ${it.message}") }
                busyMessage = null
            }

            StirlingToolItem.EXTRACT_IMAGES -> scope.launch {
                busyMessage = "Extracting embedded images…"
                PdfToolsEngine.extractEmbeddedImages(context, uri, stem)
                    .onSuccess { list -> toast("Extracted ${list.size} image(s) to Pictures/OneCraft") }
                    .onFailure { toast("Extract failed: ${it.message}") }
                busyMessage = null
            }

            StirlingToolItem.REMOVE_IMAGES -> scope.launch {
                busyMessage = "Removing embedded images…"
                val outName = "${stem}_NoImages.pdf"
                StirlingPdfExtendedEngine.removeAllImages(context, uri, outName)
                    .onSuccess { (u, cnt) ->
                        notifySaved(u, outName)
                        toast("Removed $cnt image(s) → $outName")
                    }
                    .onFailure { toast("Remove images failed: ${it.message}") }
                busyMessage = null
            }

            StirlingToolItem.DECOMPRESS -> scope.launch {
                busyMessage = "Decompressing PDF streams…"
                val outName = "${stem}_Decompressed.pdf"
                StirlingPdfExtendedEngine.decompressPdf(context, uri, outName)
                    .onSuccess { (u, sizes) ->
                        notifySaved(u, outName)
                        toast("Decompressed: ${sizes.first / 1024} KB → ${sizes.second / 1024} KB")
                    }
                    .onFailure { toast("Decompress failed: ${it.message}") }
                busyMessage = null
            }

            StirlingToolItem.PDF_TO_IMAGES -> scope.launch {
                busyMessage = "Exporting pages as images…"
                PdfToolsEngine.exportPdfAsImages(context, uri, stem, longImage = false)
                    .onSuccess { list -> toast("Saved ${list.size} image(s) to Pictures/OneCraft") }
                    .onFailure { toast("Export images failed: ${it.message}") }
                busyMessage = null
            }

            StirlingToolItem.SEARCHABLE_OCR -> scope.launch {
                busyMessage = "Running offline ML Kit OCR…"
                val outName = "${stem}_OCR.pdf"
                StirlingPdfEngine.createSearchableOcrPdf(context, uri, outName)
                    .onSuccess { u ->
                        notifySaved(u, outName)
                        toast("Saved searchable OCR PDF: $outName")
                    }
                    .onFailure { toast("OCR failed: ${it.message}") }
                busyMessage = null
            }

            StirlingToolItem.EXTRACT_TEXT -> scope.launch {
                busyMessage = "Extracting text to .txt…"
                StirlingPdfEngine.extractAllTextToFile(context, uri, stem)
                    .onSuccess { toast("Saved extracted text file to Downloads") }
                    .onFailure { toast("Extract text failed: ${it.message}") }
                busyMessage = null
            }

            StirlingToolItem.METADATA_INFO -> scope.launch {
                busyMessage = "Inspecting PDF metadata…"
                val info = PdfToolsEngine.inspectPdf(context, uri).getOrNull()
                StirlingPdfExtendedEngine.inspectDetailedInfo(context, uri)
                    .onSuccess { report ->
                        metadataReport = report
                        active = StirlingRunnerState(tool, uri, displayName, info?.pageCount ?: report.pageCount)
                    }
                    .onFailure { toast("Metadata read failed: ${it.message}") }
                busyMessage = null
            }

            StirlingToolItem.BOOKMARKS_TOC -> scope.launch {
                busyMessage = "Loading PDF bookmarks…"
                val info = PdfToolsEngine.inspectPdf(context, uri).getOrNull()
                loadedBookmarks = StirlingPdfExtendedEngine.readBookmarks(context, uri).getOrDefault(emptyList())
                active = StirlingRunnerState(tool, uri, displayName, (info?.pageCount ?: 1).coerceAtLeast(1))
                busyMessage = null
            }

            StirlingToolItem.ACROFORM -> scope.launch {
                busyMessage = "Reading form fields…"
                val info = PdfToolsEngine.inspectPdf(context, uri).getOrNull()
                StirlingPdfEngine.listAcroFormFields(context, uri)
                    .onSuccess { fields ->
                        if (fields.isEmpty()) {
                            toast("No interactive AcroForm fields found in this PDF")
                        } else {
                            acroFormFields = fields
                            active = StirlingRunnerState(tool, uri, displayName, (info?.pageCount ?: 1).coerceAtLeast(1))
                        }
                    }
                    .onFailure { toast("Form read failed: ${it.message}") }
                busyMessage = null
            }

            StirlingToolItem.COMPARE_PDF -> {
                compareUri = uri
                compareName = displayName
                showCompare = true
            }

            else -> scope.launch {
                val info = PdfToolsEngine.inspectPdf(context, uri).getOrNull()
                active = StirlingRunnerState(tool, uri, displayName, (info?.pageCount ?: 1).coerceAtLeast(1))
            }
        }
    }

    val singlePdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val tool = pendingTool ?: return@rememberLauncherForActivityResult
        pendingTool = null
        if (uri != null) {
            val name = resolveDisplayName(context, uri)
            executeDirectForUri(tool, uri, name)
        }
    }

    val multiPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        pendingTool = null
        if (uris.size < 2) {
            if (uris.isNotEmpty()) toast("Select at least 2 PDFs to merge")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            busyMessage = "Merging ${uris.size} PDFs…"
            val outName = "Merged_${System.currentTimeMillis()}.pdf"
            PdfToolsEngine.mergePdfs(context, uris, outName)
                .onSuccess { u ->
                    notifySaved(u, outName)
                    toast("Merged ${uris.size} PDFs → $outName")
                }
                .onFailure { toast("Merge failed: ${it.message}") }
            busyMessage = null
        }
    }

    val multiImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        pendingTool = null
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            busyMessage = "Building PDF from ${uris.size} image(s)…"
            val outName = "Images_${System.currentTimeMillis()}.pdf"
            PdfToolsEngine.imagesToPdf(context, uris, outName)
                .onSuccess { u ->
                    notifySaved(u, outName)
                    toast("Saved $outName")
                }
                .onFailure { toast("Images → PDF failed: ${it.message}") }
            busyMessage = null
        }
    }

    val launcher: (StirlingToolItem) -> Unit = { tool ->
        when (tool) {
            StirlingToolItem.REORDER_DELETE -> vm.toolForFile(FileTool.Organize)
            StirlingToolItem.MERGE_PDF -> {
                pendingTool = tool
                runCatching { multiPdfPicker.launch(arrayOf("application/pdf")) }
            }
            StirlingToolItem.IMAGES_TO_PDF -> {
                pendingTool = tool
                runCatching {
                    multiImagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                }
            }
            StirlingToolItem.ODD_EVEN_MERGE -> showOddEven = true
            StirlingToolItem.COMPARE_PDF -> {
                compareUri = null
                compareName = null
                showCompare = true
            }
            else -> {
                pendingTool = tool
                runCatching { singlePdfPicker.launch(arrayOf("application/pdf")) }
            }
        }
    }

    if (showCompare) {
        BackHandler { dismissActive() }
        Box(Modifier.fillMaxSize().background(pdfColors.surface)) {
            PdfCompareScreen(
                initialUriA = compareUri,
                initialNameA = compareName,
                onBack = { dismissActive() },
            )
        }
    }

    if (showOddEven) {
        StirlingOddEvenMergeDialog(
            currentPdfUri = null,
            currentPdfName = null,
            onDismiss = { showOddEven = false },
            onMerge = { oddUri, evenUri, reverseEven ->
                showOddEven = false
                scope.launch {
                    busyMessage = "Interleaving odd & even pages…"
                    val outName = "OddEven_${System.currentTimeMillis()}.pdf"
                    StirlingPdfEngine.mergeOddEvenPdfs(context, oddUri, evenUri, reverseEven, outName)
                        .onSuccess { u ->
                            notifySaved(u, outName)
                            toast("Saved $outName")
                        }
                        .onFailure { toast("Odd-Even merge failed: ${it.message}") }
                    busyMessage = null
                }
            },
        )
    }

    val state = active
    if (state != null) {
        val stem = stemOf(state.name)
        when (state.tool) {
            StirlingToolItem.SPLIT_ADVANCED -> StirlingAdvancedSplitDialog(
                pageCount = state.pageCount,
                onDismiss = { dismissActive() },
                onRunSplit = { mode, rangeSpec, equalParts, grid, maxSizeKb ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Splitting PDF (${mode.label})…"
                        StirlingPdfExtendedEngine.splitPdf(
                            context = context,
                            sourceUri = state.uri,
                            baseName = stem,
                            mode = mode,
                            rangeSpec = rangeSpec,
                            equalParts = equalParts,
                            sectionGrid = grid,
                            maxSizeKb = maxSizeKb,
                        ).onSuccess { list ->
                            list.forEach { (u, n) -> notifySaved(u, n) }
                            toast("Created ${list.size} split PDF file(s)")
                        }.onFailure { toast("Split failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.ROTATE_PAGES -> StirlingRotateDialog(
                onDismiss = { dismissActive() },
                onRotate = { angle, pageSpec ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Rotating pages by ${angle}°…"
                        val outName = "${stem}_Rotated.pdf"
                        StirlingPdfExtendedEngine.rotatePdf(context, state.uri, angle, pageSpec, outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Saved $outName")
                            }
                            .onFailure { toast("Rotate failed: ${it.message}") }
                        busyMessage = null
                    }
                },
                onAutoRotate = {
                    dismissActive()
                    scope.launch {
                        busyMessage = "Detecting text orientation…"
                        val outName = "${stem}_AutoRotated.pdf"
                        StirlingPdfExtendedEngine.autoRotatePdfByTextDirection(context, state.uri, outName)
                            .onSuccess { (u, changed) ->
                                notifySaved(u, outName)
                                toast("Auto-rotated $changed page(s) → $outName")
                            }
                            .onFailure { toast("Auto-rotate failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.PAGE_NUMBERS -> StirlingPageNumbersDialog(
                onDismiss = { dismissActive() },
                onApply = { opts ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Adding page numbers…"
                        val outName = "${stem}_Numbered.pdf"
                        StirlingPdfExtendedEngine.addPageNumbers(context, state.uri, opts, outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Saved $outName")
                            }
                            .onFailure { toast("Page numbers failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.REMOVE_BLANK -> StirlingRemoveBlankPagesDialog(
                onDismiss = { dismissActive() },
                onRun = { threshold ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Scanning for blank pages…"
                        val outName = "${stem}_NoBlanks.pdf"
                        StirlingPdfExtendedEngine.removeBlankPages(context, state.uri, threshold, outName)
                            .onSuccess { (u, removed) ->
                                notifySaved(u, outName)
                                toast("Removed $removed blank page(s) → $outName")
                            }
                            .onFailure { toast("Remove blank failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.WATERMARK_PRO -> StirlingWatermarkDialog(
                onDismiss = { dismissActive() },
                onApply = { opts ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Applying watermark…"
                        val outName = "${stem}_Watermarked.pdf"
                        StirlingPdfExtendedEngine.applyWatermark(context, state.uri, opts, outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Saved $outName")
                            }
                            .onFailure { toast("Watermark failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.FLATTEN -> StirlingFlattenDialog(
                onDismiss = { dismissActive() },
                onFlatten = { rasterize ->
                    dismissActive()
                    scope.launch {
                        busyMessage = if (rasterize) "Rasterizing PDF pages…" else "Flattening form fields…"
                        val outName = "${stem}_Flattened.pdf"
                        StirlingPdfExtendedEngine.flattenPdf(context, state.uri, rasterize, outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Saved $outName")
                            }
                            .onFailure { toast("Flatten failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.METADATA_INFO -> metadataReport?.let { report ->
                StirlingMetadataDialog(
                    report = report,
                    onDismiss = { dismissActive() },
                    onSaveMetadata = { snapshot ->
                        dismissActive()
                        scope.launch {
                            busyMessage = "Updating metadata…"
                            val outName = "${stem}_Metadata.pdf"
                            StirlingPdfExtendedEngine.updateMetadata(context, state.uri, snapshot, outName)
                                .onSuccess { u ->
                                    notifySaved(u, outName)
                                    toast("Saved $outName")
                                }
                                .onFailure { toast("Metadata save failed: ${it.message}") }
                            busyMessage = null
                        }
                    },
                )
            }

            StirlingToolItem.BOOKMARKS_TOC -> StirlingBookmarksEditorDialog(
                initialBookmarks = loadedBookmarks,
                pageCount = state.pageCount,
                currentPageIndex = 0,
                onDismiss = { dismissActive() },
                onJumpToPage = { /* standalone Tools launch */ },
                onSaveBookmarks = { updated ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Saving bookmarks / TOC…"
                        val outName = "${stem}_Bookmarks.pdf"
                        StirlingPdfExtendedEngine.saveBookmarks(context, state.uri, updated, outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Saved ${updated.size} bookmark(s) → $outName")
                            }
                            .onFailure { toast("Bookmarks save failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.PROTECT_AES256 -> StirlingProtectPdfDialog(
                onDismiss = { dismissActive() },
                onProtect = { opts ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Encrypting PDF (AES-256)…"
                        val outName = "${stem}_Protected.pdf"
                        StirlingPdfExtendedEngine.protectPdfAes256(context, state.uri, opts, outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Encrypted & saved $outName")
                            }
                            .onFailure { toast("Protect failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.EXPORT_FORMAT -> StirlingExportFormatDialog(
                onDismiss = { dismissActive() },
                onExport = { fmt ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Exporting to ${fmt.label}…"
                        StirlingPdfExtendedEngine.exportPdfToFormat(context, state.uri, stem, fmt)
                            .onSuccess { (u, outName) ->
                                notifySaved(u, outName)
                                toast("Exported $outName")
                            }
                            .onFailure { toast("Export failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.PATTERN_REDACT -> StirlingPatternRedactDialog(
                onDismiss = { dismissActive() },
                onRunPatternRedact = { query, useRegex ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Searching matches to redact…"
                        StirlingPdfEngine.findRedactionMatchesByPattern(context, state.uri, query, useRegex)
                            .onSuccess { boxes ->
                                if (boxes.isEmpty()) {
                                    toast("No matching text found to redact")
                                } else {
                                    busyMessage = "Burning ${boxes.size} redaction(s)…"
                                    val outName = "${stem}_Redacted.pdf"
                                    StirlingPdfEngine.burnRedactionsToPdf(context, state.uri, boxes, outName)
                                        .onSuccess { u ->
                                            notifySaved(u, outName)
                                            toast("Redacted ${boxes.size} match(es) → $outName")
                                        }
                                        .onFailure { toast("Redact failed: ${it.message}") }
                                }
                            }
                            .onFailure { toast("Pattern search failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.SANITIZE -> StirlingSanitizeDialog(
                onDismiss = { dismissActive() },
                onSanitize = { meta, js, annots, links ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Sanitizing PDF…"
                        val outName = "${stem}_Sanitized.pdf"
                        StirlingPdfEngine.sanitizePdf(context, state.uri, outName, meta, js, annots, links)
                            .onSuccess { report ->
                                notifySaved(report.outputUri, report.outputName)
                                toast(
                                    "Sanitized: ${report.removedAnnotationsCount} notes, ${report.removedLinksCount} links removed",
                                )
                            }
                            .onFailure { toast("Sanitize failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.BATES_WATERMARK -> StirlingBatesWatermarkDialog(
                onDismiss = { dismissActive() },
                onApply = { bates, mark ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Applying Bates stamp…"
                        val outName = "${stem}_Bates.pdf"
                        StirlingPdfEngine.applyBatesAndWatermark(context, state.uri, bates, mark, outputName = outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Saved $outName")
                            }
                            .onFailure { toast("Bates stamp failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.CROP_SCALE -> StirlingCropScaleDialog(
                onDismiss = { dismissActive() },
                onApply = { size, w, h, cropFrac ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Cropping & scaling pages…"
                        val outName = "${stem}_Resized.pdf"
                        StirlingPdfEngine.cropAndScalePdf(context, state.uri, size, w, h, cropFrac, outputName = outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Saved $outName")
                            }
                            .onFailure { toast("Crop & scale failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.QR_STAMP -> StirlingQrStampDialog(
                currentPageNumber = 1,
                onDismiss = { dismissActive() },
                onStampQr = { content, caption, allPages ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Embedding QR code…"
                        val outName = "${stem}_QR.pdf"
                        StirlingPdfEngine.stampQrCode(context, state.uri, content, if (allPages) null else 0, caption, outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Saved $outName")
                            }
                            .onFailure { toast("QR stamp failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.ACROFORM -> StirlingAcroFormDialog(
                fields = acroFormFields,
                onDismiss = { dismissActive() },
                onSaveForm = { values, checks, flatten ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Saving form fields…"
                        val outName = "${stem}_Filled.pdf"
                        StirlingPdfEngine.fillAcroFormFields(context, state.uri, values, checks, flatten, outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Saved $outName")
                            }
                            .onFailure { toast("Form save failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.COMPRESS_LEVEL -> StirlingCompressLevelDialog(
                onDismiss = { dismissActive() },
                onCompress = { level ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Compressing (${level.label})…"
                        val outName = "${stem}_Compressed.pdf"
                        StirlingPdfEngine.compressPdfWithLevel(context, state.uri, level, outName)
                            .onSuccess { res ->
                                notifySaved(res.outputUri, res.outputName)
                                toast(
                                    "Compressed: ${res.beforeBytes / 1024} KB → ${res.afterBytes / 1024} KB",
                                )
                            }
                            .onFailure { toast("Compress failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            StirlingToolItem.UNLOCK -> StirlingUnlockPdfDialog(
                onDismiss = { dismissActive() },
                onUnlock = { password ->
                    dismissActive()
                    scope.launch {
                        busyMessage = "Unlocking PDF…"
                        val outName = "${stem}_Unlocked.pdf"
                        StirlingPdfEngine.unlockPasswordPdf(context, state.uri, password, outName)
                            .onSuccess { u ->
                                notifySaved(u, outName)
                                toast("Unlocked & saved $outName")
                            }
                            .onFailure { toast("Unlock failed: ${it.message}") }
                        busyMessage = null
                    }
                },
            )

            else -> dismissActive()
        }
    }

    busyMessage?.let { msg ->
        Dialog(onDismissRequest = {}) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = pdfColors.surface,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = StirlingToolAccent,
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(msg, color = pdfColors.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    return launcher
}

private fun resolveDisplayName(context: Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull().orEmpty().ifBlank {
        uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "Document.pdf" }
    }
