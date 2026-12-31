package dev.w0rd3r.axon

import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.util.zip.*
import org.json.JSONArray
import org.json.JSONObject

const val MAX_TEXT = 600_000
fun File.child(path: String): File {
    require(path.isNotBlank() && path.length <= 280 && !path.startsWith('/') &&
        '\\' !in path && path.split('/').all { it.isNotBlank() && it !in listOf(".","..",".git") } &&
        path.none { it.isISOControl() }) { "Недопустимый путь" }
    val target = File(this,path).canonicalFile
    require(target.toPath().startsWith(canonicalFile.toPath()) && target != canonicalFile)
    return target
}

fun File.sourceText(): String {
    require(length() <= MAX_TEXT) { "Файл больше 600 КБ" }
    return readBytes().decodeToString(throwOnInvalidSequence = true).also {
        require('\u0000' !in it) { "Открой текстовый файл" }
    }
}

fun File.writeSource(text: String) {
    require(text.toByteArray().size <= MAX_TEXT) { "Файл больше 600 КБ" }
    val tmp = File.createTempFile(".axon-", ".tmp",parentFile)
    try {
        tmp.writeText(text)
        Files.move(tmp.toPath(),toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
    } finally { tmp.delete() }
}

val samples = linkedMapOf(
    "index.html" to """
        <!doctype html>
        <html lang="ru">
        <head>
          <meta charset="UTF-8">
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <title>Orbit</title>
          <link rel="stylesheet" href="style.css">
        </head>
        <body>
          <main>
            <div class="planet"></div>
            <h1>Orbit</h1>
            <p>Привет, мир!</p>
            <button>Сменить орбиту</button>
          </main>
          <script src="app.js"></script>
        </body>
        </html>
    """.trimIndent(),
    "style.css" to """
        body {
          margin: 0;
          background: #0e1320;
          color: white;
          min-height: 100vh;
          display: grid;
          place-items: center;
          text-align: center;
          font: 18px system-ui;
        }
        .planet {
          margin: 20px auto 40px;
          width: 130px;
          height: 130px;
          border-radius: 50%;
          background: linear-gradient(130deg,#acdfff,#4262ff 60%,#142972);
          display: grid;
          place-items: center;
        }
        .planet::after {
          content: "";
          width: 215px;
          height: 64px;
          border: 2px solid #b1c6ff;
          border-top-color: transparent;
          transform: translateX(-44px) rotate(-25deg);
          border-radius: 50%;
        }
        h1 { font-size: 56px; margin: 0; letter-spacing: -3px; }
        p { color: #b6c1d9; }
        button { border: 0; border-radius: 30px; background: #adc6ff; color: #10254d; padding: 14px 24px; font: inherit; }
    """.trimIndent(),
    "app.js" to """
        const planet = document.querySelector('.planet')
        let angle = 0
        document.querySelector('button').onclick = () => {
          angle += 60
          planet.style.filter = 'hue-rotate(' + angle + 'deg)'
          console.log('Угол', angle)
        }
    """.trimIndent()
)
// A v0.1 demo is only retired if every file still matches the shipped bytes.
fun Projects.retireDemo(): Boolean {
    val old = base.child("Orbit")
    val files = old.listFiles() ?: return false
    if (files.size != samples.size || files.any { f ->
        val original = samples[f.name]
        original == null || !f.isFile || f.length() != original.toByteArray().size.toLong() ||
            !original.toByteArray().contentEquals(f.readBytes())
    }) return false
    val backup = File(base, ".orbit-0.1")
    return !backup.exists() && old.renameTo(backup)
}

val starters = linkedMapOf(
    "Web" to linkedMapOf(
        "index.html" to """
            <!doctype html>
            <html lang="ru">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>Главная</title>
              <link rel="stylesheet" href="style.css">
            </head>
            <body>
              <h1>Привет, мир!</h1>
              <script src="app.js"></script>
            </body>
            </html>
        """.trimIndent(),
        "style.css" to "body { font: 16px system-ui; padding: 1rem; }\n",
        "app.js" to ""
    ),
    "Python" to mapOf("main.py" to "print('Привет, мир!')\n"),
    "JavaScript" to mapOf("main.js" to "console.log('Привет, мир!')\n"),
    "Lua" to mapOf("main.lua" to "print('Привет, мир!')\n"),
    "Kotlin" to mapOf("Main.kt" to "fun main() {\n    println(\"Привет!\")\n}\n"),
    "Java" to mapOf("Main.java" to "public class Main {\n    public static void main(String[] args) {}\n}\n"),
    "TypeScript" to mapOf("main.ts" to ""),
    "Go" to mapOf("main.go" to "package main\n\nfunc main() {\n}\n"),
    "C++" to mapOf("main.cpp" to "int main() {\n    return 0;\n}\n"),
    "Rust" to mapOf("main.rs" to "fn main() {\n}\n"),
    "JSON" to mapOf("data.json" to "{}\n"),
    "Markdown" to mapOf("README.md" to "# Проект\n")
)

fun File.paths() = walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) && it.name!=".git" }.filter { !Files.isSymbolicLink(it.toPath()) && it.isFile && !it.name.startsWith(".axon-") }
    .map { it.relativeTo(this).invariantSeparatorsPath }.toList().sortedWith(
        compareBy<String> { listOf("index.html","main.py","main.js","main.lua").indexOf(it).let { i -> if(i<0) 4 else i } }.thenBy { it }
    )

