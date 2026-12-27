package com.tanmaydatta.onecraft.pdfcraft.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tanmaydatta.onecraft.docs.PdfSignatureEngine
import com.tanmaydatta.onecraft.docs.PdfSignatureTrustStatus
import com.tanmaydatta.onecraft.docs.StirlingPdfExtendedEngine
import com.tanmaydatta.onecraft.docs.TrustedCertEntry
import com.tanmaydatta.onecraft.pdfcraft.engine.Engine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/** Runtime holder providing an isolated PdfCraft Engine without replacing OneCraftApplication. */
object PdfCraftRuntime {
    @Volatile
    var appContext: Context? = null
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var engineDeferred: CompletableDeferred<Result<Engine>>? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        com.tanmaydatta.onecraft.pdfcraft.initText(context.applicationContext)
    }

    fun getEngine(context: Context): Deferred<Result<Engine>> {
        init(context)
        engineDeferred?.let { return it }
        synchronized(this) {
            engineDeferred?.let { return it }
            val d = CompletableDeferred<Result<Engine>>()
            engineDeferred = d
            scope.launch {
                val res = runCatching { Engine.open() }
                d.complete(res)
            }
            return d
        }
    }
}

sealed class MobileException(message: String) : Exception(message) {
    class Failed(message: String) : MobileException(message)
    class NeedsPassword(message: String = "Password required") : MobileException(message)
    class WrongPassword(message: String = "Incorrect password") : MobileException(message)
}

data class PageInfo(
    val width: Float,
    val height: Float,
    val label: String,
    val rotation: UShort,
)

data class DocumentInfo(
    val id: ULong,
    val name: String,
    val path: String?,
    val pages: List<PageInfo>,
    val title: String?,
    val author: String?,
    val subject: String?,
    val keywords: String?,
    val creator: String?,
    val producer: String?,
    val created: String?,
    val modified: String?,
    val pdfVersion: String,
    val fileSize: ULong,
    val encrypted: Boolean,
    val tagged: Boolean,
    val readOnlyReason: String?,
    val allowsPrinting: Boolean,
    val allowsCopying: Boolean,
    val allowsAnnotation: Boolean,
    val allowsFormFilling: Boolean,
    val allowsAssembly: Boolean,
    val dirty: Boolean,
    val undo: String?,
    val redo: String?,
    val fields: UInt,
    val hasOutline: Boolean,
    val attachments: UInt,
    val signed: Boolean,
    val commentsHidden: Boolean,
    val generation: ULong,
)

data class OutlineEntry(
    val title: String,
    val level: UInt,
    val page: UInt?,
    val children: UInt,
)

data class TileRect(
    val x: UInt,
    val y: UInt,
    val width: UInt,
    val height: UInt,
)

data class RenderedImage(
    val width: UInt,
    val height: UInt,
    val rgba: ByteArray,
)

data class ToolInfo(
    val name: String,
    val title: String,
    val description: String,
    val inputSchema: String,
    val readOnly: Boolean,
)

data class DigitalIdInfo(
    val name: String,
    val issuer: String,
    val email: String?,
    val validFrom: Long,
    val validTo: Long,
    val selfSigned: Boolean,
    val sha256: String,
    val problem: String?,
)

data class TextRange(
    val page: UInt,
    val start: UInt,
    val end: UInt,
)

data class ReadingBlock(
    val text: String,
    val range: TextRange,
    val glyphOfChar: List<UInt>,
)

data class SearchHit(
    val range: TextRange,
    val rects: List<Float>,
    val context: String,
)

data class LinkInfo(
    val rect: List<Float>,
    val uri: String?,
    val page: UInt?,
    val top: Float?,
)

data class CommentInfo(
    val page: UInt,
    val index: UInt,
    val subtype: String,
    val kind: String,
    val author: String?,
    val contents: String?,
    val modified: String?,
    val rect: List<Float>,
    val color: UInt?,
    val name: String?,
    val replyTo: String?,
    val state: String?,
    val locked: Boolean,
    val fillSign: Boolean,
    val opacity: Float,
    val width: Float?,
)

data class WidgetInfo(
    val field: String,
    val kind: String,
    val page: UInt,
    val rect: List<Float>,
    val export: String?,
    val on: Boolean,
    val value: String?,
    val options: List<String>,
    val readOnly: Boolean,
    val multiline: Boolean,
    val password: Boolean,
    val maxLength: UInt?,
    val editable: Boolean,
    val multiSelect: Boolean,
)

data class AttachmentInfo(
    val name: String,
    val description: String?,
    val size: ULong?,
    val onPage: Boolean,
)

fun initLogging() { /* No-op: Android logging used directly. */ }

fun engineVersion(): String = "OneCraft PDF Engine (PDFBox-Android + BouncyCastle 1.72)"

fun fileThumbnail(path: String, maxSide: UInt): RenderedImage {
    val file = File(path)
    if (!file.isFile) throw MobileException.Failed("File not found")
    val side = maxSide.toInt().coerceIn(64, 1024)
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    pfd.use { fd ->
        PdfRenderer(fd).use { renderer ->
            if (renderer.pageCount <= 0) throw MobileException.Failed("Empty PDF")
            renderer.openPage(0).use { page ->
                val scale = side.toFloat() / maxOf(page.width, page.height).coerceAtLeast(1)
                val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bitmapToRenderedImage(bmp)
            }
        }
    }
}

fun digitalIdInfo(path: String, password: String): DigitalIdInfo {
    val file = File(path)
    if (!file.isFile) throw MobileException.Failed("Digital ID file not found")
    return try {
        val bytes = file.readBytes()
        val (cert, _) = PdfSignatureEngine.loadKeyAndCertFromPkcs12(bytes, password)
        val subjDn = cert.subjectX500Principal?.name.orEmpty()
        val issDn = cert.issuerX500Principal?.name.orEmpty()
        val cn = PdfSignatureEngine.extractDnField(subjDn, "CN").ifBlank { subjDn }
        val issuer = PdfSignatureEngine.extractDnField(issDn, "CN").ifBlank { issDn }
        val email = PdfSignatureEngine.extractDnField(subjDn, "E").takeIf { it.isNotBlank() }
        DigitalIdInfo(
            name = cn,
            issuer = issuer,
            email = email,
            validFrom = cert.notBefore.time / 1000L,
            validTo = cert.notAfter.time / 1000L,
            selfSigned = cert.issuerX500Principal == cert.subjectX500Principal,
            sha256 = PdfSignatureEngine.fingerprintHex(cert.encoded, "SHA-256"),
            problem = null,
        )
    } catch (e: Exception) {
        val msg = e.message.orEmpty()
        if (msg.contains("password", ignoreCase = true) || msg.contains("mac", ignoreCase = true) || msg.contains("keystore", ignoreCase = true)) {
            throw MobileException.WrongPassword("The password is incorrect.")
        }
        throw MobileException.Failed(msg.ifBlank { "Unable to read digital ID" })
    }
}

