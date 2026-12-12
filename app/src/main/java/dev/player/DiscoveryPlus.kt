package dev.player

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

@Composable
fun DiscoveryShelf(u:Ui) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
        TextButton({u.nav(Page("Music Map"))}) { Text("Music Map") }
        TextButton({u.nav(Page("Listen Again"))}) { Text("Listen Again") }
    }
}

@Composable
fun MusicMap(u:Ui) {
    val samples=u.c.obj("audioProfiles")
    val tracks=u.library.filter { it.available && samples.obj(it.id).optInt("bpm")>0 }
    var cell by remember { mutableStateOf(0 to 0) }
    val energy=tracks.map { samples.obj(it.id).optDouble("energy",0.0) }.sorted()
    val low=energy.getOrElse(energy.size/3) { 0.0 }
    val high=energy.getOrElse(energy.size*2/3) { 0.0 }
    val groups=tracks.groupBy {
        val profile=samples.obj(it.id)
        val bpm=profile.optInt("bpm")
        val level=profile.optDouble("energy",0.0)
        val x=when { bpm<95->0; bpm<130->1;else->2 }
        val y=when { level<=low->0;level<=high->1;else->2 }
        x to y
    }
    val matching=groups[cell].orEmpty()
    LazyColumn {
        item {
            Heading("Music Map")
            if(tracks.isEmpty()) {
                Hint("Analyze your files in Settings to plot measured tempo and energy.")
                PlayerButton({u.audioScan()}, shape = Round) { Text("Analyze music") }
            } else {
                Hint("Slow → Fast · tap a region to see its tracks")
                listOf("Mellow","Balanced","Intense").forEachIndexed { y,label ->
                    Caps(label)
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        (0..2).forEach { x ->
                            val count=groups[x to y]?.size ?: 0
                            FilterChip(cell==(x to y),{cell=x to y},{Text("$count tracks")},Modifier.weight(1f))
                        }
                    }
                }
                PlayerButton({ u.play(matching.shuffled(),matching.first()) },enabled=matching.isNotEmpty(), shape = Round){Text("Play this region")}
            }
        }
        items(matching,key={it.id}) { SongRow(u,it,matching) }
    }
}

fun Ui.mixSelected() {
    val seed=selected.mapNotNull(::find).distinctBy{it.id}
    if(seed.size!=3){say("Select exactly three songs");return}
    val profiles=c.obj("audioProfiles")
    val set=seed.map{it.id}.toSet()
    val choices=library.filter{it.available && !it.online && it.id !in set}.map { song ->
        val p=profiles.obj(song.id)
        val score=seed.sumOf { anchor ->
            val a=profiles.obj(anchor.id)
            val bpm=p.optInt("bpm")
            val bpmA=a.optInt("bpm")
            val tempo=if(bpm>0 && bpmA>0)2.0/(1+abs(bpm-bpmA)/10.0) else 0.0
            val energy=if(p.has("energy") && a.has("energy")) 1.0/(1+8*abs(p.optDouble("energy")-a.optDouble("energy"))) else 0.0
            (if(song.genre.isNotBlank()&&song.genre.equals(anchor.genre,true))3 else 0)+
                (if(song.artist.isNotBlank()&&song.artist.equals(anchor.artist,true))2 else 0)+tempo+energy
        }
        score to song
    }.sortedByDescending{it.first}.take(35).map{it.second}
    val result=seed+choices
    selected.clear()
    play(result,result.first())
    nav(Page("Queue"))
}

fun Library.recordSession(id:String) {
    val now=System.currentTimeMillis()
    edit { config ->
        val sessions=config.arr("listeningSessions").objects().toMutableList()
        val last=sessions.lastOrNull()
        val next=if(last!=null && now-last.optLong("at")<30*60*1000 && last.arr("ids").length()<250)last else JSONObject().also { sessions.add(it) }
        next.put("at",now)
        next.put("ids",next.arr("ids").put(id))
        config.put("listeningSessions",JSONArray(sessions.takeLast(40)))
    }
}

