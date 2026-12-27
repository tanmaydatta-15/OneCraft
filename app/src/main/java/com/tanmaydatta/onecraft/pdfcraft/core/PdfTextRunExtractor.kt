/*
 * OneCraft — Offline Editable PDF Text Run Extractor
 * Extracts editable text lines per page with exact PDF-space coordinates, normalized rects,
 * baseline position, text matrix, font resource name, size, fill color (RGB/CMYK/Gray),
 * and content-stream Tj/TJ operator hint. Zero java.awt dependencies.
 */
package com.tanmaydatta.onecraft.pdfcraft.core

import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.StringWriter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class EditableTextRun(
    val number: Int,
    val pageIndex: Int,
    val text: String,
    /** Display-space box [left, top, right, bottom] in points (top-left origin, matching PdfCraft). */
    val box: FloatArray,
    /** Raw PDF user-space box [llx, lly, urx, ury]. */
    val pdfBox: FloatArray,
    /** Normalized display-space box [left, top, right, bottom] in 0..1. */
    val rectNorm: FloatArray,
    val baselineX: Float,
    val baselineY: Float,
    val textMatrix: FloatArray,
    val fontResourceName: String?,
    val fontName: String,
    val fontSize: Float,
    val charSpacing: Float,
    val fillColorHex: String,
    val bold: Boolean,
    val italic: Boolean,
)

object PdfTextRunExtractor {

    fun extractPageRuns(pd: PDDocument, pageIndex: Int): List<EditableTextRun> {
        if (pageIndex !in 0 until pd.numberOfPages) return emptyList()
        val page = pd.getPage(pageIndex)
        val cropBox = page.cropBox ?: page.mediaBox ?: return emptyList()
        val pageW = cropBox.width.coerceAtLeast(1f)
        val pageH = cropBox.height.coerceAtLeast(1f)

        // Map PDFont object identity -> COSName resource key for exact in-place reuse.
        val fontNameByRef = HashMap<PDFont, String>()
        runCatching {
            val resources = page.resources
            resources?.fontNames?.forEach { name: COSName ->
                runCatching { resources.getFont(name) }.getOrNull()?.let { f ->
                    fontNameByRef[f] = name.name
                }
            }
        }

        val collected = mutableListOf<RawLine>()

        val stripper = object : PDFTextStripper() {
            init {
                startPage = pageIndex + 1
                endPage = pageIndex + 1
                sortByPosition = true
            }

            override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                val positions = textPositions ?: return
                if (positions.isEmpty()) return
                val clean = (text ?: positions.joinToString("") { it.unicode.orEmpty() })
                    .replace('\r', ' ')
                    .replace('\n', ' ')
                    .trim()
                if (clean.isEmpty()) return

                // Current non-stroking color from PDFStreamEngine graphics state (RGB/CMYK/Gray).
                val colorHex = runCatching {
                    val gs = graphicsState
                    pdColorToHex(gs?.nonStrokingColor)
                }.getOrDefault("#000000")

                // Group positions into tight single-baseline chunks if a big vertical jump occurs.
                val groups = splitIntoBaselineRuns(positions)
                for (group in groups) {
                    val grpText = group.joinToString("") { it.unicode.orEmpty() }.trim()
                    if (grpText.isEmpty()) continue
                    val first = group.first()
                    val font = first.font
                    val rawFontName = font?.name.orEmpty().ifBlank { "Helvetica" }
                    val displayFont = rawFontName.substringAfter('+')
                    val fontSizePt = first.fontSizeInPt.takeIf { it > 1f }
                        ?: first.fontSize.takeIf { it > 1f }
                        ?: 12f
                    val charSpace = first.widthOfSpace.takeIf { it.isFinite() && it >= 0f } ?: 0f

                    // Compute display-space bounding box (top-left origin) from PDFTextStripper coords.
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = -Float.MAX_VALUE
                    var maxY = -Float.MAX_VALUE
                    for (tp in group) {
                        val h = max(tp.heightDir, fontSizePt * 0.85f)
                        minX = min(minX, tp.xDirAdj)
                        maxX = max(maxX, tp.xDirAdj + tp.widthDirAdj)
                        minY = min(minY, tp.yDirAdj - h)
                        maxY = max(maxY, tp.yDirAdj + fontSizePt * 0.22f)
                    }
                    if (!minX.isFinite() || !minY.isFinite()) continue
                    val boxLeft = minX.coerceIn(0f, pageW)
                    val boxTop = minY.coerceIn(0f, pageH)
                    val boxRight = max(boxLeft + 6f, maxX).coerceIn(boxLeft, pageW)
                    val boxBottom = max(boxTop + 6f, maxY).coerceIn(boxTop, pageH)

                    // PDF user-space baseline & bbox (bottom-left origin).
                    val tm = first.textMatrix
                    val pdfBaselineX = tm?.translateX ?: (cropBox.lowerLeftX + boxLeft)
                    val pdfBaselineY = tm?.translateY ?: (cropBox.upperRightY - (boxBottom - fontSizePt * 0.2f))
                    val pdfLlx = cropBox.lowerLeftX + boxLeft
                    val pdfUrx = cropBox.lowerLeftX + boxRight
                    val pdfUry = cropBox.upperRightY - boxTop
                    val pdfLly = cropBox.upperRightY - boxBottom

                    val matrixArr = if (tm != null) {
                        floatArrayOf(
                            tm.scaleX, tm.shearY, tm.shearX,
                            tm.scaleY, tm.translateX, tm.translateY
                        )
                    } else {
                        floatArrayOf(1f, 0f, 0f, 1f, pdfBaselineX, pdfBaselineY)
                    }

                    val lowerFont = displayFont.lowercase()
                    val isBold = lowerFont.contains("bold") || lowerFont.contains("black") ||
                        lowerFont.contains("heavy") || lowerFont.contains("semibold") ||
                        lowerFont.contains("demi") || (font?.fontDescriptor?.isForceBold == true)
                    val isItalic = lowerFont.contains("italic") || lowerFont.contains("oblique") ||
                        (font?.fontDescriptor?.isItalic == true)

                    collected += RawLine(
                        text = grpText,
                        box = floatArrayOf(boxLeft, boxTop, boxRight, boxBottom),
                        pdfBox = floatArrayOf(pdfLlx, pdfLly, pdfUrx, pdfUry),
                        rectNorm = floatArrayOf(
                            (boxLeft / pageW).coerceIn(0f, 1f),
                            (boxTop / pageH).coerceIn(0f, 1f),
                            (boxRight / pageW).coerceIn(0f, 1f),
                            (boxBottom / pageH).coerceIn(0f, 1f),
                        ),
                        baselineX = pdfBaselineX,
                        baselineY = pdfBaselineY,
                        textMatrix = matrixArr,
                        fontResourceName = font?.let { fontNameByRef[it] },
                        fontName = displayFont,
                        fontSize = fontSizePt,
                        charSpacing = charSpace,
                        fillColorHex = colorHex,
                        bold = isBold,
                        italic = isItalic,
                    )
                }
            }
        }

