package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONObject

@Composable
fun RecordBanner(song:Song?, title:String, subtitle:String, tint:Color, open:()->Unit) {
    val ink=sleeveColor(song,tint)
    Box(Modifier.fillMaxWidth().height(164.dp).clip(RoundedCornerShape(12.dp)).background(ink).clickable(onClick=open)){
        Box(Modifier.align(Alignment.CenterEnd).size(164.dp)){Cover(song,Modifier.fillMaxSize(),420,0)}
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(ink,ink.copy(alpha=.94f),Color.Transparent))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(.68f).padding(18.dp)){
            Text(title,color=Color.White,fontSize=30.sp,lineHeight=31.sp,fontWeight=FontWeight.Black,letterSpacing=(-1).sp)
            Spacer(Modifier.height(7.dp))
            Text(subtitle,color=Color.White,fontSize=13.sp,lineHeight=16.sp,maxLines=3)
        }
    }
}

@Composable
fun MixDesk(u:Ui){
    val pool=remember(u.library){u.library.filter{!it.online && it.available && it.duration>0}}
    val artists=remember(pool){pool.map{it.artist}.filter{it.isNotBlank()}.distinct().sorted()}
    val selected=remember{mutableStateListOf<String>()}
    val locks=remember{mutableStateListOf<String>()}
    var query by remember{mutableStateOf("")}
    var minutes by remember{mutableIntStateOf(45)}
    var rare by remember{mutableIntStateOf(50)}
    var exclude by remember{mutableStateOf(false)}
    var tracks by remember{mutableStateOf(emptyList<Song>())}
    fun build(){
        val history=u.c.obj("history")
        val eligible=pool.filter{(selected.isEmpty() || it.artist in selected) && (!exclude || history.obj(it.id).optLong("at")<System.currentTimeMillis()-604800000L)}
        val locked=tracks.withIndex().filter{it.value.id in locks && it.value in eligible}.associate{it.index to it.value}
        val lockedIds=locked.values.map{it.id}.toSet()
        val ranked=picks(eligible.filter{it.id !in lockedIds},u.c,null,"builder",rare,System.nanoTime(),eligible.size).map{it.song}.iterator()
        val next=mutableListOf<Song>()
        var remaining=minutes*60000L-locked.values.sumOf{it.duration}
        for(i in eligible.indices){
            locked[i]?.let{next.add(it)} ?: run{
                while(ranked.hasNext()){val song=ranked.next();if(song.duration<=remaining){next.add(song);remaining-=song.duration;break}}
            }
        }
        if(locked.any{(index,song)->next.getOrNull(index)?.id!=song.id}){
            u.say("Unlock a track to fit these settings and change its position")
            return
        }
        tracks=next
        locks.retainAll(tracks.map{it.id}.toSet())
    }
    LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp)){
        item{Heading("Mix Builder")
            OutlinedTextField(query,{query=it},label={Text("Find artists")},singleLine=true,modifier=Modifier.fillMaxWidth())
            LazyRow(horizontalArrangement=Arrangement.spacedBy(6.dp)){items((selected+artists.filter{it.contains(query,true)}).distinct()){artist->
                FilterChip(artist in selected,{if(!selected.remove(artist))selected.add(artist)},{Text(artist)})
            }}
            Pills(listOf("20","30","45","60","90"),minutes.toString()){minutes=it.toInt()}
            Caps("Target · $minutes minutes")
            Slider(rare.toFloat(),{rare=it.toInt()},valueRange=0f..100f)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Favorites");Text("Rarely played")}
            Toggle("Skip songs played this week",exclude){exclude=it}
            Button({build()}){Text(if(tracks.isEmpty())"Build tracklist" else "Reshuffle unlocked tracks")}
            if(tracks.isNotEmpty()){
                Heading("${tracks.size} tracks · ${stamp(tracks.sumOf{it.duration})}")
                Row{TextButton({u.playOrdered(tracks)}){Text("Play mix")};TextButton({u.chooseList(tracks.map{it.id})}){Text("Save playlist")}}
            } else Hint("Choose artists or build from your whole library. Tracks must fit the selected duration.")
        }
        items(tracks,key={it.id}){song->Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){SongRow(u,song,tracks)}
            TextButton({if(!locks.remove(song.id))locks.add(song.id)}){Text(if(song.id in locks)"Unlock" else "Lock")}
        }}
    }
}

fun Ui.radioDesk(seed:Song){
    menu("Library Radio"){
        var variety by remember{mutableIntStateOf(c.optInt("radioVariety",45))}
        var spacing by remember{mutableIntStateOf(c.optInt("radioSpacing",2))}
        Caps(seed.artist.ifBlank{seed.title})
        Caps("Tracks between repeat artists")
        Pills(listOf("1","2","3","4"),spacing.toString()){spacing=it.toInt()}
        Slider(variety.toFloat(),{variety=it.toInt()},valueRange=0f..100f)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Familiar");Text("Adventurous")}
        Button({
            lib.edit{it.put("radioVariety",variety).put("radioSpacing",spacing)}
            val tracks=radioTracks(library,c,seed,variety,spacing,listOf(seed.artist))
            playOrdered(listOf(seed)+tracks)
            service?.radioSeed=seed.id
            dialog=null
        }){Text("Play station")}
    }
}

@Composable
fun WeeklyShelf(u:Ui){
    val week=java.time.LocalDate.now().with(java.time.DayOfWeek.MONDAY).toString()
    val data=u.c.obj("weekly").obj(week)
    val tracks=remember(u.library,data.toString()){u.library.filter{it.available && data.has(it.id)}.sortedByDescending{data.obj(it.id).optInt("plays")}}
    if(tracks.isEmpty())return
    val album=tracks.filter{it.album.isNotBlank()}.groupBy{it.albumKey}.values.maxByOrNull{group->group.sumOf{data.obj(it.id).optInt("plays")}}
    val rediscovery=tracks.maxByOrNull{data.obj(it.id).optLong("gap")}?.takeIf{data.obj(it.id).optLong("gap")>=604800000L}
    RecordBanner(tracks.first(),"Weekly rewind","${tracks.size} tracks · Play this week",Color(0xff633569)){u.playOrdered(tracks)}
    album?.firstOrNull()?.let{s->Action(s.album,{u.openGroup("Albums",s.albumKey,s.album)},"Most-played album")}
    rediscovery?.let{s->Action(s.title,{u.play(listOf(s),s)},"Rediscovered this week")}
}

fun radioTracks(pool:List<Song>, config:JSONObject, seed:Song, variety:Int, spacing:Int, previous:List<String>):List<Song>{
    val ranked=picks(pool,config,seed,"radio",variety,System.nanoTime(),80).map{it.song}.toMutableList()
    val recent=previous.takeLast(spacing).toMutableList()
    return buildList{
        while(ranked.isNotEmpty() && size<35){
            val index=ranked.indexOfFirst{it.artist !in recent}.coerceAtLeast(0)
            val song=ranked.removeAt(index)
            add(song)
            recent.add(song.artist)
            if(recent.size>spacing)recent.removeAt(0)
        }
    }
}
