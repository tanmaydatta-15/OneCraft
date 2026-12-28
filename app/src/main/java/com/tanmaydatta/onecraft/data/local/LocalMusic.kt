package com.tanmaydatta.onecraft.data.local

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.tanmaydatta.onecraft.data.model.Song
import com.tanmaydatta.onecraft.data.settings.LibrarySettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Immutable
data class MusicFolder(
    val path: String = "",
    val name: String = "",
    val songCount: Int = 0,
    val included: Boolean = true,
) {
    companion object {
        private val _progress = MutableStateFlow(LocalScanProgress())
        val progress: StateFlow<LocalScanProgress> = _progress.asStateFlow()

        fun forget(@Suppress("UNUSED_PARAMETER") context: Context) = Unit
        fun use(@Suppress("UNUSED_PARAMETER") context: Context, @Suppress("UNUSED_PARAMETER") tree: Uri): Boolean = false
    }
}

@Immutable
data class DatedTrack(
    val song: Song,
    val addedAt: Long = 0L,
)

@Immutable
data class LocalScanProgress(
    val scanning: Boolean = false,
    val found: Int = 0,
    val done: Int = 0,
    val total: Int = 0,
)

object LocalMusic {
    const val PREFIX = "local:"

    private val AUDIO_EXTS = setOf("mp3", "m4a", "opus", "flac", "wav", "ogg", "aac", "webm")

    val audioPermission: String
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    private val _progress = MutableStateFlow(LocalScanProgress())
    val progress: StateFlow<LocalScanProgress> = _progress.asStateFlow()

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    private val _folders = MutableStateFlow<List<MusicFolder>>(emptyList())
    val folders: StateFlow<List<MusicFolder>> = _folders.asStateFlow()

    @Volatile
    private var lastCount: Int = 0

    fun isLocal(id: String): Boolean = id.startsWith(PREFIX)

    fun contentUri(id: String): Uri? = runCatching {
        Uri.parse(id.removePrefix(PREFIX))
    }.getOrNull()

    fun hasSystemAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED

    /**
     * Returns true when MediaStore audio permission is granted, OR when the app's own downloaded
     * audio directory contains playable files (so users see downloaded tracks immediately).
     */
    fun canRead(
        context: Context,
        @Suppress("UNUSED_PARAMETER") settings: LibrarySettings? = null,
    ): Boolean = hasSystemAudioPermission(context) || ownDownloadedFiles(context).isNotEmpty()

