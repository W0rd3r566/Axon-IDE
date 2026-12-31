package dev.w0rd3r.axon

import android.content.*
import android.os.*
import android.webkit.*
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.*
import kotlinx.coroutines.*
import org.json.*
import java.io.File

import android.media.*
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.Canvas as AndroidCanvas
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import java.util.Date

data class Moment(val time:Long,val body:String)
fun moments(b:Buffer):List<Moment>{
    val current=b.dir.child(b.path)
    val steps=b.versions(b.path).listFiles().orEmpty().filter{it.isFile && it.name.toLongOrNull()!=null}
        .sortedBy{it.lastModified()}.takeLast(71).map{Moment(it.lastModified(),it.sourceText())}
    return steps+Moment(current.lastModified(),current.sourceText())
}

@Composable fun Timeline(b:Buffer,replay:Boolean,close:()->Unit){
    val s=b.s
    val entries by produceState<List<Moment>>(emptyList(),b.path){
        runCatching{withContext(Dispatchers.IO){moments(b)}}.onSuccess{value=it}.onFailure{s.error(it);close()}
    }
    if(entries.isEmpty()){Popup("История",close){CircularProgressIndicator()};return}
    val last=entries.lastIndex
    var index by remember{mutableIntStateOf(if(replay)0 else last)}
    var playing by remember{mutableStateOf(false)}
    var preview by remember{mutableStateOf(false)}
    var duration by remember{mutableIntStateOf(1)}
    var progress by remember{mutableIntStateOf(-1)}
    var confirm by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val seconds=listOf(6,12,24)[duration]
    val current=entries[index]
    val name=b.path
    val page=remember(name){
        when(name.substringAfterLast('.').lowercase()){
            in webKinds->name
            "css","js","mjs"->b.dir.paths().firstOrNull{it.endsWith("index.html")}
            else->null
        }
    }
    val output=rememberLauncherForActivityResult(CreateDocument("video/mp4")){uri->
        if(uri!=null){
            playing=false
            progress=0
            scope.launch{
                try{
                    withContext(Dispatchers.IO){encodeReplay(b,entries,seconds,uri){p->scope.launch{progress=p}}}
                    s.toast("Replay сохранён")
                }catch(e:Exception){s.error(e)}finally{progress=-1}
            }
        }
    }
    LaunchedEffect(playing){
        if(playing){
            if(index==last)index=0
            while(index<last){delay((seconds*1000L/last).coerceAtLeast(70));index++}
            playing=false
        }
    }
    if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Восстановить версию?")},
        text={Text("Текущий код останется в истории. Изменится только $name.")},
        confirmButton={Button({
            runCatching{
                val history=b.versions(name)
                history.mkdirs()
                File(history,System.currentTimeMillis().toString()).writeSource(entries.last().body)
                b.act("replace",current.body);confirm=false;close()
            }.onFailure(s::error)
        }){Text("Восстановить")}},dismissButton={TextButton({confirm=false}){Text("Отмена")}})
    val dismiss={if(progress<0)close() else s.toast("Идёт экспорт")}
    StudioScreen(if(replay)"Replay" else "Time Machine",dismiss,action={
        if(!replay && index<last)TextButton({playing=false;confirm=true}){Text("Вернуть")}
    }){
        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp),verticalAlignment=Alignment.CenterVertically){
            Text(name,Modifier.weight(1f),fontFamily=mono,color=colors.primary,maxLines=1)
            if(!replay && page!=null)TextButton({preview=!preview}){Text(if(preview)"Код" else "Сайт")}
        }
        if(preview){
            val historical=remember{java.util.concurrent.atomic.AtomicReference(current.body)}
            val w=remember{web(s,b.dir,{path->if(path==name)historical.get() else null}){}}
            DisposableEffect(w){onDispose{w.stopLoading();w.destroy()}}
            AndroidView({w},Modifier.fillMaxWidth().weight(1f))
            LaunchedEffect(index){
                delay(65)
                historical.set(current.body)
                w.loadUrl("https://preview.axon.invalid/"+android.net.Uri.encode(page,"/")+"?snapshot="+index)
            }
        }else if(replay){
            val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,index){
                value=withContext(Dispatchers.Default){ReplayArt(b).apply{paintFrame(entries,index)}.bitmap.asImageBitmap()}
            }
            Box(Modifier.fillMaxWidth().weight(1f).padding(10.dp),contentAlignment=Alignment.Center){
                image?.let{Image(it,"Кадр",Modifier.fillMaxHeight().aspectRatio(9f/16f).clip(curve))}
            }
        }else{
            val old=entries.getOrNull(index-1)?.body?.lineSequence()?.take(5000)?.toList().orEmpty()
            val lines=remember(index){current.body.lineSequence().take(5000).toList()}
            val changed=lines.indices.firstOrNull{old.getOrNull(it)!=lines[it]}?:0
            val list=rememberLazyListState()
            LaunchedEffect(index){list.scrollToItem(maxOf(0,changed-3))}
            LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(vertical=12.dp).background(colors.surfaceContainer),state=list){
                items(lines.size){i->
                    val different=index>0 && old.getOrNull(i)!=lines[i]
                    Row(Modifier.fillMaxWidth().background(if(different)colors.primary.copy(.13f) else Color.Transparent).padding(4.dp)){
                        Text((i+1).toString(),Modifier.width(50.dp),fontFamily=mono,color=Muted,fontSize=12.sp)
                        Text(lines[i].take(3000),fontFamily=mono,color=if(different)colors.primary else colors.onSurface,fontSize=14.sp)
                    }
                }
                if(lines.size==5000)item{Sub("Предпросмотр ограничен 5000 строками")}
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=12.dp)){
            Row(verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text(if(index==last)"Сейчас" else java.text.SimpleDateFormat("dd MMM · HH:mm:ss",java.util.Locale.getDefault()).format(Date(current.time)),fontWeight=FontWeight.Bold)
                    Sub("Кадр ${index+1} из ${entries.size}")
                }
                if(last>0)FilledTonalIconButton({playing=!playing}){Icon(if(playing)icons.Pause else icons.PlayArrow,"Воспроизведение")}
            }
            if(last>0)Slider(index.toFloat(),{playing=false;index=it.roundToInt()},valueRange=0f..last.toFloat(),steps=maxOf(0,last-1))
            else Sub("После правок здесь появятся версии файла")
            if(replay && last>0){
                Options(listOf("6 сек","12 сек","24 сек"),duration){duration=it;playing=false}
                Text("В видео попадёт код из истории. Проверь кадры на ключи и пароли.",fontSize=13.sp,color=Muted,modifier=Modifier.padding(vertical=8.dp))
                Button({output.launch("Axon-Replay.mp4")},Modifier.fillMaxWidth(),enabled=progress<0){Text(if(progress<0)"Экспорт MP4  ·  9:16" else "Экспорт · $progress%")}
            }
        }
    }
}