class Projects(val base: File) {
    init { base.mkdirs() }
    fun projects() = base.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") }.sortedByDescending { it.lastModified() }
    private fun publish(name:String, fill:(File)->Unit):File {
        require('/' !in name && !name.startsWith('.') && name.length<=70) { "Проверь имя проекта" }
        val dir=base.child(name)
        require(!dir.exists()) { "Имя занято" }
        val tmp=Files.createTempDirectory(base.toPath(),".axon-").toFile()
        try {
            fill(tmp)
            require(tmp.paths().isNotEmpty()) { "Нет файлов" }
            Files.move(tmp.toPath(),dir.toPath())
            return dir
        } finally { tmp.deleteRecursively() }
    }
    fun create(name:String, files:Map<String,String>) = publish(name) { dir ->
        files.forEach { (key,value)->dir.child(key).apply { parentFile!!.mkdirs();writeSource(value) } }
    }
    fun unpack(label:String, input:InputStream, github:Boolean=false):File {
        val root=label.replace(Regex("""[^\p{L}\d._ -]"""),"_").trim('.',' ').take(56).ifBlank{"Project"}
        var name=root
        var n=1
        while(base.child(name).exists())name="$root-${n++}"
        return publish(name) { dir ->
            var entries=0
            var total=0L
            ZipInputStream(input.buffered()).use { zip ->
                while(true) {
                    val entry=zip.nextEntry ?: break
                    require(++entries<=3000) { "Лимит 3000 записей" }
                    if(entry.isDirectory)continue
                    val path=if(github) entry.name.substringAfter('/') else entry.name
                    val file=dir.child(path)
                    file.parentFile!!.mkdirs()
                    require(file.createNewFile()) { "Повтор файла в ZIP" }
                    file.outputStream().use { out ->
                        val buf=ByteArray(16384)
                        while(true) {
                            val size=zip.read(buf)
                            if(size<0)break
                            total+=size
                            require(total<=40_000_000) { "Распакованный проект больше 40 МБ" }
                            out.write(buf,0,size)
                        }
                    }
                }
            }
        }
    }
}

fun File.archive(out:OutputStream) {
    ZipOutputStream(out.buffered()).use { zip ->
        paths().forEach {
            zip.putNextEntry(ZipEntry(it))
            child(it).inputStream().use { input -> input.copyTo(zip) }
            zip.closeEntry()
        }
    }
}
fun snippets(raw:String):JSONArray {
    val items=JSONArray(raw)
    require(items.length() in 1..100)
    for(i in 0 until items.length()){
        val s=items.getJSONObject(i)
        require(s.getString("label").length in 1..50 && s.getString("body").length in 1..4000 &&
            s.getString("ext").matches(Regex("[a-z0-9*]{1,10}")))
    }
    return items
}
fun consoleCommand(dir:File,command:String):String {
    val arg=command.substringAfter(" ","").trim()
    return when(command.substringBefore(" ")){
        "ls"->dir.paths().joinToString("\n")
        "pwd"->"/"+dir.name
        "cat"->dir.child(arg).sourceText().take(12000)
        "echo"->arg
        "help"->"ls · pwd · cat файл · echo текст · clear · run"
        else->"Неизвестная команда. Введи help."
    }
}

fun historyFolder(files:File,project:String,path:String)=
    File(files,"versions/"+java.util.UUID.nameUUIDFromBytes(("$project/$path").toByteArray()))
