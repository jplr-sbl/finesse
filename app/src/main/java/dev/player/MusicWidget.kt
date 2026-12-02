package dev.player

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.RemoteViews
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import org.json.JSONObject

class MusicWidget : AppWidgetProvider() {
    companion object {
        fun refresh(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx)
            val ids = manager.getAppWidgetIds(ComponentName(ctx, MusicWidget::class.java))
            if (ids.isEmpty()) return
            val service = Playback.active.value
            val snapshot =
                JSONObject(
                    (ctx.applicationContext as PlayerApp).lib.prefs.getString("queue", "{}")!!
                )
            val entry = snapshot.arr("items").optJSONObject(snapshot.optInt("index"))
            val view = RemoteViews(ctx.packageName, R.layout.widget)
            view.setTextViewText(R.id.song, entry?.str("title")?.ifBlank { "Player" } ?: "Player")
            view.setTextViewText(R.id.play, if (service?.player?.isPlaying == true) "Ⅱ" else "▶")
            view.setImageViewResource(R.id.cover, R.drawable.ic_player)
            entry
                ?.str("art")
                ?.takeIf { it.startsWith("file:") }
                ?.let { path ->
                    val img =
                        BitmapFactory.decodeFile(
                            Uri.parse(path).path,
                            BitmapFactory.Options().apply { inSampleSize = 8 },
                        )
                    if (img != null) view.setImageViewBitmap(R.id.cover, img)
                }
            val open =
                PendingIntent.getActivity(
                    ctx,
                    42,
                    Intent(ctx, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            view.setOnClickPendingIntent(R.id.cover, open)
            view.setOnClickPendingIntent(R.id.song, open)
            listOf(R.id.play to "toggle", R.id.skip to "next").forEach { (id, action) ->
                view.setOnClickPendingIntent(
                    id,
                    PendingIntent.getBroadcast(
                        ctx,
                        id,
                        Intent(ctx, MusicWidget::class.java).setAction(action),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
            manager.updateAppWidget(ids, view)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action !in listOf("toggle", "next")) return
        val pending = goAsync()
        val future =
            MediaController.Builder(
                    context,
                    SessionToken(context, ComponentName(context, Playback::class.java)),
                )
                .buildAsync()
        future.addListener(
            {
                try {
                    val p = future.get()
                    if (intent.action == "next") p.seekToNextMediaItem()
                    else if (p.isPlaying) p.pause()
                    else {
                        p.prepare()
                        p.play()
                    }
                } finally {
                    MediaController.releaseFuture(future)
                    pending.finish()
                }
            },
            context.mainExecutor,
        )
    }
}
