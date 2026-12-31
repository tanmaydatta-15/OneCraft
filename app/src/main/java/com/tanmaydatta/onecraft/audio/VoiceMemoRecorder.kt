package com.tanmaydatta.onecraft.audio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VoiceMemoSavedResult(
    val file: File,
    val displayName: String,
    val mediaStoreUri: Uri?,
)

class VoiceMemoRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    fun start(): File {
        stopSilently()
        val dir = File(context.cacheDir, "voice_memos").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "OneCraft_Memo_$stamp.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioSamplingRate(44100)
        mr.setAudioEncodingBitRate(128000)
        mr.setOutputFile(file.absolutePath)
        mr.prepare()
        mr.start()
        recorder = mr
        outputFile = file
        return file
    }

    fun pause(): Boolean = runCatching {
        recorder?.pause()
        true
    }.getOrDefault(false)

    fun resume(): Boolean = runCatching {
        recorder?.resume()
        true
    }.getOrDefault(false)

    fun maxAmplitudeNormalized(): Float = runCatching {
        val raw = recorder?.maxAmplitude ?: 0
        (raw / 32767f).coerceIn(0f, 1f)
    }.getOrDefault(0f)

    fun stop(): File? {
        val file = outputFile
        runCatching { recorder?.stop() }
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
        return file?.takeIf { it.exists() && it.length() > 0L }
    }

    fun stopSilently() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
    }

    fun discard() {
        val file = outputFile
        stopSilently()
        runCatching { file?.delete() }
        outputFile = null
    }

    companion object {
        suspend fun saveToDeviceLibrary(context: Context, tempFile: File, customTitle: String): VoiceMemoSavedResult =
            withContext(Dispatchers.IO) {
                val safeTitle = customTitle.trim()
                    .replace(Regex("[^a-zA-Z0-9 _\\-]"), "")
                    .ifBlank { tempFile.nameWithoutExtension }
                val fileName = if (safeTitle.endsWith(".m4a", ignoreCase = true)) safeTitle else "$safeTitle.m4a"

                val savedUri = runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Audio.Media.TITLE, safeTitle)
                        put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                        put(MediaStore.Audio.Media.IS_MUSIC, 1)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/OneCraft Memos")
                            put(MediaStore.Audio.Media.IS_PENDING, 1)
                        }
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@runCatching null
                    resolver.openOutputStream(uri)?.use { out ->
                        tempFile.inputStream().use { input -> input.copyTo(out) }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val done = ContentValues().apply {
                            put(MediaStore.Audio.Media.IS_PENDING, 0)
                        }
                        resolver.update(uri, done, null, null)
                    }
                    uri
                }.getOrNull()

                val permanentDir = File(context.filesDir, "voice_memos").apply { mkdirs() }
                val permanentFile = File(permanentDir, fileName)
                tempFile.copyTo(permanentFile, overwrite = true)

                VoiceMemoSavedResult(
                    file = permanentFile,
                    displayName = fileName,
                    mediaStoreUri = savedUri,
                )
            }

        fun shareFile(context: Context, file: File) {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "audio/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share Voice Memo"))
        }
    }
}
