/*
 * OneCraft — True In-Place PDF Text Editor (Offline, PDFBox-Android)
 * 1. First attempts exact Tj/TJ content-stream token rewriting using the page's original PDFont resource.
 * 2. If the original font is a subset missing glyphs (IllegalArgumentException) or the run lives inside
 *    a complex/nested Form XObject stream, falls back cleanly to background-masked baseline drawing
 *    with a matching Regular/Bold/Italic font and reports usedFontFallback = true.
 * Zero java.awt dependencies; maintains no sensitive logging.
 */
package com.tanmaydatta.onecraft.pdfcraft.core

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

data class TextEditRequest(
    val pageIndex: Int,
    val run: EditableTextRun,
    val newText: String?,
    val fontFamilyOverride: String? = null,
    val fontSizeOverride: Float? = null,
    val boldOverride: Boolean? = null,
    val italicOverride: Boolean? = null,
    val colorHexOverride: String? = null,
    val dxPoints: Float = 0f,
    val dyPoints: Float = 0f,
    val backgroundRgb: FloatArray = floatArrayOf(1f, 1f, 1f),
)

data class TextEditResult(
    val updatedBytes: ByteArray,
    val usedFontFallback: Boolean,
    val usedMaskFallback: Boolean,
    val notice: String? = null,
)

object PdfInPlaceTextEditor {

    fun applyEdit(
        pdfBytes: ByteArray,
        password: String?,
        request: TextEditRequest,
    ): TextEditResult {
        val doc = if (!password.isNullOrEmpty()) {
            PDDocument.load(ByteArrayInputStream(pdfBytes), password)
        } else {
            PDDocument.load(ByteArrayInputStream(pdfBytes))
        }
        return doc.use { pd ->
            if (request.pageIndex !in 0 until pd.numberOfPages) {
                error("Invalid page index")
            }
            val page = pd.getPage(request.pageIndex)
            val run = request.run
            val targetText = request.newText ?: run.text
            val hasStyleOrMoveOverride =
                request.fontFamilyOverride != null ||
                    request.fontSizeOverride != null ||
                    request.boldOverride != null ||
                    request.italicOverride != null ||
                    request.colorHexOverride != null ||
                    request.dxPoints != 0f ||
                    request.dyPoints != 0f

            var usedFontFallback = false
            var usedMaskFallback = false
            var notice: String? = null

            // Step 1: Attempt exact in-place Tj/TJ stream rewrite when only text changed.
            val streamRewritten = if (!hasStyleOrMoveOverride) {
                when (val outcome = tryRewriteTjInContentStream(pd, page, run, targetText)) {
                    StreamRewriteOutcome.Rewritten -> true
                    StreamRewriteOutcome.MissingGlyph -> {
                        usedFontFallback = true
                        notice = "Subset font lacked a character — used matching replacement font."
                        false
                    }
                    StreamRewriteOutcome.NotMatched -> false
                }
            } else {
                false
            }

            // Step 2: Background-masked exact baseline draw (handles style overrides, moves,
            // deletions, missing glyphs, or complex nested XObject streams).
            if (!streamRewritten) {
                usedMaskFallback = true
                val (font, didSubstitute) = selectCompatibleFont(pd, page, run, request, targetText)
                if (didSubstitute && !usedFontFallback) {
                    usedFontFallback = true
                    notice = "Used matching replacement font for unavailable glyphs."
                }
                val sizePt = (request.fontSizeOverride ?: run.fontSize).coerceIn(4f, 144f)
                val colorRgb = parseHexRgb(request.colorHexOverride ?: run.fillColorHex)
                val bg = request.backgroundRgb

                PDPageContentStream(
                    pd,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true,
                ).use { cs ->
                    // Mask original glyph box cleanly with sampled background color.
                    val llx = run.pdfBox[0] - 1.5f
                    val lly = run.pdfBox[1] - 1.5f
                    val w = (run.pdfBox[2] - run.pdfBox[0]) + 3f
                    val h = (run.pdfBox[3] - run.pdfBox[1]) + 3f
                    cs.saveGraphicsState()
                    cs.setNonStrokingColor(bg[0], bg[1], bg[2])
                    cs.addRect(llx, lly, w, h)
                    cs.fill()
                    cs.restoreGraphicsState()

                    // Draw replacement text (unless deleted).
                    if (targetText.isNotEmpty()) {
                        val drawText = sanitizeForFont(font, targetText)
                        cs.saveGraphicsState()
                        cs.setNonStrokingColor(colorRgb[0], colorRgb[1], colorRgb[2])
                        cs.beginText()
                        cs.setFont(font, sizePt)
                        cs.newLineAtOffset(
                            run.baselineX + request.dxPoints,
                            run.baselineY + request.dyPoints,
                        )
                        cs.showText(drawText)
                        cs.endText()
                        cs.restoreGraphicsState()
                    }
                }
            }

            // Strip security only if re-saving unlocked editable copy (password remains caller-controlled).
            val baos = ByteArrayOutputStream()
            if (pd.isEncrypted) {
                pd.isAllSecurityToBeRemoved = true
            }
            pd.save(baos)
            TextEditResult(
                updatedBytes = baos.toByteArray(),
                usedFontFallback = usedFontFallback,
                usedMaskFallback = usedMaskFallback,
                notice = notice,
            )
        }
    }

