package dev.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@Composable
fun RecordShelf(u:Ui, library:List<Song>) {
    var mode by rememberSaveable { mutableStateOf("Recently added") }
    val history=u.c.obj("history")
    val albums=remember(library,mode,if(mode=="Heavy rotation")history.toString() else ""){
        val groups=library.filter{it.available && !it.online && it.album.isNotBlank()}.groupBy{it.albumKey}.values
        (if(mode=="Heavy rotation")groups.filter{album->album.any{history.obj(it.id).optInt("count")>0}}
            .sortedByDescending{album->album.sumOf{history.obj(it.id).optInt("count")}}
        else groups.sortedByDescending{album->album.maxOf{it.added}}).take(12)
    }
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Heading("Record shelf",Modifier.weight(1f))
            TextButton({u.group="Albums";u.tab("Library")}){Text("All albums")}
        }
        Pills(listOf("Recently added","Heavy rotation"),mode){mode=it}
        if(albums.isEmpty()){
            if(library.none{!it.online && it.available}) Button({u.pickFolder()}){Text("Choose music folder")}
            else Hint(if(mode=="Heavy rotation")"Play an album and it will appear here." else "Albums appear here when your tracks have an album tag.")
            return@Column
        }
        key(mode){
            val pager=rememberPagerState{albums.size}
            val scope=rememberCoroutineScope()
            val album=albums[pager.currentPage.coerceIn(albums.indices)]
            val first=album.first()
            val tint by animateColorAsState(sleeveColor(first,Color(0xff874639)),tween(350),label="Sleeve color")
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(tint,Color(0xff191a20)))).padding(vertical=12.dp)){
                HorizontalPager(pager,Modifier.fillMaxWidth(),contentPadding=PaddingValues(horizontal=58.dp),pageSpacing=12.dp,key={albums[it].first().albumKey}){i->
                    val record=albums[i].firstOrNull{it.art.isNotBlank()} ?: albums[i].first()
                    val distance=((pager.currentPage-i)+pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f,1f)
                    Box(Modifier.aspectRatio(1f).graphicsLayer{
                        scaleX=1f-distance*.10f;scaleY=scaleX;rotationZ=distance*(if(i<pager.currentPage)-3f else 3f)
                    }.clip(RoundedCornerShape(6.dp)).clickable(role=Role.Button,onClickLabel="Open album"){u.openGroup("Albums",record.albumKey,record.album)}.semantics{contentDescription=record.album}){
                        Cover(record,Modifier.fillMaxSize(),560,6)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start=18.dp,end=10.dp,top=12.dp),verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(first.album,color=Paper,fontSize=24.sp,lineHeight=26.sp,fontWeight=FontWeight.Black,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Line(first.albumArtist.ifBlank{first.artist}.ifBlank{"Unknown artist"},color=Muted)
                    }
                    FilledIconButton({u.playOrdered(album.sortedWith(compareBy({it.disc},{it.track},{it.title})))}){Glyph("play","Play album",Modifier.size(22.dp),Ink)}
                }
                if(albums.size>1)Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically){
                    IconButton({scope.launch{pager.animateScrollToPage(pager.currentPage-1)}},enabled=pager.currentPage>0){Glyph("back","Previous album",Modifier.size(16.dp))}
                    Row(Modifier.weight(1f),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                        repeat(albums.size){index->Box(Modifier.padding(horizontal=1.dp).width(if(index==pager.currentPage)14.dp else 4.dp).height(4.dp).background(if(index==pager.currentPage)Paper else Muted.copy(alpha=.35f),CircleShape))}
                    }
                    IconButton({scope.launch{pager.animateScrollToPage(pager.currentPage+1)}},enabled=pager.currentPage<albums.lastIndex){Glyph("back","Next album",Modifier.size(16.dp).graphicsLayer{rotationZ=180f})}
                }
            }
        }
    }
}

@Composable
fun BrowseTile(title:String,song:Song?,modifier:Modifier,color:Color,open:()->Unit){
    Box(modifier.height(96.dp).clip(RoundedCornerShape(10.dp)).background(color).clickable(onClick=open)){
        Cover(song,Modifier.align(Alignment.BottomEnd).offset(x=13.dp,y=16.dp).size(84.dp).graphicsLayer{rotationZ=14f},200,4)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(color,color.copy(alpha=.8f),Color.Transparent))))
        Text(title,Modifier.align(Alignment.TopStart).padding(12.dp),fontWeight=FontWeight.Black,fontSize=19.sp,color=Color.White)
    }
}
