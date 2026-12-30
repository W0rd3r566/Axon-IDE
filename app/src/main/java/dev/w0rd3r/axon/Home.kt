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


import android.graphics.BitmapFactory
import androidx.compose.animation.core.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.automirrored.rounded.Sort

private val types = mapOf(
    "kt" to "kotlin","kts" to "kotlin","py" to "python","html" to "html5","htm" to "html5","css" to "css3",
    "js" to "javascript","mjs" to "javascript","jsx" to "react","tsx" to "react","ts" to "typescript",
    "go" to "go","rs" to "rust","c" to "c","h" to "c","cpp" to "cplusplus","hpp" to "cplusplus",
    "java" to "java","swift" to "swift","dart" to "dart","lua" to "lua","sh" to "bash",
    "md" to "markdown","xml" to "xml","yaml" to "yaml","yml" to "yaml","cs" to "csharp",
    "json" to "json","php" to "php","rb" to "ruby","gradle" to "gradle","vue" to "vuejs",
    "sql" to "mysql","db" to "sqlite","dockerfile" to "docker","github" to "github"
)
private val displayNames=mapOf("kotlin" to "Kotlin","html5" to "HTML","css3" to "CSS","javascript" to "JavaScript",
    "typescript" to "TypeScript","csharp" to "C#","cplusplus" to "C++","json" to "JSON","xml" to "XML",
    "php" to "PHP","yaml" to "YAML","mysql" to "SQL","vuejs" to "Vue","sqlite" to "SQLite")
fun language(path:String)=when {
    path.endsWith("gradle.kts")->"gradle"
    path.endsWith("AndroidManifest.xml")->"android"
    path.endsWith("package.json")->"nodejs"
    else -> types[path.substringAfterLast('/').substringAfterLast('.').lowercase()]
}
fun projectLanguage(files:List<String>):String? {
    val langs=files.mapNotNull(::language)
    if("android" in langs && "kotlin" in langs)return "kotlin"
    if("index.html" in files)return "html5"
    return langs.filterNot{it in setOf("gradle","json","xml","yaml","markdown","nodejs","css3")}.groupingBy{it}
        .eachCount().maxByOrNull{it.value}?.key ?: langs.firstOrNull()
}
private val logos=android.util.LruCache<String,ImageBitmap>(35)
@Composable fun Logo(id:String?,size:Dp,description:String?=null) {
    val ctx=LocalContext.current
    if(id==null){
        Icon(icons.InsertDriveFile,description,Modifier.size(size),tint=colors.primary)
        return
    }
    val image=remember(id) {
        logos.get(id) ?: ctx.assets.open("generated/icons/$id.png").use {
            BitmapFactory.decodeStream(it).asImageBitmap().also{img->logos.put(id,img)}
        }
    }
    val mono=id in listOf("github","rust","markdown","gradle")
    val contrast=id in listOf("lua","yaml","bash","mysql","json")
    Image(image,description,if(contrast) Modifier.size(size).background(Color(0xffE6EDF7),RoundedCornerShape(24)).padding(size*.09f)
        else Modifier.size(size),colorFilter=if(mono) ColorFilter.tint(colors.onSurface) else null,
        filterQuality=FilterQuality.High)
}

