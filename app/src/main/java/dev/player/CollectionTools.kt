package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import org.json.JSONObject
import kotlin.random.Random

data class SmartRule(val query: String, val excludeDays: Int, val limit: Int) {
    fun tracks(songs: List<Song>, lastPlayed: (String) -> Long, now: Long, day: Long): List<Song> {
        val cutoff = now - excludeDays * 86_400_000L
        return songs.filter {
            !it.online && it.available && (query.isBlank() || it.matches(query)) &&
                (excludeDays == 0 || lastPlayed(it.id) <= cutoff)
        }.sortedBy { it.id }.shuffled(Random(day)).take(limit)
    }
}

fun Ui.playlistTracks(pl: JSONObject): List<Song> {
    val rule = pl.optJSONObject("rule") ?: return pl.arr("ids").strings().mapNotNull(::find)
    val history = c.obj("history")
    return SmartRule(rule.str("query"), rule.optInt("days", 3), rule.optInt("limit", 50))
        .tracks(library, { history.obj(it).optLong("at") }, System.currentTimeMillis(), LocalDate.now().toEpochDay())
}

fun Ui.smartPlaylist(id: String? = null) {
    val pl = c.obj("lists").obj(id.orEmpty())
    val rule = pl.obj("rule")
    menu(if(id == null) "New smart playlist" else "Smart playlist rules") {
        var name by remember { mutableStateOf(pl.optString("name", "")) }
        var query by remember { mutableStateOf(rule.str("query")) }
        var days by remember { mutableIntStateOf(rule.optInt("days", 3)) }
        var limit by remember { mutableIntStateOf(rule.optInt("limit", 50)) }
        OutlinedTextField(name, { name = it }, label = { Text("Playlist name") }, singleLine = true)
        OutlinedTextField(query, { query = it }, label = { Text("Artist, genre or folder") }, singleLine = true)
        Caps("Skip tracks played within")
        Pills(listOf("0 days","1 day","3 days","7 days","30 days"), "$days "+if(days==1)"day" else "days") { days=it.substringBefore(' ').toInt() }
        Caps("Track limit")
        Pills(listOf("25","50","100"), limit.toString()) { limit=it.toInt() }
        Hint("The selection refreshes each day and updates as you play music.")
        PlayerButton({
            val key = id ?: lib.playlist(name.trim(), emptyList())
            lib.updateList(key) { it.put("name", name.trim()); it.put("rule", JSONObject().put("query",query.trim()).put("days",days).put("limit",limit)) }
            openGroup("Playlist",key,name.trim())
        }, enabled=name.isNotBlank(), shape = Round) { Text("Save smart playlist") }
    }
}

@Composable
fun PlaylistCover(u: Ui, playlist: JSONObject, modifier: Modifier) {
    val tracks = u.playlistTracks(playlist)
    val color = playlist.optInt("coverColor",-1)
    val layout = playlist.str("coverLayout")
    val cover = playlist.str("cover")
    Box(modifier.background(accents.getOrElse(color) { Panel })) {
        when {
            layout=="Collage" && tracks.isNotEmpty() -> {
                val images = tracks.distinctBy { it.art.ifEmpty { it.albumKey } }.take(4)
                Column(Modifier.fillMaxSize().padding(3.dp)) {
                    List(4) { images[it % images.size] }.chunked(2).forEach { pair ->
                        Row(Modifier.weight(1f)) { pair.forEach { Cover(it,Modifier.weight(1f).fillMaxHeight(), 160, 0) } }
                    }
                }
            }
            layout=="Artwork" || cover.isNotBlank() -> Cover(tracks.firstOrNull()?.let { if(cover.isBlank())it else it.copy(art=cover) }
                ?: Song("",playlist.str("name"),art=cover),Modifier.fillMaxSize(),220,0)
            layout=="Color" -> Glyph("lists","Playlist",Modifier.align(androidx.compose.ui.Alignment.Center).size(28.dp), Ink)
            else -> Cover(tracks.firstOrNull(),Modifier.fillMaxSize(),180)
        }
    }
}

