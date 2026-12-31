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


fun providerFor(id:String):String?{
    val n=id.lowercase()
    return when{
        "claude" in n || "anthropic" in n->"claude"
        "deepseek" in n->"deepseek"
        "gemini" in n || "gemma" in n->"gemini"
        "qwen" in n->"qwen"
        "grok" in n->"grok"
        "llama" in n->"meta"
        "mistral" in n || "mixtral" in n || "codestral" in n->"mistral"
        "command-r" in n || "cohere" in n->"cohere"
        "kimi" in n || "moonshot" in n->"kimi"
        "sonar" in n||"perplexity" in n->"perplexity"
        "minimax" in n->"minimax"
        "glm" in n->"zai"
        "phi-" in n->"microsoft"
        "nvidia" in n->"nvidia"
        "gpt" in n || "openai" in n || n.matches(Regex("o[134](-.*)?"))->"openai"
        else->null
    }
}
@Composable fun ProviderIcon(id:String){
    val ctx=LocalContext.current
    val name=providerFor(id)
    Box(Modifier.size(42.dp).background(if(name==null)colors.secondaryContainer else Color.White,RoundedCornerShape(14.dp)),contentAlignment=Alignment.Center){
        if(name==null)Text(id.take(1).uppercase(),fontWeight=FontWeight.Bold)
        else Image(remember(name){ctx.assets.open("generated/providers/$name.png").use{android.graphics.BitmapFactory.decodeStream(it).asImageBitmap()}},name,Modifier.size(27.dp))
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ModelPicker(s:Session,url:String,token:String,current:String,select:(String,String)->Unit){
    var items by remember{mutableStateOf(emptyList<String>())}
    var search by remember{mutableStateOf("")}
    var root by remember{mutableStateOf("")}
    var cached by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    val scope=rememberCoroutineScope()
    val base=url.trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/models")
    Surface(shape=curve,color=colors.surfaceContainerHigh){
        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
            ProviderIcon(current)
            Column(Modifier.weight(1f).padding(horizontal=10.dp)){
                Text(current.ifBlank{"Выбери модель"},maxLines=2,fontWeight=FontWeight.SemiBold,overflow=TextOverflow.Ellipsis)
                Sub(if(busy)"Получаю список…" else "Доступные модели")
            }
            if(busy)CircularProgressIndicator(Modifier.size(24.dp)) else FilledTonalButton({
                busy=true;error=""
                scope.launch{
                    try{
                        val result=withContext(Dispatchers.IO){
                            val secret=token.ifBlank{if(s.prefs.getString("url",ENDPOINT)==base)Vault(s.prefs).read(base) else ""}
                            fetchModels(base,secret).let{Triple(it.first,it.second,secret)}
                        }
                        root=result.first;items=result.second;cached=result.third;search=""
                    }catch(e:Exception){error=e.message?:"Ошибка запроса"}finally{busy=false}
                }
            }){Text("Загрузить")}
        }
    }
    if(error!="")Text(error,color=colors.error)
    if(items.isNotEmpty()){
        val close={items=emptyList<String>();cached=""}
        ModalBottomSheet(onDismissRequest=close){
            Column(Modifier.fillMaxWidth().padding(horizontal=20.dp).navigationBarsPadding().imePadding()){
                Title("Модели · "+items.size)
                Sub(root+"/models")
                Field("Поиск по названию",search){search=it}
                LazyColumn(Modifier.fillMaxWidth().heightIn(max=450.dp),contentPadding=PaddingValues(vertical=14.dp)){
                    val found=items.filter{it.contains(search,true)}
                    if(found.isEmpty())item{Sub("Совпадений нет")}
                    items(found,key={it}){name->
                        Row(Modifier.fillMaxWidth().clip(curve).clickable{
                            runCatching{
                                Vault(s.prefs).put(cached,root)
                                s.prefs.edit().putString("model",name).apply()
                                select(root,name);close();s.toast("Модель сохранена")
                            }.onFailure(s::error)
                        }.padding(vertical=9.dp,horizontal=6.dp),verticalAlignment=Alignment.CenterVertically){
                            ProviderIcon(name)
                            Text(name,Modifier.weight(1f).padding(horizontal=12.dp),fontWeight=FontWeight.Medium)
                            if(name==current)Icon(icons.Check,null,tint=colors.primary)
                        }
                    }
                }
            }
        }
    }
}
