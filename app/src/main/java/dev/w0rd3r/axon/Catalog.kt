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


import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.animation.core.*

private val pictures=mapOf("axon.kotlin" to "kotlin","axon.python" to "python","axon.web" to "html5",
    "axon.markdown" to "markdown","axon.json" to "json")

@Composable fun ExtensionMark(item:Extension,small:Boolean=false){
    val logo=pictures[item.id]?.takeIf{item.snippets.isEmpty()}
    val icon=when(item.id){
        "axon.lines"->icons.FormatLineSpacing
        "axon.colors"->icons.Palette
        "axon.tasks"->icons.Checklist
        else -> if(item.snippets.isNotEmpty()) icons.Code else icons.Extension
    }
    val color=when(item.id){
        "axon.tasks"->Color(0xFFFFCF85)
        "axon.colors"->Mint
        else->colors.primary
    }
    Box(Modifier.size(if(small)36.dp else 46.dp).background(color.copy(.105f),RoundedCornerShape(32)),
        contentAlignment=Alignment.Center){
        if(logo!=null)Logo(logo,if(small)22.dp else 27.dp)
        else Icon(icon,null,tint=color,modifier=Modifier.size(if(small)20.dp else 26.dp))
    }
}
@Composable private fun Details(x:Extension) {
    Row(verticalAlignment=Alignment.CenterVertically){
        ExtensionMark(x)
        Column(Modifier.padding(start=12.dp)){Text(x.name,fontWeight=FontWeight.Bold);Sub("${x.id}  ·  ${x.version}")}
    }
    Text(x.description,fontSize=15.sp,color=Muted)
    if(x.commands.isNotEmpty()){
        Text("Команды",fontWeight=FontWeight.Bold)
        x.commands.forEach{
            Column{Text(it.title,fontSize=15.sp);Sub("${it.ext}  ·  ${it.scopeName}")}
        }
    }
    if(x.snippets.isNotEmpty()){
        Text("Подсказки",fontWeight=FontWeight.Bold)
        Text(x.snippets.joinToString("   "){it.getString("label")+" ("+it.getString("ext")+")"},fontSize=14.sp,color=Muted)
    }
}
@Composable fun CodeCard(code:String){
    SelectionContainer{
        Text(code,Modifier.fillMaxWidth().background(colors.background,RoundedCornerShape(15.dp)).padding(12.dp),
            color=colors.onSurface,fontFamily=mono,fontSize=13.sp,lineHeight=19.sp)
    }
}
@Composable fun Plugins(s:Session) {
    val store=s.extensions
    var filter by remember{mutableIntStateOf(0)}
    var search by remember{mutableStateOf("")}
    var mode by remember{mutableStateOf("")}
    var item by remember{mutableStateOf<Extension?>(null)}
    var raw by remember{mutableStateOf("")}
    var prompt by remember{mutableStateOf("")}
    var note by remember{mutableStateOf("")}
    var working by remember{mutableStateOf(false)}
    var disclose by remember{mutableStateOf(false)}
    var job by remember{mutableStateOf<Job?>(null)}
    val scope=rememberCoroutineScope()
    val p=s.prefs
    val url=p.getString("url",ENDPOINT)!!
    val model=p.getString("model","gpt-4.1-mini")!!
    val pick=rememberLauncherForActivityResult(OpenDocument()){uri->
        if(uri!=null){
            mode="edit"
            raw=""
            note=""
            s.task({s.ctx.contentResolver.openInputStream(uri)!!.use{it.bounded(200000)}.decodeToString(throwOnInvalidSequence=true)}){raw=it}
        }
    }
    val export=rememberLauncherForActivityResult(CreateDocument("application/json")){uri->
        val plugin=item
        if(uri!=null && plugin!=null)s.task({s.ctx.contentResolver.openOutputStream(uri)!!.use{it.write(plugin.json.toByteArray())}}){s.toast("Плагин сохранён")}
    }
    val close={
        job?.cancel()
        working=false
        mode=""
        note=""
        disclose=false
    }
    val view=store.all.filter{
        (filter==0 || filter==1 && store.on(it.id) || filter==2 && !it.builtIn) &&
            (it.name+" "+it.description+" "+it.id+" "+it.snippets.joinToString(" "){sn->sn.optString("label")}+" "+it.commands.joinToString(" "){cmd->cmd.title}).contains(search,true)
    }
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Button({mode="ai";note=""},Modifier.weight(1f).height(52.dp),shape=curve,contentPadding=PaddingValues(3.dp)){
                Icon(icons.AutoAwesome,null);Text("  Создать с ИИ",fontWeight=FontWeight.Bold)
            }
            FilledTonalIconButton({pick.launch(arrayOf("*/*"))},Modifier.size(52.dp),shape=RoundedCornerShape(18.dp)){
                Icon(icons.FileOpen,"Импорт JSON")
            }
            FilledTonalIconButton({mode="edit"},Modifier.size(52.dp),shape=RoundedCornerShape(18.dp)){
                Icon(icons.Code,"Вставить JSON")
            }
        }
        OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),placeholder={Text("Поиск расширений")},leadingIcon={Icon(icons.Search,null)},
            trailingIcon={if(search.isNotBlank())Glyph(icons.Close,"Очистить"){search=""}},shape=curve,singleLine=true)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
            listOf("Все","Вкл.","Мои","Магазин").forEachIndexed{i,title->FilterChip(filter==i,{filter=i},{Text(title)})}
        }
        if(filter==3){
            listOf("slug" to "URL Slug","compose" to "Compose Layouts","pytest" to "Pytest").filter{it.second.contains(search,true)}.forEach{(id,title)->
                OutlinedButton({
                    s.task({get("https://raw.githubusercontent.com/$REPO/main/plugins/$id.axon.json"){parsePlugin(it.bounded(160000).decodeToString())}}){
                        item=it;raw=it.json;note="";disclose=false;mode="review"
                    }
                },modifier=Modifier.fillMaxWidth()){Text(title)}
            }
        }else if(view.isEmpty()){
            Text(if(search.isNotEmpty())"Ничего не найдено" else "Здесь появятся твои расширения.",color=Muted)
            TextButton({s.dialog="docs"}){Text("Как написать плагин")}
        }
        view.forEach{x->key(x.id){
            if(x.builtIn && view.firstOrNull{it.builtIn}==x) Sub("Встроенные")
            val on=store.on(x.id)
            val alpha by animateFloatAsState(if(on)1f else .57f,label="enabled")
            Surface({item=x;disclose=false;mode="details"},color=colors.surfaceContainer,shape=curve){
                Row(Modifier.fillMaxWidth().padding(13.dp,if(s.look.dense)7.dp else 14.dp,10.dp,if(s.look.dense)7.dp else 14.dp),verticalAlignment=Alignment.CenterVertically){
                    Box(Modifier.alpha(alpha)){ExtensionMark(x)}
                    Column(Modifier.weight(1f).padding(horizontal=11.dp).alpha(alpha)){
                        Text(x.name,fontWeight=FontWeight.SemiBold,fontSize=17.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Text(x.description,Modifier.padding(top=3.dp),fontSize=13.sp,lineHeight=17.sp,color=Muted,maxLines=3,overflow=TextOverflow.Ellipsis)
                        if(!x.builtIn)Text("Мой плагин",Modifier.padding(top=5.dp),fontSize=11.sp,color=colors.primary)
                    }
                    Switch(on,{store.toggle(x.id,it)},modifier=Modifier.scale(.83f))
                }
            }
        }}
    }
    when(mode){
        "ai"->Popup("Создать с ИИ",close){
            Sub("$model  ·  $url")
            Text("Опиши команду или подсказку. В ИИ уйдут описание и формат плагина. Файлы проекта останутся на устройстве.",color=Muted,fontSize=14.sp)
            Field("Например, переведи выделение в snake_case",prompt,lines=3){if(!working)prompt=it}
            if(!p.contains("secret"))TextButton({close();s.settingsPage=2;s.page=3}){Text("Настроить API")}
            if(working)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(note.isNotBlank())Text(note,color=colors.error)
            Button({
                note="";working=true
                val request=prompt
                job=scope.launch{
                    try{
                        val result=withContext(Dispatchers.IO){
                            ask(url,Vault(p).read(url),model,request,null,false,EXT_SPEC)
                        }
                        raw=result.trim().let{if(it.startsWith("```") && it.endsWith("```"))it.substringAfter('\n').dropLast(3).trim() else it}
                        runCatching{parsePlugin(raw)}.onSuccess{item=it;mode="review"}.onFailure{mode="edit";note=it.message?:"Некорректный JSON"}
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){note=e.message ?: "Не удалось создать плагин"}
                    finally{working=false}
                }
            },enabled=!working && prompt.isNotBlank()){Text("Сгенерировать")}
        }
        "edit"->Popup("Плагин JSON",close){
            var link by remember{mutableStateOf("")}
            Field("Ссылка на плагин в GitHub",link){link=it}
            TextButton({
                val url=link.trim().replace("https://github.com/","https://raw.githubusercontent.com/").replace("/blob/","/")
                if(url.startsWith("https://raw.githubusercontent.com/") && url.endsWith(".json")){
                    s.task({get(url){parsePlugin(it.bounded(200000).decodeToString())}}){item=it;raw=it.json;mode="review"}
                }else note="Нужна ссылка на JSON из GitHub"
            }){Text("Загрузить для проверки")}
            Field("Манифест",raw,lines=6){raw=it;note=""}
            if(note!="")Text(note,color=colors.error)
            TextButton({raw=s.ctx.assets.open("example.axon.json").bufferedReader().use{it.readText()};note=""}){Text("Подставить пример")}
            Button({
                runCatching{parsePlugin(raw)}.onSuccess{item=it;disclose=false;note="";mode="review"}
                    .onFailure{note=it.message?:"Проверь JSON"}
            },enabled=raw.isNotBlank()){Text("Проверить и посмотреть")}
        }
        "review","details"->item?.let{x->
            val reviewing=mode=="review"
            Popup(if(reviewing)"Перед установкой" else "Расширение",close){
                Details(x)
                if(!reviewing)Toggle("Включено",store.on(x.id)){store.toggle(x.id,it)}
                if(reviewing && x.commands.isNotEmpty())Text("Проверь код. При запуске команда получит текст указанной области. Устанавливай только доверенные плагины.",color=colors.primary,fontSize=14.sp)
                TextButton({disclose=!disclose}){Text(if(disclose)"Скрыть код" else "Посмотреть код")}
                if(disclose)CodeCard(JSONObject(x.json).toString(2))
                if(reviewing){
                    if(note.isNotBlank())Text(note,color=colors.error)
                    Row{
                        Button({
                            runCatching{store.install(x)}.onSuccess{
                                raw="";prompt="";filter=2;search="";close();s.toast("Плагин установлен")
                            }.onFailure{note=it.message.orEmpty()}
                        }){Text("Установить")}
                        TextButton({mode="edit";note="";disclose=false}){Text("Править JSON")}
                    }
                }else{
                    Sub("Открой файл и нажми на пазл в редакторе. Команды зависят от расширения файла.")
                    if(!x.builtIn)Row{
                        Button({export.launch(x.id+".axon.json")}){Text("Экспорт")}
                        TextButton({mode="remove"}){Text("Удалить",color=colors.error)}
                    }else if(x.commands.isNotEmpty() || x.snippets.isNotEmpty())TextButton({
                        raw=JSONObject(x.json).put("id","my."+x.id.removePrefix("axon.")).toString(2)
                        mode="edit";disclose=false
                    }){Text("Создать копию")}
                }
            }
        }
        "remove"->item?.let{x->Popup("Удалить ${x.name}?",close){
            Text("Файлы проектов сохранятся.")
            Button({runCatching{store.remove(x);close()}.onFailure(s::error)}){Text("Удалить")}
        }}
    }
}


