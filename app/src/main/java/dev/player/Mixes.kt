package dev.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

private const val DAY = 86400000L
fun Library.recordListening(id:String, millis:Long, start:Boolean=false, skip:Boolean=false, previous:String="") {
    if(id.isEmpty()) return
    val now=System.currentTimeMillis()
    edit { c ->
        val months=c.obj("months")
        val month=YearMonth.now().toString()
        val tracks=months.obj(month)
        val row=tracks.obj(id)
        row.put("ms",row.optLong("ms")+millis)
        if(start) {
            row.put("starts",row.optInt("starts")+1)
            val last=c.obj("history").obj(id).optLong("at")
            val week=LocalDate.now().with(java.time.DayOfWeek.MONDAY).toString()
            val weeks=c.obj("weekly")
            val entries=weeks.obj(week)
            val entry=entries.obj(id)
            entry.put("plays",entry.optInt("plays")+1)
            if(last>0)entry.put("gap",maxOf(entry.optLong("gap"),now-last))
            entries.put(id,entry);weeks.put(week,entries)
            weeks.keys().asSequence().toList().sortedDescending().drop(8).forEach{weeks.remove(it)}
            c.put("weekly",weeks)
            if(last>0) row.put("gap",maxOf(row.optLong("gap"),now-last))
            val artists=c.obj("pairs")
            val from=songs.value[previous]?.artist.orEmpty()
            val to=songs.value[id]?.artist.orEmpty()
            if(from.isNotBlank() && to.isNotBlank() && from!=to){
                val neighbors=artists.obj(from)
                neighbors.put(to,neighbors.optInt(to)+1)
                artists.put(from,neighbors)
                c.put("pairs",artists)
            }
        }
        if(skip) row.put("skips",row.optInt("skips")+1)
        tracks.put(id,row); months.put(month,tracks); c.put("months",months)
    }
}

data class Pick(val song:Song,val reason:String)
fun picks(pool:List<Song>, c:JSONObject, seed:Song?, mix:String, surprise:Int, salt:Long, limit:Int=35):List<Pick>{
    val random=Random(salt)
    val favorites=c.arr("favorites").strings().toSet()
    val hist=c.obj("history")
    val month=c.obj("months").obj(YearMonth.now().toString())
    val feedback=c.obj("votes")
    val hidden=c.obj("hiddenPicks").arr(mix).strings().toSet()
    val now=System.currentTimeMillis()
    val neighbors=c.obj("pairs").obj(seed?.artist.orEmpty())
    val affinities=pool.groupBy{it.artist}.mapValues{(_,songs)->songs.sumOf{feedback.optInt(it.id)}.coerceIn(-4,4)}
    val ranked=pool.filter{it.available&&!it.online&&it.id!=seed?.id&&it.id !in hidden}.map{s->
        val plays=hist.obj(s.id).optInt("count")
        val same=seed?.artist?.isNotBlank()==true && seed.artist.equals(s.artist,true)
        val genre=seed?.genre?.isNotBlank()==true && seed.genre.equals(s.genre,true)
        val together=neighbors.optInt(s.artist)
        val recent=now-hist.obj(s.id).optLong("at")<DAY
        val familiar=(if(s.id in favorites)4 else 0)+minOf(plays,5)
        val why=when{together>0->"You play these artists together";same->"Same artist as your seed";genre->"Shares the genre "+s.genre;s.id in favorites->"From your favorites";plays==0->"New to your listening history";else->"From your listening history"}
        val score=random.nextDouble()*5 + (if(same)5 else 0)+(if(genre)3 else 0)+minOf(together,5)+familiar*(1-surprise/100.0)+(if(plays==0)surprise/13.0 else 0.0)+feedback.optInt(s.id)*4+(affinities[s.artist]?:0)-month.obj(s.id).optInt("skips").coerceAtMost(5)-(if(recent)3 else 0)
        score to Pick(s,why)
    }.sortedByDescending{it.first}.map{it.second}.toMutableList()
    return buildList{
        while(size<limit && ranked.isNotEmpty()){
            val last=lastOrNull()?.song?.artist ?: seed?.artist
            val ix=ranked.indexOfFirst{it.song.artist!=last}.coerceAtLeast(0)
            add(ranked.removeAt(ix))
        }
    }
}
fun smartOrder(songs:List<Song>,recent:Set<String>,random:Random=Random.Default):List<Song>{
    val remaining=songs.filter{it.available}.shuffled(random).sortedBy{it.id in recent}.toMutableList()
    return buildList{while(remaining.isNotEmpty()){
        val artist=lastOrNull()?.artist
        val i=remaining.indexOfFirst{it.artist!=artist}.coerceAtLeast(0)
        add(remaining.removeAt(i))
    }}
}
fun Ui.daily():List<Pick>{
    val date=LocalDate.now().toString()
    val cache=c.obj("daily")
    val hidden=c.obj("hiddenPicks").arr("Daily mix").strings()
    if(cache.str("day")==date && cache.arr("rows").length()>0){
        val saved=cache.arr("rows").objects().mapNotNull{r->find(r.str("id"))?.takeIf{it.available && it.id !in hidden}?.let{Pick(it,r.str("why"))}}
        if(saved.isNotEmpty())return saved
    }
    return picks(library,c,null,"Daily mix",50,date.hashCode().toLong())
}
fun Ui.moodTracks(mood:String):List<Song>{
    val profiles=c.obj("audioProfiles")
    val history=c.obj("history")
    val ranked=library.filter{!it.online && it.available && profiles.obj(it.id).optDouble("energy",0.0)>0}.map { song ->
        val profile=profiles.obj(song.id)
        val bpm=profile.optInt("bpm")
        val energy=profile.optDouble("energy",0.0)
        val score=when(mood){
            "High Energy" -> energy + bpm/600.0
            "Late Night" -> -energy - (if(bpm==0)110 else bpm)/600.0
            else -> -history.obj(song.id).optInt("count").toDouble()
        }
        song to score
    }
    return ranked.sortedByDescending{it.second}.take(35).map{it.first}
}

