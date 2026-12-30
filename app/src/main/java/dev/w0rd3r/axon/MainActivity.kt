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


val Blue=Color(0xFFADC6FF)
val Mint=Color(0xFF80EDB9)
val Charcoal=Color(0xff101114)
val Panel=Color(0xff1C2029)
val Muted=Color(0xffB4BDCE)
val curve=RoundedCornerShape(22.dp)
val icons=Icons.Rounded
val colors @Composable get()=MaterialTheme.colorScheme
class MainActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0),SystemBarStyle.dark(0))
        val s=Session(this)
        setContent{
            s.scope=rememberCoroutineScope()
            val theme=if(s.dynamic && Build.VERSION.SDK_INT>=31) dynamicDarkColorScheme(this)
                else darkColorScheme(primary=Blue,onPrimary=Color(0xff10254d),secondaryContainer=Color(0xff354b72),surface=Charcoal,surfaceContainer=Panel,background=Charcoal)
            MaterialTheme(colorScheme=if(s.black)theme.copy(background=Color.Black,surface=Color.Black) else theme){
                Surface(Modifier.fillMaxSize(),color=colors.background){
                    Box(Modifier.safeDrawingPadding().imePadding()){
                        if(s.project==null) Home(s) else key(s.project){ Workspace(s,s.project!!) }
                        Dialogs(s)
                    }
                }
            }
            LaunchedEffect(Unit){
                if(s.auto && System.currentTimeMillis()-s.prefs.getLong("last",0)>86400000L)s.check(false)
            }
        }
    }
}
class Session(val ctx:MainActivity){
    val prefs=ctx.getSharedPreferences("prefs",0)
    val db=Projects(File(ctx.filesDir,"projects"))
    var list by mutableStateOf(db.projects().ifEmpty{listOf(db.create("Orbit",samples))})
    lateinit var scope:CoroutineScope
    var project by mutableStateOf<File?>(null)
    var page by mutableIntStateOf(0)
    var dialog by mutableStateOf("")
    var selected by mutableStateOf<File?>(null)
    var dynamic by mutableStateOf(prefs.getBoolean("monet",false))
    var black by mutableStateOf(prefs.getBoolean("black",false))
    var auto by mutableStateOf(prefs.getBoolean("auto",true))
    var wrap by mutableStateOf(prefs.getBoolean("wrap",true))
    var complete by mutableStateOf(prefs.getBoolean("complete",true))
    var enabled by mutableStateOf(prefs.getBoolean("enabled",true))
    var size by mutableIntStateOf(prefs.getInt("size",14))
    var release by mutableStateOf<Release?>(null)
    var downloaded by mutableStateOf<File?>(null)
    var loading by mutableStateOf(false)
    var pack by mutableStateOf(prefs.getString("pack","[]")!!)
    fun toast(t:String){Toast.makeText(ctx,t,Toast.LENGTH_SHORT).show()}
    fun error(e:Throwable){toast(e.message?.take(140)?:"Ошибка")}
    fun <T> task(block:()->T,then:(T)->Unit){
        if(loading)return
        loading=true
        scope.launch{
            try{then(withContext(Dispatchers.IO){block()})}catch(e:Exception){error(e)}
            finally{loading=false}
        }
    }
    fun open(d:File?){
        d?.setLastModified(System.currentTimeMillis())
        list=db.projects()
        dialog=""
        project=d
    }
    fun check(manual:Boolean){
        scope.launch{
            try{
                val r=withContext(Dispatchers.IO){latest()}
                prefs.edit().putLong("last",System.currentTimeMillis()).apply()
                release=r
                if(manual && r==null)toast("Установлена последняя версия")
            }catch(e:Exception){ if(manual)toast("Релиз недоступен • ${e.message}") }
        }
    }
    fun options():JSONObject{
        val items=if(enabled) JSONArray(pack) else JSONArray()
        if(enabled)listOf(Triple("js","log","console.log(\${1:value})"),Triple("py","pr","print(\${1:value})"),Triple("html","div","<div>\${1:text}</div>"),Triple("kt","fun","fun \${1:name}() {\n  \${2}\n}")).forEach{(e,l,b)->
            items.put(JSONObject().put("ext",e).put("label",l).put("body",b))
        }
        return JSONObject().put("size",size).put("black",black).put("wrap",wrap).put("complete",complete).put("snippets",items)
    }
}
@Composable fun Glyph(icon:ImageVector,label:String,action:()->Unit){
    IconButton(onClick=action){Icon(icon,label)}
}
@Composable fun Title(t:String){Text(t,fontSize=23.sp,fontWeight=FontWeight.Bold)}
@Composable fun Sub(t:String){Text(t,color=Muted,fontSize=14.sp,maxLines=2,overflow=TextOverflow.Ellipsis)}
@Composable fun OrbitArt(){
    Canvas(Modifier.size(132.dp,105.dp)){
        val c=Offset(size.width*.57f,size.height*.73f)
        val r=size.height*.34f
        drawCircle(Brush.linearGradient(listOf(Blue,Color(0xff426BFD),Color(0xff223BB1)),c-Offset(r,r),c+Offset(r,r)),r,c)
        rotate(-26f,c){
            listOf(.9f,1.35f,1.85f).forEachIndexed{i,f->
                drawOval(Blue.copy(alpha=.85f),c-Offset(r*(1.55f+i*.32f),r*f*.52f),Size(r*(3.10f+i*.64f),r*f*1.04f),style=Stroke(1.dp.toPx()))
            }
            drawCircle(Mint,5.dp.toPx(),c-Offset(r*.65f,r*.93f))
        }
    }
}
@Composable fun Home(s:Session) {
    val pages=listOf("Проекты","Ассистент","Плагины","Настройки")
    val symbols=listOf(icons.Folder,icons.AutoAwesome,icons.Extension,icons.Settings)
    var query by remember{mutableStateOf("")}
    var search by remember{mutableStateOf(false)}
    var reverse by remember{mutableStateOf(false)}
    val importDoc=rememberLauncherForActivityResult(OpenDocument()){uri->if(uri!=null)s.task({
        val name=s.ctx.contentResolver.query(uri,null,null,null,null)?.use{if(it.moveToFirst())it.getString(it.getColumnIndexOrThrow("_display_name"))else null}?:"project.zip"
        s.ctx.contentResolver.openInputStream(uri)!!.use{
            if(name.endsWith(".zip",true))s.db.unpack(name.dropLast(4),it)
            else s.db.create(name.substringBeforeLast('.').ifEmpty{"Source"},mapOf(name to it.bounded(MAX_TEXT).decodeToString(throwOnInvalidSequence=true)))
        }
    },s::open)}
    val export=rememberLauncherForActivityResult(CreateDocument("application/zip")){uri->
        val p=s.selected
        if(uri!=null && p!=null)s.task({s.ctx.contentResolver.openOutputStream(uri)!!.use{p.archive(it)}}){s.toast("ZIP сохранён")}
    }
    if(s.dialog=="export"){
        LaunchedEffect(Unit){s.dialog="";export.launch(s.selected!!.name+".zip")}
    }
    BackHandler(s.page!=0 || search){s.page=0;search=false;query=""}
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().padding(start=16.dp,end=12.dp,top=10.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically){
            Image(painterResource(R.drawable.mark),null,Modifier.size(37.dp))
            Text("Axon IDE",Modifier.weight(1f).padding(start=10.dp),fontSize=22.sp,fontWeight=FontWeight.Bold)
            if(s.page==0)Glyph(icons.Search,"Поиск"){search=!search;query=""}
            Surface(onClick={s.page=3},shape=CircleShape,color=colors.secondaryContainer,modifier=Modifier.size(38.dp)){
                Box(contentAlignment=Alignment.Center){Text("W",fontWeight=FontWeight.Bold)}
            }
        }
        if(s.loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(s.release!=null)TextButton(onClick={s.dialog="update"}){Text("Доступна Axon ${s.release!!.tag}  •  Обновить")}
        Crossfade(s.page,Modifier.weight(1f),label="pages"){page->
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(14.dp,6.dp,14.dp,24.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                item {Text(pages[page],Modifier.padding(vertical=9.dp),fontSize=32.sp,fontWeight=FontWeight.Bold)}
                when(page){
                    0->{
                        item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Button({s.dialog="create"},Modifier.weight(1f).height(58.dp),shape=curve,contentPadding=PaddingValues(4.dp)){
                                Icon(icons.Add,null);Text(" Новый проект",fontWeight=FontWeight.Bold,fontSize=16.sp)
                            }
                            listOf(icons.FolderOpen,icons.AccountTree).forEachIndexed{i,icon->
                                Surface(onClick={if(i==0)importDoc.launch(arrayOf("*/*"))else s.dialog="github"},shape=curve,color=colors.surfaceContainer,modifier=Modifier.size(58.dp)){
                                    Box(contentAlignment=Alignment.Center){Icon(icon,if(i==0)"Импорт файла или ZIP" else "GitHub",Modifier.size(27.dp))}
                                }
                            }
                        }}
                        if(search)item{Field("Имя проекта",query){query=it}}
                        val first=s.list.firstOrNull()
                        if(first!=null && !search)item{
                            Spacer(Modifier.height(15.dp));Title("Продолжить");Spacer(Modifier.height(10.dp))
                            Surface({s.open(first)},shape=RoundedCornerShape(29.dp),color=colors.surfaceContainer){
                                Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color.Transparent,colors.primary.copy(alpha=.11f)))),verticalAlignment=Alignment.CenterVertically){
                                    Column(Modifier.weight(1f).padding(start=21.dp)){
                                        Text(first.name,fontSize=23.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                                        Sub(s.prefs.getString("last/${first.name}",null)?:first.paths().firstOrNull().orEmpty())
                                    }
                                    OrbitArt()
                                }
                            }
                        }
                        item{Row(verticalAlignment=Alignment.CenterVertically){Title("Недавние");Spacer(Modifier.weight(1f));Glyph(icons.Sort,"Порядок"){reverse=!reverse}}}
                        val rows=s.list.filter{it.name.contains(query,true)}.let{if(reverse)it.reversed() else it}
                        items(rows,key={it.path}){p->
                            val paths=remember(p,s.list){p.paths()}
                            val ext=paths.firstOrNull()?.substringAfterLast('.')?.uppercase().orEmpty()
                            Surface({s.open(p)},shape=curve,color=colors.surfaceContainer,modifier=Modifier.animateItem()){
                                Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically){
                                    val accent=when(ext){"HTML"->Color(0xffff9866);"PY"->Color(0xffffd66b);"KT"->Color(0xffceacff);"JS"->Mint;else->Blue}
                                    Box(Modifier.size(45.dp).background(accent.copy(alpha=.12f),RoundedCornerShape(16.dp)),contentAlignment=Alignment.Center){
                                        Text(if(ext=="HTML")"</>" else ext.take(3),color=accent,fontWeight=FontWeight.Bold,fontFamily=FontFamily.Monospace)
                                    }
                                    Column(Modifier.weight(1f).padding(start=12.dp)){
                                        Text(p.name,fontWeight=FontWeight.Bold,fontSize=18.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                                        Sub("$ext  ·  ${android.text.format.DateUtils.getRelativeTimeSpanString(p.lastModified())}")
                                    }
                                    Glyph(icons.MoreVert,"Проект"){s.selected=p;s.dialog="manage"}
                                }
                            }
                        }
                    }
                    1->item{Assistant(s,null,null)}
                    2->item{Plugins(s)}
                    3->item{Settings(s)}
                }
            }
        }
        NavigationBar(containerColor=colors.surfaceContainer,windowInsets=WindowInsets(0,0,0,0)){
            pages.forEachIndexed{i,name->
                NavigationBarItem(s.page==i,{s.page=i},{Icon(symbols[i],name)},label={Text(name,fontSize=11.sp,maxLines=1)})
            }
        }
    }
}
