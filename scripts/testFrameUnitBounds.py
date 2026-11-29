"""Fault-inject the current frame-unit function without changing the native library.
A physically allocated sentinel stands beyond the declared logical slots, so the
old boundary error can be demonstrated without executing an actual invalid access.
This is not evidence that the user's stream triggered malformed packets.
"""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
source = (root/'vendor/momiji/lib/src/frameprocessor.c').read_text()
start = source.index('CHIAKI_EXPORT ChiakiErrorCode chiaki_frame_processor_put_unit(')
end = source.index('\nCHIAKI_EXPORT ', start+1)
body = source[start:end]
needle = 'if(packet->unit_index > frame_processor->unit_slots_size)'
assert body.count(needle) == 1, 'Upstream changed: review the regression'
hardened = body.replace(needle, '''if(packet->unit_index >= packet->units_in_frame_total
        || packet->unit_index >= frame_processor->unit_slots_size)''')
stubs = r'''
#include <stdint.h>
#include <stdbool.h>
#include <stddef.h>
#include <string.h>
#include <stdio.h>
#define CHIAKI_EXPORT
#define CHIAKI_ERR_SUCCESS 0
#define CHIAKI_ERR_INVALID_DATA 1
#define CHIAKI_LOGE(...) ((void)0)
#define CHIAKI_LOGW(...) ((void)0)
typedef int ChiakiErrorCode;
typedef struct {size_t data_size;} ChiakiFrameUnit;
typedef struct {
 size_t unit_slots_size,buf_size_per_unit,buf_stride_per_unit;
 ChiakiFrameUnit *unit_slots;uint8_t *frame_buf;bool flushed;
 size_t units_source_expected,units_source_received,units_fec_received;void *log;
} ChiakiFrameProcessor;
typedef struct {size_t unit_index,units_in_frame_total,data_size;uint8_t *data;} ChiakiTakionAVPacket;
'''
main = r'''
int main(void){
 // Three actual slots, only two logically allocated. Third slot is a safe sentinel.
 ChiakiFrameUnit slots[3]={{0},{0},{0}};uint8_t frame[12]={0};uint8_t value=0x5a;
 ChiakiFrameProcessor p={.unit_slots_size=2,.buf_size_per_unit=4,.buf_stride_per_unit=4,.unit_slots=slots,.frame_buf=frame,.units_source_expected=2};
 ChiakiTakionAVPacket packet={.unit_index=2,.units_in_frame_total=2,.data_size=1,.data=&value};
 int result=chiaki_frame_processor_put_unit(&p,&packet);
#ifdef EXPECT_OLD
 if(result!=CHIAKI_ERR_SUCCESS||slots[2].data_size!=1||frame[8]!=value)return 1;
 puts("REPRODUCED: original code accepts index equal to logical slot count and writes sentinel");
 return 0;
#else
 if(result!=CHIAKI_ERR_INVALID_DATA||slots[2].data_size||frame[8])return 2;
 packet.unit_index=1;packet.units_in_frame_total=1;
 if(chiaki_frame_processor_put_unit(&p,&packet)!=CHIAKI_ERR_INVALID_DATA)return 3;
 packet.units_in_frame_total=2;
 if(chiaki_frame_processor_put_unit(&p,&packet)!=CHIAKI_ERR_SUCCESS||frame[4]!=value)return 4;
 if(chiaki_frame_processor_put_unit(&p,&packet)!=CHIAKI_ERR_INVALID_DATA)return 5;
 packet.unit_index=0;packet.data_size=0;
 if(chiaki_frame_processor_put_unit(&p,&packet)!=CHIAKI_ERR_INVALID_DATA)return 6;
 packet.data_size=5;
 if(chiaki_frame_processor_put_unit(&p,&packet)!=CHIAKI_ERR_INVALID_DATA)return 7;
 packet.unit_index=3;packet.data_size=1;
 if(chiaki_frame_processor_put_unit(&p,&packet)!=CHIAKI_ERR_INVALID_DATA)return 8;
 puts("PASS: upstream-style guards reject equal logical bounds, inconsistent packet count, duplicate/empty/oversize/outside units; valid unit retained");
 return 0;
#endif
}
'''
with tempfile.TemporaryDirectory(prefix='PsRiftFrameBounds-') as temp:
    base = Path(temp)
    for name, function in [('original', body), ('guarded', hardened)]:
        text = base/(name+'.c'); text.write_text(stubs+function+main)
        binary = base/name
        command = ['cc', '-std=c11', '-Wall', '-Wextra', '-Werror']
        if name == 'original': command.append('-DEXPECT_OLD')
        subprocess.run(command+[str(text), '-o', str(binary)], check=True)
        subprocess.run([str(binary)], check=True)
print('Host candidate only. Official Momiji1.1.5 source/submodule and packaged JNI remain unchanged.')
