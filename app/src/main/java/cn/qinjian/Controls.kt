package cn.qinjian

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.*
import androidx.compose.ui.input.pointer.*
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Prompt(title:String,ok:String="完成",enabled:Boolean=true,dismiss:()->Unit,confirm:()->Unit,
                       cancelLabel:String?="取消",body:@Composable ColumnScope.()->Unit) {
    val state=rememberModalBottomSheetState(skipPartiallyExpanded=true)
    val scope=rememberCoroutineScope()
    val palette=LocalPalette.current
    var closing by remember { mutableStateOf(false) }
    fun finish(action:()->Unit) {
        if(closing) return
        closing=true
        scope.launch {
            try {
                state.hide()
                if(!state.isVisible) action()
            } finally { closing=false }
        }
    }
    ModalBottomSheet(contentWindowInsets={ workspaceInsets() },onDismissRequest=dismiss,sheetState=state,containerColor=palette.sheet,contentColor=Ink,
        scrimColor=if(palette.dark) Color.Black.copy(.55f) else Color(0x4a0B1326),shape=RoundedCornerShape(topStart=33.dp,topEnd=33.dp),
        dragHandle={ Box(Modifier.padding(top=7.dp,bottom=2.dp).size(38.dp,5.dp).background(if(palette.dark) Muted.copy(.45f) else Color(0xffc4c6cf),CircleShape)) }) {
        Row(Modifier.padding(horizontal=15.dp,vertical=7.dp).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterStart) {
                if(cancelLabel!=null) SheetCommand(cancelLabel,Ink) { finish(dismiss) }
            }
            Text(title,color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center,
                modifier=Modifier.weight(1.65f))
            Box(Modifier.weight(1f),contentAlignment=Alignment.CenterEnd) {
                SheetCommand(ok,if(ok=="删除") Red else Blue,enabled,primary=true) { finish(confirm) }
            }
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start=18.dp,end=18.dp,top=8.dp,bottom=24.dp),
            verticalArrangement=Arrangement.spacedBy(13.dp),content=body)
    }
}

// Keep short commands and their units intact in fixed-size glass controls.
// Body text is free to wrap and follows the system font scale.
@Composable internal fun ControlLabel(label:String,tint:Color,size:TextUnit,weight:FontWeight,
                                      modifier:Modifier=Modifier) {
    BasicText(label,modifier,maxLines=1,softWrap=false,
        style=LocalTextStyle.current.copy(color=tint,fontSize=size,fontWeight=weight,
            lineHeight=TextUnit.Unspecified,letterSpacing=0.sp),
        autoSize=TextAutoSize.StepBased(minFontSize=9.sp,maxFontSize=size,stepSize=.5.sp))
}

