package dev.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable
fun PlayerDock(u:Ui){
    val tabs=mainTabs.filter{it !in u.c.arr("hiddenTabs").strings()}
    val icons=mapOf("Home" to "home","Library" to "library","Playlists" to "lists","Search" to "search")
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Bg.copy(alpha=.93f),Color.Black))).padding(vertical=4.dp)){
        tabs.forEach{title->
            val active=u.page.name==title
            val ink by animateColorAsState(if(active)Paper else Muted,label="Navigation")
            Column(Modifier.weight(1f).semantics{selected=active}.clickable(role=Role.Tab){u.tab(title)}.heightIn(min=54.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                Glyph(icons.getValue(title),null,Modifier.size(if(active)25.dp else 23.dp),ink)
                Text(title,color=ink,fontSize=11.sp,fontWeight=if(active)FontWeight.Bold else FontWeight.Normal)
                Box(Modifier.width(13.dp).height(2.dp).background(if(active)LocalAccent.current else Color.Transparent,CircleShape))
            }
        }
    }
}

@Composable
fun SleeveStage(song:Song,maxSize:Int,tint:Color){
    var flip by androidx.compose.runtime.saveable.rememberSaveable(song.id){mutableStateOf(false)}
    Box(Modifier.fillMaxWidth().padding(horizontal=6.dp),contentAlignment=Alignment.Center){
        Box(Modifier.widthIn(max=maxSize.dp).fillMaxWidth().aspectRatio(1f)
            .clip(RoundedCornerShape(5.dp)).background(tint)
            .clickable(role=Role.Button,onClickLabel=if(flip)"Show cover" else "Show record details"){flip=!flip}){
            if(!flip)Cover(song,Modifier.fillMaxSize(),800,5)
            else Column(Modifier.fillMaxSize().background(Paper).padding(22.dp),verticalArrangement=Arrangement.SpaceBetween){
                Caps("Record details",color=Ink)
                Text(song.album.ifBlank{song.title},color=Ink,fontSize=21.sp,lineHeight=23.sp,fontWeight=FontWeight.Black,maxLines=3,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(listOf(song.year,song.genre,if(song.track>0)"Track ${song.track}" else "").filter{it.isNotBlank()}.joinToString(" · ").ifBlank{song.artist},color=Ink,fontSize=13.sp,maxLines=2)
            }
        }
    }
}
