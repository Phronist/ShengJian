package cn.qinjian

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class CacheAndFadeTest {
    @Test fun missingAndShortCacheMatchOriginalIncludingFinalBin() {
        val dir=Files.createTempDirectory("cache").toFile()
        try {
            val src=Source("test","录音.wav",48000,8192+65)
            val pcm=ByteBuffer.allocate(src.frames.toInt()*8).order(ByteOrder.LITTLE_ENDIAN)
            repeat(src.frames.toInt()) { pcm.putFloat((it%100)/100f).putFloat(if(it==8256) -1f else -.1f) }
            pcm.flip()
            PcmWriter(dir,src.key).use { it.put(pcm,2,48000,32,true) }
            val cache=File(dir,"test.peak")
            val original=cache.readBytes()
            assertTrue(cache.delete())
            assertArrayEquals(original,readPeaks(dir,src).fine)
            assertArrayEquals(original,cache.readBytes())
            cache.writeBytes(byteArrayOf(0))
            assertArrayEquals(original,readPeaks(dir,src).fine)
            assertArrayEquals(pcm.array(),File(dir,"test.pcm").readBytes())
        } finally { dir.deleteRecursively() }
    }

    @Test fun validCacheCannotMaskDamagedAudio() {
        val dir=Files.createTempDirectory("missing").toFile()
        try {
            val src=Source("clip","录音.wav",48000,4)
            val project=Project("测试").append(listOf(src))
            val file=File(dir,"clip.pcm")
            File(dir,"clip.peak").writeBytes(byteArrayOf(1))
            repeat(2) { n ->
                if(n==1) file.writeBytes(ByteArray(16))
                assertThrows(java.io.IOException::class.java) { readPeaks(dir,src) }
                val error=assertThrows(java.io.IOException::class.java) {
                    Mixer(dir,project,48000).use { it.peak {} }
                }
                assertFalse(error.message.orEmpty().contains(dir.path))
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun shortProjectsNeverLookEmpty() {
        fun label(frames:Long)=Project("示例").append(listOf(Source("a","a.wav",48000,frames))).durationLabel()
        assertEquals("00:00",Project("空").durationLabel())
        assertEquals("不足 1 毫秒",label(1))
        assertEquals("00:00.500",label(24000))
        assertEquals("00:01",label(48000))
    }

    @Test fun noOpAndOneSidedEditKeepOriginalFadeOnSplit() {
        val p=Project("渐变").append(listOf(Source("a","a.wav",48000,48000)))
        val clip=p.clips.single().copy(rise=36000,fall=1200)
        val parts=p.split(clip,24000)
        val right=parts.clips.last()
        val unchanged=right.withFades(24000,1200)
        assertEquals(right,unchanged)
        val changed=right.withFades(24000,2000)
        assertEquals(clip.envelope(24000.0),changed.envelope(24000.0),0.0)
        assertEquals(2000L,changed.fall)
        val left=parts.clips.first()
        assertSame(parts,parts.replace(left))
        assertEquals(clip.fallAt,left.withFades(1000,1200).fallAt)
    }
}