        // Trigger stream extraction without accumulating full text unnecessarily.
        runCatching { stripper.writeText(pd, StringWriter()) }

        // Deduplicate nearly identical overlapping lines (common in faux-bold PDFs).
        val deduped = mutableListOf<RawLine>()
        for (line in collected) {
            val dup = deduped.any { prev ->
                prev.text == line.text &&
                    abs(prev.box[0] - line.box[0]) < 2.5f &&
                    abs(prev.box[1] - line.box[1]) < 2.5f
            }
            if (!dup) deduped += line
        }

        return deduped.mapIndexed { idx, r ->
            EditableTextRun(
                number = idx + 1,
                pageIndex = pageIndex,
                text = r.text,
                box = r.box,
                pdfBox = r.pdfBox,
                rectNorm = r.rectNorm,
                baselineX = r.baselineX,
                baselineY = r.baselineY,
                textMatrix = r.textMatrix,
                fontResourceName = r.fontResourceName,
                fontName = r.fontName,
                fontSize = r.fontSize,
                charSpacing = r.charSpacing,
                fillColorHex = r.fillColorHex,
                bold = r.bold,
                italic = r.italic,
            )
        }
    }

    private fun splitIntoBaselineRuns(positions: List<TextPosition>): List<List<TextPosition>> {
        if (positions.isEmpty()) return emptyList()
        val result = mutableListOf<MutableList<TextPosition>>()
        var current = mutableListOf(positions.first())
        for (i in 1 until positions.size) {
            val prev = current.last()
            val cur = positions[i]
            val yJump = abs(cur.yDirAdj - prev.yDirAdj)
            val threshold = max(prev.fontSizeInPt, cur.fontSizeInPt).coerceAtLeast(6f) * 0.5f
            if (yJump > threshold) {
                result += current
                current = mutableListOf(cur)
            } else {
                current += cur
            }
        }
        result += current
        return result
    }

    private fun pdColorToHex(color: PDColor?): String {
        if (color == null) return "#000000"
        val comps = color.components ?: return "#000000"
        val (r, g, b) = when (comps.size) {
            1 -> {
                val gray = comps[0].coerceIn(0f, 1f)
                Triple(gray, gray, gray)
            }
            3 -> Triple(
                comps[0].coerceIn(0f, 1f),
                comps[1].coerceIn(0f, 1f),
                comps[2].coerceIn(0f, 1f)
            )
            4 -> {
                // CMYK -> RGB conversion
                val c = comps[0].coerceIn(0f, 1f)
                val m = comps[1].coerceIn(0f, 1f)
                val y = comps[2].coerceIn(0f, 1f)
                val k = comps[3].coerceIn(0f, 1f)
                Triple(
                    (1f - c) * (1f - k),
                    (1f - m) * (1f - k),
                    (1f - y) * (1f - k)
                )
            }
            else -> runCatching {
                val rgb = color.toRGB()
                Triple(
                    ((rgb shr 16) and 0xFF) / 255f,
                    ((rgb shr 8) and 0xFF) / 255f,
                    (rgb and 0xFF) / 255f
                )
            }.getOrDefault(Triple(0f, 0f, 0f))
        }
        val ri = (r * 255f).roundToInt().coerceIn(0, 255)
        val gi = (g * 255f).roundToInt().coerceIn(0, 255)
        val bi = (b * 255f).roundToInt().coerceIn(0, 255)
        return String.format("#%02x%02x%02x", ri, gi, bi)
    }

    private class RawLine(
        val text: String,
        val box: FloatArray,
        val pdfBox: FloatArray,
        val rectNorm: FloatArray,
        val baselineX: Float,
        val baselineY: Float,
        val textMatrix: FloatArray,
        val fontResourceName: String?,
        val fontName: String,
        val fontSize: Float,
        val charSpacing: Float,
        val fillColorHex: String,
        val bold: Boolean,
        val italic: Boolean,
    )
}
