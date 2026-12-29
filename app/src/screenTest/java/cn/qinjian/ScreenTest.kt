package cn.qinjian

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import java.io.File
import java.time.Duration
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w400dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {
    @Test fun portrait() = launch(false)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w820dp-h400dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LandscapeTest {
    @Test fun landscape() = launch(true)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w400dp-h820dp-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DarkScreenTest {
    @Test fun darkPortrait() = launch(false,true)
}

private fun launch(wide:Boolean,dark:Boolean=false) {
        val ac=Robolectric.buildActivity(MainActivity::class.java).setup().get()
        check(ac.applicationInfo.loadLabel(ac.packageManager).toString()=="声剪")
        val vm=ac.studio
        val folder=File("build/screens").apply {mkdirs()}
        fun Bitmap.save(name:String) {
            File(folder,(if(wide) "wide-" else if(dark) "dark-" else "")+name+".png").outputStream().use { compress(Bitmap.CompressFormat.PNG,100,it) }
        }
        fun waitMs(ms:Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        val view=ac.window.decorView
        fun snap(name:String): Bitmap {
            waitMs(500)
            val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            bitmap.save(name)
            return bitmap
        }
        snap("home")
        val src=Source(id(),"现场录音.wav",48000,480000)
        val p=Project("声音日记")
        vm.open(p)
        val random=java.util.Random(13)
        fun wave(key:String) {
            var v=.1
            vm.waves[key]=Peaks(ByteArray(7500) {
                if(random.nextFloat()<.006) v=random.nextDouble()*.57+.22
                v*=.992
                ((v+random.nextDouble()*.04)*255*(.55+random.nextDouble()*.45)).toInt().toByte()
            })
        }
        snap("empty")
        val sourceProject=p.append(listOf(src))
        val one=sourceProject.copy(cursor=180000,zoom=sourceProject.fit(if(wide) 738f else 400f))
        wave(src.key)
        vm.change(one,one.clips.single().key)
        val original=snap("single")
        if(dark) check(android.graphics.Color.red(original.getPixel(12,376))<40)
        var downTime=0L
        fun touch(action:Int,x:Float,y:Float) {
            val now=SystemClock.uptimeMillis()
            if(action==MotionEvent.ACTION_DOWN) downTime=now
            val e=MotionEvent.obtain(downTime,now,action,x,y,0)
            e.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
            view.dispatchTouchEvent(e)
            e.recycle()
        }
        // Cut exactly 2.5 s from each edge in separate gestures. The readout
        // must change before pointer-up even though the saved project has not.
        val py=if(wide) 400f else 680f
        val topHeight=if(wide) 100 else 390
        fun header(b:Bitmap)=Bitmap.createBitmap(b,0,0,b.width,topHeight)
        for(left in listOf(true,false)) {
            val x=if(wide) (if(left) 204f else 1600f) else (if(left) 40f else 760f)
            val target=x+(if(left) 1 else -1)*(if(wide) 353f else 184f)
            touch(MotionEvent.ACTION_DOWN,x,py)
            touch(MotionEvent.ACTION_MOVE,target,py)
            val during=snap(if(left) "trim-start" else "trim-end")
            check(!header(original).sameAs(header(during))) { "No visible trim readout" }
            if(!wide) {
                // The time must stay blue and legible even while seeking is disabled.
                val solidBlue=(240..310).sumOf { row ->
                    (212..588).count { col ->
                        val pixel=during.getPixel(col,row)
                        android.graphics.Color.red(pixel)<(if(dark) 128 else 60) && android.graphics.Color.blue(pixel)>200
                    }
                }
                check(solidBlue>500) { "Low-contrast trim time: $solidBlue" }
            }
            check(vm.project!!.clips==one.clips)
            touch(MotionEvent.ACTION_UP,target,py)
            waitMs(160)
            val cut=vm.project!!.clips.single()
            check(cut.size==360000L && cut.start==(if(left) 120000L else 0L)) { cut.toString() }
            check(cut.offset==cut.start)
            vm.undo(true)
            waitMs(160)
            check(vm.project!!.clips==one.clips)
        }
        fun tapSwitch(mute:Boolean):Lane {
            val x=if(!wide) (if(mute) 600f else 716f) else if(mute) 42f else 122f
            val y=if(wide) 449f else 444f
            touch(MotionEvent.ACTION_DOWN,x,y)
            touch(MotionEvent.ACTION_UP,x,y)
            waitMs(180)
            check(vm.notice?.showCheck==false)
            return vm.project!!.lanes.single()
        }
        check(tapSwitch(true)==Lane(mute=true))
        check(vm.notice?.text?.contains("静音")==true)
        if(!wide) snap("mute")
        check(tapSwitch(false)==Lane(solo=true))
        if(!wide) snap("solo")
        check(tapSwitch(false)==Lane())
        if(!wide) {
            fun tap(x:Float,y:Float) {
                touch(MotionEvent.ACTION_DOWN,x,y)
                touch(MotionEvent.ACTION_UP,x,y)
                waitMs(220)
            }
            // A button cancels when dragged away. No adjacent tool should
            // light up, and even a down/up in one frame gets a visual response.
            fun frame():Bitmap {
                val b=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                view.draw(Canvas(b))
                return b
            }
            fun crop(b:Bitmap,x:Int)=Bitmap.createBitmap(b,x,1526,70,80)
            val rest=frame()
            touch(0,78f,1560f)
            waitMs(180)
            val pressed=frame()
            pressed.save("pressed")
            check(!crop(rest,44).sameAs(crop(pressed,44))) { "Missing press feedback" }
            fun blueCast(image:Bitmap)=(1526..1605).maxOf { y ->
                (44..113).maxOf { x ->
                    val pixel=image.getPixel(x,y)
                    android.graphics.Color.blue(pixel)-android.graphics.Color.red(pixel)
                }
            }
            check(blueCast(pressed)<=blueCast(rest)+4) { "A press introduced a blue tint" }
            check(crop(rest,245).sameAs(crop(pressed,245))) { "Neighbour tool reacted to split" }
            touch(2,78f,1100f)
            touch(1,78f,1100f)
            waitMs(480)
            check(vm.project!!.clips.size==1) { "Dragging out fired split" }
            touch(0,713f,298f)
            touch(1,713f,298f)
            waitMs(50)
            val quick=frame()
            quick.save("quick")
            val tapped=!Bitmap.createBitmap(rest,666,268,100,50).sameAs(Bitmap.createBitmap(quick,666,268,100,50))
            waitMs(170)
            check(vm.project!!.cursor==180480L) { "10 ms step: ${vm.project!!.cursor}" }
            tap(82f,298f)
            check(vm.project!!.cursor==180000L)
            val initialId=vm.selected
            tap(78f,1560f)
            check(vm.project!!.clips.size==2 && vm.notice!!.text.contains("分割"))
            val secondId=vm.selected
            check(initialId!=secondId)
            snap("split")
            tap(520f,1560f)
            check(vm.project!!.clips.size==3)
            tap(582f,150f)
            check(vm.project!!.clips.size==2 && vm.selected==secondId && vm.notice!!.text.contains("复制"))
            tap(582f,150f)
            check(vm.project!!.clips.size==1 && vm.selected==initialId && vm.notice!!.text.contains("撤销"))
            snap("undo")
            tap(665f,150f)
            check(vm.project!!.clips.size==2 && vm.selected==secondId && vm.notice!!.text.contains("重做"))
            tap(582f,150f)
            waitMs(1920)
            check(vm.notice==null)
            check(tapped) { "Quick tap had no feedback" }
            vm.position(180000,one.zoom*3)
            waitMs(250)
            tap(584f,1285f)
            check(vm.project!!.cursor==360000L) { "Navigation: ${vm.project!!.cursor}" }
            snap("zoom")
            vm.position(180000,one.zoom)
            waitMs(320)
            touch(MotionEvent.ACTION_DOWN,420f,680f)
            waitMs(500)
            check(!snap("lift").sameAs(original)) { "Long press should lift before motion" }
            touch(MotionEvent.ACTION_MOVE,510f,680f)
            snap("drag")
            touch(MotionEvent.ACTION_UP,510f,680f)
            snap("drop")
            val moved=vm.project!!
            check(moved.clips.single().start in 58692L..58700L) { moved.toString() }
            check(moved.clips.single().size==src.frames && moved.scale()==one.scale())
            vm.undo(true)
            check(vm.project!!.clips==one.clips)
        }
        val q=p.append(listOf("片头","人声","转场","环境音","旁白","尾声","补录","音效","结尾").map {src.copy(name=it+".wav",key=id())})
        val adjusted=q.clips.mapIndexed { i,c ->
            c.copy(start=(i*8.7*48000).toLong(),rise=if(i==1) 62400 else 0,fall=if(i==0) 62400 else 0)
        }
        adjusted.forEach { wave(it.src.key) }
        vm.change(q.copy(clips=adjusted,cursor=if(wide) 600000 else 524000,zoom=if(wide) 19.2f else 10.3f),adjusted[1].key)
        snap("timeline")
        vm.change(vm.project!!.split(adjusted[1],vm.project!!.cursor))
        check(vm.project!!.clips.size==10)
        vm.undo(true)
        check(vm.project!!.clips.size==9)
        val last=adjusted.last()
        vm.change(vm.project!!.copy(cursor=last.start),last.key)
        snap("ninth")
        if(!wide) {
            run {
                touch(MotionEvent.ACTION_DOWN,718f,51f)
                touch(MotionEvent.ACTION_UP,718f,51f)
                waitMs(640)
                val modal=org.robolectric.shadows.ShadowDialog.getLatestDialog()
                check(modal.isShowing)
                val sheet=modal.window!!.decorView
                val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
                val canvas=Canvas(image)
                view.draw(canvas)
                sheet.draw(canvas)
                image.save("export")
                // Check committed quality text, independent of the moving thumb.
                fun quality():Bitmap {
                    waitMs(460)
                    // Keep the background constant. A timed editor confirmation
                    // under the translucent sheet may expire during the gesture.
                    canvas.drawColor(android.graphics.Color.WHITE)
                    sheet.draw(canvas)
                    return Bitmap.createBitmap(image,38,1167,500,60)
                }
                fun slide(action:Int,x:Int) {
                    val now=SystemClock.uptimeMillis()
                    if(action==0) downTime=now
                    val e=MotionEvent.obtain(downTime,now,action,x.toFloat(),1092f,0)
                    e.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                    sheet.dispatchTouchEvent(e)
                    e.recycle()
                    waitMs(32)
                }
                val wav=quality()
                slide(0,148);slide(2,260);slide(2,645)
                check(quality().sameAs(wav)) { "Format committed before release" }
                slide(MotionEvent.ACTION_CANCEL,645)
                check(quality().sameAs(wav)) { "Cancelled swipe changed format" }
                slide(0,148);slide(2,302);slide(2,645);slide(1,645)
                val mp3=quality()
                check(!mp3.sameAs(wav)) { "Swipe to MP3 did not commit" }
                slide(0,645);slide(2,490);slide(2,145);slide(2,395);slide(1,395)
                val aac=quality()
                check(!aac.sameAs(wav) && !aac.sameAs(mp3)) { "Reversing swipe missed M4A" }
                slide(0,148);slide(1,148)
                check(quality().sameAs(wav)) { "Tap to return to WAV failed" }
                modal.dismiss()
            }
        }
        vm.home()
        snap("projects")
    }
