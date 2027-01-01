/*
 * OneCraft — Live Backend Bridge for Ported OpenTune Screens & Player
 * Connects PlaybackController, AudioEffectsController, Room library/playlists/likes,
 * LyricsRepository + LyricsTransliterator, FormatDetails/NerdStats, and local/online search.
 */
package com.tanmaydatta.onecraft.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.tanmaydatta.onecraft.data.ExploreFeed
import com.tanmaydatta.onecraft.data.MusicRepository
import com.tanmaydatta.onecraft.data.NerdStats
import com.tanmaydatta.onecraft.data.innertube.StreamResolver
import com.tanmaydatta.onecraft.data.library.LibraryStore
import com.tanmaydatta.onecraft.data.library.LocalPlaylist
import com.tanmaydatta.onecraft.data.lyrics.LyricLine as OpenTuneLyricLine
import com.tanmaydatta.onecraft.data.lyrics.Lyrics
import com.tanmaydatta.onecraft.data.lyrics.LyricsRepository as OpenTuneLyricsRepo
import com.tanmaydatta.onecraft.data.model.BrowseItem
import com.tanmaydatta.onecraft.data.model.BrowseType
import com.tanmaydatta.onecraft.data.model.HomeShelf
import com.tanmaydatta.onecraft.data.model.MediaTrack
import com.tanmaydatta.onecraft.data.model.MediaType
import com.tanmaydatta.onecraft.data.model.MoodGenre
import com.tanmaydatta.onecraft.data.model.SearchFilter
import com.tanmaydatta.onecraft.data.model.SearchResult
import com.tanmaydatta.onecraft.data.model.ShelfItem
import com.tanmaydatta.onecraft.data.model.Song
import com.tanmaydatta.onecraft.data.settings.LyricsSource
import com.tanmaydatta.onecraft.downloader.NewPipeEngine
import com.tanmaydatta.onecraft.metadata.LyricsProvider
import com.tanmaydatta.onecraft.metadata.LyricsRepository as OneCraftLyricsRepo
import com.tanmaydatta.onecraft.playback.AudioFormatInfo
import com.tanmaydatta.onecraft.playback.MeasuredBitrate
import com.tanmaydatta.onecraft.playback.SoundEffects
import com.tanmaydatta.onecraft.ui.browse.SongActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.TimeUnit

object OpenTuneBackendBridge {
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
    private val newPipeEngine: NewPipeEngine by lazy { NewPipeEngine(httpClient) }

    @Volatile
    private var attachedViewModel: OneCraftViewModel? = null

    private val _tracksRevision = kotlinx.coroutines.flow.MutableStateFlow(0)
    val tracksRevision: kotlinx.coroutines.flow.StateFlow<Int> = _tracksRevision

    val playerViewModel: PlayerViewModel = PlayerViewModel()

    fun MediaTrack.toOpenTuneSong(): Song = Song(
        videoId = id,
        title = title,
        artist = com.tanmaydatta.onecraft.ui.component.cleanArtistLabel(this),
        thumbnailUrl = artworkUriString,
        durationText = formatDuration(durationMs),
        albumName = album.ifBlank { null },
        isVideo = mediaType == MediaType.VIDEO,
        addedAt = dateAdded,
        playbackSourceId = uriString,
    )

    suspend fun autoTagTrack(
        context: android.content.Context,
        track: MediaTrack,
        onStatus: (String) -> Unit,
    ): com.tanmaydatta.onecraft.metadata.AutoTagOutcome {
        val outcome = com.tanmaydatta.onecraft.metadata.AutoTagEngine.autoTagAndEmbed(
            context = context,
            track = track,
            saveToFile = true,
            onStatus = onStatus,
        )
        val vm = attachedViewModel
        if (vm != null && outcome.matchedOnline && outcome.needsWritePermission == null) {
            vm.onTagEditorSaved(
                track = track,
                tags = outcome.tags,
                updatedArtworkUri = outcome.artworkUri,
                writtenToFile = outcome.writtenToFile,
                renamedFilePath = outcome.renamedFilePath,
            )
        }
        return outcome
    }

    fun requestEditTags(song: Song): Boolean {
        val vm = attachedViewModel ?: return false
        val track = song.resolveTrack(vm.allTracks.value)
            ?: vm.playbackState.value.currentTrack?.takeIf { it.id == song.videoId }
            ?: return false
        vm.openTagEditor(track)
        return true
    }

