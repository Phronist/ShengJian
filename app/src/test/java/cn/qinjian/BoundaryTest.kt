package cn.qinjian

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class BoundaryTest {
    private fun sample(hz: Int, frames: Int, signal:(Int)->Float, test:(File,Source)->Unit) {
        val dir=Files.createTempDirectory("edges").toFile()
        try {
            val b=ByteBuffer.allocate(frames*8).order(ByteOrder.LITTLE_ENDIAN)
            repeat(frames) { val v=signal(it); b.putFloat(v).putFloat(-v) }
            File(dir,"in.pcm").writeBytes(b.array())
            test(dir,Source("in","input.wav",hz,frames.toLong()))
        } finally { dir.deleteRecursively() }
    }

    @Test fun trimmedSamplesStayOutOfConvertedExport() {
        sample(48000,6000,{ if(it==479 || it==5280) 1f else 0f }) { dir,src ->
            val unit=Clip(src,0,0,4800,480)
            val p=Project("trim",clips=listOf(unit))
            for(rate in listOf(48000,44100)) {
                val file=File(dir,"out.wav")
                render(dir,p,Output("out",rate,Kind.WAV),file){}
                val data=file.readBytes()
                assertEquals(rate/10*6+44,data.size)
                assertEquals("nonzero audio bytes at $rate",0,data.drop(44).count{it.toInt()!=0})
            }
        }
    }

    @Test fun deletedMiddleStaysOutOfPlayback() {
        sample(96000,9600,{ if(it in 3200 until 6400) .75f else 0f }) { dir,src ->
            val p=Project("delete").append(listOf(src))
            for(ripple in listOf(false,true)) {
                val cut=p.remove(p.clips.single(),1600,3200,ripple)
                Mixer(dir,cut).use { assertEquals("deleted audio audible, ripple=$ripple",0f,it.peak{},0f) }
            }
        }
    }

    @Test fun splitAndBufferSizesAreTransparent() {
        sample(48000,12000,{ ((it*37)%101-50)*.015f }) { dir,src ->
            val p=Project("split").append(listOf(src))
            val split=p.split(p.clips.single(),5279)
            fun mix(project:Project,block:Int):FloatArray= Mixer(dir,project,44100).use { mix ->
                val output=FloatArray(mix.length.toInt()*2)
                val buf=FloatArray(block*2)
                var done=0
                while(done<mix.length) {
                    val n=minOf(block,mix.length.toInt()-done)
                    mix.read(done.toLong(),n,buf)
                    buf.copyInto(output,done*2,0,n*2)
                    done+=n
                }
                output
            }
            val reference=mix(p,BLOCK)
            assertArrayEquals(reference,mix(split,BLOCK),.000001f)
            assertArrayEquals(reference,mix(split,257),.000001f)
        }
    }
}
