package dev.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val Paper = Color(0xfff1f6fa)
val Muted = Color(0xff9aadb9)
val Panel = Color(0xff131c23)
val Peach = Color(0xffffb583)
val Bg = Color(0xff070c10)
val Ink = Color(0xff061118)
val Round = RoundedCornerShape(9.dp)
val accents =
    listOf(
        Color(0xff68f2ff),
        Color(0xffbcf58b),
        Color(0xff9ad9ff),
        Color(0xffedb7dc),
        Color(0xfff0d78b),
        Color(0xff9adcd6),
    )
val LocalAccent = staticCompositionLocalOf { accents.first() }
val LocalCorners = staticCompositionLocalOf { 12 }
val LocalDensityMode = staticCompositionLocalOf { false }
private val images = object:LruCache<String,Bitmap>(12*1024*1024){
    override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount
}

@Composable
fun coverBitmap(source: String, size: Int): Bitmap? {
    val ctx = LocalContext.current
    val state by
        produceState<Bitmap?>(null, source, size) {
            value = null
            if (source.isBlank()) return@produceState
            val key = "$size:$source"
            images.get(key)?.let {
                value = it
                return@produceState
            }
            value =
                withContext(Dispatchers.IO) {
                    runCatching {
                            val bytes =
                                if (source.startsWith("https://")) webBytes(source) else null
                            fun open() =
                                bytes?.inputStream()
                                    ?: ctx.contentResolver.openInputStream(Uri.parse(source))
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
                            val opt = BitmapFactory.Options().apply { inSampleSize = 1 }
                            while (
                                maxOf(bounds.outWidth, bounds.outHeight) / opt.inSampleSize >
                                    size * 2
                            ) opt.inSampleSize *= 2
                            open()
                                ?.use { BitmapFactory.decodeStream(it, null, opt) }
                                ?.also { images.put(key, it) }
                        }
                        .getOrNull()
                }
        }
    return state
}

@Composable
fun sleeveColor(song:Song?,fallback:Color):Color {
    val bitmap=coverBitmap(song?.art.orEmpty(),48)
    return remember(bitmap,fallback){
        val image=bitmap ?: return@remember fallback
        var best=fallback
        var score=0f
        for(x in 1..5)for(y in 1..5){
            val color=Color(image.getPixel((image.width-1)*x/6,(image.height-1)*y/6))
            val saturation=maxOf(color.red,color.green,color.blue)-minOf(color.red,color.green,color.blue)
            val weight=saturation*(1f-kotlin.math.abs(color.luminance()-.35f))
            if(weight>score){best=color;score=weight}
        }
        lerp(best,Color.Black,.40f)
    }
}