    private fun resolveQuickAudioPreset(vm: OneCraftViewModel): com.tanmaydatta.onecraft.data.model.DownloadFormatPreset =
        when (vm.settings.value.downloadAudioFormat) {
            com.tanmaydatta.onecraft.data.local.AudioFormatPref.M4A ->
                com.tanmaydatta.onecraft.data.model.DownloadFormatPreset.AUDIO_M4A_HIGH
            com.tanmaydatta.onecraft.data.local.AudioFormatPref.MP3 ->
                com.tanmaydatta.onecraft.data.model.DownloadFormatPreset.AUDIO_MP3_STANDARD
            com.tanmaydatta.onecraft.data.local.AudioFormatPref.OPUS,
            com.tanmaydatta.onecraft.data.local.AudioFormatPref.FLAC,
            com.tanmaydatta.onecraft.data.local.AudioFormatPref.NOT_SPECIFIED ->
                com.tanmaydatta.onecraft.data.model.DownloadFormatPreset.AUDIO_OPUS_HIGH
        }

    private fun quickDownloadUrl(vm: OneCraftViewModel, urlOrQuery: String, customTitle: String? = null) {
        val preset = resolveQuickAudioPreset(vm)
        vm.startDownload(
            url = urlOrQuery,
            customTitle = customTitle,
            preset = preset,
        )
    }

    /** Opens the full download configuration sheet (for long-press or "Download with options..."). */
    fun configureDownload(urlOrQuery: String): Boolean {
        val vm = attachedViewModel ?: return false
        vm.openDownloadSheet(urlOrQuery)
        return true
    }

    fun configureDownload(song: Song): Boolean {
        val vm = attachedViewModel ?: return false
        val candidateUrl = song.playbackSourceId?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: if (com.tanmaydatta.onecraft.data.isYouTubeId(song.videoId)) {
                "https://www.youtube.com/watch?v=${song.videoId}"
            } else {
                ""
            }
        vm.openDownloadSheet(candidateUrl.ifBlank { "${song.title} ${song.artist}".trim() })
        return true
    }

