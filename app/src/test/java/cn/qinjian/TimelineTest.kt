package cn.qinjian

import org.junit.Assert.*
import org.junit.Test

class TimelineTest {
    private val src=Source("intro","片头.wav",48000,480000)
    private val empty=Project("剪辑")
    private val single=empty.append(listOf(src))

    @Test fun tracksFollowImportsNotEdits() {
        assertEquals(1,empty.lanes.size)
        assertEquals(1,single.lanes.size)
        val first=single.clips.single()
        val split=single.split(first,240000)
        assertEquals(1,split.lanes.size)
        val q=split.append(List(8){src})
        assertEquals(9,q.lanes.size)
        assertEquals(listOf(0,0)+(1..8),q.clips.map {it.track})
        assertEquals(480000L,q.clips[2].start)
        val last=q.clips.last()
        val muted=q.copy(lanes=q.lanes.dropLast(1)+Lane(mute=true))
        assertFalse(muted.audible(last))
        val removed=muted.remove(last,last.start,last.end,true)
        assertEquals(8,removed.lanes.size)
        assertTrue(removed.lanes.none { it.mute })
        assertEquals(1,single.remove(first,0,first.end,true).lanes.size)
    }
    @Test fun moveDoesNotStretchOrZoom() {
        val c=single.clips.single()
        val moved=single.move(c,960000,0,0)
        assertEquals(1440000L,moved.end)
        assertEquals(c.copy(start=960000),moved.clips.single())
        assertEquals(single.scale(),moved.scale(),0f)
        assertEquals(single.scale(),moved.prepared().scale(),0f)
        assertEquals(single.scale(),moved.append(listOf(src)).scale(),0f)
        val onNew=moved.relocate(moved.clips.single(),1,0)
        assertEquals(2,onNew.lanes.size)
        assertEquals(1,onNew.clips.single().track)
        val split=single.split(c,120000)
        val overlap=split.cross(split.clips.last(),2400)
        assertEquals(2,overlap.lanes.size)
        assertEquals(117600L,overlap.clips.last().start)
    }
    @Test fun loadOldProjectWithoutLosingSettings() {
        val original=single.copy(zoom=0f,lanes=List(4){ Lane() })
        val p=original.prepared()
        assertEquals(1,p.lanes.size)
        assertTrue(p.zoom>0f)
        val withMute=original.copy(lanes=listOf(Lane(),Lane(),Lane(mute=true),Lane()))
        assertTrue(withMute.prepared().lanes[2].mute)
        val last=original.copy(clips=listOf(original.clips.single().copy(track=3))).prepared()
        assertEquals(4,last.lanes.size)
        assertEquals(4,last.append(listOf(src)).clips.last().track)
        assertEquals(1,original.copy(clips=emptyList()).prepared().lanes.size)
    }
}
