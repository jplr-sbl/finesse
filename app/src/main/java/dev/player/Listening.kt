package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.collect
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

@Composable
fun NowPlayingArtwork(u: Ui) {
    val s = u.current
    val player = u.p
    if (s == null || player == null) {
        Hint("Play a song from your library to open Now Playing.")
        return
    }
    val tick = u.ticker
    val theme = u.c.optString("theme", "Sleeve")
    val studio = theme == "Studio"
    var drag by remember(s.id) { mutableStateOf<Float?>(null) }
    val duration = player.duration.coerceAtLeast(0)
    val position = player.currentPosition.coerceAtLeast(0)
    val height = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val maxArt = minOf(u.c.optInt("artSize", 420), (height - 426).coerceAtLeast(164))
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(if (studio) 4.dp else 6.dp),
    ) {
        val controlsFirst=u.c.str("controlPlacement")=="Above artwork"
        val artwork:@Composable ()->Unit = {
            SleeveStage(u, s, if (studio) (maxArt * .75f).toInt() else maxArt, player.isPlaying,
                drag ?: (position.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f))
        }
        if(!controlsFirst) artwork()
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.title,fontFamily=DisplayFace,color=Paper,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,fontSize=28.sp,lineHeight=31.sp,letterSpacing=(-1).sp,fontWeight=FontWeight.Black)
                Text(
                    s.artist.ifBlank { "Unknown artist" },
                    Modifier.clickable {
                        u.openGroup("Artists", s.artist, s.artist.ifBlank { "Unknown artist" })
                    },
                    color = Paper,
                    fontSize = 16.sp, maxLines = 1,
                )
                Text(
                    s.album.ifBlank { "Unknown album" },
                    Modifier.clickable {
                        u.openGroup("Albums", s.albumKey, s.album.ifBlank { "Unknown album" })
                    },
                    color = Muted,
                    fontSize = 13.sp, maxLines = 1,
                )
            }
            LibraryHeart(u, s)
        }
        Column {
            SeekWithWaveform(
                s,drag ?: (position.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f),
                enabled = duration > 0,
                wave=u.c.optBoolean("seekWaveform",true),
                change={ drag = it },
                finish = {
                    drag?.let { player.seekTo((it * duration).toLong()) }
                    drag = null
                },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Caps(stamp(drag?.let { (it * duration).toLong() } ?: position))
                Caps("−" + stamp(duration - (drag?.let { (it * duration).toLong() } ?: position)))
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Tool(
                "shuffle",
                "Toggle shuffle",
                { player.shuffleModeEnabled = !player.shuffleModeEnabled },
                if (player.shuffleModeEnabled) LocalAccent.current else Muted,
            )
            Tool("prev", "Previous track", { player.seekToPrevious() })
            BigPlay(player.isPlaying, { u.pause() }, if (studio) 54 else 64)
            Tool("next", "Next track", { player.seekToNextMediaItem() })
            Box {
                Tool(
                    "repeat",
                    "Change repeat mode",
                    { player.repeatMode = (player.repeatMode + 1) % 3 },
                    if (player.repeatMode != 0) LocalAccent.current else Muted,
                )
                if (player.repeatMode == 1)
                    Text(
                        "1",
                        Modifier.align(Alignment.Center),
                        fontSize = 9.sp,
                        color = LocalAccent.current,
                    )
            }
        }
        val next = player.nextMediaItemIndex
        if (next in 0 until player.mediaItemCount) {
            val upcoming = player.getMediaItemAt(next)
            Row(Modifier.fillMaxWidth().background(LocalPanel.current, Round)
                .clickable { u.nav(Page("Queue")) }.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Cover(u.find(upcoming.mediaId), Modifier.size(44.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Caps("Up next", color = LocalAccent.current)
                    Line(upcoming.mediaMetadata.title?.toString().orEmpty(), bold = true)
                }
                Tool("next", "Skip to next song", { player.seekToNextMediaItem() })
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val buttons =
                u.c.arr("shortcuts").strings().ifEmpty { listOf("Playlist", "Details", "Tools") }
            buttons.forEach { label ->
                FilledTonalButton({
                    when (label) {
                        "Queue" -> u.nav(Page("Queue"))
                        "Lyrics" -> u.lyrics(s)
                        "Tools" -> u.audioTools()
                        "Details" -> u.trackDetails(s)
                        "Playlist" -> u.chooseList(listOf(s.id))
                    }
                }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                    Text(if(label=="Playlist") "+ Playlist" else label, fontSize = 13.sp)
                }
            }

        }
        Row {
            val jump=u.c.optInt("jumpSeconds",15)
            TextButton({u.jump(-jump)}){Text("−${jump}s")}
            TextButton({u.jump(jump)}){Text("+${jump}s")}
            TextButton({u.bookmarks(s)}){Text("Bookmarks")}
        }
        if(controlsFirst) artwork()
        Spacer(Modifier.height(10.dp))
        }
    }
}

