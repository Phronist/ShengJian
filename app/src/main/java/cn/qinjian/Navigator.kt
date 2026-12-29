package cn.qinjian

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

// Width and height are the Compose constraints after system bar and cutout insets.
data class EditorViewport(val width:Float,val height:Float,val trackLeft:Float=0f,val trackRight:Float=0f) {
    // Recover 36 dp by stacking the two lane buttons beside a side camera.
    // Leave room for a two-row header, ruler, dock and the stacked keys.
    val stackSwitches get()=wide && trackLeft>0f && height>=300f
    val wide get()=height<530f && (width>=555f || (height<410f && width>=350f && width>height))
    fun gutter(lanes:Int)=when {
        stackSwitches -> 46f
        wide -> 82f
        lanes==1 -> 0f
        else -> 68f
    }
    fun room(lanes:Int)=(width-trackLeft-trackRight-gutter(lanes)).coerceAtLeast(0f)
}

// All three views use a fixed scale, independent of a trim/move draft.
// At either boundary the pointer can move freely into the 16 dp margin.
fun Project.fit(widthDp:Float)=((widthDp-32f)*hz/max(1L,end)).coerceIn(.05f,3000f)
fun Project.head(widthDp:Float):Float {
    val perFrame=scale().toDouble()/hz
    val room=max(0f,widthDp-32f)
    val at=cursor*perFrame
    val start=(at-room/2).coerceIn(0.0,max(0.0,end*perFrame-room))
    return 16f+(at-start).toFloat()
}
@Composable fun SingleStrip(vm:Studio,p:Project) {
    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).height(44.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(CutTools.level,"音轨",Modifier.size(18.dp),tint=Muted)
        Text(vm.clip?.src?.name ?: "音轨 1",Modifier.weight(1f).padding(horizontal=8.dp),fontSize=14.sp,
            color=Ink,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Medium)
        TrackSwitches(vm,p,0)
    }
}

