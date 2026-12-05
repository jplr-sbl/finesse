@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import kotlin.math.sqrt

class PlayerAudio : BaseAudioProcessor() {
    @Volatile var leveling = false
    @Volatile var visualize = false
    @Volatile var waveform = FloatArray(32)
        private set
    @Volatile var taggedGain: Double? = null
    private var gain = 1.0
    private var meanSquare = 0.0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if(inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET

    override fun onFlush() {
        gain = 1.0
        meanSquare = 0.0
        waveform = FloatArray(32)
    }

    override fun queueInput(input: ByteBuffer) {
        if (!input.hasRemaining()) return
        val output = replaceOutputBuffer(input.remaining())
        val count = input.remaining()/2
        if(!leveling && !visualize) {
            gain = 1.0
            meanSquare = 0.0
            output.put(input)
        } else {
            var sum = 0.0
            val peaks = if(visualize)FloatArray(32) else null
            val from = input.position()
            for(index in 0 until count) {
                val sample = input.getShort(from + index*2).toInt()/32768.0
                if(leveling)sum += sample*sample
                if(peaks!=null && count>0) {
                    val bin = index*peaks.size/count
                    peaks[bin] = maxOf(peaks[bin],kotlin.math.abs(sample).toFloat())
                }
            }
            if(peaks!=null)waveform=peaks
            if(leveling && count>0) {
                val rms = sum/count
                if(rms>.000025) meanSquare = if(meanSquare==0.0)rms else meanSquare*.96+rms*.04
                val target = taggedGain ?: if(rms<=.000025 || meanSquare<=0)1.0 else (.16/sqrt(meanSquare)).coerceIn(.25,2.0)
                val start = gain
                gain += (target-gain)*.10
                for(index in 0 until count) {
                    val value = input.short * (start+(gain-start)*index/count)
                    output.putShort(value.toInt().coerceIn(-32768,32767).toShort())
                }
                if(input.hasRemaining())output.put(input)
            } else output.put(input)
        }
        output.flip()
    }
}

class PlayerRenderers(context: Context, private val processor: PlayerAudio) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context:Context, enableFloatOutput:Boolean, enableAudioTrackPlaybackParams:Boolean):AudioSink =
        DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(processor))
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams).build()
}

class TrackCrossfade(private val context:Context,private val main:ExoPlayer) {
    private var preview:ExoPlayer? = null
    private var incoming:MediaItem? = null
    private var started = false
    private var fadeStart = -1L
    private var previousPosition = -1L
    private var rejected: MediaItem? = null
    private var audio: PlayerAudio? = null

    private fun clear() {
        preview?.release()
        preview=null
        incoming=null
        audio=null
        started=false
        fadeStart=-1
        main.volume=1f
    }

    fun reset() {
        clear()
        rejected=null
        previousPosition=-1L
    }

    fun update(durationMs:Long, allowed:Boolean, leveling:Boolean) {
        val position=main.currentPosition
        val moved=previousPosition>=0 && kotlin.math.abs(position-previousPosition)>2000
        previousPosition=position
        if(moved)clear()
        val next=main.nextMediaItemIndex
        val remaining=main.duration-position
        if(!allowed || durationMs<=0 || !main.isPlaying || main.duration<=0 ||
            main.repeatMode==Player.REPEAT_MODE_ONE || main.playbackParameters.speed!=1f ||
            main.currentMediaItem?.localConfiguration?.uri?.scheme !in setOf("file","content") ||
            next !in 0 until main.mediaItemCount || next==main.currentMediaItemIndex ||
            remaining !in 1L..(durationMs+1600)) {
            if(preview!=null)clear()
            return
        }
        val candidate=main.getMediaItemAt(next)
        if(candidate.localConfiguration?.uri?.scheme !in setOf("file","content") || candidate==rejected)return
        if(candidate!=incoming) {
            clear()
            val processor = PlayerAudio()
            audio=processor
            incoming=candidate
            preview=ExoPlayer.Builder(context,PlayerRenderers(context,processor)).build().apply {
                setAudioAttributes(main.audioAttributes,false)
                volume=0f
                setMediaItem(candidate)
                prepare()
            }
        }
        audio?.leveling=leveling
        val second=preview ?: return
        if(second.playerError!=null){ rejected=candidate;clear();return }
        if(remaining<=durationMs && second.playbackState==Player.STATE_READY) {
            if(!started) {
                fadeStart=position
                second.play()
                started=true
            }
            val fraction=((position-fadeStart).toFloat()/(main.duration-fadeStart).coerceAtLeast(1L)).coerceIn(0f,1f)
            second.volume=fraction
            main.volume=1f-fraction
        }
    }

    fun transition(item:MediaItem?, reason:Int) {
        val overlap=if(reason==Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && item==incoming && started)preview?.currentPosition ?: 0L else 0L
        reset()
        if(overlap>0)main.seekTo(overlap)
    }
}

fun replayGain(tracks:androidx.media3.common.Tracks, album:Boolean):Double?{
    val gains=mutableMapOf<String,Double>()
    for(group in tracks.groups)for(index in 0 until group.length){
        if(!group.isTrackSelected(index))continue
        val metadata=group.getTrackFormat(index).metadata ?: continue
        for(i in 0 until metadata.length()){
            val tag=when(val frame=metadata.get(i)){
                is androidx.media3.extractor.metadata.id3.TextInformationFrame -> frame.description to frame.values.firstOrNull()
                is androidx.media3.extractor.metadata.vorbis.VorbisComment -> frame.key to frame.value
                else -> continue
            }
            val key=tag.first?.uppercase(java.util.Locale.ROOT) ?: continue
            if(key !in setOf("REPLAYGAIN_ALBUM_GAIN","REPLAYGAIN_TRACK_GAIN"))continue
            val db=tag.second?.trim()?.substringBefore(" ")?.toDoubleOrNull() ?: continue
            if(db.isFinite())gains[key]=Math.pow(10.0,db.coerceIn(-30.0,18.0)/20.0)
        }
    }
    return (if(album)gains["REPLAYGAIN_ALBUM_GAIN"] else null) ?: gains["REPLAYGAIN_TRACK_GAIN"]
}