    private fun ownDownloadedFiles(context: Context): List<File> {
        val dirs = listOfNotNull(
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "OneCraft"),
            File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "OneCraft"),
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "OneCraft"),
        )
        return dirs
            .filter { it.exists() && it.isDirectory }
            .flatMap { dir -> dir.walkTopDown().maxDepth(2).filter { it.isFile && it.extension.lowercase(Locale.US) in AUDIO_EXTS && it.length() > 0L }.toList() }
            .distinctBy { it.absolutePath }
    }

    suspend fun folders(context: Context): List<Pair<String, Int>> = withContext(Dispatchers.IO) {
        val counts = linkedMapOf<String, Int>()
        if (hasSystemAudioPermission(context)) {
            runCatching {
                val projection = arrayOf(
                    MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.IS_MUSIC,
                )
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    "${MediaStore.Audio.Media.DURATION} >= 1000",
                    null,
                    null,
                )?.use { cursor ->
                    val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                    while (cursor.moveToNext()) {
                        val path = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                        val parent = path?.let { File(it).parentFile?.name }.orEmpty()
                        if (parent.isNotBlank()) {
                            counts[parent] = (counts[parent] ?: 0) + 1
                        }
                    }
                }
            }
        }
        ownDownloadedFiles(context).forEach { file ->
            val parent = file.parentFile?.name ?: "OneCraft"
            counts[parent] = (counts[parent] ?: 0) + 1
        }
        val list = counts.entries.map { it.key to it.value }.sortedByDescending { it.second }
        _folders.value = list.map { (name, count) -> MusicFolder(path = name, name = name, songCount = count) }
        list
    }

    fun cachedCount(@Suppress("UNUSED_PARAMETER") settings: LibrarySettings? = null): Int = lastCount

    suspend fun count(
        context: Context,
        settings: LibrarySettings? = null,
    ): Int = tracksDated(context, settings).size

    fun forget(@Suppress("UNUSED_PARAMETER") context: Context? = null) {
        lastCount = 0
        _ready.value = false
    }

    suspend fun tracks(
        context: Context,
        settings: LibrarySettings? = null,
    ): List<Song> = tracksDated(context, settings).map { it.first }

    suspend fun tracksDated(
        context: Context,
        settings: LibrarySettings? = null,
    ): List<Pair<Song, Long>> = withContext(Dispatchers.IO) {
        _progress.value = LocalScanProgress(scanning = true)
        val result = mutableListOf<Pair<Song, Long>>()
        val seenKeys = HashSet<String>()
        val filterNonMusic = settings?.filterNonMusic == true
        val folderFilter = settings?.localFolder?.takeIf { it.isNotBlank() }

        if (hasSystemAudioPermission(context)) {
            runCatching {
                val projection = arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.ALBUM_ID,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.DATE_ADDED,
                    MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.SIZE,
                )
                val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    if (filterNonMusic) "${MediaStore.Audio.Media.DURATION} >= 15000" else "${MediaStore.Audio.Media.DURATION} >= 1000",
                    null,
                    sortOrder,
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val albumIdIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                    val durIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val addedIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                    val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idIdx)
                        val title = cursor.getString(titleIdx)?.takeIf { it.isNotBlank() } ?: continue
                        val artist = cursor.getString(artistIdx)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown artist"
                        val album = cursor.getString(albumIdx)?.takeIf { it.isNotBlank() && it != "<unknown>" }
                        val path = if (dataIdx >= 0) cursor.getString(dataIdx) else null
                        if (folderFilter != null && path != null && !path.contains(folderFilter, ignoreCase = true)) continue
                        if (filterNonMusic && path != null) {
                            val lower = path.lowercase(Locale.US)
                            if (lower.contains("/whatsapp audio/") || lower.contains("/callrecordings/") || lower.contains("/notifications/") || lower.contains("/ringtones/")) {
                                continue
                            }
                        }
                        val durMs = cursor.getLong(durIdx)
                        val addedMs = cursor.getLong(addedIdx) * 1000L
                        val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        val albumId = if (albumIdIdx >= 0) cursor.getLong(albumIdIdx) else -1L
                        val artUri = if (albumId > 0L) {
                            ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId).toString()
                        } else null
                        val dedupKey = "${title.lowercase(Locale.US)}|${durMs / 2000L}"
                        if (seenKeys.add(dedupKey)) {
                            path?.let { seenKeys.add(File(it).nameWithoutExtension.lowercase(Locale.US)) }
                            result += Song(
                                videoId = "$PREFIX$contentUri",
                                title = title,
                                artist = artist,
                                albumName = album,
                                thumbnailUrl = artUri,
                                durationText = formatDuration(durMs),
                                addedAt = addedMs,
                                playbackSourceId = contentUri.toString(),
                            ) to addedMs
                        }
                    }
                }
            }
        }

        // Also include OneCraft's own downloaded audio files so they appear in On this device even without MediaStore indexing
        ownDownloadedFiles(context).forEach { file ->
            if (folderFilter != null && !file.absolutePath.contains(folderFilter, ignoreCase = true)) return@forEach
            val baseKey = file.nameWithoutExtension.lowercase(Locale.US)
            if (seenKeys.add(baseKey)) {
                val uri = Uri.fromFile(file).toString()
                val title = file.nameWithoutExtension.replace('_', ' ').trim()
                result += Song(
                    videoId = "$PREFIX$uri",
                    title = title,
                    artist = "OneCraft Download",
                    thumbnailUrl = null,
                    durationText = null,
                    addedAt = file.lastModified(),
                    playbackSourceId = uri,
                ) to file.lastModified()
            }
        }

        val sorted = result.sortedByDescending { it.second }
        lastCount = sorted.size
        _ready.value = true
        _progress.value = LocalScanProgress(scanning = false, found = sorted.size, done = sorted.size, total = sorted.size)
        sorted
    }

    suspend fun firstWithArtwork(
        @Suppress("UNUSED_PARAMETER") context: Context,
        songs: List<Song>,
    ): Song? = songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }

    fun firstWithArtwork(songs: List<Song>): String? = songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl

    private fun formatDuration(ms: Long): String? {
        if (ms <= 0L) return null
        val total = ms / 1000L
        val m = total / 60L
        val s = total % 60L
        return String.format(Locale.US, "%d:%02d", m, s)
    }
}