@Composable
fun ListenAgain(u:Ui) {
    val sessions=u.c.arr("listeningSessions").objects().asReversed()
    LazyColumn {
        item { Heading("Listen Again");if(sessions.isEmpty())Hint("Listening sessions appear as you play music.") }
        items(sessions) { session ->
            val tracks=session.arr("ids").strings().mapNotNull(u::find).filter{it.available}
            val time=java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,java.text.DateFormat.SHORT).format(java.util.Date(session.optLong("at")))
            Action(time,{if(tracks.isNotEmpty())u.playOrdered(tracks)}, "${tracks.size} playable tracks")
        }
    }
}

fun Ui.playOrdered(tracks:List<Song>) {
    val player=p ?: return
    if(tracks.isEmpty())return
    player.shuffleModeEnabled=false
    play(tracks,tracks.first())
    service?.albumQueue=tracks.first().album.isNotBlank() && tracks.all{it.albumKey==tracks.first().albumKey}
}

@Composable
fun PlaylistOverlap(u:Ui) {
    val lists=u.c.obj("lists")
    val ids=lists.keys().asSequence().toList()
    val memberships=remember(lists.toString(),u.library) { ids.associateWith { u.playlistTracks(lists.obj(it)).map(Song::id).toSet() } }
    var left by remember { mutableStateOf("") }
    var right by remember { mutableStateOf("") }
    var orphan by remember { mutableStateOf(false) }
    val named={id:String->lists.obj(id).str("name").ifBlank{"Choose playlist"}}
    val used=memberships.values.flatten().toSet()
    val shared=memberships[left].orEmpty().intersect(memberships[right].orEmpty())
    val tracks=u.library.filter{!it.online && if(orphan)it.id !in used else left!=right && it.id in shared}
    LazyColumn {
        item {
            Heading("Playlist overlap")
            Toggle("Show songs outside all playlists",orphan){orphan=it}
            if(!orphan) {
                listOf(true,false).forEach { first ->
                    Action((if(first)"Playlist A · " else "Playlist B · ")+named(if(first)left else right), {
                        u.menu("Choose playlist"){ids.forEach { id -> Action(named(id),{if(first)left=id else right=id;u.dialog=null}) }}
                    })
                }
            }
            Hint("${tracks.size} tracks")
        }
        items(tracks,key={it.id}) { SongRow(u,it,tracks) }
    }
}

private val searchFilters=listOf("Genre","Folder","Year","BPM range","Format","Played within days")
fun Ui.advancedSearch() {
    menu("Search filters"){
        val current=c.obj("searchFilters")
        searchFilters.forEach { name ->
            Action(name,{ask(name,current.str(name)){value->lib.mapSet("searchFilters",name,value);advancedSearch()}},current.str(name))
        }
        Action("Clear filters",{lib.set("searchFilters",JSONObject());dialog=null})
        Action("Save this search",{ask("Saved search name"){name->
            lib.mapSet("savedSearches",name,JSONObject().put("query",query).put("filters",current));say("Search saved")
        }})
        c.obj("savedSearches").keys().forEach { name ->
            Action(name,{val saved=c.obj("savedSearches").obj(name);lib.set("searchFilters",saved.obj("filters"));query=saved.str("query");dialog=null},"Saved search")
        }
    }
}

fun Ui.filterTrack(song:Song, filters:JSONObject):Boolean {
    val bpm=filters.str("BPM range").split('-').mapNotNull{it.trim().toIntOrNull()}
    val measured=c.obj("audioProfiles").obj(song.id).optInt("bpm")
    val days=filters.str("Played within days").toLongOrNull()?.coerceIn(0,36500)
    return filters.str("Genre").let{it.isBlank() || fold(it) in fold(song.genre)} &&
        filters.str("Folder").let{it.isBlank() || fold(it) in fold(song.folder)} &&
        filters.str("Year").let{it.isBlank() || song.year.startsWith(it)} &&
        filters.str("Format").let{it.isBlank() || it.equals(song.path.substringAfterLast('.'),true) || it.lowercase() in song.mime.lowercase()} &&
        (bpm.isEmpty() || measured>0 && measured in bpm.first()..bpm.last()) &&
        (days==null || c.obj("history").obj(song.id).optLong("at")>=System.currentTimeMillis()-days*86_400_000)
}