@Composable private fun SheetCommand(label:String,tint:Color,enabled:Boolean=true,primary:Boolean=false,action:()->Unit) {
    Box(Modifier.heightIn(min=44.dp).respond(enabled=enabled,accent=tint,confirm=primary,facePadding=2.dp,action=action)
        .glass().padding(horizontal=if(label.length>=3) 7.dp else 13.dp),
        contentAlignment=Alignment.Center) {
        ControlLabel(label,tint,if(label.length>3) 14.sp else 15.sp,
            if(primary) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@Composable fun PlainField(value:String,change:(String)->Unit,label:String,
                           keys:KeyboardOptions=KeyboardOptions.Default,suffix:String?=null,leading:(@Composable ()->Unit)?=null) {
    TextField(value,change,Modifier.fillMaxWidth(),label={Text(label)},leadingIcon=leading,keyboardOptions=keys,singleLine=true,
        suffix=if(suffix==null) null else { { Text(suffix,color=Muted) } },shape=RoundedCornerShape(15.dp),
        colors=TextFieldDefaults.colors(focusedContainerColor=Panel,unfocusedContainerColor=Panel,
            unfocusedIndicatorColor=Color.Transparent,focusedIndicatorColor=Color.Transparent,
            focusedLabelColor=Blue,unfocusedLabelColor=Muted,focusedTextColor=Ink,unfocusedTextColor=Ink))
}

@Composable fun Choices(labels:List<String>,index:Int,choose:(Int)->Unit) {
    var drag by remember(labels.size) { mutableStateOf<Float?>(null) }
    val view=androidx.compose.ui.platform.LocalView.current
    val prefs=LocalPreferences.current
    val palette=LocalPalette.current
    val commit by rememberUpdatedState(choose)
    val target=drag ?: index.toFloat()
    val shown=target.roundToInt().coerceIn(labels.indices)
    val thumb=animateFloatAsState(target,if(drag!=null) snap() else spring(.82f,530f),label="滑动选项")
    val contact=animateFloatAsState(if(drag==null) 0f else 1f,spring(.78f,490f),label="选项抬升")
    BoxWithConstraints(Modifier.fillMaxWidth().background(palette.segment,CircleShape).padding(3.dp)
        .pointerInput(labels.size) {
            fun at(x:Float)=(x*labels.size/size.width.coerceAtLeast(1)-.5f).coerceIn(0f,labels.lastIndex.toFloat())
            detectHorizontalDragGestures(
                onDragStart={drag=at(it.x)},
                onHorizontalDrag={change,_-> change.consume(); drag=at(change.position.x)},
                onDragCancel={drag=null},
                onDragEnd={
                    val value=drag?.roundToInt()
                    drag=null
                    if(value!=null) {view.tick(prefs);commit(value)}
                })
        }) {
        val w=maxWidth/labels.size
        Box(Modifier.matchParentSize()) {
            Box(Modifier.width(w).fillMaxHeight().graphicsLayer {
                translationX=thumb.value*size.width
                val travelling=kotlin.math.abs(target-thumb.value).coerceAtMost(1f)
                scaleX=1f+travelling*.09f+contact.value*.04f
                scaleY=1f-travelling*.05f+contact.value*.14f
                shadowElevation=2.dp.toPx()+contact.value*4.dp.toPx()
                shape=CircleShape
            }.clip(CircleShape).background(palette.thumb).glass(embedded=true))
        }
        Row {
            labels.forEachIndexed { i,label ->
                Box(Modifier.weight(1f).respond(selected=index==i,tactile=true,fixedFace=true){commit(i)}.heightIn(min=37.dp),
                    contentAlignment=Alignment.Center) {
                    Text(label,color=if(i==shown) Blue else Muted,fontWeight=if(i==shown) FontWeight.Bold else FontWeight.Normal,fontSize=14.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AudioSlider(value:Float,change:(Float)->Unit,valueRange:ClosedFloatingPointRange<Float>) {
    val source=remember { MutableInteractionSource() }
    Slider(value,change,valueRange=valueRange,interactionSource=source,
        thumb={ AudioThumb(source) },track={ TrackFill(0f,ratio(value,valueRange)) })
}

private fun ratio(value:Float,range:ClosedFloatingPointRange<Float>)=
    ((value-range.start)/(range.endInclusive-range.start).coerceAtLeast(.00001f)).coerceIn(0f,1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun TrimSlider(value:ClosedFloatingPointRange<Float>,
    onValueChange:(ClosedFloatingPointRange<Float>)->Unit,valueRange:ClosedFloatingPointRange<Float>) {
    val start=remember { MutableInteractionSource() }
    val end=remember { MutableInteractionSource() }
    RangeSlider(value=value,onValueChange=onValueChange,valueRange=valueRange,
        startInteractionSource=start,endInteractionSource=end,
        startThumb={ AudioThumb(start) },endThumb={ AudioThumb(end) },
        track={ TrackFill(ratio(value.start,valueRange),ratio(value.endInclusive,valueRange)) })
}

@Composable private fun TrackFill(a:Float,b:Float) {
    val palette=LocalPalette.current
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        drawRoundRect(palette.rule,cornerRadius=androidx.compose.ui.geometry.CornerRadius(size.height/2))
        if(b>a) drawRoundRect(palette.blue,androidx.compose.ui.geometry.Offset(a*size.width,0f),
            androidx.compose.ui.geometry.Size((b-a)*size.width,size.height),
            androidx.compose.ui.geometry.CornerRadius(size.height/2))
    }
}

@Composable private fun AudioThumb(source:MutableInteractionSource) {
    val drag by source.collectIsDraggedAsState()
    val pressure=animateFloatAsState(if(drag) 1f else 0f,spring(.78f,470f),label="滑块")
    Box(Modifier.size(35.dp,25.dp).graphicsLayer {
                val t=pressure.value
                scaleX=1f+t*.17f;scaleY=1f+t*.19f
                shadowElevation=(4f+t*3f).dp.toPx()
                shape=CircleShape
            }.clip(CircleShape).drawBehind {
                drawRect(Color.White.copy(1f-.57f*pressure.value.coerceIn(0f,1f)))
            }.border(1.dp,Color.White,CircleShape))
}

@Composable fun Setting(label:String,on:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(15.dp))
        .respond(checked=on,tactile=true,row=true){change(!on)}.heightIn(min=56.dp).padding(horizontal=14.dp,vertical=4.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f),color=Ink,fontSize=16.sp)
        val progress=animateFloatAsState(if(on) 1f else 0f,spring(.8f,530f),label="开关滑动")
        val rule=Rule
        val accent=Blue
        Box(Modifier.size(50.dp,30.dp).clip(CircleShape).drawBehind {
            drawRect(lerp(rule,accent,progress.value.coerceIn(0f,1f)))
        }.padding(2.dp)) {
            Box(Modifier.size(26.dp).graphicsLayer {
                translationX=20.dp.toPx()*progress.value
                shape=CircleShape
                shadowElevation=2.dp.toPx()
            }.background(Color.White,CircleShape))
        }
    }
}
