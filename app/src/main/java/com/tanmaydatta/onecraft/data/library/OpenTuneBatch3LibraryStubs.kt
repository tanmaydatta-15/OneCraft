package com.tanmaydatta.onecraft.data.library

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import com.tanmaydatta.onecraft.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

object LibraryArtwork {
    private val _covers = MutableStateFlow<Map<String, String>>(emptyMap())
    val covers: StateFlow<Map<String, String>> = _covers.asStateFlow()

    fun coverFor(@Suppress("UNUSED_PARAMETER") id: String): String? = _covers.value[id]
    fun local(@Suppress("UNUSED_PARAMETER") url: String): String? = null
    fun setCover(id: String, url: String?) {
        _covers.value = if (url == null) _covers.value - id else _covers.value + (id to url)
    }
    fun keep(@Suppress("UNUSED_PARAMETER") urls: List<String?>, @Suppress("UNUSED_PARAMETER") opened: Boolean = false) = Unit
}

object LikedSync {
    @Immutable
    data class Status(val running: Boolean = false, val message: String? = null)

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    fun sync(@Suppress("UNUSED_PARAMETER") context: Context? = null) = Unit
}

object YtmSync {
    @Immutable
    data class Status(
        val running: Boolean = false,
        val checking: Boolean = false,
        val current: String? = null,
        val index: Int = 0,
        val changed: Int = 0,
        val message: String? = null,
        val line: String? = null,
        val count: Int = 0,
        val total: Int = 0,
        val error: String? = null,
        val lastSynced: Long = 0L,
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    fun sync(@Suppress("UNUSED_PARAMETER") context: Context? = null) = Unit
    fun check(@Suppress("UNUSED_PARAMETER") force: Boolean = false) = Unit
}

enum class SmartSource(val label: String) {
    EVERYTHING("Everything"),
    HISTORY("Played"),
    LIKED("Liked"),
    DOWNLOADS("Downloads"),
}

enum class SmartMatch(val label: String) { ALL("All"), ANY("Any") }

enum class SmartSort(val label: String) {
    MOST_PLAYED("Most played"),
    RECENTLY_PLAYED("Recently played"),
    LONGEST_UNPLAYED("Longest unplayed"),
    NEWEST("Newest"),
    TITLE("Title"),
    ARTIST("Artist"),
    SHUFFLE("Shuffle"),
}

sealed interface SmartRule {
    @Immutable
    data class Plays(val atLeast: Int = 1, val withinDays: Int? = null) : SmartRule

    @Immutable
    data class NotPlayedFor(val days: Int = 90) : SmartRule

    @Immutable
    data class NewWithin(val days: Int = 30) : SmartRule

    @Immutable
    data class Artist(val name: String = "") : SmartRule

    data object Liked : SmartRule
    data object Downloaded : SmartRule
    data object Lossless : SmartRule
}

@Immutable
data class SmartRules(
    val from: SmartSource = SmartSource.EVERYTHING,
    val match: SmartMatch = SmartMatch.ALL,
    val conditions: List<SmartRule> = emptyList(),
    val sort: SmartSort = SmartSort.MOST_PLAYED,
    val limit: Int? = null,
) {
    val contradictory: Boolean get() = false
}

/**
 * Pure-Kotlin line/pipe serializer for [SmartRules] so persistence works identically on Android
 * and pure JVM unit tests without depending on `org.json`.
 */
object SmartRulesSerializer : kotlinx.serialization.json.JsonSerializer<SmartRules> {
    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("|", "\\p").replace(";", "\\s").replace("\n", "\\n")
    private fun unesc(s: String): String = s.replace("\\n", "\n").replace("\\s", ";").replace("\\p", "|").replace("\\\\", "\\")

    fun encode(rules: SmartRules): String = buildString {
        append("from=").append(rules.from.name).append('\n')
        append("match=").append(rules.match.name).append('\n')
        append("sort=").append(rules.sort.name).append('\n')
        append("limit=").append(rules.limit ?: "").append('\n')
        append("cond=")
        append(
            rules.conditions.joinToString(";") { rule ->
                when (rule) {
                    is SmartRule.Plays -> "PLAYS|${rule.atLeast}|${rule.withinDays ?: ""}"
                    is SmartRule.NotPlayedFor -> "NOTPLAYED|${rule.days}"
                    is SmartRule.NewWithin -> "NEW|${rule.days}"
                    is SmartRule.Artist -> "ARTIST|${esc(rule.name)}"
                    SmartRule.Liked -> "LIKED"
                    SmartRule.Downloaded -> "DOWNLOADED"
                    SmartRule.Lossless -> "LOSSLESS"
                }
            }
        )
    }

