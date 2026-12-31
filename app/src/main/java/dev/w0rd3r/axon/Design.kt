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


import androidx.compose.animation.core.*
import androidx.compose.ui.text.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.view.WindowCompat

@OptIn(ExperimentalTextApi::class)
private val googleSans=FontFamily(*listOf(400,500,600,700).map{w->
    Font(R.font.google_sans,weight=FontWeight(w),
        variationSettings=FontVariation.Settings(FontVariation.weight(w),FontVariation.opticalSizing(18.sp)))
}.toTypedArray())
val mono=FontFamily(Font(R.font.jetbrains_mono))
private val typography=Typography().run {
    fun TextStyle.sans()=copy(fontFamily=googleSans,letterSpacing=0.sp)
    copy(displayLarge=displayLarge.sans(),displayMedium=displayMedium.sans(),displaySmall=displaySmall.sans(),
        headlineLarge=headlineLarge.sans(),headlineMedium=headlineMedium.sans(),headlineSmall=headlineSmall.sans(),
        titleLarge=titleLarge.sans(),titleMedium=titleMedium.sans(),titleSmall=titleSmall.sans(),
        bodyLarge=bodyLarge.sans(),bodyMedium=bodyMedium.sans(),bodySmall=bodySmall.sans(),
        labelLarge=labelLarge.sans(),labelMedium=labelMedium.sans(),labelSmall=labelSmall.sans())
}
private val presets=listOf("ADC6FF","86E6C7","CFB6FF","FFD082","FFAC91","FFAECB","9BDDFF","D8F284")
private val names=listOf("Голубой","Мята","Сирень","Песок","Персик","Роза","Лёд","Лайм")
fun hex(value:String)=Color(android.graphics.Color.parseColor("#"+value))
fun Color.rgb()="%06X".format(toArgb() and 0xffffff)

data class Look(
    val mode:Int=0, val accent:String=presets.first(), val wallpaper:Boolean=false,
    val corners:Int=21,val dense:Boolean=false,val compactDock:Boolean=false,
    val speed:Int=1,val code:Int=0,val numbers:Boolean=true,val keys:Boolean=true,val tab:Int=2,
    val codeKey:String="",val codeString:String="",val codeType:String=""
){
    fun save(p:SharedPreferences){
        p.edit().putInt("mode",mode).putString("accent",accent).putBoolean("monet",wallpaper)
            .putInt("corners",corners).putBoolean("dense",dense).putBoolean("compactDock",compactDock)
            .putInt("speed",speed).putInt("code",code).putBoolean("numbers",numbers).putBoolean("keys",keys)
            .putInt("tab",tab).putString("codeKey",codeKey).putString("codeStr",codeString).putString("codeType",codeType).apply()
    }
    companion object{
        fun read(p:SharedPreferences)=Look(p.getInt("mode",if(p.getBoolean("black",false))2 else 0),
            p.getString("accent",presets.first())!!,p.getBoolean("monet",false),p.getInt("corners",21),
            p.getBoolean("dense",false),p.getBoolean("compactDock",false),p.getInt("speed",1),p.getInt("code",0),
            p.getBoolean("numbers",true),p.getBoolean("keys",true),p.getInt("tab",2),
            p.getString("codeKey","")!!,p.getString("codeStr","")!!,p.getString("codeType","")!!)
    }
    val fast get()=speed==2
    val still get()=speed==0
    val ink get()=listOf(
        listOf(if(mode==2)"000000" else "121519","E5E9F2","CBB0FF","85DFB6","8ABAFF","FFBC99","FFE0A3","8895AD","242C3C","39547C"),
        listOf("1E1E2E","CDD6F4","CBA6F7","A6E3A1","89DCEB","FAB387","89B4FA","9399B2","313244","45475A"),
        listOf("101B1B","D4E5DF","FFA579","C6E89B","6FDECC","E3C47E","9AD6F7","8CADA3","1F3532","32554F"),
        listOf("FBFAF7","222935","8C318B","16603B","1952AC","A34412","805600","5B6E86","EFEEE7","C3D9FF"),
        listOf("000000","E0E2E6","E1AEFC","81E6A6","96CAFF","FFC078","FBDF9B","969DAA","1C1F27","374861"),
        listOf("282A36","F8F8F2","FF79C6","F1FA8C","8BE9FD","BD93F9","50FA7B","8892BE","343746","44475A"),
        listOf("1A1B26","C0CAF5","BB9AF7","9ECE6A","7DCFFF","FF9E64","7AA2F7","7886B4","24283B","364A82"),
        listOf("2E3440","ECEFF4","81A1C1","A3BE8C","8FBCBB","B48EAD","88C0D0","8796AF","3B4252","4C566A"),
        listOf("282828","EBDBB2","FB4934","B8BB26","83A598","D3869B","FABD2F","A89984","3C3836","504945")
    )[code].mapIndexed{i,base->when(i){2->codeKey;3->codeString;4->codeType;else->""}.ifEmpty{base}}
}
val appearance=compositionLocalOf{Look()}
val curve @Composable get()=RoundedCornerShape(appearance.current.corners.dp)
val Muted @Composable get()=colors.onSurfaceVariant

