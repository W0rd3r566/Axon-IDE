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


import java.io.ByteArrayInputStream

private fun mime(file:String)=when(file.substringAfterLast('.').lowercase()){
    "js","mjs"->"application/javascript"
    "html","htm"->"text/html"
    "css"->"text/css"
    "woff2"->"font/woff2"
    "svg"->"image/svg+xml"
    else->MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.substringAfterLast('.'))?:"text/plain"
}
private fun web(s:Session,project:File?,ready:(WebView)->Unit):WebView {
    val host=if(project==null)"editor.axon.invalid" else "preview.axon.invalid"
    return WebView(s.ctx).apply {
        setBackgroundColor(hex(s.look.ink.first()).toArgb())
        settings.apply{
            javaScriptEnabled=true
            allowFileAccess=false
            allowContentAccess=false
            blockNetworkLoads=true
            cacheMode=WebSettings.LOAD_NO_CACHE
            mediaPlaybackRequiresUserGesture=true
            setGeolocationEnabled(false)
        }
        webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(v:WebView,r:WebResourceRequest):Boolean =
                project==null || r.url.scheme!="https" || r.url.host!=host
            override fun shouldInterceptRequest(v:WebView,r:WebResourceRequest):WebResourceResponse {
                return runCatching{
                    val url=r.url
                    require(url.scheme=="https" && url.host==host && r.method=="GET")
                    val path=url.path!!.removePrefix("/").ifEmpty{"index.html"}
                    require(path.split('/').none{it==".."})
                    val data=project?.child(path)?.inputStream()?:s.ctx.assets.open(path)
                    val headers=mutableMapOf("Cache-Control" to "no-store")
                    if(project!=null)headers["Content-Security-Policy"]="default-src 'self' data: blob: 'unsafe-inline' 'unsafe-eval'; connect-src 'self'; worker-src 'none'; frame-src 'none'; object-src 'none'; form-action 'none'; base-uri 'none'"
                    WebResourceResponse(mime(path),"UTF-8",200,"OK",headers,data)
                }.getOrElse{WebResourceResponse("text/plain","utf-8",404,"Not Found",emptyMap(),ByteArrayInputStream(byteArrayOf()))}
            }
            override fun onPageFinished(v:WebView,url:String){ready(v)}
        }
    }
}
class Buffer(val s:Session,val dir:File) {
    var path by mutableStateOf("")
    var cursor by mutableStateOf("1:1")
    var ready by mutableStateOf(false)
    val tabs=mutableStateListOf<String>()
    var savingError by mutableStateOf("")
    val view=web(s,null){ready=true}
    val prefsKey="last/${dir.name}"
    var taskId=0
    var command by mutableStateOf<Action?>(null)
    var result by mutableStateOf<String?>(null)
    var success by mutableStateOf(false)
    fun preview(action:Action){
        command=action
        result=null
        success=false
        taskId++
        view.evaluateJavascript("editor.preview($taskId,${JSONObject.quote(action.scope)},${JSONObject.quote(action.run)})",null)
    }
    fun discard(){
        taskId++
        command=null
        result=null
        view.evaluateJavascript("editor.discard()",null)
    }
    fun applyCommand(){
        view.evaluateJavascript("editor.apply($taskId)"){ok->
            if(ok!="true")s.toast("Файл изменился. Повтори команду")
        }
    }
    init {
        view.addJavascriptInterface(object{
            @JavascriptInterface fun preview(id:Int,ok:Boolean,message:String){
                view.post{if(id==taskId){success=ok;result=message}}
            }
            @JavascriptInterface fun save(name:String,text:String){
                runCatching{
                    val file=dir.child(name)
                    require(file.isFile)
                    if(file.length()!=text.toByteArray().size.toLong() || file.readText()!=text)file.writeSource(text)
                    view.post{savingError=""}
                }.onFailure{e->view.post{savingError=e.message?:"Ошибка записи"}}
            }
            @JavascriptInterface fun position(line:Int,col:Int){view.post{cursor="$line:$col"}}
        },"Axon")
        view.loadUrl("https://editor.axon.invalid/editor.html")
    }
    fun open(name:String){
        runCatching{
            val text=dir.child(name).sourceText()
            val js="editor.load(${JSONObject.quote(name)},${JSONObject.quote(text)},${s.options()})"
            if(name !in tabs)tabs.add(name)
            path=name
            s.prefs.edit().putString(prefsKey,name).apply()
            view.evaluateJavascript(js,null)
        }.onFailure(s::error)
    }
    fun act(cmd:String,arg:String=""){
        view.requestFocus()
        view.evaluateJavascript("editor.command(${JSONObject.quote(cmd)},${JSONObject.quote(arg)})",null)
    }
    fun flush(next:()->Unit){
        if(!ready||path==""){next();return}
        view.evaluateJavascript("editor.push()"){ if(savingError.isEmpty())next() else s.toast(savingError) }
    }
}
@Composable fun Output(s:Session,dir:File,name:String,close:()->Unit){
    val ext=name.substringAfterLast('.').lowercase()
    val script=ext in listOf("js","lua","py","mjs")
    var logs by remember{mutableStateOf("")}
    var show by remember{mutableStateOf(false)}
    val window=remember{
        web(s,if(script)null else dir){w->
            if(script)runCatching{
                val text=dir.child(name).sourceText()
                w.evaluateJavascript("execute('$ext',${JSONObject.quote(text)})",null)
            }.onFailure(s::error)
        }.apply{
            webChromeClient=object:WebChromeClient(){
                override fun onConsoleMessage(msg:ConsoleMessage):Boolean{
                    if(logs.length<15000)logs+="${msg.lineNumber()}  ${msg.message().take(500)}\n"
                    return true
                }
            }
            loadUrl(if(script)"https://editor.axon.invalid/run.html" else "https://preview.axon.invalid/"+android.net.Uri.encode(name,"/"))
        }
    }
    DisposableEffect(window){onDispose{window.stopLoading();window.destroy()}}
    Surface(Modifier.fillMaxSize()){
        Column{
            Row(verticalAlignment=Alignment.CenterVertically){
                Glyph(icons.Close,"Закрыть",close)
                Text(name,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                if(!script)Glyph(icons.Terminal,"Консоль"){show=!show}
                Glyph(icons.Refresh,"Повторить"){logs="";window.reload()}
            }
            AndroidView({window},Modifier.fillMaxWidth().weight(1f))
            if(show)Text(logs.ifEmpty{"Нет сообщений"},Modifier.fillMaxWidth().height(160.dp).verticalScroll(rememberScrollState()).padding(12.dp),fontFamily=mono)
        }
    }
}
@Composable fun Workspace(s:Session,dir:File) {
    val b=remember{Buffer(s,dir)}
    var panel by remember{mutableStateOf("")}
    var run by remember{mutableStateOf("")}
    var source by remember{mutableStateOf("")}
    var menu by remember{mutableStateOf(false)}
    var terminal by remember{mutableStateOf(false)}
    var log by remember{mutableStateOf("Axon • help для списка команд\n")}
    var cmd by remember{mutableStateOf("")}
    var newName by remember{mutableStateOf("")}
    val keyboard=LocalSoftwareKeyboardController.current
    val paths=remember(panel){dir.paths()}
    LaunchedEffect(b.ready){
        if(b.ready){
            val name=s.prefs.getString(b.prefsKey,null)?.takeIf{it in paths}?:paths.firstOrNull{runCatching{dir.child(it).sourceText()}.isSuccess}
            if(name!=null)b.open(name) else panel="files"
        }
    }
    DisposableEffect(b){onDispose{b.view.stopLoading();b.view.destroy()}}
    fun hide(){keyboard?.hide();b.view.clearFocus()}
    fun back(){
        when{
            run!=""->run=""
            terminal->terminal=false
            else->b.flush{hide();s.open(null)}
        }
    }
    fun launch(preview:Boolean=false){
        hide()
        b.flush{
            val ext=b.path.substringAfterLast('.').lowercase()
            val index=b.path.substringBeforeLast('/',"").let{if(it=="")"index.html" else "$it/index.html"}
            when{
                ext in listOf("html","htm")->run=b.path
                !preview && ext in listOf("js","mjs","py","lua")->run=b.path
                (preview||ext=="css") && index in paths->run=index
                (preview||ext=="css") && "index.html" in paths->run="index.html"
                else->s.toast("Запуск доступен для HTML, JS, Python и Lua")
            }
        }
    }
    BackHandler{back()}
    Box(Modifier.fillMaxSize()){
        Column(Modifier.fillMaxSize()){
            Row(Modifier.fillMaxWidth().height(56.dp),verticalAlignment=Alignment.CenterVertically){
                Glyph(icons.Menu,"Файлы"){hide();panel="files"}
                Column(Modifier.weight(1f)){Text(dir.name,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis);Sub(displayNamesForFile(b.path))}
                if(b.ready && b.path.isNotEmpty())Glyph(icons.Extension,"Команды плагинов"){
                    keyboard?.hide()
                    panel="extensions"
                }
                Glyph(icons.AutoAwesome,"Ассистент"){hide();b.flush{
                    source=if(b.path.isEmpty())"" else dir.child(b.path).sourceText()
                    panel="ai"
                }}
                FilledIconButton({launch()},Modifier.size(46.dp,38.dp),shape=RoundedCornerShape(14.dp)){Icon(icons.PlayArrow,"Запуск")}
                Box{
                    Glyph(icons.MoreVert,"Действия"){menu=true}
                    DropdownMenu(menu,{menu=false}){
                        listOf("Новый файл","Найти и заменить","Отменить","Повторить","Подсказки","К проектам").forEachIndexed{i,t->
                            DropdownMenuItem({Text(t)},{
                                menu=false
                                when(i){0->panel="new";5->{terminal=false;b.flush{hide();s.open(null)}};else->b.act(listOf("","search","undo","redo","complete")[i])}
                            })
                        }
                    }
                }
            }
            val scroll=rememberScrollState()
            LaunchedEffect(b.path){if(b.tabs.lastOrNull()==b.path)scroll.scrollTo(scroll.maxValue)}
            Row(Modifier.fillMaxWidth().background(colors.surfaceContainer).horizontalScroll(scroll)){
                b.tabs.forEach{name->
                    val active=b.path==name
                    Column{
                        Row(Modifier.height(43.dp).clickable{if(!active)b.open(name)}.padding(start=12.dp,end=6.dp),verticalAlignment=Alignment.CenterVertically){
                            Logo(language(name),18.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(name.substringAfterLast('/'),fontSize=14.sp,color=if(active)colors.primary else Muted,fontWeight=FontWeight.Medium)
                            if(active && b.tabs.size>1)Icon(icons.Close,"Закрыть вкладку",Modifier.padding(start=8.dp).size(23.dp).clickable{b.flush{b.tabs.remove(name);b.open(b.tabs.last())}})
                        }
                        AnimatedVisibility(active,enter=expandHorizontally(expandFrom=Alignment.Start),exit=shrinkHorizontally()){
                            Box(Modifier.height(2.dp).width(86.dp).background(colors.primary))
                        }
                    }
                }
            }
            AndroidView({b.view},Modifier.fillMaxWidth().weight(1f))
            if(b.savingError!="")Text(b.savingError,color=colors.error)
            Row(Modifier.fillMaxWidth().background(colors.surfaceContainer).height(42.dp).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                TextButton({terminal=!terminal;hide()}){Icon(icons.Terminal,null,Modifier.size(20.dp));Text("  Терминал")}
                TextButton({launch(true)}){Icon(icons.Visibility,null,Modifier.size(20.dp));Text("  Превью")}
                Sub(b.cursor)
            }
            if(terminal){
                Text(log,Modifier.fillMaxWidth().height(94.dp).verticalScroll(rememberScrollState()).padding(8.dp),fontFamily=mono,fontSize=13.sp,color=colors.primary)
                Row(verticalAlignment=Alignment.CenterVertically){
                    OutlinedTextField(cmd,{cmd=it},Modifier.weight(1f),singleLine=true,prefix={Text("> ")})
                    Glyph(icons.Send,"Выполнить"){
                        val c=cmd.trim();cmd=""
                        when(c){"clear"->log="";"run"->launch();else->b.flush{
                            log=(log+"> $c\n"+runCatching{consoleCommand(dir,c)}.getOrElse{it.message.orEmpty()}+"\n").takeLast(16000)
                        }}
                    }
                }
            }else if(s.look.keys) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(5.dp),horizontalArrangement=Arrangement.spacedBy(5.dp)){
                listOf("Tab","<",">","/","=","\"","{","}","←","→","(",")","[","]",";","'"," :","_").forEach{key->
                    Box(Modifier.background(colors.surfaceContainer,RoundedCornerShape(10.dp)).clickable{
                        when(key){"←"->b.act("left");"→"->b.act("right");else->b.act("insert",if(key=="Tab")" ".repeat(s.look.tab) else key.trim())}
                    }.size(if(key=="Tab")48.dp else 34.dp,37.dp),contentAlignment=Alignment.Center){Text(key)}
                }
            }
        }
        AnimatedContent(run,transitionSpec={
            if(s.look.still) EnterTransition.None togetherWith ExitTransition.None else (fadeIn()+slideInVertically{it/10}) togetherWith fadeOut()
        },label="output"){target->
            if(target!="")Output(s,dir,target){run=""}
        }
    }
    val close={panel=""}
    when(panel){
        "extensions"->CommandPalette(b,close)
        "files"->Popup("Файлы",close){
            TextButton({panel="new"}){Icon(icons.Add,null);Text("Новый файл")}
            paths.forEach{p->
                Row(Modifier.fillMaxWidth().clickable{if(p!=b.path)b.open(p);close()}.padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                    Logo(language(p),21.dp)
                    Text(p,Modifier.padding(start=12.dp),color=if(p==b.path)colors.primary else colors.onSurface)
                }
            }
            TextButton({close();b.flush{s.open(null)}}){Text("К проектам")}
        }
        "new"->Popup("Новый файл",close){
            Field("Например, src/main.py",newName){newName=it}
            Button({
                runCatching{
                    val name=newName.trim()
                    dir.child(name).apply{parentFile!!.mkdirs();require(createNewFile()){"Имя занято"}}
                    b.open(name);newName="";close()
                }.onFailure(s::error)
            }){Text("Создать")}
        }
        "ai"->Popup("Ассистент",close){
            Assistant(s,source){code->
                if(code.toByteArray().size<=MAX_TEXT){b.act("replace",code);close()}else s.toast("Больше 600 КБ")
            }
        }
    }
}
