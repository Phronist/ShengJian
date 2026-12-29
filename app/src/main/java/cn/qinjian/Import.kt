package cn.qinjian

import android.content.Context
import android.media.*
import android.net.Uri
import android.provider.OpenableColumns
import java.io.*
import java.nio.*
import kotlin.math.*

const val BIN = 64

internal class DamagedAudio : IOException("工程音频缺失或不完整，请重新导入原文件")

// A valid waveform cache only describes an earlier snapshot of the source.
internal fun Source.audioFile(dir:File):File {
    val pcm=File(dir,"$key.pcm")
    if(!pcm.isFile || frames<=0 || frames>Long.MAX_VALUE/8 || pcm.length()!=frames*8) throw DamagedAudio()
    return pcm
}

class Peaks(val fine: ByteArray) {
    private val coarse = ByteArray((fine.size+63)/64) { i ->
        var v = 0
        for (j in i*64 until min(fine.size,i*64+64)) v = max(v,fine[j].toInt() and 255)
        v.toByte()
    }
    fun amplitude(start: Int, stop: Int): Float {
        var i = max(start,0)
        val end = min(fine.size, max(i+1,stop))
        var peak = 0
        while (i<end) {
            if (i%64==0 && i+64<=end) {
                peak=max(peak,coarse[i/64].toInt() and 255)
                i+=64
            } else {
                peak=max(peak,fine[i].toInt() and 255)
                i++
            }
        }
        return peak/255f
    }
}

private fun peakByte(value:Float)=(value.coerceIn(0f,1f)*255).roundToInt()

// The waveform is a disposable cache. Rebuild from the project's own PCM in
// bounded chunks without modifying that audio or needing the original URI.
internal fun readPeaks(dir:File,source:Source):Peaks {
    val cache=File(dir,source.key+".peak")
    val bins=(source.frames+BIN-1)/BIN
    if(bins !in 1..Int.MAX_VALUE.toLong()) throw IOException("波形长度异常")
    val pcm=source.audioFile(dir)
    if(cache.isFile && cache.length()==bins) return Peaks(cache.readBytes())
    val result=ByteArray(bins.toInt())
    val buf=ByteBuffer.allocate(BIN*8*128).order(ByteOrder.LITTLE_ENDIAN)
    DataInputStream(pcm.inputStream()).use { input ->
        var remaining=source.frames
        var index=0
        while(remaining>0) {
            val n=min(remaining,buf.capacity()/8L).toInt()
            input.readFully(buf.array(),0,n*8)
            buf.clear().limit(n*8)
            while(buf.hasRemaining()) {
                var peak=0f
                repeat(min(BIN*2,buf.remaining()/4)) {
                    val v=abs(buf.float)
                    if(v.isFinite()) peak=max(peak,v)
                }
                result[index++]=peakByte(peak).toByte()
            }
            remaining-=n
        }
    }
    try { cache.writeBytes(result) } catch(_:IOException) {
        // A full disk should not prevent viewing the reconstructed waveform.
    }
    return Peaks(result)
}

class PcmWriter(private val dir: File, private val key: String): Closeable {
    private val file = FileOutputStream(File(dir,"$key.pcm"))
    private val peaks = try { BufferedOutputStream(FileOutputStream(File(dir,"$key.peak"))) }
        catch(e:Exception) { file.close(); throw e }
    private val bytes = ByteBuffer.allocate(65536).order(ByteOrder.LITTLE_ENDIAN)
    private var peak = 0f
    var frames = 0L
        private set
    var hz = 0
        private set

    private fun flush() {
        file.write(bytes.array(),0,bytes.position())
        bytes.clear()
    }
    private fun point() {
        peaks.write(peakByte(peak))
        peak=0f
    }
    fun put(b: ByteBuffer, channels: Int, rate: Int, bits: Int, floating: Boolean) {
        require(channels in 1..2 && rate in 8000..384000 && bits in listOf(8,16,24,32) && (!floating || bits==32)) { "仅支持单声道或双声道 PCM" }
        check(hz==0 || hz==rate) { "音频采样率中途改变" }
        hz=rate
        b.order(ByteOrder.LITTLE_ENDIAN)
        fun sample(): Float = when {
            floating -> b.float.let { if (it.isFinite()) it.coerceIn(-16f,16f) else 0f }
            bits==16 -> b.short/32768f
            bits==24 -> ((b.short.toInt() and 65535) or (b.get().toInt() shl 16))/8388608f
            bits==32 -> b.int/2147483648f
            else -> ((b.get().toInt() and 255)-128)/128f
        }
        while(b.remaining()>=channels*bits/8) {
            val left = sample()
            val right = if (channels==1) left else sample()
            bytes.putFloat(left).putFloat(right)
            if (!bytes.hasRemaining()) flush()
            peak = max(peak,max(abs(left),abs(right)))
            if (++frames % BIN == 0L) point()
        }
    }
    override fun close() {
        try {
            if (frames % BIN != 0L) point()
            flush()
        } finally {
            try { file.close() } finally { peaks.close() }
        }
    }
}