private const val W=720
private const val H=1280
private class ReplayArt(b:Buffer){
    val bitmap=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888)
    val canvas=AndroidCanvas(bitmap)
    val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    val font=b.s.ctx.resources.getFont(R.font.jetbrains_mono)
    val sans=b.s.ctx.resources.getFont(R.font.google_sans)
    val palette=(b.options().getJSONArray("ink")).let{a->IntArray(10){android.graphics.Color.parseColor("#"+a.getString(it))}}
    val title=b.path.substringAfterLast('/').take(30)
    val mark=b.s.ctx.getDrawable(R.drawable.mark)?.mutate()
    fun text(str:String,x:Int,y:Int,size:Int,i:Int,face:Typeface=font){
        paint.apply{typeface=face;textSize=size.toFloat();color=palette[i]}
        canvas.drawText(str,x.toFloat(),y.toFloat(),paint)
    }
    fun paintFrame(steps:List<Moment>,index:Int){
        val src=steps[index].body
        val prev=steps.getOrNull(index-1)?.body.orEmpty()
        var pos=0
        while(pos<minOf(src.length,prev.length) && src[pos]==prev[pos])pos++
        val line=src.take(pos).count{it=='\n'}
        val lines=src.lines()
        val top=(line-9).coerceIn(0,maxOf(0,lines.size-21))
        canvas.drawColor(palette[0])
        mark?.apply{setBounds(44,81,109,137);draw(canvas)}
        text("Axon IDE",130,128,45,1,sans)
        text(title,44,220,31,4)
        for(j in 0..20){
            val i=top+j
            val row=lines.getOrNull(i)?.replace("\t","  ")?:break
            val y=302+j*38
            if(i==line){
                paint.color=palette[8];canvas.drawRect(0f,y-29f,720f,y+10f,paint)
            }
            text((i+1).toString(),15,y,18,7)
            val color=when{row.trimStart().startsWith("//")||row.trimStart().startsWith("#")->7;i==line->3;else->1}
            text(row.take(44),79,y,24,color)
        }
        paint.color=palette[8];canvas.drawRoundRect(44f,1130f,676f,1138f,4f,4f,paint)
        paint.color=palette[4];canvas.drawRoundRect(44f,1130f,44f+632f*(index+1)/steps.size,1138f,4f,4f,paint)
        text("REPLAY",44,1200,24,7);text("${index+1} / ${steps.size}",544,1200,24,4)
    }
}

