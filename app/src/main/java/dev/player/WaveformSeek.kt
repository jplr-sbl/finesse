package dev.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import kotlin.math.abs

fun readSeekPeaks(context:Context,song:Song,running:()->Boolean):FloatArray {
    val peaks=FloatArray(120)
    val extractor=MediaExtractor()
    var codec:MediaCodec?=null
    try {
        extractor.setDataSource(context,Uri.parse(song.uri),null)
        val index=(0 until extractor.trackCount).first{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true}
        extractor.selectTrack(index)
        val format=extractor.getTrackFormat(index)
        val duration=if(format.containsKey(MediaFormat.KEY_DURATION))format.getLong(MediaFormat.KEY_DURATION) else song.duration*1000
        if(duration<=0)return peaks
        val decoder=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec=decoder
        decoder.configure(format,null,null,0)
        decoder.start()
        val info=MediaCodec.BufferInfo()
        var ended=false
        val deadline=android.os.SystemClock.elapsedRealtime()+15000
        while(running() && android.os.SystemClock.elapsedRealtime()<deadline){
            if(!ended) {
                val slot=decoder.dequeueInputBuffer(1000)
                if(slot>=0) {
                    val count=extractor.readSampleData(decoder.getInputBuffer(slot)!!,0)
                    ended=count<0
                    decoder.queueInputBuffer(slot,0,count.coerceAtLeast(0),extractor.sampleTime.coerceAtLeast(0),if(ended)MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if(!ended)extractor.advance()
                }
            }
            val slot=decoder.dequeueOutputBuffer(info,1000)
            if(slot<0)continue
            decoder.getOutputBuffer(slot)?.let{buf->
                buf.order(java.nio.ByteOrder.nativeOrder())
                val bin=(info.presentationTimeUs*peaks.size/duration).toInt().coerceIn(peaks.indices)
                var i=info.offset
                val end=info.offset+info.size
                while(i+1<end){peaks[bin]=maxOf(peaks[bin],abs(buf.getShort(i).toInt())/32768f);i+=16}
            }
            decoder.releaseOutputBuffer(slot,false)
            if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)return peaks
        }
        return FloatArray(0)
    } finally { codec?.release();extractor.release() }
}

@Composable
fun SeekWithWaveform(song:Song,fraction:Float,enabled:Boolean,wave:Boolean,change:(Float)->Unit,finish:()->Unit){
    val ctx=LocalContext.current
    val points by produceState(FloatArray(0),song.id,song.stamp,wave){
        value=FloatArray(0)
        if(wave&&!song.online&&song.available&&song.uri.isNotBlank()) value=withContext(Dispatchers.IO){
            runCatching{readSeekPeaks(ctx,song){isActive}}.getOrDefault(FloatArray(0))
        }
    }
    val filled = LocalProgress.current
    val peaks = points
    if (peaks.isEmpty()) {
        Slider(fraction, change, enabled = enabled, onValueChangeFinished = finish)
        return
    }
    Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 3.dp)) {
            val step = size.width / peaks.size
            peaks.forEachIndexed { i, amplitude ->
                val x = (i + .5f) * step
                val half = size.height * amplitude.coerceIn(.13f, 1f) / 2
                val color = if (x <= size.width * fraction) filled else Muted.copy(alpha = .65f)
                drawLine(color, Offset(x, size.height / 2 - half),
                    Offset(x, size.height / 2 + half), strokeWidth = (step * .62f).coerceAtLeast(1f))
            }
        }
        Slider(fraction, change, enabled = enabled, onValueChangeFinished = finish,
            colors = SliderDefaults.colors(thumbColor = filled, activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent))
    }
}
