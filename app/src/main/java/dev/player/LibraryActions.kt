package dev.player

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

private val swipeActions=listOf("Off","Play next","Add to queue")
@Composable
fun SwipeSettings(u:Ui){
    Action("Song swipe actions",{u.menu("Song swipe actions"){
        Caps("Swipe right")
        Pills(swipeActions,u.c.optString("swipeRight","Play next")){u.lib.set("swipeRight",it)}
        Caps("Swipe left")
        Pills(swipeActions,u.c.optString("swipeLeft","Add to queue")){u.lib.set("swipeLeft",it)}
    }})
}

@Composable
fun Modifier.queueSwipe(u:Ui,song:Song):Modifier {
    val right=u.c.optString("swipeRight","Play next")
    val left=u.c.optString("swipeLeft","Add to queue")
    if(!song.available || (right=="Off" && left=="Off") || u.selected.isNotEmpty())return this
    val threshold=with(LocalDensity.current){76.dp.toPx()}
    return pointerInput(song,right,left,threshold){
        var distance=0f
        detectHorizontalDragGestures(onDragStart={distance=0f},onDragEnd={
            if(abs(distance)>=threshold && u.p!=null){
                val action=if(distance>0)right else left
                if(action!="Off")u.queue(listOf(song),action=="Play next")
            }
        }) { change, amount -> change.consume();distance+=amount }
    }
}

private fun Song.moveKey() = listOf(fold(artist),fold(title),fold(album),duration.toString(),stamp.toString())
fun moveSuggestions(songs:Collection<Song>):List<Pair<Song,Song>>{
    val groups=songs.filter{!it.online && it.duration>0 && it.stamp!=0L}.groupBy{it.moveKey()}
    return groups.values.mapNotNull { matches ->
        if(matches.size!=2)return@mapNotNull null
        val old=matches.singleOrNull{!it.available} ?: return@mapNotNull null
        val fresh=matches.singleOrNull{it.available} ?: return@mapNotNull null
        old to fresh
    }
}

fun Library.reconnect(old:Song,fresh:Song) {
    val from=old.id
    val to=fresh.id
    edit { config ->
        fun replace(a:JSONArray)=JSONArray(a.strings().map{if(it==from)to else it}.distinct())
        config.put("favorites",replace(config.arr("favorites")))
        val lists=config.obj("lists")
        lists.keys().forEach { key -> val list=lists.obj(key);list.put("ids",replace(list.arr("ids"))) }
        config.put("lists",lists)
        for(key in listOf("edits","aliasTags","votes","history","audioProfiles")) {
            val entries=config.obj(key)
            val value=entries.remove(from) ?: continue
            if(key=="history" && entries.has(to)){
                val target=entries.obj(to)
                val source=value as? JSONObject ?: JSONObject()
                target.put("count",target.optInt("count")+source.optInt("count"))
                target.put("at",maxOf(target.optLong("at"),source.optLong("at")))
            }else if(!entries.has(to))entries.put(to,value)
            config.put(key,entries)
        }
        val links=config.obj("links")
        links.keys().forEach { key -> if(links.str(key)==from)links.put(key,to) }
        config.put("links",links)
        val months=config.obj("months")
        months.keys().forEach { month ->
            val entries=months.obj(month)
            val prior=entries.remove(from) as? JSONObject ?: return@forEach
            val target=entries.obj(to)
            for(key in listOf("ms","skips","starts"))target.put(key,target.optLong(key)+prior.optLong(key))
            target.put("gap",maxOf(target.optLong("gap"),prior.optLong("gap")))
            entries.put(to,target)
        }
        config.put("months",months)
        config.put("reconnected",config.obj("reconnected").put(from,to))
    }
}

@Composable
fun ScanReport(u:Ui){
    val report by u.lib.scanSummary.collectAsState()
    Action("SD-card scan report",{u.menu("SD-card scan report"){
        val latest by u.lib.scanSummary.collectAsState()
        Hint(latest.ifBlank{"Run a scan to see library changes."})
        Action("Rescan music folders",{u.lib.scan()})
        val linked=u.c.obj("reconnected")
        val suggestions=remember(u.library,linked.toString()) { moveSuggestions(u.library).filter{!linked.has(it.first.id)} }
        if(suggestions.isEmpty())Hint("No likely moved files to reconnect.")
        suggestions.forEach { (old,fresh)->
            Action("Reconnect "+fresh.title,{u.menu("Reconnect this song?"){
                Hint(old.path+" → "+fresh.path)
                Action("Move playlist and favorite links",{u.lib.reconnect(old,fresh);u.dialog=null;u.say("Song reconnected")})
            }},fresh.path)
        }
    }},report)
}

fun Ui.playlistFolder(id:String){
    menu("Move playlist to folder"){
        Action("No folder",{lib.updateList(id){it.remove("folder")};dialog=null})
        c.arr("playlistFolders").strings().forEach { folder ->
            Action(folder,{lib.updateList(id){it.put("folder",folder)};dialog=null})
        }
        Action("Create folder",{ask("Folder name"){name->
            lib.edit{it.put("playlistFolders",JSONArray((it.arr("playlistFolders").strings()+name).distinct()))}
            lib.updateList(id){it.put("folder",name)}
        }})
    }
}
