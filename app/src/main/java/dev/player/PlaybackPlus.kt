package dev.player

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import org.json.JSONArray
import org.json.JSONObject

fun Ui.savedQueues() {
    menu("Saved queues") {
        Action("Save current queue",{
            val player=p
            if(player==null || player.mediaItemCount==0){say("Play some music first");return@Action}
            val ids=(0 until player.mediaItemCount).map{player.getMediaItemAt(it).mediaId}
            val index=player.currentMediaItemIndex
            val position=player.currentPosition
            ask("Queue name"){lib.mapSet("savedQueues",it,JSONObject().put("ids",JSONArray(ids)).put("index",index).put("position",position))}
        })
        c.obj("savedQueues").keys().forEach { name ->
            Action(name,{
                val saved=c.obj("savedQueues").obj(name)
                val original=saved.arr("ids").strings()
                val entries=original.mapIndexedNotNull { i,id->find(id)?.takeIf{it.available && it.uri.isNotBlank()}?.let{i to it} }
                val player=p
                if(entries.isEmpty() || player==null){say("This queue has no playable songs");return@Action}
                val start=entries.indexOfFirst{it.first==saved.optInt("index")}.coerceAtLeast(0)
                val position=if(entries[start].first==saved.optInt("index"))saved.optLong("position") else 0
                player.pause()
                player.setMediaItems(entries.map{it.second.item()},start,position)
                player.prepare()
                dialog=null
                say("Queue restored")
            },"${c.obj("savedQueues").obj(name).arr("ids").length()} tracks")
            Action("Delete $name",{lib.mapSet("savedQueues",name,null)})
        }
    }
}

fun Ui.bookmarks(song:Song) {
    menu("Song bookmarks"){
        Action("Bookmark current position",{
            val at=p?.currentPosition ?: 0
            ask("Bookmark name",stamp(at)){ name ->
                val entries=c.obj("bookmarks").arr(song.id)
                entries.put(JSONObject().put("name",name).put("position",at))
                lib.mapSet("bookmarks",song.id,entries);say("Bookmark saved")
            }
        })
        c.obj("bookmarks").arr(song.id).objects().forEachIndexed { index,mark ->
            Action(mark.str("name"),{p?.seekTo(mark.optLong("position"));dialog=null},stamp(mark.optLong("position")))
            Action("Remove "+mark.str("name"),{val a=c.obj("bookmarks").arr(song.id);a.remove(index);lib.mapSet("bookmarks",song.id,a)})
        }
    }
}

fun Ui.jump(seconds:Int) {
    p?.let { player ->
        val target=player.currentPosition+seconds*1000L
        player.seekTo(target.coerceIn(0,player.duration.takeIf{it>0} ?: Long.MAX_VALUE))
    }
}

fun Ui.pinLauncher(kind:String,id:String,title:String) {
    val manager=activity.getSystemService(ShortcutManager::class.java)
    val intent=Intent(Intent.ACTION_VIEW,android.net.Uri.Builder().scheme("player").authority(kind).appendPath(id).build(),activity,MainActivity::class.java)
    val shortcut=ShortcutInfo.Builder(activity,"$kind:$id").setShortLabel(title.take(32)).setIntent(intent)
        .setIcon(Icon.createWithResource(activity,R.drawable.ic_player)).build()
    if(!manager.isRequestPinShortcutSupported || !manager.requestPinShortcut(shortcut,null))say("This launcher cannot pin shortcuts")
}

class OutputProfiles(context:Context,private val lib:Library,private val changed:()->Unit) {
    private val audio=context.getSystemService(AudioManager::class.java)
    private val handler=Handler(Looper.getMainLooper())
    var current:String=""
        private set
    private val callback=object:AudioDeviceCallback(){
        override fun onAudioDevicesAdded(addedDevices:Array<out AudioDeviceInfo>) { refresh() }
        override fun onAudioDevicesRemoved(removedDevices:Array<out AudioDeviceInfo>) { refresh() }
    }
    fun start(){audio.registerAudioDeviceCallback(callback,handler)}
    fun close(){audio.unregisterAudioDeviceCallback(callback)}
    fun refresh(){
        val outputs=audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val external=outputs.filter{it.type in listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,AudioDeviceInfo.TYPE_BLE_HEADSET,AudioDeviceInfo.TYPE_BLE_SPEAKER,AudioDeviceInfo.TYPE_HEARING_AID)}
        val device=external.singleOrNull()
        val route=if(device!=null)"${device.productName} (${device.type})" else ""
        if(route==current)return
        current=route
        changed()
    }
    fun effective(key:String):Any? = lib.config.value.obj("outputProfiles").obj(current).opt(key) ?: lib.config.value.opt(key)
}

fun Ui.outputSettings(){
    menu("Bluetooth profiles") {
        val route=service?.outputProfiles?.current.orEmpty()
        if(route.isEmpty())Hint("Connect exactly one Bluetooth audio output to save a profile.")
        else {
            Hint(route)
            val saved=c.obj("outputProfiles").has(route)
            Action(if(saved)"Replace with current settings" else "Save current EQ, leveling and crossfade",{
                val profile=JSONObject()
                listOf("eqEnabled","eqPreset","bands","leveling","crossfade").forEach { if(c.has(it))profile.put(it,c.get(it)) }
                lib.mapSet("outputProfiles",route,profile)
                service?.equalize()
                say("Bluetooth profile saved")
            })
            if(saved)Action("Remove profile",{lib.mapSet("outputProfiles",route,null);service?.equalize()})
        }
    }
}
