package com.tanmaydatta.onecraft.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import com.tanmaydatta.onecraft.R
import com.tanmaydatta.onecraft.data.local.OneCraftDatabase
import com.tanmaydatta.onecraft.data.local.PlaylistEntity
import com.tanmaydatta.onecraft.data.local.PlaylistTrackCrossRef
import com.tanmaydatta.onecraft.data.local.TrackRecordEntity
import com.tanmaydatta.onecraft.data.model.PlaylistUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class BackupSummary(
    val ok: Boolean,
    val message: String,
    val tracksCount: Int = 0,
    val playlistsCount: Int = 0,
)

/**
 * Self-contained local JSON backup/restore, M3U playlist export, and optional manual
 * SAF folder sync (zero extra dependencies — uses org.json & DocumentsContract).
 */
object OneCraftBackupManager {
    private const val BACKUP_VERSION = 1
    private const val BACKUP_FILE_NAME = "onecraft_backup.json"
    private const val PREFS_BACKUP = "onecraft_backup_prefs"
    private const val KEY_SYNC_TREE_URI = "sync_tree_uri"
    private const val KEY_LAST_SYNC_MS = "last_sync_ms"

    const val PREFS_HOME = "onecraft_home_prefs"
    const val PREFS_CUSTOM_EQ = "onecraft_eq_custom_presets"
    const val KEY_CUSTOM_EQ_JSON = "presets_json"

    suspend fun exportBackupJson(context: Context): String = withContext(Dispatchers.IO) {
        val dao = OneCraftDatabase.getInstance(context).oneCraftDao()
        val tracks = dao.getAllTracksSnapshot()
        val playlists = dao.getAllPlaylistsSnapshot()
        val refs = dao.getAllPlaylistTrackRefsSnapshot()
        val trackMap = tracks.associateBy { it.trackId }
        val refsByPlaylist = refs.groupBy { it.playlistId }

        val root = JSONObject().apply {
            put("app", "OneCraft")
            put("version", BACKUP_VERSION)
            put("exportedAtMs", System.currentTimeMillis())

            val tracksArr = JSONArray()
            tracks.forEach { t ->
                tracksArr.put(
                    JSONObject().apply {
                        put("trackId", t.trackId)
                        put("uriString", t.uriString)
                        put("title", t.title)
                        put("artist", t.artist)
                        put("isLiked", t.isLiked)
                        put("playCount", t.playCount)
                        put("lastPlayedAt", t.lastPlayedAt)
                    }
                )
            }
            put("tracks", tracksArr)

            val playlistsArr = JSONArray()
            playlists.forEach { pl ->
                val members = refsByPlaylist[pl.id].orEmpty().sortedBy { it.addedAt }
                val memberArr = JSONArray()
                members.forEach { ref ->
                    val t = trackMap[ref.trackId]
                    memberArr.put(
                        JSONObject().apply {
                            put("trackId", ref.trackId)
                            put("uriString", t?.uriString.orEmpty())
                            put("title", t?.title.orEmpty())
                            put("artist", t?.artist.orEmpty())
                            put("addedAt", ref.addedAt)
                        }
                    )
                }
                playlistsArr.put(
                    JSONObject().apply {
                        put("name", pl.name)
                        put("createdAt", pl.createdAt)
                        put("coverResId", pl.coverResId ?: JSONObject.NULL)
                        put("tracks", memberArr)
                    }
                )
            }
            put("playlists", playlistsArr)

            val homePrefs = context.getSharedPreferences(PREFS_HOME, Context.MODE_PRIVATE)
            put(
                "homePrefs",
                JSONObject().apply {
                    put("shelf_order", homePrefs.getString("shelf_order", "").orEmpty())
                    put("hidden_shelves", homePrefs.getString("hidden_shelves", "").orEmpty())
                }
            )

            val eqPrefs = context.getSharedPreferences(PREFS_CUSTOM_EQ, Context.MODE_PRIVATE)
            put("customEqPresets", eqPrefs.getString(KEY_CUSTOM_EQ_JSON, "[]").orEmpty())
        }
        root.toString(2)
    }