    fun decode(raw: String): SmartRules = runCatching {
        var from = SmartSource.EVERYTHING
        var match = SmartMatch.ALL
        var sort = SmartSort.MOST_PLAYED
        var limit: Int? = null
        val conditions = mutableListOf<SmartRule>()
        raw.lineSequence().forEach { line ->
            val eq = line.indexOf('=')
            if (eq <= 0) return@forEach
            val k = line.substring(0, eq)
            val v = line.substring(eq + 1)
            when (k) {
                "from" -> from = runCatching { SmartSource.valueOf(v) }.getOrDefault(from)
                "match" -> match = runCatching { SmartMatch.valueOf(v) }.getOrDefault(match)
                "sort" -> sort = runCatching { SmartSort.valueOf(v) }.getOrDefault(sort)
                "limit" -> limit = v.toIntOrNull()?.takeIf { it > 0 }
                "cond" -> if (v.isNotBlank()) {
                    v.split(';').forEach { token ->
                        val parts = token.split('|')
                        when (parts.firstOrNull()) {
                            "PLAYS" -> conditions += SmartRule.Plays(
                                atLeast = parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                                withinDays = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it > 0 },
                            )
                            "NOTPLAYED" -> conditions += SmartRule.NotPlayedFor(
                                days = parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 90,
                            )
                            "NEW" -> conditions += SmartRule.NewWithin(
                                days = parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 30,
                            )
                            "ARTIST" -> {
                                val name = unesc(parts.getOrNull(1).orEmpty()).trim()
                                if (name.isNotBlank()) conditions += SmartRule.Artist(name)
                            }
                            "LIKED" -> conditions += SmartRule.Liked
                            "DOWNLOADED" -> conditions += SmartRule.Downloaded
                            "LOSSLESS" -> conditions += SmartRule.Lossless
                        }
                    }
                }
            }
        }
        SmartRules(from = from, match = match, conditions = conditions, sort = sort, limit = limit)
    }.getOrDefault(SmartRules())
}

@Immutable
data class SmartPlaylist(
    val id: String = "",
    val name: String = "",
    val rules: SmartRules = SmartRules(),
    val songIds: List<String> = emptyList(),
    val coverUrl: String? = null,
    val createdAt: Long = 0L,
)

@Immutable
data class SongRef(
    val videoId: String = "",
    val title: String = "",
    val artist: String = "",
    val thumbnailUrl: String? = null,
    val durationText: String? = null,
) {
    fun toSong(): Song = Song(
        videoId = videoId,
        title = title,
        artist = artist,
        thumbnailUrl = thumbnailUrl,
        durationText = durationText,
    )
}

object SmartPlaylists {
    private const val PREFS_NAME = "onecraft_smart_playlists"
    private const val KEY_IDS = "smart_ids"
    private const val PREFIX_RECORD = "smart_rec_"

    val presets: List<Pair<String, SmartRules>> = listOf(
        "Most played" to SmartRules(from = SmartSource.HISTORY, sort = SmartSort.MOST_PLAYED, limit = 50),
        "Recently played" to SmartRules(from = SmartSource.HISTORY, sort = SmartSort.RECENTLY_PLAYED, limit = 50),
        "Liked & downloaded" to SmartRules(from = SmartSource.LIKED, conditions = listOf(SmartRule.Downloaded)),
        "Fresh finds" to SmartRules(from = SmartSource.EVERYTHING, sort = SmartSort.NEWEST, limit = 30),
    )

    @Immutable
    data class Facts(
        val history: List<com.tanmaydatta.onecraft.data.history.HistoryRecord> = emptyList(),
        val liked: List<Song> = emptyList(),
        val downloads: Map<String, com.tanmaydatta.onecraft.data.download.DownloadEntry> = emptyMap(),
        val playlists: List<LocalPlaylist> = emptyList(),
    )

    private var prefs: SharedPreferences? = null
    private var lastFactsProvider: (() -> Facts)? = null
    private val _all = MutableStateFlow<List<SmartPlaylist>>(emptyList())
    val all: StateFlow<List<SmartPlaylist>> = _all.asStateFlow()

    private val _records = MutableStateFlow<List<SmartPlaylist>>(emptyList())
    val records: StateFlow<List<SmartPlaylist>> = _records.asStateFlow()