@Composable fun Navigator(vm:Studio,p:Project,room:Float) {
    // Cache peak bins independently of playhead updates.
    val bins=remember(p.clips,p.hz) {
        derivedStateOf {
            val bins=FloatArray(168)
            val frames=p.end.toDouble()/bins.size
            if(frames>0) for(c in p.clips) {
                val peaks=vm.waves[c.src.key] ?: continue
                val ratio=c.src.hz.toDouble()/p.hz/BIN
                for(k in floor(c.start/frames).toInt() until min(bins.size,ceil(c.end/frames).toInt())) {
                    val first=c.offset+max(0.0,k*frames-c.start)
                    val last=c.offset+min(c.size.toDouble(),(k+1)*frames-c.start)
                    bins[k]=max(bins[k],sqrt(peaks.amplitude(floor(first*ratio).toInt(),ceil(last*ratio).toInt())))
                }
            }
            bins
        }
    }
    var scrubbing by remember(p.key) { mutableStateOf(false) }
    val pressure=animateFloatAsState(if(scrubbing) 1f else 0f,spring(.65f,450f),label="定位镜片")
    val palette=LocalPalette.current
    Canvas(Modifier.fillMaxWidth().padding(horizontal=16.dp).height(46.dp)
        .semantics {
            contentDescription="缩略波形定位"
            progressBarRangeInfo=ProgressBarRangeInfo(p.cursor.toFloat(),0f..p.end.toFloat())
            setProgress { vm.stop(); vm.position(it.toLong());true }
        }
        .pointerInput(p.key,p.end) {
            awaitEachGesture {
                var finger=awaitFirstDown()
                vm.stop()
                scrubbing=true
                try {
                    while(finger.pressed) {
                        vm.position((p.end.toDouble()*finger.position.x/size.width).roundToLong())
                        finger.consume()
                        finger=awaitPointerEvent().changes.firstOrNull { it.id==finger.id } ?: break
                    }
                } finally { scrubbing=false }
            }
        }) {
        val pixel=size.width/p.end.toDouble()
        val cursor=(p.cursor*pixel).toFloat()
        val factor=size.width*p.hz.toDouble()/p.scale()/p.end
        val a=(cursor-p.head(room)*factor).toFloat().coerceIn(0f,size.width)
        val b=(cursor+(room-p.head(room))*factor).toFloat().coerceIn(a,size.width)
        val t=pressure.value.coerceIn(0f,1.08f)
        val d=1.dp.toPx()
        val h=size.height
        val step=size.width/bins.value.size
        val magnified=a>1f || b<size.width-1f
        val radius=CornerRadius(13*d)
        drawRoundRect(if(palette.dark) palette.quiet else Color(0xffefeff2),cornerRadius=radius)
        // Clip the viewport lens to the exact time interval. At high zoom the
        // lens can get narrower than one pixel, so never impose a minimum width.
        val top=(2f-4*t)*d
        val frame=Rect(a,top,b,h-top)
        val r=CornerRadius(min(12*d,frame.width/2))
        val outline=Path().apply { addRoundRect(RoundRect(frame,r)) }
        if(magnified) {
            drawPath(outline,palette.blue.copy(.12f),style=Stroke(4*d))
            drawPath(outline,Color.White.copy(if(palette.dark) .09f else .68f))
        }
        // A transient lens sits over the current frame. The red needle and
        // shaded viewport still use the original frame-to-screen mapping.
        val extent=(18+17*t)*d
        val cx=cursor.coerceIn(min(extent,size.width*.5f),max(size.width*.5f,size.width-extent))
        val lensSize=Size(2*extent,h*(.80f+.34f*t))
        val pos=Offset(cx-extent,center.y-lensSize.height*.5f)
        val curve=CornerRadius(lensSize.height*.5f)
        if(t>.001f) {
            drawRoundRect(palette.ink.copy(.10f*t),pos+Offset(0f,2*d),lensSize,curve,style=Stroke(3*d))
            drawRoundRect(palette.panel.copy(.83f*t),pos,lensSize,curve)
        }
        // Re-sample amplitudes only in the vertical direction. Bend light at the
        // meniscus and magnify the bins under the thumb without moving a single
        // sample in time. This path also runs on devices without runtime shaders.
        val values=bins.value
        for(i in values.indices) {
            val x=(i+.5f)*step
            val inside=x in a..b
            val edge=(min(x-a,b-x)/(10*d)).coerceIn(0f,1f)
            val local=1f-(abs(x-cursor)/(46*d)).coerceIn(0f,1f)
            val v=values[i]
            val ray=v*(.81f+.19f*edge+t*(.09f+.40f*local*local))
            val half=max(.6f*d,min(h*.46f,(if(inside) ray else v*.82f)*h*.34f))
            drawLine(if(inside) palette.blue.copy(.8f) else palette.muted.copy(.42f),Offset(x,center.y-half),
                Offset(x,center.y+half),step*.67f,StrokeCap.Round)
        }
        if(t>.001f) {
            drawRoundRect(Brush.linearGradient(listOf(palette.ink.copy(if(palette.dark) .56f else 0f).compositeOver(palette.panel),Color(0x7798a7be),if(palette.dark) palette.muted else palette.panel),
                pos,pos+Offset(lensSize.width,lensSize.height)),pos,lensSize,curve,
                style=Stroke(1.3f*d),alpha=t.coerceAtMost(1f))
        }
        if(magnified && frame.width>4*d) {
            val glint=Color.White.copy(if(palette.dark) .36f else 1f)
            val edge=Brush.linearGradient(listOf(glint,glint.copy(glint.alpha*.38f),glint),
                frame.topLeft,frame.bottomRight)
            drawPath(outline,edge,style=Stroke(2.2f*d))
            drawPath(outline,palette.blue.copy(.83f),style=Stroke(1.25f*d))
        }
        drawLine(palette.needle,Offset(cursor,-3*d*t),Offset(cursor,h+3*d*t),(2+t*.6f)*d,StrokeCap.Round)
    }
}
