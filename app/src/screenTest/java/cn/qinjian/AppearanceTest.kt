package cn.qinjian

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import java.io.File
import java.time.Duration
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w400dp-h820dp-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppearanceTest {
    @Test fun settings() {
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val ac=controller.get()
        val view=ac.window.decorView
        val dir=File("build/screens").apply { mkdirs() }
        fun settle()=shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(660))
        fun capture(name:String,sheet:View?=null):Bitmap {
            val b=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(b)
            view.draw(canvas)
            sheet?.draw(canvas)
            File(dir,"$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
            return b
        }
        fun tap(target:View,x:Float,y:Float) {
            val now=SystemClock.uptimeMillis()
            for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                val e=MotionEvent.obtain(now,now,action,x,y,0)
                e.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                target.dispatchTouchEvent(e)
                e.recycle()
            }
            settle()
        }
        fun system(mode:Int) {
            val config=Configuration(ac.resources.configuration)
            config.uiMode=(config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
            controller.configurationChange(config)
            settle()
            check(controller.get()===ac)
        }
        settle()
        check(Preferences(ac).appearance==Appearance.SYSTEM)
        val light=capture("auto-light").getPixel(24,240)
        system(Configuration.UI_MODE_NIGHT_YES)
        val dark=capture("auto-dark").getPixel(24,240)
        check(android.graphics.Color.red(light)>220 && android.graphics.Color.red(dark)<32)
        tap(view,715f,72f)
        val modal=ShadowDialog.getLatestDialog()
        check(modal.isShowing)
        val sheet=modal.window!!.decorView
        capture("settings-auto",sheet)
        tap(sheet,400f,1110f)
        check(Preferences(ac).appearance==Appearance.LIGHT)
        capture("settings-light",sheet)
        check(capture("manual-light").getPixel(24,240)==light)
        tap(sheet,634f,1110f)
        check(Preferences(ac).appearance==Appearance.DARK)
        capture("settings-dark",sheet)
        tap(sheet,410f,1444f)
        check(!Preferences(ac).tactile)
        modal.dismiss()
        settle()
        system(Configuration.UI_MODE_NIGHT_NO)
        check(capture("manual-dark").getPixel(24,240)==dark)
        controller.recreate()
        settle()
        check(Preferences(controller.get()).let { it.appearance==Appearance.DARK && !it.tactile })
    }
}
