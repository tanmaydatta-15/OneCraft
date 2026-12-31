/*
 * OneCraft — Unified Offline Creative, Document & Media Suite
 * Copyright (C) 2025-2026 Tanmay Datta
 * Home Screen Widgets: Now Playing & Quick Craft Studio launcher.
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.tanmaydatta.onecraft.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.tanmaydatta.onecraft.MainActivity
import com.tanmaydatta.onecraft.R
import com.tanmaydatta.onecraft.playback.OneCraftMediaSessionService

object OneCraftWidgetActions {
    const val EXTRA_DEEP_LINK_TOOL = "com.tanmaydatta.onecraft.extra.DEEP_LINK_TOOL"
    const val TOOL_NOW_PLAYING = "now_playing"
    const val TOOL_RADIO = "radio"
    const val TOOL_SEARCH = "search"
    const val TOOL_DRIVING_MODE = "driving_mode"
    const val TOOL_DOWNLOAD = "download"
    const val TOOL_SCAN = "scan_doc"
    const val TOOL_PDF = "pdf"
    const val TOOL_NOTE = "note"

    const val ACTION_WIDGET_PREV = "com.tanmaydatta.onecraft.widget.ACTION_PREV"
    const val ACTION_WIDGET_PLAY_PAUSE = "com.tanmaydatta.onecraft.widget.ACTION_PLAY_PAUSE"
    const val ACTION_WIDGET_NEXT = "com.tanmaydatta.onecraft.widget.ACTION_NEXT"
}

class OneCraftNowPlayingWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            OneCraftWidgetActions.ACTION_WIDGET_PREV,
            OneCraftWidgetActions.ACTION_WIDGET_PLAY_PAUSE,
            OneCraftWidgetActions.ACTION_WIDGET_NEXT -> {
                val handled = OneCraftMediaSessionService.dispatchWidgetCommand(intent.action.orEmpty())
                if (!handled) {
                    // Launch app cleanly when no active media service exists yet
                    val launch = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(OneCraftWidgetActions.EXTRA_DEEP_LINK_TOOL, OneCraftWidgetActions.TOOL_NOW_PLAYING)
                    }
                    runCatching { context.startActivity(launch) }
                }
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val prefs = context.getSharedPreferences("onecraft_widget_state", Context.MODE_PRIVATE)
        val title = prefs.getString("title", "OneCraft").orEmpty().ifBlank { "OneCraft" }
        val subtitle = prefs.getString("subtitle", "Tap to resume playback").orEmpty()
        val isPlaying = prefs.getBoolean("is_playing", false)
        appWidgetIds.forEach { widgetId ->
            updateWidget(context, appWidgetManager, widgetId, title, subtitle, isPlaying)
        }
    }

    companion object {
        fun pushPlaybackState(
            context: Context,
            title: String,
            subtitle: String,
            isPlaying: Boolean
        ) {
            runCatching {
                context.getSharedPreferences("onecraft_widget_state", Context.MODE_PRIVATE)
                    .edit()
                    .putString("title", title)
                    .putString("subtitle", subtitle)
                    .putBoolean("is_playing", isPlaying)
                    .apply()
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, OneCraftNowPlayingWidgetProvider::class.java)
                )
                ids.forEach { id ->
                    updateWidget(context, manager, id, title, subtitle, isPlaying)
                }
            }
        }

        private fun buildBroadcastPendingIntent(
            context: Context,
            requestCode: Int,
            action: String
        ): PendingIntent {
            val intent = Intent(context, OneCraftNowPlayingWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            title: String,
            subtitle: String,
            isPlaying: Boolean
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_onecraft_now_playing)
            views.setTextViewText(R.id.widget_track_title, title)
            views.setTextViewText(R.id.widget_track_subtitle, subtitle)
            views.setTextViewText(R.id.widget_play_btn, if (isPlaying) "❚❚" else "▶")

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(OneCraftWidgetActions.EXTRA_DEEP_LINK_TOOL, OneCraftWidgetActions.TOOL_NOW_PLAYING)
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                1001,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_now_playing_root, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_logo, openAppPending)
            views.setOnClickPendingIntent(R.id.widget_text_container, openAppPending)
            views.setOnClickPendingIntent(
                R.id.widget_prev_btn,
                buildBroadcastPendingIntent(context, 1002, OneCraftWidgetActions.ACTION_WIDGET_PREV)
            )
            views.setOnClickPendingIntent(
                R.id.widget_play_btn,
                buildBroadcastPendingIntent(context, 1003, OneCraftWidgetActions.ACTION_WIDGET_PLAY_PAUSE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_next_btn,
                buildBroadcastPendingIntent(context, 1004, OneCraftWidgetActions.ACTION_WIDGET_NEXT)
            )
            manager.updateAppWidget(widgetId, views)
        }
    }
}

class OneCraftStudioWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_onecraft_studio)
            views.setOnClickPendingIntent(
                R.id.widget_btn_download,
                buildToolPendingIntent(context, 2001, OneCraftWidgetActions.TOOL_DOWNLOAD)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_photo,
                buildToolPendingIntent(context, 2002, OneCraftWidgetActions.TOOL_SCAN)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_pdf,
                buildToolPendingIntent(context, 2003, OneCraftWidgetActions.TOOL_PDF)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_voice,
                buildToolPendingIntent(context, 2004, OneCraftWidgetActions.TOOL_NOTE)
            )
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }

    private fun buildToolPendingIntent(context: Context, reqCode: Int, tool: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(OneCraftWidgetActions.EXTRA_DEEP_LINK_TOOL, tool)
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
