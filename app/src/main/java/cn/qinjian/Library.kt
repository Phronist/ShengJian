package cn.qinjian

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

// A set of three track sleeves, with a cut marker printed on the front one.
@Composable private fun Sleeve(index:Int,mod:Modifier) {
    val palette=listOf(
        listOf(Color(0xff58b7ff),Color(0xff1169fa),Color(0xff3744e5)),
        listOf(Color(0xffffac69),Color(0xffff6e59),Color(0xfff03251)),
        listOf(Color(0xffb7a2ff),Color(0xff8555ff),Color(0xff5739da)),
        listOf(Color(0xff5de4ce),Color(0xff04bcb0),Color(0xff008787))
    )
    val brush=Brush.linearGradient(palette[index%palette.size])
    Box(mod.background(brush,RoundedCornerShape(22)),contentAlignment=Alignment.Center) {
        Canvas(Modifier.fillMaxSize(.83f)) {
            val samples=floatArrayOf(.05f,.18f,.32f,.23f,.51f,.69f,.40f,.31f,.52f,.82f,.96f,.60f,.39f,.18f,.30f,.54f,.33f,.64f,.72f,.42f,.34f,.16f,.24f,.15f,.05f)
            val n=if(size.width<90.dp.toPx()) 11 else samples.size
            val dx=size.width/n
            repeat(n) { i ->
                val x=dx*(i+.5f)
                val a=(if(n==11) samples[i*2] else samples[(i+index*4)%samples.size])*size.height*.40f
                drawLine(Color.White.copy(if(i<n*.59f) .99f else .65f),Offset(x,center.y-a),Offset(x,center.y+a),dx*.54f,StrokeCap.Round)
            }
            if(index==0 && n>11) {
                val x=dx*15
                drawLine(Color.White,Offset(x,0f),Offset(x,size.height),1.4.dp.toPx())
                drawCircle(Color.White,3.dp.toPx(),Offset(x,0f))
                drawCircle(Color.White,3.dp.toPx(),Offset(x,size.height))
            }
        }
    }
}

@Composable private fun FirstProject() {
    BoxWithConstraints(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
        val short=maxHeight<310.dp
        val spread=remember { Animatable(0f) }
        LaunchedEffect(Unit) { spread.animateTo(1f,spring(.83f,235f)) }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            if(!short) Box(Modifier.size(244.dp,184.dp),contentAlignment=Alignment.Center) {
                for(i in listOf(2,1,0)) {
                    val side=if(i==2) -1 else if(i==1) 1 else 0
                    Sleeve(i,Modifier.size(148.dp,109.dp).graphicsLayer {
                        val t=spread.value
                        scaleX=.87f+.13f*t
                        scaleY=scaleX
                        rotationZ=side*15f*t
                        translationX=side*36.dp.toPx()*t
                        translationY=(if(i==0) 12f else -9f)*density*t
                    })
                }
            }
            Text("开始第一段剪辑",fontSize=24.sp,fontWeight=FontWeight.Bold,color=Ink,letterSpacing=(-.45).sp)
            Text("选好音频，工程就会保存在这里。",Modifier.padding(top=8.dp),
                fontSize=15.sp,lineHeight=22.sp,color=Muted,textAlign=TextAlign.Center)
        }
    }
}

internal fun Project.durationLabel():String = when {
    end in 1 until hz.toLong() -> if(end*1000<hz) "不足 1 毫秒" else stamp(end)
    else -> stamp(end,false)
}

