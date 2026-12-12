package dev.player

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlin.math.*
import kotlinx.coroutines.delay

val DisplayFace = FontFamily(Font(R.font.space_display, FontWeight.Bold))
val Edge = Color(0xff263239)
val Frame = CutCornerShape(topEnd = 18.dp, bottomStart = 18.dp)

fun Modifier.consoleSurface() = clip(Frame).background(Panel).border(1.dp, Edge, Frame)

@Composable
fun SignalMark(accent: Color) {
    Canvas(Modifier.size(28.dp)) {
        val unit = size.width / 24f
        repeat(3) { n ->
            val x = (2 + 7 * n) * unit
            drawLine(accent, Offset(x, 19 * unit), Offset(x + 6 * unit, 5 * unit), 3.7f * unit)
        }
    }
}

@Composable
fun SignalField(modifier: Modifier, color: Color, variant: Int = 0, offset: () -> Float = { 0f }) {
    Canvas(modifier) {
        val path = Path()
        val phase = offset()
        for (i in 0 until 22) {
            val v = i / 21f
            path.reset()
            for (j in 0..88) {
                val u = j / 88f
                val y = when (variant % 4) {
                    0 -> .48f + .28f * sin(u * 7f + v * 3.2f + phase) + (v - .5f) * .42f
                    1 -> .45f + .25f * cos(u * 10f + phase - v * 2f) + v * .42f
                    2 -> .88f - .75f * abs(sin(u * 4.6f + phase + v * 1.5f)) * (.32f + .68f * v)
                    else -> .55f + .34f * sin(u * 13f + phase) * sin(v * 3f + u * 4f) + .19f * v
                }
                val x = u * size.width
                if (j == 0) path.moveTo(x, y * size.height) else path.lineTo(x, y * size.height)
            }
            drawPath(path, color.copy(alpha = color.alpha * (.2f + v * .66f)), style = Stroke(.72.dp.toPx()))
        }
    }
}

@Composable
fun Orbit(u: Ui, playing: Boolean, progress: Float, scopeMode: Boolean, modifier: Modifier) {
    val accent = LocalAccent.current
    val audio = u.service?.audio
    DisposableEffect(audio, scopeMode) {
        audio?.visualize = scopeMode
        onDispose { audio?.visualize = false }
    }
    val peaks = remember(audio) { FloatArray(32) }
    var frame by remember { mutableLongStateOf(0) }
    LaunchedEffect(audio, playing, scopeMode) {
        if (!playing || !scopeMode || audio == null) {
            peaks.fill(0f)
            frame++
            return@LaunchedEffect
        }
        while (true) {
            val samples = audio.waveform
            for (index in peaks.indices) {
                val target = sqrt(samples[index].coerceIn(0f, 1f))
                peaks[index] += (target - peaks[index]) * if (target > peaks[index]) .7f else .22f
            }
            frame++
            delay(33)
        }
    }
    val amount = animateFloatAsState(progress, tween(380, easing = LinearEasing), label = "Elapsed")
    Canvas(modifier) {
        val tick = frame
        val radius = size.minDimension * .425f
        val width = 1.dp.toPx()
        val inner = radius * .93f
        for (i in 0..95) {
            val angle = i * PI.toFloat() / 48f - PI.toFloat() / 2
            val direction = Offset(cos(angle), sin(angle))
            val level = peaks[i % peaks.size]
            val length = if (scopeMode) .06f + level * .44f else if (i % 4 == 0) .09f else .04f
            val outer = if (scopeMode) radius * (.74f + length * .8f) else inner + radius * length
            val start = if (scopeMode) radius * (.74f - length * .45f) else inner
            drawLine(if (i / 96f < amount.value) accent else if (scopeMode) Color(0xff829aad) else Color(0xff425562),
                center + direction * start, center + direction * outer, width * if (scopeMode) 2f else 1.3f)
        }
        val rim = radius * 1.08f
        val origin = center - Offset(rim, rim)
        drawCircle(Edge, rim, style = Stroke(width))
        drawArc(accent, -90f, amount.value * 360f, false, origin, Size(rim*2, rim*2), style = Stroke(width * 2))
        val theta = amount.value * 2f * PI.toFloat() - PI.toFloat() / 2
        drawCircle(accent, 3.dp.toPx(), center + Offset(cos(theta), sin(theta)) * rim)
        if (scopeMode) {
            val step = size.width / 96f
            repeat(96) { i ->
                val x = (i + .5f) * step
                if (abs(x - center.x) > rim + 4.dp.toPx()) {
                    val h = size.height * (.008f + peaks[i % 32] * .23f)
                    drawLine(accent, Offset(x, center.y - h), Offset(x, center.y + h), width * 1.5f)
                }
            }
        }
    }
}
