package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable
fun ListenHero(u:Ui,recent:List<Song>,local:List<Song>,width:Dp) {
    val history=u.c.obj("history")
    val played=remember(history,local) {
        local.filter { history.has(it.id) && it.available }.sortedByDescending { history.obj(it.id).optLong("at") }
    }
    val picks=remember(played,recent) {
        (played.sortedByDescending { history.obj(it.id).optInt("count") } + recent)
            .distinctBy { it.albumKey }.sortedBy { it.art.isBlank() }.take(8)
    }
    if(picks.isEmpty()) return
    val pager=rememberPagerState { picks.size }
    Column {
        HorizontalPager(pager,Modifier.requiredWidth(width).height((width*.54f).coerceIn(160.dp,290.dp))) { page ->
            val record=picks[page]
            val title=record.album.ifBlank { record.title }
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.matchParentSize().semantics { contentDescription=title }
                    .clickable {u.openGroup("Albums",record.albumKey,title)}) {
                    Cover(record,Modifier.fillMaxSize(),1000,0)
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha=.18f), Ink.copy(alpha=.94f)))))
                }
                Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end=8.dp).clickable {
                        if(record.artist.isBlank())u.openGroup("Albums",record.albumKey,title)
                        else u.openGroup("Artists",record.artist,record.artist)
                    }) {
                        Text(if(history.obj(record.id).optInt("count")>1)"On repeat" else "From your library",
                            color=Color.White,fontSize=13.sp)
                        Text(record.artist.ifBlank { title },fontFamily=DisplayFace,fontWeight=FontWeight.Bold,
                            fontSize=27.sp,lineHeight=30.sp,letterSpacing=(-1).sp,color=Color.White,
                            maxLines=2,overflow=TextOverflow.Ellipsis)
                    }
                    BigPlay(false, {
                        val tracks=local.filter { it.albumKey==record.albumKey && it.available }.sortedWith(compareBy({it.disc},{it.track}))
                        if(tracks.isEmpty())u.say("Reconnect this music folder") else u.playOrdered(tracks)
                    }, 56, "Play featured album")
                }
            }
        }
        if (picks.size > 1) {
            Row(Modifier.padding(top=10.dp), horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                repeat(picks.size) { index ->
                    val active = index == pager.currentPage
                    Box(Modifier.size(if (active) 22.dp else 6.dp, 3.dp)
                        .background(if (active) LocalAccent.current else Edge, CircleShape))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        val records=played.ifEmpty { recent }.take(15)
        Heading(if(played.isEmpty())"Recently added" else "Recently played")
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement=Arrangement.spacedBy(9.dp)) {
            items(records,key={it.id}) { song ->
                val side=((width-46.dp)/3).coerceIn(86.dp,166.dp)
                Column(Modifier.width(side).clickable {
                    if(played.isEmpty())u.openGroup("Albums",song.albumKey,song.album)
                    else u.play(records,song)
                }) {
                    Cover(song,Modifier.size(side),330,0)
                    Spacer(Modifier.height(5.dp))
                    Line(if(played.isEmpty())song.album.ifBlank{song.title} else song.title,bold=true)
                    Line(song.artist.ifBlank{"Unknown artist"},color=Muted)
                }
            }
        }
    }
}

@Composable
fun ListenMix(name:String,detail:String,song:Song,open:()->Unit){
    Row(Modifier.fillMaxWidth().clickable(onClick=open).padding(vertical=7.dp),
        verticalAlignment=Alignment.CenterVertically){
        Cover(song,Modifier.size(48.dp),150,0)
        Column(Modifier.weight(1f).padding(horizontal=11.dp)){
            Line(name,bold=true)
            Line(detail,color=Muted)
        }
        Glyph("down",null,Modifier.size(19.dp).rotate(-90f),Muted)
    }
}