@Composable fun Home(vm:Studio,add:()->Unit,state:LazyListState) {
    var dialog by rememberSaveable { mutableStateOf("") }
    var targetKey by rememberSaveable { mutableStateOf<String?>(null) }
    val close:()->Unit={dialog=""}
    var query by rememberSaveable { mutableStateOf("") }
    val date=remember { SimpleDateFormat("M月d日 HH:mm",Locale.CHINA) }
    val list=vm.library
    val filtered=remember(list,query) { list.filter { it.name.contains(query.trim(),ignoreCase=true) } }
    val rule=Rule
    var settings by rememberSaveable { mutableStateOf(false) }
    val scene=rememberScene()
    val scrollable by remember(state) { derivedStateOf { state.canScrollForward || state.canScrollBackward } }
    Box(Modifier.fillMaxSize().sheetDepth(dialog!="" || settings)) {
    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal=20.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(top=14.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("声剪",fontWeight=FontWeight.Bold,fontSize=35.sp,lineHeight=44.sp,color=Ink,letterSpacing=(-1).sp)
            StatusLine(vm,"",Modifier.weight(1f).padding(horizontal=12.dp))
            Row(Modifier.glass(),verticalAlignment=Alignment.CenterVertically) {
                Btn(CutTools.help,"剪辑指南"){dialog="guide"}
                VerticalDivider(Modifier.height(17.dp),color=Rule,thickness=Dp.Hairline)
                Btn(I.Settings,"设置"){settings=true}
            }
        }
        if(list.isEmpty()) Box(Modifier.weight(1f)) { FirstProject() }
        else Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize().then(if(scrollable) Modifier.recordScene(scene) else Modifier).background(Bg),state=state,
                contentPadding=PaddingValues(bottom=100.dp)) {
            if(list.size>4 || query.isNotEmpty()) item {
                PlainField(query,{query=it},"搜索工程",leading={Icon(I.Search,null,tint=Muted)})
                Spacer(Modifier.height(14.dp))
            }
            item {
                Row(Modifier.padding(horizontal=3.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(if(query.isBlank()) "最近工程" else "搜索结果",fontSize=19.sp,fontWeight=FontWeight.Bold,
                        color=Ink,modifier=Modifier.weight(1f))
                    Icon(I.Lock,null,tint=Muted,modifier=Modifier.size(13.dp))
                    Text(" 仅本机",color=Muted,fontSize=13.sp)
                }
            }
            if(filtered.isEmpty()) item { Text("没有找到匹配的工程",color=Muted,modifier=Modifier.padding(18.dp)) }
            itemsIndexed(filtered,key={_,p->p.key}) { index,p ->
                val a=if(index==0) 20.dp else 0.dp
                val b=if(index==filtered.lastIndex) 20.dp else 0.dp
                val card=RoundedCornerShape(a,a,b,b)
                Row(Modifier.fillMaxWidth().background(Panel,card)
                    .drawBehind { if(index!=filtered.lastIndex) drawLine(rule,Offset(80.dp.toPx(),size.height),Offset(size.width,size.height),1f) }
                    .respond(row=true,shape=card) { vm.open(p) }.padding(start=13.dp,top=13.dp,bottom=13.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) {
                    Sleeve((p.key.hashCode() ushr 1)%4,Modifier.size(54.dp))
                    Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                        Text(p.name,maxLines=1,overflow=TextOverflow.Ellipsis,color=Ink,fontSize=17.sp,fontWeight=FontWeight.SemiBold)
                        FlowRow(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            Text("${p.durationLabel()}  ·  ${p.lanes.size} 轨",
                                fontSize=12.sp,lineHeight=17.sp,color=Muted)
                            Text(date.format(Date(p.modified)),fontSize=12.sp,lineHeight=17.sp,color=Muted)
                        }
                    }
                    Box(Modifier.rotate(90f).padding(4.dp).glass(embedded=true)) {
                        Btn(I.MoreVert,"工程选项",Ink,size=36){targetKey=p.key;dialog="选项"}
                    }
                }
            }
        }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(104.dp)
                .background(Brush.verticalGradient(listOf(Bg.copy(0f),Bg.copy(.55f),Bg))))
            ImportControl(Modifier.align(Alignment.BottomCenter).padding(bottom=19.dp),add,if(scrollable) scene else null)
        }
        if(list.isEmpty()) {
            ImportControl(Modifier,add,null)
            Text("可多选，按顺序自动拼接",fontSize=13.sp,color=Muted,modifier=Modifier.padding(top=10.dp,bottom=15.dp))
        }
    }
    }
    if(settings) Settings { settings=false }
    if(dialog=="guide") Guide(close)
    if(dialog.isEmpty()) return
    val target=list.find { it.key==targetKey } ?: return
    when(dialog) {
        "选项" -> Prompt("工程选项","完成",dismiss=close,confirm=close,cancelLabel=null) {
            Text(target.name,color=Muted,maxLines=1,overflow=TextOverflow.Ellipsis)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel)) {
                listOf("重命名","复制工程","删除工程").forEachIndexed { i,label ->
                    if(i>0) HorizontalDivider(Modifier.padding(start=16.dp),color=Rule,thickness=Dp.Hairline)
                    val tint=if(i==2) Red else Ink
                    Row(Modifier.fillMaxWidth().respond(accent=if(i==2) Red else Blue,row=true,shape=RectangleShape) {
                        if(i==1) {vm.duplicate(target);close()} else dialog=label
                    }.padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(label,Modifier.weight(1f),color=tint,fontSize=16.sp)
                        Icon(when(i){0->I.Edit;1->CutTools.copy;else->CutTools.trash},null,Modifier.size(20.dp),tint=tint)
                    }
                }
            }
        }
        "重命名" -> NameBox(dialog,target.name,close){vm.rename(target,it)}
        "删除工程" -> Prompt("删除工程？","删除",dismiss=close,confirm={vm.delete(target);close()}) {
            Text("「${target.name}」的剪辑进度将被删除。原始文件和已导出的音频会保留。")
        }
    }
}

@Composable private fun ImportControl(mod:Modifier,add:()->Unit,scene:GlassScene?) {
    Row(mod.widthIn(min=184.dp).heightIn(min=56.dp).respond(tactile=true,action=add).glass(scene=scene)
        .padding(horizontal=26.dp),horizontalArrangement=Arrangement.Center,
        verticalAlignment=Alignment.CenterVertically) {
        Icon(CutTools.plus,null,tint=Blue,modifier=Modifier.size(24.dp))
        Text("  导入音频",fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=Ink)
    }
}
