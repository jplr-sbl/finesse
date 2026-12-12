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
    Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()
        .clip(CircleShape).background(LocalPanel.current).padding(5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        tabs.forEach { title ->
            val active = u.page.name == title
            val width by animateFloatAsState(if (active) 2.1f else 1f, spring(.8f, 420f), label = "Tab width")
            val color by animateColorAsState(if (active) LocalAccent.current else Color.Transparent, label = "Tab")
            Row(Modifier.weight(width).heightIn(min = 48.dp).clip(CircleShape).background(color)
                .semantics { selected = active; contentDescription = title }
                .clickable(role = Role.Tab) { u.tab(title) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Glyph(icons.getValue(title), null, Modifier.size(22.dp), if (active) Ink else Muted)
                if (active) Text(title, color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 5.dp))
            }
        }
    }
}

@Composable
fun SleeveStage(song: Song, maxSize: Int, tint: Color, playing: Boolean) {
    var flip by rememberSaveable(song.id) { mutableStateOf(false) }
    val angle by animateFloatAsState(if (flip) 180f else 0f, tween(430), label = "Turn sleeve")
    val lift by animateFloatAsState(if (playing) 1f else .92f, spring(.63f, 260f), label = "Playback size")
    val color by animateColorAsState(lerp(tint, LocalPanel.current, .38f), tween(480), label = "Album color")
    Box(Modifier.fillMaxWidth().height(maxSize.dp).clip(RoundedCornerShape(26.dp)).background(color)
        .semantics { contentDescription = if (flip) "Show cover" else "Show album details" }
        .clickable(role = Role.Button, onClickLabel = if (flip) "Show cover" else "Show album details") { flip = !flip },
        contentAlignment = Alignment.Center) {
        val accent = LocalAccent.current
        Canvas(Modifier.fillMaxSize()) {
            repeat(12) { i ->
                drawCircle(accent.copy(alpha = .26f), size.height * (.47f + i * .032f), center, style = Stroke(1.dp.toPx()))
            }
        }
        Crossfade(song, animationSpec = tween(340), label = "New track") { current ->
            val side = if (angle < 90f) Modifier.fillMaxHeight(.92f).aspectRatio(1f)
                else Modifier.fillMaxWidth(.88f).fillMaxHeight(.92f)
            Box(side.graphicsLayer {
                cameraDistance = 14f * density
                rotationY = if (angle < 90f) angle else angle - 180f
                scaleX = lift
                scaleY = lift
            }.shadow(12.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp))) {
                if (angle < 90f) Cover(current, Modifier.fillMaxSize(), 820, 12)
                else Column(Modifier.fillMaxSize().background(Paper).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 9.dp)) {
                    Caps("Album", color = Ink)
                    Text(current.album.ifBlank { current.title }, fontWeight = FontWeight.Bold,
                        fontSize = 20.sp, lineHeight = 22.sp, color = Ink)
                    Text(current.artist, color = Ink, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(listOf(current.genre, current.year, current.mime.substringAfter('/').uppercase(), stamp(current.duration))
                        .filter { it.isNotBlank() }.joinToString("  ·  "), fontSize = 13.sp, color = Ink)
                }
            }
        }
        PulseBars(playing, Paper, Modifier.align(Alignment.BottomEnd).padding(12.dp).size(20.dp))
    }
}
