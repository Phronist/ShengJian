package cn.qinjian

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Looper
import java.io.File
import java.nio.*
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.*
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="zh-rCN-w400dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecoveryTest {
    private val app get()=RuntimeEnvironment.getApplication() as Application
    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
    private fun waitUntilIdle(vm:Studio) {
        val deadline=System.nanoTime()+15_000_000_000L
        while(vm.busy!=null && System.nanoTime()<deadline) {
            Thread.sleep(12)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertNull(vm.busy)
        settle()
    }
    class MetadataProvider:android.content.ContentProvider() {
        override fun onCreate()=true
        override fun insert(uri:Uri,values:android.content.ContentValues?):Uri?=null
        override fun delete(uri:Uri,selection:String?,selectionArgs:Array<out String>?)=0
        override fun update(uri:Uri,values:android.content.ContentValues?,selection:String?,selectionArgs:Array<out String>?)=0
        override fun getType(uri:Uri)="audio/wav"
        override fun query(uri:Uri,projection:Array<out String>?,selection:String?,
                           selectionArgs:Array<out String>?,sortOrder:String?):android.database.Cursor {
            if(uri.lastPathSegment=="denied") throw SecurityException("not readable")
            val key=if(uri.lastPathSegment=="other") "id" else android.provider.OpenableColumns.DISPLAY_NAME
            return android.database.MatrixCursor(arrayOf(key)).apply {
                addRow(arrayOf<Any>(if(uri.lastPathSegment=="empty") " " else "混音 (1).wav"))
            }
        }
    }
    @Test fun actualNameComesFromProviderNotDocumentId() {
        Robolectric.setupContentProvider(MetadataProvider::class.java,"test.documents")
        fun name(path:String)=displayName(app,Uri.parse("content://test.documents/document/$path"))
        assertEquals("混音 (1).wav",name("234"))
        for(path in listOf("denied","empty","other")) assertNull(name(path))
    }
    @Test fun mixedFilesThenReopen() {
        val controller=Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity=controller.get()
        val vm=activity.studio
        settle()
        val good=File(app.cacheDir,"sample.wav")
        val h=ByteBuffer.allocate(44+96000).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(96036).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(48000).putInt(96000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(96000)
        repeat(48000) { h.putShort((it%100*100).toShort()) }
        good.writeBytes(h.array())
        val bad=listOf("broken-A.wav","broken-B.wav").map {
            Uri.fromFile(File(app.cacheDir,it).apply { writeBytes(byteArrayOf(1,2)) })
        }
        vm.add(emptyList())
        assertNull(vm.project)
        vm.add(bad)
        waitUntilIdle(vm)
        assertNull(vm.project)
        assertEquals(0,vm.importSummary!!.added)
        assertEquals(2,vm.importSummary!!.failures.size)
        vm.importSummary=null
        settle()
        vm.add(listOf(bad[0],Uri.fromFile(good),bad[1]))
        waitUntilIdle(vm)
        val summary=vm.importSummary!!
        assertEquals(1,summary.added)
        assertEquals(2,summary.failures.size)
        assertTrue(summary.failures.first().contains("broken-A"))
        assertTrue(summary.failures.last().contains("broken-B"))
        val p=vm.project!!
        assertEquals(1,p.clips.size)
        assertEquals(48000L,p.end)
        assertEquals(p.fit(vm.viewport!!.room(1)),p.scale(),.001f)
        assertEquals(1,app.filesDir.listFiles()!!.count { it.extension=="pcm" })
        val modal=ShadowDialog.getLatestDialog()
        assertTrue(modal.isShowing)
        val view=activity.window.decorView
        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        view.draw(canvas)
        modal.window!!.decorView.draw(canvas)
        File("build/screens").mkdirs()
        File("build/screens/import-summary.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        vm.importSummary=null
        settle()
        vm.add(listOf(Uri.fromFile(good)))
        waitUntilIdle(vm)
        assertNull(vm.importSummary)
        assertEquals(2,vm.project!!.lanes.size)
        vm.home()
        val next=Studio(app)
        assertEquals(2,next.library.single().clips.size)
        assertFalse(next.fatal)
        val restored=next.library.single()
        val missing=File(app.filesDir,restored.clips.first().src.key+".peak")
        assertTrue(missing.delete())
        next.open(restored)
        waitUntilIdle(next)
        assertEquals(2,next.waves.size)
        assertTrue(missing.isFile)
        next.inspect(Output("混音",44100,Kind.WAV))
        waitUntilIdle(next)
        assertTrue(next.peak!!>0f)
        next.peak=null
        next.export(null)
        assertNull(next.output)
        assertNull(next.saved)
        val target=File(app.cacheDir,"restored.wav")
        next.inspect(Output("混音",44100,Kind.WAV))
        waitUntilIdle(next)
        next.peak=null
        next.export(Uri.fromFile(target))
        waitUntilIdle(next)
        assertEquals(Uri.fromFile(target),next.saved?.uri)
        assertEquals("restored.wav",next.saved?.displayName)
        assertEquals(44+2L*44100*6,target.length())
        next.home()
        next.duplicate(restored)
        next.delete(restored)
        val copy=Studio(app).library.single()
        assertNotEquals(restored.key,copy.key)
        Mixer(app.filesDir,copy).use { assertTrue(it.peak{}>0f) }
        controller.pause().stop().destroy()
    }
    @Test fun writeFailureRetryAndRestore() {
        val vm=Studio(app)
        vm.open(Project("保留"))
        vm.save()
        val index=File(app.filesDir,"library.json")
        val old=index.readBytes()
        val obstacle=File(app.filesDir,"library.json.new")
        check(obstacle.mkdir())
        vm.change(vm.project!!.copy(snap=false),action="关闭吸附")
        vm.home()
        assertTrue(vm.saveFailed)
        assertNotNull(vm.project)
        assertTrue(vm.library.single().snap)
        assertArrayEquals(old,index.readBytes())
        assertNull(vm.notice)
        assertTrue(obstacle.delete())
        vm.save()
        assertFalse(vm.saveFailed)
        vm.home()
        assertNull(vm.project)
        val restored=Studio(app).library.single()
        assertFalse(restored.snap)
        assertEquals("保留",restored.name)
    }

    @Test fun renameSurvivesFailedWriteAndRetry() {
        val vm=Studio(app)
        vm.open(Project("原名"))
        vm.save()
        val obstacle=File(app.filesDir,"library.json.new")
        check(obstacle.mkdir())
        try {
            vm.rename(vm.project!!,"调整后的名称")
            assertTrue(vm.saveFailed)
            assertEquals("原名",vm.library.single().name)
        } finally { check(obstacle.delete()) }
        vm.save()
        assertFalse(vm.saveFailed)
        assertEquals("调整后的名称",Studio(app).library.single().name)
    }
}