    fun requestDownload(song: Song): Boolean {
        val vm = attachedViewModel ?: return false
        if (song.resolveTrack(vm.allTracks.value) != null) {
            vm.showStatus("Already in your library")
            return true
        }
        val candidateUrl = song.playbackSourceId?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        } ?: if (com.tanmaydatta.onecraft.data.isYouTubeId(song.videoId)) {
            "https://www.youtube.com/watch?v=${song.videoId}"
        } else {
            ""
        }
        if (candidateUrl.isNotBlank()) {
            quickDownloadUrl(vm, candidateUrl, customTitle = song.title.takeIf { it.isNotBlank() })
        } else {
            vm.openDownloadSheet("${song.title} ${song.artist}".trim())
        }
        return true
    }

    fun isLocalOrDownloaded(song: Song): Boolean {
        val vm = attachedViewModel ?: return false
        return song.resolveTrack(vm.allTracks.value) != null
    }

    fun playDiscoverTrack(track: com.tanmaydatta.onecraft.data.sources.DiscoverTrack) {
        val vm = attachedViewModel ?: return
        val normTitle = track.title.trim().lowercase(Locale.US)
        val local = vm.allTracks.value.firstOrNull { candidate ->
            val candidateTitle = candidate.title.trim().lowercase(Locale.US)
            val titleMatch = candidateTitle == normTitle ||
                candidateTitle.substringBeforeLast('.').trim() == normTitle
            if (!titleMatch) return@firstOrNull false
            val candidateArtistUnknown = com.tanmaydatta.onecraft.ui.component.isUnknownArtistValue(candidate.artist)
            candidateArtistUnknown ||
                candidate.artist.equals(track.artist, ignoreCase = true) ||
                candidate.artist.contains(track.artist, ignoreCase = true) ||
                track.artist.contains(candidate.artist, ignoreCase = true)
        }
        if (local != null) {
            vm.playTrack(local, vm.allTracks.value)
            return
        }
        val queryUrl = track.sourceUrl?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        if (queryUrl != null) {
            quickDownloadUrl(vm, queryUrl, customTitle = track.title.takeIf { it.isNotBlank() })
        } else {
            vm.openDownloadSheet("${track.title} ${track.artist}".trim())
        }
    }

    fun downloadDiscoverTrack(track: com.tanmaydatta.onecraft.data.sources.DiscoverTrack) {
        val vm = attachedViewModel ?: return
        val targetUrl = track.sourceUrl?.takeIf {
            it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
        }
        if (targetUrl != null) {
            quickDownloadUrl(vm, targetUrl, customTitle = track.title.takeIf { it.isNotBlank() })
        } else {
            vm.openDownloadSheet("${track.title} ${track.artist}".trim())
        }
    }

    fun downloadedTrackKeys(): Set<String> {
        val vm = attachedViewModel ?: return emptySet()
        return vm.allTracks.value.mapTo(HashSet()) {
            "${it.title.trim().lowercase(Locale.US)}|${it.artist.trim().lowercase(Locale.US)}"
        }
    }

    fun resolveActiveDecoderName(mimeType: String, codecHint: String): String = try {
        val targetMime = mimeType.takeIf { it.isNotBlank() } ?: when (codecHint.uppercase(Locale.US)) {
            "MP3" -> "audio/mpeg"
            "M4A", "AAC" -> "audio/mp4a-latm"
            "FLAC" -> "audio/flac"
            "OPUS" -> "audio/opus"
            "OGG" -> "audio/vorbis"
            "WAV" -> "audio/raw"
            else -> ""
        }
        if (targetMime.isNotBlank()) {
            val list = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
            val match = list.codecInfos.firstOrNull { info ->
                !info.isEncoder && info.supportedTypes.any { it.equals(targetMime, ignoreCase = true) }
            }
            match?.name ?: "Media3 $codecHint decoder"
        } else {
            "Media3 $codecHint decoder"
        }
    } catch (_: Throwable) {
        "Media3 $codecHint decoder"
    }

    fun currentTrackFor(videoId: String): MediaTrack? =
        attachedViewModel?.allTracks?.value?.firstOrNull { it.id == videoId }
            ?: attachedViewModel?.playbackState?.value?.currentTrack?.takeIf { it.id == videoId }

    fun Song.resolveTrack(tracks: List<MediaTrack>): MediaTrack? =
        tracks.firstOrNull { it.id == videoId || (playbackSourceId != null && it.uriString == playbackSourceId) }

    fun estimateAudioFormat(track: MediaTrack): AudioFormatInfo {
        val codec = track.formatBadges.firstOrNull()
            ?: track.mimeType.substringAfter('/').uppercase(Locale.US).takeIf { it.isNotBlank() }
            ?: "AUDIO"
        val estimatedKbps = if (track.sizeBytes > 0L && track.durationMs > 1000L) {
            ((track.sizeBytes * 8L) / track.durationMs).toInt().coerceIn(32, 9600)
        } else {
            when (codec) {
                "FLAC", "WAV" -> 920
                "OPUS" -> 160
                "M4A", "AAC" -> 256
                else -> 320
            }
        }
        return AudioFormatInfo(
            codec = codec,
            bitrateKbps = estimatedKbps,
            sampleRateHz = if (codec == "FLAC" || codec == "WAV") 44100 else 48000,
            bitDepth = if (codec == "FLAC" || codec == "WAV") 16 else null,
            channels = 2,
            mimeType = track.mimeType,
        )
    }

    fun attach(viewModel: OneCraftViewModel) {
        attachedViewModel = viewModel
        val appCtx = viewModel.getApplication<android.app.Application>()
        com.tanmaydatta.onecraft.data.sources.DiscoverFeedRepository.init(appCtx)
        com.tanmaydatta.onecraft.data.library.SmartPlaylists.init(appCtx) {
            val all = viewModel.allTracks.value
            val likedSongs = all.filter { it.isLiked }.map { it.toOpenTuneSong() }
            val hist = all.filter { it.lastPlayedAt > 0L || it.playCount > 0 }.flatMap { track ->
                val count = track.playCount.coerceAtLeast(1).coerceAtMost(50)
                val ts = track.lastPlayedAt.takeIf { it > 0L } ?: track.dateAdded
                List(count) {
                    com.tanmaydatta.onecraft.data.history.HistoryRecord(
                        videoId = track.id,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        thumbnailUrl = track.artworkUriString,
                        durationText = formatDuration(track.durationMs),
                        durationMs = track.durationMs,
                        listenedMs = track.durationMs,
                        playedAt = ts,
                    )
                }
            }
            val dls = all.filter { it.source == com.tanmaydatta.onecraft.data.model.MediaSource.DOWNLOADED }
                .associate {
                    it.id to com.tanmaydatta.onecraft.data.download.DownloadEntry(
                        videoId = it.id,
                        state = com.tanmaydatta.onecraft.data.download.DownloadState.DONE,
                        progress = 1f,
                        bytes = it.sizeBytes,
                        song = it.toOpenTuneSong(),
                        addedAt = it.dateAdded,
                        codec = it.formatBadges.firstOrNull(),
                    )
                }
            com.tanmaydatta.onecraft.data.library.SmartPlaylists.Facts(
                history = hist,
                liked = likedSongs,
                downloads = dls,
                playlists = LibraryStore.playlists.value,
            )
        }

        // 1. Playback, queue, and MiniPlayer callbacks
        playerViewModel.onTogglePlayPause = { viewModel.playbackController.togglePlayPause() }
        playerViewModel.onSkipNext = { viewModel.playbackController.skipNext() }
        playerViewModel.onSkipPrevious = { viewModel.playbackController.skipPrevious() }
        playerViewModel.onSeekTo = { posMs -> viewModel.playbackController.seekTo(posMs) }
        playerViewModel.onCycleShuffle = { viewModel.playbackController.toggleShuffle() }
        playerViewModel.onCycleRepeatMode = { viewModel.playbackController.cycleRepeatMode() }
        playerViewModel.onMoveQueueItem = { from, to -> viewModel.playbackController.moveQueueItem(from, to) }
        playerViewModel.onPlayQueueItem = { idx ->
            val queue = viewModel.playbackState.value.queue
            val target = queue.getOrNull(idx)
            if (target != null) viewModel.playTrack(target, queue)
        }
        playerViewModel.onRemoveQueueItem = { idx -> viewModel.playbackController.removeQueueItems(setOf(idx)) }
        playerViewModel.onClearUpNext = { viewModel.playbackController.clearQueue(keepCurrent = true) }
        playerViewModel.onEnqueue = { song ->
            val match = song.resolveTrack(viewModel.allTracks.value)
            if (match != null) viewModel.playbackController.playNextInQueue(match)
        }
        playerViewModel.onDismiss = { viewModel.dismissPlayback() }
        playerViewModel.onRetryLyrics = {
            viewModel.playbackState.value.currentTrack?.let { current ->
                viewModel.loadLyricsForTrack(current, forceRefresh = true)
            }
        }

        // 2. DSP / Equalizer hook
        SoundEffects.onApply = { sound ->
            runCatching {
                viewModel.playbackController.setPlaybackSpeed(sound.speed)
                viewModel.playbackController.setPlaybackPitch(sound.pitch)
                viewModel.setEqEnabled(sound.equalizer)
                viewModel.setEqBassBoostEnabled(sound.bassBoost > 0)
                if (sound.bassBoost > 0) {
                    viewModel.setEqBassBoostStrength(sound.bassBoost.coerceIn(0, 1000))
                }
                viewModel.setEqBalance(sound.balance)
                val eqBands = com.tanmaydatta.onecraft.data.settings.AppSettings.equalizer.value.bands
                if (eqBands.isNotEmpty()) {
                    viewModel.setEqAllBands(eqBands)
                }
            }
        }
        playerViewModel.onUpdateSound = { transform ->
            com.tanmaydatta.onecraft.data.settings.AppSettings.updateSound(transform)
            SoundEffects.apply(com.tanmaydatta.onecraft.data.settings.AppSettings.sound.value)
        }

        // 3. LibraryStore -> Room-backed OneCraftViewModel mutations
        LibraryStore.onSetLiked = { videoId, liked ->
            val track = viewModel.allTracks.value.firstOrNull { it.id == videoId }
            if (track != null && track.isLiked != liked) {
                viewModel.toggleLike(track)
            }
        }
        LibraryStore.onCreatePlaylist = { name, initialId ->
            viewModel.createPlaylist(name, initialId)
        }
        LibraryStore.onDeletePlaylist = { id ->
            val longId = id.toLongOrNull()
            val playlist = longId?.let { target -> viewModel.playlists.value.firstOrNull { it.id == target } }
            if (playlist != null) viewModel.deletePlaylist(playlist)
        }
        LibraryStore.onAddToPlaylist = { id, songs ->
            val longId = id.toLongOrNull()
            if (longId != null) {
                val tracks = viewModel.allTracks.value
                songs.forEach { s ->
                    s.resolveTrack(tracks)?.let { viewModel.addTrackToPlaylist(longId, it) }
                }
            }
        }
        LibraryStore.onRemoveFromPlaylist = { id, videoIds ->
            val longId = id.toLongOrNull()
            if (longId != null) {
                val tracks = viewModel.allTracks.value
                videoIds.forEach { vid ->
                    tracks.firstOrNull { it.id == vid }?.let { viewModel.removeTrackFromPlaylist(longId, it) }
                }
            }
        }

        // 4. Home shelves & Explore canvas powered by OneCraft's real library
        MusicRepository.homeProvider = {
            withContext(Dispatchers.Default) { buildHomeShelves(viewModel.allTracks.value) }
        }
        ExploreFeed.canvasProvider = {
            withContext(Dispatchers.Default) { buildExploreCanvas(viewModel.allTracks.value) }
        }
        MusicRepository.collectionProvider = { id ->
            val tracks = viewModel.allTracks.value
            val matching = when {
                id.startsWith("album:") -> tracks.filter { it.album == id.removePrefix("album:") }
                id.startsWith("artist:") -> tracks.filter { it.artist == id.removePrefix("artist:") }
                id.startsWith("mood:") -> tracks.filter { it.moodTag == id.removePrefix("mood:") }
                else -> viewModel.playlists.value.firstOrNull { it.id.toString() == id }?.tracks.orEmpty()
            }
            com.tanmaydatta.onecraft.data.CollectionResult(matching.map { it.toOpenTuneSong() })
        }

        // 5. Search & Stream resolution (local tracks + safe NewPipeExtractor resolver)
        MusicRepository.searchProvider = { query, filter ->
            withContext(Dispatchers.IO) { searchTracks(query, filter, viewModel.allTracks.value) }
        }
        MusicRepository.suggestionsProvider = { query ->
            val q = query.trim().lowercase(Locale.US)
            if (q.isEmpty()) emptyList()
            else viewModel.allTracks.value
                .flatMap { listOf(it.title, it.artist, it.album) }
                .filter { it.isNotBlank() && it.lowercase(Locale.US).contains(q) }
                .distinct()
                .take(8)
        }
        StreamResolver.resolver = { videoId ->
            withContext(Dispatchers.IO) {
                try {
                    val local = viewModel.allTracks.value.firstOrNull { it.id == videoId }
                    if (local != null) return@withContext local.uriString
                    if (com.tanmaydatta.onecraft.data.isYouTubeId(videoId)) {
                        val url = "https://www.youtube.com/watch?v=$videoId"
                        val extracted = newPipeEngine.extractStream(
                            url = url,
                            audioOnly = true,
                            maxVideoHeightPx = 720,
                            preferredCodec = com.tanmaydatta.onecraft.data.local.VideoCodecPreference.AUTO,
                            preferredContainer = com.tanmaydatta.onecraft.data.model.VideoContainerOption.WEBM,
                            preferredAudioFormat = com.tanmaydatta.onecraft.data.local.AudioFormatPref.OPUS,
                            includeSubtitles = false,
                        ).getOrNull()
                        extracted?.audioUrl ?: extracted?.muxedFallbackUrl
                    } else null
                } catch (_: Throwable) {
                    null
                }
            }
        }

        // 6. Lyrics everySource backed by OneCraft's LyricsRepository (embedded first, then LRCLIB/etc.)
        val lyricsRepo = OneCraftLyricsRepo(viewModel.getApplication())
        OpenTuneLyricsRepo.everySourceProvider = { videoId, title, artist, durationMs ->
            flow<Pair<LyricsSource, Result<Lyrics?>>> {
                val track = viewModel.allTracks.value.firstOrNull { it.id == videoId }
                    ?: MediaTrack(
                        id = videoId,
                        title = title,
                        artist = artist,
                        album = "",
                        durationMs = durationMs,
                        uriString = "",
                    )
                val providers = listOf(
                    LyricsProvider.EMBEDDED to LyricsSource.LRCLIB,
                    LyricsProvider.LRCLIB to LyricsSource.LRCLIB,
                )
                for ((provider, source) in providers) {
                    val res: Result<Lyrics?> = runCatching {
                        val fetched = lyricsRepo.fetchFromProvider(
                            track = track,
                            provider = provider,
                        )
                        fetched?.let { convertLyrics(it.isSynced, it.lines, it.plainText, it.provider.label) }
                    }
                    emit(source to res)
                    if (res.getOrNull() != null) break
                }
            }.flowOn(Dispatchers.IO)
        }
    }

    fun songActions(viewModel: OneCraftViewModel, tracks: List<MediaTrack>): SongActions = SongActions(
        currentVideoId = viewModel.playbackState.value.currentTrack?.id,
        isPlaying = viewModel.playbackState.value.isPlaying,
        isSounding = viewModel.playbackState.value.isPlaying && !viewModel.playbackState.value.isBuffering,
        togglePlayPause = { viewModel.playbackController.togglePlayPause() },
        playSong = { song, _ ->
            val match = song.resolveTrack(tracks)
            if (match != null) viewModel.playTrack(match, tracks)
        },
        playAll = { songs, index, _, _ ->
            val queue = songs.mapNotNull { it.resolveTrack(tracks) }
            val start = queue.getOrNull(index) ?: queue.firstOrNull()
            if (start != null) viewModel.playTrack(start, queue)
        },
        smartShuffle = { songs, _ ->
            val queue = songs.mapNotNull { it.resolveTrack(tracks) }.shuffled()
            queue.firstOrNull()?.let { viewModel.playTrack(it, queue) }
        },
        playNext = { song ->
            song.resolveTrack(tracks)?.let { viewModel.playbackController.playNextInQueue(it) }
        },
        addToQueue = { song ->
            song.resolveTrack(tracks)?.let { viewModel.playbackController.playNextInQueue(it) }
        },
    )

    private fun buildHomeShelves(tracks: List<MediaTrack>): List<HomeShelf> {
        if (tracks.isEmpty()) return emptyList()
        val audio = tracks.filter { it.mediaType == MediaType.AUDIO }.ifEmpty { tracks }
        val videos = tracks.filter { it.mediaType == MediaType.VIDEO }
        val shelves = mutableListOf<HomeShelf>()

        val quick = audio.sortedByDescending { maxOf(it.lastPlayedAt, it.dateAdded) }.take(12)
        if (quick.isNotEmpty()) {
            shelves += HomeShelf(
                title = "Quick picks",
                subtitle = "From your library",
                items = quick.map { it.toShelfItem() },
                personal = true,
            )
        }

        val moodItems = audio.map { it.moodTag }
            .filter { it.isNotBlank() }
            .distinct()
            .ifEmpty { listOf("Focus", "Chill", "Workout", "Late night", "Feel good") }
            .take(8)
            .map { mood ->
                val sample = audio.firstOrNull { it.moodTag.equals(mood, ignoreCase = true) }
                ShelfItem(
                    id = "mood:$mood",
                    title = mood,
                    subtitle = "Sound mood",
                    thumbnailUrl = sample?.artworkUriString,
                    browseId = "mood:$mood",
                    type = BrowseType.PLAYLIST,
                    opens = true,
                )
            }
        if (moodItems.isNotEmpty()) {
            shelves += HomeShelf(
                title = "Sound moods",
                items = moodItems,
            )
        }

        if (videos.isNotEmpty()) {
            shelves += HomeShelf(
                title = "Offline videos",
                items = videos.take(12).map { it.toShelfItem() },
                videos = true,
            )
        }

        val recentlyPlayed = audio.filter { it.lastPlayedAt > 0L }
            .sortedByDescending { it.lastPlayedAt }
            .take(12)
            .ifEmpty { audio.sortedByDescending { it.dateAdded }.take(12) }
        if (recentlyPlayed.isNotEmpty()) {
            shelves += HomeShelf(
                title = "Recently played",
                items = recentlyPlayed.map { it.toShelfItem() },
            )
        }

        return shelves
    }

    private fun buildExploreCanvas(tracks: List<MediaTrack>): ExploreFeed.Canvas {
        val moods = tracks.map { it.moodTag }.filter { it.isNotBlank() }.distinct().ifEmpty {
            listOf("Feel good", "Focus", "Workout", "Chill", "Party", "Late night")
        }.map { mood ->
            MoodGenre(title = mood, browseId = "mood:$mood")
        }
        val artists = tracks.map { it.artist to it.artworkUriString }
            .filter { it.first.isNotBlank() }
            .distinctBy { it.first }
            .take(12)
            .map { (name, art) -> ExploreFeed.Artist(browseId = "artist:$name", name = name, thumbnailUrl = art) }

        val tiles = mutableListOf<ExploreFeed.Tile>()
        moods.forEach { mood ->
            tiles += ExploreFeed.Tile.Mood(key = "mood:${mood.title}", mood = mood)
        }
        tracks.take(20).forEach { track ->
            tiles += ExploreFeed.Tile.Item(
                key = "track:${track.id}",
                item = track.toShelfItem(),
                kind = if (track.mediaType == MediaType.VIDEO) ExploreFeed.Kind.VIDEOS else ExploreFeed.Kind.TRENDING,
                from = track.artist,
            )
        }
        return ExploreFeed.Canvas(
            tiles = tiles,
            artists = artists,
            shelves = buildHomeShelves(tracks),
            moods = moods,
        )
    }

    private suspend fun searchTracks(query: String, filter: SearchFilter, tracks: List<MediaTrack>): List<SearchResult> {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return emptyList()
        val matched = tracks.filter {
            it.title.lowercase(Locale.US).contains(q) ||
                it.artist.lowercase(Locale.US).contains(q) ||
                it.album.lowercase(Locale.US).contains(q)
        }
        val out = mutableListOf<SearchResult>()
        when (filter) {
            SearchFilter.ALBUMS -> matched.map { it.album }.filter { it.isNotBlank() }.distinct().forEach { album ->
                val sample = matched.first { it.album == album }
                out += SearchResult.Browse(
                    BrowseItem(
                        id = "album:$album",
                        title = album,
                        subtitle = sample.artist,
                        thumbnailUrl = sample.artworkUriString,
                        browseId = "album:$album",
                        type = BrowseType.ALBUM,
                    )
                )
            }
            SearchFilter.ARTISTS -> matched.map { it.artist }.filter { it.isNotBlank() }.distinct().forEach { artist ->
                val sample = matched.first { it.artist == artist }
                out += SearchResult.Browse(
                    BrowseItem(
                        id = "artist:$artist",
                        title = artist,
                        subtitle = "Artist",
                        thumbnailUrl = sample.artworkUriString,
                        browseId = "artist:$artist",
                        type = BrowseType.ARTIST,
                    )
                )
            }
            SearchFilter.VIDEOS -> matched.filter { it.mediaType == MediaType.VIDEO }.forEach {
                out += SearchResult.Track(it.toOpenTuneSong())
            }
            else -> {
                matched.forEachIndexed { idx, track ->
                    val song = track.toOpenTuneSong()
                    out += if (idx == 0) SearchResult.TopTrack(song) else SearchResult.Track(song)
                }
                val s = attachedViewModel?.settings?.value
                val online = runCatching {
                    com.tanmaydatta.onecraft.data.sources.MusicSourceApis.searchAll(
                        query = query.trim(),
                        config = com.tanmaydatta.onecraft.data.sources.MusicApiConfig(
                            appleMusicToken = s?.appleMusicApiToken.orEmpty(),
                            spotifyClientId = s?.spotifyClientId.orEmpty(),
                            spotifyAccessToken = s?.spotifyAccessToken.orEmpty(),
                            youtubeMusicEnabled = s?.youtubeMusicEnabled ?: true,
                        ),
                        limitPerSource = 5,
                    )
                }.getOrDefault(emptyList())
                val localKeys = tracks.map { "${it.title.lowercase(Locale.US)}|${it.artist.lowercase(Locale.US)}" }.toSet()
                val vlogOrNoiseRegex = Regex("""\b(vlog|reaction|podcast|interview|episode|full\s+movie|trailer|live\s+stream|livestream|q&a|unboxing|gameplay|walkthrough)\b""", RegexOption.IGNORE_CASE)
                val filterSongsOnly = filter == SearchFilter.SONGS || filter == SearchFilter.ALL
                val filteredOnline = online
                    .filter { item ->
                        if (!filterSongsOnly) true
                        else {
                            val tooLong = item.durationMs > 12L * 60L * 1000L
                            val noisy = vlogOrNoiseRegex.containsMatchIn(item.title)
                            !tooLong && !(item.isVideo && noisy)
                        }
                    }
                    .sortedBy { if (it.isVideo) 1 else 0 }
                filteredOnline.forEach { item ->
                    val key = "${item.title.lowercase(Locale.US)}|${item.artist.lowercase(Locale.US)}"
                    if (key !in localKeys) {
                        val artistWithSource = if (item.isVideo && item.source == com.tanmaydatta.onecraft.data.sources.MusicSourceKind.YOUTUBE_MUSIC) {
                            "${item.artist} · YouTube"
                        } else {
                            "${item.artist} · ${item.source.label}"
                        }
                        val onlineSong = Song(
                            videoId = item.id.removePrefix("yt:").removePrefix("am:").removePrefix("sp:"),
                            title = item.title,
                            artist = artistWithSource,
                            thumbnailUrl = item.artworkUrl,
                            durationText = formatDuration(item.durationMs),
                            albumName = item.album.ifBlank { null },
                            isVideo = item.isVideo,
                            playbackSourceId = item.sourceUrl,
                        )
                        out += SearchResult.Track(onlineSong)
                    }
                }
            }
        }
        return out
    }

    private fun MediaTrack.toShelfItem(): ShelfItem = ShelfItem(
        id = id,
        title = if (mediaType == MediaType.VIDEO) {
            com.tanmaydatta.onecraft.ui.player.formatVideoDisplayTitle(title)
        } else title,
        subtitle = if (mediaType == MediaType.VIDEO) {
            com.tanmaydatta.onecraft.ui.player.formatVideoShelfSubtitle(
                durationMs = durationMs,
                resolutionLabel = com.tanmaydatta.onecraft.ui.player.extractResolutionHintFromTitle(title),
                sizeBytes = sizeBytes,
            )
        } else {
            com.tanmaydatta.onecraft.ui.component.cleanArtistLabel(this)
        },
        thumbnailUrl = artworkUriString?.takeIf { it.isNotBlank() } ?: if (mediaType == MediaType.VIDEO) uriString else null,
        videoId = id,
        browseId = null,
        type = BrowseType.OTHER,
        song = toOpenTuneSong(),
        video = mediaType == MediaType.VIDEO,
        opens = false,
    )

    private fun convertLyrics(
        isSynced: Boolean,
        lines: List<com.tanmaydatta.onecraft.data.model.LyricLine>,
        plainText: String,
        source: String,
    ): Lyrics? = when {
        isSynced && lines.isNotEmpty() -> Lyrics.Synced(
            lines = lines.mapIndexed { idx, l ->
                val end = lines.getOrNull(idx + 1)?.timeMs ?: (l.timeMs + 3500L)
                OpenTuneLyricLine(text = l.text, startMs = l.timeMs, endMs = end.coerceAtLeast(l.timeMs + 400L))
            },
            source = source,
        )
        plainText.isNotBlank() -> Lyrics.Plain(text = plainText, source = source)
        else -> null
    }

    private fun formatDuration(ms: Long): String? {
        if (ms <= 0L) return null
        val total = ms / 1000L
        val m = total / 60L
        val s = total % 60L
        return String.format(Locale.US, "%d:%02d", m, s)
    }

    @Composable
    fun Bind(viewModel: OneCraftViewModel) {
        val context = LocalContext.current
        remember(viewModel) { attach(viewModel); true }

        // Refresh zero-config Discover charts in the background if cache is older than 30 min
        LaunchedEffect(viewModel) {
            val s = viewModel.settings.value
            com.tanmaydatta.onecraft.data.sources.DiscoverFeedRepository.refreshIfStale(
                com.tanmaydatta.onecraft.data.sources.MusicApiConfig(
                    appleMusicToken = s.appleMusicApiToken,
                    spotifyClientId = s.spotifyClientId,
                    spotifyAccessToken = s.spotifyAccessToken,
                    youtubeMusicEnabled = s.youtubeMusicEnabled,
                )
            )
        }

        // Keep PlayerViewModel + NerdStats synced with Media3 PlaybackController
        LaunchedEffect(viewModel) {
            viewModel.playbackState.collectLatest { pb ->
                val current = pb.currentTrack
                val fmt = current?.let { estimateAudioFormat(it) }
                if (fmt != null) {
                    MeasuredBitrate.report(fmt.bitrateKbps)
                    val decoder = withContext(Dispatchers.IO) {
                        resolveActiveDecoderName(current.mimeType, fmt.codec ?: "AUDIO")
                    }
                    NerdStats.reportPipeline(
                        NerdStats.Pipeline(
                            decoderName = decoder,
                            decoderOutput = "${fmt.codec} · ${fmt.bitrateKbps} kbps",
                            outputSampleRateHz = fmt.sampleRateHz,
                            outputEncoding = "16-bit PCM",
                            offload = false,
                        )
                    )
                    NerdStats.reportSource(
                        NerdStats.Source(
                            mediaId = current.id,
                            provider = current.source.name,
                            kbps = fmt.bitrateKbps,
                            bits = fmt.bitDepth,
                            sampleRate = fmt.sampleRateHz,
                            url = current.uriString,
                        )
                    )
                }
                playerViewModel.pushPlayback(
                    song = current?.toOpenTuneSong(),
                    queue = pb.queue.map { it.toOpenTuneSong() },
                    currentIndex = pb.currentIndex,
                    isPlaying = pb.isPlaying,
                    isBuffering = pb.isBuffering,
                    positionMs = pb.positionMs,
                    durationMs = pb.durationMs,
                    shuffleEnabled = pb.shuffleEnabled,
                    repeatMode = pb.repeatMode,
                    audioFormat = fmt,
                    videoAvailable = current?.mediaType == MediaType.VIDEO,
                    source = current?.album?.takeIf { it.isNotBlank() } ?: "Library",
                )
            }
        }

        // Keep LibraryStore synced with Room tracks & playlists
        LaunchedEffect(viewModel) {
            var lastTrackSignature: List<String>? = null
            kotlinx.coroutines.flow.combine(viewModel.allTracks, viewModel.playlists) { tracks, playlists ->
                tracks to playlists
            }.collectLatest { (tracks, playlists) ->
                val liked = tracks.filter { it.isLiked }.map { it.toOpenTuneSong() }
                val mappedPlaylists = playlists.map { pl ->
                    LocalPlaylist(
                        id = pl.id.toString(),
                        name = pl.name,
                        songs = pl.tracks.map { it.toOpenTuneSong() },
                        coverUrl = pl.tracks.firstOrNull()?.artworkUriString,
                        createdAt = pl.createdAt,
                    )
                }
                LibraryStore.syncFromOneCraft(liked, mappedPlaylists)
                val sig = tracks.map { "${it.id}:${it.lastPlayedAt}:${it.title}:${it.isLiked}" }
                if (sig != lastTrackSignature) {
                    lastTrackSignature = sig
                    ScreenCache.invalidatePrefix("home:")
                    ScreenCache.invalidatePrefix("explore:")
                    _tracksRevision.value += 1
                }
            }
        }

        // Keep PlayerViewModel lyrics synced with OneCraft's LyricsRepository (embedded first)
        LaunchedEffect(viewModel) {
            viewModel.lyricsState.collectLatest { ls ->
                val active = ls.activeResult
                val mapped = when {
                    ls.isLoading -> LyricsState.Loading
                    active != null && active.hasLyrics -> {
                        val conv = convertLyrics(active.isSynced, active.lines, active.plainText, active.provider.label)
                        if (conv != null) LyricsState.Found(conv) else LyricsState.NotFound
                    }
                    ls.trackId != null -> {
                        val song = playerViewModel.currentSong.value
                        val embedded = song?.let { OpenTuneLyricsRepo.loadEmbeddedFirst(context, it, playerViewModel.durationMs.value) }
                        if (embedded != null) LyricsState.Found(embedded) else LyricsState.NotFound
                    }
                    else -> LyricsState.Idle
                }
                playerViewModel.pushLyrics(mapped)
            }
        }
    }
}