    private sealed class StreamRewriteOutcome {
        data object Rewritten : StreamRewriteOutcome()
        data object MissingGlyph : StreamRewriteOutcome()
        data object NotMatched : StreamRewriteOutcome()
    }

    private fun tryRewriteTjInContentStream(
        pd: PDDocument,
        page: PDPage,
        run: EditableTextRun,
        newText: String,
    ): StreamRewriteOutcome {
        return runCatching {
            val resources = page.resources ?: return StreamRewriteOutcome.NotMatched
            val parser = PDFStreamParser(page)
            parser.parse()
            val tokens = parser.tokens.toMutableList()
            if (tokens.isEmpty()) return StreamRewriteOutcome.NotMatched

            var currentFont: PDFont? = null
            var currentFontName: String? = null
            var matchIndex = -1
            var matchOperator: String? = null
            val targetNorm = normalizeSpaces(run.text)

            for (i in tokens.indices) {
                val tok = tokens[i]
                if (tok is Operator) {
                    when (tok.name) {
                        "Tf" -> {
                            val nameTok = tokens.getOrNull(i - 2) as? COSName
                            if (nameTok != null) {
                                currentFontName = nameTok.name
                                currentFont = runCatching { resources.getFont(nameTok) }.getOrNull()
                            }
                        }
                        "Tj" -> {
                            val strObj = tokens.getOrNull(i - 1) as? COSString ?: continue
                            val decoded = decodeCosString(currentFont, strObj)
                            if (normalizeSpaces(decoded) == targetNorm &&
                                (run.fontResourceName == null || run.fontResourceName == currentFontName)
                            ) {
                                matchIndex = i
                                matchOperator = "Tj"
                                break
                            }
                        }
                        "TJ" -> {
                            val arrObj = tokens.getOrNull(i - 1) as? COSArray ?: continue
                            val decoded = decodeCosArray(currentFont, arrObj)
                            if (normalizeSpaces(decoded) == targetNorm &&
                                (run.fontResourceName == null || run.fontResourceName == currentFontName)
                            ) {
                                matchIndex = i
                                matchOperator = "TJ"
                                break
                            }
                        }
                    }
                }
            }

            if (matchIndex < 1) return StreamRewriteOutcome.NotMatched
            val font = currentFont ?: run.fontResourceName?.let {
                runCatching { resources.getFont(COSName.getPDFName(it)) }.getOrNull()
            } ?: return StreamRewriteOutcome.NotMatched

            val encodedBytes: ByteArray = try {
                if (newText.isEmpty()) ByteArray(0) else font.encode(newText)
            } catch (_: IllegalArgumentException) {
                return StreamRewriteOutcome.MissingGlyph
            } catch (_: UnsupportedOperationException) {
                return StreamRewriteOutcome.MissingGlyph
            }

            when (matchOperator) {
                "Tj" -> tokens[matchIndex - 1] = COSString(encodedBytes)
                "TJ" -> {
                    val newArr = COSArray()
                    newArr.add(COSString(encodedBytes))
                    tokens[matchIndex - 1] = newArr
                }
                else -> return StreamRewriteOutcome.NotMatched
            }

            val newStream = PDStream(pd)
            newStream.createOutputStream(COSName.FLATE_DECODE).use { out ->
                ContentStreamWriter(out).writeTokens(tokens)
            }
            page.setContents(newStream)
            StreamRewriteOutcome.Rewritten
        }.getOrDefault(StreamRewriteOutcome.NotMatched)
    }

