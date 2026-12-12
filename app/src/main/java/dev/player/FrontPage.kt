package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable
fun WelcomeLibrary(u: Ui, progress: String) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(LocalPanel.current)
            .padding(28.dp), contentAlignment = Alignment.Center) {
            RecordCover(null, Modifier.widthIn(max = 300.dp).fillMaxWidth())
        }
        Heading("Bring your music in")
        Hint("Choose a folder on your phone or SD card. Player reads your tracks and artwork directly from it.")
        if (progress.isBlank()) {
            Button({ u.pickFolder() }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Glyph("folder", null, Modifier.size(20.dp), Ink)
                Spacer(Modifier.width(10.dp))
                Text("Choose music folder")
            }
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Hint(progress)
        }
    }
}

@Composable
fun QuickPlay(u: Ui, local: List<Song>) {
    val available = remember(local) { local.filter { it.available && it.uri.isNotBlank() } }
    if (available.isEmpty()) {
        TextButton({ u.nav(Page("Settings")) }) { Text("Reconnect music folders") }
        return
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ u.playOrdered(available.shuffled()) }) {
            Glyph("shuffle", null, Modifier.size(18.dp), Ink)
            Spacer(Modifier.width(8.dp))
            Text("Shuffle all")
        }
        FilledTonalButton({ u.openGroup("Favorites", "", "Liked songs") }) {
            Glyph("heart", null, Modifier.size(17.dp), LocalAccent.current)
            Spacer(Modifier.width(8.dp))
            Text("Liked")
        }
        FilledTonalButton({ u.mixPage("Daily mix") }) { Text("Daily mix") }
        FilledTonalButton({ u.nav(Page("Mix Builder")) }) { Text("Build a mix") }
    }
}

@Composable
fun RecordCover(song: Song?, modifier: Modifier) {
    val accent = LocalAccent.current
    Box(modifier.aspectRatio(1.42f)) {
        Canvas(Modifier.align(Alignment.CenterEnd).fillMaxHeight(.96f).aspectRatio(1f)) {
            val r = size.minDimension / 2
            drawCircle(Color(0xff08090c), r)
            for (i in 13..31) {
                drawCircle(if (i % 4 == 0) Color(0xff393a40) else Color(0xff23252a),
                    r * i / 32, style = Stroke(width = r * .009f))
            }
            drawCircle(accent, r * .35f)
            drawCircle(Ink, r * .045f)
        }
        Cover(song, Modifier.fillMaxHeight().aspectRatio(1f), 620, 6)
    }
}

@Composable
fun StationPage(u: Ui) {
    val tracks = u.station.mapNotNull(u::find).filter { it.available }
    if (tracks.isEmpty()) {
        Hint("This station has no available songs. Go back to choose another mix.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 18.dp)) {
        item {
            Heading(u.page.label)
            Line("${tracks.size} tracks · ${stamp(tracks.sumOf { it.duration })}", color = Muted)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                Button({ u.playOrdered(tracks) }) { Text("Play") }
                TextButton({ u.queue(tracks, true) }) { Text("Play next") }
                TextButton({
                    u.ask("Save playlist", u.page.label) { name ->
                        val id = u.lib.playlist(name, tracks.map { it.id })
                        u.say("Playlist saved", "Open") { u.openGroup("Playlist", id, name) }
                    }
                }) { Text("Save playlist") }
            }
        }
        items(tracks, key = { it.id }) { song ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { SongRow(u, song, tracks) }
                if (tracks.size > 1) IconButton({
                    val before = u.station
                    u.station = before - song.id
                    u.say("Removed from station", "Undo") { u.station = before }
                }) { Text("−", color = Muted, fontSize = 25.sp, modifier = Modifier
                    .semantics { contentDescription = "Remove " + song.title }) }
            }
        }
    }
}
