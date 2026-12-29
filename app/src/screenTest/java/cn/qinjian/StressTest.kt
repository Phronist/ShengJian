package cn.qinjian

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import java.io.File
import java.time.Duration
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowDialog

// Robolectric 4.14's ShadowTextUtils.ellipsize treats pixels as a character
// count. Use the framework implementation with the native font metrics here.
@Implements(android.text.TextUtils::class)
class FrameworkTextUtils

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w320dp-h650dp-xhdpi",shadows=[FrameworkTextUtils::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StressTest {
    private fun root(v:View):RootForTest? {
        if(v is RootForTest) return v
        if(v is ViewGroup) for(i in 0 until v.childCount) root(v.getChildAt(i))?.let { return it }
        return null
    }
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test fun longClockAndLargeText() {
        RuntimeEnvironment.setFontScale(1.5f)
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity=controller.get()
        val vm=activity.studio
        val view=activity.window.decorView
        val folder=File("build/screens").apply { mkdirs() }
        val scale=view.resources.configuration.fontScale
        val audit=File(folder,"stress.txt").apply { writeText("fontScale=$scale\n") }
        val failures=mutableListOf<String>()
        fun settle()=shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1250))
        fun nodes(v:View)=checkNotNull(root(v)).semanticsOwner.getAllSemanticsNodes(false)
        fun SemanticsNode.label()=config.getOrNull(SemanticsProperties.Text)?.singleOrNull()?.text?.trim()
        fun capture(v:View,name:String,labels:List<String>) {
            val image=Bitmap.createBitmap(v.width,v.height,Bitmap.Config.ARGB_8888)
            v.draw(Canvas(image))
            File(folder,"stress-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
            val texts=nodes(v)
            audit.appendText("$name ${texts.mapNotNull { it.label() }}\n")
            for(label in labels) {
                val items=texts.filter { it.label()==label }
                if(items.isEmpty()) failures.add("missing $label")
                for(n in items) {
                    val list=mutableListOf<TextLayoutResult>()
                    check(n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(list)==true)
                    val layout=list.single()
                    val bounds=n.boundsInWindow
                    val end=layout.getLineEnd(0,visibleEnd=true)
                    val ink=layout.getLineRight(0)-layout.getLineLeft(0)
                    audit.appendText("$label bounds=$bounds lines=${layout.lineCount} width=$ink end=$end\n")
                    if(layout.lineCount!=1 || layout.isLineEllipsized(0) || end<layout.layoutInput.text.length ||
                        ink>bounds.width+2 || bounds.height<layout.size.height-1 || bounds.left<0 || bounds.right>v.width+1)
                        failures.add("$name $label")
                }
            }
        }
        try {
            check(scale==1.5f)
            settle()
            val title="现场录音 2026-01-02 第一乐章 修订版"
            val paint=android.text.TextPaint().apply { textSize=32f }
            val shortened=android.text.TextUtils.ellipsize("$title.wav",paint,460f,android.text.TextUtils.TruncateAt.END)
            check(shortened.endsWith("…") && paint.measureText(shortened.toString())<=460f)
            audit.appendText("measured label=$shortened width=${paint.measureText(shortened.toString())} px\n")
            vm.open(Project(title))
            val p=vm.project!!.append(listOf(Source(id(),"$title.wav",48000,180*60L*48000)))
            val next=p.copy(cursor=p.ms(7425678))
            vm.change(next)
            settle()
            fun labels(q:Project)=listOf(q.stamp(q.cursor),"总时长  ${q.stamp(q.end)}","−10 ms","+10 ms","吸附","导出","音频","静音","独奏")
            capture(view,"single",labels(next))
            vm.change(next.append(listOf(Source(id(),"第二轨.wav",48000,48000))).copy(cursor=next.cursor,lanes=listOf(Lane(mute=true),Lane(solo=true))))
            settle()
            capture(view,"two",labels(vm.project!!))
            val export=checkNotNull(root(view)).semanticsOwner.getAllSemanticsNodes(true).single {
                it.config.contains(SemanticsActions.OnClick) && it.label()=="导出"
            }
            check(export.config[SemanticsActions.OnClick].action!!.invoke())
            settle()
            capture(ShadowDialog.getLatestDialog().window!!.decorView,"export",listOf("取消","下一步"))
            fun sheet()=ShadowDialog.getLatestDialog().window!!.decorView
            val name=androidx.compose.ui.text.AnnotatedString("现场剪辑")
            val field=nodes(sheet()).single { it.config.contains(SemanticsActions.SetText) }
            check(field.config[SemanticsActions.SetText].action!!.invoke(name))
            val mp3=checkNotNull(root(sheet())).semanticsOwner.getAllSemanticsNodes(true).single {
                it.config.contains(SemanticsActions.OnClick) && it.label()=="MP3"
            }
            check(mp3.config[SemanticsActions.OnClick].action!!.invoke())
            settle()
            controller.recreate()
            settle()
            capture(sheet(),"recreated",listOf("取消","下一步",".mp3"))
            check(nodes(sheet()).any { it.config.getOrNull(SemanticsProperties.EditableText)?.text==name.text })
            check(failures.isEmpty()) { failures.joinToString() }
        } finally {
            controller.pause().stop().destroy()
            RuntimeEnvironment.setFontScale(1f)
        }
    }
}
