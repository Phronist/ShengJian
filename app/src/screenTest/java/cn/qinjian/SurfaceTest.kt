package cn.qinjian

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.os.Looper
import android.os.SystemClock
import android.view.*
import androidx.compose.ui.geometry.Rect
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
@Config(sdk=[35],qualifiers="zh-rCN-w800dp-h360dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CutoutTest {
    @Test fun changingSidesAndNavigation() = SurfaceProbe().use { probe ->
        probe.cutout(44,0,0,0,"top")
        probe.cutout(0,44,0,0,"bottom")
        probe.cutout(44,0,0,0,"middle")
        probe.headerShadows()
        probe.cutout(0,44,0,0,"middle")
        probe.cutout(44,0,0,0)
        probe.cutout(0,44,0,0)
        probe.cutout(32,0,48,0)
        probe.cutout(0,0,0,24)
        probe.cutout(0,0,0,0)
        probe.press()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PressTest {
    @Test fun alignedFeedback() = SurfaceProbe().use { it.press() }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w361dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PortraitInsetsTest {
    @Test fun portraitNavigation() = SurfaceProbe().use {
        it.bottomGap(nav=0,swipe=40,expected=24)
        it.bottomGap(nav=24,swipe=40,expected=32)
        it.bottomGap(nav=48,swipe=0,expected=56)
        it.bottomGap(nav=0,swipe=0,expected=12)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w600dp-h320dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NarrowCutoutTest {
    @Test fun splitControls() = SurfaceProbe().use {
        it.cutout(44,0,0,0)
        it.cutout(0,44,0,0)
        check(it.rect("剪辑指南").top>=it.rect("导出").bottom)
        it.press()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w400dp-h820dp-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DarkPressTest {
    @Test fun alignedFeedback() = SurfaceProbe().use { it.press() }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w812dp-h366dp-land-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LandscapeCameraTest {
    @Test fun cameraWhileEditing() = SurfaceProbe().use {
        it.cutout(40,0,0,24,"middle")
        it.cutout(0,40,0,24,"middle")
        it.press()
        it.cutout(40,0,0,24,"middle")
        it.stackedTracks()
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private class SurfaceProbe:AutoCloseable {
    val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
    val vm=controller.get().studio
    val view=controller.get().window.decorView
    val density=view.resources.displayMetrics.density
    val folder=File("build/screens").apply { mkdirs() }
    val width=(view.resources.configuration.screenWidthDp)
    val audit=File(folder,"surface-$width.txt").apply { writeText("") }
    fun settle(ms:Long=650)=shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    fun root(v:View):RootForTest? {
        if(v is RootForTest) return v
        if(v is ViewGroup) for(i in 0 until v.childCount) root(v.getChildAt(i))?.let { return it }
        return null
    }
    init {
        settle()
        vm.open(Project("现场录音"))
        val src=Source(id(),"录音.wav",48000,42L*48000)
        val p=vm.project!!.append(listOf(src))
        vm.waves[src.key]=Peaks(ByteArray((src.frames/BIN).toInt()) { ((it/80)%90+12).toByte() })
        vm.change(p.copy(cursor=p.ms(11558)),p.clips.single().key)
        settle(1100)
    }
    val compose get()=checkNotNull(root(view))
    fun rect(label:String):Rect {
        val node=compose.semanticsOwner.getAllSemanticsNodes(true).single {
            val c=it.config
            c.getOrNull(SemanticsProperties.TestTag)==label ||
                label in c.getOrNull(SemanticsProperties.ContentDescription).orEmpty() ||
                c.getOrNull(SemanticsProperties.Text).orEmpty().any { t->t.text.trim()==label }
        }
        return node.boundsInWindow
    }
    fun image(label:String):Bitmap {
        val b=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(b))
        File(folder,"surface-$width-$label.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
        return b
    }
    fun headerShadows() {
        val frame=image("header")
        for(key in listOf("返回工程列表","导出")) {
            val button=rect(key)
            val x=button.center.x.roundToInt()
            fun light(dp:Int)=android.graphics.Color.red(frame.getPixel(x,(button.bottom+dp*density).roundToInt()))
            // The ruler starts 4 dp below these buttons. Shadow must fade
            // across this boundary, then reach the panel before the text.
            val samples=listOf(3,5,7,9).map { light(it) }
            audit.appendText("$key shadow=$samples\n")
            check(samples.zipWithNext().all { (a,b)->a<=b } && light(5)<light(9)) { "$key $samples" }
        }
    }
    fun bottomGap(nav:Int,swipe:Int,expected:Int) {
        fun bottom(dp:Int)=Insets.of(0,0,0,(dp*density).roundToInt())
        val frame=WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,(38*density).roundToInt(),0,0))
            .setInsets(WindowInsets.Type.navigationBars(),bottom(nav))
            .setInsets(WindowInsets.Type.mandatorySystemGestures(),bottom(swipe))
            .setInsets(WindowInsets.Type.tappableElement(),bottom(if(nav==48) nav else 0))
            .build()
        view.findViewById<View>(android.R.id.content).dispatchApplyWindowInsets(frame)
        settle()
        val dock=rect("clipDock")
        val gap=(view.height-dock.bottom)/density
        audit.appendText("nav=$nav swipe=$swipe gap=$gap\n")
        image("portrait-$nav-$swipe")
        check(abs(gap-expected)<=1 && gap>=nav) { "nav=$nav swipe=$swipe gap=$gap" }
        check((view.height-rect("分割").center.y)/density>swipe)
    }
    fun cutout(left:Int,right:Int,nav:Int,gesture:Int,position:String="unknown") {
        fun px(v:Int)=(v*density).roundToInt()
        val y=when(position) {
            "top" -> px(32)
            "bottom" -> view.height-px(36)
            else -> view.height/2
        }
        val builder=WindowInsets.Builder()
        val safe=Insets.of(px(left),0,px(right),0)
        if(position!="unknown") {
            val hole=android.graphics.Rect(if(left>0) 0 else view.width-px(right),y-px(12),
                if(left>0) px(left) else view.width,y+px(12))
            builder.setDisplayCutout(DisplayCutout(safe,hole.takeIf { left>0 },null,hole.takeIf { right>0 },null))
        }
        val bars=position=="unknown"
        val top=if(bars) px(22) else 0
        val bottom=if(bars) px(16) else 0
        val frame=builder.setInsets(WindowInsets.Type.displayCutout(),safe)
            .setInsets(WindowInsets.Type.navigationBars(),Insets.of(0,0,px(nav),bottom))
            .setInsets(WindowInsets.Type.statusBars(),Insets.of(0,top,0,0))
            .setInsets(WindowInsets.Type.systemGestures(),Insets.of(px(gesture),0,px(gesture),bottom))
            .build()
        view.findViewById<View>(android.R.id.content).dispatchApplyWindowInsets(frame)
        settle()
        val name="safe-$left-$right-$nav-$gesture-$position"
        val dock=rect("clipDock")
        val back=rect("返回工程列表")
        val export=rect("导出")
        val mute=rect("静音")
        audit.appendText("$name dock=$dock back=$back export=$export mute=$mute viewport=${vm.viewport}\n")
        image(name)
        fun l(band:String)=if(bars || position==band) px(left) else 0
        fun r(band:String)=if(bars || position==band) px(maxOf(nav,right)) else px(nav)
        check(abs(dock.left-l("bottom")-px(8))<=1 && abs(view.width-dock.right-r("bottom")-px(8))<=1) { name }
        check(abs(back.left-l("top")-px(7))<=1 && abs(view.width-export.right-r("top")-px(7))<=1) { name }
        check(back.top>=top && dock.bottom<=view.height-bottom)
        check(mute.left>=l("middle") && mute.left<=l("middle")+px(8))
        val vp=checkNotNull(vm.viewport)
        val stacked=l("middle")>0 && (view.height-top-bottom)>=px(300)
        val solo=rect("独奏")
        for(button in listOf(mute,solo)) {
            check(button.height>=px(30)-1 && button.bottom<dock.top && button.top>back.bottom) { "$name $button $dock" }
        }
        check(if(stacked) mute.bottom<=solo.top && mute.center.x==solo.center.x else mute.right<=solo.left)
        check(abs(vp.room(1)-((view.width-l("middle")-r("middle"))/density-(if(stacked) 46 else 82)))<1)
    }
    fun stackedTracks() {
        val project=vm.project!!
        val clip=project.clips.single()
        vm.change(project.copy(lanes=listOf(Lane(mute=true),Lane(solo=true)),
            clips=listOf(clip,clip.copy(key=id(),track=1,start=project.ms(18000)))))
        settle(1100)
        val dock=rect("clipDock")
        image("stacked")
        val buttons=compose.semanticsOwner.getAllSemanticsNodes(true).filter { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text=="静音" || it.text=="独奏" }
        }.map { it.boundsInWindow }.sortedBy { it.top }
        audit.appendText("stacked=$buttons\n")
        check(buttons.size==4)
        check(buttons.all { it.height>=30*density-1 && it.bottom<=dock.top && it.left>=40*density })
        check(buttons.zipWithNext().all { (a,b)-> a.bottom<=b.top && a.center.x==b.center.x })
    }
    fun press() {
        fun held(label:String,part:Float,name:String):Bitmap {
            val r=rect(label)
            val x=r.left+r.width*part
            val time=SystemClock.uptimeMillis()
            fun touch(action:Int) {
                val event=MotionEvent.obtain(time,SystemClock.uptimeMillis(),action,x,r.center.y,0)
                event.source=InputDevice.SOURCE_TOUCHSCREEN
                view.dispatchTouchEvent(event)
                event.recycle()
            }
            touch(MotionEvent.ACTION_DOWN)
            settle(250)
            val b=image(name)
            touch(MotionEvent.ACTION_CANCEL)
            settle()
            return Bitmap.createBitmap(b,r.left.roundToInt(),r.top.roundToInt(),r.width.roundToInt(),r.height.roundToInt())
        }
        val clock=vm.project!!.stamp(vm.project!!.cursor)
        val face=rect(clock)
        val lines=compose.semanticsOwner.getAllSemanticsNodes(false).filter { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t ->
                t.text==clock || t.text.startsWith("总时长")
            }
        }
        check(lines.size==2)
        for(line in lines) {
            val r=line.boundsInWindow
            audit.appendText("clock face=$face text=$r\n")
            check(minOf(r.left-face.left,face.right-r.right)>=4*density-1)
            check(minOf(r.top-face.top,face.bottom-r.bottom)>=2*density-1)
        }
        val initial=vm.project!!
        vm.change(initial.copy(snap=false))
        settle()
        val clear=image("unselected")
        vm.change(initial)
        settle()
        val base=image("rest")
        fun crop(b:Bitmap,r:Rect)=Bitmap.createBitmap(b,r.left.roundToInt(),r.top.roundToInt(),r.width.roundToInt(),r.height.roundToInt())
        // Measure the visible boundary of the press or selection. A centered
        // highlight may still be off-center relative to the enclosing glass.
        fun gap(key:String,r:Rect,on:Bitmap,off:Bitmap) {
            val group=when(key) {
                "help" -> rect("historyGroup")
                "snap","selected" -> rect("audioGroup")
                "zoom" -> rect("zoomGroup")
                "split","delete" -> rect("clipDock")
                "loop","loopOn" -> r
                "mute","muteOn","solo","soloOn" -> r.inflate(density)
                else -> return
            }
            fun changed(x:Int,y:Int):Boolean {
                val a=on.getPixel(x,y)
                val b=off.getPixel(x,y)
                return listOf(0,8,16).any { abs((a shr it and 255)-(b shr it and 255))>=6 }
            }
            val x=on.width/2
            val y=on.height/2
            val top=(0 until y).first {changed(x,it)}+r.top-group.top
            val bottom=(0 until y).first {changed(x,on.height-1-it)}+group.bottom-r.bottom
            val gaps=mutableListOf(top,bottom)
            if(key!="split" && key!="delete") {
                val start=key.startsWith("mute")
                fun pixel(i:Int,j:Int)=changed(if(start) i else on.width-1-i,j)
                val right=(0 until x).first {pixel(it,y)}+if(start) r.left-group.left else group.right-r.right
                gaps.add(right)
                // Scan the outer quarter circle at 45 degrees as well.
                val diag=(0 until y).first {pixel(it,it)}
                gaps.add(y-(y-diag-.5f)*1.414214f+(r.top-group.top))
            } else if(width<500) {
                gaps.add(if(key=="split") (0 until x).first {changed(it,y)}+r.left-group.left
                    else (0 until x).first {changed(on.width-1-it,y)}+group.right-r.right)
            }
            val expected=(if(key=="split" || key=="delete") 6 else 3)*density
            audit.appendText("$key insetsPx=$gaps expected=$expected\n")
            check(gaps.all { abs(it-expected)<=1.5f }) { "$key $gaps" }
        }
        val rSnap=rect("吸附")
        gap("selected",rSnap,crop(base,rSnap),crop(clear,rSnap))
        val results=mutableListOf<String>()
        for((label,key) in listOf(clock to "time","播放" to "play","剪辑指南" to "help","分割" to "split",
            "静音" to "mute","独奏" to "solo","吸附" to "snap","音频" to "add",
            "接缝循环" to "loop","导出" to "export") + (if(width<500) listOf("+10 ms" to "step","放大" to "zoom","缩小" to "smaller","查看全部" to "fit","删除" to "delete") else emptyList())) {
            val r=rect(label)
            if(key=="play" || key=="help") check(abs(r.width-r.height)<=1)
            val first=held(label,.25f,"$key-left")
            val second=held(label,.75f,"$key-right")
            val rest=Bitmap.createBitmap(base,r.left.roundToInt(),r.top.roundToInt(),first.width,first.height)
            gap(key,r,first,rest)
            val same=first.sameAs(second)
            val active=!first.sameAs(rest)
            audit.appendText("$label $r active=$active centered=$same\n")
            if(!active || !same) results.add(label)
            check(!vm.playing && vm.project!!.clips.size==1 && !vm.project!!.lanes.single().mute)
        }
        for((label,key) in listOf("静音" to "muteOn","独奏" to "soloOn","接缝循环" to "loopOn")) {
            if(key=="loopOn") vm.loop=0L..initial.end else
                vm.change(initial.copy(lanes=listOf(Lane(mute=key=="muteOn",solo=key=="soloOn"))))
            settle()
            val r=rect(label)
            gap(key,r,crop(image(key),r),crop(base,r))
            vm.loop=null
            vm.change(initial)
            settle()
        }
        check(results.isEmpty()) { "Missing or shifted feedback: $results" }
    }
    override fun close() { controller.pause().stop().destroy() }
}