fun Ui.coverDesigner(id: String) {
    menu("Playlist cover designer") {
        val pl = c.obj("lists").obj(id)
        PlaylistCover(this,pl,Modifier.size(148.dp))
        Pills(listOf("Collage","Artwork","Color"),pl.optString("coverLayout","Artwork")) { layout ->
            lib.updateList(id) { it.put("coverLayout",layout) }
        }
        Pills(listOf("Green","Lime","Blue","Rose","Gold","Mint"), listOf("Green","Lime","Blue","Rose","Gold","Mint").getOrElse(pl.optInt("coverColor",-1)) { "" }) {
            val color = listOf("Green","Lime","Blue","Rose","Gold","Mint").indexOf(it)
            lib.updateList(id) { pl -> pl.put("coverColor",color) }
        }
        Action("Choose a photo", { getImage { path -> lib.updateList(id) { it.put("cover",path);it.put("coverLayout","Artwork") } } })
    }
}

private val edition = Regex("""(?i)\s*[(\[][^)\]]*(?:deluxe|expanded|anniversary|remaster|special edition)[^)\]]*[)\]]|\s+[-–—]\s+(?:deluxe|expanded|anniversary|remaster).*""")
fun albumFamily(title: String): String = fold(title.replace(edition,"")).ifBlank { fold(title) }

@Composable
fun ArtistReleases(u: Ui, tracks: List<Song>) {
    val albums = tracks.filter { it.album.isNotBlank() }.groupBy { it.albumKey }.values.map { it.first() }
    if(albums.isEmpty())return
    val groups = albums.groupBy { albumFamily(it.album) }
    Heading("Releases")
    LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        items(groups.values.toList()) { versions ->
            val main=versions.first()
            val count = tracks.count { it.albumKey==main.albumKey }
            val label = when { versions.size>1 -> "${versions.size} editions"; count==1 -> "1 track in your library"; else -> "$count tracks" }
            MixTile(main.album,label,versions) {
                if(versions.size==1)u.openGroup("Albums",main.albumKey,main.album)
                else u.menu(main.album) { versions.forEach { album -> Action(album.album,{ u.openGroup("Albums",album.albumKey,album.album) }) } }
            }
        }
    }
}

@Composable
fun Cleanup(u: Ui) {
    val songs = u.library.filter { !it.online }
    val chosen = remember { mutableStateListOf<String>() }
    var category by remember { mutableStateOf("Missing tags") }
    val clusters = remember(songs,category) {
        when(category) {
            "Possible duplicates" -> songs.filter { it.artist.isNotBlank() && it.duration>0 }.groupBy { fold(it.artist)+"|"+fold(it.title) }.values
                .filter { it.size>1 && it.maxOf{it.duration}-it.minOf{it.duration}<2000 }
            "Artist variants" -> songs.filter { it.artist.isNotBlank() }.groupBy { fold(it.artist) }.values.filter { it.map(Song::artist).distinct().size>1 }
            else -> songs.filter { it.artist.isBlank() || it.album.isBlank() || it.title.isBlank() }.map(::listOf)
        }
    }
    LazyColumn(verticalArrangement=Arrangement.spacedBy(5.dp)) {
        item {
            Heading("Library cleanup")
            Pills(listOf("Missing tags","Possible duplicates","Artist variants"),category) { category=it;chosen.clear() }
            Hint("Edits are saved in Player. Your audio files are kept intact.")
            if(chosen.isNotEmpty()) PlayerButton({ u.menu("Edit ${chosen.size} selected songs") {
                listOf("artist","album","albumArtist","genre").forEach { field ->
                    Action(if(field=="albumArtist") "Album artist" else field.replaceFirstChar { it.uppercase() },{
                        u.ask("Set " + field) { value ->
                            u.lib.edit { config ->
                                val edits=config.obj("edits")
                                chosen.forEach { id -> val entry=edits.obj(id);entry.put(field,value);edits.put(id,entry) }
                                config.put("edits",edits)
                            }
                            chosen.clear()
                        }
                    })
                }
                if(chosen.size==1) Action("Title",{u.ask("Set title"){ val entry=u.c.obj("edits").obj(chosen.first());entry.put("title",it);u.lib.mapSet("edits",chosen.first(),entry);chosen.clear() }})
            } }, shape = Round) { Text("Edit selected · ${chosen.size}") }
            if(clusters.isEmpty())Hint("No matches in this category.")
        }
        items(clusters) { cluster ->
            if(cluster.size>1)Text(cluster.first().artist + " · ${cluster.size} tracks",fontSize=13.sp,color=Muted)
            cluster.forEach { song -> Toggle(song.title+" · "+song.artist.ifBlank { "Unknown artist" }+"\n"+song.path,song.id in chosen) {
                if(it) chosen.add(song.id) else chosen.remove(song.id)
            } }
        }
    }
}
