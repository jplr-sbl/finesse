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
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(LocalAccent.current)
            .padding(28.dp), contentAlignment = Alignment.Center) {
            RecordCover(Modifier.widthIn(max = 300.dp).fillMaxWidth())
        }
        Heading("Your music, on this device")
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val actions = listOf<Pair<String, () -> Unit>>(
            "Shuffle" to { u.playOrdered(available.shuffled()) },
            "Liked" to { u.openGroup("Favorites", "", "Liked songs") },
            "Mixes" to { u.nav(Page("Mix Builder")) },
            "History" to { u.openGroup("Recently played", "", "Recently played") }
        )
        val icons = listOf("shuffle", "heart", "settings", "history")
        val colors = listOf(LocalAccent.current, Color(0xffffb6cb), Color(0xffbef4cc), Color(0xffb3dfff))
        actions.forEachIndexed { index, (name, action) ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(LocalPanel.current)
                .clickable(onClick = action).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Glyph(icons[index], null, Modifier.size(23.dp), colors[index])
                Spacer(Modifier.height(4.dp))
                Text(name, fontSize = 12.sp, color = Paper, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun RecordCover(modifier: Modifier) {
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
        Box(Modifier.fillMaxHeight().aspectRatio(1f).graphicsLayer { rotationZ = -6f }
            .clip(RoundedCornerShape(12.dp)).background(Ink), contentAlignment = Alignment.Center) {
            PulseBars(true, accent, Modifier.fillMaxSize(.6f))
        }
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
            Line("${trackCount(tracks.size)} · ${stamp(tracks.sumOf { it.duration })}", color = Muted)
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
