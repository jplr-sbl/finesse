package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun AudioPreferences(u: Ui) {
    val c=u.c
    Caps("Crossfade between local tracks")
    val durations=listOf("Off","2 sec","4 sec","6 sec","8 sec")
    Pills(durations,durations.firstOrNull{(it.substringBefore(' ').toIntOrNull() ?: 0)==c.optInt("crossfade")} ?: "Off") {
        u.lib.set("crossfade",it.substringBefore(' ').toIntOrNull() ?: 0)
    }
    Toggle("Volume leveling",c.optBoolean("leveling")) { u.lib.set("leveling",it) }
    Toggle("Waveform visualizer",c.optBoolean("visualizer")) { u.lib.set("visualizer",it) }
    Caps("Now Playing controls")
    val placements=listOf("Below artwork","Above artwork")
    Pills(placements,c.optString("controlPlacement",placements.first())) { u.lib.set("controlPlacement",it) }
}

@Composable
fun NowPlaying(u:Ui) {
    val song=u.current
    if(song==null || u.p==null){Hint("Play a song from your library to open Now Playing.");return}
    val pages=listOf("Artwork","Lyrics","Queue")
    val pager=rememberPagerState { pages.size }
    val scope=rememberCoroutineScope()
    Column(Modifier.fillMaxSize()){
        TabRow(pager.currentPage,containerColor=Bg) {
            pages.forEachIndexed { index,title ->
                Tab(pager.currentPage==index,{scope.launch{pager.animateScrollToPage(index)}},text={Text(title)})
            }
        }
        HorizontalPager(pager,Modifier.weight(1f),verticalAlignment=Alignment.Top) { page ->
            when(page){
                0 -> NowPlayingArtwork(u)
                1 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) { LyricsContent(u,song) }
                else -> QueueScreen(u)
            }
        }
    }
}

@Composable
fun Waveform(u:Ui) {
    val tick=u.ticker
    val samples=u.service?.audio?.waveform ?: return
    val accent=LocalAccent.current
    Canvas(Modifier.fillMaxWidth().height(42.dp)){
        val step=size.width/samples.size
        samples.forEachIndexed { index,peak ->
            val x=(index+.5f)*step
            val y=size.height*(peak*2.5f).coerceIn(.05f,1f)/2
            drawLine(accent,Offset(x,size.height/2-y),Offset(x,size.height/2+y),strokeWidth=step*.55f)
        }
    }
}