private fun yuv(bitmap:Bitmap,image:android.media.Image,rgba:IntArray){
    bitmap.getPixels(rgba,0,W,0,0,W,H)
    val (y,u,v)=image.planes
    val a=y.buffer;val b1=u.buffer;val c1=v.buffer
    val ys=y.rowStride;val yp=y.pixelStride;val us=u.rowStride;val up=u.pixelStride;val vs=v.rowStride;val vp=v.pixelStride
    for(j in 0 until H)for(i in 0 until W){
        val c=rgba[j*W+i]
        val r=c shr 16 and 255;val g=c shr 8 and 255;val b=c and 255
        a.put(j*ys+i*yp,(((66*r+129*g+25*b+128) shr 8)+16).toByte())
        if(j%2==0 && i%2==0){
            b1.put(j/2*us+i/2*up,(((-38*r-74*g+112*b+128) shr 8)+128).toByte())
            c1.put(j/2*vs+i/2*vp,(((112*r-94*g-18*b+128) shr 8)+128).toByte())
        }
    }
}
private suspend fun encodeReplay(b:Buffer,steps:List<Moment>,seconds:Int,uri:android.net.Uri,progress:(Int)->Unit){
    val tmp=File.createTempFile("replay",".mp4",b.s.ctx.cacheDir)
    val codec=MediaCodec.createEncoderByType("video/avc")
    val mux=MediaMuxer(tmp.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    try{
        val frame=ReplayArt(b)
        val pixels=IntArray(W*H)
        val format=MediaFormat.createVideoFormat("video/avc",W,H).apply{
            setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE,4000000)
            setInteger(MediaFormat.KEY_FRAME_RATE,15)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1)
        }
        codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val info=MediaCodec.BufferInfo()
        var track=-1
        var sent=0
        var finished=false
        val count=seconds*15
        var last=-1
        var timeout=SystemClock.elapsedRealtime()+15000
        while(!finished){
            currentCoroutineContext().ensureActive()
            check(SystemClock.elapsedRealtime()<timeout){"Кодек не ответил"}
            val input=if(sent<=count)codec.dequeueInputBuffer(10000) else -1
            if(input>=0){
                val pts=sent*1000000L/15
                if(sent==count)codec.queueInputBuffer(input,0,0,pts,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                else{
                    val index=sent*steps.size/count
                    if(index!=last){frame.paintFrame(steps,index);last=index}
                    yuv(frame.bitmap,checkNotNull(codec.getInputImage(input)),pixels)
                    codec.queueInputBuffer(input,0,W*H*3/2,pts,0)
                    progress(sent*100/count)
                }
                sent++
            }
            val out=codec.dequeueOutputBuffer(info,if(input<0)10000L else 0L)
            if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){track=mux.addTrack(codec.outputFormat);mux.start()}
            else if(out>=0){
                if(info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                    mux.writeSampleData(track,codec.getOutputBuffer(out)!!,info)
                }
                finished=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                codec.releaseOutputBuffer(out,false)
                timeout=SystemClock.elapsedRealtime()+15000
            }
        }
        mux.stop()
        b.s.ctx.contentResolver.openOutputStream(uri,"wt")!!.use{out->tmp.inputStream().use{it.copyTo(out)}}
    }finally{
        codec.release();mux.release();tmp.delete()
    }
}
