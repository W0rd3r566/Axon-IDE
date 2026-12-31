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

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt

val webKinds=setOf("html","htm")
fun String.jsString()=runCatching{JSONArray("[$this]").getString(0)}.getOrDefault("")

@Composable fun StudioScreen(title:String,close:()->Unit,action:@Composable ()->Unit={},content:@Composable ColumnScope.()->Unit){
    androidx.compose.ui.window.Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(color=colors.background,modifier=Modifier.fillMaxSize()){
            Column(Modifier.fillMaxSize().imePadding()){
                Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
                    Glyph(icons.Close,"Закрыть",close)
                    Text(title,Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=21.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    action()
                }
                content()
            }
        }
    }
}

@Composable fun Live(b:Buffer,close:()->Unit){
    val s=b.s
    val path=b.path
    var pos by remember{mutableIntStateOf(-1)}
    var tag by remember{mutableStateOf("")}
    var line by remember{mutableIntStateOf(1)}
    var label by remember{mutableStateOf("Зажми элемент на странице")}
    var mode by remember{mutableIntStateOf(0)}
    var props by remember{mutableStateOf(emptyMap<String,String>())}
    var prompt by remember{mutableStateOf("")}
    var x by remember{mutableFloatStateOf(0f)}
    var y by remember{mutableFloatStateOf(0f)}
    var size by remember{mutableFloatStateOf(18f)}
    var radius by remember{mutableFloatStateOf(12f)}
    val marked=remember{java.util.concurrent.atomic.AtomicReference("")}
    val window=remember{web(s,b.dir,{n->if(n==path)marked.get() else null}){}}
    val dp=LocalDensity.current.density
    DisposableEffect(window){
        var touchX=0f
        var touchY=0f
        window.setOnTouchListener{_,event->touchX=event.x;touchY=event.y;false}
        window.setOnLongClickListener{
            val px=touchX/window.width.coerceAtLeast(1)
            val py=touchY/window.height.coerceAtLeast(1)
            window.evaluateJavascript("""(()=>{const e=document.elementFromPoint(innerWidth*$px,innerHeight*$py)?.closest('[data-axon-pos]');if(!e)return -1;
              if(window.__picked){window.__picked.style.cssText=window.__before}
              window.__picked=e;window.__before=e.style.cssText;e.style.outline='2px solid #5486ff';return Number(e.dataset.axonPos)})()"""){v->
                val index=v?.toIntOrNull()?:-1
                b.view.evaluateJavascript("studio.info($index)"){data->
                    runCatching{
                        val result=JSONObject(data)
                        tag=result.getString("tag");line=result.getInt("line");pos=index
                        props=emptyMap();x=0f;y=0f;mode=0;prompt=""
                    }.onFailure{pos=-1;label="Выбери элемент из исходного HTML"}
                }
            }
            true
        }
        b.view.evaluateJavascript("studio.mark()"){raw->
            val html=raw?.jsString().orEmpty()
            if(html.isBlank())label="В файле нет разметки"
            else {
                marked.set(html)
                window.loadUrl("https://preview.axon.invalid/"+android.net.Uri.encode(path,"/"))
            }
        }
        onDispose{window.stopLoading();window.destroy()}
    }
    fun set(k:String,v:String){
        props=props+(k to v)
        if(k=="motion"){
            val from=when(v){"rise"->"translateY(26px)";"zoom"->"scale(.8)";else->"none"}
            window.evaluateJavascript("window.__picked?.animate([{opacity:0,transform:'$from'},{opacity:1,transform:'none'}],{duration:500,easing:'ease-out'})",null)
        }else window.evaluateJavascript("window.__picked?.style.setProperty("+JSONObject.quote(k)+","+JSONObject.quote(v)+")",null)
    }
    StudioScreen("Axon Live",close,action={
        Button({
            b.view.evaluateJavascript("studio.patch($pos,"+JSONObject(props)+")"){ok->
                if(ok=="true"){b.act("jump",line.toString());close()}else s.toast("Файл изменился. Открой Live заново")
            }
        },enabled=pos>=0 && props.isNotEmpty()){Text("Применить")}
    }){
        AndroidView({window},Modifier.fillMaxWidth().weight(1f))
        Surface(Modifier.fillMaxWidth(),color=colors.surfaceContainer,shape=RoundedCornerShape(topStart=26.dp,topEnd=26.dp)){
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                if(pos<0)Text(label,Modifier.padding(12.dp))else{
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Text("<$tag>",Modifier.weight(1f),color=colors.primary,fontFamily=mono)
                        TextButton({close();b.act("jump",line.toString())}){Text("К строке $line  ↗")}
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        listOf("Цвет","Размер","Сдвиг","Движение","ИИ").forEachIndexed{i,t->FilterChip(mode==i,{mode=i},{Text(t)})}
                    }
                    when(mode){
                        0->listOf("background-color" to "Фон","color" to "Текст").forEach{(k,t)->
                            Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically){
                                Text(t,Modifier.width(58.dp))
                                (listOf("FFFFFF","151920")+presets).forEach{color->
                                    Box(Modifier.padding(4.dp).size(36.dp).background(hex(color),CircleShape).border(if(props[k]=="#$color")3.dp else 1.dp,colors.outline,CircleShape).clickable{set(k,"#$color")})
                                }
                            }
                        }
                        1->{
                            Sub("Шрифт · ${size.roundToInt()} px")
                            Slider(size,{size=it;set("font-size",it.roundToInt().toString()+"px")},valueRange=9f..76f)
                            Sub("Скругление · ${radius.roundToInt()} px")
                            Slider(radius,{radius=it;set("border-radius",it.roundToInt().toString()+"px")},valueRange=0f..64f)
                        }
                        2->Box(Modifier.fillMaxWidth().height(116.dp).background(colors.secondaryContainer,curve).pointerInput(pos){
                            detectDragGestures{event,d->event.consume();x+=d.x/dp;y+=d.y/dp;set("translate","${x.roundToInt()}px ${y.roundToInt()}px")}
                        },contentAlignment=Alignment.Center){Text("Перетащи здесь  ·  ${x.roundToInt()}, ${y.roundToInt()}")}
                        3->Row(Modifier.horizontalScroll(rememberScrollState())){
                            listOf("fade" to "Проявить","rise" to "Снизу","zoom" to "Масштаб").forEach{(kind,title)->
                                TextButton({set("motion",kind)}){Text(title)}
                            }
                        }
                        4->{
                            Field("Как изменить <$tag>?",prompt){prompt=it}
                            val url=s.prefs.getString("url",ENDPOINT)!!
                            Sub("На $url уйдут тег и описание")
                            Button({
                                val index=pos
                                val task="<$tag> "+prompt
                                s.task({
                                    val raw=ask(url,Vault(s.prefs).read(url),s.prefs.getString("model","gpt-4.1-mini")!!,task,null,true,
                                        "Return only JSON mapping CSS properties to string values. Allowed keys: background-color,color,font-size,border-radius,width,height,padding,opacity,letter-spacing,box-shadow,scale,rotate,transition,motion. For entry animations set motion to fade, rise or zoom. No URLs.")
                                    val obj=JSONObject(raw)
                                    obj.keys().asSequence().filter{it in listOf("background-color","color","font-size","border-radius","width","height","padding","opacity","letter-spacing","box-shadow","scale","rotate","transition","motion")}.associateWith{obj.getString(it)}.filterValues{v->v.length<180 && v.matches(Regex("[a-zA-Z0-9 #.,()%+-]+")) && !v.contains("url",true)}.also{require(it.isNotEmpty())}
                                }){data->if(index==pos)data.forEach{(k,v)->if(k!="motion" || v in listOf("fade","rise","zoom"))set(k,v)}}
                            },enabled=prompt.isNotBlank() && !s.loading){Text(if(s.loading)"Подготовка…" else "Показать вариант")}
                        }
                    }
                }
            }
        }
    }
}