    private fun decodeCosString(font: PDFont?, str: COSString): String {
        if (font == null) return str.string.orEmpty()
        val bytes = str.bytes ?: return str.string.orEmpty()
        val sb = StringBuilder()
        var i = 0
        val input = ByteArrayInputStream(bytes)
        while (input.available() > 0 && i < 4096) {
            i++
            val code = runCatching { font.readCode(input) }.getOrNull() ?: break
            val u = runCatching { font.toUnicode(code) }.getOrNull()
            if (!u.isNullOrEmpty()) sb.append(u)
        }
        return if (sb.isNotEmpty()) sb.toString() else str.string.orEmpty()
    }

    private fun decodeCosArray(font: PDFont?, arr: COSArray): String {
        val sb = StringBuilder()
        for (i in 0 until arr.size()) {
            val item: COSBase = arr.getObject(i)
            if (item is COSString) {
                sb.append(decodeCosString(font, item))
            }
        }
        return sb.toString()
    }

    private fun selectCompatibleFont(
        pd: PDDocument,
        page: PDPage,
        run: EditableTextRun,
        req: TextEditRequest,
        text: String,
    ): Pair<PDFont, Boolean> {
        val familyKey = req.fontFamilyOverride?.lowercase()
        val bold = req.boldOverride ?: run.bold
        val italic = req.italicOverride ?: run.italic

        // Prefer original font resource if no family/weight override and it encodes all glyphs.
        if (familyKey == null && req.boldOverride == null && req.italicOverride == null && !run.fontResourceName.isNullOrBlank()) {
            val orig = runCatching { page.resources?.getFont(COSName.getPDFName(run.fontResourceName)) }.getOrNull()
            if (orig != null && canEncode(orig, text)) {
                return orig to false
            }
        }

        val baseFamily = familyKey ?: run.fontName.lowercase().let { n ->
            when {
                n.contains("times") || n.contains("serif") || n.contains("georgia") || n.contains("garamond") -> "times"
                n.contains("courier") || n.contains("mono") || n.contains("consolas") -> "courier"
                else -> "helvetica"
            }
        }

        val stdFont: PDType1Font = when (baseFamily) {
            "times" -> when {
                bold && italic -> PDType1Font.TIMES_BOLD_ITALIC
                bold -> PDType1Font.TIMES_BOLD
                italic -> PDType1Font.TIMES_ITALIC
                else -> PDType1Font.TIMES_ROMAN
            }
            "courier" -> when {
                bold && italic -> PDType1Font.COURIER_BOLD_OBLIQUE
                bold -> PDType1Font.COURIER_BOLD
                italic -> PDType1Font.COURIER_OBLIQUE
                else -> PDType1Font.COURIER
            }
            else -> when {
                bold && italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
                bold -> PDType1Font.HELVETICA_BOLD
                italic -> PDType1Font.HELVETICA_OBLIQUE
                else -> PDType1Font.HELVETICA
            }
        }

        if (text.isEmpty() || canEncode(stdFont, text)) {
            return stdFont to (familyKey == null && req.boldOverride == null && req.italicOverride == null)
        }

        // Unicode fallback using bundled PDFBox LiberationSans or Android system Roboto TTF.
        val ttfCandidates = listOf(
            "/system/fonts/Roboto-Regular.ttf",
            "/system/fonts/DroidSans.ttf",
        )
        for (path in ttfCandidates) {
            val f = File(path)
            if (f.isFile && f.canRead()) {
                val loaded = runCatching { PDType0Font.load(pd, f) }.getOrNull()
                if (loaded != null && canEncode(loaded, text)) {
                    return loaded to true
                }
            }
        }
        return stdFont to true
    }

    private fun canEncode(font: PDFont, text: String): Boolean {
        if (text.isEmpty()) return true
        return try {
            font.encode(text)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun sanitizeForFont(font: PDFont, text: String): String {
        if (canEncode(font, text)) return text
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val s = ch.toString()
            if (canEncode(font, s)) sb.append(ch) else sb.append('?')
        }
        return sb.toString()
    }

    private fun normalizeSpaces(s: String): String =
        s.replace(Regex("\\s+"), " ").trim()

    private fun parseHexRgb(hex: String): FloatArray {
        val clean = hex.trim().removePrefix("#")
        if (clean.length != 6) return floatArrayOf(0f, 0f, 0f)
        return runCatching {
            val r = clean.substring(0, 2).toInt(16) / 255f
            val g = clean.substring(2, 4).toInt(16) / 255f
            val b = clean.substring(4, 6).toInt(16) / 255f
            floatArrayOf(r, g, b)
        }.getOrDefault(floatArrayOf(0f, 0f, 0f))
    }
}