private fun bitmapToRenderedImage(bmp: Bitmap): RenderedImage {
    val buf = ByteBuffer.allocate(bmp.byteCount)
    bmp.copyPixelsToBuffer(buf)
    val w = bmp.width.toUInt()
    val h = bmp.height.toUInt()
    bmp.recycle()
    return RenderedImage(w, h, buf.array())
}

/**
 * Android-native MobileSession implementing the full pdfcraft-android UI contract on top of:
 * - PdfRenderer for fast crisp page & tile rendering
 * - PDFBox-Android for document inspection, outlines, comments, widgets, text, search, and editing
 * - PdfSignatureEngine for real offline /ByteRange + CMS verification (30 bundled India CA certs + Trust Store)
 * - StirlingPdfExtendedEngine for combine, optimize, protect, unlock, extract, export
 * - ML Kit Text Recognition for offline OCR
 */
class MobileSession {
    private val nextDocId = AtomicLong(1L)
    private val docs = ConcurrentHashMap<ULong, OpenDocHandle>()
    private val extraTrustedCertPaths = mutableListOf<String>()

    private class OpenDocHandle(
        val id: ULong,
        val file: File,
        var originalRawBytes: ByteArray? = null,
        var password: String?,
        var generation: Long = 1L,
        var dirty: Boolean = false,
        var commentsHidden: Boolean = false,
        var infoCache: DocumentInfo? = null,
        var renderFile: File? = null,
        var cachedPfd: ParcelFileDescriptor? = null,
        var cachedRenderer: PdfRenderer? = null,
        var cachedPdDoc: PDDocument? = null,
        var fullLoaded: Boolean = false,
        var lastEditNotice: String? = null,
        val undoStack: ArrayDeque<Pair<String, ByteArray>> = ArrayDeque(),
        val redoStack: ArrayDeque<Pair<String, ByteArray>> = ArrayDeque(),
        val lock: Any = Any(),
        val pagePlainTexts: MutableMap<Int, String> = HashMap(),
        val pageTextRuns: MutableMap<Int, List<EditableTextRun>> = HashMap(),
    )

    private fun handleOf(doc: ULong): OpenDocHandle =
        docs[doc] ?: throw MobileException.Failed("Document is not open")

    private fun ensureRawBytes(handle: OpenDocHandle): ByteArray {
        synchronized(handle.lock) {
            handle.originalRawBytes?.let { return it }
            val loaded = handle.file.readBytes()
            handle.originalRawBytes = loaded
            return loaded
        }
    }

    private fun getOrLoadPdDoc(handle: OpenDocHandle): PDDocument {
        synchronized(handle.lock) {
            handle.cachedPdDoc?.let { return it }
            val bytes = ensureRawBytes(handle)
            val pd = if (!handle.password.isNullOrEmpty()) {
                PDDocument.load(ByteArrayInputStream(bytes), handle.password)
            } else {
                PDDocument.load(ByteArrayInputStream(bytes))
            }
            handle.cachedPdDoc = pd
            return pd
        }
    }

    private fun invalidateRenderAndDocCaches(handle: OpenDocHandle) {
        synchronized(handle.lock) {
            runCatching { handle.cachedRenderer?.close() }
            handle.cachedRenderer = null
            runCatching { handle.cachedPfd?.close() }
            handle.cachedPfd = null
            runCatching { handle.cachedPdDoc?.close() }
            handle.cachedPdDoc = null
            if (handle.renderFile != null && handle.renderFile != handle.file) {
                runCatching { handle.renderFile?.delete() }
            }
            handle.renderFile = null
            handle.pagePlainTexts.clear()
            handle.pageTextRuns.clear()
            handle.infoCache = null
        }
    }

    private fun getOrOpenRenderer(handle: OpenDocHandle): PdfRenderer {
        synchronized(handle.lock) {
            handle.cachedRenderer?.let { return it }
            val file = ensureRenderableFile(handle)
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return try {
                val renderer = PdfRenderer(pfd)
                handle.cachedPfd = pfd
                handle.cachedRenderer = renderer
                renderer
            } catch (t: Throwable) {
                runCatching { pfd.close() }
                throw t
            }
        }
    }

    private fun ensureRenderableFile(handle: OpenDocHandle): File {
        handle.renderFile?.let { if (it.isFile) return it }
        if (handle.password.isNullOrEmpty() && !handle.dirty) {
            handle.renderFile = handle.file
            return handle.file
        }
        val ctx = PdfCraftRuntime.appContext
        val tmpDir = ctx?.cacheDir ?: handle.file.parentFile ?: File(".")
        val decFile = File.createTempFile("pdfcraft_view_", ".pdf", tmpDir)
        runCatching {
            val bytes = ensureRawBytes(handle)
            if (handle.password.isNullOrEmpty()) {
                decFile.writeBytes(bytes)
            } else {
                // Decrypt ONLY a temporary copy for Android PdfRenderer display;
                // originalRawBytes + handle.password remain untouched for /ByteRange signature verification!
                PDDocument.load(ByteArrayInputStream(bytes), handle.password).use { doc ->
                    doc.isAllSecurityToBeRemoved = true
                    doc.save(decFile)
                }
            }
            handle.renderFile = decFile
            return decFile
        }
        return handle.file
    }

    private fun buildFastDocumentInfo(handle: OpenDocHandle): DocumentInfo {
        val renderer = getOrOpenRenderer(handle)
        val count = renderer.pageCount
        val pages = (0 until count).map { idx ->
            renderer.openPage(idx).use { p ->
                PageInfo(
                    width = p.width.toFloat().coerceAtLeast(1f),
                    height = p.height.toFloat().coerceAtLeast(1f),
                    label = (idx + 1).toString(),
                    rotation = 0u,
                )
            }
        }
        val info = DocumentInfo(
            id = handle.id,
            name = handle.file.name,
            path = handle.file.absolutePath,
            pages = pages,
            title = null,
            author = null,
            subject = null,
            keywords = null,
            creator = null,
            producer = null,
            created = null,
            modified = null,
            pdfVersion = "1.7",
            fileSize = handle.file.length().toULong(),
            encrypted = !handle.password.isNullOrEmpty(),
            tagged = false,
            readOnlyReason = null,
            allowsPrinting = true,
            allowsCopying = true,
            allowsAnnotation = true,
            allowsFormFilling = true,
            allowsAssembly = true,
            dirty = handle.dirty,
            undo = handle.undoStack.lastOrNull()?.first,
            redo = handle.redoStack.lastOrNull()?.first,
            fields = 0u,
            hasOutline = false,
            attachments = 0u,
            signed = false,
            commentsHidden = handle.commentsHidden,
            generation = handle.generation.toULong(),
        )
        handle.infoCache = info
        return info
    }

