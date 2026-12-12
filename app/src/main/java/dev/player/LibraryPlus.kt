package dev.player

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

val homeShelves=listOf("Record shelf","Made for you","Library shelves","Quick shortcuts","Instant stations","Mix Builder","Continue listening","Weekly rewind","Discovery tools")
fun Ui.homeOrder():List<String> = (c.arr("homeOrder").strings()+homeShelves).filter{it in homeShelves}.distinct()

fun Ui.homeEditor() {
    menu("Edit Listen"){
        val order=homeOrder()
        val hidden=c.arr("homeHidden").strings()
        fun move(from:Int,to:Int){
            val next=order.toMutableList()
            val value=next.removeAt(from)
            next.add(to.coerceIn(0,next.size),value)
            lib.set("homeOrder",JSONArray(next))
        }
        order.forEachIndexed{ index,label ->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).pointerInput(index,order){
                    var dy=0f
                    detectDragGesturesAfterLongPress(onDragStart={dy=0f},onDragEnd={
                        val target=(index+(dy/53.dp.toPx()).toInt()).coerceIn(order.indices)
                        if(target!=index)move(index,target)
                    }){change,drag->change.consume();dy+=drag.y}
                },contentAlignment=Alignment.Center){Text("☰")}
                Box(Modifier.weight(1f)){Toggle(if(label=="Record shelf")"Featured music" else label,label !in hidden){lib.toggle("homeHidden",label)}}
                if(index>0)TextButton({move(index,index-1)}){Text("↑")}
            }
        }
        Action("Reset layout",{lib.edit{it.remove("homeOrder");it.remove("homeHidden")}})
    }
}

val LocalPanel=staticCompositionLocalOf{Panel}
val LocalProgress=staticCompositionLocalOf{accents.first()}
private val themes=listOf("Background","Cards","Buttons","Progress")
fun Ui.themeEditor(){
    menu("Custom theme"){
        val custom=c.obj("customColors")
        var selected by remember{mutableStateOf("Background")}
        var hex by remember(selected){mutableStateOf(custom.str(selected))}
        Pills(themes,selected){selected=it}
        OutlinedTextField(hex,{hex=it},label={Text("Hex color, e.g. #263344")},singleLine=true)
        Row {
            TextButton({
                val color=parseThemeColor(hex)
                if(color==null)say("Enter a 6-digit hex color") else lib.mapSet("customColors",selected,hex)
            }){Text("Apply")}
            TextButton({lib.mapSet("customColors",selected,null);hex=""}){Text("Reset")}
        }
        ThemePreview(this)
        Pills(listOf("Slim","Expanded"),c.optString("miniLayout","Slim")){lib.set("miniLayout",it)}
        if(c.str("miniLayout")=="Expanded")Pills(listOf("Favorite","Queue","Next"),c.optString("miniAction","Queue")){lib.set("miniAction",it)}
    }
}
fun parseThemeColor(raw:String):Color? {
    val hex=raw.trim().removePrefix("#")
    if(hex.length!=6)return null
    return hex.toLongOrNull(16)?.let{Color(it or 0xff000000)}
}
@Composable
private fun ThemePreview(u:Ui){
    val colors=u.c.obj("customColors")
    val bg=parseThemeColor(colors.str("Background"))?:Bg
    val panel=parseThemeColor(colors.str("Cards"))?:Panel
    val action=parseThemeColor(colors.str("Buttons"))?:LocalAccent.current
    val progress=parseThemeColor(colors.str("Progress"))?:action
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        listOf("Home","Now Playing").forEach{label->
            Surface(color=bg,modifier=Modifier.weight(1f),shape=Round){
                Column(Modifier.padding(8.dp)){
                    Text(label,color=Paper)
                    Surface(color=panel,shape=Round){Text("Album · Track",Modifier.padding(6.dp),color=Paper)}
                    Text("▶",color=action)
                    LinearProgressIndicator(progress={.6f},modifier=Modifier.fillMaxWidth(),color=progress)
                }
            }
        }
    }
}

