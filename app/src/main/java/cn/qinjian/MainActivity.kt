package cn.qinjian

import android.content.Intent
import android.view.View
import androidx.core.view.ViewCompat
import android.os.Bundle
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

val I=Icons.Rounded

class MainActivity:ComponentActivity() {
    private var holes by mutableStateOf(emptyList<android.graphics.Rect>())
    val studio by viewModels<Studio>()
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        // Install edge-to-edge before Compose receives the first inset dispatch.
        enableEdgeToEdge()
        val prefs=Preferences(this)
        setContent { StudioTheme(prefs) { App(studio,holes) } }
        val content=findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(content) { _,insets ->
            holes=insets.displayCutout?.boundingRects.orEmpty()
            insets
        }
        ViewCompat.requestApplyInsets(content)
    }
    override fun onStop() {
        if (!isChangingConfigurations) studio.stop()
        studio.save()
        super.onStop()
    }
}
@Composable fun Btn(icon:ImageVector,label:String,color:Color=Ink,enabled:Boolean=true,
                    size:Int=44,tactile:Boolean=false,gap:Dp=GroupGap,action:()->Unit) {
    Box(Modifier.size(size.dp).respond(enabled=enabled,tactile=tactile,highlightInset=gap,action=action),contentAlignment=Alignment.Center) {
        Icon(icon,label,tint=if(enabled) color else Muted,modifier=Modifier.size(22.dp))
    }
}
@Composable fun NameBox(title:String,current:String,dismiss:()->Unit,onDone:(String)->Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    Prompt(title,enabled=name.isNotBlank(),dismiss=dismiss,confirm={onDone(name.trim());dismiss()}) {
        PlainField(name,{name=it.take(60)},"工程名称")
    }
}
@Composable fun Guide(close:()->Unit) {
    Prompt("剪辑指南",dismiss=close,confirm=close,cancelLabel=null) {
            listOf("导入与排列" to "首页点「导入音频」就会自动创建工程。首个文件放在第一轨，之后每个文件自动新增一轨，默认首尾相接。上下滑动浏览音轨，长按片段，等它浮起后再拖动。",
                "定位与修剪" to "左右滑动定位，双指缩放。拖动选中片段两端的彩色把手，顶部会显示当前起点或终点，以及保留时长。点顶部时间可输入毫秒，用左右按钮可微调 10 毫秒，裁剪工具可保留或删除选区。",
                "衔接与混音" to "选中后一段，点「淡化」设置与前段交叉的时长。点循环图标可围绕最近的接缝反复试听。",
                "静音与独奏" to "静音会关闭这一轨的声音。开启独奏后，只播放选了独奏的音轨，可同时选多轨。同一轨上，静音和独奏只能开启一项。再点一次可关闭。两项设置都影响试听和导出。",
                "保存与导出" to "工程自动保存在本机。删除工程不会更改原始录音。卸载前请先导出成品。MP3 编码使用 Jump3r 1.0.5（LAME，LGPL 2.1+）。"
            ).forEach { (a,b)->Text(a,color=Blue,fontWeight=FontWeight.Bold);Text(b,lineHeight=21.sp) }
    }
}

@Composable internal fun workspaceInsets()=WindowInsets.safeDrawing.union(WindowInsets.waterfall)
    .union(WindowInsets.mandatorySystemGestures)

