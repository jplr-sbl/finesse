package dev.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

private const val ALL = "All time"
private fun startsLabel(count: Long) = if (count == 1L) "1 start" else "$count starts"
private val monthFormat = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

fun listeningTime(ms: Long): String {
    val minutes = ms / 60000
    return when {
        minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
        minutes > 0 -> "${minutes}m"
        ms >= 1000 -> "${ms / 1000}s"
        ms > 0 -> "<1s"
        else -> "0m"
    }
}

data class ListeningRow(val id: String, val song: Song?, val ms: Long, val starts: Long, val gap: Long)
data class ListeningReport(val monthly: Map<YearMonth, Long>, val rows: List<ListeningRow>)

fun listeningReport(months: JSONObject, period: String, songs: Map<String, Song>): ListeningReport {
    val totals = mutableMapOf<YearMonth, Long>()
    val tracks = mutableMapOf<String, ListeningRow>()
    months.keys().forEach { key ->
        val month = runCatching { YearMonth.parse(key) }.getOrNull() ?: return@forEach
        val entries = months.obj(key)
        var total = 0L
        entries.keys().forEach track@{ id ->
            val row = entries.optJSONObject(id) ?: return@track
            val ms = row.optLong("ms").coerceAtLeast(0)
            total += ms
            if (period != ALL && period != key) return@track
            val old = tracks[id]
            tracks[id] = ListeningRow(id, songs[id], (old?.ms ?: 0L) + ms,
                (old?.starts ?: 0L) + row.optLong("starts").coerceAtLeast(0),
                maxOf(old?.gap ?: 0L, row.optLong("gap")))
        }
        totals[month] = total
    }
    return ListeningReport(totals, tracks.values.filter { it.ms > 0 }.sortedByDescending { it.ms })
}

private data class Ranking(val label: String, val rows: List<ListeningRow>) {
    val ms = rows.sumOf { it.ms }
    val starts = rows.sumOf { it.starts }
}

private fun rankings(rows: List<ListeningRow>, type: String, byTime: Boolean): List<Ranking> {
    val groups = rows.groupBy { row ->
        when (type) {
            "Artists" -> row.song?.artist?.trim().orEmpty().lowercase(Locale.ROOT)
            "Albums" -> row.song?.albumKey?.lowercase(Locale.ROOT).orEmpty()
            else -> row.id
        }
    }
    return groups.values.map { group ->
        val song = group.first().song
        val label = when (type) {
            "Artists" -> song?.artist.orEmpty().ifBlank { "Unknown artist" }
            "Albums" -> song?.album.orEmpty().ifBlank { "Unknown album" }
            else -> song?.title.orEmpty().ifBlank { "Unavailable track" }
        }
        Ranking(label, group)
    }.sortedWith(compareByDescending<Ranking> { if (byTime) it.ms else it.starts }.thenByDescending { it.ms })
}

