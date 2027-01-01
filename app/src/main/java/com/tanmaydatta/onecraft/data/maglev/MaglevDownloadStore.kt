package com.tanmaydatta.onecraft.data.maglev

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Atomic JSON store for the Maglev-style download queue and history (`filesDir/downloads.json`).
 * Zero Room migrations, zero cloud dependencies.
 */
class MaglevDownloadStore(private val storageFile: File) {

    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    private val lock = Any()
    private val _items = MutableStateFlow<List<MaglevDownloadItem>>(emptyList())
    val items: StateFlow<List<MaglevDownloadItem>> = _items.asStateFlow()

    init {
        loadFromDisk()
    }

    private fun loadFromDisk() {
        synchronized(lock) {
            if (!storageFile.exists()) {
                _items.value = emptyList()
                return
            }
            try {
                val text = storageFile.readText(Charsets.UTF_8)
                val root = JSONObject(text)
                val arr = root.optJSONArray("downloads") ?: JSONArray()
                val loaded = ArrayList<MaglevDownloadItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val item = MaglevDownloadItem.fromJson(obj) ?: continue
                    // Reset any interrupted active state to PAUSED so users can resume cleanly.
                    val normalized = if (item.state.isActive) {
                        item.copy(
                            state = MaglevDownloadState.PAUSED,
                            speedBps = 0L,
                            etaSeconds = -1L,
                            statusNote = "Paused after restart",
                        )
                    } else {
                        item
                    }
                    loaded.add(normalized)
                }
                _items.value = loaded.sortedByDescending { it.createdAtMs }
            } catch (_: Exception) {
                _items.value = emptyList()
            }
        }
    }

    private fun saveLocked(list: List<MaglevDownloadItem>) {
        try {
            storageFile.parentFile?.mkdirs()
            val root = JSONObject().apply {
                put("version", 1)
                put("updatedAtMs", System.currentTimeMillis())
                val arr = JSONArray()
                list.forEach { arr.put(it.toJson()) }
                put("downloads", arr)
            }
            val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(storageFile)) {
                storageFile.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
            // Keep in-memory state intact if storage is temporarily unavailable.
        }
    }

    fun getById(id: String): MaglevDownloadItem? = _items.value.firstOrNull { it.id == id }

    fun hasUrl(url: String): Boolean {
        val norm = MaglevFoundClassifier.normalize(url) ?: return false
        return _items.value.any { MaglevFoundClassifier.normalize(it.url) == norm }
    }

    fun upsert(item: MaglevDownloadItem, persist: Boolean = true) {
        synchronized(lock) {
            val current = _items.value.toMutableList()
            val idx = current.indexOfFirst { it.id == item.id }
            if (idx >= 0) current[idx] = item else current.add(0, item)
            val sorted = current.sortedByDescending { it.createdAtMs }
            _items.value = sorted
            if (persist) saveLocked(sorted)
        }
    }

    fun update(id: String, persist: Boolean = true, transform: (MaglevDownloadItem) -> MaglevDownloadItem): MaglevDownloadItem? {
        synchronized(lock) {
            val current = _items.value.toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0) return null
            val updated = transform(current[idx])
            current[idx] = updated
            _items.value = current
            if (persist) saveLocked(current)
            return updated
        }
    }

    fun flush() {
        synchronized(lock) {
            saveLocked(_items.value)
        }
    }

    fun remove(id: String): MaglevDownloadItem? {
        synchronized(lock) {
            val current = _items.value.toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0) return null
            val removed = current.removeAt(idx)
            _items.value = current
            saveLocked(current)
            return removed
        }
    }

    companion object {
        const val FILE_NAME = "downloads.json"

        fun countForFilter(items: List<MaglevDownloadItem>, filter: MaglevDownloadFilter): Int = when (filter) {
            MaglevDownloadFilter.ALL -> items.size
            MaglevDownloadFilter.DOWNLOADING -> items.count { it.state.isActive }
            MaglevDownloadFilter.COMPLETED -> items.count { it.state == MaglevDownloadState.COMPLETED }
            MaglevDownloadFilter.PAUSED -> items.count {
                it.state == MaglevDownloadState.PAUSED || it.state == MaglevDownloadState.FAILED
            }
        }

        fun filterItems(items: List<MaglevDownloadItem>, filter: MaglevDownloadFilter): List<MaglevDownloadItem> = when (filter) {
            MaglevDownloadFilter.ALL -> items
            MaglevDownloadFilter.DOWNLOADING -> items.filter { it.state.isActive }
            MaglevDownloadFilter.COMPLETED -> items.filter { it.state == MaglevDownloadState.COMPLETED }
            MaglevDownloadFilter.PAUSED -> items.filter {
                it.state == MaglevDownloadState.PAUSED || it.state == MaglevDownloadState.FAILED
            }
        }
    }
}
