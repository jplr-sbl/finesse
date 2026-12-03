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

class CollectionWidget:AppWidgetProvider(){
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray){
        val config=(context.applicationContext as PlayerApp).lib.config.value
        ids.forEach{id->
            val latest=config.obj("widgetCollections").obj(id.toString())
            val kind=latest.optString("kind","daily")
            val key=latest.optString("key","mix")
            val title=latest.optString("title","Daily Mix")
            val intent=collectionIntent(context,kind,key)
            val pending=PendingIntent.getActivity(context,id,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val view=RemoteViews(context.packageName,R.layout.collection_widget)
            view.setTextViewText(R.id.collection_title,title)
            view.setOnClickPendingIntent(R.id.collection_title,pending)
            manager.updateAppWidget(id,view)
        }
    }
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action=="dev.player.PIN_COLLECTION"){
            val id=intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID)
            if(id!=AppWidgetManager.INVALID_APPWIDGET_ID){
                val config=JSONObject().put("kind",intent.getStringExtra("kind")).put("key",intent.getStringExtra("key")).put("title",intent.getStringExtra("title"))
                (context.applicationContext as PlayerApp).lib.mapSet("widgetCollections",id.toString(),config)
                onUpdate(context,AppWidgetManager.getInstance(context),intArrayOf(id))
            }
        }else super.onReceive(context,intent)
    }
}

private fun collectionIntent(context:Context,kind:String,key:String)=Intent(
    Intent.ACTION_VIEW,Uri.Builder().scheme("player").authority(kind).appendPath(key).build(),context,MainActivity::class.java
)

fun Ui.pinCollectionWidget(kind:String,key:String,title:String){
    val manager=AppWidgetManager.getInstance(activity)
    if(!manager.isRequestPinAppWidgetSupported){say("This launcher cannot pin widgets");return}
    val response=Intent(activity,CollectionWidget::class.java).setAction("dev.player.PIN_COLLECTION")
        .setData(collectionIntent(activity,kind,key).data).putExtra("kind",kind).putExtra("key",key).putExtra("title",title)
    val callback=PendingIntent.getBroadcast(activity,0,response,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
    manager.requestPinAppWidget(ComponentName(activity,CollectionWidget::class.java),null,callback)
}
