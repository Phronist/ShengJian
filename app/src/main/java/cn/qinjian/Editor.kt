package cn.qinjian

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.unit.*
import kotlin.math.*

@Composable internal fun Editor(vm:Studio,add:()->Unit,edges:EditorInsets,viewport:EditorViewport,back:()->Unit) {
    val p=vm.project!!
    val clip=vm.clip
    var dialog by rememberSaveable { mutableStateOf("") }
    val close:()->Unit={dialog=""}
    fun show(s:String) { vm.stop();dialog=s }
    BackHandler { if(dialog!="") close() else back() }
    BoxWithConstraints(Modifier.fillMaxSize().sheetDepth(dialog!="").background(Panel)) {
        val wide=viewport.wide
        val tight=maxHeight<690.dp
        val single=viewport.gutter(p.lanes.size)==0f
        val viewWidth=(maxWidth-edges.header.total).value
        val splitHeader=wide && splitCommands(viewWidth,LocalDensity.current.fontScale)
        val headerSpace=Modifier.absolutePadding(left=edges.header.left,right=edges.header.right)
        val has=p.end>0
        val dragPreview=remember(p.key) { mutableStateOf<DragPreview?>(null) }
        val room=viewport.room(p.lanes.size)
        @Composable fun Counter() {
            val d=dragPreview.value
            val stamp=when(d?.action) {
                DragAction.TrimEnd -> p.stamp(d.clip.end)
                null -> p.stamp(p.cursor)
                else -> p.stamp(d.clip.start)
            }
            val detail=when(d?.action) {
                DragAction.TrimStart -> "起点  ·  保留 ${p.stamp(d.clip.size)}"
                DragAction.TrimEnd -> "终点  ·  保留 ${p.stamp(d.clip.size)}"
                DragAction.Move -> (if(d.aligned) "已吸附 · " else "")+"移至音轨 ${d.clip.track+1}"
                null -> (if(wide) vm.notice?.text else null) ?: "总时长  ${p.stamp(p.end)}"
            }
            val color by androidx.compose.animation.animateColorAsState(if(d==null) Ink else Blue,
                animationSpec=androidx.compose.animation.core.tween(110),label="时间")
            // During a gesture the counter is a live readout. Keep it at full contrast.
            val modifier=if(has && d==null) Modifier.respond(shape=RoundedCornerShape(if(wide) 10.dp else 14.dp)) {
                show("定位")
            } else Modifier
            val lift=androidx.compose.animation.core.animateFloatAsState(if(d!=null && !wide) 1f else 0f,
                androidx.compose.animation.core.spring(.68f,440f),label="修剪计时")
            // Both lines share one padded, softly rounded face. Keep the
            // corners outside the numerals, even at the first and last glyph.
            Column(Modifier.fillMaxWidth().padding(horizontal=if(wide) 3.dp else 2.dp)
                .then(modifier).padding(horizontal=if(wide) 5.dp else 8.dp,vertical=if(wide) 3.dp else 5.dp)
                .graphicsLayer {
                scaleX=1f+.035f*lift.value;scaleY=scaleX;translationY=-2.dp.toPx()*lift.value
            },horizontalAlignment=Alignment.CenterHorizontally) {
                val stampSize=if(wide) 17.sp else if(tight || viewWidth<360) 30.sp else 39.sp
                androidx.compose.foundation.text.BasicText(stamp,maxLines=1,softWrap=false,
                    style=androidx.compose.ui.text.TextStyle(fontFeatureSettings="tnum",color=color,
                        fontWeight=FontWeight.SemiBold,letterSpacing=if(wide) 0.sp else (-1).sp),
                    autoSize=androidx.compose.foundation.text.TextAutoSize.StepBased(12.sp,stampSize,.5.sp))
                ControlLabel(detail,if(d!=null || (wide && vm.notice!=null)) Blue else Muted,
                    if(wide) 10.sp else 12.sp,FontWeight.Normal)
            }
        }
        @Composable fun Step(delta:Int) {
            val sign=if(delta>0) "+" else "−"
            val possible=has && (if(delta>0) p.cursor<p.end else p.cursor>0L)
            Box(Modifier.size(64.dp,48.dp).respond(enabled=possible,tactile=true,facePadding=6.dp) {
                vm.stop();vm.position(p.cursor+p.ms(delta))
            }.glass(embedded=true),
                contentAlignment=Alignment.Center) {
                ControlLabel("${sign}10 ms",Ink,13.sp,FontWeight.Medium,Modifier.padding(horizontal=5.dp))
            }
        }
        @Composable fun RowScope.Commands() {
            val slim=wide || viewWidth<355f
            Row(Modifier.testTag("audioGroup").glass(embedded=true),verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.respond(highlightInset=GroupGap,action=add).height(40.dp).padding(horizontal=if(slim) 8.dp else 12.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Icon(CutTools.plus,null,Modifier.size(18.dp),tint=Ink)
                    ControlLabel("音频",Ink,14.sp,FontWeight.Medium,Modifier.padding(start=4.dp))
                }
                VerticalDivider(Modifier.height(17.dp),color=Rule,thickness=Dp.Hairline)
                TogglePill("吸附",p.snap,Modifier.size(if(slim) 68.dp else 76.dp,40.dp),icon=true) {
                    vm.change(p.copy(snap=it),action=if(it) "开启吸附" else "关闭吸附",showCheck=false)
                }
            }
            if(wide && !splitHeader) Spacer(Modifier.width(7.dp)) else Spacer(Modifier.weight(1f))
            Row(Modifier.testTag("historyGroup").glass(embedded=true),verticalAlignment=Alignment.CenterVertically) {
                Btn(CutTools.undo,"撤销",Ink,vm.canUndo,40,tactile=true){vm.undo(true)}
                Btn(CutTools.redo,"重做",Ink,vm.canRedo,40,tactile=true){vm.undo(false)}
                VerticalDivider(Modifier.height(17.dp),color=Rule,thickness=Dp.Hairline)
                Btn(CutTools.help,"剪辑指南",Ink,size=40){show("帮助")}
            }
        }
        @Composable fun RowScope.Tool(icon:ImageVector,title:String,danger:Boolean=false,action:()->Unit) {
            val color=if(danger) Red else Ink
            Column(Modifier.weight(1f).then(if(wide) Modifier.height(49.dp) else Modifier).respond(enabled=clip!=null,accent=if(danger) Red else Blue,tactile=true,
                shape=RoundedCornerShape(DockCorner-ToolGap),highlightInset=2.dp) {
                vm.stop()
                action()
            }.padding(vertical=if(wide) 0.dp else if(tight) 5.dp else 6.dp),
                verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
                Icon(icon,null,Modifier.size(if(tight) 21.dp else 23.dp),tint=color)
                Text(title,fontSize=11.sp,color=color,modifier=Modifier.padding(top=4.dp),lineHeight=14.sp,maxLines=1)
            }
        }
        @Composable fun Zoom() {
            Btn(CutTools.smaller,"缩小",Ink,has && p.scale()>.05f,38){vm.stop();vm.position(p.cursor,max(.05f,p.scale()/2))}
            Btn(CutTools.fit,"查看全部",Ink,has,38){vm.stop();vm.position(p.cursor,p.fit(room))}
            Btn(CutTools.bigger,"放大",Ink,has && p.scale()<3000f,38){vm.stop();vm.position(p.cursor,min(3000f,p.scale()*2))}
        }
        @Composable fun Transport() {
            val dock=if(wide) Modifier.height(57.dp) else Modifier
                .padding(vertical=if(tight) 4.dp else 9.dp)
                .height(if(tight) 60.dp else 66.dp).glass().padding(horizontal=if(tight) 8.5.dp else 11.5.dp)
            Row(dock,
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(if(wide) 1.dp else if(viewWidth<355) 6.dp else 17.dp)) {
                Btn(I.SkipPrevious,"上一剪辑点",enabled=has && p.cursor>0L,size=43){
                    vm.stop()
                    vm.position(p.clips.flatMap {listOf(it.start,it.end)}.filter {it<p.cursor}.maxOrNull() ?: 0L)
                }
                Btn(I.FastRewind,"后退 1 秒",enabled=has && p.cursor>0L,size=43){vm.stop();vm.position(p.cursor-p.hz)}
                Box(Modifier.size(if(wide) 44.dp else if(tight) 50.dp else 54.dp).respond(enabled=has,tactile=true,inverted=true) {
                    if(vm.playing) vm.stop() else vm.play()
                }.background(Ink,CircleShape),contentAlignment=Alignment.Center) { PlaySymbol(vm.playing,wide || tight) }
                Btn(I.SkipNext,"下一剪辑点",enabled=has && p.cursor<p.end,size=43){
                    vm.stop()
                    vm.position(p.clips.flatMap {listOf(it.start,it.end)}.filter {it>p.cursor}.minOrNull() ?: p.end)
                }
                Box(Modifier.size(43.dp).respond(enabled=has,checked=vm.loop!=null,tactile=true,highlightInset=GroupGap) {
                    if(vm.loop!=null) vm.stop() else show("接缝")
                }.selectionLens(vm.loop!=null),contentAlignment=Alignment.Center) {
                    Icon(I.Repeat,"接缝循环",Modifier.size(22.dp),tint=if(vm.loop!=null) Blue else Ink)
                }
            }
        }
        @Composable fun Tools(mod:Modifier) {
            // Keep the glass and its outer margins fixed. Only the commands scroll
            // when a narrow window or large text requires more than the viewport.
            val dock=if(wide) mod else mod.padding(horizontal=12.dp,vertical=8.dp).testTag("clipDock").glass(corner=CornerSize(DockCorner))
            BoxWithConstraints(dock) {
                val compact=maxWidth<330.dp
                val inset=ToolGap-2.dp
                val divider=if(compact) 3.dp else 7.dp
                val minButton=maxOf(40.dp,with(LocalDensity.current) { 26.sp.toDp()+6.dp })
                val rowWidth=maxOf(maxWidth,minButton*7+inset*2+divider*2)
                @Composable fun Separator() {
                    Box(Modifier.width(divider),contentAlignment=Alignment.Center) {
                        VerticalDivider(Modifier.height(26.dp),color=Rule,thickness=1.dp)
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).width(rowWidth)
                    .padding(horizontal=inset,vertical=if(wide) 0.dp else inset),
                    verticalAlignment=Alignment.CenterVertically) {
                    Tool(CutTools.split,"分割"){
                        val c=clip!!
                        if(p.cursor<=c.start || p.cursor>=c.end) vm.report("请先把指针移到片段内",true)
                        else {
                            val updated=p.split(c,p.cursor)
                            vm.change(updated,updated.clips.last().key,"分割片段")
                            vm.report("已在 ${p.stamp(p.cursor)} 分割")
                        }
                    }
                    Tool(CutTools.trim,"裁剪"){show("裁剪")}
                    Separator()
                    Tool(CutTools.level,"音量"){show("音量")}
                    Tool(CutTools.fade,"淡化"){show("淡化")}
                    Separator()
                    Tool(CutTools.copy,"复制"){
                        val c=clip!!.copy(start=p.end,key=id(),track=clip.track)
                        vm.change(p.replace(c).copy(cursor=c.start),c.key,"复制片段")
                        vm.report("已复制到工程末尾")
                    }
                    Tool(CutTools.move,"移动"){show("移动")}
                    Tool(CutTools.trash,"删除",true){show("删除")}
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            if(vm.saveFailed) {
                Row(Modifier.fillMaxWidth().then(headerSpace).padding(horizontal=12.dp).heightIn(min=44.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("工程未保存，请检查剩余空间",Modifier.weight(1f),color=Red,fontSize=14.sp)
                    TextAction(onClick={vm.save()}) { Text("重试保存") }
                }
            }
            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Bg,Panel))).then(headerSpace).height(if(wide) 52.dp else 54.dp).padding(horizontal=if(wide) 7.dp else 12.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Row(Modifier.width(if(wide) 44.dp else 78.dp).height(44.dp).tappable {back()}.glass(),
                    horizontalArrangement=Arrangement.Center,
                    verticalAlignment=Alignment.CenterVertically) {
                    Icon(CutTools.back,"返回工程列表",Modifier.size(21.dp),tint=Ink)
                    if(!wide) ControlLabel("工程",Ink,15.sp,FontWeight.Medium,Modifier.padding(end=3.dp))
                }
                Text(p.name,Modifier.weight(1f).padding(horizontal=if(wide) 5.dp else 3.dp)
                    .respond(shape=RoundedCornerShape(12.dp)) {show("重命名")}.padding(horizontal=5.dp,vertical=9.dp),color=Ink,
                    maxLines=1,textAlign=if(wide) TextAlign.Start else TextAlign.Center,overflow=TextOverflow.Ellipsis,
                    fontWeight=FontWeight.SemiBold,fontSize=17.sp)
                if(wide) {
                    if(!splitHeader) Commands()
                    Box(Modifier.width(132.dp),contentAlignment=Alignment.Center) {Counter()}
                }
                Row(Modifier.width(if(wide) 72.dp else 78.dp).height(44.dp).tappable(has){show("导出")}.glass(),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
                    Icon(CutTools.export,null,Modifier.size(21.dp),tint=Blue)
                    ControlLabel("导出",Blue,15.sp,FontWeight.SemiBold,Modifier.padding(start=4.dp,end=3.dp))
                }
            }
            if(!wide || splitHeader) {
                Row(Modifier.fillMaxWidth().then(headerSpace).padding(horizontal=if(wide) 8.dp else 12.dp).height(if(wide) 46.dp else 50.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Commands()
                }
            }
            if(!wide) {
                Row(Modifier.fillMaxWidth().heightIn(min=if(tight) 58.dp else 96.dp).padding(horizontal=12.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Step(-10)
                    Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Counter()}
                    Step(10)
                }
            }
            if(single && has) SingleStrip(vm,p)
            Box(Modifier.weight(1f)) {
                Timeline(vm,p,Modifier.fillMaxSize(),viewport,dragPreview)
                if(!has) Column(Modifier.align(Alignment.Center).tappable(action=add).glass().padding(horizontal=30.dp,vertical=14.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Icon(I.AddCircleOutline,null,Modifier.size(32.dp),tint=Blue)
                    Text("添加第一段音频",fontSize=15.sp,color=Ink,modifier=Modifier.padding(top=6.dp))
                }
            }
            if(!wide) {
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    StatusLine(vm,when {
                        vm.loop!=null -> "正在循环试听"
                        vm.playing -> "正在播放"
                        clip!=null -> "长按移动 · 拖边修剪"
                        else -> "点选片段 · 双指缩放"
                    },Modifier.weight(1f),dragPreview.value!=null || vm.playing || dialog!="")
                    Row(Modifier.testTag("zoomGroup").glass(embedded=true)) { Zoom() }
                }
                if(!tight && has) Box(Modifier.padding(top=6.dp)) { Navigator(vm,p,room) }
                Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center){Transport()}
                Tools(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Panel,Bg))))
            } else {
                Row(Modifier.fillMaxWidth().absolutePadding(left=edges.dock.left,right=edges.dock.right).padding(horizontal=8.dp,vertical=3.dp).testTag("clipDock").glass(corner=CornerSize(DockCorner)).padding(start=7.dp),verticalAlignment=Alignment.CenterVertically) {
                    Transport()
                    VerticalDivider(Modifier.padding(horizontal=4.dp).height(28.dp),color=Rule)
                    Tools(Modifier.weight(1f))
                }
            }
        }
    }
    when(dialog) {
        "帮助" -> Guide(close)
        "重命名" -> NameBox(dialog,p.name,close){vm.rename(p,it)}
        "导出" -> ExportBox(p,close){ vm.inspect(it) }
        "定位" -> {
            var at by rememberSaveable { mutableStateOf(p.cursor) }
            Prompt("定位播放指针",dismiss=close,confirm={vm.position(at);close()}) {
                TimeField(p,"工程时间",at,p.end){at=it}
            }
        }
        "接缝" -> {
            val boundaries=p.clips.flatMap {listOf(it.start,it.end)}.filter {it>0 && it<p.end}
            val nearest=boundaries.minByOrNull {abs(it-p.cursor)} ?: p.cursor
            var near by rememberSaveable { mutableStateOf(true) }
            var ms by rememberSaveable { mutableIntStateOf(vm.loopMs) }
            val center=if(near) nearest else p.cursor
            val a=max(0L,center-p.ms(ms))
            val b=min(p.end,center+p.ms(ms))
            Prompt("接缝循环试听","开始试听",dismiss=close,confirm={vm.loopMs=ms;vm.play(a..b);close()}) {
                if(nearest!=p.cursor) Choices(listOf("最近接缝","当前指针"),if(near) 0 else 1){near=it==0}
                Text("中心  ${p.stamp(center)}  ·  前后各 ${ms/1000f} 秒")
                AudioSlider(ms.toFloat(),{ms=(it/100).roundToInt()*100},valueRange=200f..10000f)
                Text("${p.stamp(a)}  —  ${p.stamp(b)}")
            }
        }
        else -> if(clip!=null && dialog!="") ClipBox(vm,p,clip,dialog,close)
    }
}

