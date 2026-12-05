package dev.player

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.*

private val backgrounds = listOf("Aurora", "Midnight", "Ember", "Album glow", "Blurred artwork", "Photo", "Solid")

private fun backgroundMode(config: org.json.JSONObject): String =
    config.optString("backdrop", if (config.str("theme") == "OLED") "Solid" else "Album glow")

@Composable
fun Backdrop(u: Ui, modifier: Modifier) {
    val c = u.c
    val mode = backgroundMode(c)
    val art = when(mode) {
        "Album glow","Blurred artwork" -> u.current?.art?.ifBlank { null } ?: u.library.firstOrNull { it.art.isNotBlank() }?.art.orEmpty()
        "Photo" -> c.str("wallpaper")
        else -> ""
    }
    val bitmap = coverBitmap(art, if(mode=="Photo") 900 else if(mode=="Blurred artwork") (64-c.optInt("artBlur",48)).coerceIn(3,64) else 48)
    val strength=c.optInt("backdropStrength",55).coerceIn(0,100)/100f
    val palette=when(mode){
        "Ember" -> listOf(Color(0xffdf6848),Color(0xff884067))
        "Midnight" -> listOf(Color(0xff486ee8),Color(0xff8048ae))
        "Album glow" -> listOf(.25f,.75f).map { fraction ->
            bitmap?.let { Color(it.getPixel(((it.width-1)*fraction).toInt(),it.height/2)) } ?: LocalAccent.current
        }
        else -> listOf(Color(0xff298891),Color(0xff805eb4))
    }
    Box(modifier.background(parseThemeColor(c.obj("customColors").str("Background")) ?: if(c.str("theme")=="OLED")Color.Black else Bg)){
        if(mode=="Blurred artwork" && bitmap!=null) Image(bitmap.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,alpha=(1f-c.optInt("artDim",65)/100f))
        else if(mode=="Photo" && bitmap!=null) Image(bitmap.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,alpha=.65f*strength)
        else if(mode!="Solid") Canvas(Modifier.fillMaxSize()){
            listOf(androidx.compose.ui.geometry.Offset(0f,size.height*.1f),androidx.compose.ui.geometry.Offset(size.width,size.height*.6f)).forEachIndexed { i,center->
                drawRect(Brush.radialGradient(listOf(palette[i].copy(alpha=.64f*strength),Color.Transparent),center,size.maxDimension*.85f))
            }
        }
    }
}

@Composable
fun BackgroundSettings(u:Ui){
    val c=u.c
    val mode = backgroundMode(c)
    Caps("App background")
    Box(Modifier.fillMaxWidth().height(100.dp).clip(Round)){
        Backdrop(u,Modifier.fillMaxSize())
        Text(mode,Modifier.align(Alignment.BottomStart).padding(14.dp),color=Paper)
    }
    Pills(backgrounds,mode){v->
        if(v=="Photo" && c.str("wallpaper").isBlank())u.getImage{path->u.lib.edit{it.put("wallpaper",path);it.put("backdrop","Photo")}}
        else u.lib.set("backdrop",v)
    }
    if(mode=="Photo")TextButton({u.getImage{u.lib.set("wallpaper",it)}}){Text("Choose another photo")}
    if(mode=="Blurred artwork"){
        Caps("Blur")
        Slider(c.optInt("artBlur",48).toFloat(),{u.lib.set("artBlur",it.toInt())},valueRange=0f..61f)
        Caps("Dimming")
        Slider(c.optInt("artDim",65).toFloat(),{u.lib.set("artDim",it.toInt())},valueRange=20f..95f)
    }else if(mode!="Solid"){
        var strength by remember(c.optInt("backdropStrength",55)){mutableFloatStateOf(c.optInt("backdropStrength",55).toFloat())}
        Caps("Intensity · ${strength.toInt()}%")
        Slider(strength,{strength=it;u.lib.set("backdropStrength",it.toInt())},valueRange=0f..100f)
    }
}

@Composable
fun MixTile(title:String,subtitle:String,tracks:List<Song>,open:()->Unit){
    val colors=listOf(Color(0xff993e4b),Color(0xff88512d),Color(0xff355b62),Color(0xff654987),Color(0xff34548a))
    val color=colors[Math.floorMod(title.hashCode(),colors.size)]
    val covers=tracks.distinctBy{it.art.ifEmpty{it.albumKey}}.take(4)
    Column(Modifier.width(154.dp).clickable(onClick=open)){
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).background(color)){
            if(covers.size==4)Column{covers.chunked(2).forEach{pair->Row(Modifier.weight(1f)){pair.forEach{Cover(it,Modifier.weight(1f).fillMaxHeight(),200,0)}}}}
            else Cover(covers.firstOrNull(),Modifier.fillMaxSize(),320,0)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent,color.copy(alpha=.18f),color))))
            Text(title,Modifier.align(Alignment.BottomStart).padding(10.dp),color=Color.White,fontSize=21.sp,lineHeight=22.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.Black,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Line(subtitle,Modifier.padding(top=7.dp),color=Muted)
    }
}
