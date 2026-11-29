"""Exercise experimental PCM policy against the actual patched upstream ring.
Host-only deterministic/concurrent checks, not Android sound-quality evidence.
"""
from pathlib import Path
import shutil
import subprocess
import tempfile

root=Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory(prefix='PsRiftNativeRing-') as temp:
    tree=Path(temp)/'source'
    rel=Path('android/app/src/main/cpp')
    (tree/rel).mkdir(parents=True)
    files=['audio-decoder.c','audio-decoder.h','video-decoder.c','video-decoder.h','audio-output.cpp','audio-output.h','chiaki-jni.c','circular-buf.hpp','circular-fifo.hpp']
    for name in files:
        data=subprocess.check_output(['git','show','4ffeb8722368002343178c00913c447f33d3f5e7:'+str(rel/name)],cwd=root/'vendor/momiji')
        (tree/rel/name).write_bytes(data)  # Historical experiment remains tied to1.1.4; never patch current1.1.5.
    for name in ['momiji-audio-decoder-timeout-unlock.patch','momiji-native-diagnostics.patch','momiji-audio-buffer-experiment.patch']:
        patch=root/'patches'/name
        subprocess.run(['patch','--batch','--forward','--dry-run','-p1','-i',str(patch)],cwd=tree,check=True,stdout=subprocess.DEVNULL)
        subprocess.run(['patch','--batch','--forward','-p1','-i',str(patch)],cwd=tree,check=True,stdout=subprocess.DEVNULL)
    assert (tree/rel/'AudioBufferPolicy.hpp').read_bytes()==(root/'android/native/AudioBufferPolicy.hpp').read_bytes(),'Policy patch and reviewed header differ'
    include=Path(temp)/'include/android';include.mkdir(parents=True)
    (include/'log.h').write_text('/* Host-only empty Android logging stub: ring headers do not call it. */\n')
    test=Path(temp)/'test.cpp'
    test.write_text(r'''
#include "circular-buf.hpp"
#include "AudioBufferPolicy.hpp"
#include <thread>
#include <atomic>
#include <array>
#include <cstdio>
#include <cstdlib>
static void check(bool value,const char *message){if(!value){std::fprintf(stderr,"%s\n",message);std::abort();}}
int main(){
 CircularBuffer<32,1024> ring;
 std::array<uint8_t,1024> input{};std::array<uint8_t,1024> output{};
 check(ring.ReadableBytes()==0,"empty readable");
 check(ring.Push(input.data(),500)==500,"partial push");
 check(ring.ReadableBytes()==0,"unpublished partial is not readable");
 check(ring.Push(input.data()+500,524)==524,"complete chunk");
 check(ring.ReadableBytes()==1024,"published full chunk");
 check(ring.Pop(output.data(),256)==256,"partial pop");
 check(ring.ReadableBytes()==768,"consumer partial included");
 check(ring.Pop(output.data(),768)==768,"drain partial");
 check(ring.ReadableBytes()==0,"drained ring");
 psrift::AudioBufferPolicy policy;
 check(policy.needsBuffer(0,240,48000),"initial intentional silence");
 check(policy.intentionalSilenceFrames()==240,"intentional silence recorded");
 std::atomic<bool> done{false};std::atomic<unsigned> failures{0};
 constexpr unsigned bytes=1024*2048;
 std::thread producer([&]{
   std::array<uint8_t,317> block{};unsigned offset=0;
   while(offset<bytes){unsigned count=std::min<unsigned>(block.size(),bytes-offset);
     for(unsigned i=0;i<count;i++)block[i]=static_cast<uint8_t>((offset+i)%251);
     auto written=ring.Push(block.data(),count);offset+=static_cast<unsigned>(written);
     if(!written)std::this_thread::yield();
   }done.store(true,std::memory_order_release);
 });
 unsigned offset=0;std::array<uint8_t,192> block{};
 while(offset<bytes){auto available=ring.ReadableBytes();
   auto count=std::min<std::size_t>(block.size(),available);
   if(!count){std::this_thread::yield();continue;}
   auto read=ring.Pop(block.data(),count);
   if(read!=count)failures.fetch_add(1);
   for(unsigned i=0;i<read;i++)if(block[i]!=static_cast<uint8_t>((offset+i)%251))failures.fetch_add(1);
   offset+=static_cast<unsigned>(read);
 }
 producer.join();check(done.load()&&failures.load()==0,"SPSC data/order/readable count");
 check(ring.ReadableBytes()==0,"concurrent ring drained");
 std::puts("PASS: native ring partial publication, partial consumption, policy accounting and 2MiB concurrent SPSC integrity. No Android playback claim.");
}
''')
    executable=Path(temp)/'test'
    subprocess.run(['g++','-std=c++14','-O2','-Wall','-Wextra','-Werror','-pthread','-I'+str(tree/rel),'-I'+str(Path(temp)/'include'),str(test),'-o',str(executable)],check=True)
    subprocess.run([str(executable)],check=True,timeout=20)