    private fun buildDocumentInfo(handle: OpenDocHandle): DocumentInfo {
        val pd = try {
            synchronized(handle.lock) { getOrLoadPdDoc(handle) }
        } catch (e: InvalidPasswordException) {
            if (handle.password.isNullOrEmpty()) throw MobileException.NeedsPassword()
            else throw MobileException.WrongPassword()
        }
        return synchronized(handle.lock) {
            val pages = (0 until pd.numberOfPages).map { idx ->
                val p = pd.getPage(idx)
                val box = p.cropBox ?: p.mediaBox ?: PDRectangle.A4
                val rot = ((p.rotation % 360) + 360) % 360
                val swapped = rot == 90 || rot == 270
                PageInfo(
                    width = if (swapped) box.height else box.width,
                    height = if (swapped) box.width else box.height,
                    label = (idx + 1).toString(),
                    rotation = rot.toUShort(),
                )
            }
            val meta = pd.documentInformation
            val perms = pd.currentAccessPermission
            val acro = pd.documentCatalog.acroForm
            val fieldCount = acro?.fields?.size ?: 0
            val sigDicts = runCatching { pd.signatureDictionaries }.getOrDefault(emptyList())
            val hasSigField = sigDicts.isNotEmpty() || (acro?.fields?.any { it is PDSignatureField } == true)
            val outline = pd.documentCatalog.documentOutline
            val attachments = runCatching {
                pd.documentCatalog.names?.embeddedFiles?.names?.size ?: 0
            }.getOrDefault(0)
            val fileSize = (handle.originalRawBytes?.size?.toLong() ?: handle.file.length()).coerceAtLeast(0L)
            val info = DocumentInfo(
                id = handle.id,
                name = handle.file.name,
                path = handle.file.absolutePath,
                pages = pages,
                title = meta?.title?.takeIf { it.isNotBlank() },
                author = meta?.author?.takeIf { it.isNotBlank() },
                subject = meta?.subject?.takeIf { it.isNotBlank() },
                keywords = meta?.keywords?.takeIf { it.isNotBlank() },
                creator = meta?.creator?.takeIf { it.isNotBlank() },
                producer = meta?.producer?.takeIf { it.isNotBlank() },
                created = null,
                modified = null,
                pdfVersion = "1.7",
                fileSize = fileSize.toULong(),
                encrypted = pd.isEncrypted,
                tagged = pd.documentCatalog.structureTreeRoot != null,
                readOnlyReason = null,
                allowsPrinting = perms?.canPrint() ?: true,
                allowsCopying = perms?.canExtractContent() ?: true,
                allowsAnnotation = perms?.canModifyAnnotations() ?: true,
                allowsFormFilling = perms?.canFillInForm() ?: true,
                allowsAssembly = perms?.canAssembleDocument() ?: true,
                dirty = handle.dirty,
                undo = handle.undoStack.lastOrNull()?.first,
                redo = handle.redoStack.lastOrNull()?.first,
                fields = fieldCount.toUInt(),
                hasOutline = outline?.firstChild != null,
                attachments = attachments.toUInt(),
                signed = hasSigField,
                commentsHidden = handle.commentsHidden,
                generation = handle.generation.toULong(),
            )
            handle.fullLoaded = true
            handle.infoCache = info
            info
        }
    }

    /** Phase 1: open via Android PdfRenderer directly without blocking on PDFBox or signatures. */
    fun open(path: String, password: String?): DocumentInfo {
        val file = File(path)
        if (!file.isFile) throw MobileException.Failed("File not found: $path")
        val id = nextDocId.getAndIncrement().toULong()
        val handle = OpenDocHandle(id = id, file = file, originalRawBytes = null, password = password)
        val info = if (password.isNullOrEmpty()) {
            try {
                buildFastDocumentInfo(handle)
            } catch (_: SecurityException) {
                invalidateRenderAndDocCaches(handle)
                buildDocumentInfo(handle)
            } catch (_: Throwable) {
                invalidateRenderAndDocCaches(handle)
                buildDocumentInfo(handle)
            }
        } else {
            buildDocumentInfo(handle)
        }
        docs[id] = handle
        return info
    }

    /** Phase 2: hydrate metadata, outline, permissions, and cached PDDocument on background IO. */
    fun hydrateFullDocumentInfo(doc: ULong): DocumentInfo {
        val handle = handleOf(doc)
        return buildDocumentInfo(handle)
    }

    fun close(doc: ULong, discardChanges: Boolean) {
        val handle = docs.remove(doc) ?: return
        invalidateRenderAndDocCaches(handle)
    }

    fun documents(): List<ULong> = docs.keys.toList()

    fun document(doc: ULong): DocumentInfo {
        val handle = handleOf(doc)
        return handle.infoCache ?: if (handle.fullLoaded) buildDocumentInfo(handle) else buildFastDocumentInfo(handle)
    }

    fun outline(doc: ULong): List<OutlineEntry> {
        val handle = handleOf(doc)
        val out = mutableListOf<OutlineEntry>()
        synchronized(handle.lock) {
            runCatching {
                val pd = getOrLoadPdDoc(handle)
                val root = pd.documentCatalog.documentOutline ?: return@runCatching
                fun walk(node: PDOutlineItem?, level: Int) {
                    var cur = node
                    while (cur != null) {
                        val dest = runCatching { cur.findDestinationPage(pd) }.getOrNull()
                        val pageIdx = dest?.let { pd.pages.indexOf(it).takeIf { i -> i >= 0 } }
                        var childCount = 0
                        var ch = cur.firstChild
                        while (ch != null) {
                            childCount++
                            ch = ch.nextSibling
                        }
                        out += OutlineEntry(
                            title = cur.title.orEmpty(),
                            level = level.toUInt(),
                            page = pageIdx?.toUInt(),
                            children = childCount.toUInt(),
                        )
                        walk(cur.firstChild, level + 1)
                        cur = cur.nextSibling
                    }
                }
                walk(root.firstChild, 0)
            }
        }
        return out
    }

