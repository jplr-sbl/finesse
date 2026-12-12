package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable
fun RecordShelf(u: Ui, library: List<Song>) {
    var mode by rememberSaveable { mutableStateOf("Recently added") }
    val history = u.c.optJSONObject("history")
    val albums = remember(library, mode, history) {
        val groups = library.filter { it.available && it.album.isNotBlank() }.groupBy { it.albumKey }.values
        fun plays(album: List<Song>) = album.sumOf { history?.optJSONObject(it.id)?.optInt("count") ?: 0 }
        when (mode) {
            "Heavy rotation" -> groups.filter { plays(it) > 0 }.sortedByDescending { plays(it) }
            "Unplayed" -> groups.filter { plays(it) == 0 }.sortedByDescending { it.maxOf(Song::added) }
            else -> groups.sortedByDescending { it.maxOf(Song::added) }
        }.take(16)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Heading("Record shelf", Modifier.weight(1f))
        TextButton({ u.group = "Albums"; u.tab("Library") }) { Text("All albums") }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        listOf("Recently added", "Heavy rotation", "Unplayed").forEach { option ->
            val selected = mode == option
            val color = if (selected) LocalAccent.current else Muted
            Column(Modifier.clickable(role = Role.Tab) { mode = option }.padding(bottom = 12.dp)) {
                Text(if (option == "Recently added") "Latest" else option, color = color,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 8.dp))
                Box(Modifier.width(22.dp).height(2.dp).background(if (selected) color else Color.Transparent))
            }
        }
    }
    if (albums.isEmpty()) {
        Hint(when (mode) {
            "Heavy rotation" -> "Listen to an album to start your rotation."
            "Unplayed" -> "You've played a track from every available album."
            else -> "Tracks with an album tag appear here."
        })
        return
    }
    key(mode) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val size = (maxWidth * if (albums.size == 1) 1f else .83f).coerceAtMost(368.dp)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(albums, key = { it.first().albumKey }) { album ->
                    val record = album.firstOrNull { it.art.isNotBlank() } ?: album.first()
                    val open = { u.openGroup("Albums", record.albumKey, record.album) }
                    Column(Modifier.width(size)) {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(LocalPanel.current).clickable(onClick = open)
                            .semantics { contentDescription = record.album }.padding(16.dp)) {
                            RecordCover(record, Modifier.fillMaxWidth())
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable(onClick = open)) {
                                Line(record.album, bold = true)
                                Line(record.albumArtist.ifBlank { record.artist }.ifBlank { "Unknown artist" }, color = Muted)
                            }
                            FilledIconButton({
                                u.playOrdered(album.sortedWith(compareBy({ it.disc }, { it.track }, { it.title })))
                            }) { Glyph("play", "Play album", Modifier.size(24.dp), Ink) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BrowseTile(title:String,song:Song?,modifier:Modifier,color:Color,open:()->Unit){
    Box(modifier.height(96.dp).clip(RoundedCornerShape(10.dp)).background(color).clickable(onClick=open)){
        Cover(song,Modifier.align(Alignment.BottomEnd).offset(x=13.dp,y=16.dp).size(72.dp).graphicsLayer{rotationZ=14f},200,4)
        Text(title,Modifier.align(Alignment.TopStart).background(color, Round).padding(10.dp),fontWeight=FontWeight.Black,fontSize=19.sp,color=Color.White)
    }
}