fun Ui.lyrics(s: Song) {
    menu("Lyrics") { LyricsContent(this,s) }
}

@Composable
fun LyricsContent(u: Ui,s: Song, fullPage: Boolean = false) {
    var words by remember(s.id, s.lyrics) { mutableStateOf(s.lyrics) }
    LaunchedEffect(s.id, s.lrc, s.lyrics) {
        if (s.lrc.isNotEmpty())
            words =
                withContext(Dispatchers.IO) {
                    runCatching { u.lib.text(s.lrc) }.getOrDefault("").ifBlank { s.lyrics }
                }
    }
    val lines = remember(words) { timedLyrics(words) }
    val tick = u.ticker
    if (lines.isEmpty()) {
        val message = words.ifBlank {
            "No lyrics found. Place a .lrc file beside the song with the same filename, then rescan."
        }
        if (fullPage) Column(Modifier.verticalScroll(rememberScrollState())) { Hint(message) }
        else Hint(message)
        return
    }
    val at = u.p?.currentPosition ?: 0
    val offset = u.c.obj("lyricOffsets").optInt(s.id)
    fun shift(delta: Int) {
        u.lib.edit { cfg ->
            cfg.put("lyricOffsets", cfg.obj("lyricOffsets").put(s.id, (offset + delta).coerceIn(-10000, 10000)))
        }
    }
    val active = lines.indexOfLast { it.at + offset <= at }
    val state = rememberLazyListState()
    var following by rememberSaveable(s.id) { mutableStateOf(true) }
    if (fullPage) {
        LaunchedEffect(state) {
            state.interactionSource.interactions.collect {
                if (it is DragInteraction.Start) following = false
            }
        }
        LaunchedEffect(s.id, active, following) {
            if (following && active >= 0) state.animateScrollToItem((active - 1).coerceAtLeast(0))
        }
    }
    val lyricRow: @Composable (Int, Lyric) -> Unit = { i, line ->
        val lineColor by androidx.compose.animation.animateColorAsState(
            if (i == active) LocalAccent.current else Muted.copy(alpha = if (i < active) .65f else 1f),
            label = "Lyric focus")
        Text(
            line.words.ifBlank { "♪" },
            Modifier.fillMaxWidth().clickable {
                u.p?.seekTo((line.at + offset).coerceAtLeast(0L))
                following = true
            }.padding(vertical = 8.dp),
            color = lineColor,
            fontWeight = if (i == active) FontWeight.Black else FontWeight.Bold,
            fontSize = if (i == active) 27.sp else 23.sp,
            lineHeight = 32.sp
        )
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ shift(-250) }) { Text("Earlier") }
            Text("${offset} ms")
            TextButton({ shift(250) }) { Text("Later") }
            if (fullPage && !following) TextButton({ following = true }) { Text("Follow") }
        }
        if (fullPage) {
            LazyColumn(state = state, contentPadding = PaddingValues(bottom = 64.dp)) {
                itemsIndexed(lines) { i, line -> lyricRow(i, line) }
            }
        } else lines.forEachIndexed { i, line -> lyricRow(i, line) }
    }
}

