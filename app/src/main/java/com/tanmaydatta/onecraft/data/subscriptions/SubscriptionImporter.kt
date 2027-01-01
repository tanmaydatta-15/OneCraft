package com.tanmaydatta.onecraft.data.subscriptions

import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLDecoder

data class SubscriptionImportResult(
    val formatName: String,
    val channels: List<SubscribedChannel>,
    val skippedCount: Int = 0,
)

/**
 * Zero-dependency importer for account-free YouTube subscription exports:
 * - NewPipe JSON (`{"subscriptions": [{"service_id": 0, "url": "...", "name": "..."}]}`)
 * - LibreTube JSON (`{"subscriptions": [{"url": "...", "name": "...", "avatar": "..."}]}` or bare array)
 * - YouTube Takeout JSON (`[{"snippet": {"title": "...", "resourceId": {"channelId": "UC..."}}}]`)
 * - OPML / XML (`<outline text="..." title="..." xmlUrl="...channel_id=UC..."/>`)
 */
object SubscriptionImporter {

    private val channelIdRegex = Regex("""(?:channel/|channel_id=)(UC[a-zA-Z0-9_-]{20,})""")
    private val handleRegex = Regex("""youtube\.com/(@[a-zA-Z0-9._-]+)""", RegexOption.IGNORE_CASE)
    private val opmlOutlineRegex = Regex("""<outline\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val xmlAttrRegex = Regex("""([a-zA-Z_][a-zA-Z0-9_:-]*)\s*=\s*["']([^"']*)["']""")

    fun parse(rawContent: String): SubscriptionImportResult {
        val trimmed = rawContent.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) {
            return SubscriptionImportResult(formatName = "Empty", channels = emptyList())
        }
        return when {
            trimmed.startsWith("<") -> parseOpml(trimmed)
            trimmed.startsWith("{") -> parseJsonObject(trimmed)
            trimmed.startsWith("[") -> parseJsonArray(trimmed)
            else -> runCatching { parseJsonObject(trimmed) }
                .getOrElse { parseOpml(trimmed) }
        }
    }

    private fun parseJsonObject(raw: String): SubscriptionImportResult {
        val root = runCatching { JSONObject(raw) }.getOrNull()
            ?: return SubscriptionImportResult("Unknown JSON", emptyList())

        val items = root.optJSONArray("subscriptions")
            ?: root.optJSONArray("items")
            ?: root.optJSONArray("channels")
            ?: return SubscriptionImportResult("JSON", emptyList())

        val isNewPipe = root.has("app_version") || root.has("app_version_int") ||
            (items.length() > 0 && items.optJSONObject(0)?.has("service_id") == true)

        return parseChannelArray(
            array = items,
            formatName = if (isNewPipe) "NewPipe JSON" else "LibreTube / JSON",
        )
    }

    private fun parseJsonArray(raw: String): SubscriptionImportResult {
        val arr = runCatching { JSONArray(raw) }.getOrNull()
            ?: return SubscriptionImportResult("Unknown JSON", emptyList())
        val isTakeout = arr.length() > 0 && arr.optJSONObject(0)?.has("snippet") == true
        return parseChannelArray(
            array = arr,
            formatName = if (isTakeout) "YouTube Takeout JSON" else "LibreTube / JSON",
        )
    }

    private fun parseChannelArray(array: JSONArray, formatName: String): SubscriptionImportResult {
        val channels = mutableListOf<SubscribedChannel>()
        var skipped = 0

        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: run {
                skipped++
                continue
            }

            // NewPipe exports include service_id: 0 is YouTube; skip non-YouTube entries.
            if (obj.has("service_id") && obj.optInt("service_id", 0) != 0) {
                skipped++
                continue
            }

            val snippet = obj.optJSONObject("snippet")
            val resourceId = snippet?.optJSONObject("resourceId")

            val rawUrl = obj.optString("url")
                .ifBlank { obj.optString("channelUrl") }
                .ifBlank { obj.optString("htmlUrl") }
                .trim()

            val extractedId = resourceId?.optString("channelId")?.trim().orEmpty()
                .ifBlank { obj.optString("channelId").trim() }
                .ifBlank { obj.optString("id").trim() }
                .ifBlank { extractChannelIdFromUrl(rawUrl) }

            val name = snippet?.optString("title")?.trim().orEmpty()
                .ifBlank { obj.optString("name").trim() }
                .ifBlank { obj.optString("title").trim() }
                .ifBlank { obj.optString("uploaderName").trim() }
                .ifBlank { extractedId }

            val avatarUrl = obj.optString("avatar").takeIf { it.isNotBlank() }
                ?: obj.optString("avatarUrl").takeIf { it.isNotBlank() }
                ?: obj.optString("thumbnailUrl").takeIf { it.isNotBlank() }
                ?: snippet?.optJSONObject("thumbnails")
                    ?.optJSONObject("default")
                    ?.optString("url")
                    ?.takeIf { it.isNotBlank() }

            val handle = extractHandleFromUrl(rawUrl)
                ?: rawUrl.takeIf { it.startsWith("http", ignoreCase = true) && extractedId.isBlank() }

            val finalId = extractedId.ifBlank { handle.orEmpty() }.ifBlank { name }
            if (finalId.isBlank()) {
                skipped++
                continue
            }

            channels += SubscribedChannel(
                id = finalId,
                name = name.ifBlank { finalId },
                avatarUrl = avatarUrl,
                handle = handle,
                source = SubscribedChannel.SOURCE_IMPORTED,
            )
        }

        return SubscriptionImportResult(
            formatName = formatName,
            channels = channels.distinctBy { it.id.trim().lowercase() },
            skippedCount = skipped,
        )
    }

    private fun parseOpml(raw: String): SubscriptionImportResult {
        val channels = mutableListOf<SubscribedChannel>()
        val xmlParsed = runCatching {
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = false
            }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(raw))

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && parser.name.equals("outline", ignoreCase = true)) {
                    val text = parser.getAttributeValue(null, "text").orEmpty()
                    val title = parser.getAttributeValue(null, "title").orEmpty()
                    val xmlUrl = parser.getAttributeValue(null, "xmlUrl")
                        ?: parser.getAttributeValue(null, "xmlurl")
                        ?: ""
                    val htmlUrl = parser.getAttributeValue(null, "htmlUrl")
                        ?: parser.getAttributeValue(null, "htmlurl")
                        ?: ""
                    channelFromOpmlAttrs(text, title, xmlUrl, htmlUrl)?.let { channels += it }
                }
                eventType = parser.next()
            }
        }.isSuccess

        // Fallback regex handles malformed real-world OPML exports containing unescaped '&' in titles.
        if (!xmlParsed || channels.isEmpty()) {
            channels.clear()
            opmlOutlineRegex.findAll(raw).forEach { match ->
                val attrs = mutableMapOf<String, String>()
                xmlAttrRegex.findAll(match.groupValues[1]).forEach { attr ->
                    attrs[attr.groupValues[1].lowercase()] = unescapeXml(attr.groupValues[2])
                }
                channelFromOpmlAttrs(
                    text = attrs["text"].orEmpty(),
                    title = attrs["title"].orEmpty(),
                    xmlUrl = attrs["xmlurl"].orEmpty(),
                    htmlUrl = attrs["htmlurl"].orEmpty(),
                )?.let { channels += it }
            }
        }

        return SubscriptionImportResult(
            formatName = "OPML",
            channels = channels.distinctBy { it.id.trim().lowercase() },
        )
    }

    private fun channelFromOpmlAttrs(
        text: String,
        title: String,
        xmlUrl: String,
        htmlUrl: String,
    ): SubscribedChannel? {
        val id = extractChannelIdFromUrl(xmlUrl)
            .ifBlank { extractChannelIdFromUrl(htmlUrl) }
        val handle = extractHandleFromUrl(htmlUrl)
            ?: extractHandleFromUrl(xmlUrl)
            ?: htmlUrl.takeIf { it.startsWith("http", ignoreCase = true) && id.isBlank() }
        val cleanName = title.trim().ifBlank { text.trim() }
        if (id.isBlank() && handle.isNullOrBlank()) return null
        val finalId = id.ifBlank { handle.orEmpty() }
        return SubscribedChannel(
            id = finalId,
            name = cleanName.ifBlank { finalId },
            handle = handle,
            source = SubscribedChannel.SOURCE_IMPORTED,
        )
    }

    private fun extractChannelIdFromUrl(url: String): String {
        if (url.isBlank()) return ""
        val decoded = runCatching { URLDecoder.decode(url, "UTF-8") }.getOrDefault(url)
        return channelIdRegex.find(decoded)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun extractHandleFromUrl(url: String): String? {
        if (url.isBlank()) return null
        return handleRegex.find(url)?.groupValues?.getOrNull(1)
    }

    private fun unescapeXml(value: String): String = value
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
}
