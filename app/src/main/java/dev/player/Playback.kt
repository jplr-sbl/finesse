@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.player

import android.app.PendingIntent
import android.content.*
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.*
import androidx.media3.datasource.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

fun Song.item() =
    MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(art.takeIf { it.isNotBlank() }?.let(Uri::parse))
                .build()
        )
        .build()

class Playback : MediaSessionService() {
    val audio = PlayerAudio()
    lateinit var outputProfiles:OutputProfiles
    private lateinit var crossfade: TrackCrossfade
    lateinit var player: ExoPlayer
    lateinit var session: MediaSession
    private val lib
        get() = (application as PlayerApp).lib

    private val handler = Handler(Looper.getMainLooper())
    var a = -1L
    var b = -1L
    var sleepAt = 0L
    var finishTrack = false
    var eq: Equalizer? = null
    private val failed = mutableSetOf<String>()
    private var playedId = ""
    var albumQueue=false
    var radioSeed:String?=null
    var sessionAutoplay=true
    private var measuredAt=0L
    private var measuredId=""
    private var heard=0L
    private var visit=0L
    private var lastId=""
    private fun account(){
        val now=android.os.SystemClock.elapsedRealtime()
        if(measuredAt>0) { val elapsed=now-measuredAt; heard+=elapsed;visit+=elapsed }
        measuredAt=if(player.isPlaying)now else 0L
    }
    private fun flush(){
        if(heard>0 && measuredId.isNotEmpty())lib.recordListening(measuredId,heard)
        heard=0L
    }
    private var ticks = 0
    private var recovering = false

    companion object {
        val active = MutableStateFlow<Playback?>(null)
        val notice = MutableStateFlow("")
    }