fun Ui.mixPage(name:String,seed:String=""){nav(Page("Mix",kind=name,key=seed,label=name))}
@Composable fun MixHome(u:Ui){
    val songs=u.library.filter{it.available&&!it.online}
    if(songs.isEmpty())return
    val daily=remember(songs,u.c,LocalDate.now()){u.daily()}
    LaunchedEffect(daily){val day=LocalDate.now().toString()
        if(daily.isNotEmpty() && u.c.obj("daily").str("day")!=day)u.lib.set("daily",JSONObject().put("day",day).put("rows",JSONArray(daily.map{JSONObject().put("id",it.song.id).put("why",it.reason)})))}
    Row {
        Heading("Made for you",Modifier.weight(1f))
        TextButton({u.menu("Daily Mix on your home screen"){
            Action("Add launcher shortcut",{u.pinLauncher("daily","mix","Daily Mix");u.dialog=null})
            Action("Add widget",{u.pinCollectionWidget("daily","mix","Daily Mix");u.dialog=null})
        }}){Text("Pin Daily Mix")}
    }
    val seed=u.current?.takeIf{!it.online}?:daily.firstOrNull()?.song?:songs.first()
    val byArtist=songs.filter{it.artist.isNotBlank()}.groupBy{it.artist}.entries
        .sortedByDescending{(_,items)->items.sumOf{u.c.obj("history").obj(it.id).optInt("count")}*4+items.size}
    LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(vertical=10.dp)){
        item{MixTile("Daily mix",daily.map{it.song.artist}.filter{it.isNotBlank()}.distinct().take(2).joinToString(" · ").ifBlank{"Your library"},daily.map{it.song}){u.mixPage("Daily mix")}}
        item{MixTile("Song radio",seed.title,listOf(seed)){u.mixPage("Song radio",seed.id)}}
        items(byArtist.take(5)){(artist,tracks)->MixTile("$artist mix","Artist radio",tracks){u.mixPage("Song radio",tracks.first().id)}}
    }
    Heading("Back in rotation")
    val history=u.c.obj("history")
    val rediscover=songs.filter{val at=history.obj(it.id).optLong("at");at>0 && System.currentTimeMillis()-at>7*DAY}
    val unheard=songs.filter{history.obj(it.id).optInt("count")==0}
    LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(vertical=10.dp)){
        item{MixTile("Rediscover","${rediscover.size} songs",rediscover){u.mixPage("Rediscover")}}
        item{MixTile("Never played","${unheard.size} songs",unheard){u.mixPage("Never played")}}
    }
    if(u.c.obj("audioProfiles").length()>0) {
        Heading("Mixes by mood")
        LazyRow(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            items(listOf("High Energy","Late Night","Deep Cuts")){ mood ->
                val tracks=u.moodTracks(mood)
                MixTile(mood,"${tracks.size} songs",tracks){u.mixPage(mood)}
            }
        }
    }
    Action("Listening recap",{u.nav(Page("Listening recap"))},YearMonth.now().toString())
}
@Composable fun MixScreen(u:Ui){
    val mode=u.page.kind;val seed=u.find(u.page.key)
    val key=if(seed==null)mode else "radio:"+seed.id
    var dial by remember(key){mutableFloatStateOf(u.c.optInt("surprise",45).toFloat())}
    val salt=remember(key){System.currentTimeMillis()}
    val hist=u.c.obj("history")
    val rows=remember(u.library,u.c,key,salt){
        when(mode){
            "Daily mix"->u.daily()
            "High Energy","Late Night","Deep Cuts"->u.moodTracks(mode).filter{it.id !in u.c.obj("hiddenPicks").arr(key).strings()}
                .map{Pick(it,"Based on tempo, energy and your listening history")}
            "Never played","Rediscover"->u.library.filter{it.available&&!it.online && it.id !in u.c.obj("hiddenPicks").arr(key).strings()}.filter{
                val last=hist.obj(it.id).optLong("at")
                if(mode=="Never played")last==0L else last>0 && System.currentTimeMillis()-last>7*DAY
            }.sortedByDescending{hist.obj(it.id).optInt("count")+if(it.id in u.c.arr("favorites").strings())10 else 0}.map{Pick(it,if(mode=="Never played")"Waiting for its first play" else "At least a week since your last play")}
            else->picks(u.library,u.c,seed,key,u.c.optInt("surprise",45),salt)
        }
    }
    val tracks=listOfNotNull(seed?.takeIf{it.available})+rows.map{it.song}
    LazyColumn{item{Heading(mode);if(seed!=null){Hint("Based on "+seed.title+" · "+seed.artist);Caps("Familiar   /   Surprise me");Slider(dial,{dial=it},valueRange=0f..100f,onValueChangeFinished={u.lib.set("surprise",dial.toInt())})}
        Row{TextButton({tracks.firstOrNull()?.let{u.p?.shuffleModeEnabled=false;u.play(tracks,it)}},enabled=tracks.isNotEmpty()){Text("Play mix")}
            TextButton({u.lib.playlist(if(mode=="Daily mix")"Daily mix · "+LocalDate.now() else mode,tracks.map{it.id});u.say("Saved to playlists")},enabled=tracks.isNotEmpty()){Text("Save playlist")}}
        if(rows.isEmpty())Hint("No eligible tracks yet. Recent favorites appear in Rediscover after a week away.")}
        items(rows,key={it.song.id}){pick->
            SongRow(u,pick.song,tracks,pick.reason)
            TextButton({u.menu("Tune this mix"){Hint(pick.reason)
                for((label,value) in listOf("More like this" to 1,"Less like this" to -1))Action(label,{u.lib.mapSet("votes",pick.song.id,value);u.dialog=null;u.say("Preference saved")})
                Action("Hide from this mix",{val a=u.c.obj("hiddenPicks").arr(key);a.put(pick.song.id);u.lib.mapSet("hiddenPicks",key,a);u.dialog=null})
            }}){Text("Tune this mix")}
        }
    }
}
@Composable fun Recap(u:Ui){
    val months=u.c.obj("months")
    var month by remember{mutableStateOf(YearMonth.now().toString())}
    val data=months.obj(month)
    val songs=u.library.filter{data.has(it.id)}
    val top=songs.sortedByDescending{data.obj(it.id).optInt("starts")}
    val artists=songs.groupBy{it.artist}.entries.sortedByDescending{(_,ss)->ss.sumOf{data.obj(it.id).optLong("ms")}}
    val rediscovered=songs.maxByOrNull{data.obj(it.id).optLong("gap")}?.takeIf{data.obj(it.id).optLong("gap")>=7*DAY}
    fun listen(list:List<Song>){val available=list.filter{it.available};available.firstOrNull()?.let{u.play(available,it)}}
    LazyColumn{item{Heading("Your listening recap");Pills((months.keys().asSequence().toList()+YearMonth.now().toString()).distinct().sortedDescending(),month){month=it}
        if(top.isEmpty())Hint("Your recap starts with your next play.")
        else{Action(stamp(songs.sumOf{data.obj(it.id).optLong("ms")})+" listened",{listen(top)},"Play this month's music")
            rediscovered?.let{Action("Biggest rediscovery · "+it.title,{listen(listOf(it))})}
            Action("Share recap card",{
                val minutes=songs.sumOf{data.obj(it.id).optLong("ms")}/60000
                val duration=if(minutes>=60)"${minutes/60}h ${minutes%60}m" else "${minutes}m"
                u.shareRecap(month,duration,top.first().title,artists.map{it.key.ifBlank{"Unknown artist"}})
            })
            Heading("Top artists")}}
        items(artists.take(5)){(artist,list)->Action(artist.ifBlank{"Unknown artist"},{listen(list)})}
        item{if(top.isNotEmpty())Heading("Most played")}
        items(top.take(15)){SongRow(u,it,top,"${data.obj(it.id).optInt("starts")} plays")}
    }
}