@Composable fun AxonTheme(s:Session,content:@Composable ()->Unit){
    val a=s.look
    val day=a.mode==1 || a.mode==3 && !isSystemInDarkTheme()
    val base=if(day)lightColorScheme()else darkColorScheme()
    val system=if(a.wallpaper && Build.VERSION.SDK_INT>=31)
        if(day)dynamicLightColorScheme(s.ctx)else dynamicDarkColorScheme(s.ctx)
    else null
    val selected=system?.primary?:hex(a.accent)
    val raw=when{
        day && selected.luminance()>.29f->lerp(selected,Color.Black,.47f)
        !day && selected.luminance()<.26f->lerp(selected,Color.White,.52f)
        else -> selected
    }
    val primary by animateColorAsState(raw,tween(if(a.still)0 else 210),label="accent")
    val bg=when{a.mode==2->Color.Black;day->lerp(Color.White,primary,.04f);else->lerp(Color(0xff0C0D10),primary,.033f)}
    val surface=when{day->Color.White;a.mode==2->lerp(Color.Black,primary,.11f);else->lerp(Color(0xff121419),primary,.07f)}
    val fg=if(day) Color(0xff151820) else Color(0xffF0F1F6)
    val muted=if(day)Color(0xff515766)else Color(0xffB4BDCE)
    val onAccent=if(primary.luminance()>.19f)Color(0xff091224)else Color.White
    val tinted=lerp(surface,primary,if(day).16f else .24f)
    val scheme=base.copy(primary=primary,onPrimary=onAccent,primaryContainer=tinted,onPrimaryContainer=fg,
        secondary=primary,onSecondary=onAccent,secondaryContainer=tinted,onSecondaryContainer=fg,
        background=bg,onBackground=fg,surface=bg,onSurface=fg,surfaceContainer=surface,
        surfaceContainerLow=surface,surfaceContainerHigh=lerp(surface,primary,.045f),surfaceContainerHighest=lerp(surface,primary,.13f),
        surfaceVariant=tinted,onSurfaceVariant=muted,outline=muted.copy(.68f),outlineVariant=muted.copy(.23f),surfaceTint=primary)
    SideEffect{
        WindowCompat.getInsetsController(s.ctx.window,s.ctx.window.decorView).apply {
            isAppearanceLightStatusBars=day
            isAppearanceLightNavigationBars=day
        }
    }
    CompositionLocalProvider(appearance provides a){
        MaterialTheme(colorScheme=scheme,typography=typography,content=content)
    }
}