@Composable fun CommandPalette(b:Buffer,close:()->Unit){
    var query by remember{mutableStateOf("")}
    val action=b.command
    val exit={b.discard();close()}
    if(action!=null){
        val result=b.result
        Popup(action.title,exit){
            Sub(action.scopeName)
            when {
                result==null->LinearProgressIndicator(Modifier.fillMaxWidth())
                !b.success->Text(result,color=colors.error)
                else -> {
                    if(action.scope!="info")Text("Результат замены",fontWeight=FontWeight.Bold)
                    if(action.scope!="info")Button({b.applyCommand();exit()}){Text(if(result.isEmpty())"Удалить текст" else "Применить")}
                    CodeCard(result.ifEmpty{"Пустой результат"})
                }
            }
            TextButton({b.discard()}){Text("Другие команды")}
        }
        return
    }
    val ext=b.path.substringAfterLast('.').lowercase()
    val active=b.s.extensions.active()
    val actions=active.flatMap{p->p.commands.filter{
        (it.ext=="*"||it.ext==ext) && (it.title+" "+p.name).contains(query,true)
    }.map{p to it}}
    Popup("Команды",exit){
        Field("Поиск по командам",query){query=it}
        if(actions.isEmpty())Sub("Нет подходящих команд для этого файла")
        actions.forEach{(owner,command)->
            Row(Modifier.fillMaxWidth().clickable{b.preview(command)}.padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically){
                ExtensionMark(owner,true)
                Column(Modifier.padding(start=12.dp)){
                    Text(command.title,fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                    Sub(owner.name+" · "+command.scopeName)
                }
            }
        }
        TextButton({exit();b.act("complete")}){Text("Показать подсказки")}
    }
}
