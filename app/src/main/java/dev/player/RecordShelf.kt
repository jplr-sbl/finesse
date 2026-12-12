package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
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
    val pager = rememberPagerState { albums.size }
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Record shelf", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Paper)
        TextButton({ u.menu("Record shelf") {
            listOf("Recently added", "Heavy rotation", "Unplayed").forEach { choice ->
                Action(choice, {
                    mode = choice
                    u.dialog = null
                    scope.launch { if (pager.pageCount > 0) pager.scrollToPage(0) }
                })
            }
            Action("All albums", { u.group = "Albums"; u.tab("Library") })
        } }) {
            Text(if (mode == "Recently added") "Latest" else mode)
            Glyph("down", null, Modifier.size(18.dp), LocalAccent.current)
        }
    }
    if (albums.isEmpty()) {
        Hint(if (mode == "Heavy rotation") "Play a few songs to build your rotation."
            else "No albums in this view. Choose another shelf above.")
        return
    }
    HorizontalPager(pager, Modifier.fillMaxWidth(), pageSpacing = 12.dp, key = { albums[it].first().albumKey }) { index ->
        val album = albums[index]
        val record = album.firstOrNull { it.art.isNotBlank() } ?: album.first()
        val tone = listOf(LocalAccent.current, Color(0xffb0ebce), Color(0xffffb5a5), Color(0xffacd8ff))[index % 4]
        val open = { u.openGroup("Albums", record.albumKey, record.album) }
        BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(tone).clickable(onClick = open).semantics { contentDescription = record.album }) {
            val cover = (maxWidth * .48f).coerceAtMost(232.dp)
            Canvas(Modifier.matchParentSize()) {
                val origin = androidx.compose.ui.geometry.Offset(size.width * .94f, size.height * .26f)
                repeat(20) { ring ->
                    drawCircle(Ink.copy(alpha = .38f), size.width * (.15f + ring * .021f), origin,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
            }
            Box(Modifier.align(Alignment.CenterEnd).offset(x = 14.dp).size(cover).graphicsLayer {
                val offset = (pager.currentPage - index) + pager.currentPageOffsetFraction
                rotationZ = 10f + offset * 13f
                translationX = offset * size.width * .26f
            }.shadow(14.dp, RoundedCornerShape(10.dp))) {
                Cover(record, Modifier.fillMaxSize(), 600, 10)
            }
            Column(Modifier.width(maxWidth * .55f).heightIn(min = cover + 34.dp).padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(record.album, color = Ink, fontWeight = FontWeight.Black, fontSize = 26.sp,
                        lineHeight = 26.sp, letterSpacing = (-1).sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(record.albumArtist.ifBlank { record.artist }.ifBlank { "Unknown artist" },
                        color = Ink, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ u.playOrdered(album.sortedWith(compareBy({it.disc},{it.track},{it.title}))) },
                        Modifier.background(Ink, CircleShape)) { Glyph("play", "Play album", Modifier.size(26.dp), tone) }
                    Tool("queue", "Queue album", { u.queue(album.sortedWith(compareBy({it.disc},{it.track},{it.title}))) }, Ink)
                }
            }
        }
    }
    if (albums.size > 1) Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
        repeat(albums.size) { index ->
            val active = pager.currentPage == index
            val length by animateDpAsState(if (active) 22.dp else 5.dp, label = "Album position")
            Box(Modifier.padding(horizontal = 2.dp).width(length).height(4.dp)
                .background(if (active) LocalAccent.current else LocalPanel.current, CircleShape))
        }
    }
}

@Composable
fun BrowseTile(title: String, song: Song?, modifier: Modifier, color: Color, open: () -> Unit) {
    Box(modifier.height(126.dp).clip(RoundedCornerShape(20.dp)).background(color).clickable(onClick = open)) {
        Canvas(Modifier.matchParentSize()) {
            repeat(9) { i ->
                drawCircle(Ink.copy(alpha = .48f), (20 + 6 * i).dp.toPx(),
                    androidx.compose.ui.geometry.Offset(size.width * .82f, size.height),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx()))
            }
        }
        val icon = when (title) { "Albums" -> "disk"; "Artists" -> "artist"; "Genres" -> "lists"; else -> "folder" }
        Glyph(icon, null, Modifier.align(Alignment.BottomStart).padding(14.dp).size(26.dp), Ink)
        if (song != null) Cover(song, Modifier.align(Alignment.BottomEnd).offset(8.dp, 19.dp)
            .size(78.dp).graphicsLayer { rotationZ = -14f }, 200, 8)
        Text(title, Modifier.padding(14.dp), fontWeight = FontWeight.Bold, fontSize = 19.sp, color = Ink)
    }
}
