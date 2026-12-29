package cn.qinjian

import org.junit.*
import org.junit.Assert.*
import java.io.*
import java.nio.*
import kotlin.math.*

class EngineTest {
    private val dir=java.nio.file.Files.createTempDirectory("mix").toFile()
    private val source=Source("test","sample",48000,48000)
    private val p=Project("测试").append(listOf(source,source))
    @Before fun before() {
        val pcm=ByteBuffer.allocate(48000*8).order(ByteOrder.LITTLE_ENDIAN)
        repeat(48000) { i ->
            val level=(sin(i*2*PI*440/48000)*0.75).toFloat()
            pcm.putFloat(level).putFloat(-level)
        }
        File(dir,"test.pcm").writeBytes(pcm.array())
    }
    @After fun after() { dir.deleteRecursively() }
    private fun peak(project: Project, rate: Int=48000)=Mixer(dir,project,rate).use { it.peak{} }
    @Test fun editing() {
        assertEquals(96000L,p.end)
        val a=p.clips.first()
        val b=p.clips.last()
        assertEquals(a.end,p.move(b,a.end-100,1,120).clips.last().start)
        assertEquals(48000L,p.remove(a,0,a.end,true).clips.single().size)
        assertEquals(72000L,p.remove(a,12000,36000,true).end)
        assertEquals(3,p.split(a,24000).clips.size)
        assertEquals(91200L,p.cross(b,4800).end)
        assertEquals(0.75f,peak(p.cross(b,4800)),0.00001f)
        val overlap=p.replace(b.copy(start=0))
        assertEquals(1.5f,peak(overlap),0.0001f)
        assertEquals(0.75f,peak(overlap.copy(lanes=listOf(Lane(solo=true),Lane()))),0.0001f)
        assertEquals(0f,peak(overlap.copy(lanes=List(2){Lane(mute=true)})),0f)
        assertEquals(0.75f,peak(p,44100),0.001f)
    }
    @Test fun exports() {
        for(rate in listOf(44100,48000)) for(kind in listOf(Kind.WAV,Kind.MP3)) {
            val out=Output("test-$rate",rate,kind)
            val file=File(dir,out.filename)
            render(dir,p,out,file){}
            if (kind==Kind.WAV) {
                assertEquals(rate*12L+44,file.length())
                PcmWriter(dir,"read").use { w ->
                    assertTrue(file.inputStream().use { readWave(it,w){} })
                    assertEquals(rate,w.hz)
                    assertEquals(2L*rate,w.frames)
                }
                val imported=Project("read").append(listOf(Source("read","test",rate,rate*2L)))
                assertEquals(0.75f,peak(imported),0.001f)
            } else assertTrue(file.length() in 79000..83000)
            val folder=File("build/checkAudio")
            folder.mkdirs()
            file.copyTo(File(folder,out.filename),overwrite=true)
        }
    }
}