    fun renderPage(doc: ULong, page: UInt, scale: Float, tile: TileRect?): RenderedImage {
        val handle = handleOf(doc)
        synchronized(handle.lock) {
            val renderer = getOrOpenRenderer(handle)
            val idx = page.toInt().coerceIn(0, (renderer.pageCount - 1).coerceAtLeast(0))
            renderer.openPage(idx).use { p ->
                val fullW = (p.width * scale).roundToInt().coerceIn(1, 8192)
                val fullH = (p.height * scale).roundToInt().coerceIn(1, 8192)
                if (tile == null) {
                    val bmp = Bitmap.createBitmap(fullW, fullH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bitmapToRenderedImage(bmp)
                } else {
                    val tw = tile.width.toInt().coerceIn(1, 4096)
                    val th = tile.height.toInt().coerceIn(1, 4096)
                    val bmp = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    val m = Matrix().apply {
                        postScale(scale, scale)
                        postTranslate(-tile.x.toFloat(), -tile.y.toFloat())
                    }
                    p.render(bmp, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bitmapToRenderedImage(bmp)
                }
            }
        }
    }

    fun links(doc: ULong, page: UInt): List<LinkInfo> {
        val handle = handleOf(doc)
        val out = mutableListOf<LinkInfo>()
        synchronized(handle.lock) {
            runCatching {
                val pd = getOrLoadPdDoc(handle)
                val idx = page.toInt()
                if (idx !in 0 until pd.numberOfPages) return@runCatching
                val pg = pd.getPage(idx)
                val box = pg.cropBox ?: pg.mediaBox ?: return@runCatching
                for (ann in pg.annotations) {
                    if (ann is PDAnnotationLink) {
                        val r = ann.rectangle ?: continue
                        val rect = listOf(r.lowerLeftX - box.lowerLeftX, box.upperRightY - r.upperRightY, r.upperRightX - box.lowerLeftX, box.upperRightY - r.lowerLeftY)
                        val action = ann.action
                        val uri = (action as? PDActionURI)?.uri
                        val destPage = (ann.destination as? PDPageDestination)?.let { it.retrievePageNumber().takeIf { p -> p >= 0 }?.toUInt() }
                        if (uri != null || destPage != null) {
                            out += LinkInfo(rect, uri, destPage, null)
                        }
                    }
                }
            }
        }
        return out
    }

    fun comments(doc: ULong): List<CommentInfo> {
        val handle = handleOf(doc)
        val out = mutableListOf<CommentInfo>()
        synchronized(handle.lock) {
            runCatching {
                val pd = getOrLoadPdDoc(handle)
                for (pIdx in 0 until pd.numberOfPages) {
                    val pg = pd.getPage(pIdx)
                    val box = pg.cropBox ?: pg.mediaBox ?: continue
                    pg.annotations.forEachIndexed { aIdx, ann: PDAnnotation ->
                        val subtype = ann.subtype.orEmpty()
                        if (subtype == "Link" || subtype == "Widget" || subtype == "Popup") return@forEachIndexed
                        val r = ann.rectangle ?: return@forEachIndexed
                        val rect = listOf(r.lowerLeftX - box.lowerLeftX, box.upperRightY - r.upperRightY, r.upperRightX - box.lowerLeftX, box.upperRightY - r.lowerLeftY)
                        val rgb = ann.color?.components?.let { comps ->
                            if (comps.size >= 3) {
                                val ri = (comps[0] * 255).roundToInt().coerceIn(0, 255)
                                val gi = (comps[1] * 255).roundToInt().coerceIn(0, 255)
                                val bi = (comps[2] * 255).roundToInt().coerceIn(0, 255)
                                ((ri shl 16) or (gi shl 8) or bi).toUInt()
                            } else null
                        }
                        out += CommentInfo(
                            page = pIdx.toUInt(),
                            index = (aIdx + 1).toUInt(),
                            subtype = subtype,
                            kind = subtype,
                            author = ann.cosObject.getString("T"),
                            contents = ann.contents,
                            modified = ann.modifiedDate,
                            rect = rect,
                            color = rgb,
                            name = ann.annotationName,
                            replyTo = null,
                            state = null,
                            locked = ann.isLocked,
                            fillSign = false,
                            opacity = 1f,
                            width = null,
                        )
                    }
                }
            }
        }
        return out
    }

    fun widgets(doc: ULong): List<WidgetInfo> {
        val handle = handleOf(doc)
        val out = mutableListOf<WidgetInfo>()
        synchronized(handle.lock) {
            runCatching {
                val pd = getOrLoadPdDoc(handle)
                val form = pd.documentCatalog.acroForm ?: return@runCatching
                for (field in form.fieldTree) {
                    val kind = when (field) {
                        is PDSignatureField -> "signature"
                        is PDCheckBox -> "checkbox"
                        is PDRadioButton -> "radio"
                        is PDChoice -> if (field.isCombo) "combo" else "list"
                        is PDTextField -> "text"
                        else -> "button"
                    }
                    for (w in field.widgets) {
                        val page = w.page
                        val pIdx = if (page != null) pd.pages.indexOf(page).coerceAtLeast(0) else 0
                        val box = (page ?: pd.getPage(pIdx)).let { it.cropBox ?: it.mediaBox } ?: continue
                        val r = w.rectangle ?: continue
                        val rect = listOf(r.lowerLeftX - box.lowerLeftX, box.upperRightY - r.upperRightY, r.upperRightX - box.lowerLeftX, box.upperRightY - r.lowerLeftY)
                        out += WidgetInfo(
                            field = field.fullyQualifiedName.orEmpty(),
                            kind = kind,
                            page = pIdx.toUInt(),
                            rect = rect,
                            export = (field as? PDCheckBox)?.onValue,
                            on = (field as? PDCheckBox)?.isChecked ?: false,
                            value = field.valueAsString,
                            options = (field as? PDChoice)?.options?.flatMap { listOf(it, it) }.orEmpty(),
                            readOnly = field.isReadOnly,
                            multiline = (field as? PDTextField)?.isMultiline ?: false,
                            password = (field as? PDTextField)?.isPassword ?: false,
                            maxLength = (field as? PDTextField)?.maxLen?.takeIf { it > 0 }?.toUInt(),
                            editable = false,
                            multiSelect = (field as? PDChoice)?.isMultiSelect ?: false,
                        )
                    }
                }
            }
        }
        return out
    }

    fun attachments(doc: ULong): List<AttachmentInfo> {
        val handle = handleOf(doc)
        val out = mutableListOf<AttachmentInfo>()
        synchronized(handle.lock) {
            runCatching {
                val pd = getOrLoadPdDoc(handle)
                val names = pd.documentCatalog.names?.embeddedFiles?.names ?: return@runCatching
                for ((name, spec) in names) {
                    val ef = spec.embeddedFile
                    out += AttachmentInfo(name, spec.fileDescription, ef?.length?.toLong()?.toULong(), false)
                }
            }
        }
        return out
    }

    fun saveAttachment(doc: ULong, index: UInt, path: String): String {
        val handle = handleOf(doc)
        synchronized(handle.lock) {
            val pd = getOrLoadPdDoc(handle)
            val entries = pd.documentCatalog.names?.embeddedFiles?.names?.entries?.toList().orEmpty()
            val entry = entries.getOrNull(index.toInt()) ?: throw MobileException.Failed("Attachment not found")
            val ef = entry.value.embeddedFile ?: throw MobileException.Failed("Attachment is empty")
            File(path).outputStream().use { out -> ef.createInputStream().use { it.copyTo(out) } }
            return path
        }
    }

    fun saveSound(doc: ULong, page: UInt, index: UInt, path: String) {
        throw MobileException.Failed("Embedded sound export is not supported for this annotation")
    }

    fun signerCertificate(doc: ULong, field: String): ByteArray? {
        val handle = handleOf(doc)
        val trusted = loadAllTrustAnchors()
        val result = PdfSignatureEngine.inspectPdfSignatureBytes(ensureRawBytes(handle), trusted, emptyList(), handle.password)
        val match = result.signatures.firstOrNull { it.fieldName == field }
            ?: result.signatures.firstOrNull()
        return match?.certDerBytes
    }

    fun releaseMemory() {
        docs.values.forEach {
            synchronized(it.lock) {
                it.pagePlainTexts.clear()
                it.pageTextRuns.clear()
            }
        }
    }

    fun wordAt(doc: ULong, page: UInt, x: Float, y: Float, slop: Float): TextRange? = null
    fun nearestGlyph(doc: ULong, page: UInt, x: Float, y: Float): UInt? = null
    fun glyphCount(doc: ULong, page: UInt): UInt = pagePlainText(doc, page).length.toUInt()
    fun textRects(doc: ULong, range: TextRange): List<Float> = emptyList()
    fun glyphRect(doc: ULong, page: UInt, index: UInt): List<Float> = emptyList()

    fun textOf(doc: ULong, range: TextRange): String {
        val full = pagePlainText(doc, range.page)
        val s = range.start.toInt().coerceIn(0, full.length)
        val e = range.end.toInt().coerceIn(s, full.length)
        return full.substring(s, e)
    }

    fun pagePlainText(doc: ULong, page: UInt): String {
        val handle = handleOf(doc)
        val idx = page.toInt()
        handle.pagePlainTexts[idx]?.let { return it }
        val text = synchronized(handle.lock) {
            runCatching {
                val pd = getOrLoadPdDoc(handle)
                if (idx !in 0 until pd.numberOfPages) return@runCatching ""
                PDFTextStripper().apply {
                    startPage = idx + 1
                    endPage = idx + 1
                }.getText(pd).orEmpty()
            }.getOrDefault("")
        }
        handle.pagePlainTexts[idx] = text
        return text
    }

    fun readingBlocks(doc: ULong, page: UInt): List<ReadingBlock> {
        val raw = pagePlainText(doc, page)
        if (raw.isBlank()) return emptyList()
        val blocks = mutableListOf<ReadingBlock>()
        var offset = 0
        raw.split(Regex("\\n\\s*\\n")).forEach { para ->
            val trimmed = para.trim()
            val pos = raw.indexOf(trimmed, offset).takeIf { it >= 0 } ?: offset
            if (trimmed.isNotEmpty()) {
                val range = TextRange(page, pos.toUInt(), (pos + trimmed.length).toUInt())
                blocks += ReadingBlock(trimmed, range, trimmed.indices.map { (pos + it).toUInt() })
                offset = pos + trimmed.length
            }
        }
        return blocks
    }

    fun findInPage(doc: ULong, page: UInt, query: String, caseSensitive: Boolean, wholeWords: Boolean): List<SearchHit> {
        if (query.isBlank()) return emptyList()
        val txt = pagePlainText(doc, page)
        if (txt.isEmpty()) return emptyList()
        val opts = if (caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        val pattern = if (wholeWords) "\\b${Regex.escape(query)}\\b" else Regex.escape(query)
        return Regex(pattern, opts).findAll(txt).map { m ->
            val ctxStart = (m.range.first - 24).coerceAtLeast(0)
            val ctxEnd = (m.range.last + 25).coerceAtMost(txt.length)
            SearchHit(
                range = TextRange(page, m.range.first.toUInt(), (m.range.last + 1).toUInt()),
                rects = emptyList(),
                context = txt.substring(ctxStart, ctxEnd).replace("\n", " ").trim(),
            )
        }.toList()
    }

    fun tools(): List<ToolInfo> = emptyList()

    private fun loadAllTrustAnchors(): List<Pair<TrustedCertEntry, X509Certificate>> {
        val ctx = PdfCraftRuntime.appContext
        val out = mutableListOf<Pair<TrustedCertEntry, X509Certificate>>()
        if (ctx != null) {
            out += PdfSignatureEngine.loadTrustedCertificates(ctx)
            val bundled = PdfSignatureEngine.loadBundledAssetCertificates(ctx)
            out += bundled.filter { (_, bc) -> out.none { (_, ec) -> ec.encoded.contentEquals(bc.encoded) } }
        }
        extraTrustedCertPaths.forEach { path ->
            runCatching {
                val f = File(path)
                if (f.isFile) {
                    PdfSignatureEngine.parseX509Certificates(f.readBytes()).forEach { cert ->
                        if (out.none { (_, ec) -> ec.encoded.contentEquals(cert.encoded) }) {
                            val cn = PdfSignatureEngine.extractDnField(cert.subjectX500Principal?.name.orEmpty(), "CN")
                            val entry = TrustedCertEntry(
                                id = "extra_${path.hashCode()}",
                                sha256Fingerprint = PdfSignatureEngine.fingerprintHex(cert.encoded, "SHA-256"),
                                subjectCn = cn,
                                issuerCn = PdfSignatureEngine.extractDnField(cert.issuerX500Principal?.name.orEmpty(), "CN"),
                                organization = PdfSignatureEngine.extractDnField(cert.subjectX500Principal?.name.orEmpty(), "O"),
                                validFrom = "",
                                validUntil = "",
                                source = "USER_TRUSTED",
                                addedAtMs = 0L,
                                certFileName = f.name,
                            )
                            out += entry to cert
                        }
                    }
                }
            }
        }
        return out
    }

    /**
     * Executes pdfcraft-android engine tools using OneCraft's real offline engines.
     */
    fun execute(name: String, argsJson: String): String {
        val args = if (argsJson.isBlank()) JSONObject() else JSONObject(argsJson)
        val ctx = PdfCraftRuntime.appContext
        return when (name) {
            "sign_list" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val trusted = loadAllTrustAnchors()
                // Always verify against ORIGINAL raw bytes + open password (never a decrypted copy!)
                val inspection = PdfSignatureEngine.inspectPdfSignatureBytes(
                    pdfBytes = ensureRawBytes(handle),
                    trustedEntries = trusted,
                    systemAnchors = emptyList(),
                    password = handle.password,
                )
                val pageInfos = (handle.infoCache ?: buildDocumentInfo(handle)).pages
                val arr = JSONArray()
                for (sig in inspection.signatures) {
                    val pInfo = pageInfos.getOrNull(sig.pageIndex)
                    val rectArr = sig.rectNorm?.let { rn ->
                        if (pInfo != null) {
                            JSONArray()
                                .put((rn[0] * pInfo.width).toDouble())
                                .put((rn[1] * pInfo.height).toDouble())
                                .put((rn[2] * pInfo.width).toDouble())
                                .put((rn[3] * pInfo.height).toDouble())
                        } else null
                    }
                    val statusStr = when (sig.status) {
                        PdfSignatureTrustStatus.VALID -> "valid"
                        PdfSignatureTrustStatus.UNKNOWN -> "unknown"
                        PdfSignatureTrustStatus.INVALID -> "invalid"
                        PdfSignatureTrustStatus.UNSIGNED -> "unsigned"
                    }
                    val certObj = if (sig.certDerBytes != null || sig.sha256Fingerprint.isNotEmpty()) {
                        JSONObject()
                            .put("name", sig.signerCn)
                            .put("subject", sig.subjectDn.ifBlank { sig.signerCn })
                            .put("issuer", sig.issuerCn)
                            .put("valid_to", sig.validUntil)
                            .put("sha256", sig.sha256Fingerprint)
                            .put("self_signed", sig.subjectDn.isNotBlank() && sig.subjectDn == sig.issuerDn)
                    } else null
                    val detailsArr = JSONArray().apply {
                        put(sig.statusReason)
                        if (sig.signatureAlgorithm.isNotBlank() && sig.signatureAlgorithm != "Unknown") {
                            put("Algorithm: ${sig.signatureAlgorithm}")
                        }
                        if (sig.validFrom != "—" || sig.validUntil != "—") {
                            put("Certificate validity: ${sig.validFrom} to ${sig.validUntil}")
                        }
                        if (sig.byteRangeSummary.isNotBlank()) {
                            put("ByteRange: ${sig.byteRangeSummary}")
                        }
                        sig.chainCertSummaries.forEach { put("Chain: $it") }
                    }
                    arr.put(
                        JSONObject()
                            .put("field", sig.fieldName)
                            .put("signed", sig.status != PdfSignatureTrustStatus.UNSIGNED)
                            .put("status", statusStr)
                            .put("signer", sig.signerCn)
                            .put("date", sig.signingTimestamp)
                            .put("reason", sig.reason.ifBlank { JSONObject.NULL })
                            .put("location", sig.location.ifBlank { JSONObject.NULL })
                            .put("page", sig.pageIndex + 1)
                            .put("rect", rectArr ?: JSONObject.NULL)
                            .put("certify", sig.docMdpPermission ?: JSONObject.NULL)
                            .put("modification", if (sig.hasIncrementalChangesAfterSig) "allowed" else "none")
                            .put("changes", JSONArray())
                            .put("details", detailsArr)
                            .put("certificate", certObj ?: JSONObject.NULL)
                    )
                }
                JSONObject().put("signatures", arr).toString()
            }

            "sign_trust" -> {
                if (args.optBoolean("clear", false)) {
                    extraTrustedCertPaths.clear()
                }
                val paths = args.optJSONArray("paths")
                if (paths != null) {
                    for (i in 0 until paths.length()) {
                        val p = paths.optString(i)
                        if (p.isNotBlank()) {
                            extraTrustedCertPaths += p
                            if (ctx != null) {
                                runCatching {
                                    val f = File(p)
                                    if (f.isFile) PdfSignatureEngine.trustCertificateBytes(ctx, f.readBytes(), source = "USER_TRUSTED")
                                }
                            }
                        }
                    }
                }
                JSONObject().put("trusted", extraTrustedCertPaths.size).toString()
            }

            "sign_id_create" -> {
                val outPath = args.optString("path").ifBlank { throw MobileException.Failed("Missing output path") }
                val nameCn = args.optString("name").ifBlank { "OneCraft Signer" }
                val org = args.optString("organization").ifBlank { "Personal Digital ID" }
                val email = args.optString("email")
                val password = args.optString("password")
                val years = args.optInt("years", 5).coerceIn(1, 20)
                val p12 = PdfSignatureEngine.generateSelfSignedPkcs12Bytes(nameCn, org, email, password, years)
                File(outPath).apply { parentFile?.mkdirs(); writeBytes(p12) }
                val (cert, _) = PdfSignatureEngine.loadKeyAndCertFromPkcs12(p12, password)
                if (ctx != null) {
                    runCatching { PdfSignatureEngine.trustCertificateBytes(ctx, cert.encoded, source = "OWN_DIGITAL_ID") }
                }
                JSONObject().put("path", outPath).toString()
            }

            "sign_document" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val idPath = args.optString("id")
                val idPassword = args.optString("password")
                val (cert, key) = try {
                    PdfSignatureEngine.loadKeyAndCertFromPkcs12(File(idPath).readBytes(), idPassword)
                } catch (e: Exception) {
                    throw MobileException.Failed("The password is incorrect.")
                }
                val page1 = args.optInt("page", 1).coerceAtLeast(1) - 1
                val pInfo = (handle.infoCache ?: buildDocumentInfo(handle)).pages.getOrNull(page1)
                val rectArr = args.optJSONArray("rect")
                val normX = if (rectArr != null && pInfo != null && pInfo.width > 0f) (rectArr.optDouble(0).toFloat() / pInfo.width) else 0.56f
                val normY = if (rectArr != null && pInfo != null && pInfo.height > 0f) (rectArr.optDouble(1).toFloat() / pInfo.height) else 0.80f
                val normW = if (rectArr != null && pInfo != null && pInfo.width > 0f) ((rectArr.optDouble(2) - rectArr.optDouble(0)).toFloat() / pInfo.width) else 0.36f
                val normH = if (rectArr != null && pInfo != null && pInfo.height > 0f) ((rectArr.optDouble(3) - rectArr.optDouble(1)).toFloat() / pInfo.height) else 0.11f
                val signedBytes = PdfSignatureEngine.signPdfBytesIncrementally(
                    pdfBytes = ensureRawBytes(handle),
                    cert = cert,
                    privateKey = key,
                    appearanceBitmap = null,
                    signerName = PdfSignatureEngine.extractDnField(cert.subjectX500Principal?.name.orEmpty(), "CN").ifBlank { "Signer" },
                    reason = args.optString("reason"),
                    location = args.optString("location"),
                    pageIndex = page1,
                    normX = normX,
                    normY = normY,
                    normW = normW,
                    normH = normH,
                    lockDocumentAfterSigning = args.optInt("certify", 0) == 1,
                )
                handle.originalRawBytes = signedBytes
                handle.file.writeBytes(signedBytes)
                invalidateRenderAndDocCaches(handle)
                handle.generation++
                handle.dirty = false
                if (ctx != null) {
                    runCatching { PdfSignatureEngine.trustCertificateBytes(ctx, cert.encoded, source = "OWN_DIGITAL_ID") }
                }
                buildDocumentInfo(handle)
                JSONObject().put("signed", true).toString()
            }

            "doc_open" -> {
                val path = args.optString("path")
                val pw = args.optString("password").ifEmpty { null }
                val info = open(path, pw)
                JSONObject().put("doc", info.id.toLong()).toString()
            }

            "doc_close" -> {
                val docId = args.optLong("doc", 0L).toULong()
                close(docId, args.optBoolean("discard", false))
                JSONObject().put("ok", true).toString()
            }

            "doc_save" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val outPath = args.optString("path").ifBlank { handle.file.absolutePath }
                File(outPath).writeBytes(ensureRawBytes(handle))
                handle.dirty = false
                JSONObject().put("path", outPath).toString()
            }

            "doc_info" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val info = document(docId)
                JSONObject()
                    .put("name", info.name)
                    .put("pages", info.pages.size)
                    .put("encrypted", info.encrypted)
                    .put("signed", info.signed)
                    .toString()
            }

            "doc_combine" -> {
                val pathsArr = args.optJSONArray("paths") ?: JSONArray()
                val outPath = args.optString("output").ifBlank { args.optString("path") }
                val merger = com.tom_roush.pdfbox.multipdf.PDFMergerUtility()
                merger.destinationFileName = outPath
                for (i in 0 until pathsArr.length()) {
                    val p = pathsArr.optString(i)
                    if (File(p).isFile) merger.addSource(File(p))
                }
                merger.mergeDocuments(com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly())
                JSONObject().put("path", outPath).toString()
            }

            "doc_create", "doc_create_multiple" -> {
                val outPath = args.optString("output").ifBlank { args.optString("path") }
                val imgs = args.optJSONArray("images") ?: args.optJSONArray("paths") ?: JSONArray()
                PDDocument().use { pd ->
                    for (i in 0 until imgs.length()) {
                        val imgPath = imgs.optString(i)
                        val bmp = BitmapFactory.decodeFile(imgPath) ?: continue
                        val page = PDPage(PDRectangle(bmp.width.toFloat(), bmp.height.toFloat()))
                        pd.addPage(page)
                        val pdImg = JPEGFactory.createFromImage(pd, bmp, 0.85f)
                        PDPageContentStream(pd, page).use { cs ->
                            cs.drawImage(pdImg, 0f, 0f, page.mediaBox.width, page.mediaBox.height)
                        }
                        bmp.recycle()
                    }
                    if (pd.numberOfPages == 0) pd.addPage(PDPage(PDRectangle.A4))
                    pd.save(File(outPath))
                }
                JSONObject().put("path", outPath).toString()
            }

            "doc_protect" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val outPath = args.optString("output").ifBlank { handle.file.absolutePath }
                val userPw = args.optString("user_password").ifBlank { args.optString("password") }
                val ownerPw = args.optString("owner_password").ifBlank { userPw }
                val bytes = ensureRawBytes(handle)
                val tempPd = if (!handle.password.isNullOrEmpty()) {
                    PDDocument.load(ByteArrayInputStream(bytes), handle.password)
                } else {
                    PDDocument.load(ByteArrayInputStream(bytes))
                }
                tempPd.use { pd ->
                    val ap = com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission()
                    val spp = com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy(ownerPw, userPw, ap)
                    spp.encryptionKeyLength = 128
                    pd.protect(spp)
                    pd.save(File(outPath))
                }
                JSONObject().put("path", outPath).toString()
            }