fun Ui.albumArtwork(tracks:List<Song>){
    menu("Album artwork"){
        var proposed by remember{mutableStateOf("")}
        if(proposed.isNotEmpty())Cover(tracks.first().copy(art=proposed),Modifier.size(130.dp),260)
        Action("Preview a new cover",{getImage{proposed=it}})
        fun apply(path:String?){
            lib.edit{c->
                val entries=c.obj("edits")
                tracks.forEach{song->
                    val entry=entries.obj(song.id)
                    if(path==null)entry.remove("art") else entry.put("art",path)
                    entries.put(song.id,entry)
                }
                c.put("edits",entries)
            }
            dialog=null
        }
        if(proposed.isNotEmpty())Action("Apply to ${tracks.size} tracks",{apply(proposed)})
        Action("Restore each original cover",{apply(null)})
    }
}

@Composable
fun BulkPlaylist(u:Ui,id:String){
    val pl=u.c.obj("lists").obj(id)
    val ids=pl.arr("ids").strings()
    var query by remember{mutableStateOf("")}
    val selected=remember{mutableStateListOf<Int>()}
    fun update(ordered:List<String>,message:String){
        if(ordered==ids)return
        u.lib.updateList(id){it.put("ids",JSONArray(ordered))}
        selected.clear()
        u.say(message,"Undo"){
            u.lib.updateList(id){
                if(it.arr("ids").strings()==ordered)it.put("ids",JSONArray(ids))
            }
        }
    }
    LazyColumn {
        item {
            Heading(pl.str("name"))
            OutlinedTextField(query,{query=it},label={Text("Find a song in this playlist")},singleLine=true)
            Row{
                TextButton({update(ids.distinct(),"Duplicates removed")}){Text("Deduplicate")}
                TextButton({update(ids.filterIndexed{i,_->i !in selected},"Songs removed")},enabled=selected.isNotEmpty()){Text("Remove")}
            }
            Row{
                TextButton({update(ids.filterIndexed{i,_->i in selected}+ids.filterIndexed{i,_->i !in selected},"Moved to top")},enabled=selected.isNotEmpty()){Text("Move to top")}
                TextButton({update(ids.filterIndexed{i,_->i !in selected}+ids.filterIndexed{i,_->i in selected},"Moved to bottom")},enabled=selected.isNotEmpty()){Text("Move to bottom")}
            }
        }
        items(ids.indices.filter { i->query.isBlank() || u.find(ids[i])?.matches(query)==true }){index->
            val song=u.find(ids[index])
            Toggle(song?.title ?: "Missing song",index in selected){if(it)selected.add(index) else selected.remove(index)}
        }
    }
}

fun Ui.missingFolderTools(){
    menu("Music folder recovery"){
        val problems=library.filter{!it.online&&!it.available}.groupBy{it.root}
        if(problems.isEmpty())Hint("All indexed folders are available.")
        problems.forEach { (root,tracks)->
            val title=android.net.Uri.decode(root.substringAfterLast('/'))
            Action(title,{replaceRoot=root;pickFolder()},"${tracks.size} unavailable tracks · choose replacement folder")
        }
        Action("Play available songs",{
            val playable=library.filter{it.available&&!it.online}
            if(playable.isNotEmpty()){dialog=null;playOrdered(playable)} else say("No local songs are available")
        })
    }
}

fun Ui.chooseBackup(){
    import(arrayOf("application/zip","application/octet-stream")){uri->
        task{
            val saved=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                activity.contentResolver.openInputStream(uri)!!.use(::readBackup)
            }
            menu("Backup preview"){
                val config=saved.settings
                var lists by remember{mutableStateOf(true)}
                var favorites by remember{mutableStateOf(true)}
                var appearance by remember{mutableStateOf(true)}
                Hint("${config.obj("lists").length()} playlists · ${config.arr("favorites").length()} favorites · ${config.obj("presets").length()} presets")
                Toggle("Merge playlists",lists){lists=it}
                Toggle("Merge favorites",favorites){favorites=it}
                Toggle("Import appearance and presets",appearance){appearance=it}
                PlayerButton({
                    val selections=Triple(lists,favorites,appearance)
                    dialog=null
                    task{
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){lib.applyBackup(saved,playlists=selections.first,favorites=selections.second,appearance=selections.third)}
                        say("Selected backup items merged")
                    }
                },enabled=lists||favorites||appearance, shape = Round){Text("Merge selected")}
                Action("Replace Player data",{
                    menu("Replace Player data?"){
                        Hint("This replaces your Player preferences, playlists and favorites with the backup.")
                        Action("Restore entire backup",{
                            dialog=null
                            task{
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){lib.applyBackup(saved,replace=true)}
                                say("Backup restored")
                            }
                        })
                    }
                })
            }
        }
    }
}