@Composable private fun MainActivity.App(vm:Studio,holes:List<android.graphics.Rect>) {
    val ctx=LocalContext.current
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.add(it) }
    val dest=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vm.export(if(it.resultCode==android.app.Activity.RESULT_OK) it.data?.data else null)
    }
    fun choose(out:Output) {
        vm.output=out
        vm.peak=null
        dest.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type=out.kind.mime
            putExtra(Intent.EXTRA_TITLE,out.filename)
        })
    }
    val add:()->Unit={vm.stop();picker.launch(arrayOf("audio/*","application/ogg","audio/x-flac"))}
    val open=vm.project!=null
    val landscape=LocalConfiguration.current.orientation==Configuration.ORIENTATION_LANDSCAPE
    val config=LocalConfiguration.current
    val immersive=landscape && EditorViewport(config.screenWidthDp.toFloat(),config.screenHeightDp.toFloat()).wide && !isInMultiWindowMode
    EditorBars(open && immersive)
    val insets=when {
        open && immersive -> editorBarsInsets()
        open && !landscape -> portraitEditorInsets()
        else -> workspaceInsets()
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(if(open && landscape) Panel else Bg)
        .windowInsetsPadding(insets).clipToBounds()) {
        val screen=EditorViewport(maxWidth.value,maxHeight.value)
        val edges=if(immersive && screen.wide) editorInsets(maxWidth,maxHeight,holes,vm.saveFailed)
            else EditorInsets()
        val viewport=screen.copy(trackLeft=edges.lanes.left.value,trackRight=edges.lanes.right.value)
        SideEffect { vm.viewport=viewport }
        val libraryScroll=rememberLazyListState()
        val slide=remember { Animatable(0f) }
        var leaving by remember { mutableStateOf(false) }
        LaunchedEffect(open,leaving) {
            if(!open) {
                slide.snapTo(0f)
                leaving=false
            } else if(leaving) {
                slide.animateTo(0f,spring(1f,480f))
                vm.home()
                leaving=false
            } else slide.animateTo(1f,spring(1f,460f))
        }
        val transitioning by remember { derivedStateOf { slide.value<1f } }
        if(vm.fatal) Text("工程索引读取失败，已停止写入以保护录音。",Modifier.padding(24.dp),color=Red)
        else {
            if(!open || transitioning) Box(Modifier.fillMaxSize().windowInsetsPadding(workspaceInsets()).graphicsLayer {
                translationX=-size.width*.19f*slide.value
                alpha=1f-.22f*slide.value
            }) { Home(vm,add,libraryScroll) }
            if(open) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    translationX=size.width*(1f-slide.value)
                    shape=RoundedCornerShape(24.dp)
                    clip=slide.value<1f
                    shadowElevation=if(clip) 15.dp.toPx() else 0f
                }) { Editor(vm,add,edges,viewport) { vm.stop(); leaving=true } }
                if(leaving) Box(Modifier.matchParentSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while(true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                })
            }
        }
    }
    vm.busy?.let { job ->
        Dialog({},properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false)) {
            Column(Modifier.background(Panel,RoundedCornerShape(22.dp)).padding(26.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text(job.title,Modifier.weight(1f),fontWeight=FontWeight.SemiBold,color=Ink)
                    if(job.fraction>0f) Text("${(100*job.fraction).roundToInt()}%",color=Blue)
                }
                if(job.fraction>0f) LinearProgressIndicator(progress={job.fraction},modifier=Modifier.fillMaxWidth(),trackColor=Quiet)
                else LinearProgressIndicator(Modifier.fillMaxWidth(),trackColor=Quiet)
            }
        }
    }
    val summary=vm.importSummary
    if(vm.busy==null && summary!=null) {
        val close={ vm.importSummary=null }
        Prompt("导入结果",dismiss=close,confirm=close,cancelLabel=null) {
            Text("成功 ${summary.added} 个，失败 ${summary.failures.size} 个",fontWeight=FontWeight.SemiBold)
            Text(if(summary.added>0) "已保留成功导入的音频。请只重新选择以下文件。" else "请检查以下文件后重新选择。",color=Muted)
            summary.failures.forEach { Text(it) }
        }
    }
    val out=vm.output
    val peak=vm.peak
    if (out!=null && peak!=null) {
        if(peak<=1f) LaunchedEffect(out){choose(out)}
        else {
            var lower by rememberSaveable { mutableStateOf(true) }
            Prompt("混音可能出现爆音","下一步",dismiss={vm.output=null; vm.peak=null},
                confirm={choose(out.copy(gain=if(lower) .98f/peak else 1f))}) {
                Text("峰值超出上限 %.1f dB，直接导出可能失真。".format(20*log10(peak)))
                Setting("整体降低 %.1f dB，保留强弱变化".format(20*log10(peak/.98f)),lower){lower=it}
            }
        }
    }
    vm.saved?.let { s ->
        fun send(share:Boolean) {
            val intent=if(share) Intent(Intent.ACTION_SEND).apply {
                type=s.out.kind.mime
                putExtra(Intent.EXTRA_STREAM,s.uri)
            } else Intent(Intent.ACTION_VIEW).setDataAndType(s.uri,s.out.kind.mime)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { ctx.startActivity(Intent.createChooser(intent,if(share) "分享音频" else "播放音频")) }
            catch(e:Exception) { vm.say("找不到可用的应用") }
        }
        Prompt("导出完成",dismiss={vm.saved=null},confirm={vm.saved=null},cancelLabel=null) {
            Text(s.displayName ?: "已保存到所选位置",fontWeight=FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(),
                horizontalArrangement=Arrangement.SpaceEvenly) {
                TextAction(onClick={send(false)}) { Text("播放") }
                TextAction(onClick={send(true)}) { Text("分享") }
            }
        }
    }
}