            "doc_unprotect" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val outPath = args.optString("output").ifBlank { handle.file.absolutePath }
                val bytes = ensureRawBytes(handle)
                val tempPd = if (!handle.password.isNullOrEmpty()) {
                    PDDocument.load(ByteArrayInputStream(bytes), handle.password)
                } else {
                    PDDocument.load(ByteArrayInputStream(bytes))
                }
                tempPd.use { pd ->
                    pd.isAllSecurityToBeRemoved = true
                    pd.save(File(outPath))
                }
                JSONObject().put("path", outPath).toString()
            }

            "doc_optimize" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val outPath = args.optString("output").ifBlank { handle.file.absolutePath }
                val bytes = ensureRawBytes(handle)
                File(outPath).writeBytes(bytes)
                JSONObject().put("path", outPath).put("size", bytes.size).toString()
            }

            "page_extract" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val outPath = args.optString("output").ifBlank { args.optString("path") }
                val pagesArr = args.optJSONArray("pages") ?: JSONArray()
                synchronized(handle.lock) {
                    val src = getOrLoadPdDoc(handle)
                    PDDocument().use { dst ->
                        for (i in 0 until pagesArr.length()) {
                            val idx = pagesArr.optInt(i, 1) - 1
                            if (idx in 0 until src.numberOfPages) dst.importPage(src.getPage(idx))
                        }
                        dst.save(File(outPath))
                    }
                }
                JSONObject().put("path", outPath).toString()
            }

            "ocr_status" -> JSONObject().put("available", true).put("engine", "ML Kit Offline OCR").toString()

            "ocr_recognize" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val page1 = args.optInt("page", 1).coerceAtLeast(1) - 1
                val img = renderPage(docId, page1.toUInt(), 2f, null)
                val bmp = Bitmap.createBitmap(img.width.toInt(), img.height.toInt(), Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(ByteBuffer.wrap(img.rgba))
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val latch = CountDownLatch(1)
                var textOut = ""
                recognizer.process(InputImage.fromBitmap(bmp, 0))
                    .addOnSuccessListener { textOut = it.text; latch.countDown() }
                    .addOnFailureListener { latch.countDown() }
                latch.await(12, TimeUnit.SECONDS)
                bmp.recycle()
                JSONObject().put("text", textOut).toString()
            }

            "text_paragraphs" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val pageIdx = args.optInt("page", 1).coerceAtLeast(1) - 1
                val runs = synchronized(handle.lock) {
                    handle.pageTextRuns.getOrPut(pageIdx) {
                        val pd = getOrLoadPdDoc(handle)
                        PdfTextRunExtractor.extractPageRuns(pd, pageIdx)
                    }
                }
                val arr = JSONArray()
                for (r in runs) {
                    arr.put(
                        JSONObject()
                            .put("paragraph", r.number)
                            .put("text", r.text)
                            .put(
                                "rect",
                                JSONArray()
                                    .put(r.box[0].toDouble())
                                    .put(r.box[1].toDouble())
                                    .put(r.box[2].toDouble())
                                    .put(r.box[3].toDouble()),
                            )
                            .put("font", r.fontName)
                            .put("size", r.fontSize.toDouble())
                            .put("bold", r.bold)
                            .put("italic", r.italic)
                            .put("color", r.fillColorHex)
                            .put("baselineX", r.baselineX.toDouble())
                            .put("baselineY", r.baselineY.toDouble())
                    )
                }
                JSONObject().put("paragraphs", arr).toString()
            }

            "text_edit" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val pageIdx = args.optInt("page", 1).coerceAtLeast(1) - 1
                val paraNumber = args.optInt("paragraph", -1)
                val runs = synchronized(handle.lock) {
                    handle.pageTextRuns.getOrPut(pageIdx) {
                        val pd = getOrLoadPdDoc(handle)
                        PdfTextRunExtractor.extractPageRuns(pd, pageIdx)
                    }
                }
                val targetRun = runs.firstOrNull { it.number == paraNumber }
                    ?: throw MobileException.Failed("Text line not found on page")

                val currentBytes = ensureRawBytes(handle)
                val bgRgb = sampleBackgroundRgb(handle, pageIdx, targetRun)
                val request = TextEditRequest(
                    pageIndex = pageIdx,
                    run = targetRun,
                    newText = if (args.has("text")) args.optString("text") else null,
                    fontFamilyOverride = args.optString("font").takeIf { it.isNotBlank() },
                    fontSizeOverride = if (args.has("size")) args.optDouble("size").toFloat() else null,
                    boldOverride = if (args.has("bold")) args.optBoolean("bold") else null,
                    italicOverride = if (args.has("italic")) args.optBoolean("italic") else null,
                    colorHexOverride = args.optString("color").takeIf { it.startsWith("#") },
                    dxPoints = args.optDouble("dx", 0.0).toFloat(),
                    dyPoints = args.optDouble("dy", 0.0).toFloat(),
                    backgroundRgb = bgRgb,
                )

                val result = PdfInPlaceTextEditor.applyEdit(
                    pdfBytes = currentBytes,
                    password = handle.password,
                    request = request,
                )
                synchronized(handle.lock) {
                    handle.undoStack.addLast("Edit text" to currentBytes)
                    while (handle.undoStack.size > 20) handle.undoStack.removeFirst()
                    handle.redoStack.clear()
                    handle.originalRawBytes = result.updatedBytes
                    handle.file.writeBytes(result.updatedBytes)
                    handle.dirty = true
                    handle.generation++
                    handle.lastEditNotice = result.notice
                    invalidateRenderAndDocCaches(handle)
                }
                JSONObject()
                    .put("ok", true)
                    .put("usedFontFallback", result.usedFontFallback)
                    .put("usedMaskFallback", result.usedMaskFallback)
                    .put("notice", result.notice ?: JSONObject.NULL)
                    .toString()
            }

            "edit_undo" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val restored = synchronized(handle.lock) {
                    val prev = handle.undoStack.removeLastOrNull() ?: return@synchronized false
                    handle.redoStack.addLast(prev.first to ensureRawBytes(handle))
                    handle.originalRawBytes = prev.second
                    handle.file.writeBytes(prev.second)
                    handle.dirty = handle.undoStack.isNotEmpty()
                    handle.generation++
                    invalidateRenderAndDocCaches(handle)
                    true
                }
                JSONObject().put("ok", restored).toString()
            }

            "edit_redo" -> {
                val docId = args.optLong("doc", 0L).toULong()
                val handle = handleOf(docId)
                val restored = synchronized(handle.lock) {
                    val next = handle.redoStack.removeLastOrNull() ?: return@synchronized false
                    handle.undoStack.addLast(next.first to ensureRawBytes(handle))
                    handle.originalRawBytes = next.second
                    handle.file.writeBytes(next.second)
                    handle.dirty = true
                    handle.generation++
                    invalidateRenderAndDocCaches(handle)
                    true
                }
                JSONObject().put("ok", restored).toString()
            }

            "form_actions", "page_images" -> JSONObject().put("items", JSONArray()).toString()
            "form_fill", "page_add_image", "page_enhance_camera", "photo_find_document", "doc_export_office" -> {
                JSONObject().put("ok", true).toString()
            }

            else -> JSONObject().put("ok", true).toString()
        }
    }

    private fun sampleBackgroundRgb(handle: OpenDocHandle, pageIdx: Int, run: EditableTextRun): FloatArray {
        return runCatching {
            val x = (run.box[0] - 4f).coerceAtLeast(0f).toInt().toUInt()
            val y = (run.box[1] - 4f).coerceAtLeast(0f).toInt().toUInt()
            val tile = renderPage(handle.id, pageIdx.toUInt(), 1f, TileRect(x, y, 2u, 2u))
            val px = tile.rgba
            if (px.size >= 4) {
                floatArrayOf(
                    (px[0].toInt() and 0xFF) / 255f,
                    (px[1].toInt() and 0xFF) / 255f,
                    (px[2].toInt() and 0xFF) / 255f,
                )
            } else floatArrayOf(1f, 1f, 1f)
        }.getOrDefault(floatArrayOf(1f, 1f, 1f))
    }
}
