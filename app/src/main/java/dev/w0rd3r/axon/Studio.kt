package dev.w0rd3r.axon

import android.content.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import java.util.concurrent.TimeUnit

@Composable fun ProjectTree(b:Buffer,paths:List<String>,open:(String)->Unit){
    val folded=remember{mutableStateListOf<String>()}
    val folders=remember(paths){
        paths.flatMap{p->p.indices.filter{p[it]=='/'}.map{p.take(it)}}.distinct()
    }
    val bounds=remember{mutableMapOf<String,Rect>()}
    var target by remember{mutableStateOf<String?>(null)}
    var dragging by remember{mutableStateOf("")}
    var move by remember{mutableStateOf<Pair<String,String>?>(null)}
    val rows=remember(paths){listOf("")+(paths+folders).sortedBy{it.replace("/","\u0001")}}
    rows.forEach{n->
        if(folded.none{n.startsWith("$it/")})key(n){
            val folder=n==""||n in folders
            DisposableEffect(n){onDispose{bounds.remove(n)}}
            Row(Modifier.fillMaxWidth().onGloballyPositioned{bounds[n]=it.boundsInRoot()}
                .background(if(target==n||b.path==n)colors.secondaryContainer else Color.Transparent,curve)
                .then(if(folder)Modifier else Modifier.pointerInput(n){
                    var point=Offset.Zero
                    detectDragGesturesAfterLongPress(
                        onDragStart={dragging=n;point=(bounds[n]?.topLeft?:Offset.Zero)+it},
                        onDragEnd={
                            target?.let{d->
                                val dst=(if(d.isEmpty())"" else "$d/")+n.substringAfterLast('/')
                                if(n!=dst)move=n to dst
                            }
                            target=null;dragging=""
                        },onDragCancel={target=null;dragging=""}
                    ){event,delta->
                        event.consume();point+=delta
                        target=bounds.entries.firstOrNull{(k,r)->(k==""||k in folders)&&r.contains(point)}?.key
                    }
                }).clickable{
                    if(!folder)open(n) else if(n!=""){if(!folded.remove(n))folded.add(n)}
                }.padding(start=(6+12*n.count{it=='/'}).dp,top=9.dp,bottom=9.dp),
                verticalAlignment=Alignment.CenterVertically){
                if(folder)Icon(if(n in folded)icons.Folder else icons.FolderOpen,null,Modifier.size(20.dp))
                else Logo(language(n),19.dp)
                Text(n.substringAfterLast('/').ifEmpty{b.dir.name},Modifier.padding(start=8.dp),fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
    }
    if(dragging!="")Sub(dragging)
    move?.let{(src,dst)->
        AlertDialog(onDismissRequest={move=null},title={Text("Переместить файл?")},text={Text("$src → $dst")},
            confirmButton={TextButton({
                move=null
                b.flush{
                    runCatching{
                        val out=b.dir.child(dst)
                        check(!out.exists()){"Файл уже существует"}
                        // Keep the active buffer valid until the replacement document is loaded.
                        check(b.dir.child(src).renameTo(out)){"Не удалось перенести"}
                        b.tabs.remove(src)
                        b.s.prefs.edit().putString(b.prefsKey,if(b.path==src)dst else b.path)
                            .putString(b.tabKey,JSONArray((b.tabs+dst).distinct()).toString()).apply()
                        b.ready=false
                        b.view.loadUrl("https://editor.axon.invalid/editor.html")
                        open("")
                    }.onFailure(b.s::error)
                }
            }){Text("Переместить")}},
            dismissButton={TextButton({move=null}){Text("Отмена")}})
    }
}

@Composable fun ProjectOptions(b:Buffer,close:()->Unit){
    val s=b.s
    val p=s.prefs
    val key="palette/"+b.dir.name
    val custom="vs/"+b.dir.name
    var theme by remember{mutableIntStateOf(p.getInt(key,-1))}
    var ai by remember{mutableStateOf(b.enabledAI)}
    var server by remember{mutableStateOf(b.server)}
    var icon by remember{mutableStateOf(p.getString("logo/"+b.path.substringAfterLast('.'),"").orEmpty())}
    val pick=rememberLauncherForActivityResult(OpenDocument()){uri->
        if(uri!=null)s.task({
            val root=JSONObject(s.ctx.contentResolver.openInputStream(uri)!!.use{it.bounded(900000)}.decodeToString())
            val colors=root.getJSONObject("colors")
            val palette=s.look.ink.toMutableList()
            fun set(i:Int,v:String){if(v.matches(Regex("#[0-9a-fA-F]{6}")))palette[i]=v.drop(1)}
            mapOf(0 to "editor.background",1 to "editor.foreground",8 to "editor.lineHighlightBackground",9 to "editor.selectionBackground").forEach{(i,name)->set(i,colors.optString(name))}
            val tokens=root.optJSONArray("tokenColors")?:JSONArray()
            for(i in 0 until tokens.length()){
                val t=tokens.optJSONObject(i)?:continue
                val scope=t.optString("scope")
                val fg=t.optJSONObject("settings")?.optString("foreground")?:continue
                listOf("keyword","string","entity.name.type","constant.numeric","entity.name.function","comment").forEachIndexed{j,name->if(name in scope)set(j+2,fg)}
            }
            JSONArray(palette).toString()
        }){p.edit().putString(custom,it).apply();theme=-2}
    }
    Popup("Проект",close){
        Sub("Тема редактора · "+b.dir.name)
        Row(Modifier.horizontalScroll(rememberScrollState())){
            (listOf("Общая")+codeNames).forEachIndexed{i,t->FilterChip(theme==i-1,{theme=i-1},{Text(t)})}
        }
        TextButton({pick.launch(arrayOf("*/*"))}){Text(if(theme == -2)"Тема VS Code загружена" else "Импорт темы VS Code · JSON")}
        Sub("Значок для ."+b.path.substringAfterLast('.'))
        Row(Modifier.horizontalScroll(rememberScrollState())){
            TextButton({icon=""}){Text("Авто")}
            remember{s.ctx.assets.list("generated/icons").orEmpty()}.forEach{f->
                val id=f.removeSuffix(".png")
                IconButton({icon=id},modifier=Modifier.background(if(icon==id)colors.primaryContainer else Color.Transparent,CircleShape)){Logo(id,24.dp)}
            }
        }
        Toggle("Автодополнение с ИИ",ai){ai=it}
        Text("При паузе в наборе до 2000 символов вокруг курсора уйдут на "+p.getString("url",ENDPOINT)+". Принять подсказку можно клавишей Tab.",fontSize=13.sp)
        Field("LSP · wss://",server){server=it.trim()}
        Text("Если указать сервер, он получит путь и текст открытого файла для подсказок. Оба подключения действуют до выхода из проекта.",fontSize=13.sp)
        Button({
            if(server.isNotBlank() && (!server.startsWith("wss://")||android.net.Uri.parse(server).host.isNullOrBlank()))s.toast("Нужен адрес wss://")
            else b.flush{
                p.edit().putInt(key,theme).putString("logo/"+b.path.substringAfterLast('.'),icon).apply()
                b.resetNetwork();b.enabledAI=ai;b.server=server
                b.ready=false;b.view.loadUrl("https://editor.axon.invalid/editor.html");close()
            }
        }){Text("Применить")}
    }
}

@Composable fun LocalShell(b:Buffer,close:()->Unit){
    var line by remember{mutableStateOf("")}
    var output by remember{mutableStateOf("")}
    var cwd by remember{mutableStateOf(b.dir)}
    var job by remember{mutableStateOf<Job?>(null)}
    val scope=rememberCoroutineScope()
    Popup("Android sh",close){
        Sub("Команды выполняются с правами Axon. Запускай только доверенный код.")
        Text("~"+cwd.path.removePrefix(b.dir.path),fontFamily=mono)
        if(output.isNotEmpty())CodeCard(output.takeLast(8000))
        Field("Команда",line){line=it}
        Button({
            val command=line.trim()
            line=""
            job=scope.launch{
                yield()
                val result=runCatching{
                    if(command=="cd" || command.startsWith("cd ")){
                        val next=if(command=="cd")b.dir else File(cwd,command.drop(3).trim()).canonicalFile
                        require(next.isDirectory && next.toPath().startsWith(b.dir.toPath()))
                        cwd=next
                        ""
                    }else withContext(Dispatchers.IO){
                        val tmp=File.createTempFile("shell","log",b.s.ctx.cacheDir)
                        try{
                            val proc=ProcessBuilder("/system/bin/sh","-c",command).directory(cwd)
                                .redirectErrorStream(true).redirectOutput(tmp).start()
                            proc.outputStream.close()
                            try{
                                repeat(300){
                                    ensureActive()
                                    if(proc.waitFor(50,TimeUnit.MILLISECONDS))return@withContext tmp.inputStream().use{val bytes=ByteArray(30000);val size=it.read(bytes);bytes.decodeToString(0,maxOf(size,0))}
                                    if(tmp.length()>200000)error("Лимит вывода")
                                }
                                error("Лимит 15 секунд")
                            }finally{if(proc.isAlive)proc.destroyForcibly()}
                        }finally{tmp.delete()}
                    }
                }.getOrElse{it.message.orEmpty()}
                output=if(command=="clear")"" else (output+"\n$ "+command+"\n"+result).takeLast(8000)
                job=null
            }
        },enabled=line.isNotBlank() && job==null){Text("Выполнить")}
        if(job!=null)TextButton({job?.cancel()}){Text("Остановить")}
    }
}
