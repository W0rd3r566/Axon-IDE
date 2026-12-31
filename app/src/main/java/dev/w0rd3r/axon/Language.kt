package dev.w0rd3r.axon

import java.io.File
import okhttp3.*
import org.json.*
import java.util.concurrent.TimeUnit

private val client by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(8,TimeUnit.SECONDS).build()
}

fun File.projectWords():JSONArray{
    val names=linkedSetOf<String>()
    val identifiers=Regex("""\b(?:fun|val|var|def|class|type|interface|let|const|function|struct|enum|import|from)\s+([a-zA-Z_]\w{1,62})|(?m)^\s*([a-zA-Z_]\w{1,62})\s*=(?!=)""")
    var budget=1_500_000L
    for(name in paths().take(400)){
        val f=child(name)
        if(f.extension !in setOf("kt","py","js","ts","tsx","jsx","java","swift","cpp","c","go","rs","lua","dart","cs","rb","php"))continue
        if(f.length()>minOf(120000L,budget))continue
        budget-=f.length()
        val contents=runCatching{f.sourceText()}.getOrNull()?:continue
        for(match in identifiers.findAll(contents)){
            names.add(match.groupValues[1].ifEmpty{match.groupValues[2]})
            if(names.size>=650)return JSONArray(names)
        }
    }
    return JSONArray(names)
}

private fun obj(vararg pairs:Pair<String,Any>)=JSONObject(mapOf(*pairs))
class LanguageLink(url:String,val path:String,val deliver:(Int,JSONArray)->Unit):WebSocketListener(){
    private val uri="file:///axon/"+android.net.Uri.encode(path,"/")
    private val language=mapOf("py" to "python","js" to "javascript","ts" to "typescript","kt" to "kotlin","rs" to "rust","cs" to "csharp")[path.substringAfterLast('.')]?:path.substringAfterLast('.')
    private var ready=false
    private var version=0
    private var pending:(()->Unit)?=null
    private val socket=client.newWebSocket(Request.Builder().url(url).build(),this)
    fun close(){socket.close(1000,"close")}
    private fun send(ws:WebSocket,method:String,params:JSONObject,id:Int?=null){
        val m=obj("jsonrpc" to "2.0","method" to method,"params" to params)
        if(id!=null)m.put("id",id)
        ws.send(m.toString())
    }
    override fun onOpen(webSocket:WebSocket,response:Response){
        send(webSocket,"initialize",obj("processId" to JSONObject.NULL,"rootUri" to "file:///axon","capabilities" to JSONObject()),-1)
    }
    @Synchronized override fun onMessage(webSocket:WebSocket,text:String){
        if(text.length>2000000)return
        runCatching{
            val m=JSONObject(text)
            if(!m.has("id"))return
            if(m.has("method")){
                webSocket.send(obj("jsonrpc" to "2.0","id" to m.get("id"),"error" to obj("code" to -32601,"message" to "Unsupported")).toString())
                return
            }
            val id=m.getInt("id")
            if(id == -1 && m.has("result")){
                send(webSocket,"initialized",JSONObject())
                ready=true
                pending?.invoke()
                pending=null
            }else if(id>=0){
                val items=m.optJSONArray("result")?:m.optJSONObject("result")?.optJSONArray("items")?:JSONArray()
                val out=JSONArray()
                for(i in 0 until minOf(120,items.length())){
                    val label=items.getJSONObject(i).optString("label")
                    if(label.length in 1..96)out.put(label)
                }
                deliver(id,out)
            }
        }
    }
    @Synchronized fun request(id:Int,text:String,line:Int,column:Int){
        val action={
            val doc=obj("uri" to uri,"version" to ++version)
            if(version==1)send(socket,"textDocument/didOpen",obj("textDocument" to doc.put("languageId",language).put("text",text)))
            else send(socket,"textDocument/didChange",obj("textDocument" to doc,"contentChanges" to JSONArray().put(obj("text" to text))))
            send(socket,"textDocument/completion",obj("textDocument" to obj("uri" to uri),"position" to obj("line" to line,"character" to column)),id)
        }
        if(ready)action() else pending=action
    }
}
