package cn.qinjian

import java.io.*
import java.nio.*
import kotlin.math.*

const val BLOCK = 2048
private const val RADIUS = 16

// Windowed sinc, tabulated for fractional positions. The equal-rate path bypasses it.
private class Filter(input: Int, output: Int) {
    val table = Array(1024) { phase ->
        val scale = min(1.0,output.toDouble()/input)
        val weights = FloatArray(2*RADIUS) { i ->
            val x = i-RADIUS+1-phase/1024.0
            val sinc = if (x==0.0) scale else sin(PI*x*scale)/(PI*x)
            (sinc*(0.5+0.5*cos(PI*x/RADIUS))).toFloat()
        }
        val sum = weights.sum()
        for (i in weights.indices) weights[i] /= sum
        weights
    }
}

class Mixer(private val dir: File, private val p: Project, val rate: Int = p.hz): Closeable {
    val length = (p.end.toDouble()*rate/p.hz).roundToLong()
    private val soloed = p.lanes.any { it.solo }
    private val clips = p.clips.filter { p.audible(it,soloed) }
    // Filter taps may cross an unedited split, never a removed source interval.
    // Group only audible clips with the same source-to-timeline alignment.
    private val bounds = buildMap<String,LongRange> {
        val converted=clips.filter { it.src.hz!=rate || rate!=p.hz }
        for (group in converted.groupBy { Triple(it.src.key,it.track,it.offset-it.start) }.values) {
            val ordered=group.sortedBy { it.offset }
            val src=ordered.first().src
            fun boundary(frame:Long)=(frame*src.hz+p.hz-1)/p.hz
            val full=(src.frames.toDouble()*p.hz/src.hz).roundToLong()
            var a=0
            while (a<ordered.size) {
                var b=a+1
                var end=ordered[a].offset+ordered[a].size
                while (b<ordered.size && ordered[b].offset<=end) {
                    end=max(end,ordered[b].offset+ordered[b].size)
                    b++
                }
                val limit=if(end>=full) src.frames else boundary(end)
                val window=boundary(ordered[a].offset) until limit
                for(i in a until b) put(ordered[i].key,window)
                a=b
            }
        }
    }
    private val files = mutableMapOf<String, RandomAccessFile>()
    private val filters = mutableMapOf<Int, Filter>()
    private var buffer = ByteBuffer.allocate(0)
    private var samples = FloatArray(0)
    override fun close() = files.values.forEach { it.close() }

    fun read(at: Long, n: Int, out: FloatArray) {
        require(n in 1..BLOCK)
        out.fill(0f,0,n*2)
        for (c in clips) {
            val from = max(at, (c.start*rate+p.hz-1)/p.hz)
            val to = min(at+n, (c.end*rate+p.hz-1)/p.hz)
            if (from >= to) continue
            val src = c.src
            val channel = files.getOrPut(src.key) { RandomAccessFile(src.audioFile(dir),"r") }.channel
            // Keep a rational phase so a different block size or split cannot
            // round the same output sample into a different filter bin.
            val time=from*p.hz + (c.offset-c.start)*rate
            val pos=time.toDouble()/rate
            val direct = src.hz == rate && rate == p.hz
            val filter = if (direct) null else filters.getOrPut(src.hz) { Filter(src.hz,rate) }
            val period=p.hz.toLong()*rate
            val step=src.hz.toLong()*p.hz
            val whole=time/rate*src.hz
            val fraction=whole%p.hz*rate + time%rate*src.hz
            val base=whole/p.hz + fraction/period
            var phase=fraction%period
            val window=bounds[c.key]
            val first=if(direct) base else max(window!!.first,base-RADIUS)
            val last=if(direct) min(src.frames,base+(to-from)) else
                min(window!!.last+1,base+(phase+(to-from-1)*step)/period+RADIUS+1)
            val count = (last-first).toInt()*2
            if (count<=0) continue
            if (samples.size < count) {
                samples = FloatArray(count+512)
                buffer = ByteBuffer.allocateDirect(samples.size*4).order(ByteOrder.LITTLE_ENDIAN)
            }
            buffer.clear().limit(count*4)
            channel.position(first*8)
            while(buffer.hasRemaining()) if(channel.read(buffer)<=0) throw DamagedAudio()
            buffer.flip()
            buffer.asFloatBuffer().get(samples,0,count)
            if(direct && c.db==0f && c.rise==0L && c.fall==0L) {
                // Preserve addition order for overlapping tracks. No fractional lookup for 1:1 PCM.
                val start=((from-at)*2).toInt()
                for(i in 0 until count) out[start+i]+=samples[i]
                continue
            }
            val gain = 10.0.pow(c.db/20.0)
            var frame=(base-first).toInt()
            for (i in 0 until (to-from).toInt()) {
                var l = 0f
                var r = 0f
                if (filter == null) {
                    l = samples[frame*2]
                    r = samples[frame*2+1]
                    frame++
                } else {
                    val weights = filter.table[(phase*1024/period).toInt()]
                    val current=frame
                    phase+=step
                    frame+=(phase/period).toInt()
                    phase%=period
                    for (j in weights.indices) {
                        val k = (current+j-RADIUS+1)*2
                        if (k in 0 until count) {
                            l += samples[k]*weights[j]
                            r += samples[k+1]*weights[j]
                        }
                    }
                }
                val volume = (gain*c.envelope(pos+i.toDouble()*p.hz/rate)).toFloat()
                val k = ((from-at).toInt()+i)*2
                out[k] += l*volume
                out[k+1] += r*volume
            }
        }
    }
    fun stream(block: (Long,FloatArray,Int)->Unit) {
        val data = FloatArray(BLOCK*2)
        var at = 0L
        while(at < length) {
            val n = min(BLOCK.toLong(),length-at).toInt()
            read(at,n,data)
            block(at,data,n)
            at += n
        }
    }
    fun peak(progress: (Float)->Unit): Float {
        var high = 0f
        stream { at,data,n ->
            for (i in 0 until n*2) high = max(high,abs(data[i]))
            progress((at+n).toFloat()/length)
        }
        return high
    }
}
