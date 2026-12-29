package cn.qinjian

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

// Discrete, committed actions only. The platform respects system touch settings.
fun View.tick(prefs:Preferences,commit:Boolean=false) {
    if(prefs.tactile) performHapticFeedback(
        if(commit && android.os.Build.VERSION.SDK_INT>=30) HapticFeedbackConstants.CONFIRM
        else HapticFeedbackConstants.CLOCK_TICK)
}

@Composable fun Modifier.tappable(enabled:Boolean=true,action:()->Unit):Modifier =
    respond(enabled=enabled,action=action)

// The interactive bounds never scale. A scroll or a cancelled gesture only
// releases the highlight. Even a tap shorter than one frame gets a release pulse.
@Composable fun Modifier.respond(
    enabled:Boolean=true, accent:Color=Blue, checked:Boolean?=null,
    selected:Boolean?=null, tactile:Boolean=false, row:Boolean=false, confirm:Boolean=false,
    shape:Shape=if(row) RoundedCornerShape(15.dp) else CircleShape,
    facePadding:Dp=0.dp, highlightInset:Dp=0.dp, inverted:Boolean=false,
    fixedFace:Boolean=highlightInset>0.dp,
    action:()->Unit
):Modifier {
    val source=remember { MutableInteractionSource() }
    val view=LocalView.current
    val prefs=LocalPreferences.current
    val dark=LocalPalette.current.dark
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    var contact by remember { mutableStateOf(false) }
    var clicks by remember { mutableIntStateOf(0) }
    var last by remember { mutableIntStateOf(0) }
    val level=remember { Animatable(0f) }
    val down=enabled && (pressed || contact)
    LaunchedEffect(down,clicks,enabled) {
        if(!enabled) {
            last=clicks
            level.snapTo(0f)
        } else if(down) {
            level.animateTo(1f,tween(65))
        } else {
            if(last!=clicks) {
                // Hold the confirmation for a few frames even if press and
                // release fell into the same input batch. Never defer action().
                level.snapTo(1f)
                kotlinx.coroutines.delay(75)
                last=clicks
            }
            level.animateTo(0f,spring(.74f,560f))
        }
    }
    val commit:()->Unit={
        clicks++
        if(tactile || confirm) view.tick(prefs,confirm)
        action()
    }
    val hit=when {
        checked!=null -> Modifier.toggleable(checked,source,null,enabled,Role.Switch){commit()}
        selected!=null -> Modifier.selectable(selected,source,null,enabled,Role.RadioButton,commit)
        else -> Modifier.clickable(source,null,enabled,role=Role.Button,onClick=commit)
    }
    return then(hit).pointerInput(enabled) {
        if(enabled) awaitEachGesture {
            // Children see the main pass first. A tap on a nested menu
            // button must not also highlight the entire project row.
            val first=awaitFirstDown()
            contact=true
            try {
                do {
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    val touch=event.changes.singleOrNull() ?: break
                    if(touch.id!=first.id || !touch.pressed || touch.isOutOfBounds(size,extendedTouchPadding)) break
                    if(awaitPointerEvent(PointerEventPass.Final).changes.any {it.isConsumed}) break
                } while(true)
            } finally { contact=false }
        }
    }.then(if(facePadding>0.dp) Modifier.padding(vertical=facePadding) else Modifier).graphicsLayer {
        val t=when { !enabled -> 0f; clicks!=last -> 1f; down -> maxOf(level.value,.42f); else -> level.value }
        val compress=if(row || fixedFace) 0f else .045f
        scaleX=1f-t*compress
        scaleY=scaleX
        alpha=if(enabled) 1f else .32f
    }.drawWithContent {
        drawContent()
        val t=when { !enabled -> 0f; clicks!=last -> 1f; down -> maxOf(level.value,.58f); else -> level.value.coerceIn(0f,1f) }
        if((t>0f || focused) && size.minDimension>4f) {
            // Draw in face coordinates, independent of the hit target and
            // the touch location. The button and overlay scale together.
            val inset=highlightInset.toPx()
            val face=Size(size.width-2*inset,size.height-2*inset)
            if(face.minDimension>0f) {
                val outline=shape.createOutline(face,layoutDirection,this)
                translate(inset,inset) {
                    if(t>0f) {
                        val onDark=dark!=inverted
                        val tint=if(onDark) Color.White else Color.Black
                        val light=Brush.radialGradient(
                            listOf(tint.copy(if(onDark) .18f else .10f),tint.copy(if(onDark) .095f else .055f)),
                            center=face.center,radius=face.maxDimension*(.36f+.32f*t))
                        drawOutline(outline,light,alpha=t)
                    }
                    if(focused) clipPath(Path().apply { addOutline(outline) }) {
                        drawOutline(outline,accent,style=Stroke(3.dp.toPx()))
                    }
                }
            }
        }
    }
}

