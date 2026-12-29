package cn.qinjian

import com.google.gson.Gson
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class WorkflowTest {
    @Test fun tenIndependentTracks() {
        val dir=Files.createTempDirectory("ten").toFile()
        try {
            val sources=List(10) { Source(id(),"音频 $it.wav",48000,48000L*180) }
            // Sparse files give this case the same seek offsets as 30 minutes of decoded stereo audio.
            sources.forEach { s ->
                RandomAccessFile(File(dir,s.key+".pcm"),"rw").use { f ->
                    f.setLength(s.frames*8)
                    f.seek((s.frames-1)*8)
                    f.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putFloat(.25f).putFloat(-.25f).array())
                }
            }
            val p=Project("长工程").append(sources)
            assertEquals(48000L*1800,p.end)
            assertEquals((0..9).toSet(),p.clips.map {it.track}.toSet())
            val data=FloatArray(BLOCK*2)
            Mixer(dir,p).use { mixer ->
                for(c in p.clips) {
                    mixer.read(c.end-BLOCK,BLOCK,data)
                    assertEquals(.25f,data[data.size-2],0f)
                }
            }
            val ten=p.copy(clips=p.clips.map { it.copy(start=0) })
            Mixer(dir,ten).use { it.read(ten.end-1,1,data) }
            assertEquals(2.5f,data[0],0f)
            assertEquals(-2.5f,data[1],0f)
            val saved=p.copy(cursor=12345789L,zoom=123.5f,snap=false)
            assertEquals(saved,Gson().fromJson(Gson().toJson(saved),Project::class.java))
        } finally {dir.deleteRecursively()}
    }
    @Test fun splitPreservesFade() {
        val s=Source(id(),"片段",44100,441000)
        val p=Project("试听").append(listOf(s))
        val c=p.clips.single().copy(rise=5000,fall=8000)
        val parts=p.split(c,3888).clips
        assertEquals(2,parts.size)
        parts.forEach { part ->
            for(i in 0 until part.size step 61) {
                assertEquals(c.envelope((part.start+i).toDouble()),part.envelope((part.offset+i).toDouble()),1e-10)
            }
        }
    }
    @Test fun sixteenBitMonoAndPeaks() {
        val dir=Files.createTempDirectory("mono").toFile()
        try {
            val b=ByteBuffer.allocate(258).order(ByteOrder.LITTLE_ENDIAN)
            repeat(129) { b.putShort(if(it==65) Short.MIN_VALUE else 0) }
            b.flip()
            PcmWriter(dir,"mono").use { it.put(b,1,44100,16,false) }
            val peaks=Peaks(File(dir,"mono.peak").readBytes())
            assertEquals(0f,peaks.amplitude(0,1),0f)
            assertEquals(1f,peaks.amplitude(1,2),0f)
            assertEquals(0f,peaks.amplitude(2,3),0f)
            val p=Project("单声道").append(listOf(Source("mono","sample",44100,129)))
            val data=FloatArray(2)
            Mixer(dir,p).use { it.read(65,1,data) }
            assertArrayEquals(floatArrayOf(-1f,-1f),data,0f)
        } finally {dir.deleteRecursively()}
    }
}
