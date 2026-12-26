package com.tanmaydatta.onecraft.pdfcraft

import android.content.Context
import android.content.Intent
import com.tanmaydatta.onecraft.docs.ReadAloudService as OneCraftReadAloudService

/** Thin bridge forwarding pdfcraft-android Read Aloud notifications to OneCraft's ReadAloudService. */
object ReadAloudBridge {
    interface Controls {
        fun play()
        fun pause()
        fun skip(forward: Boolean)
        fun stop()
    }

    var controls: Controls? = null

    fun show(context: Context, title: String, playing: Boolean) {
        runCatching {
            val intent = Intent(context, OneCraftReadAloudService::class.java).apply {
                putExtra("title", title)
                putExtra("playing", playing)
            }
            if (playing) context.startService(intent)
        }
    }

    fun hide(context: Context) {
        runCatching {
            context.stopService(Intent(context, OneCraftReadAloudService::class.java))
        }
    }
}