fun Ui.audioTools() {
    val svc = service ?: return
    val player = svc.player
    menu("Playback tools") {
        val tick = ticker
        Caps("Playback speed")
        Pills(
            listOf("0.75", "1.0", "1.25", "1.5", "2.0"),
            player.playbackParameters.speed.toString(),
        ) {
            player.setPlaybackSpeed(it.toFloat())
        }
        Caps("Sleep timer")
        if (svc.sleepAt > 0) Hint("Stops in " + stamp(svc.sleepAt - System.currentTimeMillis()))
        Pills(
            listOf("Off", "15 min", "30 min", "60 min", "Finish track"),
            if (svc.finishTrack) "Finish track" else if (svc.sleepAt == 0L) "Off" else "",
        ) { v ->
            svc.finishTrack = v == "Finish track"
            svc.sleepAt =
                v.substringBefore(' ').toLongOrNull()?.let {
                    System.currentTimeMillis() + it * 60000
                } ?: 0L
        }
        Caps("A–B loop")
        Hint(
            "A " +
                (if (svc.a >= 0) stamp(svc.a) else "—") +
                "    B " +
                (if (svc.b >= 0) stamp(svc.b) else "—")
        )
        Row {
            TextButton({
                svc.a = player.currentPosition
                svc.b = -1
            }) {
                Text("Set A")
            }
            TextButton({
                if (svc.a >= 0 && player.currentPosition > svc.a) svc.b = player.currentPosition
                else say("Set A before B")
            }) {
                Text("Set B")
            }
            TextButton({
                svc.a = -1
                svc.b = -1
            }) {
                Text("Clear")
            }
        }
        Action("Equalizer", { equalizer() })
    }
}

fun Ui.equalizer() {
    val svc = service ?: return
    svc.equalize()
    menu("Equalizer") {
        val eq = svc.eq
        if (eq == null)
            Hint("This audio output has no available equalizer. Try again while a song is playing.")
        else {
            Toggle("Enable equalizer", c.optBoolean("eqEnabled")) {
                lib.set("eqEnabled", it)
                runCatching { eq.enabled = it }
            }
            val names = (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }
            Pills(
                listOf("Custom") + names,
                names.getOrNull(c.optInt("eqPreset", -1)) ?: "Custom",
            ) { v ->
                lib.set("eqPreset", names.indexOf(v))
                svc.equalize()
            }
            for (i in 0 until eq.numberOfBands) {
                val band = i.toShort()
                val range = eq.bandLevelRange
                var v by remember(eq, i) { mutableFloatStateOf(eq.getBandLevel(band).toFloat()) }
                Caps("${eq.getCenterFreq(band)/1000} Hz    ${(v/100).toInt()} dB")
                Slider(
                    v,
                    {
                        v = it
                        runCatching { eq.setBandLevel(band, it.toInt().toShort()) }
                    },
                    valueRange = range[0].toFloat()..range[1].toFloat(),
                    onValueChangeFinished = {
                        lib.set("eqPreset", -1)
                        lib.mapSet("bands", "$i", v.toInt())
                    },
                )
            }
        }
    }
}

