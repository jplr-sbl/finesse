package dev.player

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

val PlayerTypeface = FontFamily(
    Font(R.font.dm_regular, FontWeight.Normal),
    Font(R.font.dm_bold, FontWeight.Bold)
)
val PlayerType = Typography().let { base ->
    base.copy(
        bodyLarge = base.bodyLarge.copy(fontFamily = PlayerTypeface, letterSpacing = 0.sp),
        bodyMedium = base.bodyMedium.copy(fontFamily = PlayerTypeface, letterSpacing = 0.sp),
        labelLarge = base.labelLarge.copy(fontFamily = PlayerTypeface, fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontFamily = PlayerTypeface)
    )
}

@Composable
fun PulseBars(active: Boolean, tint: Color, modifier: Modifier) {
    val phase = if (active) {
        val loop = rememberInfiniteTransition(label = "Playback")
        loop.animateFloat(0f, 6.283185f,
            infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "Level")
    } else null
    Canvas(modifier) {
        val step = size.width / 5
        repeat(5) { i ->
            val strength = phase?.let { .57f + .36f * sin(it.value * (1 + i % 3) + i * 2.4f) }
                ?: listOf(.32f,.69f,.98f,.55f,.34f)[i]
            val length = strength * size.height * .43f
            val x = (i + .5f) * step
            drawLine(tint, Offset(x, center.y-length), Offset(x, center.y+length), step*.62f, StrokeCap.Round)
        }
    }
}

@Composable
fun TouchControl(icon: String, label: String, color: Color, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .78f else 1f, spring(.52f, 580f), label = "Press")
    val tint by animateColorAsState(color, label = "Control state")
    IconButton(onClick, interactionSource = source) {
        Glyph(icon, label, Modifier.size(24.dp).scale(scale), tint)
    }
}

@Composable
fun LibraryHeart(u: Ui, song: Song) {
    val liked = song.id in u.c.arr("favorites").strings()
    val feedback = LocalHapticFeedback.current
    val size by animateFloatAsState(if (liked) 1f else .85f, spring(.32f, 420f), label = "Like")
    IconButton({
        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
        u.lib.toggle("favorites", song.id)
    }, Modifier.background(if (liked) LocalAccent.current else LocalPanel.current, CircleShape)) {
        Glyph(if (liked) "heart" else "outlineHeart", if (liked) "Unlike" else "Like",
            Modifier.size(26.dp).scale(size), if (liked) Ink else Paper)
    }
}

@Composable
fun PlayerDock(u: Ui) {
    val tabs = mainTabs.filter { it !in u.c.arr("hiddenTabs").strings() }
    val icons = mapOf("Home" to "home", "Library" to "library", "Playlists" to "lists", "Search" to "search")
    if (tabs.isEmpty()) return
    val active = tabs.indexOf(u.page.name)
    val position by animateFloatAsState(active.toFloat(), spring(.78f, 400f), label = "Tab position")
    val accent = LocalAccent.current
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Canvas(Modifier.fillMaxWidth().height(3.dp)) {
            drawLine(Edge, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
            if (active >= 0) {
                val w = size.width / tabs.size
                drawLine(accent, Offset(w * (position + .38f), 0f), Offset(w * (position + .62f), 0f), 4.dp.toPx())
            }
        }
        Row(Modifier.fillMaxWidth()) {
            tabs.forEach { title ->
                val on = u.page.name == title
                val color by animateColorAsState(if (on) accent else Muted, label = "Dock color")
                Column(Modifier.weight(1f).semantics { selected = on }
                    .clickable(role = Role.Tab) { u.tab(title) }.padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Glyph(icons.getValue(title), null, Modifier.size(22.dp), color)
                    Text(title, fontFamily = DisplayFace, fontSize = 12.sp, color = color, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun SleeveStage(u: Ui, song: Song, maxSize: Int, playing: Boolean, progress: Float) {
    var flip by rememberSaveable(song.id) { mutableStateOf(false) }
    val scopeMode = u.c.optBoolean("visualizer")
    val angle by animateFloatAsState(if (flip) 180f else 0f, tween(400), label = "Cover details")
    val fraction by animateFloatAsState(if (scopeMode) .37f else .97f, spring(.76f, 400f), label = "Disc size")
    Box(Modifier.fillMaxWidth().height(maxSize.dp), contentAlignment = Alignment.Center) {
        val accent = LocalAccent.current
        val slide by animateFloatAsState(if (playing) .14f else .035f, tween(520), label = "Record reveal")
        if (scopeMode) Orbit(u, playing, progress, true, Modifier.fillMaxSize())
        else if (!flip) {
            val turn = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(playing) {
                if (playing) while (true) {
                    turn.animateTo(360f, tween(((360f-turn.value)*30).toInt().coerceAtLeast(1), easing = LinearEasing))
                    turn.snapTo(0f)
                }
            }
            Canvas(Modifier.fillMaxHeight(.93f).aspectRatio(1f).graphicsLayer {
                translationX = size.width * slide
                rotationZ = turn.value
            }) {
                val r = size.minDimension / 2
                drawCircle(Color(0xff070706))
                repeat(37) { i ->
                    drawCircle(if(i%8 == 0) Muted.copy(alpha=.42f) else Paper.copy(alpha=.13f),
                        r*(.36f+i*.0175f), style=Stroke(.65.dp.toPx()))
                }
                drawCircle(accent, r*.32f)
                drawCircle(Ink, r*.05f)
                repeat(2) { i ->
                    drawArc(Paper.copy(alpha=.14f), i*180f, 28f, true)
                }
            }
        }
        Box(Modifier.fillMaxSize().semantics { contentDescription = if (flip) "Show cover" else "Show album details" }
            .clickable(role = Role.Button) { flip = !flip }, contentAlignment = Alignment.Center) {
            Crossfade(song, animationSpec = tween(280), label = "Song change") { current ->
                val side = if (angle < 90f) Modifier.fillMaxHeight(fraction).aspectRatio(1f)
                    else Modifier.fillMaxWidth(.87f).fillMaxHeight(.88f)
                Box(side.graphicsLayer {
                    if (!scopeMode && angle < 90f) translationX = -size.width * slide * .83f
                    cameraDistance = 14f * density
                    rotationY = if (angle < 90f) angle else angle - 180f
                }) {
                    if (angle < 90f) Cover(current, Modifier.fillMaxSize().shadow(8.dp, if(scopeMode) CircleShape else RoundedCornerShape(6.dp)), 820, if(scopeMode) 0 else 6)
                    else Column(Modifier.fillMaxSize().consoleSurface().verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Caps("Album", color = LocalAccent.current)
                        Heading(current.album.ifBlank { current.title })
                        Line(current.artist)
                        Spacer(Modifier.height(8.dp))
                        Text(listOf(current.year, current.genre, current.mime.substringAfter('/').uppercase(), stamp(current.duration))
                            .filter { it.isNotBlank() }.joinToString("  ·  "), color = Muted, fontSize = 13.sp)
                    }
                }
            }
        }
        if (!flip) IconButton({ u.lib.set("visualizer", !scopeMode) },
            Modifier.align(Alignment.BottomEnd).background(Ink, CircleShape).border(1.dp, Edge, CircleShape)
                .semantics { contentDescription = if (scopeMode) "Show artwork" else "Live waveform" }) {
            if (scopeMode) Glyph("disk", null, Modifier.size(24.dp), LocalAccent.current)
            else PulseBars(false, LocalAccent.current, Modifier.size(22.dp))
        }
    }
}
