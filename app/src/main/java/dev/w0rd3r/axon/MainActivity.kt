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
val icons=Icons.Rounded
val colors @Composable get()=MaterialTheme.colorScheme
class MainActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0),SystemBarStyle.dark(0))
        val s=Session(this)
        setContent{
            s.scope=rememberCoroutineScope()
            AxonTheme(s){
                Surface(Modifier.fillMaxSize(),color=colors.background){
                    Box(Modifier.safeDrawingPadding().imePadding()){
                        AnimatedContent(s.project,transitionSpec={
                            if(s.look.still) EnterTransition.None togetherWith ExitTransition.None
                            else if(s.look.fast) (slideInHorizontally(androidx.compose.animation.core.tween(145)){it/8}+fadeIn(androidx.compose.animation.core.tween(110))) togetherWith fadeOut(androidx.compose.animation.core.tween(100))
                            else if (targetState!=null)
                                (slideInHorizontally { it/4 } + fadeIn()) togetherWith (scaleOut(targetScale=.96f) + fadeOut())
                            else (scaleIn(initialScale=.96f) + fadeIn()) togetherWith (slideOutHorizontally { it/4 } + fadeOut())
                        },label="workspace"){ dir ->
                            if(dir==null) Home(s) else Workspace(s,dir)
                        }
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
    init {
        if (!prefs.getBoolean("demoRetired", false)) {
            runCatching { if (db.retireDemo()) prefs.edit().remove("last/Orbit").apply() }
            prefs.edit().putBoolean("demoRetired",true).apply()
        }
    }
    var list by mutableStateOf(db.projects())
    val extensions=ExtensionStore(ctx)
    lateinit var scope:CoroutineScope
    var project by mutableStateOf<File?>(null)
    var settingsPage by mutableIntStateOf(0)
    var page by mutableIntStateOf(0)
    var dialog by mutableStateOf("")
    var selected by mutableStateOf<File?>(null)
    private var style by mutableStateOf(Look.read(prefs))
    var look:Look
        get()=style
        set(value){style=value; value.save(prefs)}
    var auto by mutableStateOf(prefs.getBoolean("auto",true))
    var wrap by mutableStateOf(prefs.getBoolean("wrap",true))
    var haptics by mutableStateOf(prefs.getBoolean("vibrate",true))
    var complete by mutableStateOf(prefs.getBoolean("complete",true))

    var size by mutableIntStateOf(prefs.getInt("size",14))
    var release by mutableStateOf<Release?>(null)
    var downloaded by mutableStateOf<File?>(null)
    var loading by mutableStateOf(false)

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
        val items=JSONArray()
        extensions.active().forEach { plugin -> plugin.snippets.forEach { items.put(it) } }
        return JSONObject().put("size",size).put("black",look.mode==2).put("ink",JSONArray(look.ink)).put("numbers",look.numbers).put("tab",look.tab).put("wrap",wrap).put("complete",complete).put("snippets",items)
            .put("map",prefs.getBoolean("map",false)).put("rails",prefs.getBoolean("rails",true)).put("font",File(ctx.filesDir,"custom.ttf").exists())
            .put("todos",extensions.on("axon.tasks")).put("swatches",extensions.on("axon.colors"))
    }
}
@Composable fun Glyph(icon:ImageVector,label:String,action:()->Unit){
    IconButton(onClick=action){Icon(icon,label)}
}
@Composable fun Title(t:String){Text(t,fontSize=23.sp,fontWeight=FontWeight.Bold)}
@Composable fun Sub(t:String){Text(t,color=Muted,fontSize=14.sp,maxLines=2,overflow=TextOverflow.Ellipsis)}
