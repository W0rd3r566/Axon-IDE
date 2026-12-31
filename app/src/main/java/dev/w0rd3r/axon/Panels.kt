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
        Text("JetBrains Mono  ·  ${s.size} px")
        Slider(s.size.toFloat(),{s.size=it.toInt();p.edit().putInt("size",s.size).apply()},valueRange=11f..22f,steps=10)
        }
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
        Field("Модель",model){model=it}
        Field(if(stored)"Новый ключ API" else "Ключ API",token,true){token=it}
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
        Text(model,color=colors.primary,fontWeight=FontWeight.Bold)
        Sub("Запрос отправится на $url.")
        if(src==null)TextButton({s.settingsPage=2;s.page=3}){Text("Настроить модель и API")}
        if(src!=null){
            Toggle("Приложить весь файл",attach){attach=it;edit=false;answer="";thread.clear()}
            if(attach)Toggle("Предложить правку",edit){edit=it;answer=""}
        }
        thread.forEach{(q,a)->
            Surface(shape=curve,color=colors.primaryContainer,modifier=Modifier.align(Alignment.End)){Text(q,Modifier.padding(12.dp))}
            androidx.compose.foundation.text.selection.SelectionContainer{Text(a)}
        }
        if(thread.isNotEmpty())TextButton({thread.clear();answer=""}){Text("Новый чат")}
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            listOf("Объясни код","Найди ошибки","Напиши тесты","Оптимизируй").forEach{q->
                AssistChip(onClick={prompt=q;edit=false;answer=""},label={Text(q)})
            }
        }
        Field("Сообщение",prompt,lines=2){prompt=it}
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
        },enabled=prompt.isNotBlank() && !busy){Text(if(busy)"Думаю…" else "Отправить")}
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
            Button({p.deleteRecursively();s.open(null)}){Text("Удалить")}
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
