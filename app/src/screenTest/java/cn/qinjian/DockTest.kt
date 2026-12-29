package cn.qinjian

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.*
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],qualifiers="zh-rCN-w320dp-h650dp-xhdpi")
class SmallDockTest {
    @Test fun checkLayout() = InspectLayout().measure(320,wide=false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],qualifiers="zh-rCN-w360dp-h800dp-xhdpi")
class PhoneDockTest {
    @Test fun checkLayout() = InspectLayout().measure(360,wide=false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],qualifiers="zh-rCN-w400dp-h820dp-night-xhdpi")
class NightDockTest {
    @Test fun checkLayout() = InspectLayout().measure(400,wide=false)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],qualifiers="zh-rCN-w820dp-h400dp-land-xhdpi")
class LandscapeDockTest {
    @Test fun checkLayout() = InspectLayout().measure(820,wide=true)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],qualifiers="zh-rCN-w600dp-h360dp-land-xhdpi")
class NarrowLandscapeDockTest {
    @Test fun checkLayout() = InspectLayout().measure(600,wide=true)
}

private class InspectLayout {
    private fun root(view:View):RootForTest? {
        if(view is RootForTest) return view
        if(view is ViewGroup) for(i in 0 until view.childCount) {
            root(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    fun measure(widthDp:Int,wide:Boolean) {
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity=controller.get()
        try {
            val vm=activity.studio
            val view=activity.window.decorView
            val folder=File("build/screens").apply { mkdirs() }
            val audit=File(folder,"audit-$widthDp.txt")
            audit.writeText("")
            fun settle()=shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(750))
            fun nodesOf(v:View)=checkNotNull(root(v)).semanticsOwner.getAllSemanticsNodes(true)
            fun SemanticsNode.labels()=config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text.trim() }+
                config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            fun button(name:String,v:View=view):androidx.compose.ui.geometry.Rect {
                val all=nodesOf(v).filter { it.config.contains(SemanticsActions.OnClick) }
                val match=all.singleOrNull { name in it.labels() }
                checkNotNull(match) { "Missing or duplicate $name, got ${all.map { it.labels() }}" }
                val rect=match.boundsInWindow
                audit.appendText("$name $rect\n")
                check(rect.width>0 && rect.height>0 && rect.left>=0 && rect.right<=v.width+1) { "$name clipped $rect" }
                return rect
            }
            fun aligned(items:List<String>,v:View=view,center:Boolean=true) {
                val buttons=items.map { button(it,v) }
                check(buttons.zipWithNext().all { (a,b)->a.right<=b.left+1 && abs(a.center.y-b.center.y)<=2 }) { "Overlapping or misaligned: $items $buttons" }
                if(center) check(abs(buttons.first().left+buttons.last().right-v.width)<=1) { "Off center: $items $buttons" }
            }
            fun capture(name:String,v:View=view):Bitmap {
                val image=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888)
                v.draw(Canvas(image))
                File(folder,"$name-$widthDp.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                return image
            }
            fun tapAt(pos:androidx.compose.ui.geometry.Offset,pressed:String?=null) {
                val now=android.os.SystemClock.uptimeMillis()
                for(code in listOf(0,1)) {
                    val event=android.view.MotionEvent.obtain(now,now,code,pos.x,pos.y,0)
                    event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                    view.dispatchTouchEvent(event)
                    event.recycle()
                    if(code==0 && pressed!=null) {
                        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(180))
                        capture(pressed)
                    }
                }
                settle()
            }
            fun tap(name:String)=tapAt(button(name).center)
            settle()
            capture("start")
            aligned(listOf("导入音频"))
            aligned(listOf("剪辑指南","设置"),center=false)
            if(!wide) {
                tap("设置")
                val settings=org.robolectric.shadows.ShadowDialog.getLatestDialog()
                val panel=settings.window!!.decorView
                capture("preferences",panel)
                aligned(listOf("跟随系统","浅色","深色"),panel)
                aligned(listOf("触感反馈"),panel)
                settings.dismiss()
                settle()
            }
            vm.open(Project("示例工程"))
            val source=Source(id(),"录音.wav",48000,480000)
            vm.change(vm.project!!.append(listOf(source)))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1100))
            val density=view.resources.displayMetrics.density
            capture("editor")
            val nodes=nodesOf(view)
            audit.appendText("Editor nodes ${nodes.flatMap { it.labels() }}\n")
            val frame=nodes.single { it.config.getOrNull(SemanticsProperties.TestTag)=="clipDock" }.boundsInWindow
            val expected=((if(wide) 8 else 12)*density).roundToInt()
            val left=frame.left
            val right=view.width-frame.right
            check(abs(view.width-widthDp*density)<=1f)
            check(abs(left-right)<=1f && abs(left-expected)<=1f) { "Side insets $left / $right at $widthDp dp" }
            val actions=listOf("分割","裁剪","音量","淡化","复制","移动","删除").map { title ->
                nodes.single {
                    it.config.contains(SemanticsActions.OnClick) &&
                        it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text==title }==true
                }.boundsInWindow
            }
            val widths=actions.map { it.width }
            check(widths.max()-widths.min()<=1f && widths.min()>=39*density) { "Tool widths $widths" }
            val gaps=actions.zipWithNext { a,b -> b.left-a.right }
            check(gaps.all { it>=0 } && gaps[1]>0 && gaps[1]==gaps[3])
            check(actions.first().left>=left && actions.last().right<=frame.right)
            if(!wide) check(abs((actions.first().left-left)-(frame.right-actions.last().right))<=1f)
            File(folder,"dock-$widthDp.txt").writeText("widthDp=$widthDp density=$density frame=$frame marginsPx=$left/$right toolWidthsPx=$widths gapsPx=$gaps")
            val y=maxOf(0,frame.top.toInt()-(8*density).roundToInt())
            val image=Bitmap.createBitmap(view.width,view.height-y,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(image)
            canvas.translate(0f,-y.toFloat())
            view.draw(canvas)
            File(folder,"dock-$widthDp.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
            aligned(listOf("返回工程列表","导出"))
            aligned(listOf("音频","吸附","撤销","重做","剪辑指南"),center=!wide)
            aligned(listOf("上一剪辑点","后退 1 秒","播放","下一剪辑点","接缝循环"),center=!wide)
            aligned(listOf("静音","独奏"),center=false)
            if(!wide) {
                // The stacked control only appears with multiple tracks. Its outer
                // corners must leave the full highlight visible on both ends.
                val one=vm.project!!
                val noise=java.util.Random(19)
                vm.waves[source.key]=Peaks(ByteArray((source.frames/BIN).toInt()) {
                    ((30+noise.nextInt(150))*kotlin.math.abs(kotlin.math.sin(it/310.0))).toInt().toByte()
                })
                vm.change(one.append(listOf(source)))
                settle()
                val clear=capture("tracks-clear")
                audit.appendText("Track nodes ${nodesOf(view).flatMap { it.labels() }}\n")
                fun switches(label:String)=nodesOf(view).filter {
                    it.config.contains(SemanticsActions.OnClick) && label in it.labels()
                }.map { it.boundsInWindow }.sortedBy { it.top }
                val mute=switches("静音").first()
                val solo=switches("独奏").first()
                check(mute.center.x==solo.center.x && mute.bottom<=solo.top)
                tapAt(mute.center,"tracks-pressed")
                check(vm.project!!.lanes.first()==Lane(mute=true))
                val muted=capture("tracks-mute")
                val secondSolo=switches("独奏")[1].center
                tapAt(secondSolo)
                check(vm.project!!.lanes==listOf(Lane(mute=true),Lane(solo=true)))
                capture("tracks-both")
                tapAt(secondSolo)
                tapAt(solo.center)
                check(vm.project!!.lanes.first()==Lane(solo=true))
                val soloed=capture("tracks-solo")
                tapAt(solo.center)
                check(vm.project!!.lanes.first()==Lane())
                fun blue(frame:Bitmap,x:Int,y:Int):Int {
                    val color=frame.getPixel(x,y)
                    return android.graphics.Color.blue(color)-android.graphics.Color.red(color)
                }
                // Sample just inside the four outer arcs, away from the label.
                val d=(7*density).roundToInt()
                for((rect,frame) in listOf(mute to muted,solo to soloed)) {
                    val y=if(rect==mute) rect.top.roundToInt()+d else rect.bottom.roundToInt()-1-d
                    for(x in listOf(rect.left.roundToInt()+d,rect.right.roundToInt()-1-d)) {
                        val tint=blue(frame,x,y)-blue(clear,x,y)
                        audit.appendText("Track tint at ($x,$y) = $tint\n")
                        check(tint>12) { "Clipped track selection at ($x,$y), tint=$tint" }
                    }
                }
                vm.change(one)
                settle()
            }
            if(!wide) {
                aligned(listOf("缩小","查看全部","放大"),center=false)
                tap("导出")
                val modal=org.robolectric.shadows.ShadowDialog.getLatestDialog()
                val panel=modal.window!!.decorView
                capture("formats",panel)
                aligned(listOf("取消","下一步"),panel)
                aligned(listOf("WAV","M4A","MP3"),panel)
                aligned(listOf("44.1 kHz","48 kHz"),panel)
                modal.dismiss()
                settle()
            }
            vm.home()
            settle()
            capture("library")
            aligned(listOf("导入音频"))
            val options=button("工程选项")
            // A merged label still contains the entire string when the last glyphs are clipped.
            val texts=root(view)!!.semanticsOwner.getAllSemanticsNodes(false)
            val screen=android.graphics.BitmapFactory.decodeFile(File(folder,"library-$widthDp.png").path)
            fun metadata(part:String):androidx.compose.ui.geometry.Rect {
                val node=texts.single { n -> n.labels().any { it.contains(part) } }
                val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                check(node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)==true)
                val layout=layouts.single()
                val rect=node.boundsInWindow
                val last=layout.lineCount-1
                val end=layout.getLineEnd(last,visibleEnd=true)
                val title=node.labels().single()
                audit.appendText("Metadata ${node.labels()} $rect semanticOverflow=${layout.hasVisualOverflow} size=${layout.size} paragraph=${layout.multiParagraph.width}x${layout.multiParagraph.height} end=$end/${title.length} ellipsis=${layout.isLineEllipsized(last)}\n")
                check(!layout.isLineEllipsized(last) && end==title.length)
                check(rect.left>=0 && rect.right<=options.left && rect.height>=layout.size.height-1)
                // Check the rendered ink too. The semantics layout is recomputed by Compose.
                val x0=rect.left.roundToInt()
                val y0=rect.top.roundToInt()
                val x1=rect.right.roundToInt()
                val y1=rect.bottom.roundToInt()
                val background=android.graphics.Color.green(screen.getPixel(x0,y0))
                val ink=android.graphics.Rect()
                for (y in y0 until y1) for(x in x0 until x1) {
                    if(abs(android.graphics.Color.green(screen.getPixel(x,y))-background)>35)
                        ink.union(x,y,x+1,y+1)
                }
                audit.appendText("Ink $ink\n")
                check(ink.top>y0 && ink.bottom<y1 && ink.right in (x1-8) until x1)
                check(ink.width()>=rect.width-14 && ink.height()>=9*density)
                return rect
            }
            val summary=metadata("1 轨")
            val modified=metadata("月")
            check(summary.right<=modified.left || summary.bottom<=modified.top)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