@Composable fun TimeField(p:Project,label:String,value:Long,limit:Long,set:(Long)->Unit) {
    var text by rememberSaveable { mutableStateOf((value*1000.0/p.hz).roundToLong().toString()) }
    fun update(frame:Long) {
        val time=frame.coerceIn(0,limit)
        text=(time*1000.0/p.hz).roundToLong().toString()
        set(time)
    }
    PlainField(text,{ n->
        if(n.length<10 && n.all {it.isDigit()}) {
            val frame=p.ms(n.toLongOrNull() ?: 0L)
            if(frame>limit) update(limit) else {
                text=n
                set(frame)
            }
        }
    },"$label · 毫秒",KeyboardOptions(keyboardType=KeyboardType.Number))
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
        TextAction(onClick={update(value-p.ms(1))}){Text("−1 ms")}
        Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
            ControlLabel(p.stamp(value),Ink,13.sp,FontWeight.Medium)
        }
        TextAction(onClick={update(value+p.ms(1))}){Text("+1 ms")}
    }
}

@Composable private fun ClipBox(vm:Studio,p:Project,c:Clip,dialog:String,close:()->Unit) {
    var ripple by rememberSaveable { mutableStateOf(true) }
    @Composable fun Ripple() {
        Setting("所有音轨的后续片段前移",ripple){ripple=it}
    }
    fun finish(next:Project) {
        val name=when(dialog) {
            "音量" -> "调整音量"
            "淡化" -> "调整淡化"
            else -> "${dialog}片段"
        }
        vm.change(next,action=name)
        if(next!=p) vm.report(if(dialog=="音量") "片段音量 %+.1f dB".format(next.clips.first{it.key==c.key}.db)
            else "已$name")
        close()
    }
    when(dialog) {
        "删除" -> Prompt("删除选中片段？","删除",dismiss=close,
            confirm={finish(p.remove(c,c.start,c.end,ripple))}) {
            Text(c.src.name);Ripple()
        }
        "移动" -> {
            var lane by rememberSaveable { mutableIntStateOf(c.track) }
            var at by rememberSaveable { mutableLongStateOf(c.start) }
            Prompt("精确移动",dismiss=close,confirm={finish(p.relocate(c,lane,at).copy(cursor=at))}) {
                Text("目标音轨")
                val rows=androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex=max(0,c.track-1))
                androidx.compose.foundation.lazy.LazyRow(state=rows,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    items(p.lanes.size+1) { i ->
                        val create=i==p.lanes.size
                        val label=if(create) "＋ 新建" else (i+1).toString().padStart(2,'0')
                        val tint=LocalPalette.current.track(i)
                        Box(Modifier.respond(selected=lane==i,tactile=true,highlightInset=GroupGap){lane=i}.glass(embedded=true).selectionLens(lane==i,tint)
                            .padding(horizontal=15.dp,vertical=12.dp)) {
                            Text(label,color=if(lane==i) tint else Ink,fontWeight=if(lane==i) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                TimeField(p,"起始位置",at,max(p.end,p.hz*3600L)){at=it}
                Text("精确移动不受自动吸附影响。")
            }
        }
        "音量" -> {
            var db by rememberSaveable {mutableFloatStateOf(c.db)}
            Prompt("片段音量",dismiss=close,confirm={finish(p.replace(c.copy(db=db)))}) {
                Text("%+.1f dB".format(db),color=Blue,fontSize=24.sp)
                AudioSlider(db,{db=(it*10).roundToInt()/10f},valueRange=-48f..12f)
                TextAction(onClick={db=0f}){Text("恢复原始音量")}
            }
        }
        "淡化" -> {
            val prev=p.previous(c)
            val maxCross=if(prev!=null) min(prev.size,c.size) else 0L
            var cross by rememberSaveable { mutableStateOf(false) }
            var rise by rememberSaveable { mutableLongStateOf(c.rise.coerceAtMost(c.size)) }
            var fall by rememberSaveable { mutableLongStateOf(c.fall.coerceAtMost(c.size)) }
            var span by rememberSaveable { mutableLongStateOf(min(maxCross,p.ms(500))) }
            Prompt("淡入淡出",enabled=!cross || span>0,dismiss=close,confirm={
                val result=if(cross) p.cross(c,span) else p.replace(c.withFades(rise,fall))
                finish(if(cross) result.copy(cursor=prev!!.end-span) else result)
            }) {
                if(prev!=null) Choices(listOf("当前片段","交叉淡化"),if(cross) 1 else 0) {cross=it==1}
                if(cross) {
                    Text("与「${prev!!.src.name}」的末尾重叠。前段淡出，同时本段淡入。")
                    TimeField(p,"重叠时长",span,maxCross){span=it}
                } else {
                    TimeField(p,"淡入",rise,c.size){rise=it}
                    TimeField(p,"淡出",fall,c.size){fall=it}
                    if(prev==null) Text("选中后一个片段可设置交叉淡化。")
                }
            }
        }
        "裁剪" -> {
            DisposableEffect(c.key) { onDispose { vm.stop() } }
            var start by rememberSaveable { mutableLongStateOf(0L) }
            var end by rememberSaveable { mutableLongStateOf(c.size) }
            var keep by rememberSaveable { mutableStateOf(true) }
            Prompt("裁剪片段","应用",end>start,close,confirm={
                val a=c.start+start
                val b=c.start+end
                if(!keep) finish(p.remove(c,a,b,ripple))
                else {
                    val part=c.slice(a,b)
                    val rest=p.clips.filterNot {it.key==c.key}.map {
                        if(ripple && it.start>=c.end) it.copy(start=it.start-(c.size-part.size)) else it
                    }
                    val at=if(ripple) c.start else a
                    finish(p.copy(clips=rest+part.copy(start=at),cursor=at))
                }
            }) {
                Choices(listOf("保留选区","删除选区"),if(keep) 0 else 1){keep=it==0}
                Text("相对片段起点 · 选中 ${p.stamp(end-start)}")
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("起点 ${p.stamp(start)}",color=Blue,fontSize=13.sp)
                    Text("终点 ${p.stamp(end)}",color=Blue,fontSize=13.sp)
                }
                TrimSlider(value=start.toFloat()..end.toFloat(),onValueChange={
                    vm.stop()
                    start=it.start.toLong().coerceIn(0,c.size)
                    end=it.endInclusive.toLong().coerceIn(start,c.size)
                },valueRange=0f..c.size.toFloat())
                @Composable fun Adjust(label:String,value:Long,set:(Long)->Unit) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                        Text(label)
                        TextAction(onClick={vm.stop();set(value-p.ms(1))}){Text("−1 ms")}
                        TextAction(onClick={vm.stop();set(value+p.ms(1))}){Text("+1 ms")}
                        TextAction(onClick={vm.stop();set(p.cursor-c.start)}){Text("指针")}
                    }
                }
                Adjust("起点",start){start=it.coerceIn(0,end)}
                Adjust("终点",end){end=it.coerceIn(start,c.size)}
                Ripple()
                TextAction(enabled=end>start,onClick={
                    if(vm.playing) vm.stop() else vm.play((c.start+start)..(c.start+end))
                }){Text(if(vm.playing) "停止试听" else "循环试听选区")}
            }
        }
    }
}
@Composable private fun ExportBox(p:Project,close:()->Unit,done:(Output)->Unit) {
    var kind by rememberSaveable { mutableStateOf(Kind.WAV) }
    var rate by rememberSaveable { mutableIntStateOf(p.hz) }
    var text by rememberSaveable { mutableStateOf(p.name.replace('/','_').replace('\\','_')) }
    Prompt("导出混音","下一步",text.isNotBlank(),close,confirm={done(Output(text,rate,kind));close()}) {
        PlainField(text,{text=it.replace("/","").take(100)},"文件名",suffix="."+kind.name.lowercase())
        Text("文件格式")
        Choices(Kind.entries.map {it.name},kind.ordinal){kind=Kind.entries[it]}
        Text(kind.quality+"  ·  立体声",color=Blue)
        Text("采样率")
        Choices(listOf("44.1 kHz","48 kHz"),if(rate==44100) 0 else 1){rate=if(it==0) 44100 else 48000}
        val bytes=when(kind){Kind.WAV->rate*6; Kind.MP3->40000;Kind.M4A->32000}
        val estimate=p.end.toDouble()/p.hz*bytes
        val size=if(estimate<100000) "${ceil(estimate/1000).toLong().coerceAtLeast(1)} KB"
            else "%.1f MB".format(estimate/1000000)
        Text("时长 ${p.stamp(p.end)}  ·  约\u00a0${size.replace(' ','\u00a0')}")
        Text("将先检测混音峰值，再选择保存位置。静音与独奏设置会影响成品。")
    }
}
