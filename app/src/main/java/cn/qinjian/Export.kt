package cn.qinjian

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import de.sciss.jump3r.mp3.*
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import java.io.*
import java.nio.*
import kotlin.math.*

enum class Kind(val mime: String, val quality: String) {
    WAV("audio/wav","24 bit PCM"), M4A("audio/mp4","AAC 256 kbps"), MP3("audio/mpeg","320 kbps")
}
data class Output(val name: String, val rate: Int, val kind: Kind, val gain: Float=1f) {
    val filename get():String {
        val ext="."+kind.name.lowercase()
        val clean=name.trim().replace('/','_').replace('\\','_')
        val stem=if(clean.endsWith(ext,ignoreCase=true)) clean.dropLast(ext.length) else clean
        return stem.trim().ifBlank { "混音" }+ext
    }
}

private interface Sink: Closeable {
    fun put(data: FloatArray, n: Int)
    fun finish() {}
}

private class Wave(private val file: OutputStream, rate: Int, frames: Long): Sink {
    private val buf=ByteArray(BLOCK*6)
    init {
        require(frames*6<0xffffffffL-36) { "WAV 超过 4 GB，请缩短工程" }
        val size=(frames*6).toInt()
        val h=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(size+36).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(2).putInt(rate).putInt(rate*6).putShort(6).putShort(24)
            .put("data".toByteArray()).putInt(size)
        file.write(h.array())
    }
    override fun put(data: FloatArray, n: Int) {
        for (i in 0 until n*2) {
            val v=(data[i]*8388608).roundToInt().coerceIn(-8388608,8388607)
            buf[i*3]=v.toByte()
            buf[i*3+1]=(v shr 8).toByte()
            buf[i*3+2]=(v shr 16).toByte()
        }
        file.write(buf,0,n*6)
    }
    override fun close() = file.close()
}

// Jump3r's core LAME API does not require javax.sound, which isn't available on Android.
private class Mp3(target: File, rate: Int): Sink {
    private val file: RandomAccessFile
    private val tag=VBRTag()
    private val lame=Lame()
    private val flags:LameGlobalFlags
    private val left=IntArray(BLOCK)
    private val right=IntArray(BLOCK)
    private val encoded=ByteArray(16384)
    init {
        val ga=GainAnalysis()
        val bs=BitStream()
        val presets=Presets()
        val qp=QuantizePVT()
        val q=Quantize()
        val version=Version()
        val id3=ID3Tag()
        val rv=Reservoir()
        val tk=Takehiro()
        val mpg=MPGLib()
        val api=Interface()
        val common=Common()
        lame.setModules(ga,bs,presets,qp,q,tag,version,id3,mpg)
        bs.setModules(ga,mpg,version,tag)
        id3.setModules(bs,version)
        presets.setModules(lame)
        q.setModules(bs,rv,qp,tk)
        qp.setModules(tk,rv,lame.enc.psy)
        rv.setModules(bs)
        tk.setModules(qp)
        tag.setModules(lame,bs,version)
        mpg.setModules(api,common)
        api.setModules(tag,common)
        flags=lame.lame_init()
        flags.num_channels=2
        flags.in_samplerate=rate
        flags.out_samplerate=rate
        flags.brate=320
        flags.quality=2
        flags.bWriteVbrTag=true
        flags.write_id3tag_automatic=false
        id3.id3tag_init(flags)
        try {
            check(lame.lame_init_params(flags)==0 && flags.bWriteVbrTag) { "MP3 编码器初始化失败" }
            file=RandomAccessFile(target,"rw")
        } catch(e:Exception) {
            lame.lame_close(flags)
            throw e
        }
    }
    private fun write(n: Int) {
        check(n>=0) { "MP3 编码失败" }
        file.write(encoded,0,n)
    }
    override fun put(data: FloatArray, n: Int) {
        for (i in 0 until n) {
            left[i]=(data[i*2]*2147483648f).toInt()
            right[i]=(data[i*2+1]*2147483648f).toInt()
        }
        write(lame.lame_encode_buffer_int(flags,left,right,n,encoded,0,encoded.size))
    }
    override fun finish() {
        write(lame.lame_encode_flush(flags,encoded,0,encoded.size))
        // Jump3r reserved frame zero. Fill its Info tag only after the padding is known.
        val end=file.filePointer
        val bytes=tag.getLameTagFrame(flags,encoded)
        check(bytes in 1..encoded.size && bytes<end) { "无法写入 MP3 时长信息" }
        file.setLength(end)
        file.seek(0)
        write(bytes)
    }
    override fun close() {
        try { lame.lame_close(flags) } finally { file.close() }
    }
}

