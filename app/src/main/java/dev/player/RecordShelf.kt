package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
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
        Text("Record shelf", Modifier.weight(1f), fontFamily = DisplayFace, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Paper)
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
    val album = albums[pager.currentPage.coerceIn(albums.indices)]
    val first = album.first()
    val ordered = remember(album) { album.sortedWith(compareBy({ it.disc }, { it.track }, { it.title })) }
    Box(Modifier.fillMaxWidth().heightIn(max = 284.dp).aspectRatio(1.62f)) {
        if (albums.size == 1) Canvas(Modifier.matchParentSize()) {
            val r = size.height * .48f
            repeat(28) { i ->
                drawCircle(Edge, r * (1f + i * .018f), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val side = minOf(maxHeight, maxWidth * .63f)
            HorizontalPager(pager, Modifier.fillMaxSize(), pageSpacing = 12.dp,
                contentPadding = PaddingValues(horizontal = (maxWidth - side) / 2),
                key = { albums[it].first().albumKey }) { index ->
                val group = albums[index]
                val record = group.firstOrNull { it.art.isNotBlank() } ?: group.first()
                Box(Modifier.size(side).graphicsLayer {
                    val delta = ((pager.currentPage - index) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                    cameraDistance = 12f * density
                    rotationY = delta * 36f
                    scaleX = 1f - kotlin.math.abs(delta) * .22f
                    scaleY = scaleX
                    alpha = 1f - kotlin.math.abs(delta) * .42f
                }.shadow(10.dp, RoundedCornerShape(9.dp)).border(1.dp, Paper.copy(alpha = .26f), RoundedCornerShape(9.dp))
                    .semantics { contentDescription = record.album }
                    .clickable { u.openGroup("Albums", record.albumKey, record.album) }) {
                    Cover(record, Modifier.fillMaxSize(), 650, 9)
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable { u.openGroup("Albums", first.albumKey, first.album) }) {
            Text(first.album, fontFamily = DisplayFace, fontWeight = FontWeight.Bold, fontSize = 23.sp,
                lineHeight = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Line(first.albumArtist.ifBlank { first.artist }.ifBlank { "Unknown artist" }, color = Muted)
        }
        Tool("queue", "Queue album", { u.queue(ordered) })
        IconButton({ u.playOrdered(ordered) }, Modifier.background(LocalAccent.current, CircleShape)) {
            Glyph("play", "Play album", Modifier.size(27.dp), Ink)
        }
    }
    if (albums.size > 1) {
        val accent = LocalAccent.current
        Canvas(Modifier.fillMaxWidth().padding(top = 12.dp).height(3.dp)) {
            drawRect(Edge)
            val w = maxOf(size.width / albums.size, 14.dp.toPx())
            val p = ((pager.currentPage + pager.currentPageOffsetFraction) / (albums.size - 1)).coerceIn(0f,1f)
            drawRect(accent, androidx.compose.ui.geometry.Offset((size.width-w)*p,0f), androidx.compose.ui.geometry.Size(w,size.height))
        }
    }
}

@Composable
fun BrowseTile(title: String, modifier: Modifier, color: Color, open: () -> Unit) {
    val variant = listOf("Albums", "Artists", "Genres", "Folders").indexOf(title).coerceAtLeast(0)
    Box(modifier.height(123.dp).consoleSurface().clickable(onClick = open)) {
        val icon = listOf("disk","artist","lists","folder")[variant]
        Box(Modifier.align(Alignment.BottomEnd).offset(9.dp, 14.dp).graphicsLayer { rotationZ = -14f }
            .size(92.dp).background(color, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
            Glyph(icon, null, Modifier.size(55.dp), Ink)
        }
        Text(title, Modifier.padding(13.dp), fontFamily = DisplayFace, fontWeight = FontWeight.Bold,
            fontSize = 18.sp, color = Paper)
    }
}
