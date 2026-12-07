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
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=5.dp).clip(RoundedCornerShape(22.dp)).background(LocalPanel.current).padding(4.dp)){
        tabs.forEach{title->
            val active=u.page.name==title
            val tone by animateColorAsState(if(active)LocalAccent.current else Color.Transparent,label="Tab surface")
            val ink=if(active && tone.luminance()>.35f) Ink else Paper
            Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(tone).semantics{selected=active}
                .clickable(role=Role.Tab){u.tab(title)}.heightIn(min=48.dp).padding(3.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                Glyph(icons.getValue(title),null,Modifier.size(20.dp),ink)
                Text(title,color=ink,fontSize=11.sp,fontWeight=if(active)FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
fun SleeveStage(song:Song,maxSize:Int,tint:Color){
    var flip by androidx.compose.runtime.saveable.rememberSaveable(song.id){mutableStateOf(false)}
    Box(Modifier.fillMaxWidth().padding(horizontal=6.dp),contentAlignment=Alignment.Center){
        Box(Modifier.widthIn(max=maxSize.dp).fillMaxWidth().aspectRatio(1.32f)
            .clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(tint,Color(0xff17171c))))
            .clickable(role=Role.Button,onClickLabel=if(flip)"Show cover" else "Show record details"){flip=!flip}){
            Canvas(Modifier.align(Alignment.CenterEnd).fillMaxHeight(.89f).aspectRatio(1f).padding(5.dp)){
                val radius=size.minDimension/2
                drawCircle(Color(0xff111216),radius)
                for(i in 5..20)drawCircle(Color.White.copy(alpha=if(i%3==0).17f else .08f),radius*i/21,style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                drawCircle(tint,radius*.34f);drawCircle(Color.Black,radius*.044f)
            }
            if(!flip)Cover(song,Modifier.align(Alignment.CenterStart).padding(start=12.dp).fillMaxHeight(.88f).aspectRatio(1f),720,5)
            else Column(Modifier.align(Alignment.CenterStart).padding(start=12.dp).fillMaxHeight(.88f).aspectRatio(1f).background(Color(0xffebe2cf),RoundedCornerShape(5.dp)).padding(14.dp),verticalArrangement=Arrangement.SpaceBetween){
                Caps("Record details",color=Ink)
                Text(song.album.ifBlank{song.title},color=Ink,fontSize=21.sp,lineHeight=23.sp,fontWeight=FontWeight.Black,maxLines=3,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(listOf(song.year,song.genre,if(song.track>0)"Track ${song.track}" else "").filter{it.isNotBlank()}.joinToString(" · ").ifBlank{song.artist},color=Ink,fontSize=13.sp,maxLines=2)
            }
        }
    }
}
