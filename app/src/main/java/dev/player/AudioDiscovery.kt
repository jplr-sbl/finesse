package dev.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.*

data class AudioProfile(val bpm: Int, val energy: Double)

private fun measure(context: Context, song: Song): AudioProfile {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, Uri.parse(song.uri), null)
        val index = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec = decoder
        decoder.configure(format,null,null,0)
        decoder.start()
        var window = (format.getInteger(MediaFormat.KEY_SAMPLE_RATE)*format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)/50).coerceAtLeast(1)
        val envelope = mutableListOf<Double>()
        val info = MediaCodec.BufferInfo()
        var inputEnded = false
        var outputEnded = false
        var samples = 0
        var sum = 0.0
        val deadline = android.os.SystemClock.elapsedRealtime()+7000
        while(!outputEnded && envelope.size<750 && android.os.SystemClock.elapsedRealtime()<deadline) {
            if(!inputEnded) {
                val slot=decoder.dequeueInputBuffer(2000)
                if(slot>=0) {
                    val buffer=decoder.getInputBuffer(slot)!!
                    val size=extractor.readSampleData(buffer,0)
                    inputEnded=size<0
                    decoder.queueInputBuffer(slot,0,maxOf(size,0),maxOf(extractor.sampleTime,0),if(inputEnded)MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if(!inputEnded)extractor.advance()
                }
            }
            val slot=decoder.dequeueOutputBuffer(info,2000)
            if(slot==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val decoded=decoder.outputFormat
                if(decoded.containsKey(MediaFormat.KEY_PCM_ENCODING)) require(decoded.getInteger(MediaFormat.KEY_PCM_ENCODING)==android.media.AudioFormat.ENCODING_PCM_16BIT)
                window=(decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE)*decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT)/50).coerceAtLeast(1)
            }
            if(slot>=0) {
                decoder.getOutputBuffer(slot)?.let { buffer ->
                    buffer.order(java.nio.ByteOrder.nativeOrder());buffer.position(info.offset);buffer.limit(info.offset+info.size)
                    while(buffer.remaining()>=2 && envelope.size<750) {
                        val signal=buffer.short.toDouble()/32768
                        sum+=signal*signal
                        if(++samples==window){envelope.add(sqrt(sum/samples));sum=0.0;samples=0}
                    }
                }
                outputEnded=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM !=0
                decoder.releaseOutputBuffer(slot,false)
            }
        }
        return estimateAudio(envelope)
    } finally {
        codec?.release()
        extractor.release()
    }
}

fun estimateAudio(envelope: List<Double>): AudioProfile {
    if(envelope.size<100)return AudioProfile(0,envelope.average().takeIf{it.isFinite()} ?: 0.0)
    val onset=envelope.zipWithNext { before,after -> (after-before).coerceAtLeast(0.0) }
    val energy=envelope.average()
    if(onset.average()<.0002)return AudioProfile(0,energy)
    val lag=(17..46).maxByOrNull { delay ->
        val pairs=onset.size-delay
        (0 until pairs).sumOf { onset[it]*onset[it+delay] }/pairs
    } ?: return AudioProfile(0,energy)
    return AudioProfile((3000.0/lag).roundToInt(),energy)
}

fun Ui.audioScan() {
    if(!lib.audioScanRunning.compareAndSet(false,true)) { say("Audio analysis is already running");return }
    task {
        try {
            withContext(Dispatchers.IO) {
                val targets=lib.songs.value.values.filter { !it.online && it.available && lib.config.value.obj("audioProfiles").obj(it.id).optLong("stamp",Long.MIN_VALUE)!=it.stamp }
                val batch=linkedMapOf<String,JSONObject>()
                fun persist(){
                    lib.edit { config ->
                        val profiles=config.obj("audioProfiles")
                        batch.forEach { (id,value)->profiles.put(id,value) }
                        config.put("audioProfiles",profiles)
                    }
                    batch.clear()
                }
                for((index,song) in targets.withIndex()) {
                    if(lib.audioScanPaused.value && batch.isNotEmpty())persist()
                    while(lib.audioScanPaused.value){lib.audioScanProgress.value="Paused · $index/${targets.size}";delay(250)}
                    val p=runCatching { measure(lib.ctx,song) }.getOrNull()
                    batch[song.id]=JSONObject().put("stamp",song.stamp).put("bpm",p?.bpm ?: 0).put("energy",p?.energy ?: 0.0)
                    if(batch.size>=16)persist()
                    lib.audioScanProgress.value="Analyzing audio · ${index+1}/${targets.size}"
                    delay(8)
                }
                if(batch.isNotEmpty())persist()
                lib.audioScanProgress.value="Audio analysis finished · ${targets.size} files checked"
            }
        } finally { lib.audioScanRunning.set(false) }
    }
}

@Composable
fun AudioDiscoverySettings(u:Ui){
    val progress by u.lib.audioScanProgress.collectAsState()
    val paused by u.lib.audioScanPaused.collectAsState()
    Action("Analyze sound for offline mixes",{u.audioScan()},"Estimates tempo and energy from the first 15 seconds")
    if(progress.isNotBlank()) Hint(progress)
    if(u.lib.audioScanRunning.get())Action(if(paused)"Resume audio analysis" else "Pause audio analysis",{u.lib.audioScanPaused.value=!paused})
}