@Composable
fun Cover(song: Song?, mod: Modifier, size: Int = 160, corners: Int = LocalCorners.current) {
    val bmp = coverBitmap(song?.art.orEmpty(), size)
    Box(mod.clip(RoundedCornerShape(corners.dp))) {
        if (bmp != null)
            Image(
                bmp.asImageBitmap(),
                null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        else SleeveArt(song?.album?.ifBlank { song.artist }.orEmpty(), Modifier.fillMaxSize())
    }
}

@Composable
fun SleeveArt(seed: String, mod: Modifier) {
    val tint = if (seed.isEmpty()) Peach else accents[Math.floorMod(seed.hashCode(), accents.size)]
    Canvas(mod.background(tint)) {
        val w = size.width
        val h = size.height
        val r = maxOf(w, h) * .62f
        val c = Offset(w * .85f, h * .51f)
        drawCircle(Ink, r, c)
        for (k in 3..17) drawCircle(
            tint.copy(alpha = if (k % 3 == 0) .49f else .18f),
            r * k / 18f,
            c,
            style = Stroke(maxOf(1f, r * .005f)),
        )
        drawCircle(tint, r * .245f, c)
        drawCircle(Ink, r * .035f, c)
        drawRect(Ink, Offset(w * .09f, h * .16f), Size(w * .11f, h * .025f))
        drawRect(Ink, Offset(w * .09f, h * .205f), Size(w * .07f, h * .025f))
    }
}

@Composable
fun Caps(s: String, mod: Modifier = Modifier, color: Color = Muted) {
    Text(
        s.uppercase(),
        mod,
        color = color,
        fontSize = 10.sp,
        letterSpacing = 1.7.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
fun Heading(s: String, mod: Modifier = Modifier) {
    Text(
        s,
        mod,
        color = Paper,
        fontSize = 22.sp,
        fontFamily = DisplayFace,
        lineHeight = 29.sp,
        letterSpacing = (-.65).sp,
        fontWeight = FontWeight.ExtraBold,
    )
}

@Composable
fun Line(s: String, mod: Modifier = Modifier, color: Color = Paper, bold: Boolean = false) {
    Text(
        s,
        mod,
        color = color,
        fontSize = if (bold) 16.sp else 13.sp,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

private val paths =
    mapOf(
        "history" to "M12 2a10 10 0 1 0 10 10h-2a8 8 0 1 1-2-5l-3 3h7V3l-2.5 2.5A10 10 0 0 0 12 2zM11 7v6l5 3 1-2-4-2V7z",
        "artist" to "M12 2a5 5 0 1 0 0 10a5 5 0 1 0 0-10zM2 22v-3q0-5 10-5t10 5v3z",
        "outlineHeart" to "M12 21L3 12C-2 4 7 0 12 6c5-6 14-2 9 6zM12 18L5 11C1 5 8 3 12 9C16 3 23 5 19 11z",
        "play" to "M8 5v14l11-7z",
        "pause" to "M6 5h4v14H6zM14 5h4v14h-4z",
        "next" to "M5 5v14l10-7zM16 5h3v14h-3z",
        "prev" to "M19 5v14L9 12zM5 5h3v14H5z",
        "back" to "M20 11H8l5-5-1.5-1.5L4 12l7.5 7.5L13 18l-5-5h12z",
        "home" to "M3 10l9-8 9 8v11h-6v-7H9v7H3z",
        "library" to "M3 4h3v16H3zM8 4h3v16H8zM13 5l3-1 5 15-3 1z",
        "search" to
            "M10 3a7 7 0 1 0 4.2 12.6L20 21.5l1.5-1.5-5.9-5.8A7 7 0 0 0 10 3zM10 5a5 5 0 1 1 0 10a5 5 0 0 1 0-10z",
        "settings" to
            "M3 6h8v2H3zM15 6h6v2h-6zM11 4h4v6h-4zM3 16h3v2H3zM10 16h11v2H10zM6 14h4v6H6z",
        "queue" to "M3 5h18v2H3zM3 11h13v2H3zM3 17h8v2H3zM16 14v8l6-4z",
        "more" to
            "M5 10a2 2 0 1 0 0 4a2 2 0 1 0 0-4zM12 10a2 2 0 1 0 0 4a2 2 0 1 0 0-4zM19 10a2 2 0 1 0 0 4a2 2 0 1 0 0-4z",
        "heart" to "M12 21L3 12C-2 4 7 0 12 6c5-6 14-2 9 6z",
        "folder" to "M2 5h8l2 2h10v13H2z",
        "plus" to "M11 4h2v7h7v2h-7v7h-2v-7H4v-2h7z",
        "shuffle" to
            "M3 5h3c5 0 8 12 12 12h1l-2-2 1.5-1.5L23 18l-4.5 4.5L17 21l2-2h-1C11 19 9 7 6 7H3zM3 17h3c2 0 3-2 4-4l1.5 2C10 18 8 19 6 19H3zM13 8c2-3 3-3 6-3l-2-2 1.5-1.5L23 6l-4.5 4.5L17 9l2-2c-2 0-3 0-4.5 3z",
        "repeat" to "M5 5h12V2l5 4-5 4V7H5v5H3V7q0-2 2-2zM19 17v-5h2v5q0 2-2 2H7v3l-5-4 5-4v3z",
        "down" to "M4 8l8 8 8-8-1.5-1.5L12 13 5.5 6.5z",
        "up" to "M4 16l8-8 8 8-1.5 1.5L12 11l-6.5 6.5z",
        "lists" to "M3 5h12v2H3zM3 11h12v2H3zM3 17h8v2H3zM17 3h2v12a3.5 3.5 0 1 1-2-3z",
        "check" to "M3 12l5 5L20 5l2 2L8 21l-7-7z",
        "disk" to "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20zM12 9a3 3 0 1 1 0 6a3 3 0 1 1 0-6z",
    )

@Composable
fun Glyph(icon: String, label: String?, mod: Modifier = Modifier, color: Color = Paper) {
    val vector =
        remember(icon) {
            androidx.core.graphics.PathParser.createPathFromPathData(
                    paths[icon] ?: paths.getValue("disk")
                )!!
                .asComposePath()
                .apply { fillType = PathFillType.EvenOdd }
        }
    androidx.compose.foundation.Canvas(
        mod.then(if (label != null) Modifier.semanticsLabel(label) else Modifier)
    ) {
        with(drawContext.canvas) {
            save()
            scale(size.width / 24f, size.height / 24f)
            drawPath(vector, Paint().apply { this.color = color })
            restore()
        }
    }
}

private fun Modifier.semanticsLabel(value: String) =
    this.then(Modifier.semantics { contentDescription = value })

@Composable
fun Tool(icon: String, label: String, onClick: () -> Unit, tint: Color = Paper) {
    TouchControl(icon, label, tint, onClick)
}

@Composable
fun BigPlay(playing: Boolean, onClick: () -> Unit, diameter: Int = 58) {
    val radius by animateDpAsState(if (playing) 19.dp else 40.dp, spring(.54f, 380f), label = "Transport shape")
    val fill by animateColorAsState(if (playing) Paper else LocalAccent.current, label = "Transport fill")
    IconButton(onClick, Modifier.size(diameter.dp).background(fill, CutCornerShape(radius / 3))) {
        Glyph(
            if (playing) "pause" else "play",
            if (playing) "Pause" else "Play",
            Modifier.size((diameter * .46f).dp),
            Ink,
        )
    }
}

@Composable
fun Pills(items: List<String>, selected: String, action: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items.forEach { v ->
            val on = v == selected
            val fill by animateColorAsState(if (on) LocalAccent.current else LocalPanel.current, label = "Selection")
            Surface(
                onClick = { action(v) },
                shape = CutCornerShape(topEnd = 9.dp, bottomStart = 9.dp),
                color = fill,
            ) {
                Text(
                    v,
                    Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    fontSize = 13.sp,
                    color = if (on) Ink else Paper,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
fun Action(label: String, click: () -> Unit, detail: String = "") {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(Round)
        .background(LocalPanel.current).border(1.dp, Edge, Round).clickable(onClick = click)
        .padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (detail.isNotBlank()) Text(detail, color = Muted, fontSize = 13.sp)
        }
        Glyph("down", null, Modifier.size(17.dp).rotate(-90f), Muted)
    }
}

@Composable
fun Hint(s: String) {
    Text(
        s,
        color = Muted,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        modifier = Modifier.padding(vertical = 6.dp),
    )
}
