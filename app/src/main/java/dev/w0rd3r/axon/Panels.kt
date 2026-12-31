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


@Composable fun Field(label:String,value:String,secret:Boolean=false,lines:Int=1,change:(String)->Unit){
    OutlinedTextField(value,change,Modifier.fillMaxWidth(),label={Text(label)},singleLine=lines==1,minLines=lines,
        visualTransformation=if(secret)PasswordVisualTransformation() else VisualTransformation.None,shape=RoundedCornerShape(17.dp))
}
@Composable fun Toggle(label:String,value:Boolean,change:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().clickable{change(!value)}.padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
        Text(label,Modifier.weight(1f));Switch(value,change)
    }
}
@Composable fun Settings(s:Session) {
    val p=s.prefs
    fun save(k:String,v:Boolean){p.edit().putBoolean(k,v).apply()}
    Column(verticalArrangement=Arrangement.spacedBy(7.dp)){
        Options(listOf("Вид","Код","ИИ","Версия"),s.settingsPage){s.settingsPage=it}
        Spacer(Modifier.height(3.dp))
        if(s.settingsPage<=1) AppearancePanel(s,s.settingsPage==1)
        if(s.settingsPage==1){
        Toggle("Перенос строк",s.wrap){s.wrap=it;save("wrap",it)}
        Toggle("Автодополнение",s.complete){s.complete=it;save("complete",it)}
        var keys by remember{mutableStateOf(p.getString("symbols","").orEmpty())}
        Field("Клавиши через пробел",keys){keys=it.take(100);p.edit().putString("symbols",keys).apply()}
        Toggle("Вибрация клавиш",s.haptics){s.haptics=it;save("vibrate",it)}
        var map by remember{mutableStateOf(p.getBoolean("map",false))}
        var rails by remember{mutableStateOf(p.getBoolean("rails",true))}
        var format by remember{mutableStateOf(p.getBoolean("format",false))}
        var ligatures by remember{mutableStateOf(p.getBoolean("ligatures",true))}
        Toggle("Лигатуры",ligatures){ligatures=it;save("ligatures",it)}
        Toggle("Форматировать при сохранении",format){format=it;save("format",it)}
        Toggle("Мини-карта",map){map=it;save("map",it)}
        Toggle("Отступы и цветные скобки",rails){rails=it;save("rails",it)}
        val font=File(s.ctx.filesDir,"custom.ttf")
        var custom by remember{mutableStateOf(font.exists())}
        val pickFont=rememberLauncherForActivityResult(OpenDocument()){uri->
            if(uri!=null)s.task({
                val bytes=s.ctx.contentResolver.openInputStream(uri)!!.use{it.bounded(8000000)}
                require(bytes.size>12 && java.nio.ByteBuffer.wrap(bytes).int==65536){"Нужен TTF"}

                font.writeBytes(bytes)
            }){custom=true}
        }
        Row{
            TextButton({pickFont.launch(arrayOf("*/*"))}){Text("Загрузить TTF")}
            if(custom)TextButton({font.delete();custom=false}){Text("Сбросить шрифт")}
        }
        Text((if(custom)"TTF" else "JetBrains Mono")+"  ·  ${s.size} px")
        Slider(s.size.toFloat(),{s.size=it.toInt();p.edit().putInt("size",s.size).apply()},valueRange=11f..22f,steps=10)
        }
        if(s.settingsPage==0)ThemeFiles(s)
        if(s.settingsPage<=1)TextButton({
            s.look=Look();s.size=14;s.wrap=true;s.complete=true
            p.edit().putInt("size",14).putBoolean("wrap",true).putBoolean("complete",true).apply()
        }){Text("Вернуть оформление Axon")}
        if(s.settingsPage==2){
        Title("Подключение ИИ")
        Sub("API с поддержкой Chat Completions. При смене адреса введи ключ заново.")
        var url by remember{mutableStateOf(p.getString("url",ENDPOINT)!!)}
        var model by remember{mutableStateOf(p.getString("model","gpt-4.1-mini")!!)}
        var token by remember{mutableStateOf("")}
        var stored by remember{mutableStateOf(p.contains("secret"))}
        Field("Base URL",url){url=it}
        Field(if(stored)"Новый ключ API" else "Ключ API",token,true){token=it}
        key(url,token){ModelPicker(s,url,token,model){root,name->url=root;model=name;token="";stored=p.contains("secret")}}
        Field("ID модели вручную",model){model=it}
        Row{
            Button({
                runCatching{
                    val dest=url.trim().trimEnd('/')
                    val uri=java.net.URI(dest)
                    require(uri.scheme=="https" && uri.host!=null && uri.userInfo==null && uri.query==null && uri.fragment==null && model.isNotBlank()){"Проверь URL и модель"}
                    val vault=Vault(p)
                    if(token.isNotBlank() || p.getString("url",ENDPOINT)!=dest)vault.put(token.trim(),dest)
                    p.edit().putString("model",model.trim()).apply()
                    stored=p.contains("secret");token="";s.toast("Сохранено")
                }.onFailure(s::error)
            }){Text("Сохранить")}
            if(stored)TextButton({p.edit().remove("secret").apply();stored=false}){Text("Убрать ключ")}
        }
        }
        if(s.settingsPage==3){
        Title("Axon IDE ${BuildConfig.VERSION_NAME}")
        Toggle("Проверять раз в сутки",s.auto){s.auto=it;save("auto",it)}
        OutlinedButton({s.check(true)}){Text("Проверить обновления")}
        TextButton({s.dialog="credits"}){Text("Библиотеки и лицензии")}
        TextButton({s.ctx.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://github.com/$REPO")))}){Logo("github",20.dp);Text("  GitHub")}
        }
    }
}
@Composable fun Assistant(s:Session,src:String?,apply:((String)->Unit)?) {
    val thread=remember{mutableStateListOf<Pair<String,String>>()}
    var prompt by remember{mutableStateOf("")}
    var answer by remember{mutableStateOf("")}
    var edit by remember{mutableStateOf(false)}
    var attach by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val url=s.prefs.getString("url",ENDPOINT)!!
    val model=s.prefs.getString("model","gpt-4.1-mini")!!
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        Surface(shape=curve,color=colors.surfaceContainerHigh){
            Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text(model,color=colors.primary,fontWeight=FontWeight.Bold,maxLines=1)
                    Sub(url)
                }
                if(src==null)Glyph(icons.Settings,"Настроить модель и API"){s.settingsPage=2;s.page=3}
            }
        }
        if(src!=null){
            Toggle(if(apply==null)"Приложить вывод" else "Приложить весь файл",attach){attach=it;edit=false;answer="";thread.clear()}
            if(attach && apply!=null)Toggle("Предложить правку",edit){edit=it;answer=""}
        }
        thread.forEach{(q,a)->
            Surface(shape=curve,color=colors.primaryContainer,modifier=Modifier.align(Alignment.End)){Text(q,Modifier.padding(12.dp))}
            a.split("```").forEachIndexed{i,part->
                if(i%2==1)CodeCard(part.substringAfter('\n',part).trimEnd())
                else if(part.isNotBlank())androidx.compose.foundation.text.selection.SelectionContainer{Text(part.trim())}
            }
        }
        if(thread.isNotEmpty())TextButton({thread.clear();answer=""}){Text("Новый чат")}
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            listOf("Объясни код","Найди ошибки","Напиши тесты","Оптимизируй","Разбери вывод и предложи исправление").forEach{q->
                AssistChip(onClick={prompt=q;edit=false;answer=""},label={Text(q)})
            }
        }
        OutlinedTextField(prompt,{prompt=it},Modifier.fillMaxWidth(),enabled=!busy,minLines=2,maxLines=7,shape=curve,placeholder={Text("Спроси про код…")})
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        Button({
            busy=true;answer=""
            val source=if(attach)src else null
            val change=edit
            val question=prompt
            val task=if(change)question else thread.takeLast(4).joinToString("\n"){"Запрос: "+it.first+"\nОтвет: "+it.second}.takeLast(12000)+"\n"+question
            scope.launch{
                try{
                    require((source?.length?:0)<=80000){"Слишком большой файл"}
                    val result=withContext(Dispatchers.IO){ask(url,Vault(s.prefs).read(url),model,task,source,change)}
                    if(edit==change && (source!=null)==attach){
                        if(change)answer=result else {thread.add(question to result);prompt=""}
                    }
                }catch(e:Exception){s.error(e)}finally{busy=false}
            }
        },enabled=prompt.isNotBlank() && !busy,modifier=Modifier.align(Alignment.End)){
            Icon(icons.Send,null,Modifier.size(18.dp))
            Text(if(busy)"  Отправлено" else "  Отправить")
        }
        if(answer.isNotBlank()){
            androidx.compose.foundation.text.selection.SelectionContainer{
                Text(answer,Modifier.fillMaxWidth().background(colors.surfaceContainer,curve).padding(14.dp),fontFamily=if(edit)mono else MaterialTheme.typography.bodyMedium.fontFamily)
            }
            if(edit && src!=null){
                Text("Изменения",fontWeight=FontWeight.Bold)
                val before=src.lines()
                val after=answer.lines()
                val start=before.zip(after).takeWhile{it.first==it.second}.size
                val end=before.asReversed().zip(after.asReversed()).takeWhile{it.first==it.second}.size.coerceAtMost(minOf(before.size,after.size)-start)
                Text(before.drop(start).dropLast(end).joinToString("\n"){"− $it"}.take(1800),color=colors.error,fontFamily=mono)
                Text(after.drop(start).dropLast(end).joinToString("\n"){"+ $it"}.take(1800),color=colors.primary,fontFamily=mono)
                TextButton({answer=""}){Text("Отклонить")}
            }
            if(edit && apply!=null)Button({apply(answer)}){Text("Заменить файл этим кодом")}
        }
    }
}
@Composable fun Popup(title:String,close:()->Unit,body:@Composable ColumnScope.()->Unit){
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)){
        Surface(Modifier.fillMaxWidth().padding(16.dp).heightIn(max=640.dp),color=colors.surfaceContainer,shape=RoundedCornerShape(28.dp)){
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){Box(Modifier.weight(1f)){Title(title)};Glyph(icons.Close,"Закрыть",close)}
                body()
            }
        }
    }
}
@Composable fun Dialogs(s:Session){
    val close={s.dialog=""}
    val p=s.selected
    var name by remember(s.dialog){mutableStateOf("")}
    var type by remember{mutableStateOf("Web")}
    when(s.dialog){
        "docs"->Popup("Как создать плагин",close){
            Text("Нажми «Создать с ИИ» или вставь JSON через кнопку кода. Для ИИ задай адрес API, ключ и модель в настройках.")
            Text("Пример запроса",fontWeight=FontWeight.Bold)
            CodeCard("Сделай плагин, который превращает выделенный текст в snake_case. Добавь команду обратного преобразования.")
            Text("Ручная установка",fontWeight=FontWeight.Bold)
            Text("Открой JSON или вставь пример, проверь команды и нажми «Установить». В редакторе выдели текст, нажми пазл и выбери команду. Результат можно посмотреть до замены.")
            CodeCard(remember{s.ctx.assets.open("example.axon.json").bufferedReader().use{it.readText()}})
            Text("Формат",fontWeight=FontWeight.Bold)
            Text("ext — расширение без точки или * для всех файлов. Команда run получает text и ext, возвращает строку. scope задаёт область работы.")
            Text("selection — выделение\nauto — выделение или весь файл\nfile — весь файл\ninfo — отчёт без замены")
            Text("Сниппеты появляются при наборе label. Для их вызова вручную открой меню редактора и выбери «Подсказки».")
            Text("Не запускай непроверенный код. Axon использует свой формат JSON. Пакеты VSIX не поддерживаются.",color=colors.primary)
            Button({s.ctx.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://github.com/$REPO/blob/main/docs/PLUGINS.md")))}){Text("Документация на GitHub")}
        }
        "create"->Popup("Новый проект",close){
            Field("Название",name){name=it}
            TemplatePicker(type){type=it}
            Button({runCatching{s.open(s.db.create(name.trim(),starters.getValue(type)))}.onFailure(s::error)},enabled=name.isNotBlank()){Text("Создать")}
        }
        "github"->Popup("Из GitHub",close){
            Sub("Копия публичного репозитория без истории Git. До 40 МБ после распаковки.")
            Field("owner/repo",name){name=it}
            Button({val path=name;close();s.task({s.db.github(path)},s::open)},enabled=!s.loading){Text("Импортировать")}
        }
        "manage"->if(p!=null)Popup(p.name,close){
            Button({s.dialog="export"}){Text("Экспорт ZIP")}
            TextButton({s.dialog="delete"}){Text("Удалить проект",color=colors.error)}
        }
        "delete"->if(p!=null)Popup("Удалить ${p.name}?",close){
            Sub("Все файлы локальной копии будут удалены.")
            Button({
                p.paths().forEach{historyFolder(s.ctx.filesDir,p.name,it).deleteRecursively()}
                s.prefs.edit().remove("tabs/"+p.name).remove("last/"+p.name).remove("palette/"+p.name).remove("vs/"+p.name).remove("remote/"+p.name).apply()
                p.deleteRecursively();s.open(null)
            }){Text("Удалить")}
        }
        "credits"->Popup("Лицензии",close){
            Text(remember{s.ctx.assets.open("generated/licenses.txt").bufferedReader().use{it.readText()}},fontSize=12.sp)
        }
        "update"->s.release?.let{r->Popup(r.tag,close){
            Sub("$REPO • GitHub Releases. Android запросит подтверждение установки. Если попросят разрешить установку, вернись сюда и нажми ещё раз.")
            val file=s.downloaded?.takeIf{it.name=="Axon-${r.tag}.apk"}
            if(file==null)Button({s.task({s.ctx.download(r)}){s.downloaded=it}},enabled=!s.loading){Text(if(s.loading)"Загрузка…" else "Скачать и проверить")}
            else Button({runCatching{s.ctx.install(file)}.onFailure(s::error)}){Text("Установить")}
        }}
    }
}

@Composable fun ThemeFiles(s:Session){
    val a=s.look
    val export=rememberLauncherForActivityResult(CreateDocument("application/json")){uri->
        if(uri!=null)s.task({
            val data=JSONObject().put("mode",a.mode).put("accent",a.accent).put("wallpaper",a.wallpaper)
                .put("corners",a.corners).put("dense",a.dense).put("compactDock",a.compactDock).put("speed",a.speed)
                .put("code",a.code).put("keyword",a.codeKey).put("string",a.codeString).put("type",a.codeType)
            s.ctx.contentResolver.openOutputStream(uri)!!.use{it.write(data.toString(2).toByteArray())}
        }){s.toast("Тема сохранена")}
    }
    val load=rememberLauncherForActivityResult(OpenDocument()){uri->
        if(uri!=null)s.task({
            val data=JSONObject(s.ctx.contentResolver.openInputStream(uri)!!.use{it.bounded(16000)}.decodeToString())
            fun color(k:String)=data.getString(k).removePrefix("#").also{
                require((it.isEmpty() && k!="accent")||it.matches(Regex("[a-fA-F0-9]{6}"))){"Проверь цвет $k"}
            }
            a.copy(mode=data.getInt("mode").coerceIn(0,3),accent=color("accent"),wallpaper=data.optBoolean("wallpaper"),
                corners=data.getInt("corners").coerceIn(4,28),dense=data.optBoolean("dense"),compactDock=data.optBoolean("compactDock"),
                speed=data.optInt("speed",1).coerceIn(0,2),code=data.getInt("code").coerceIn(0,8),
                codeKey=color("keyword"),codeString=color("string"),codeType=color("type"))
        }){s.look=it}
    }
    Row{
        TextButton({load.launch(arrayOf("*/*"))}){Text("Загрузить тему")}
        TextButton({export.launch("axon.theme.json")}){Text("Экспорт темы")}
    }
}

@Composable fun GitPanel(b:Buffer,close:()->Unit){
    val s=b.s
    val key="remote/"+b.dir.name
    var repo by remember{mutableStateOf(s.prefs.getString(key,"").orEmpty())}
    var branch by remember{mutableStateOf("main")}
    var token by remember{mutableStateOf("")}
    var message by remember{mutableStateOf("Update "+b.path)}
    var workflow by remember{mutableStateOf("android.yml")}
    var checked by remember(repo,branch,token){mutableStateOf<JSONObject?>(null)}
    var output by remember{mutableStateOf("")}
    val name=b.path
    val path=android.net.Uri.encode(name,"/")
    val ref=android.net.Uri.encode(branch)
    val remote=remember(repo,branch,token){GitRemote(repo,token)}
    Popup("GitHub",close){
        Field("Владелец/репозиторий",repo){repo=it.trim()}
        Field("Ветка",branch){branch=it.trim()}
        Field("Токен на время сеанса",token,true){token=it.trim()}
        Sub("Синхронизация одного файла · $name")
        Row{
            TextButton({s.task({remote.call("branches?per_page=100")}){r->
                val items=JSONArray(r)
                output=(0 until items.length()).joinToString(", "){items.getJSONObject(it).getString("name")}
            }}){Text("Ветки")}
            TextButton({s.task({remote.file(path,ref)}){r->
                s.prefs.edit().putString(key,remote.repo).apply()
                checked=r
                output=if(r.has("text"))"Версия из GitHub" else "Новый файл"
            }}){Text("Сравнить")}
        }
        if(output.isNotEmpty())Text(output)
        checked?.let{data->
            if(data.has("text")){
                val text=data.getString("text")
                CodeCard(text.take(3000))
                TextButton({b.act("replace",text);close()}){Text("Pull · заменить локальный файл")}
            }
            Field("Коммит",message){message=it}
            Button({
                val local=b.dir.child(name).sourceText()
                val body=JSONObject().put("branch",branch).put("message",message)
                    .put("content",android.util.Base64.encodeToString(local.toByteArray(),android.util.Base64.NO_WRAP))
                if(data.has("sha"))body.put("sha",data.getString("sha"))
                s.task({remote.call("contents/$path","PUT",body)}){checked=null;output="Коммит отправлен"}
            },enabled=token.isNotBlank() && message.isNotBlank() && !s.loading){Text("Commit & Push → $branch")}
        }
        HorizontalDivider()
        Field("Workflow с ручным запуском",workflow){workflow=it}
        TextButton({
            val task=android.net.Uri.encode(workflow)
            val payload=JSONObject().put("ref",branch)
            s.task({remote.call("actions/workflows/$task/dispatches","POST",payload)}){output="Запрос отправлен в Actions"}
        },enabled=token.isNotBlank() && !s.loading){Text("Запустить сборку в GitHub Actions")}
    }
}