@Composable fun TogglePill(text:String,on:Boolean,mod:Modifier,compact:Boolean=false,
                           icon:Boolean=false,change:(Boolean)->Unit) {
    val tint by androidx.compose.animation.animateColorAsState(if(on) Blue else Ink,tween(145),label="开关文字")
    val gap=if(icon) GroupGap else 2.dp
    Row(mod.respond(checked=on,tactile=true,highlightInset=gap){change(!on)}.selectionLens(on,gap=gap).padding(horizontal=if(icon) 4.dp else 0.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
        if(icon) {
            Icon(CutTools.snap,null,Modifier.size(17.dp),tint=tint)
            Spacer(Modifier.width(4.dp))
        }
        ControlLabel(text,tint,if(compact) 11.sp else if(icon) 14.sp else 13.sp,
            if(on) FontWeight.SemiBold else FontWeight.Medium,Modifier.padding(horizontal=2.dp))
    }
}

@Composable fun TrackSwitches(vm:Studio,p:Project,index:Int,compact:Boolean=false,vertical:Boolean=false) {
    val height=if(compact) 30.dp else if(vertical) 34.dp else 36.dp
    val inset=GroupGap-2.dp
    // The outer corners follow one switch, even when two are stacked.
    val group=Modifier.glass(embedded=true,corner=CornerSize(height/2+inset)).padding(inset)
    val key=Modifier.size(if(compact) 38.dp else 55.dp,height)
    @Composable fun button(mute:Boolean)=TrackToggle(vm,p,index,mute,key,compact)
    if(vertical) Column(group) { button(true); button(false) }
    else Row(group) { button(true); button(false) }
}

@Composable private fun TrackToggle(vm:Studio,p:Project,index:Int,mute:Boolean,mod:Modifier,compact:Boolean=false) {
    val lane=p.lanes[index]
    val on=if(mute) lane.mute else lane.solo
    val name=if(mute) "静音" else "独奏"
    TogglePill(name,on,mod,compact) { active ->
        val next=if(mute) Lane(mute=active) else Lane(solo=active)
        val label=if(active) name else "取消$name"
        vm.change(p.copy(lanes=p.lanes.toMutableList().apply { set(index,next) }),
            action="音轨 ${index+1} · $label",showCheck=false)
    }
}

@Composable fun StatusLine(vm:Studio,hint:String,mod:Modifier=Modifier,hidden:Boolean=false) {
    val notice=vm.notice.takeUnless { hidden }
    val color=when { notice==null -> Muted;notice.error -> Red;else -> Blue }
    Row(mod.heightIn(min=30.dp),verticalAlignment=Alignment.CenterVertically) {
        if(notice!=null && (notice.error || notice.showCheck)) {
            val scale=remember(notice) { Animatable(.7f) }
            LaunchedEffect(notice) { scale.animateTo(1f,spring(.6f,520f)) }
            Icon(if(notice.error) I.Info else I.Check,null,Modifier.size(16.dp).graphicsLayer {
                scaleX=scale.value;scaleY=scaleX
            },tint=color)
            Spacer(Modifier.width(4.dp))
        }
        Text(notice?.text ?: hint,Modifier.semantics { liveRegion=LiveRegionMode.Polite },
            color=color,fontSize=12.sp,lineHeight=16.sp,maxLines=2,overflow=TextOverflow.Ellipsis,
            fontWeight=if(notice!=null) FontWeight.Medium else FontWeight.Normal)
    }
}

@Composable fun TextAction(enabled:Boolean=true,onClick:()->Unit,content:@Composable ()->Unit) {
    Box(Modifier.heightIn(min=44.dp).respond(enabled=enabled,facePadding=3.dp,action=onClick).glass(embedded=true).padding(horizontal=16.dp),
        contentAlignment=Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides Blue) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge,content)
        }
    }
}
