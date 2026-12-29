package cn.qinjian

import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import kotlin.math.*

enum class DragAction { Move, TrimStart, TrimEnd }
data class DragPreview(val clip:Clip, val action:DragAction,val aligned:Boolean=false)

private enum class Mode { Pending, Zoom, Pan, Scroll, Trim, Move }
private fun LazyListState.offsetPx(height:Float)=firstVisibleItemIndex*height+firstVisibleItemScrollOffset

@Composable private fun LaneHeader(vm:Studio,p:Project,index:Int,compact:Boolean,stack:Boolean,target:Boolean,mod:Modifier) {
    val color=LocalPalette.current.track(index)
    Box(mod.padding(bottom=1.dp).background(if(target) color.copy(.22f) else Panel),contentAlignment=Alignment.Center) {
        @Composable fun number() {
            Text((index+1).toString().padStart(2,'0'),color=color,fontFamily=FontFamily.Monospace,
                fontSize=if(compact) 12.sp else 16.sp,fontWeight=FontWeight.Bold)
        }
        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)) {
            number()
            TrackSwitches(vm,p,index,compact=compact,vertical=!compact || stack)
        }
    }
}

@Composable internal fun Timeline(vm:Studio,p:Project,modifier:Modifier,viewport:EditorViewport,dragPreview:MutableState<DragPreview?>) {
    val compact=viewport.wide
    val edges=Sides(viewport.trackLeft.dp,viewport.trackRight.dp)
    var draft by remember(p.key) { mutableStateOf<Project?>(null) }
    var moving by remember(p.key) { mutableStateOf<Clip?>(null) }
    var fingerShift by remember { mutableFloatStateOf(0f) }
    val lift by animateFloatAsState(if(moving!=null) 1f else 0f,androidx.compose.animation.core.spring(.69f,530f),label="片段浮起")
    val model=draft ?: p
    val ruler=if(compact) 24.dp else 32.dp
    val side=viewport.gutter(p.lanes.size).dp
    val single=side==0.dp
    val palette=LocalPalette.current
    val prefs=LocalPreferences.current
    val paint=remember { android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface=android.graphics.Typeface.DEFAULT_BOLD } }
    val rows=rememberLazyListState()
    val view=androidx.compose.ui.platform.LocalView.current
    val haptic=LocalHapticFeedback.current
    val timer=remember { Handler(Looper.getMainLooper()) }
    val focus=vm.clip?.track
    val destination=if(moving==null) null else model.clips.find { it.key==moving?.key }?.track
    val soloed=p.lanes.any { it.solo }
    // Editor already paints the panel. Repainting here would cut the header
    // shadows off at the top of the ruler, most visibly in landscape.
    BoxWithConstraints(modifier) {
        val rowHeight=maxOf(if(viewport.stackSwitches) 96.dp else if(compact) 68.dp else 114.dp,(maxHeight-ruler)/p.lanes.size)
        val rowPx=with(androidx.compose.ui.platform.LocalDensity.current) { rowHeight.roundToPx().toFloat() }
        // A single visible lane belongs to the actual remaining height. A
        // recycled list cell can retain its old height when the header wraps.
        val fixedLane=compact && p.lanes.size==1 && maxHeight-ruler>=rowHeight
        val scrollable=!single && !fixedLane
        LaunchedEffect(p.key,focus,p.lanes.size,rowPx,scrollable) {
            if(scrollable && focus!=null && moving==null) {
                val info=rows.layoutInfo
                val item=info.visibleItemsInfo.find { it.index==focus }
                if(item==null || item.offset<0 || item.offset+item.size>info.viewportEndOffset) rows.scrollToItem(focus)
            }
        }
        if(!single) Column(Modifier.absolutePadding(left=edges.left).width(side).fillMaxHeight()) {
            Box(Modifier.fillMaxWidth().height(ruler),contentAlignment=Alignment.Center){
                Text("音轨",fontSize=11.sp,color=Muted)
            }
            if(fixedLane) {
                LaneHeader(vm,p,0,true,viewport.stackSwitches,destination==0,Modifier.fillMaxSize())
            } else key(rowPx,viewport.stackSwitches) {
                LazyColumn(Modifier.fillMaxSize(),state=rows,userScrollEnabled=moving==null) {
                    items(p.lanes.size) { index->
                        LaneHeader(vm,p,index,compact,viewport.stackSwitches,index==destination,
                            Modifier.fillMaxWidth().height(rowHeight))
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxSize().absolutePadding(left=side+edges.left).pointerInput(p.key,compact,rowPx,p.lanes.size,edges,scrollable) {
            awaitEachGesture {
                val down=awaitFirstDown()
                vm.stop()
                val base=vm.project ?: return@awaitEachGesture
                val top=ruler.roundToPx().toFloat()
                val center=base.head(size.width/density-edges.right.value)*density
                val scale=base.scale().toDouble()*density/base.hz
                val hitAt=base.cursor+((down.position.x-center)/scale).roundToLong()
                val startScroll=if(!scrollable) 0f else rows.offsetPx(rowPx)
                val row=if(down.position.y<top) -1 else floor((down.position.y-top+startScroll)/rowPx).toInt()
                val active=vm.clip?.takeIf { it.track==row }
                val handle=if(active!=null && active.size*scale>42.dp.toPx()) {
                    when {
                        abs(hitAt-active.start)*scale<12.dp.toPx() -> -1
                        abs(hitAt-active.end)*scale<12.dp.toPx() -> 1
                        else -> 0
                    }
                } else 0
                val clip=active?.takeIf { handle!=0 || hitAt in it.start..it.end }
                    ?: base.clips.lastOrNull { it.track==row && hitAt in it.start..it.end }
                var mode=Mode.Pending
                var pointer=down
                var edgeScroll=0f
                var snapped:Long?=null
                val anchors=if(base.snap && clip!=null) base.clips.filter {it.key!=clip.key}
                    .flatMap {listOf(it.end,it.start-clip.size)}.filter {it>=0}.toSet() else emptySet()
                val liftClip=Runnable {
                    if(mode==Mode.Pending && clip!=null && handle==0 && vm.project==base) {
                        mode=Mode.Move
                        vm.selected=clip.key
                        moving=clip
                        dragPreview.value=DragPreview(clip,DragAction.Move)
                        if(prefs.tactile) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
                // A resting finger may produce no further pointer events until release.
                if(clip!=null && handle==0) timer.postAtTime(liftClip,down.uptimeMillis+340L)
                try {
                    while(true) {
                        val event=when {
                            edgeScroll!=0f -> withTimeoutOrNull(22L) { awaitPointerEvent() }
                            else -> awaitPointerEvent()
                        }
                        val fingers=event?.changes?.filter { it.pressed }
                        if(fingers!=null && fingers.isEmpty()) break
                        if(fingers!=null && fingers.size>=2) {
                            if(mode!=Mode.Move && mode!=Mode.Trim) {
                                mode=Mode.Zoom
                                val now=vm.project!!
                                vm.position(now.cursor,(now.scale()*event.calculateZoom()).coerceIn(.05f,3000f))
                            }
                            fingers.forEach { it.consume() }
                            continue
                        }
                        if(mode==Mode.Zoom) { fingers?.forEach { it.consume() }; continue }
                        val oldY=pointer.position.y
                        if(fingers!=null) pointer=fingers.first()
                        val delta=pointer.position-down.position
                        if(mode==Mode.Pending && pointer.uptimeMillis-down.uptimeMillis>=340) liftClip.run()
                        if(mode==Mode.Pending && delta.getDistance()>viewConfiguration.touchSlop) {
                            mode=when {
                                abs(delta.y)>abs(delta.x) && row>=0 && p.lanes.size*rowPx>size.height-top+1 -> Mode.Scroll
                                handle!=0 -> Mode.Trim
                                else -> Mode.Pan
                            }
                        }
                        val frames=(delta.x/scale).roundToLong()
                        when(mode) {
                            Mode.Scroll -> rows.dispatchRawDelta(oldY-pointer.position.y)
                            Mode.Pan -> {
                                val fits=base.end*scale<=size.width-edges.right.toPx()-32.dp.toPx()+1
                                vm.position(if(fits) hitAt+frames else base.cursor-frames)
                            }
                            Mode.Move -> {
                                val c=clip!!
                                val y=pointer.position.y
                                edgeScroll=when {
                                    !scrollable || abs(delta.y)<viewConfiguration.touchSlop -> 0f
                                    y<top+18.dp.toPx() -> -5.dp.toPx()
                                    y>size.height-18.dp.toPx() -> 5.dp.toPx()
                                    else -> 0f
                                }
                                if(event==null && edgeScroll!=0f && rows.dispatchRawDelta(edgeScroll)==0f) edgeScroll=0f
                                val scroll=if(!scrollable) 0f else rows.offsetPx(rowPx)
                                val lane=floor((y-top+scroll)/rowPx).toInt().coerceIn(base.lanes.indices)
                                fingerShift=(delta.y+scroll-startScroll-(lane-c.track)*rowPx).coerceIn(-rowPx*.7f,rowPx*.7f)
                                val moved=base.move(c,c.start+frames,lane,min((8.dp.toPx()/scale).toLong(),base.hz/4L))
                                draft=moved
                                val part=if(moved===base) c else moved.clips.last()
                                val anchor=part.start.takeIf {it in anchors}
                                if(anchor!=null && snapped!=anchor) view.tick(prefs)
                                snapped=anchor
                                dragPreview.value=DragPreview(part,DragAction.Move,anchor!=null)
                            }
                            Mode.Trim -> {
                                val c=clip!!
                                val minSize=min(c.size,base.ms(5))
                                val maxSize=(c.src.frames.toDouble()*base.hz/c.src.hz).roundToLong()-c.offset
                                val part=if(handle<0) {
                                    val shift=frames.coerceIn(-min(c.offset,c.start),c.size-minSize)
                                    c.copy(start=c.start+shift,offset=c.offset+shift,size=c.size-shift)
                                } else c.copy(size=(c.size+frames).coerceIn(minSize,max(maxSize,c.size)))
                                draft=base.replace(part)
                                dragPreview.value=DragPreview(part,if(handle<0) DragAction.TrimStart else DragAction.TrimEnd)
                            }
                            else -> Unit
                        }
                        if(mode!=Mode.Pending) pointer.consume()
                    }
                    if(mode==Mode.Pending) {
                        if(row>=0) {
                            if(clip!=null && vm.selected!=clip.key) view.tick(prefs)
                            vm.selected=clip?.key
                        }
                        vm.position(hitAt)
                    }
                    draft?.let {
                        if(vm.project==base && it!=base) {
                            val moved=mode==Mode.Move
                            val part=dragPreview.value?.clip
                            val action=if(moved) "移动片段" else "修剪片段"
                            vm.change(it,action=action)
                            if(part!=null) vm.report(if(moved) "已移动至 ${base.stamp(part.start)}"
                                else "已修剪 · 保留 ${base.stamp(part.size)}")
                            if(snapped==null) view.tick(prefs)
                        }
                    }
                } finally {
                    timer.removeCallbacks(liftClip)
                    moving=null
                    dragPreview.value=null
                    draft=null
                    fingerShift=0f
                }
            }
        }) {
            val top=ruler.roundToPx().toFloat()
            val laneH=rowPx
            val scroll=if(!scrollable) 0f else rows.offsetPx(rowPx)
            val center=p.head(size.width/density-edges.right.value)*density
            // Keep the same frame-to-pixel transform for hit testing and drawing.
            val scale=p.scale().toDouble()*density/p.hz
            fun rowY(index:Int)=top+index*laneH-scroll
            fun x(t:Long)=center+((t-model.cursor)*scale).toFloat()
            val one=1.dp.toPx()
            val ticks=listOf(1,2,5,10,20,50,100,200,500,1000,2000,5000,10000,15000,30000,60000,120000,300000,600000,1200000,3600000)
            val every=ticks.firstOrNull { model.ms(it)*scale>=76*one } ?: ticks.last()
            val spacing=model.ms(every)
            val first=max(0L,(model.cursor-(center/scale).toLong())/spacing)
            val grid=palette.quiet
            clipRect {
                val firstRow=(scroll/laneH).toInt()
                val lastRow=min(p.lanes.lastIndex,firstRow+ceil(size.height/laneH).toInt())
                for(i in firstRow..lastRow) drawLine(grid,Offset(0f,rowY(i)),Offset(size.width,rowY(i)),one)
                var tick=first
                paint.textSize=10.sp.toPx()
                paint.color=palette.muted.toArgb()
                var nextLabel=0f
                while(x(tick*spacing)<=size.width) {
                    val t=tick*spacing
                    val at=x(t)
                    drawLine(grid,Offset(at,top-6*one),Offset(at,size.height),one)
                    for(k in 1..4) {
                        val minor=x(t+k*spacing/5)
                        drawLine(palette.rule,Offset(minor,top-4*one),Offset(minor,top),one)
                    }
                    val label=model.stamp(t,every<1000)
                    val textWidth=paint.measureText(label)
                    val origin=(at-textWidth/2).coerceIn(0f,max(0f,size.width-textWidth))
                    if(at>=0 && origin>=nextLabel && t<=max(model.end,p.end)) {
                        drawContext.canvas.nativeCanvas.drawText(label,origin,top-10*one,paint)
                        nextLabel=origin+textWidth+5*one
                    }
                    tick++
                }
                vm.loop?.let {
                    drawRect(palette.blue.copy(.13f),Offset(x(it.first),0f),Size(x(it.last)-x(it.first),size.height))
                }
                clipRect(0f,top,size.width,size.height) {
                    destination?.let { lane ->
                        drawRect(palette.track(lane).copy(.15f),Offset(0f,rowY(lane)),Size(size.width,laneH))
                    }
                    moving?.let { ghost ->
                        val origin=Offset(x(ghost.start),rowY(ghost.track)+4*one)
                        val bounds=Size((ghost.size*scale).toFloat(),laneH-8*one)
                        drawRoundRect(palette.muted.copy(.09f),origin,bounds,CornerRadius(7*one))
                        drawRoundRect(palette.muted.copy(.75f),origin,bounds,CornerRadius(7*one),
                            style=Stroke(1.2f*one,pathEffect=PathEffect.dashPathEffect(floatArrayOf(5*one,4*one))))
                    }
                    for(c in model.clips.sortedBy { it.key==vm.selected }) {
                        val left=x(c.start)
                        val right=x(c.end)
                        if(right<0 || left>=size.width) continue
                        val selected=vm.selected==c.key
                        val floating=selected && moving!=null
                        val raised=if(selected) max(0f,lift) else 0f
                        val color=palette.track(c.track)
                        val tint=if(model.audible(c,soloed)) color else palette.muted.copy(.45f)
                        val shift=if(floating) fingerShift else 0f
                        val pad=if (laneH>110*one) 12*one else 6*one
                        val dy=(rowY(c.track)+shift-9*one*raised)
                        val y=(if(floating) dy.coerceAtLeast(top-pad+2*one) else dy)+pad
                        val h=laneH-pad*2
                        if(y+h<top || y>size.height) continue
                        val origin=Offset(left,y)
                        val area=Size(max(one,right-left),h)
                        val corner=CornerRadius(8*one)
                        if(raised>0f) {
                            for(i in 1..7) {
                                val spread=i*one*raised
                                drawRoundRect(color.copy(.059f*raised),origin+Offset(-spread,spread),
                                    Size(area.width+spread*2,h+spread),corner)
                            }
                        }
                        drawRoundRect(palette.panel,origin,area,corner)
                        drawRoundRect(tint.copy(alpha=if(selected) .09f+raised*.12f else .045f),origin,area,corner)
                        val handles=selected && area.width>42*one
                        val inset=if(handles) 9*one else 2*one
                        if(right-left>inset*2) clipRect(left+inset,y,right-inset,y+h) {
                            val nameH=if(h>55*one && (!single || model.clips.size>1)) 22*one else 0f
                            if(nameH>0) {
                                paint.color=tint.toArgb()
                                paint.textSize=11.sp.toPx()
                                val start=max(0f,left+inset)+5*one
                                val room=min(size.width,right-inset)-start-5*one
                                if(room>0f) {
                                    val name=android.text.TextUtils.ellipsize(c.src.name,paint,room,android.text.TextUtils.TruncateAt.END)
                                    drawContext.canvas.nativeCanvas.drawText(name,0,name.length,start,y+16*one,paint)
                                }
                            }
                            val mid=y+(h+nameH)*.5f
                            val half=(h-nameH)*(if(laneH>245*one) .36f else .44f)
                            val peaks=vm.waves[c.src.key]
                            val gain=10.0.pow(c.db/20.0)
                            val ratio=c.src.hz.toDouble()/model.hz/BIN
                            var px=max(left,0f)
                            val step=if(single) 2.0f*one else max(1f,one*1.2f)
                            while(peaks!=null && px<min(right,size.width)) {
                                val frame=c.offset+(px-left)/scale
                                val v=peaks.amplitude(floor(frame*ratio).toInt(),ceil((frame+step/scale)*ratio).toInt())
                                val amplitude=max(one*.55f,half*sqrt((v*c.envelope(frame)*gain).coerceIn(0.0,1.0)).toFloat())
                                drawLine(tint,Offset(px,mid-amplitude),Offset(px,mid+amplitude),step*.76f,StrokeCap.Round)
                                px+=step
                            }
                            if(c.rise>0 || c.fall>0) {
                                val curve=Path()
                                var xx=max(0f,left)
                                while(xx<=min(size.width,right)) {
                                    val yy=y+h-(h-nameH)*c.envelope(c.offset+(xx-left)/scale).toFloat()
                                    if(xx==max(left,0f)) curve.moveTo(xx,yy) else curve.lineTo(xx,yy)
                                    xx+=one
                                }
                                drawPath(curve,palette.ink.copy(.68f),style=Stroke(1.3f*one))
                            }
                        }
                        drawRoundRect(if(selected) color else tint.copy(.4f),origin,area,corner,
                            style=Stroke(if(selected) (1.7f+1.4f*raised)*one else one))
                        if(handles && !floating) {
                            // Both handles share the clip silhouette, including its four corners.
                            val outline=Path().apply { addRoundRect(RoundRect(Rect(origin,area),corner)) }
                            val grip=min(13*one,h*.24f)
                            clipPath(outline) {
                                for(edge in listOf(left,right-8*one)) {
                                    drawRect(color,Offset(edge,y),Size(8*one,h))
                                    val cx=edge+4*one
                                    drawLine(palette.panel,Offset(cx,y+h/2-grip),Offset(cx,y+h/2+grip),1.5f*one)
                                }
                            }
                        }
                    }
                }
                dragPreview.value?.takeIf { it.aligned }?.let { preview ->
                    val c=preview.clip
                    val at=if(p.clips.any { it.key!=c.key && it.end==c.start }) x(c.start) else x(c.end)
                    drawLine(palette.blue,Offset(at,top),Offset(at,size.height),2*one)
                }
                val head=palette.needle
                // Anchor the playhead to the ticks, below the time labels.
                drawLine(head,Offset(center,top),Offset(center,size.height),1.5f*one)
                drawPath(Path().apply {
                    moveTo(center-5*one,top-7*one);lineTo(center+5*one,top-7*one)
                    lineTo(center+5*one,top);lineTo(center,top+5*one);lineTo(center-5*one,top);close()
                },head)
            }
        }
    }
}