    suspend fun restoreBackupJson(
        context: Context,
        rawJson: String,
        mergeStats: Boolean = true,
    ): BackupSummary = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(rawJson)
            val dao = OneCraftDatabase.getInstance(context).oneCraftDao()
            val localTracks = dao.getAllTracksSnapshot()
            val byId = localTracks.associateBy { it.trackId }
            val byUri = localTracks.associateBy { it.uriString }
            val byTitleArtist = localTracks.associateBy { normalizeTrackKey(it.title, it.artist) }

            fun resolveLocalTrack(id: String, uri: String, title: String, artist: String): TrackRecordEntity? {
                if (id.isNotBlank()) byId[id]?.let { return it }
                if (uri.isNotBlank()) byUri[uri]?.let { return it }
                val key = normalizeTrackKey(title, artist)
                if (key.isNotBlank() && key != "|") byTitleArtist[key]?.let { return it }
                return null
            }

            var tracksRestored = 0
            val tracksArr = root.optJSONArray("tracks")
            if (tracksArr != null) {
                for (i in 0 until tracksArr.length()) {
                    val obj = tracksArr.optJSONObject(i) ?: continue
                    val match = resolveLocalTrack(
                        id = obj.optString("trackId"),
                        uri = obj.optString("uriString"),
                        title = obj.optString("title"),
                        artist = obj.optString("artist"),
                    ) ?: continue

                    val incomingLiked = obj.optBoolean("isLiked", false)
                    val incomingPlays = obj.optInt("playCount", 0).coerceAtLeast(0)
                    val incomingLastPlayed = obj.optLong("lastPlayedAt", 0L).coerceAtLeast(0L)

                    val finalLiked = if (mergeStats) (match.isLiked || incomingLiked) else incomingLiked
                    val finalPlays = if (mergeStats) maxOf(match.playCount, incomingPlays) else incomingPlays
                    val finalLastPlayed = if (mergeStats) maxOf(match.lastPlayedAt, incomingLastPlayed) else incomingLastPlayed

                    if (finalLiked != match.isLiked) {
                        dao.setLiked(match.trackId, finalLiked)
                    }
                    if (finalPlays != match.playCount || finalLastPlayed != match.lastPlayedAt) {
                        dao.setTrackPlayStats(match.trackId, finalPlays, finalLastPlayed)
                    }
                    tracksRestored++
                }
            }

