package cn.qinjian

import android.app.Application
import android.media.*
import android.net.Uri
import android.util.AtomicFile
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.*

data class Busy(val title:String,val fraction:Float=0f)
data class Saved(val uri:Uri,val out:Output,val displayName:String?)
data class ImportSummary(val added:Int,val failures:List<String>)

class Notice(val text:String,val error:Boolean,val showCheck:Boolean)
private data class Edit(val project:Project,val selection:String?,val action:String)

class Studio(private val app: Application): AndroidViewModel(app) {
    private val dir=app.filesDir
    private val db=AtomicFile(File(dir,"library.json"))
    private val gson=Gson()
    var library by mutableStateOf(emptyList<Project>())
    var project by mutableStateOf<Project?>(null)
    var selected by mutableStateOf<String?>(null)
    val clip get()=project?.clips?.find { it.key==selected }
    val waves=mutableStateMapOf<String,Peaks>()
    private val past=mutableStateListOf<Edit>()
    private val future=mutableStateListOf<Edit>()
    val canUndo get()=past.isNotEmpty()
    val canRedo get()=future.isNotEmpty()
    var notice by mutableStateOf<Notice?>(null)
        private set
    private var clearNotice:Job?=null
    fun report(text:String,error:Boolean=false,showCheck:Boolean=true) {
        if(saveFailed && !error) return
        clearNotice?.cancel()
        notice=Notice(text,error,showCheck)
        clearNotice=viewModelScope.launch {
            delay(if(error) 2600 else 1800)
            notice=null
        }
    }
    var busy by mutableStateOf<Busy?>(null)
    var playing by mutableStateOf(false)
    var loop by mutableStateOf<LongRange?>(null)
    var loopMs by mutableIntStateOf(2000)
    var output by mutableStateOf<Output?>(null)
    var peak by mutableStateOf<Float?>(null)
    var saved by mutableStateOf<Saved?>(null)
    var importSummary by mutableStateOf<ImportSummary?>(null)
    var viewport:EditorViewport?=null
    var saveFailed by mutableStateOf(false)
        private set
    var fatal by mutableStateOf(false)
    private var player:Job?=null
    private var pendingSave:Job?=null
    init {
        try {
            if (db.baseFile.exists() || File(dir,"library.json.bak").exists())
                library=gson.fromJson(db.readFully().decodeToString(),Array<Project>::class.java).map { it.prepared() }
            clean()
        } catch(e: Exception) { fatal=true }
    }

