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

import java.io.*
import java.net.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.*
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import kotlinx.coroutines.channels.Channel
import java.util.Base64
import java.nio.ByteBuffer
import androidx.compose.foundation.text.selection.SelectionContainer

private fun pin(cert:X509Certificate)=MessageDigest.getInstance("SHA-256").digest(cert.encoded).copyOf(12)
private fun addresses()=NetworkInterface.getNetworkInterfaces().toList().filter{it.isUp && !it.isLoopback}
    .sortedBy{if(it.name.startsWith("wlan"))0 else 1}
    .flatMap{iface->iface.inetAddresses.toList().filterIsInstance<Inet4Address>().filter{it.isSiteLocalAddress}}

fun roomCode(address:InetAddress,port:Int,hash:ByteArray):String{
    require(address is Inet4Address && address.isSiteLocalAddress && port in 1024..65535 && hash.size==12)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(ByteBuffer.allocate(18).put(address.address).putShort(port.toShort()).put(hash).array())
}
fun decodeRoom(code:String):Triple<InetAddress,Int,ByteArray>{
    val bytes=Base64.getUrlDecoder().decode(code.filterNot{it.isWhitespace()})
    require(bytes.size==18){"Нужен код из 24 символов"}
    val ip=InetAddress.getByAddress(bytes.copyOfRange(0,4))
    val port=ByteBuffer.wrap(bytes,4,2).short.toInt() and 65535
    require(ip.isSiteLocalAddress && port>=1024){"Неверный код локальной комнаты"}
    return Triple(ip,port,bytes.copyOfRange(6,18))
}
private fun join(code:String):SSLSocket{
    val (ip,port,expected)=decodeRoom(code)
    val trust=object:X509TrustManager{
        override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw java.security.cert.CertificateException()}
        override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
        override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
            if(chain.isEmpty() || !MessageDigest.isEqual(expected,pin(chain.first())))throw java.security.cert.CertificateException("Комната изменилась")
            chain.first().checkValidity()
        }
    }
    val ssl=SSLContext.getInstance("TLS")
    ssl.init(null,arrayOf<TrustManager>(trust),SecureRandom())
    val socket=ssl.socketFactory.createSocket() as SSLSocket
    try{socket.connect(InetSocketAddress(ip,port),6500);return socket}catch(e:Exception){socket.close();throw e}
}

private class PairRoom{
    val outgoing=Channel<String>(128)
    val allow=CompletableDeferred<Boolean>()
    val loaded=CompletableDeferred<Unit>()
    @Volatile var listener:SSLServerSocket?=null
    @Volatile var socket:SSLSocket?=null
    @Volatile var stopped=false
    fun end(){
        stopped=true
        outgoing.close()
        allow.complete(false)
        runCatching{listener?.close()}
        runCatching{socket?.close()}
    }
    @JavascriptInterface fun send(packet:String){
        if(!outgoing.trySend(packet).isSuccess)end()
    }
    suspend fun run(host:Boolean,entry:String,ext:String,code:(String)->Unit,handshake:(String)->Unit,
                    start:suspend (String)->Unit,deliver:suspend (String)->Unit)=withContext(Dispatchers.IO){
        val linked=if(host){
            val address=addresses().firstOrNull()?:error("Подключись к Wi-Fi с локальным IPv4")
            val cert=HeldCertificate.Builder().commonName("Axon Together").build()
            val tls=HandshakeCertificates.Builder().heldCertificate(cert).build()
            val server=tls.sslContext().serverSocketFactory.createServerSocket(0,1,address) as SSLServerSocket
            listener=server
            if(stopped){server.close();error("Закрыто")}
            server.soTimeout=120000
            withContext(Dispatchers.Main){code(roomCode(address,server.localPort,pin(cert.certificate)))}
            val accepted=server.accept() as SSLSocket
            server.close()
            accepted
        }else join(entry)
        socket=linked
        try{
            check(!stopped)
            linked.soTimeout=15000
            linked.tcpNoDelay=true
            linked.startHandshake()
            val input=DataInputStream(linked.inputStream)
            val output=DataOutputStream(linked.outputStream)
            val digits=if(host)input.readInt() else SecureRandom().nextInt(900000)+100000
            require(digits in 100000..999999)
            if(!host){output.writeInt(digits);output.flush()}
            withContext(Dispatchers.Main){handshake(digits.toString())}
            linked.soTimeout=90000
            val language=if(host){
                check(withTimeout(80000){allow.await()}){"Отклонено"}
                output.writeUTF(ext);output.flush();ext
            }else input.readUTF()
            require(language.matches(Regex("[a-z0-9]{1,12}")))
            withContext(Dispatchers.Main){start(language)}
            withTimeout(15000){loaded.await()}
            linked.soTimeout=45000
            coroutineScope{
                val writer=launch{
                    try{
                        for(packet in outgoing){
                            val bytes=packet.toByteArray()
                            output.writeInt(bytes.size);output.write(bytes);output.flush()
                        }
                    }finally{linked.close()}
                }
                try{
                    while(isActive && !stopped){
                        val len=input.readInt()
                        require(len in 2..1200000)
                        val packet=ByteArray(len).also{input.readFully(it)}.decodeToString()
                        require(packet.first() in "DC")
                        withContext(Dispatchers.Main){deliver(packet)}
                    }
                }finally{writer.cancel()}
            }
        }finally{end()}
    }
}