            var playlistsRestored = 0
            val playlistsArr = root.optJSONArray("playlists")
            if (playlistsArr != null) {
                val existingByName = dao.getAllPlaylistsSnapshot().associateBy { it.name.trim().lowercase() }.toMutableMap()
                for (i in 0 until playlistsArr.length()) {
                    val obj = playlistsArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isBlank()) continue
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    val existing = existingByName[name.lowercase()]
                    val targetPlaylistId = existing?.id ?: dao.insertPlaylist(
                        PlaylistEntity(
                            name = name,
                            coverResId = obj.optInt("coverResId", R.drawable.bg_cover_aurora)
                                .takeIf { it != 0 } ?: R.drawable.bg_cover_aurora,
                            createdAt = createdAt,
                        )
                    )
                    val memberArr = obj.optJSONArray("tracks")
                    val resolvedRefs = mutableListOf<PlaylistTrackCrossRef>()
                    val seenIds = mutableSetOf<String>()
                    if (memberArr != null) {
                        for (j in 0 until memberArr.length()) {
                            val m = memberArr.optJSONObject(j) ?: continue
                            val match = resolveLocalTrack(
                                id = m.optString("trackId"),
                                uri = m.optString("uriString"),
                                title = m.optString("title"),
                                artist = m.optString("artist"),
                            ) ?: continue
                            if (seenIds.add(match.trackId)) {
                                resolvedRefs.add(
                                    PlaylistTrackCrossRef(
                                        playlistId = targetPlaylistId,
                                        trackId = match.trackId,
                                        addedAt = m.optLong("addedAt", System.currentTimeMillis() + j),
                                    )
                                )
                            }
                        }
                    }
                    if (resolvedRefs.isNotEmpty()) {
                        if (mergeStats) {
                            dao.insertPlaylistTrackRefs(resolvedRefs)
                        } else {
                            dao.replacePlaylistTracks(targetPlaylistId, resolvedRefs)
                        }
                    }
                    playlistsRestored++
                }
            }

            root.optJSONObject("homePrefs")?.let { hp ->
                val prefs = context.getSharedPreferences(PREFS_HOME, Context.MODE_PRIVATE).edit()
                val order = hp.optString("shelf_order")
                val hidden = hp.optString("hidden_shelves")
                if (order.isNotBlank()) prefs.putString("shelf_order", order)
                if (hp.has("hidden_shelves")) prefs.putString("hidden_shelves", hidden)
                prefs.apply()
            }

            val customEq = root.optString("customEqPresets", "")
            if (customEq.startsWith("[")) {
                context.getSharedPreferences(PREFS_CUSTOM_EQ, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CUSTOM_EQ_JSON, customEq)
                    .apply()
            }

            BackupSummary(
                ok = true,
                message = "Restored $tracksRestored track stats & $playlistsRestored playlists",
                tracksCount = tracksRestored,
                playlistsCount = playlistsRestored,
            )
        }.getOrElse { e ->
            BackupSummary(
                ok = false,
                message = "Restore failed: ${e.message ?: "Invalid backup JSON"}",
            )
        }
    }

    fun buildM3uContent(playlist: PlaylistUi): String {
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        sb.appendLine("#PLAYLIST:${playlist.name}")
        playlist.tracks.forEach { t ->
            val seconds = (t.durationMs / 1000L).coerceAtLeast(0L)
            val artist = t.artist.ifBlank { "Unknown Artist" }
            sb.appendLine("#EXTINF:$seconds,$artist - ${t.title}")
            sb.appendLine(t.uriString)
        }
        return sb.toString()
    }

    fun shareM3uPlaylist(context: Context, playlist: PlaylistUi): Boolean = runCatching {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = sanitizeFileName(playlist.name).ifBlank { "playlist" }
        val outFile = File(exportDir, "$safeName.m3u")
        outFile.writeText(buildM3uContent(playlist), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/x-mpegurl"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, "${playlist.name}.m3u")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Export ${playlist.name}.m3u").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)

    suspend fun writeJsonToUri(context: Context, uri: Uri): BackupSummary = withContext(Dispatchers.IO) {
        runCatching {
            val json = exportBackupJson(context)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Could not open destination file")
            val dao = OneCraftDatabase.getInstance(context).oneCraftDao()
            val tCount = dao.getAllTracksSnapshot().size
            val pCount = dao.getAllPlaylistsSnapshot().size
            BackupSummary(
                ok = true,
                message = "Saved backup ($tCount tracks, $pCount playlists)",
                tracksCount = tCount,
                playlistsCount = pCount,
            )
        }.getOrElse { e ->
            BackupSummary(ok = false, message = "Export failed: ${e.message ?: "Write error"}")
        }
    }

    suspend fun readAndRestoreFromUri(
        context: Context,
        uri: Uri,
        mergeStats: Boolean = true,
    ): BackupSummary = withContext(Dispatchers.IO) {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull()
        if (text.isNullOrBlank()) {
            return@withContext BackupSummary(ok = false, message = "Could not read backup file")
        }
        restoreBackupJson(context, text, mergeStats)
    }

    suspend fun writeM3uToUri(context: Context, uri: Uri, playlist: PlaylistUi): BackupSummary = withContext(Dispatchers.IO) {
        runCatching {
            val content = buildM3uContent(playlist)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("Could not open destination file")
            BackupSummary(ok = true, message = "Exported ${playlist.name}.m3u (${playlist.tracks.size} tracks)")
        }.getOrElse { e ->
            BackupSummary(ok = false, message = "M3U export failed: ${e.message}")
        }
    }

    // --- Optional manual cloud folder sync via SAF (DocumentsContract) ---

    fun getSavedSyncFolderUri(context: Context): Uri? {
        val raw = context.getSharedPreferences(PREFS_BACKUP, Context.MODE_PRIVATE)
            .getString(KEY_SYNC_TREE_URI, null)
        return raw?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    fun getLastSyncTimestamp(context: Context): Long {
        return context.getSharedPreferences(PREFS_BACKUP, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_SYNC_MS, 0L)
    }

    fun saveSyncFolderUri(context: Context, treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(treeUri, flags) }
        context.getSharedPreferences(PREFS_BACKUP, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SYNC_TREE_URI, treeUri.toString())
            .apply()
    }

    fun clearSyncFolderUri(context: Context) {
        context.getSharedPreferences(PREFS_BACKUP, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SYNC_TREE_URI)
            .remove(KEY_LAST_SYNC_MS)
            .apply()
    }

    suspend fun syncBackupToFolder(
        context: Context,
        treeUri: Uri,
        playlists: List<PlaylistUi>,
    ): BackupSummary = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)

            fun findChildByName(displayName: String): Uri? {
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                )
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        if (cursor.getString(1) == displayName) {
                            return DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                        }
                    }
                }
                return null
            }

            fun writeOrCreate(displayName: String, mime: String, content: String) {
                val existing = findChildByName(displayName)
                val target = existing ?: DocumentsContract.createDocument(resolver, parentDocUri, mime, displayName)
                    ?: error("Could not create $displayName in folder")
                resolver.openOutputStream(target, "wt")?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error("Could not write $displayName")
            }

            val json = exportBackupJson(context)
            writeOrCreate(BACKUP_FILE_NAME, "application/json", json)

            var m3uWritten = 0
            playlists.forEach { pl ->
                val safe = sanitizeFileName(pl.name).ifBlank { "playlist_${pl.id}" }
                writeOrCreate("playlist_$safe.m3u", "audio/x-mpegurl", buildM3uContent(pl))
                m3uWritten++
            }

            val now = System.currentTimeMillis()
            context.getSharedPreferences(PREFS_BACKUP, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_SYNC_MS, now)
                .apply()

            BackupSummary(
                ok = true,
                message = "Synced $BACKUP_FILE_NAME + $m3uWritten M3U playlists to folder",
                playlistsCount = m3uWritten,
            )
        }.getOrElse { e ->
            BackupSummary(ok = false, message = "Folder sync failed: ${e.message ?: "Check folder permission"}")
        }
    }

    suspend fun restoreBackupFromFolder(
        context: Context,
        treeUri: Uri,
        mergeStats: Boolean = true,
    ): BackupSummary = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            )
            var foundUri: Uri? = null
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) == BACKUP_FILE_NAME) {
                        foundUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                        break
                    }
                }
            }
            val target = foundUri ?: return@withContext BackupSummary(
                ok = false,
                message = "No $BACKUP_FILE_NAME found in selected folder",
            )
            readAndRestoreFromUri(context, target, mergeStats)
        }.getOrElse { e ->
            BackupSummary(ok = false, message = "Folder restore failed: ${e.message ?: "Read error"}")
        }
    }

    fun formatFolderLabel(treeUri: Uri): String {
        val raw = runCatching { Uri.decode(treeUri.lastPathSegment.orEmpty()) }.getOrDefault("")
        return raw.substringAfter(':').ifBlank { raw.substringAfterLast('/') }.ifBlank { "Selected folder" }
    }

    private fun normalizeTrackKey(title: String, artist: String): String {
        return "${title.trim().lowercase()}|${artist.trim().lowercase()}"
    }

    private fun sanitizeFileName(name: String): String {
        return name.trim().replace(Regex("""[^\w\s-]"""), "").replace(Regex("""\s+"""), "_").take(48)
    }
}
