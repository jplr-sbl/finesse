package dev.player

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

fun Ui.shareRecap(month:String, duration:String, track:String, artists:List<String>) {
    task {
        val file = withContext(Dispatchers.IO) {
            val bitmap=Bitmap.createBitmap(900,1100,Bitmap.Config.ARGB_8888)
            try {
                val canvas=Canvas(bitmap)
                val paint=Paint(Paint.ANTI_ALIAS_FLAG)
                paint.shader=LinearGradient(0f,0f,900f,1100f,0xff123f48.toInt(),0xff211a38.toInt(),Shader.TileMode.CLAMP)
                canvas.drawRect(0f,0f,900f,1100f,paint)
                paint.shader=null
                fun label(value:String,y:Float,size:Float,color:Int=0xfff4f1e9.toInt()) {
                    paint.textSize=size;paint.color=color;paint.typeface=Typeface.create("sans-serif",Typeface.BOLD)
                    val len=paint.breakText(value,true,760f,null)
                    canvas.drawText(if(len<value.length)value.take((len-2).coerceAtLeast(0))+"…" else value,66f,y,paint)
                }
                label("PLAYER / $month",115f,30f,0xffa6e4dc.toInt())
                label("Listening recap",225f,76f)
                label(duration,390f,106f)
                label("TIME LISTENED",448f,25f,0xffa6e4dc.toInt())
                label("MOST PLAYED",570f,25f,0xffa6e4dc.toInt())
                label(track,635f,49f)
                label("TOP ARTISTS",748f,25f,0xffa6e4dc.toInt())
                artists.take(3).forEachIndexed { index,artist->label(artist,818f+index*65,43f) }
                File(File(activity.cacheDir,"recaps").apply { mkdirs() },"Player-$month.png").also {
                    it.outputStream().use { out -> check(bitmap.compress(Bitmap.CompressFormat.PNG,100,out)) }
                }
            } finally { bitmap.recycle() }
        }
        val uri=FileProvider.getUriForFile(activity,activity.packageName+".recaps",file)
        val share=Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM,uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        activity.startActivity(Intent.createChooser(share,"Share listening recap"))
    }
}