@Composable
private fun Trend(report: ListeningReport, end: YearMonth, selected: String, select: (String) -> Unit) {
    val months = (5 downTo 0).map { end.minusMonths(it.toLong()) }
    val maximum = months.maxOf { report.monthly[it] ?: 0L }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        months.forEach { month ->
            val ms = report.monthly[month] ?: 0L
            val fill by animateFloatAsState(ms.toFloat() / maximum, label = "Listening time")
            val active = selected == month.toString()
            Column(Modifier.weight(1f).clip(Round).clickable(enabled = ms > 0) { select(month.toString()) }
                .semantics { contentDescription = "${month.format(monthFormat)}, ${listeningTime(ms)}" },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth(.74f).height(62.dp), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().height((fill * 60f).coerceAtLeast(3f).dp)
                        .background(when {
                            ms == 0L -> Muted.copy(alpha = .25f)
                            active -> LocalAccent.current
                            else -> Color(0xffa5dfce)
                        }, RoundedCornerShape(7.dp)))
                }
                Text(month.format(shortMonth), Modifier.padding(vertical = 6.dp), color = if (active) Paper else Muted,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun Stats(u: Ui) {
    val current = YearMonth.now()
    var period by rememberSaveable { mutableStateOf(current.toString()) }
    var type by rememberSaveable { mutableStateOf("Artists") }
    var chartOpen by rememberSaveable { mutableStateOf(false) }
    var byTime by rememberSaveable { mutableStateOf(true) }
    val end = if (period == ALL) current else YearMonth.parse(period)
    val label = if (period == ALL) ALL else end.format(monthFormat)
    val library = remember(u.library) { u.library.associateBy { it.id } }
    val report = remember(u.c, library, period) { listeningReport(u.c.obj("months"), period, library) }
    val rows = report.rows
    val total = rows.sumOf { it.ms }
    val artists = remember(rows) { rows.mapNotNull { it.song?.artist?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank) }.distinct().size }
    val playable = rows.mapNotNull { it.song }.filter { it.available && it.uri.isNotBlank() && !it.online }
    val ranks = remember(rows, type, byTime) { rankings(rows, type, byTime) }
    val months = (report.monthly.keys + current).sortedDescending()
    val topMonth = report.monthly.filterValues { it > 0 }.maxByOrNull { it.value }
    val comparison = if (period == ALL) {
        topMonth?.let { "Peak month · ${it.key.format(monthFormat)} · ${listeningTime(it.value)}" }
    } else {
        report.monthly[end.minusMonths(1)]?.takeIf { it > 0 }?.let { prior ->
            "Previous month · ${listeningTime(prior)}"
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(period) { list.scrollToItem(0) }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ u.menu("Choose month") {
                months.forEach { month ->
                    Action(month.format(monthFormat), { period = month.toString(); u.dialog = null },
                        listeningTime(report.monthly[month] ?: 0L))
                }
            } }) {
                Text(if (period == ALL) "By month" else label, color = if (period == ALL) Muted else LocalAccent.current)
                Glyph("down", null, Modifier.size(18.dp), LocalAccent.current)
            }
            TextButton({ period = ALL }) { Text(ALL, color = if (period == ALL) LocalAccent.current else Muted) }
            Spacer(Modifier.weight(1f))
            if (rows.isNotEmpty()) Tool("more", "Stats options", {
                u.menu("Stats options") {
                    Action("Share recap card", {
                        u.dialog = null
                        u.shareRecap(label, listeningTime(total), rows.maxBy { it.starts }.song?.title ?: "Unavailable track",
                            rankings(rows, "Artists", true).map { it.label })
                    })
                    if (playable.isNotEmpty()) Action("Save top tracks", {
                        u.ask("Playlist name", "Top tracks · $label") { name ->
                            val id = u.lib.playlist(name, playable.take(50).map { it.id })
                            u.say("Playlist saved", "Open") { u.openGroup("Playlist", id, name) }
                        }
                    }, "Up to 50 local songs by listening time")
                    rows.maxByOrNull { it.gap }?.takeIf { it.gap >= 604800000L }?.song?.let { song ->
                        Action("Biggest rediscovery", { u.songMenu(song) }, song.title)
                    }
                }
            })
        }
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(5.dp),
            contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Column(Modifier.fillMaxWidth().consoleSurface().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Caps("Time listened · $label", color = Paper)
                    Text(listeningTime(total), fontFamily = DisplayFace, color = LocalAccent.current, fontSize = 36.sp, lineHeight = 40.sp,
                        letterSpacing = (-1.5).sp, fontWeight = FontWeight.Black)
                    Text(listOf(if (artists == 1) "1 artist" else "$artists artists", trackCount(rows.size),
                        startsLabel(rows.sumOf { it.starts })).joinToString("  ·  "), color = Paper, fontSize = 14.sp)
                    if (comparison != null) Text(comparison, color = Paper, fontSize = 12.sp)
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ chartOpen = !chartOpen }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                        Text("Monthly trend", color = Paper)
                        Glyph(if (chartOpen) "up" else "down", null, Modifier.size(20.dp), Muted)
                    }
                    if (playable.isNotEmpty()) TextButton({ u.playOrdered(playable.take(50)) }) { Text(if (playable.size >= 50) "Play top 50" else "Play top tracks") }
                }
                if (chartOpen) {
                    Column {
                        Trend(report, end, period) { period = it }
                        val peak = report.monthly.filterKeys { it <= end && it > end.minusMonths(6) }.maxByOrNull { it.value }
                        if (peak != null && peak.value > 0) {
                            Hint("Busiest month in view · ${peak.key.format(monthFormat)} · ${listeningTime(peak.value)}")
                        }
                    }
                }
            }
            if (rows.isEmpty()) item {
                Hint("No listening time recorded for $label. Play a track or select another period. Time updates every 30 seconds and when you pause.")
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Heading("Top ${type.lowercase()}", Modifier.weight(1f))
                        TextButton({ byTime = !byTime }) {
                            Text(if (byTime) "By time" else "By starts")
                            Glyph("settings", "Change ranking", Modifier.padding(start = 6.dp).size(16.dp), LocalAccent.current)
                        }
                    }
                    Pills(listOf("Artists", "Songs", "Albums"), type) { type = it }
                }
                itemsIndexed(ranks) { index, rank ->
                    val song = rank.rows.first().song
                    val share = rank.ms.toDouble() / total
                    val pct = if (share < .01) "<1%" else "%.0f%%".format(Locale.ROOT, share * 100)
                    val tracks = rank.rows.mapNotNull { it.song }.filter { it.available && !it.online }
                    Row(Modifier.fillMaxWidth().clickable {
                        if (type == "Songs" && song != null) u.songMenu(song)
                        else u.menu(rank.label) {
                            Hint("$label · ${listeningTime(rank.ms)} · $pct of your listening")
                            if (tracks.isNotEmpty()) {
                                Action("Play these tracks", { u.dialog = null; u.playOrdered(tracks) })
                                Action("Add to playlist", { u.chooseList(tracks.map { it.id }) })
                            }
                            rank.rows.take(10).forEach { entry ->
                                entry.song?.let { track -> Action(track.title, { u.songMenu(track) }, listeningTime(entry.ms)) }
                            }
                        }
                    }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((index + 1).toString(), Modifier.widthIn(min = 25.dp), color = Muted, fontSize = 13.sp)
                        Cover(song, Modifier.size(46.dp), 140, if (type == "Artists") 23 else 9)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(rank.label, Modifier.weight(1f), color = Paper, fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listeningTime(rank.ms), color = LocalAccent.current, fontSize = 13.sp)
                            }
                            Text(listOf(if (type == "Artists") trackCount(rank.rows.size) else song?.artist.orEmpty(),
                                startsLabel(rank.starts), pct).filter { it.isNotBlank() }.joinToString(" · "),
                                color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box(Modifier.fillMaxWidth().height(4.dp).background(LocalPanel.current, CircleShape)) {
                                Box(Modifier.fillMaxWidth(share.toFloat()).fillMaxHeight().background(LocalAccent.current, CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}
