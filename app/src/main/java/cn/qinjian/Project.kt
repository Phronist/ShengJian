package cn.qinjian

import java.util.UUID
import java.util.Locale
import kotlin.math.*

fun id() = UUID.randomUUID().toString()
data class Source(val key: String, val name: String, val hz: Int, val frames: Long)
data class Lane(val mute: Boolean = false, val solo: Boolean = false)

// All timeline coordinates (including source offsets) use project frames.
// Fade anchors stay in source coordinates so splitting a fade is transparent.
data class Clip(
    val src: Source, val track: Int, val start: Long, val size: Long,
    val offset: Long = 0, val db: Float = 0f, val key: String = id(),
    val rise: Long = 0, val fall: Long = 0, val riseAt: Long = 0, val fallAt: Long = size
) {
    val end get() = start + size
    fun slice(a: Long, b: Long): Clip {
        require(a >= start && b <= end && a < b)
        return copy(start = a, offset = offset + a - start, size = b - a)
    }
    // A split can start midway through a fade. Only re-anchor the edited side.
    fun withFades(inFrames:Long,outFrames:Long):Clip {
        require(inFrames in 0..size && outFrames in 0..size)
        val changeIn=inFrames!=min(rise,size)
        val changeOut=outFrames!=min(fall,size)
        if(!changeIn && !changeOut) return this
        return copy(rise=if(changeIn) inFrames else rise, riseAt=if(changeIn) offset else riseAt,
            fall=if(changeOut) outFrames else fall, fallAt=if(changeOut) offset+size else fallAt)
    }
    fun envelope(pos: Double): Double {
        val up = if (rise == 0L) 1.0 else ((pos-riseAt)/rise).coerceIn(0.0,1.0)
        val down = if (fall == 0L) 1.0 else ((fallAt-pos)/fall).coerceIn(0.0,1.0)
        return up * down
    }
}

data class Project(
    val name: String, val key: String = id(), val hz: Int = 48000,
    val clips: List<Clip> = emptyList(), val lanes: List<Lane> = listOf(Lane()),
    val cursor: Long = 0, val zoom: Float = 0f, val snap: Boolean = true,
    val modified: Long = System.currentTimeMillis()
) {
    val end get() = clips.maxOfOrNull { it.end } ?: 0L
    fun audible(c: Clip, soloed: Boolean = lanes.any { it.solo }) =
        !lanes[c.track].mute && (lanes[c.track].solo || !soloed)

    // 1.0 stored zoom=0 for auto-fit. Resolve it once, never from a drag preview.
    fun scale() = if (zoom>0f) zoom else (164f/max(1f,end.toFloat()/hz)).coerceIn(.05f,40f)
    fun prepared(): Project {
        if (clips.isEmpty()) return copy(lanes=listOf(Lane()),zoom=0f)
        val last=max(clips.maxOf { it.track },lanes.indexOfLast { it.mute || it.solo })
        return copy(lanes=lanes.take(last+1),zoom=scale())
    }
    fun withLane(index: Int): Project {
        require(index in 0..lanes.size)
        return if (index==lanes.size) copy(lanes=lanes+Lane()) else this
    }
    fun relocate(c: Clip, lane: Int, time: Long) =
        withLane(lane).replace(c.copy(track=lane,start=time.coerceAtLeast(0)))

    fun ms(value: Number) = (value.toDouble()*hz/1000).roundToLong()
    fun stamp(frame: Long, digits: Boolean = true): String {
        val m = (frame*1000.0/hz).roundToLong()
        return String.format(Locale.US,"%02d:%02d", m/60000, m/1000%60) +
            if (digits) String.format(Locale.US,".%03d", m%1000) else ""
    }
    fun replace(vararg parts: Clip):Project {
        if(parts.size==1 && parts[0] in clips) return this
        return copy(clips = clips.filter { old -> parts.none { it.key == old.key } } + parts)
    }
    fun append(sources: List<Source>): Project {
        if (sources.isEmpty()) return this
        val rate = if (clips.isEmpty()) sources.first().hz.takeIf { it == 44100 || it == 48000 } ?: 48000 else hz
        val first = if (clips.isEmpty()) 0 else lanes.size
        var at = end
        val extra = sources.mapIndexed { i, s ->
            Clip(s, first + i, at, max(1L,(s.frames.toDouble()*rate/s.hz).roundToLong()))
                .also { at = it.end }
        }
        val updated=copy(hz=rate, clips=clips+extra, cursor=end,
            lanes=lanes.take(first)+List(sources.size) { Lane() })
        return updated.copy(zoom=if (clips.isEmpty()) updated.copy(zoom=0f).scale() else scale())
    }
    fun split(c: Clip, at: Long) = replace(c.slice(c.start,at), c.slice(at,c.end).copy(key=id()))
    fun remove(c: Clip, a: Long, b: Long, ripple: Boolean): Project {
        require(a >= c.start && b <= c.end && a < b)
        val rest = clips.filter { it.key != c.key }.map {
            if (ripple && it.start >= b) it.copy(start=it.start-(b-a)) else it
        }
        val left = if (a > c.start) c.slice(c.start,a) else null
        val right = if (b < c.end) c.slice(b,c.end).copy(start=if (ripple) a else b, key=id()) else null
        val remaining=rest+listOfNotNull(left,right)
        if (remaining.isEmpty()) return copy(clips=emptyList(),lanes=listOf(Lane()),cursor=0,zoom=0f)
        if (remaining.none { it.track==c.track }) {
            val shifted=remaining.map { if (it.track>c.track) it.copy(track=it.track-1) else it }
            return copy(clips=shifted,lanes=lanes.filterIndexed { i,_ -> i!=c.track },cursor=a)
        }
        return copy(clips=remaining,cursor=a)
    }
    fun move(c: Clip, at: Long, lane: Int, tolerance: Long): Project {
        if (lane==c.track && at==c.start) return this
        val anchors = clips.filter { it.key != c.key }.flatMap { listOf(it.end, it.start-c.size) }
        val closest = anchors.minByOrNull { abs(it-at) }
        val time = if (snap && closest != null && abs(closest-at)<=tolerance) closest else at
        val target=lane.coerceIn(lanes.indices)
        if (target==c.track && time.coerceAtLeast(0)==c.start) return this
        return relocate(c,target,time)
    }
    fun previous(c: Clip) = clips.filter { it.key != c.key && it.start <= c.start }
        .minByOrNull { abs(it.end-c.start) }
    fun cross(c: Clip, duration: Long): Project {
        val prev = requireNotNull(previous(c))
        require(duration in 1..min(c.size,prev.size))
        val target=if (prev.track==c.track) lanes.size else c.track
        return withLane(target).replace(prev.copy(fall=duration, fallAt=prev.offset+prev.size),
            c.copy(start=prev.end-duration, rise=duration, riseAt=c.offset,
                track=target))
    }
}
