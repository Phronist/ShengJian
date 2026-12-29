package cn.qinjian

import android.content.Context
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

enum class Appearance(val label:String) {
    SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色");
    fun dark(systemDark:Boolean)=this==DARK || (this==SYSTEM && systemDark)
}

class Preferences(context:Context) {
    private val prefs=context.getSharedPreferences("interface",Context.MODE_PRIVATE)
    var appearance by mutableStateOf(Appearance.entries.firstOrNull { it.name==prefs.getString("appearance",null) }
        ?: Appearance.SYSTEM)
        private set
    var tactile by mutableStateOf(prefs.getBoolean("tactile",true))
        private set
    fun choose(value:Appearance) {
        appearance=value
        prefs.edit().putString("appearance",value.name).apply()
    }
    fun touch(value:Boolean) {
        tactile=value
        prefs.edit().putBoolean("tactile",value).apply()
    }
}

val LocalPreferences=staticCompositionLocalOf<Preferences> { error("Missing preferences") }

class Palette(val dark:Boolean) {
    val blue=if(dark) Color(0xff69afff) else Color(0xff0865e8)
    val ink=if(dark) Color(0xfff5f5f7) else Color(0xff17191f)
    val muted=if(dark) Color(0xffaaaab4) else Color(0xff666b78)
    val rule=if(dark) Color(0xff46464e) else Color(0xffd5d8e0)
    val quiet=if(dark) Color(0xff2b2b30) else Color(0xffe9ebf1)
    val bg=if(dark) Color(0xff08080a) else Color(0xfff4f5f9)
    val panel=if(dark) Color(0xff17171a) else Color.White
    val red=if(dark) Color(0xffff6961) else Color(0xffda302c)
    val needle=if(dark) Color(0xffff5c51) else Color(0xffff463b)
    val sheet=if(dark) Color(0xfa222225) else Color(0xfaf6f6f8)
    val segment=if(dark) Color(0xff36363b) else Color(0xffe4e4e9)
    val thumb=if(dark) Color(0xff222225) else panel
    private val tracks=if(dark) listOf(blue,Color(0xffbf9aff),Color(0xff50d5be),Color(0xffffab66),Color(0xffff86ba),Color(0xff98a2ff))
        else listOf(blue,Color(0xff8052cc),Color(0xff008075),Color(0xffc55911),Color(0xffc33578),Color(0xff4654c5))
    fun track(index:Int)=tracks[index%tracks.size]
    val scheme=(if(dark) darkColorScheme() else lightColorScheme()).copy(
        primary=blue,onPrimary=panel,background=bg,onBackground=ink,surface=panel,surfaceContainerHigh=panel,
        surfaceVariant=quiet,onSurfaceVariant=muted,onSurface=ink,error=red,outline=rule,surfaceTint=blue)
}

private val day=Palette(false)
private val night=Palette(true)
val LocalPalette=staticCompositionLocalOf { day }
val Blue @Composable @ReadOnlyComposable get()=LocalPalette.current.blue
val Ink @Composable @ReadOnlyComposable get()=LocalPalette.current.ink
val Muted @Composable @ReadOnlyComposable get()=LocalPalette.current.muted
val Rule @Composable @ReadOnlyComposable get()=LocalPalette.current.rule
val Quiet @Composable @ReadOnlyComposable get()=LocalPalette.current.quiet
val Bg @Composable @ReadOnlyComposable get()=LocalPalette.current.bg
val Panel @Composable @ReadOnlyComposable get()=LocalPalette.current.panel
val Red @Composable @ReadOnlyComposable get()=LocalPalette.current.red

@Composable fun MainActivity.StudioTheme(prefs:Preferences,content:@Composable ()->Unit) {
    val dark=prefs.appearance.dark(isSystemInDarkTheme())
    val palette=if(dark) night else day
    LaunchedEffect(dark) {
        val style=if(dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0,0)
        enableEdgeToEdge(style,style)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(palette.bg.toArgb()))
    }
    CompositionLocalProvider(LocalPalette provides palette,LocalPreferences provides prefs) {
        MaterialTheme(colorScheme=palette.scheme,content=content)
    }
}

@Composable fun Settings(close:()->Unit) {
    val prefs=LocalPreferences.current
    Prompt("设置",dismiss=close,confirm=close,cancelLabel=null) {
        Text("外观",Modifier.padding(start=6.dp),color=Muted,fontSize=14.sp)
        Row(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(20.dp)).padding(8.dp).selectableGroup()) {
            Appearance.entries.forEach { option ->
                val selected=option==prefs.appearance
                val border by androidx.compose.animation.animateColorAsState(if(selected) Blue else Rule,androidx.compose.animation.core.tween(160),label="外观选择")
                Column(Modifier.weight(1f).respond(selected=selected,tactile=true,row=true,shape=RoundedCornerShape(12.dp)){ prefs.choose(option) }
                    .padding(horizontal=5.dp,vertical=9.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.widthIn(max=104.dp).fillMaxWidth().height(86.dp)
                        .border(if(selected) 2.dp else 1.dp,border,RoundedCornerShape(16.dp))
                        .padding(4.dp).clip(RoundedCornerShape(12.dp))) {
                        Canvas(Modifier.fillMaxSize()) {
                            when(option) {
                                Appearance.LIGHT -> sample(day)
                                Appearance.DARK -> sample(night)
                                Appearance.SYSTEM -> {
                                    clipRect(right=center.x) { sample(day) }
                                    clipRect(left=center.x) { sample(night) }
                                }
                            }
                        }
                    }
                    Text(option.label,Modifier.padding(top=8.dp),color=if(selected) Blue else Ink,
                        fontWeight=if(selected) FontWeight.SemiBold else FontWeight.Normal,fontSize=14.sp)
                }
            }
        }
        Text("交互",Modifier.padding(start=6.dp,top=4.dp),color=Muted,fontSize=14.sp)
        Setting("触感反馈",prefs.tactile,prefs::touch)
        Text("点按、拖动和吸附时提供轻微振动，强度由系统控制。",Modifier.padding(horizontal=6.dp),
            color=Muted,fontSize=13.sp,lineHeight=19.sp)
    }
}

// A miniature timeline keeps the preview independent of the active project.
private fun DrawScope.sample(p:Palette) {
    val w=size.width
    val h=size.height
    drawRect(p.bg)
    drawRoundRect(p.blue.copy(.12f),Offset(.08f*w,.17f*h),Size(.84f*w,.48f*h),CornerRadius(5.dp.toPx()))
    val bars=floatArrayOf(.06f,.1f,.26f,.18f,.36f,.24f,.1f,.16f,.23f,.13f,.09f,.18f,.33f,.21f,.12f,.07f,.04f)
    bars.forEachIndexed { i,v ->
        val x=w*(.14f+i*.045f)
        drawLine(p.blue,Offset(x,h*(.41f-v/2)),Offset(x,h*(.41f+v/2)),w*.025f,StrokeCap.Round)
    }
    drawLine(p.needle,Offset(.58f*w,h*.1f),Offset(.58f*w,h*.7f),1.3.dp.toPx(),StrokeCap.Round)
    drawCircle(p.ink,5.dp.toPx(),Offset(.5f*w,h*.83f))
    for(x in listOf(.28f,.72f)) drawCircle(p.muted,2.6.dp.toPx(),Offset(x*w,h*.83f))
}
