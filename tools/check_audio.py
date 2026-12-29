"""Independent check of the four EngineTest.exports fixtures, from the project root."""
import subprocess,json,array,sys,math
from pathlib import Path
for hz in (44100,48000):
 for ext in ('wav','mp3'):
    file=Path(f'app/build/checkAudio/test-{hz}.{ext}')
    stream=json.loads(subprocess.check_output(['ffprobe','-v','error','-show_streams','-of','json',file]))['streams'][0]
    assert stream['channels']==2 and int(stream['sample_rate'])==hz
    assert stream['codec_name']==('pcm_s24le' if ext=='wav' else 'mp3')
    raw=subprocess.check_output(['ffmpeg','-v','error','-xerror','-i',file,'-f','f32le','-'])
    pcm=array.array('f',raw)
    if sys.byteorder!='little': pcm.byteswap()
    duration=len(pcm)/(2*hz)
    assert duration==2
    segment=pcm[hz:3*hz]
    left,right=segment[::2],segment[1::2]
    rms=math.sqrt(sum(x*x for x in left)/hz)
    cancellation=math.sqrt(sum((x+y)**2 for x,y in zip(left,right))/hz)
    freq=sum(x<=0<y for x,y in zip(left,left[1:]))
    print(file.name,stream['codec_name'],'2ch',hz,'duration',round(duration,5),'s','rms',round(rms,5),'L+R rms',round(cancellation,6),'zero-crossing Hz',freq)
    assert 0.46<rms<0.60 and cancellation<0.01 and abs(freq-440)<=2
for hz in (44100,48000):
    path=Path(f'app/build/checkAudio/ticks-{hz}.mp3')
    raw=subprocess.check_output(['ffmpeg','-v','error','-xerror','-i',path,'-f','f32le','-'])
    pcm=array.array('f',raw)
    if sys.byteorder!='little': pcm.byteswap()
    for ch in range(2):
        wave=pcm[ch::2]
        assert len(wave)==2*hz
        peaks=[i for i,x in enumerate(wave) if abs(x)>.25]
        print(path.name,'channel',ch,'peak positions',peaks[:8])
        assert peaks==[130,2*hz-131]
        assert [i for i,x in enumerate(wave+wave) if abs(x)>.25]==peaks+[i+2*hz for i in peaks]