    private val clock =
        object : Runnable {
            override fun run() {
                if (player.isPlaying && a >= 0 && b > a && player.currentPosition >= b)
                    player.seekTo(a)
                if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
                    player.pause()
                    sleepAt = 0
                }
                val config=lib.config.value
                audio.leveling=outputProfiles.effective("leveling")==true
                audio.visualize=config.optBoolean("visualizer")
                crossfade.update(((outputProfiles.effective("crossfade") as? Number)?.toLong() ?: 0)*1000L,!finishTrack && b<0L && !albumTransition(config),audio.leveling)
                account()
                if(heard>=30000)flush()
                if (player.isPlaying && ++ticks % 20 == 0) savePosition()
                handler.postDelayed(this, 250)
            }
        }

    private fun albumTransition(config:JSONObject):Boolean{
        if(!config.optBoolean("gaplessAlbums",true) || player.shuffleModeEnabled)return false
        val index=player.nextMediaItemIndex
        if(index !in 0 until player.mediaItemCount)return false
        val current=lib.songs.value[player.currentMediaItem?.mediaId] ?: return false
        val next=lib.songs.value[player.getMediaItemAt(index).mediaId] ?: return false
        if(current.album.isBlank() || current.albumKey!=next.albumKey || current.id==next.id)return false
        val disc=current.disc.coerceAtLeast(1)
        val nextDisc=next.disc.coerceAtLeast(1)
        return (disc==nextDisc && current.track>0 && next.track==current.track+1) ||
            (nextDisc==disc+1 && next.track==1) ||
            (albumQueue && (current.track==0 || next.track==0))
    }
    fun equalize() {
        runCatching { eq?.release() }
        eq = null
        if (player.audioSessionId <= 0) return
        eq =
            runCatching {
                    Equalizer(0, player.audioSessionId).apply {
                        enabled = outputProfiles.effective("eqEnabled")==true
                        val preset = (outputProfiles.effective("eqPreset") as? Number)?.toInt() ?: -1
                        if (preset in 0 until numberOfPresets) usePreset(preset.toShort())
                        else {
                            val levels = outputProfiles.effective("bands") as? JSONObject ?: JSONObject()
                            for (i in 0 until numberOfBands) if (levels.has("$i"))
                                setBandLevel(
                                    i.toShort(),
                                    levels
                                        .optInt("$i")
                                        .coerceIn(
                                            bandLevelRange[0].toInt(),
                                            bandLevelRange[1].toInt(),
                                        )
                                        .toShort(),
                                )
                        }
                    }
                }
                .getOrNull()
    }

    override fun onCreate() {
        super.onCreate()
        val data =
            ResolvingDataSource.Factory(DefaultDataSource.Factory(this)) { spec ->
                if (
                    spec.uri.scheme in listOf("http", "https") &&
                        lib.config.value.optBoolean("wifiOnly") &&
                        !wifi(this)
                )
                    throw java.io.IOException("Streaming is restricted to Wi-Fi")
                spec
            }
        player =
            ExoPlayer.Builder(this,PlayerRenderers(this,audio))
                .setMediaSourceFactory(DefaultMediaSourceFactory(data))
                .build()
                .apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                            .build(),
                        true,
                    )
                    setHandleAudioBecomingNoisy(true)
                    setWakeMode(C.WAKE_MODE_LOCAL)
                }
        outputProfiles=OutputProfiles(this,lib){equalize()}
        outputProfiles.start()
        val radio=SessionCommand("dev.player.START_RADIO",android.os.Bundle.EMPTY)
        val radioButton=CommandButton.Builder(CommandButton.ICON_RADIO)
            .setDisplayName("Start song radio").setSessionCommand(radio).build()
        session =
            MediaSession.Builder(this, player)
                .setCustomLayout(listOf(radioButton))
                .setCallback(object : MediaSession.Callback {
                    override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                        val defaults=MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        if(session.isMediaNotificationController(controller) || controller.isTrusted || controller.packageName==packageName)defaults.add(radio)
                        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                            .setAvailableSessionCommands(defaults.build()).build()
                    }

                    override fun onCustomCommand(session:MediaSession,controller:MediaSession.ControllerInfo,
                        command:SessionCommand,args:android.os.Bundle):com.google.common.util.concurrent.ListenableFuture<SessionResult> {
                        val seed=lib.songs.value[player.currentMediaItem?.mediaId]
                        if(command!=radio || seed==null)return com.google.common.util.concurrent.Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                        val next=picks(lib.songs.value.values.map { lib.shown(it) },lib.config.value,seed,"radio:"+seed.id,lib.config.value.optInt("surprise",45),System.currentTimeMillis())
                        if(next.isNotEmpty()){
                            val index=player.currentMediaItemIndex
                            if(index+1<player.mediaItemCount)player.removeMediaItems(index+1,player.mediaItemCount)
                            player.shuffleModeEnabled=false
                            player.addMediaItems(next.map { it.song.item() })
                        }
                        return com.google.common.util.concurrent.Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                })
                .setSessionActivity(
                    PendingIntent.getActivity(
                        this,
                        0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                )
                .build()
        crossfade=TrackCrossfade(this,player)
        restore()
        player.addListener(
            object : Player.Listener {
                override fun onTracksChanged(tracks:Tracks){audio.taggedGain=replayGain(tracks,lib.config.value.str("gainMode")=="Album gain")}
                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    equalize()
                }

                override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                    crossfade.transition(item,reason)
                    account();flush()
                    if(reason==Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && visit in 1L..9999L && !recovering)lib.recordListening(measuredId,0,skip=true)
                    lastId=measuredId;measuredId=item?.mediaId.orEmpty();visit=0L
                    a = -1
                    b = -1
                    playedId = ""
                    if (
                        finishTrack &&
                            reason in
                                listOf(
                                    Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
                                    Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
                                )
                    ) {
                        player.pause()
                        finishTrack = false
                    }
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && !recovering)
                        failed.clear()
                    count()
                    save()
                    MusicWidget.refresh(this@Playback)
                }

                private fun count() {
                    val id = player.currentMediaItem?.mediaId.orEmpty()
                    if (player.isPlaying && id.isNotBlank() && id != playedId) {
                        playedId = id
                        measuredId=id
                        lib.recordListening(id,0,start=true,previous=lastId)
                        lib.played(id)
                        lib.recordSession(id)
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if(!isPlaying && player.playbackState!=Player.STATE_ENDED)crossfade.reset()
                    account();if(!isPlaying)flush()
                    if (isPlaying) {
                        failed.clear()
                        count()
                    }
                    savePosition()
                    MusicWidget.refresh(this@Playback)
                }

                override fun onEvents(p: Player, events: Player.Events) {
                    if (
                        events.containsAny(
                            Player.EVENT_TIMELINE_CHANGED,
                            Player.EVENT_REPEAT_MODE_CHANGED,
                            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                            Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                            Player.EVENT_POSITION_DISCONTINUITY,
                        )
                    )
                        save()
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) {
                        if(!finishTrack && (radioSeed!=null || sessionAutoplay && lib.config.value.optBoolean("autoplay",true)) && player.playWhenReady){
                            val seed=lib.songs.value[radioSeed ?: player.currentMediaItem?.mediaId]
                            val used=(0 until player.mediaItemCount).map{player.getMediaItemAt(it).mediaId}.toSet()
                            val pool=lib.songs.value.values.filter{it.id !in used}
                            val cfg=lib.config.value
                            val extra=if(radioSeed!=null && seed!=null){
                                val spacing=cfg.optInt("radioSpacing",2).coerceIn(1,4)
                                val recent=(maxOf(0,player.mediaItemCount-spacing) until player.mediaItemCount).map{player.getMediaItemAt(it).mediaMetadata.artist.toString()}
                                radioTracks(pool,cfg,seed,cfg.optInt("radioVariety",45),spacing,recent)
                            }else picks(pool,cfg,seed,"autoplay",45,System.currentTimeMillis(),12).map{it.song}
                            if(extra.isNotEmpty()){
                                val at=player.mediaItemCount
                                player.addMediaItems(extra.map{it.item()});player.seekTo(at,0);player.prepare();player.play()
                            }
                        }
                        finishTrack = false
                        save()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    player.currentMediaItem?.mediaId?.let { failed += it }
                    notice.value =
                        "Unavailable: " + (player.currentMediaItem?.mediaMetadata?.title ?: "track")
                    var next = player.nextMediaItemIndex
                    if (next == player.currentMediaItemIndex)
                        next = player.currentMediaItemIndex + 1
                    if (
                        next in 0 until player.mediaItemCount &&
                            player.getMediaItemAt(next).mediaId !in failed
                    ) {
                        recovering = true
                        try {
                            player.seekTo(next, 0)
                            player.prepare()
                            player.play()
                        } finally {
                            recovering = false
                        }
                    } else player.pause()
                }
            }
        )
        active.value = this
        handler.post(clock)
    }

    private fun savePosition() {
        lib.prefs
            .edit()
            .putString("positionId", player.currentMediaItem?.mediaId)
            .putLong("positionMs", player.currentPosition)
            .apply()
    }

    private fun save() {
        savePosition()
        val arr = JSONArray()
        for (i in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(i)
            val m = item.mediaMetadata
            arr.put(
                JSONObject()
                    .put("id", item.mediaId)
                    .put("uri", item.localConfiguration?.uri.toString())
                    .put("title", m.title?.toString())
                    .put("artist", m.artist?.toString())
                    .put("album", m.albumTitle?.toString())
                    .put("art", m.artworkUri?.toString())
            )
        }
        val q =
            JSONObject()
                .put("items", arr)
                .put("index", player.currentMediaItemIndex)
                .put("pos", player.currentPosition)
                .put("shuffle", player.shuffleModeEnabled)
                .put("repeat", player.repeatMode)
                .put("speed", player.playbackParameters.speed.toDouble())
        val order = JSONArray()
        val timeline = player.currentTimeline
        var ix = timeline.getFirstWindowIndex(true)
        while (ix != C.INDEX_UNSET) {
            order.put(ix)
            ix = timeline.getNextWindowIndex(ix, Player.REPEAT_MODE_OFF, true)
        }
        q.put("order", order)
        lib.prefs.edit().putString("queue", q.toString()).apply()
    }

    private fun restore() {
        runCatching {
            val q = JSONObject(lib.prefs.getString("queue", "{}")!!)
            val songs = q.arr("items").objects().map { it.song().item() }
            if (songs.isNotEmpty()) {
                val ix = q.optInt("index").coerceIn(songs.indices)
                val offset =
                    if (lib.prefs.getString("positionId", "") == songs[ix].mediaId)
                        lib.prefs.getLong("positionMs", q.optLong("pos"))
                    else q.optLong("pos")
                player.setMediaItems(songs, ix, offset.coerceAtLeast(0))
                val order = q.arr("order")
                if (order.length() == songs.size)
                    player.setShuffleOrder(
                        androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(
                            IntArray(order.length()) { order.getInt(it) },
                            0L,
                        )
                    )
                player.shuffleModeEnabled = q.optBoolean("shuffle")
                player.repeatMode = q.optInt("repeat")
                player.setPlaybackSpeed(q.optDouble("speed", 1.0).toFloat())
                player.prepare()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        account();flush()
        save()
        handler.removeCallbacksAndMessages(null)
        eq?.release()
        outputProfiles.close()
        session.release()
        crossfade.reset()
        player.release()
        active.value = null
        super.onDestroy()
    }
}