    fun init(context: Context, factsProvider: (() -> Facts)? = null) {
        if (factsProvider != null) lastFactsProvider = factsProvider
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            loadFromPrefs()
        }
    }

    fun attachFactsProvider(provider: () -> Facts) {
        lastFactsProvider = provider
    }

    private fun loadFromPrefs() {
        val sp = prefs ?: return
        val ids = sp.getString(KEY_IDS, null)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val loaded = ids.mapNotNull { id ->
            val raw = sp.getString("$PREFIX_RECORD$id", null) ?: return@mapNotNull null
            val lines = raw.split("\u001E", limit = 3)
            if (lines.size < 3) return@mapNotNull null
            val name = lines[0]
            val createdAt = lines[1].toLongOrNull() ?: 0L
            val rules = SmartRulesSerializer.decode(lines[2])
            SmartPlaylist(id = id, name = name, rules = rules, createdAt = createdAt)
        }
        _all.value = loaded
        _records.value = loaded
    }

    private fun saveToPrefs(list: List<SmartPlaylist>) {
        val sp = prefs ?: return
        val editor = sp.edit()
        val ids = list.map { it.id }
        editor.putString(KEY_IDS, ids.joinToString(","))
        list.forEach { pl ->
            val encoded = listOf(pl.name, pl.createdAt.toString(), SmartRulesSerializer.encode(pl.rules)).joinToString("\u001E")
            editor.putString("$PREFIX_RECORD${pl.id}", encoded)
        }
        editor.apply()
    }

    fun get(id: String): SmartPlaylist? = _all.value.firstOrNull { it.id == id }

    fun create(name: String, rules: SmartRules): SmartPlaylist {
        val cleanName = name.trim().ifBlank { "Smart playlist" }
        val created = SmartPlaylist(
            id = "smart_${System.currentTimeMillis()}",
            name = cleanName,
            rules = rules,
            createdAt = System.currentTimeMillis(),
        )
        val next = _all.value + created
        _all.value = next
        _records.value = next
        saveToPrefs(next)
        return created
    }

    fun update(playlist: SmartPlaylist) {
        val next = _all.value.map { if (it.id == playlist.id) playlist else it }
        _all.value = next
        _records.value = next
        saveToPrefs(next)
    }

    fun delete(id: String) {
        val next = _all.value.filterNot { it.id == id }
        _all.value = next
        _records.value = next
        prefs?.edit()?.remove("$PREFIX_RECORD$id")?.apply()
        saveToPrefs(next)
    }

    fun resolve(playlist: SmartPlaylist): List<Song> {
        val facts = lastFactsProvider?.invoke() ?: Facts(
            liked = LibraryStore.liked.value,
            playlists = LibraryStore.playlists.value,
        )
        return songs(playlist.rules, facts).map { it.toSong() }
    }

    fun songs(
        rules: SmartRules,
        facts: Facts,
        seed: Long = 0L,
    ): List<SongRef> {
        val nowMs = System.currentTimeMillis()
        val dayMs = 86_400_000L
        val likedIds = facts.liked.mapTo(HashSet()) { it.videoId }
        val downloadedIds = facts.downloads.keys
        val historyById = facts.history.groupBy { it.videoId }

        data class Candidate(
            val ref: SongRef,
            val plays: Int,
            val lastPlayedMs: Long,
            val addedMs: Long,
            val isLiked: Boolean,
            val isDownloaded: Boolean,
            val isLossless: Boolean,
        )

        val candidatesById = linkedMapOf<String, Candidate>()
        fun upsert(
            id: String,
            title: String,
            artist: String,
            thumb: String?,
            dur: String?,
            addedMs: Long = 0L,
        ) {
            if (id.isBlank()) return
            val existing = candidatesById[id]
            val histList = historyById[id].orEmpty()
            val dl = facts.downloads[id]
            val plays = histList.size.takeIf { it > 0 } ?: existing?.plays ?: 0
            val lastPlayed = histList.maxOfOrNull { it.playedAt } ?: existing?.lastPlayedMs ?: 0L
            val isLiked = id in likedIds
            val isDownloaded = id in downloadedIds || (dl != null)
            val codec = dl?.codec.orEmpty()
            val isLossless = codec.contains("FLAC", ignoreCase = true) ||
                codec.contains("WAV", ignoreCase = true) ||
                (dl?.bits ?: 0) >= 24 ||
                title.contains("FLAC", ignoreCase = true)
            candidatesById[id] = Candidate(
                ref = SongRef(
                    videoId = id,
                    title = title.ifBlank { existing?.ref?.title.orEmpty() },
                    artist = artist.ifBlank { existing?.ref?.artist.orEmpty() },
                    thumbnailUrl = thumb?.takeIf { it.isNotBlank() } ?: existing?.ref?.thumbnailUrl,
                    durationText = dur?.takeIf { it.isNotBlank() } ?: existing?.ref?.durationText,
                ),
                plays = plays,
                lastPlayedMs = lastPlayed,
                addedMs = maxOf(addedMs, existing?.addedMs ?: 0L),
                isLiked = isLiked,
                isDownloaded = isDownloaded,
                isLossless = isLossless,
            )
        }

        val includeHistory = rules.from == SmartSource.EVERYTHING || rules.from == SmartSource.HISTORY
        val includeLiked = rules.from == SmartSource.EVERYTHING || rules.from == SmartSource.LIKED
        val includePlaylists = rules.from == SmartSource.EVERYTHING
        val includeDownloads = rules.from == SmartSource.EVERYTHING || rules.from == SmartSource.DOWNLOADS

        if (includeHistory) {
            facts.history.forEach { r ->
                upsert(r.videoId, r.title, r.artist, r.thumbnailUrl, r.durationText, r.playedAt)
            }
        }
        if (includeLiked) {
            facts.liked.forEach { s ->
                upsert(s.videoId, s.title, s.artist, s.thumbnailUrl, s.durationText, s.addedAt)
            }
        }
        if (includePlaylists) {
            facts.playlists.forEach { pl ->
                pl.songs.forEach { s ->
                    upsert(s.videoId, s.title, s.artist, s.thumbnailUrl, s.durationText, s.addedAt)
                }
            }
        }
        if (includeDownloads) {
            facts.downloads.values.forEach { d ->
                upsert(d.videoId, d.song.title, d.song.artist, d.song.thumbnailUrl, d.song.durationText, d.addedAt)
            }
        }

        fun matchesRule(c: Candidate, rule: SmartRule): Boolean = when (rule) {
            is SmartRule.Plays -> {
                val countOk = c.plays >= rule.atLeast
                val windowOk = rule.withinDays == null || (c.lastPlayedMs >= nowMs - rule.withinDays * dayMs)
                countOk && windowOk
            }
            is SmartRule.NotPlayedFor -> c.lastPlayedMs == 0L || c.lastPlayedMs <= nowMs - rule.days * dayMs
            is SmartRule.NewWithin -> c.addedMs >= nowMs - rule.days * dayMs
            is SmartRule.Artist -> {
                val needle = fold(rule.name)
                needle.isBlank() || fold(c.ref.artist).contains(needle)
            }
            SmartRule.Liked -> c.isLiked
            SmartRule.Downloaded -> c.isDownloaded
            SmartRule.Lossless -> c.isLossless
        }

        val filtered = candidatesById.values.filter { c ->
            if (rules.conditions.isEmpty()) true
            else if (rules.match == SmartMatch.ALL) rules.conditions.all { matchesRule(c, it) }
            else rules.conditions.any { matchesRule(c, it) }
        }

        val sorted = when (rules.sort) {
            SmartSort.MOST_PLAYED -> filtered.sortedWith(compareByDescending<Candidate> { it.plays }.thenByDescending { it.lastPlayedMs })
            SmartSort.RECENTLY_PLAYED -> filtered.sortedByDescending { it.lastPlayedMs }
            SmartSort.LONGEST_UNPLAYED -> filtered.sortedBy { it.lastPlayedMs }
            SmartSort.NEWEST -> filtered.sortedByDescending { it.addedMs }
            SmartSort.TITLE -> filtered.sortedBy { fold(it.ref.title) }
            SmartSort.ARTIST -> filtered.sortedBy { fold(it.ref.artist) }
            SmartSort.SHUFFLE -> if (seed != 0L) filtered.shuffled(kotlin.random.Random(seed)) else filtered.shuffled()
        }

        val limited = rules.limit?.takeIf { it > 0 }?.let { sorted.take(it) } ?: sorted
        return limited.map { it.ref }
    }

    fun artists(facts: Facts): List<String> =
        (facts.history.map { it.artist } + facts.liked.map { it.artist } + facts.playlists.flatMap { p -> p.songs.map { it.artist } })
            .filter { it.isNotBlank() }
            .distinctBy { fold(it) }
            .sortedBy { fold(it) }

    fun fold(text: String): String = text.trim().lowercase(Locale.US)
}