    fun say(message:String) = Toast.makeText(app,message,Toast.LENGTH_LONG).show()
    private fun clean() {
        val used=library.flatMap { it.clips }.map { it.src.key }.toSet()
        dir.listFiles()?.filter { it.extension in listOf("pcm","peak") && it.nameWithoutExtension !in used }
            ?.forEach { it.delete() }
    }
    private fun persist(next:List<Project>):Boolean {
        if(fatal) return false
        try {
            val bytes=gson.toJson(next).encodeToByteArray()
            val stream=db.startWrite()
            try { stream.write(bytes); db.finishWrite(stream) }
            catch (e:Exception) { db.failWrite(stream); throw e }
            // AtomicFile may log a failed rename instead of throwing.
            check(db.baseFile.isFile && !File(dir,"library.json.new").exists())
            library=next
            saveFailed=false
            return true
        } catch (e:Exception) {
            if(project!=null) {
                saveFailed=true
                notice=null
            } else say("保存失败，请检查手机剩余空间")
            return false
        }
    }
    fun save() {
        pendingSave?.cancel()
        val p=project ?: return
        if (library.firstOrNull()==p) saveFailed=false
        else persist(listOf(p)+library.filterNot { it.key==p.key })
    }
    fun rename(p:Project,title:String) {
        val next=p.copy(name=title.trim(),modified=System.currentTimeMillis())
        // Retry must persist the requested title even if the first write failed.
        if (project?.key==p.key) project=next
        if(persist(listOf(next)+library.filterNot { it.key==p.key })) report("已重命名")
    }
    fun duplicate(p:Project) {
        if(persist(listOf(p.copy(key=id(),name=p.name+" 副本",modified=System.currentTimeMillis()))+library))
            report("已复制工程")
    }
    fun delete(p:Project) {
        if (persist(library.filterNot { it.key==p.key })) { clean();report("已删除工程") }
    }
    fun open(p:Project) {
        notice=null
        past.clear()
        future.clear()
        selected=p.clips.lastOrNull { p.cursor in it.start until it.end }?.key ?: p.clips.firstOrNull()?.key
        project=p.prepared()
        if (p.clips.isNotEmpty()) work("读取波形") {
            val sources=p.clips.map { it.src }.distinctBy { it.key }
            loadPeaks(sources)
        }
    }
    fun home() {
        stop()
        save()
        if(library.firstOrNull()!=project) return
        project=null
        notice=null
        past.clear()
        future.clear()
        waves.clear()
        clean()
    }
    fun position(at:Long,zoom:Float?=null) {
        val p=project ?: return
        project=p.copy(cursor=at.coerceIn(0,p.end),zoom=zoom ?: p.zoom)
        pendingSave?.cancel()
        pendingSave=viewModelScope.launch { delay(450); save() }
    }
    fun change(next:Project,key:String?=selected,action:String="",showCheck:Boolean=true) {
        val old=project ?: return
        stop()
        if (next==old) return
        past.add(Edit(old,selected,action))
        if (past.size>80) past.removeAt(0)
        future.clear()
        apply(next,key)
        if(action.isNotBlank()) report(action,showCheck=showCheck) else notice=null
    }
    private fun apply(p:Project,key:String?) {
        project=p.copy(cursor=p.cursor.coerceIn(0,p.end),name=project!!.name,modified=System.currentTimeMillis())
        selected=p.clips.find { it.key==key }?.key ?: p.clips.lastOrNull { p.cursor in it.start..it.end }?.key
        save()
    }
    fun undo(back:Boolean) {
        stop()
        val from=if(back) past else future
        if(from.isEmpty()) return
        val edit=from.removeAt(from.lastIndex)
        (if(back) future else past).add(Edit(project!!,selected,edit.action))
        apply(edit.project,edit.selection)
        val verb=if(back) "已撤销" else "已重做"
        report(if(edit.action.isBlank()) verb else "$verb · ${edit.action}")
    }
    private suspend fun loadPeaks(sources:List<Source>) {
        val peaks=withContext(Dispatchers.IO) {
            buildMap<String,Peaks> {
                for(source in sources) {
                    try { put(source.key,readPeaks(dir,source)) }
                    catch(_:java.io.IOException) { /* Keep the other tracks available. */ }
                }
            }
        }
        waves.putAll(peaks)
        if(peaks.size<sources.size) say("部分工程音频无法读取，请重新导入原文件")
    }
    private fun failure(e:Exception,fallback:String):String = when(e) {
        is DamagedAudio -> e.message ?: fallback
        is SecurityException -> "没有文件访问权限，请重新选择位置"
        is java.io.IOException -> fallback
        else -> e.message?.takeIf { msg -> msg.none { it=='/' || it=='\n' } &&
            msg.any { it in '一'..'龥' } } ?: fallback
    }
    private fun work(title:String,block:suspend ()->Unit) {
        stop()
        busy=Busy(title)
        viewModelScope.launch {
            try { block() }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) { say(failure(e,"处理失败，请检查文件和剩余空间")) }
            finally { busy=null }
        }
    }
    private fun progress(title:String,offset:Float=0f,scale:Float=1f):(Float)->Unit {
        var last=-1
        return { value ->
            val percent=(value*100).toInt()
            if(last!=percent) {
                last=percent
                busy=Busy(title,offset+scale*value)
            }
        }
    }
    fun add(uris:List<Uri>) {
        if(uris.isEmpty() || busy!=null || fatal) return
        work("正在导入音频") {
            val failed=mutableListOf<String>()
            val sources=withContext(Dispatchers.IO) {
                uris.mapIndexedNotNull { i,uri ->
                    try {
                        importFile(app,uri,progress("导入音频  ${i+1} / ${uris.size}",i.toFloat()/uris.size,1f/uris.size))
                    } catch(e:CancellationException) { throw e }
                    catch(e:Exception) { failed.add(e.message ?: "第 ${i+1} 个文件无法导入"); null }
                }
            }
            val summary=if(failed.isEmpty()) null else ImportSummary(sources.size,failed.toList())
            if(sources.isEmpty()) {
                importSummary=summary
                return@work
            }
            loadPeaks(sources)
            if(project==null) open(Project(sources.first().name.substringBeforeLast('.').ifBlank { "新工程" }))
            val p=project!!
            val appended=p.append(sources)
            val width=viewport?.room(appended.lanes.size)
            val next=if(p.clips.isEmpty() && width!=null && width>32f)
                appended.copy(zoom=appended.fit(width)) else appended
            change(next,next.clips[p.clips.size].key,"导入 ${sources.size} 段音频")
            importSummary=summary
        }
    }
    fun inspect(out:Output) {
        val p=project!!
        work("扫描混音峰值") {
            val peakValue=withContext(Dispatchers.IO) { Mixer(dir,p,out.rate).use { it.peak(progress("扫描混音峰值")) } }
            if(peakValue==0f) say("当前混音无声，请检查音轨静音或独奏设置")
            else { output=out; peak=peakValue }
        }
    }
    fun export(uri:Uri?) {
        val out=output ?: return
        output=null
        if(uri==null) return
        val p=project!!
        work("正在导出") {
            val name=withContext(Dispatchers.IO) {
                val tmp=File.createTempFile("mix",".tmp",app.cacheDir)
                try {
                    render(dir,p,out,tmp,progress("导出 ${out.kind}",0f,0.94f))
                    busy=Busy("保存到所选位置",0.95f)
                    app.contentResolver.openOutputStream(uri,"wt")?.use { dest ->
                        tmp.inputStream().use { it.copyTo(dest) }
                    } ?: error("无法写入所选位置")
                    displayName(app,uri)
                } finally { tmp.delete() }
            }
            saved=Saved(uri,out,name)
        }
    }

    fun stop() {
        player?.cancel()
        player=null
        playing=false
        loop=null
    }
    fun play(region:LongRange?=null) {
        val p=project ?: return
        if(p.end==0L) return
        stop()
        val begin=region?.first ?: if(p.cursor>=p.end) 0L else p.cursor
        val end=region?.last ?: p.end
        if(end<=begin) return
        loop=region
        playing=true
        player=viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val mask=AudioFormat.CHANNEL_OUT_STEREO
                    val fmt=AudioFormat.ENCODING_PCM_FLOAT
                    val track=AudioTrack.Builder()
                        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setAudioFormat(AudioFormat.Builder().setSampleRate(p.hz).setChannelMask(mask).setEncoding(fmt).build())
                        .setBufferSizeInBytes(max(16384,AudioTrack.getMinBufferSize(p.hz,mask,fmt))).build()
                    try {
                        Mixer(dir,p).use { mixer ->
                            val data=FloatArray(2048)
                            var at=begin
                            track.play()
                            while(isActive) {
                                val n=min(1024L,end-at).toInt()
                                mixer.read(at,n,data)
                                for(i in 0 until n*2) data[i]=data[i].coerceIn(-1f,1f)
                                var written=0
                                while(written<n*2 && isActive) {
                                    val count=track.write(data,written,n*2-written,AudioTrack.WRITE_BLOCKING)
                                    check(count>0) { "播放中断" }
                                    written+=count
                                }
                                at+=n
                                val heard=track.playbackHeadPosition.toLong() and 0xffffffffL
                                val pos=begin+heard%(end-begin)
                                withContext(Dispatchers.Main) { project=p.copy(cursor=pos) }
                                if(at==end) {
                                    if(region!=null) at=begin else {
                                        repeat(100) {
                                            if(track.playbackHeadPosition.toLong()<end-begin) delay(10)
                                        }
                                        break
                                    }
                                }
                            }
                        }
                    } finally { track.pause(); track.flush(); track.release() }
                }
                position(end)
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { say(failure(e,"播放失败，请检查工程音频和输出设备")) }
            finally { if(isActive) { playing=false; loop=null } }
        }
    }
}