@Composable
fun QueueScreen(u: Ui) {
    val player = u.p ?: return
    val tick = u.ticker
    val count = player.mediaItemCount
    val timeline = player.currentTimeline
    val items = remember(timeline) { (0 until count).map { player.getMediaItemAt(it) } }
    val currentIndex = player.currentMediaItemIndex
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(items, query) {
        val words = fold(query).split(" ").filter(String::isNotEmpty)
        items.indices.filter { index ->
            val meta = items[index].mediaMetadata
            words.isEmpty() || fold("${meta.title} ${meta.artist} ${meta.albumTitle}").let { tags ->
                words.all { it in tags }
            }
        }
    }
    fun clear() {
        val resume = player.playWhenReady
        val old = items
        val start = player.currentMediaItemIndex
        val pos = player.currentPosition
        player.clearMediaItems()
        u.say("Queue cleared", "Undo") {
            if (old.isNotEmpty()) {
                player.setMediaItems(old, start.coerceIn(old.indices), pos)
                player.prepare()
                player.playWhenReady = resume
            }
        }
    }
    LazyColumn(state = listState) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Heading("Up next", Modifier.weight(1f))
                Tool("lists", "Saved queues", { u.savedQueues() })
                Tool("more", "Queue options", {
                    u.menu("Queue options") {
                        u.service?.let { svc ->
                            Toggle("Autoplay", svc.sessionAutoplay) { svc.sessionAutoplay = it }
                        }
                        if (count > 0) {
                            Action("Save as playlist", {
                                u.ask("Save queue as playlist") { name -> u.lib.playlist(name, items.map { it.mediaId }) }
                            })
                            Action("Clear queue", { u.dialog = null; clear() })
                        }
                    }
                })
            }
            if (currentIndex in items.indices) {
                val now = items[currentIndex]
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).background(LocalPanel.current, Round)
                    .clickable {
                        query = ""
                        scope.launch { withFrameNanos { }; listState.scrollToItem(currentIndex + 2) }
                    }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(u.find(now.mediaId), Modifier.size(54.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Caps(if (player.isPlaying) "Playing" else "Paused", color = LocalAccent.current)
                        Line(now.mediaMetadata.title?.toString().orEmpty(), bold = true)
                        Line(if (player.shuffleModeEnabled) "Shuffle · ${trackCount(count)}"
                            else trackCount(count - currentIndex - 1) + " remaining", color = Muted)
                    }
                    BigPlay(player.isPlaying, { u.pause() }, 46)
                }
                items.getOrNull(player.nextMediaItemIndex)?.mediaMetadata?.title?.let {
                    Line("Next  ·  $it", Modifier.padding(bottom = 12.dp), Muted)
                }
            } else Hint("Play a song or load a saved queue.")
        }
        item {
            if (count > 1 || query.isNotEmpty()) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                    singleLine = true, shape = Round, placeholder = { Text("Find in queue") },
                    leadingIcon = { Glyph("search", null, Modifier.size(20.dp), Muted) },
                    trailingIcon = { if (query.isNotEmpty()) TextButton({ query = "" }) { Text("Clear") } })
                if (matches.isEmpty()) Hint("No queued songs match.")
            }
        }
        items(matches) { index ->
            val item = items[index]
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var distance by remember { mutableFloatStateOf(0f) }
                Box(
                    Modifier.size(38.dp).pointerInput(index, count, query) {
                        if (query.isNotBlank()) return@pointerInput
                        detectDragGesturesAfterLongPress(
                            onDragStart = { distance = 0f },
                            onDragEnd = {
                                val target =
                                    (index + (distance / 55.dp.toPx()).toInt()).coerceIn(
                                        0,
                                        count - 1,
                                    )
                                if (target != index) player.moveMediaItem(index, target)
                            },
                        ) { change, delta ->
                            change.consume()
                            distance += delta.y
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (query.isBlank()) Glyph("library", "Hold and drag to reorder", Modifier.size(16.dp), Muted)
                    else Text((index + 1).toString(), color = Muted, fontSize = 12.sp)
                }
                val s = u.find(item.mediaId)
                Cover(s, Modifier.size(40.dp))
                Column(
                    Modifier.weight(1f)
                        .clickable {
                            player.seekTo(index, 0)
                            player.prepare()
                            player.play()
                        }
                        .padding(horizontal = 8.dp)
                ) {
                    Line(
                        item.mediaMetadata.title.toString(),
                        color =
                            if (player.currentMediaItemIndex == index) LocalAccent.current
                            else Paper,
                        bold = true,
                    )
                    Line(item.mediaMetadata.artist?.toString().orEmpty(), color = Muted)
                }
                Tool(
                    "more",
                    "Queue item options",
                    {
                        u.menu("Queue item") {
                            if (index > 0)
                                Action(
                                    "Move up",
                                    {
                                        player.moveMediaItem(index, index - 1)
                                        u.dialog = null
                                    },
                                )
                            if (index < count - 1)
                                Action(
                                    "Move down",
                                    {
                                        player.moveMediaItem(index, index + 1)
                                        u.dialog = null
                                    },
                                )
                            Action(
                                "Remove",
                                {
                                    player.removeMediaItem(index)
                                    u.dialog = null
                                    u.say("Removed from queue", "Undo") {
                                        player.addMediaItem(
                                            index.coerceAtMost(player.mediaItemCount),
                                            item,
                                        )
                                    }
                                },
                            )
                        }
                    },
                )
            }
        }
    }
}
