package com.ikko.aura.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.ikko.aura.MainActivity
import com.ikko.aura.R
import com.ikko.aura.i18n.tr
import com.ikko.aura.player.PlaybackService

/**
 * Compact home-screen playback widget for Wisp.
 * Zero background polling: pushed directly by [PlaybackService] only when at least one widget is placed.
 */
class WispWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        hasWidgetsCached = true
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        hasWidgetsCached = false
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        hasWidgetsCached = appWidgetIds.isNotEmpty()
        updateAll(context, title = null, artist = null, isPlaying = false, artwork = null, ids = appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action == ACTION_WIDGET_PLAY_PAUSE || action == ACTION_WIDGET_NEXT || action == ACTION_WIDGET_PREV) {
            val svcIntent = Intent(context, PlaybackService::class.java).apply { this.action = action }
            runCatching { context.startService(svcIntent) }
        }
    }

    companion object {
        const val ACTION_WIDGET_PLAY_PAUSE = "com.ikko.aura.widget.PLAY_PAUSE"
        const val ACTION_WIDGET_NEXT = "com.ikko.aura.widget.NEXT"
        const val ACTION_WIDGET_PREV = "com.ikko.aura.widget.PREV"

        @Volatile private var hasWidgetsCached: Boolean? = null

        /** Fast non-blocking hint for the Main thread; `false` skips Binder IPC completely when no widget is placed. */
        fun mightHaveWidgets(): Boolean = hasWidgetsCached != false

        fun hasWidgets(context: Context): Boolean {
            hasWidgetsCached?.let { return it }
            val mgr = AppWidgetManager.getInstance(context)
            val active = mgr.getAppWidgetIds(ComponentName(context, WispWidgetProvider::class.java)).isNotEmpty()
            hasWidgetsCached = active
            return active
        }

        fun updateAll(
            context: Context,
            title: String?,
            artist: String?,
            isPlaying: Boolean,
            artwork: Bitmap?,
            ids: IntArray? = null,
        ) {
            val mgr = AppWidgetManager.getInstance(context)
            val targets = ids ?: mgr.getAppWidgetIds(ComponentName(context, WispWidgetProvider::class.java))
            if (targets.isEmpty()) return

            val openApp = PendingIntent.getActivity(
                context,
                100,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            fun controlIntent(action: String, reqCode: Int): PendingIntent {
                val i = Intent(context, WispWidgetProvider::class.java).apply { this.action = action }
                return PendingIntent.getBroadcast(
                    context,
                    reqCode,
                    i,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }

            val views = RemoteViews(context.packageName, R.layout.widget_wisp).apply {
                setOnClickPendingIntent(R.id.widget_root, openApp)
                setOnClickPendingIntent(R.id.widget_prev, controlIntent(ACTION_WIDGET_PREV, 101))
                setOnClickPendingIntent(R.id.widget_play_pause, controlIntent(ACTION_WIDGET_PLAY_PAUSE, 102))
                setOnClickPendingIntent(R.id.widget_next, controlIntent(ACTION_WIDGET_NEXT, 103))
                setTextViewText(R.id.widget_title, title?.takeIf { it.isNotBlank() } ?: "Wisp")
                setTextViewText(R.id.widget_artist, artist?.takeIf { it.isNotBlank() } ?: tr("Aucune lecture", "Not Playing"))
                setContentDescription(R.id.widget_prev, tr("Précédent", "Previous"))
                setContentDescription(R.id.widget_play_pause, tr("Lecture / Pause", "Play / Pause"))
                setContentDescription(R.id.widget_next, tr("Suivant", "Next"))
                setImageViewResource(
                    R.id.widget_play_pause,
                    if (isPlaying) R.drawable.ic_cu_pause_fill else R.drawable.ic_cu_play_fill,
                )
                if (artwork != null) {
                    setImageViewBitmap(R.id.widget_cover, artwork)
                } else {
                    setImageViewResource(R.id.widget_cover, R.drawable.ic_cu_music_note)
                }
            }
            targets.forEach { mgr.updateAppWidget(it, views) }
        }
    }
}
