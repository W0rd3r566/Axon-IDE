package dev.w0rd3r.axon

import android.content.Context
import androidx.compose.runtime.*
import org.json.*
import java.io.File

const val LIMIT_EXTENSION = 128000
const val EXT_SPEC = """Верни только валидный JSON формата Axon Extension v1. Пиши подписи на русском. Формат:
{"id":"my.tool","name":"Название","version":"1.0.0","description":"Краткое описание","commands":[{"title":"В верхний регистр","ext":"*","scope":"selection","run":"return text.toUpperCase()"}],"snippets":[{"label":"hi","ext":"py","body":"print('Hi')"}]}
Придумай уникальный id из строчных латинских букв, цифр, точек, дефисов (3–48 знаков). Префикс axon. зарезервирован. Нужно хотя бы одно действие или сниппет. ext — одно расширение без точки (kt, js, py, ...) или *.
run — тело синхронной JS функции с аргументами text (строка) и ext (расширение). Всегда return строку. scope: selection — заменить выделение, auto — выделение или весь файл, file — весь файл, info — отчёт по всему файлу без замены. Без DOM, сети, файлов, import, SDK VS Code и внешних зависимостей. Не добавляй поля и разметку. Экранируй строки для JSON."""

data class Action(val title:String,val ext:String,val scope:String,val run:String) {
    val scopeName get()=when(scope){
        "selection"->"Выделение"
        "file"->"Весь файл"
        "info"->"Отчёт по файлу"
        else->"Выделение или файл"
    }
}

class Extension(
    val id:String, val name:String, val version:String, val description:String,
    val commands:List<Action>, val snippets:List<JSONObject>, val json:String, val builtIn:Boolean
)

private fun JSONObject.string(key:String,n:Int):String {
    val v=opt(key)
    require(v is String && v.isNotBlank() && v.length<=n){"Проверь поле $key, предел $n символов"}
    return v
}
private fun JSONObject.fields(vararg names:String) {
    keys().forEach { require(it in names) { "Неизвестное поле $it" } }
}
private fun JSONObject.objects(key:String,limit:Int):List<JSONObject>{
    if(!has(key))return emptyList()
    val a=getJSONArray(key)
    require(a.length()<=limit){"Лимит $key — $limit"}
    return List(a.length()){a.getJSONObject(it)}
}
private fun JSONObject.extension():String=string("ext",10).also{
    require(it=="*" || it.matches(Regex("[a-z0-9]+"))){"Расширение указывается без точки"}
}

fun parsePlugin(input:String,builtIn:Boolean=false):Extension{
    require(input.toByteArray().size<=LIMIT_EXTENSION){"Плагин больше 128 КБ"}
    val parser=JSONTokener(input.trim())
    val v=parser.nextValue()
    require(parser.nextClean()=='\u0000'){"Лишний текст после JSON"}
    val obj=when(v){
        is JSONObject->v
        is JSONArray->JSONObject().put("id","legacy."+Integer.toHexString(input.hashCode()))
            .put("name","Сниппеты 0.1").put("version","1.0.0").put("description","Импорт из старого формата").put("snippets",v)
        else -> error("Ожидается объект JSON")
    }
    obj.fields("id","name","version","description","commands","snippets")
    val id=obj.string("id",48)
    require(id.matches(Regex("[a-z][a-z0-9.-]{1,46}[a-z0-9]")) && !id.contains("..") &&
        builtIn==id.startsWith("axon.")){"Нужен уникальный ID без префикса axon."}
    val commands=obj.objects("commands",24).map{ c->
        c.fields("title","ext","scope","run")
        val scope=c.string("scope",10)
        require(scope in setOf("selection","file","auto","info")){"Неизвестная область команды"}
        Action(c.string("title",72),c.extension(),scope,c.string("run",12000))
    }
    val snippets=obj.objects("snippets",100).onEach{sn->
        sn.fields("label","body","ext")
        sn.extension()
        sn.string("label",50)
        sn.string("body",4000)
    }
    require(commands.isNotEmpty()||snippets.isNotEmpty()){"В плагине нет команд и шаблонов"}
    require(commands.map{it.title to it.ext}.distinct().size==commands.size){"Повторяется команда"}
    val version=obj.string("version",20)
    require(version.matches(Regex("""\d+\.\d+\.\d+"""))){"Версия в формате 1.0.0"}
    val json=obj.toString()
    require(json.toByteArray().size<=LIMIT_EXTENSION){"Слишком большой плагин"}
    return Extension(id,obj.string("name",48),version,obj.string("description",220),commands,snippets,json,builtIn)
}

class ExtensionStore(ctx:Context){
    private val dir=File(ctx.filesDir,"addons").apply{mkdirs()}
    private val prefs=ctx.getSharedPreferences("prefs",0)
    private var disabled by mutableStateOf(prefs.getStringSet("disabled",emptySet()).orEmpty().toSet())
    private val builtins=ctx.assets.list("extensions").orEmpty().sorted().map{file->
        parsePlugin(ctx.assets.open("extensions/$file").bufferedReader().use{it.readText()},true)
    }
    private fun local()=dir.listFiles().orEmpty().filter{it.extension=="json"}.mapNotNull{f->
        runCatching{parsePlugin(f.readText()).also{require(f.name=="${it.id}.json")}}.getOrNull()
    }.sortedBy{it.name.lowercase()}
    var all by mutableStateOf(local()+builtins)
        private set
    init {
        if(!prefs.getBoolean("extensionsV1",false)){
            val raw=prefs.getString("pack",null)
            if(!raw.isNullOrBlank() && raw!="[]")runCatching {
                val legacy=parsePlugin(raw)
                install(legacy)
                if(!prefs.getBoolean("enabled",true))toggle(legacy.id,false)
            }
            prefs.edit().putBoolean("extensionsV1",true).apply()
        }
    }
    fun active()=all.filter{on(it.id)}
    fun on(id:String)=id !in disabled
    fun toggle(id:String,enable:Boolean){
        disabled=if(enable)disabled-id else disabled+id
        prefs.edit().putStringSet("disabled",disabled).apply()
    }
    fun install(plugin:Extension){
        require(!plugin.builtIn && all.none{it.id==plugin.id}){"Этот ID занят. Удали прежнюю версию или измени id"}
        dir.child(plugin.id+".json").writeSource(plugin.json)
        all=local()+builtins
        toggle(plugin.id,true)
    }
    fun remove(plugin:Extension){
        require(!plugin.builtIn)
        check(dir.child(plugin.id+".json").delete()){"Не удалось удалить"}
        all=all.filterNot{it.id==plugin.id}
        toggle(plugin.id,true)
    }
}
