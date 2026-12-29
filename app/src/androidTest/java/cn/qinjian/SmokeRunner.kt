package cn.qinjian

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Run only on a disposable test device. Uses generated tones, never user recordings. */
class SmokeRunner : Instrumentation() {
    override fun onCreate(arguments:Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        val result=Bundle()
        try {
            val ctx=targetContext
            val dir=ctx.filesDir
            val activity=startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            waitForIdleSync()
            Log.i("QinTest","Activity started")
            val src=Source(id(),"波形测试.wav",48000,48000)
            val data=ByteBuffer.allocate(48000*8).order(ByteOrder.LITTLE_ENDIAN)
            repeat(48000) {
                val v=(sin(it*2*PI*440/48000)*.72*(1-it/48000.0)).toFloat()
                data.putFloat(v).putFloat(v)
            }
            data.flip()
            PcmWriter(dir,src.key).use { it.put(data,2,48000,32,true) }
            val base=Project("导出测试").append(listOf(src))
            val imported=Kind.entries.map { format ->
                val file=File(ctx.cacheDir,"测试.${format.name.lowercase()}")
                render(dir,base,Output("测试",48000,format),file){}
                val decoded=importFile(ctx,Uri.fromFile(file)){}
                val checkProject=Project("检查").append(listOf(decoded))
                val peak=Mixer(dir,checkProject).use { it.peak{} }
                Log.i("QinTest","$format ${decoded.frames} frames peak $peak")
                check(decoded.frames in 46000L..54000L && peak in .45f..1f)
                decoded
            }
            val project=Project("多轨片段测试").append(imported+src)
            runOnMainSync { activity.studio.open(project) }
            val deadline=SystemClock.elapsedRealtime()+120_000L
            while(true) {
                var loading=true
                runOnMainSync { loading=activity.studio.busy!=null }
                if(!loading) break
                check(SystemClock.elapsedRealtime()<deadline) { "读取波形超时" }
                SystemClock.sleep(100)
            }
            runOnMainSync {
                val vm=activity.studio
                check(vm.busy==null && vm.waves.size==4)
                // Moving an interior clip leaves the later tracks and project end in place.
                val middle=project.clips[1]
                val overlap=project.cross(middle,4800)
                check(overlap.end==project.end)
                check(overlap.clips.single { it.key==middle.key }.start==middle.start-4800)
                vm.change(project.cross(project.clips.last(),4800))
                vm.undo(true)
                check(vm.project!!.end==project.end)
                vm.undo(false)
                check(vm.project!!.end==project.end-4800)
                vm.position(48000)
                vm.save()
            }
            waitForIdleSync()
            result.putString("stream","PASS: launch, encode/decode, project editing and save")
            finish(Activity.RESULT_OK,result)
        } catch(t:Throwable) {
            Log.e("QinTest","Failure",t)
            result.putString("stream",Log.getStackTraceString(t))
            finish(Activity.RESULT_CANCELED,result)
        }
    }
}