// Read high-resolution PCM directly to avoid Android decoders reducing 24-bit WAV to 16 bits.
fun readWave(input: InputStream, writer: PcmWriter, progress: (Float)->Unit): Boolean {
    val d = DataInputStream(input.buffered())
    if (d.readInt()!=0x52494646) return false
    d.readInt()
    if (d.readInt()!=0x57415645) return false
    var bits=0
    var channels=0
    var hz=0
    var code=0
    while (true) {
        val tag=d.readInt()
        val size=Integer.reverseBytes(d.readInt()).toLong() and 0xffffffffL
        if (tag==0x666d7420) {
            if (size !in 16..65536) return false
            val fmt=ByteArray(size.toInt())
            d.readFully(fmt)
            val b=ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
            code=if (b.getShort(0).toInt()==-2 && size>=40) b.getShort(24).toInt() else b.short.toInt()
            channels=b.getShort(2).toInt()
            hz=b.getInt(4)
            bits=b.getShort(14).toInt()
            if (code!=1 && code!=3) return false
        } else if (tag==0x64617461) {
            if (code==0 || channels !in 1..2 || bits !in listOf(8,16,24,32)) return false
            val frameBytes=channels*(bits/8)
            require(size%frameBytes==0L) { "WAV 末尾缺少音频数据" }
            val bytes=ByteArray(8192*frameBytes)
            var left=size
            while(left>0) {
                val n=min(left,bytes.size.toLong()).toInt()
                d.readFully(bytes,0,n)
                writer.put(ByteBuffer.wrap(bytes,0,n),channels,hz,bits,code==3)
                left-=n
                progress(1f-left.toFloat()/size)
            }
            return true
        } else {
            var remaining=size
            while(remaining>0) {
                val skipped=d.skip(remaining)
                if(skipped>0) remaining-=skipped else {
                    // Streaming document providers need not implement skip().
                    d.readByte()
                    remaining--
                }
            }
        }
        if (size%2!=0L) d.readByte()
    }
}

private fun decodeCompressed(ctx: Context, uri: Uri, writer: PcmWriter, progress: (Float)->Unit) {
    val extractor=MediaExtractor()
    try {
        extractor.setDataSource(ctx,uri,null)
        val index=(0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true
        } ?: error("没有可读的音频")
        extractor.selectTrack(index)
        val fmt=extractor.getTrackFormat(index)
        val total=fmt.getLong(MediaFormat.KEY_DURATION,0L)
        val codec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        try {
            codec.configure(fmt,null,null,0)
            codec.start()
            val info=MediaCodec.BufferInfo()
            var ended=false
            var idle=0
            while(true) {
                if (!ended) {
                    val i=codec.dequeueInputBuffer(5000)
                    if (i>=0) {
                        val n=extractor.readSampleData(codec.getInputBuffer(i)!!,0)
                        if (n<0) {
                            codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            ended=true
                        } else {
                            codec.queueInputBuffer(i,0,n,extractor.sampleTime,0)
                            extractor.advance()
                        }
                        idle=0
                    }
                }
                val out=codec.dequeueOutputBuffer(info,5000)
                if (out>=0) {
                    if (info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0) {
                        val b=codec.getOutputBuffer(out)!!
                        val f=codec.getOutputFormat(out)
                        val encoding=f.getInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
                        val bits=when(encoding) {
                            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 32
                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                            AudioFormat.ENCODING_PCM_8BIT -> 8
                            else -> 16
                        }
                        writer.put(b,f.getInteger(MediaFormat.KEY_CHANNEL_COUNT),f.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                            bits,encoding==AudioFormat.ENCODING_PCM_FLOAT)
                        progress(if (total>0) (info.presentationTimeUs.toFloat()/total).coerceIn(0f,1f) else 0f)
                    }
                    codec.releaseOutputBuffer(out,false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0) break
                    idle=0
                }
                check(++idle<1500) { "解码超时" }
            }
        } finally { codec.release() }
    } finally { extractor.release() }
}

internal fun displayName(ctx:Context,uri:Uri):String? {
    if(uri.scheme=="file") return uri.lastPathSegment?.takeIf { it.isNotBlank() }
    // A provider can allow reading while omitting display-name metadata.
    return try {
        ctx.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use {
            val column=it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if(column>=0 && it.moveToFirst()) it.getString(column) else null
        }
    } catch(_:RuntimeException) { null }?.takeIf { it.isNotBlank() }
}

fun importFile(ctx: Context, uri: Uri, progress: (Float)->Unit): Source {
    val key=id()
    val dir=ctx.filesDir
    val name=displayName(ctx,uri) ?: "音频"
    try {
        return PcmWriter(dir,key).use { writer ->
            val wave=ctx.contentResolver.openInputStream(uri)?.use { readWave(it,writer,progress) } == true
            if (!wave) decodeCompressed(ctx,uri,writer,progress)
            check(writer.frames>0) { "录音为空" }
            Source(key,name,writer.hz,writer.frames)
        }
    } catch (e: Exception) {
        File(dir,"$key.pcm").delete()
        File(dir,"$key.peak").delete()
        val reason=when(e) {
            is java.util.concurrent.CancellationException -> throw e
            is EOFException -> "文件为空或数据不完整"
            is FileNotFoundException -> "找不到文件，请重新选择"
            is SecurityException -> "无法读取，请重新授权"
            is IOException -> "读写失败，请检查文件和剩余空间"
            else -> e.message ?: "文件损坏或格式不支持"
        }
        throw IllegalArgumentException("$name · $reason",e)
    }
}
