"""Host fault injection for the pinned decoder's exact frame function.
Not an Android codec/audio playback test; does not modify vendor source or packaged JNI.
"""
from pathlib import Path
import subprocess
import tempfile

root=Path(__file__).resolve().parents[1]
relative='android/app/src/main/cpp/audio-decoder.c'
# Historical regression:1.1.5 already contains this fix. Do not reapply the old patch to it.
source=subprocess.check_output(['git','show','4ffeb8722368002343178c00913c447f33d3f5e7:'+relative],cwd=root/'vendor/momiji',text=True)
needle='\t\t\tCHIAKI_LOGE(decoder->log, "Failed to get input audio buffer");\n\t\t\treturn;'
assert source.count(needle)==1,'Pinned branch changed: review test and patch'
patched=source.replace(needle,needle.replace('return;','goto beach;'))
start=source.rindex('static void android_chiaki_audio_decoder_frame(')
patched_start=patched.rindex('static void android_chiaki_audio_decoder_frame(')
stubs=r'''
#include <stdint.h>
#include <stddef.h>
#include <sys/types.h>
#include <stdio.h>
#include <string.h>
#define INPUT_BUFFER_TIMEOUT_MS 10
#define CHIAKI_LOGE(...) ((void)0)
#define CHIAKI_LOGD(...) ((void)0)
typedef struct {void *codec;int codec_mutex;int timestamp_cur;void *log;} AndroidChiakiAudioDecoder;
static int simulated_result=-1;
static int queued;
static unsigned char buffer[8];
static void chiaki_mutex_lock(int *depth){++*depth;}
static void chiaki_mutex_unlock(int *depth){--*depth;}
static ssize_t AMediaCodec_dequeueInputBuffer(void *codec,int timeout){return simulated_result;}
static uint8_t *AMediaCodec_getInputBuffer(void *codec,size_t index,size_t *size){*size=sizeof(buffer);return buffer;}
static void AMediaCodec_queueInputBuffer(void *codec,size_t index,size_t offset,size_t count,int timestamp,int flags){++queued;}
'''
main=r'''
int main(void){
 AndroidChiakiAudioDecoder decoder={.codec=(void*)1};unsigned char packet[20]={0};
 android_chiaki_audio_decoder_frame(packet,sizeof(packet),&decoder);
 if(decoder.codec_mutex!=0){puts("timeout path leaked decoder mutex");return 1;}
 simulated_result=0;
 android_chiaki_audio_decoder_frame(packet,sizeof(packet),&decoder);
 if(decoder.codec_mutex!=0||queued!=3){puts("split frame path failed");return 2;}
 decoder.codec=NULL;
 android_chiaki_audio_decoder_frame(packet,sizeof(packet),&decoder);
 if(decoder.codec_mutex!=0){puts("uninitialized path leaked mutex");return 3;}
 puts("PASS timeout, split-frame and uninitialized paths release decoder mutex");return 0;
}
'''
with tempfile.TemporaryDirectory(prefix='PsRiftAudioUnlock-') as temp:
 tree=Path(temp)/'patched-tree';file=tree/relative;file.parent.mkdir(parents=True);file.write_text(source)
 patch=root/'patches/momiji-audio-decoder-timeout-unlock.patch'
 subprocess.run(['git','apply','--check',str(patch)],cwd=tree,check=True)
 subprocess.run(['git','apply',str(patch)],cwd=tree,check=True)
 assert file.read_text()==patched,'Committed patch differs from tested fix'
 for name,body,expected in [('upstream',source[start:],1),('patched',patched[patched_start:],0)]:
  path=Path(temp)/(name+'.c');path.write_text(stubs+body+main)
  executable=Path(temp)/name
  subprocess.run(['cc','-std=c11','-Wall','-Wextra','-Wno-unused-parameter',str(path),'-o',str(executable)],check=True)
  result=subprocess.run([str(executable)],capture_output=True,text=True)
  print(name+': '+result.stdout.strip())
  if result.returncode!=expected:raise SystemExit('Unexpected fault-injection result')
print('Historical1.1.4 bug reproduced; cleanup patch passes. Verifying current1.1.5 retains cleanup:')
current=(root/'vendor/momiji'/relative).read_text()
assert needle not in current and needle.replace('return;','goto beach;') in current
print('PASS: current upstream already includes timeout-unlock fix; no local patch applied to packaged JNI.')
