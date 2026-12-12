package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun AudioPreferences(u: Ui) {
    val c=u.c
    Toggle("Gapless album playback",c.optBoolean("gaplessAlbums",true)){u.lib.set("gaplessAlbums",it)}
    Caps("Crossfade between local tracks")
    val durations=listOf("Off","2 sec","4 sec","6 sec","8 sec")
    Pills(durations,durations.firstOrNull{(it.substringBefore(' ').toIntOrNull() ?: 0)==c.optInt("crossfade")} ?: "Off") {
        u.lib.set("crossfade",it.substringBefore(' ').toIntOrNull() ?: 0)
    }
    Toggle("Volume leveling",c.optBoolean("leveling")) { u.lib.set("leveling",it) }
    if(c.optBoolean("leveling"))Pills(listOf("Track gain","Album gain"),c.optString("gainMode","Track gain")){u.lib.set("gainMode",it);u.service?.let{svc->svc.audio.taggedGain=replayGain(svc.player.currentTracks,it=="Album gain")}}
    Toggle("Live waveform on Now Playing",c.optBoolean("visualizer")) { u.lib.set("visualizer",it) }
    Toggle("Whole-track seek waveform",c.optBoolean("seekWaveform",true)){u.lib.set("seekWaveform",it)}
    Caps("Jump interval")
    Pills(listOf("10","15","30","60"),c.optInt("jumpSeconds",15).toString()){u.lib.set("jumpSeconds",it.toInt())}
    Caps("Now Playing controls")
    val placements=listOf("Below artwork","Above artwork")
    Pills(placements,c.optString("controlPlacement",placements.first())) { u.lib.set("controlPlacement",it) }
}

@Composable
fun NowPlaying(u:Ui) {
    val song=u.current
    if(song==null || u.p==null){Hint("Play a song from your library to open Now Playing.");return}
    if(androidx.compose.ui.platform.LocalConfiguration.current.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE){
        var pane by remember{mutableStateOf("Queue")}
        Row(Modifier.fillMaxSize(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Box(Modifier.weight(1f)){NowPlayingArtwork(u)}
            Column(Modifier.weight(1f)){
                Pills(listOf("Queue","Lyrics"),pane){pane=it}
                Box(Modifier.weight(1f)){
                    if(pane=="Queue")QueueScreen(u)
                    else LyricsContent(u, song, fullPage = true)
                }
            }
        }
        return
    }
    val pages=listOf("Playing","Lyrics","Queue")
    val pager=rememberPagerState { pages.size }
    val scope=rememberCoroutineScope()
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().padding(bottom = 5.dp)) {
            pages.forEachIndexed { index, title ->
                val selected = pager.currentPage == index
                Column(Modifier.weight(1f).clickable { scope.launch { pager.animateScrollToPage(index) } },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, Modifier.padding(vertical = 9.dp), color = if (selected) LocalAccent.current else Muted,
                        fontWeight = FontWeight.Bold, fontSize = 14.sp, fontFamily = DisplayFace)
                    Box(Modifier.fillMaxWidth().height(2.dp).background(if (selected) LocalAccent.current else Edge))
                }
            }
        }
        HorizontalPager(pager,Modifier.weight(1f),verticalAlignment=Alignment.Top) { page ->
            when(page){
                0 -> NowPlayingArtwork(u)
                1 -> Box(Modifier.fillMaxSize().padding(12.dp)) { LyricsContent(u, song, fullPage = true) }
                else -> QueueScreen(u)
            }
        }
    }
}