@Composable fun TemplatePicker(selected:String,choose:(String)->Unit){
    starters.keys.chunked(2).forEach { group ->
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            group.forEach{type->
                val active=type==selected
                val fill by animateColorAsState(if(active)colors.secondaryContainer else colors.background,label="template")
                Surface({choose(type)},Modifier.weight(1f),shape=RoundedCornerShape(16.dp),color=fill,
                    border=if(active) BorderStroke(1.dp,colors.primary) else null){
                    Row(Modifier.padding(9.dp,13.dp),verticalAlignment=Alignment.CenterVertically){
                        Logo(language(starters.getValue(type).keys.first()),21.dp)
                        Text(type,Modifier.padding(start=7.dp),fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    Sub(if(selected in listOf("Web","Python","JavaScript","Lua"))"Запуск прямо на устройстве" else "Подсветка и редактирование")
}

private val titles=listOf("Проекты","Ассистент","Плагины","Настройки")
private val symbols=listOf(icons.Folder,icons.AutoAwesome,icons.Extension,icons.Settings)

@Composable private fun Dock(index:Int,select:(Int)->Unit){
    val look=appearance.current
    val position by animateFloatAsState(index.toFloat(),if(look.still)snap()else spring(.80f,if(look.fast)920f else 430f),label="pill position")
    val rise=remember{Animatable(0f)}
    LaunchedEffect(look.speed){if(look.still)rise.snapTo(1f) else rise.animateTo(1f,spring(.79f,if(look.fast)820f else 360f))}
    Surface(
        modifier=Modifier.padding(horizontal=18.dp,vertical=12.dp).widthIn(max=414.dp).fillMaxWidth()
            .graphicsLayer {translationY=(1-rise.value)*48.dp.toPx();alpha=rise.value.coerceIn(0f,1f)},
        shape=CircleShape,color=colors.surfaceContainer,shadowElevation=12.dp,
        border=BorderStroke(1.dp,Color.White.copy(alpha=.07f))
    ){
        BoxWithConstraints(Modifier.padding(6.dp).height(52.dp).selectableGroup()){
            val unit=if(look.compactDock || maxWidth<284.dp)maxWidth/4 else (maxWidth*.56f)/3
            val wide=maxWidth-unit*3
            Box(Modifier.offset{IntOffset((unit.toPx()*position).toInt(),0)}.width(wide).fillMaxHeight().background(colors.primary,CircleShape))
            symbols.forEachIndexed{i,icon->
                val selected=i==index
                val fraction=(1-kotlin.math.abs(position-i)).coerceIn(0f,1f)
                val width=unit+(wide-unit)*fraction
                val x=unit*i+(wide-unit)*(i-position).coerceIn(0f,1f)
                val tint=lerp(Muted,colors.onPrimary,fraction)
                val pop by animateFloatAsState(if(selected)1f else .91f,if(look.still)snap()else spring(.52f,480f),label="icon scale")
                Row(Modifier.offset(x=x).width(width).fillMaxHeight().clip(CircleShape)
                    .semantics{contentDescription=titles[i]}.selectable(selected,role=Role.Tab){select(i)},
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
                    Icon(icon,null,Modifier.size(24.dp).scale(pop).rotate(if(i==3) (pop-.91f)*240 else 0f),tint=tint)
                    if(fraction>.58f && wide>unit)Text(titles[i],Modifier.padding(start=7.dp).alpha(((fraction-.58f)/.42f).coerceIn(0f,1f)),
                        color=tint,fontSize=13.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable private fun EmptyArt(){
    val primary=colors.primary
    val t=remember{Animatable(0f)}
    val design=appearance.current
    LaunchedEffect(design.speed){if(design.still)t.snapTo(1f) else t.animateTo(1f,spring(.62f,if(design.fast)430f else 115f))}
    Box(Modifier.size(276.dp,184.dp),contentAlignment=Alignment.Center){
        Canvas(Modifier.fillMaxSize()){
            val r=68.dp.toPx()
            val a=t.value
            drawCircle(Brush.radialGradient(listOf(primary.copy(.13f),Color.Transparent),center,r*1.45f),r*1.45f)
            rotate(-17f*a){
                drawOval(primary.copy(.33f),center-Offset(r*1.84f,r*.76f),Size(r*3.68f,r*1.52f),style=Stroke(1.dp.toPx()))
                drawCircle(Mint,4.dp.toPx(),center+Offset(r*1.48f,r*.45f))
            }
            rotate(27f*a){
                drawOval(primary.copy(.19f),center-Offset(r*1.54f,r*.86f),Size(r*3.08f,r*1.72f),style=Stroke(1.dp.toPx()))
            }
        }
        Box(Modifier.graphicsLayer{scaleX=t.value;scaleY=t.value;rotationZ=-7f*t.value}.size(105.dp,91.dp)
            .background(Brush.linearGradient(listOf(primary.copy(.32f),primary.copy(.08f))),RoundedCornerShape(27.dp))
            .border(1.dp,primary.copy(.4f),RoundedCornerShape(27.dp)),contentAlignment=Alignment.Center){
            Icon(icons.Terminal,null,Modifier.size(56.dp),tint=primary)
        }
        listOf(Triple("kotlin",-92,-25),Triple("python",89,-32),Triple("javascript",-60,56)).forEachIndexed{i,(name,x,y)->
            Box(Modifier.graphicsLayer{
                translationX=x.dp.toPx()*t.value
                translationY=y.dp.toPx()*t.value
                rotationZ=(if(i==1)14f else -12f)*t.value
                alpha=t.value.coerceIn(0f,1f)
            }.size(if(i==2)40.dp else 48.dp).background(colors.surfaceContainer,RoundedCornerShape(15.dp))
                .border(1.dp,Color.White.copy(.08f),RoundedCornerShape(15.dp)),contentAlignment=Alignment.Center){
                Logo(name,if(i==2)21.dp else 26.dp)
            }
        }
    }
}

@Composable private fun EmptyProjects(s:Session,openFile:()->Unit){
    Column(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=16.dp),horizontalAlignment=Alignment.CenterHorizontally){
        EmptyArt()
        Spacer(Modifier.height(18.dp))
        Text("Первый проект",fontSize=28.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.7).sp)
        Text("Выбери язык, открой файл или импортируй\nрепозиторий с GitHub.",Modifier.padding(top=9.dp,bottom=24.dp),
            color=Muted,fontSize=15.sp,textAlign=TextAlign.Center,lineHeight=21.sp)
        Button({s.dialog="create"},Modifier.fillMaxWidth().height(56.dp),shape=curve){
            Icon(icons.Add,null);Text("  Новый проект",fontWeight=FontWeight.Bold,fontSize=16.sp)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
            listOf("Открыть","GitHub").forEachIndexed{i,label->
                Surface({if(i==0)openFile()else s.dialog="github"},Modifier.weight(1f).height(53.dp),shape=curve,color=colors.surfaceContainer){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center){
                        if(i==0)Icon(icons.FolderOpen,null)else Logo("github",23.dp)
                        Text("  $label",fontWeight=FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable private fun ProjectLine(s:Session,dir:File,first:Boolean,modifier:Modifier){
    val files=remember(dir,s.list){dir.paths()}
    val lang=remember(files){projectLanguage(files)}
    val last=s.prefs.getString("last/${dir.name}",null)?:files.firstOrNull().orEmpty()
    val name=displayNames[lang]?:lang?.replaceFirstChar{it.uppercase()}?:"Файлы"
    val updated=android.text.format.DateUtils.getRelativeTimeSpanString(dir.lastModified(),System.currentTimeMillis(),android.text.format.DateUtils.MINUTE_IN_MILLIS)
    val color=colors.primary
    Surface({s.open(dir)},modifier.fillMaxWidth(),color=colors.surfaceContainer,shape=curve){
        Row(Modifier.then(if(first)Modifier.background(Brush.linearGradient(listOf(color.copy(.16f),color.copy(.02f))))else Modifier)
            .padding(start=16.dp,end=3.dp,top=if(s.look.dense)8.dp else if(first)22.dp else 13.dp,bottom=if(s.look.dense)8.dp else if(first)22.dp else 13.dp),
            verticalAlignment=Alignment.CenterVertically){
            Logo(lang,if(first)40.dp else 32.dp)
            Column(Modifier.padding(start=15.dp).weight(1f)){
                Text(dir.name,fontSize=if(first)21.sp else 17.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(if(first)"$name  ·  $last" else "$name  ·  $updated",fontSize=13.sp,color=Muted,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            Glyph(icons.MoreVert,"Проект ${dir.name}"){s.selected=dir;s.dialog="manage"}
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable fun Home(s:Session){
    var query by remember{mutableStateOf("")}
    var search by remember{mutableStateOf(false)}
    var reverse by remember{mutableStateOf(false)}
    val importDoc=rememberLauncherForActivityResult(OpenDocument()){uri->if(uri!=null)s.task({
        val name=s.ctx.contentResolver.query(uri,null,null,null,null)?.use{if(it.moveToFirst())it.getString(it.getColumnIndexOrThrow("_display_name"))else null}?:"project.zip"
        s.ctx.contentResolver.openInputStream(uri)!!.use{
            if(name.endsWith(".zip",true))s.db.unpack(name.dropLast(4),it)
            else s.db.create(name.substringBeforeLast('.').ifEmpty{"Source"},mapOf(name to it.bounded(MAX_TEXT).decodeToString(throwOnInvalidSequence=true)))
        }
    },s::open)}
    val export=rememberLauncherForActivityResult(CreateDocument("application/zip")){uri->
        val p=s.selected
        if(uri!=null && p!=null)s.task({s.ctx.contentResolver.openOutputStream(uri)!!.use{p.archive(it)}}){s.toast("ZIP сохранён")}
    }
    if(s.dialog=="export"){
        LaunchedEffect(Unit){s.dialog="";export.launch(s.selected!!.name+".zip")}
    }

    val openFile:()->Unit={importDoc.launch(arrayOf("*/*"))}
    BackHandler((s.page!=0 || search) && s.project==null){s.page=0;search=false;query=""}
    Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally){
        Row(Modifier.fillMaxWidth().padding(start=20.dp,end=10.dp,top=7.dp,bottom=4.dp).height(48.dp),verticalAlignment=Alignment.CenterVertically){
            Image(painterResource(R.drawable.mark),"Axon",Modifier.size(34.dp))
            Text("Axon IDE",Modifier.weight(1f).padding(start=10.dp),fontSize=21.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.5).sp)
            if(s.release!=null)Glyph(icons.SystemUpdate,"Обновить"){s.dialog="update"}
            if(s.page==0 && s.list.isNotEmpty())Glyph(if(search)icons.Close else icons.Search,"Поиск"){search=!search;query=""}
            if(s.page==2)Glyph(icons.MenuBook,"Документация"){s.dialog="docs"}
        }
        if(s.loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        AnimatedContent(s.page,Modifier.weight(1f).fillMaxWidth(),transitionSpec={
            val sign=if(targetState>initialState)1 else -1
            if(s.look.still) return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None
            if(s.look.fast) return@AnimatedContent (slideInHorizontally(tween(160)){sign*it/10}+fadeIn(tween(100))) togetherWith fadeOut(tween(80))
            (slideInHorizontally(spring(.9f,390f)){sign*it/6}+fadeIn(tween(190))) togetherWith
                (slideOutHorizontally(tween(150)){-sign*it/8}+fadeOut(tween(130)))
        },label="sections"){page->
            val empty=page==0 && s.list.isEmpty()
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(17.dp,6.dp,17.dp,20.dp),
                verticalArrangement=if(empty)Arrangement.Center else Arrangement.spacedBy(10.dp)){
                if(!empty)item{
                    Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(top=8.dp,bottom=6.dp)){
                        Text(titles[page],Modifier.weight(1f),fontSize=32.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1).sp)
                        if(page==0 && s.list.size>1)Glyph(Icons.AutoMirrored.Rounded.Sort,"Порядок"){reverse=!reverse}
                    }
                }
                when(page){
                    0->if(empty)item{EmptyProjects(s,openFile)}else{
                        item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Button({s.dialog="create"},Modifier.weight(1f).height(56.dp),shape=curve,contentPadding=PaddingValues(4.dp)){
                                Icon(icons.Add,null);Text(" Новый проект",fontWeight=FontWeight.Bold,fontSize=16.sp)
                            }
                            Surface(openFile,Modifier.size(56.dp),shape=curve,color=colors.surfaceContainer){
                                Box(contentAlignment=Alignment.Center){Icon(icons.FolderOpen,"Открыть файл или ZIP")}
                            }
                            Surface({s.dialog="github"},Modifier.size(56.dp),shape=curve,color=colors.surfaceContainer){
                                Box(contentAlignment=Alignment.Center){Logo("github",26.dp,"GitHub")}
                            }
                        }}
                        if(search)item{Field("Имя проекта",query){query=it}}
                        val pinned=!search && !reverse
                        if(pinned){
                            item {Text("Продолжить",Modifier.padding(top=12.dp),fontSize=19.sp,fontWeight=FontWeight.SemiBold)}
                            val first=s.list.first()
                            item(key=first.path){ProjectLine(s,first,true,Modifier.animateItem())}
                            if(s.list.size>1)item{Text("Остальные проекты",Modifier.padding(top=13.dp),fontSize=19.sp,fontWeight=FontWeight.SemiBold)}
                        }
                        val rows=s.list.drop(if(pinned)1 else 0).filter{it.name.contains(query,true)}.let{if(reverse)it.reversed() else it}
                        if(rows.isEmpty() && search)item{Sub("Проектов с таким названием нет")}
                        items(rows,key={it.path}){p-> ProjectLine(s,p,false,Modifier.animateItem())}
                    }
                    1->item{Assistant(s,null,null)}
                    2->item{Plugins(s)}
                    3->item{Settings(s)}
                }
            }
        }
        AnimatedVisibility(!WindowInsets.isImeVisible, enter=slideInVertically{it}+fadeIn(),exit=slideOutVertically{it}+fadeOut()){
            Dock(s.page){s.page=it;search=false;query=""}
        }
    }
}

fun displayNamesForFile(path:String):String{
    val lang=language(path)
    return displayNames[lang]?:lang?.replaceFirstChar{it.uppercase()}?:"Текст"
}