@Composable fun Options(names:List<String>,selected:Int,choose:(Int)->Unit){
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainer,CircleShape).padding(4.dp)){
        names.forEachIndexed{i,t->
            val on=i==selected
            val fill by animateColorAsState(if(on)colors.secondaryContainer else colors.surfaceContainer,label="option")
            Box(Modifier.weight(1f).clip(CircleShape).background(fill).clickable{choose(i)}.padding(vertical=11.dp),contentAlignment=Alignment.Center){
                Text(t,fontSize=13.sp,maxLines=1,fontWeight=if(on)FontWeight.Bold else FontWeight.Medium,color=if(on)colors.onSecondaryContainer else Muted)
            }
        }
    }
}
@Composable private fun HexEdit(title:String,color:String,onClose:()->Unit,change:(String)->Unit){
    var value by remember{mutableStateOf(color)}
    Popup(title,onClose){
        Box(Modifier.fillMaxWidth().height(62.dp).background(hex(value.takeIf{it.length==6}?:color),curve))
        Field("HEX • RRGGBB",value){raw->value=raw.removePrefix("#").uppercase().filter{it in "0123456789ABCDEF"}.take(6)}
        Button({change(value);onClose()},enabled=value.length==6){Text("Применить")}
    }
}
@Composable fun AppearancePanel(s:Session,editor:Boolean){
    val a=s.look
    var picker by remember{mutableIntStateOf(-1)}
    val ink=a.ink
    val labels=listOf("Акцент","Ключевые слова","Строки","Типы и теги")
    if(picker in labels.indices) HexEdit(labels[picker],if(picker==0)a.accent else ink[picker+1],{picker=-1}){
        s.look=when(picker){
            0->a.copy(accent=it,wallpaper=false)
            1->a.copy(codeKey=it)
            2->a.copy(codeString=it)
            else->a.copy(codeType=it)
        }
    }
    if(!editor){
    Surface(shape=curve,color=colors.surfaceContainer,modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.padding(17.dp),verticalAlignment=Alignment.CenterVertically){
            Text("Aa",fontWeight=FontWeight.Bold,fontSize=34.sp,color=colors.primary)
            Column(Modifier.weight(1f).padding(start=15.dp)){
                Text("Google Sans",fontSize=17.sp,fontWeight=FontWeight.Bold)
                Sub(if(a.wallpaper)"Палитра обоев" else "#${a.accent}")
            }
            FilledIconButton({picker=0},shape=curve){Icon(icons.Palette,"Свой цвет")}
        }
    }
    Options(listOf("Тёмная","Светлая","AMOLED","Система"),a.mode){s.look=a.copy(mode=it)}
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.SpaceBetween){
        presets.forEachIndexed{i,t->
            val selected=!a.wallpaper && a.accent==t
            Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(CircleShape).background(hex(t)).clickable{
                s.look=a.copy(wallpaper=false,accent=t)
            },contentAlignment=Alignment.Center){
                if(selected)Icon(icons.Check,names[i],Modifier.size(20.dp),tint=Charcoal)
            }
        }
        Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(CircleShape).background(colors.secondaryContainer).clickable{picker=0},
            contentAlignment=Alignment.Center){Icon(icons.Colorize,"Свой HEX",Modifier.size(20.dp))}
    }
    if(Build.VERSION.SDK_INT>=31)Toggle("Цвета обоев",a.wallpaper){s.look=a.copy(wallpaper=it)}
    Row(verticalAlignment=Alignment.CenterVertically){
        Text("Скругление",Modifier.weight(1f))
        Sub("${a.corners} dp")
    }
    Slider(a.corners.toFloat(),{s.look=a.copy(corners=it.toInt())},valueRange=4f..28f,steps=23)
    Toggle("Плотный список",a.dense){s.look=a.copy(dense=it)}
    Toggle("Пилюля без подписей",a.compactDock){s.look=a.copy(compactDock=it)}
    Sub("Анимации")
    Options(listOf("Выкл.","Плавные","Быстрые"),a.speed){s.look=a.copy(speed=it)}
    Spacer(Modifier.height(8.dp))
    return
    }
    Surface(shape=curve,color=hex(ink[0]),modifier=Modifier.fillMaxWidth(),border=BorderStroke(1.dp,colors.outlineVariant)){
        Column(Modifier.padding(15.dp)){
            val lines=listOf(listOf(2 to "fun ",6 to "main",1 to "() {"),listOf(1 to "  ",2 to "val ",1 to "x: ",4 to "Int",1 to " = ",5 to "2"),
                listOf(1 to "  ",6 to "print",1 to "(",3 to "\"Axon\"",1 to ")"),listOf(1 to "}"))
            lines.forEachIndexed{i,line->
                Text(buildAnnotatedString{
                    if(a.numbers)withStyle(SpanStyle(color=hex(ink[7]))){append("${i+1}  ")}
                    line.forEach{(n,t)->withStyle(SpanStyle(color=hex(ink[n]))){append(t)}}
                },fontFamily=mono,fontSize=s.size.sp,lineHeight=(s.size*1.52f).sp,softWrap=false)
            }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
        codeNames.forEachIndexed{i,t->
            FilterChip(a.code==i,{s.look=a.copy(code=i,codeKey="",codeString="",codeType="")},{Text(t)})
        }
    }
    for(i in 1..3)Row(Modifier.fillMaxWidth().clickable{picker=i}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
        Box(Modifier.size(22.dp).background(hex(ink[i+1]),CircleShape).border(1.dp,colors.outline,CircleShape))
        Text(labels[i],Modifier.weight(1f).padding(start=12.dp));Sub("#${ink[i+1]}")
    }
    Toggle("Номера строк",a.numbers){s.look=a.copy(numbers=it)}
    Toggle("Панель символов",a.keys){s.look=a.copy(keys=it)}
    Options(listOf("2 пробела","4 пробела"),if(a.tab==2)0 else 1){s.look=a.copy(tab=2+2*it)}
}


val codeNames=listOf("Axon","Catppuccin Mocha","Forest","Paper","OLED","Dracula","Tokyo Night","Nord","Gruvbox")
