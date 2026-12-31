/*
 * OneCraft — Offline Reusable Saved Signatures Store for PDF Studio
 * Copyright (C) 2025-2026 Tanmay Datta
 * Persists named drawn/typed signature presets locally as JSON inside filesDir.
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.tanmaydatta.onecraft.docs

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Legacy record type used by StirlingSavedSignaturesSheet and PdfCraftScreen.
 */
data class SavedSignatureRecord(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val strokes: List<List<Pair<Float, Float>>>,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Extended reusable preset supporting both drawn strokes and typed signatures.
 */
data class SavedSignatureEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val mode: SignatureAppearanceMode,
    val typedText: String = "",
    val strokes: List<List<Pair<Float, Float>>> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

object SavedSignatureStore {
    private const val FILE_NAME = "saved_signatures.json"

    private fun storeFile(context: Context): File = File(context.filesDir, FILE_NAME)

    fun load(context: Context): List<SavedSignatureEntry> {
        val file = storeFile(context)
        if (!file.exists()) return emptyList()
        return runCatching { fromJson(file.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
    }

    fun save(context: Context, entry: SavedSignatureEntry): List<SavedSignatureEntry> {
        val updated = listOf(entry) + load(context).filterNot { it.id == entry.id }
        val file = storeFile(context)
        runCatching { file.writeText(toJson(updated), Charsets.UTF_8) }
        return updated
    }

    fun delete(context: Context, id: String): List<SavedSignatureEntry> {
        val updated = load(context).filterNot { it.id == id }
        val file = storeFile(context)
        runCatching { file.writeText(toJson(updated), Charsets.UTF_8) }
        return updated
    }

    // Compatibility API for PdfCraftScreen & StirlingSavedSignaturesSheet
    fun loadAll(context: Context): List<SavedSignatureRecord> =
        load(context)
            .filter { it.strokes.isNotEmpty() }
            .map { SavedSignatureRecord(id = it.id, name = it.label, strokes = it.strokes, createdAtMs = it.createdAtMs) }

    fun saveSignature(
        context: Context,
        name: String,
        strokes: List<List<Pair<Float, Float>>>
    ): List<SavedSignatureRecord> {
        val cleanName = name.trim().ifBlank { "Signature" }
        save(
            context,
            SavedSignatureEntry(
                label = cleanName,
                mode = SignatureAppearanceMode.DRAWN,
                strokes = strokes
            )
        )
        return loadAll(context)
    }

    fun deleteSignature(context: Context, id: String): List<SavedSignatureRecord> {
        delete(context, id)
        return loadAll(context)
    }

    fun toJson(entries: List<SavedSignatureEntry>): String {
        val arr = JSONArray()
        entries.forEach { entry ->
            val obj = JSONObject()
            obj.put("id", entry.id)
            obj.put("label", entry.label)
            obj.put("name", entry.label)
            obj.put("mode", entry.mode.name)
            obj.put("typedText", entry.typedText)
            obj.put("createdAtMs", entry.createdAtMs)
            val strokesArr = JSONArray()
            entry.strokes.forEach { stroke ->
                val ptsArr = JSONArray()
                stroke.forEach { (x, y) ->
                    val pt = JSONArray()
                    pt.put(x.toDouble())
                    pt.put(y.toDouble())
                    ptsArr.put(pt)
                }
                strokesArr.put(ptsArr)
            }
            obj.put("strokes", strokesArr)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun fromJson(raw: String): List<SavedSignatureEntry> {
        if (raw.isBlank()) return emptyList()
        val arr = JSONArray(raw)
        val out = ArrayList<SavedSignatureEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val mode = runCatching {
                SignatureAppearanceMode.valueOf(obj.optString("mode", SignatureAppearanceMode.DRAWN.name))
            }.getOrDefault(SignatureAppearanceMode.DRAWN)
            val strokesArr = obj.optJSONArray("strokes") ?: JSONArray()
            val strokes = ArrayList<List<Pair<Float, Float>>>(strokesArr.length())
            for (s in 0 until strokesArr.length()) {
                val ptsArr = strokesArr.optJSONArray(s) ?: continue
                val pts = ArrayList<Pair<Float, Float>>(ptsArr.length())
                for (p in 0 until ptsArr.length()) {
                    val pt = ptsArr.optJSONArray(p) ?: continue
                    if (pt.length() >= 2) {
                        pts.add(pt.optDouble(0, 0.0).toFloat() to pt.optDouble(1, 0.0).toFloat())
                    }
                }
                if (pts.isNotEmpty()) strokes.add(pts)
            }
            val label = obj.optString("label").ifBlank { obj.optString("name") }.trim().ifBlank { "Signature ${i + 1}" }
            val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
            out.add(
                SavedSignatureEntry(
                    id = id,
                    label = label,
                    mode = mode,
                    typedText = obj.optString("typedText", ""),
                    strokes = strokes,
                    createdAtMs = obj.optLong("createdAtMs", 0L)
                )
            )
        }
        return out
    }
}
