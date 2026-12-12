package dev.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.LocalDate
import kotlin.random.Random

private val stationNames = listOf("Deep cuts", "On repeat", "Fresh finds")

@Composable
fun Stations(u: Ui, local: List<Song>) {
    var mode by rememberSaveable { mutableStateOf(stationNames.first()) }
    var variation by rememberSaveable { mutableIntStateOf(0) }
    val history = u.c.optJSONObject("history")
    val day = LocalDate.now().toEpochDay()
    val tracks = remember(local, history, day, variation, mode) {
        val random = Random(day.toInt() * 31 + variation)
        val eligible = local.filter { it.available }.shuffled(random)
        val pool = when (mode) {
            "On repeat" -> eligible.filter { (history?.optJSONObject(it.id)?.optInt("count") ?: 0) > 0 }
                .sortedByDescending { (history?.optJSONObject(it.id)?.optInt("count") ?: 0) }.take(60)
            "Fresh finds" -> eligible.sortedByDescending { it.added }.take(60)
            else -> eligible.sortedBy { (history?.optJSONObject(it.id)?.optInt("count") ?: 0) }.take(60)
        }
        val candidates = pool.shuffled(random).toMutableList()
        buildList {
            var previousArtist: String? = null
            while (candidates.isNotEmpty() && size < 20) {
                val next = candidates.indexOfFirst { it.artist != previousArtist }.coerceAtLeast(0)
                val song = candidates.removeAt(next)
                add(song)
                previousArtist = song.artist
            }
        }
    }
    if (local.none { it.available }) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading("Instant stations", Modifier.weight(1f))
            TextButton({ variation++ }, enabled = tracks.size > 1) { Text("Remix") }
        }
        Pills(stationNames, mode) { mode = it; variation = 0 }
        if (tracks.isEmpty()) {
            Hint("Your most-played tracks appear here after you listen.")
            return@Column
        }
        val covers = remember(tracks) { tracks.distinctBy { it.albumKey }.take(4) }
        val shade by androidx.compose.animation.animateColorAsState(
            when (mode) {
                "Deep cuts" -> Color(0xff101f2c)
                "Fresh finds" -> Color(0xff143b33)
                else -> Color(0xff231d32)
            }, label = "Station theme")
        Column(
            Modifier.fillMaxWidth().clip(Frame)
                .background(shade)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(mode, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Line("${trackCount(tracks.size)} · ${stamp(tracks.sumOf { it.duration })}", color = Paper)
                }
                Column(Modifier.size(80.dp).clip(RoundedCornerShape(8.dp))) {
                    if (covers.size < 4) Cover(covers.first(), Modifier.fillMaxSize(), 200, 0)
                    else covers.chunked(2).forEach { pair ->
                        Row(Modifier.weight(1f)) {
                            pair.forEach { Cover(it, Modifier.weight(1f).fillMaxHeight(), 120, 0) }
                        }
                    }
                }
            }
            androidx.compose.animation.Crossfade(tracks, label = "Remix") { preview ->
                Column {
                    preview.take(3).forEach { song ->
                        Row(Modifier.fillMaxWidth().clickable { u.play(preview, song) }.padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Cover(song, Modifier.size(36.dp), 110, 8)
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Line(song.title, bold = true)
                                Line(song.artist, color = Muted)
                            }
                            Glyph("play", null, Modifier.size(18.dp), Paper)
                        }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PlayerButton({ u.playOrdered(tracks) }, shape = Round) { Text("Play") }
                TextButton({
                    u.station = tracks.map { it.id }
                    u.nav(Page("Station", label = mode))
                }) { Text("View & edit") }
                TextButton({ u.queue(tracks, true) }) { Text("Play next", color = Paper) }

            }
        }
    }
}