@Composable fun Together(s:Session,b:Buffer?,close:()->Unit){
    val host=b!=null
    var entry by remember{mutableStateOf("")}
    var code by remember{mutableStateOf("")}
    var digits by remember{mutableStateOf("")}
    var active by remember{mutableStateOf(false)}
    var running by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    var name by remember{mutableStateOf("")}
    var leaving by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val room=remember{PairRoom()}
    val original=remember{if(b!=null)b.dir.child(b.path).sourceText() else ""}
    val win=remember{web(s,null){w->
        val ext=name.substringAfterLast('.')
        w.evaluateJavascript("(()=>{studio.start("+JSONObject.quote(original)+",$host,"+JSONObject.quote(ext)+");return true})()"){
            if(it=="true")room.loaded.complete(Unit) else room.loaded.completeExceptionally(Exception("Ошибка редактора"))
        }
    }.apply{addJavascriptInterface(room,"Room")}}
    DisposableEffect(room){onDispose{win.stopLoading();win.destroy();kotlin.concurrent.thread{room.end()}}}
    fun start(){
        if(running)return
        running=true
        scope.launch{
            try{
                require(original.toByteArray().size<=150000){"Лимит комнаты — 150 КБ"}
                val ext=b?.path?.substringAfterLast('.', "txt")?.lowercase()?.takeIf{it.matches(Regex("[a-z0-9]{1,12}"))}?:"txt"
                room.run(host,entry,ext,{code=it},{digits=it},{
                    name=if(b!=null)b.path else "shared.$it"
                    active=true
                    win.loadUrl("https://editor.axon.invalid/editor.html")
                },{packet->win.evaluateJavascript("studio.receive("+JSONObject.quote(packet)+")",null)})
            }catch(e:Exception){status=if(active)"Связь прервана. Сохрани свою копию." else "Не удалось подключиться. Проверь код и общую сеть."}
            finally{running=false;withContext(NonCancellable+Dispatchers.IO){room.end()}}
        }
    }
    val exit={if(active)leaving=true else close()}
    if(leaving)AlertDialog(onDismissRequest={leaving=false},title={Text("Закрыть комнату?")},text={Text("Несохранённые изменения пропадут.")},
        confirmButton={TextButton({close()}){Text("Закрыть")}},dismissButton={TextButton({leaving=false}){Text("Назад")}})
    StudioScreen("Together",exit,action={
        if(active)Button({
            win.evaluateJavascript("studio.text()"){raw->
                runCatching{
                    val text=JSONArray("[$raw]").getString(0)
                    require(text.toByteArray().size<=MAX_TEXT)
                    if(b!=null){
                        check(b.dir.child(name).sourceText()==original){"Исходный файл изменился"}
                        b.act("replace",text);close()
                    }else{
                        val project=s.db.create("Together-"+System.currentTimeMillis().toString().takeLast(7),mapOf(name to text))
                        close();s.open(project)
                    }
                }.onFailure(s::error)
            }
        }){Text("Сохранить и выйти")}
    }){
        if(active){
            Text(status.ifEmpty{"●  Вдвоём   /   $name"},Modifier.padding(14.dp),color=colors.primary)
            AndroidView({win},Modifier.fillMaxSize())
        }else Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            Title(if(host)"Поделиться файлом" else "Войти по коду")
            Text(if(host)"Гость увидит только ${b?.path}. Проверь файл на ключи и пароли." else "Подключитесь к одной сети Wi-Fi. Попроси автора скопировать код комнаты.")
            if(!running && status==""){
                if(!host)Field("Код комнаты",entry){entry=it.trim()}
                Button({start()},Modifier.fillMaxWidth(),enabled=host||entry.isNotBlank()){Text(if(host)"Создать комнату" else "Подключиться")}
            }
            if(running && code!="" && digits==""){
                Surface(color=colors.primaryContainer,shape=curve){
                    Column(Modifier.fillMaxWidth().padding(16.dp)){
                        SelectionContainer{Text(code,fontFamily=mono,fontSize=16.sp)}
                        TextButton({
                            s.ctx.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Axon Together",code))
                            s.toast("Код скопирован")
                        }){Text("Копировать код")}
                    }
                }
                Sub("Ждём второго участника до двух минут")
            }
            if(running && digits!=""){
                Text(digits,fontSize=44.sp,fontWeight=FontWeight.Bold,color=colors.primary,letterSpacing=3.sp)
                Text(if(host)"Сверь эти цифры с другом перед входом." else "Назови цифры автору и дождись подтверждения.")
                if(host)Button({room.allow.complete(true)}){Text("Цифры совпали · впустить")}
            }
            if(running)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(status!="")Text(status,color=colors.error)
        }
    }
}