private class Aac(file: File, private val rate: Int): Sink {
    private val codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val mux=try { MediaMuxer(file.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) }
        catch(e:Exception) { codec.release(); throw e }
    private val info=MediaCodec.BufferInfo()
    private var track=-1
    private var frames=0L
    init {
        val fmt=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,rate,2)
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        fmt.setInteger(MediaFormat.KEY_BIT_RATE,256000)
        try {
            codec.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
        } catch(e: Exception) { close(); throw e }
    }
    private fun drain(wait: Boolean=false): Boolean {
        var idle=0
        while(true) {
            when(val i=codec.dequeueOutputBuffer(info,if(wait) 10000L else 0L)) {
                MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!wait) return false
                    check(++idle<1000) { "AAC 写入超时" }
                }
                MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track=mux.addTrack(codec.outputFormat)
                    mux.start()
                }
                else -> if(i>=0) {
                    if (info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0)
                        mux.writeSampleData(track,codec.getOutputBuffer(i)!!,info)
                    codec.releaseOutputBuffer(i,false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0) return true
                }
            }
        }
    }
    private fun available(): Int {
        repeat(1000) {
            drain()
            val i=codec.dequeueInputBuffer(10000)
            if(i>=0) return i
        }
        error("AAC 编码超时")
    }
    override fun put(data: FloatArray,n: Int) {
        var done=0
        while(done<n) {
            val i=available()
            val input=codec.getInputBuffer(i)!!.order(ByteOrder.LITTLE_ENDIAN)
            val count=min(input.remaining()/4,n-done)
            check(count>0)
            for (k in done*2 until (done+count)*2)
                input.putShort((data[k]*32768).roundToInt().coerceIn(-32768,32767).toShort())
            codec.queueInputBuffer(i,0,count*4,frames*1000000/rate,0)
            done+=count
            frames+=count
        }
    }
    override fun finish() {
        // Some Android AAC encoders emit only complete frames and retain up to
        // two frames of lookahead at EOS. Flush the tail before signalling EOS.
        val silence=FloatArray(2*BLOCK)
        val partial=(frames%1024).toInt()
        if(partial!=0) put(silence,1024-partial)
        put(silence,BLOCK)
        codec.queueInputBuffer(available(),0,0,frames*1000000/rate,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        drain(true)
        mux.stop()
    }
    override fun close() {
        try { codec.release() } finally { mux.release() }
    }
}

fun render(dir: File, p: Project, out: Output, file: File, progress: (Float)->Unit) {
    Mixer(dir,p,out.rate).use { mixer ->
        val sink: Sink=when(out.kind) {
            Kind.WAV -> {
                val output=file.outputStream().buffered()
                try { Wave(output,out.rate,mixer.length) }
                catch(e:Exception) { output.close(); throw e }
            }
            Kind.MP3 -> Mp3(file,out.rate)
            Kind.M4A -> Aac(file,out.rate)
        }
        sink.use {
            mixer.stream { at,data,n ->
                for(i in 0 until n*2) data[i]=(data[i]*out.gain).coerceIn(-1f,1f)
                it.put(data,n)
                progress((at+n).toFloat()/mixer.length)
            }
            it.finish()
        }
    }
}
