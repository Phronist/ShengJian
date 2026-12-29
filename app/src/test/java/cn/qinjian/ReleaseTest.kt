package cn.qinjian

import java.io.*
import java.nio.*
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class ReleaseTest {
    private fun fixture(block:(File)->Unit) {
        val dir=Files.createTempDirectory("release").toFile()
        try { block(dir) } finally { dir.deleteRecursively() }
    }

    @Test fun gaplessMarkers() = fixture { dir ->
        for(rate in listOf(44100,48000)) {
            val frames=2*rate
            val pcm=ByteBuffer.allocate(frames*8).order(ByteOrder.LITTLE_ENDIAN)
            for(frame in listOf(130,frames-131)) {
                pcm.putFloat(frame*8,.625f)
                pcm.putFloat(frame*8+4,.625f)
            }
            File(dir,"ticks.pcm").writeBytes(pcm.array())
            val p=Project("定位").append(listOf(Source("ticks","ticks",rate,frames.toLong())))
            val out=Output("ticks-$rate.MP3",rate,Kind.MP3)
            assertEquals("ticks-$rate.mp3",out.filename)
            val folder=File("build/checkAudio").apply { mkdirs() }
            val file=File(folder,out.filename)
            // Exercise replacement of a longer file and verify the CBR information frame.
            file.writeBytes(ByteArray(96000))
            render(dir,p,out,file){}
            val bytes=file.readBytes()
            assertEquals("Info",String(bytes,36,4,Charsets.US_ASCII))
            assertTrue(bytes.size in 81000..84000)
            val header=ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val delayPad=header.getInt(176) and 0xffffff
            assertEquals(frames,header.getInt(44)*1152-(delayPad shr 12)-(delayPad and 4095))
        }
    }

    @Test fun exactMixAcrossBoundaries() = fixture { dir ->
        val n=5000
        val values=FloatArray(2*n) { (it%53-26)/100f }
        val data=ByteBuffer.allocate(n*8).order(ByteOrder.LITTLE_ENDIAN)
        data.asFloatBuffer().put(values)
        File(dir,"wave.pcm").writeBytes(data.array())
        val src=Source("wave","a.wav",48000,n.toLong())
        val clip=Clip(src,0,51,4000,121)
        val p=Project("位置",clips=listOf(clip,clip.copy(start=1760,size=2211,offset=169,key=id())))
        Mixer(dir,p).use { m ->
            for(start in listOf(0,43,1731,3970,4051)) {
                val actual=FloatArray(BLOCK*2)
                m.read(start.toLong(),BLOCK,actual)
                val expected=FloatArray(BLOCK*2)
                for(i in 0 until BLOCK) for(c in p.clips) {
                    val frame=(start+i).toLong()
                    if(frame in c.start until c.end) for(ch in 0..1)
                        expected[2*i+ch]+=values[(frame-c.start+c.offset).toInt()*2+ch]
                }
                assertArrayEquals(expected,actual,0f)
            }
        }
    }

    @Test fun viewportUsesContentWidth() {
        val p=Project("视口").append(listOf(Source("a","a",48000,480000)))
        val narrow=EditorViewport(554f,420f)
        assertEquals(554f,narrow.room(1),0f)
        assertEquals(486f,narrow.room(2),0f)
        assertEquals(0f,EditorViewport(555f,530f).gutter(1),0f)
        val wide=EditorViewport(788f,400f)
        assertEquals(706f,wide.room(1),0f)
        assertEquals(706f,wide.room(3),0f)
        assertEquals(67.4f,p.fit(wide.room(1)),.001f)
    }

    @Test fun incompleteStereoFrameIsRejected() = fixture { dir ->
        val header=ByteBuffer.allocate(49).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(41).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(2).putInt(48000).putInt(192000)
            .putShort(4).putShort(16).put("data".toByteArray()).putInt(5)
        val ex=runCatching {
            PcmWriter(dir,"out").use { readWave(header.array().inputStream(),it){} }
        }.exceptionOrNull()
        assertTrue(ex is IllegalArgumentException && ex.message?.contains("末尾")==true)
    }
}
