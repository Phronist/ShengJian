package cn.qinjian

import android.content.ComponentName
import android.graphics.drawable.BitmapDrawable
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w400dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconTest {
    @Test fun launcherArtwork() {
        val app=RuntimeEnvironment.getApplication()
        val pm=app.packageManager
        val pkg=app.applicationInfo.loadIcon(pm)
        val launcher=pm.getActivityIcon(ComponentName(app, MainActivity::class.java))
        check(pkg is BitmapDrawable)
        check(launcher is AdaptiveIconDrawable && launcher.monochrome!=null)
        for((prefix,icon) in listOf("package" to pkg, "icon" to launcher)) {
            val dir=File("build/screens").apply { mkdirs() }
            for(size in listOf(384,48)) {
                val bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
                icon.setBounds(0,0,size,size)
                icon.draw(Canvas(bitmap))
                val name=if(size==384) prefix else "$prefix-small"
                File(dir,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                // The waveform, both trim handles and their openings must survive rasterization.
                fun sample(x:Float,y:Float)=bitmap.getPixel(((x-18)*size/72).toInt(),((y-18)*size/72).toInt())
                fun bright(pixel:Int)=Color.red(pixel)>215 && Color.green(pixel)>182 && Color.blue(pixel)>180
                fun warm(pixel:Int)=Color.alpha(pixel)==255 && Color.red(pixel)>Color.blue(pixel)+65
                for(x in listOf(34.25f,73.75f)) {
                    check(bright(sample(x,43f))) { "Trim frame missing at $size px" }
                    check(warm(sample(x,54f))) { "Trim handle filled at $size px" }
                }
                for(x in listOf(42.8f,48.4f,54f,59.6f,65.2f)) {
                    check(bright(sample(x,54f))) { "Waveform missing at $x, $size px" }
                }
                check(warm(sample(54f,40f)) && warm(sample(54f,68f)))
            }
        }
    }
}
