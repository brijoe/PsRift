"""Build patched Android ARM64 JNI on an ARM64 Linux host using Clang + NDK sysroot.
Requires clang-18, lld-18, cmake, ninja, protoc and Python protobuf4.25.8.
Does not download tools, replace the packaged library, install an APK or publish anything.
Uses a NEW build directory. Keeps vendor submodules unchanged.
"""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import subprocess

p=argparse.ArgumentParser()
p.add_argument('--ndk',required=True,type=Path,help='Official extracted NDK r26b directory')
p.add_argument('--output',required=True,type=Path,help='New build directory, never overwritten')
p.add_argument('--experimental-audio-buffer',action='store_true',help='Opt-in 20–40ms PCM buffer experiment; not the default accepted build')
a=p.parse_args()
root=Path(__file__).resolve().parents[1]
base=a.output.resolve();base.mkdir(parents=True,exist_ok=False)
ndk=a.ndk.resolve();toolchain=ndk/'toolchains/llvm/prebuilt/linux-x86_64'
sysroot=toolchain/'sysroot';resource=toolchain/'lib/clang/17'
assert (sysroot/'usr/include/android/log.h').exists() and resource.exists()
assert '26.1.10909125' in (ndk/'source.properties').read_text()
vendor=root/'vendor/momiji'
revision=subprocess.check_output(['git','rev-parse','HEAD'],cwd=vendor,text=True).strip()
assert revision=='4ffeb8722368002343178c00913c447f33d3f5e7'
src=base/'momiji'
shutil.copytree(vendor,src,ignore=shutil.ignore_patterns('.git','build','.gradle','.cxx','local.properties'))
patches=['momiji-audio-decoder-timeout-unlock.patch','momiji-native-diagnostics.patch']
if a.experimental_audio_buffer:patches.append('momiji-audio-buffer-experiment.patch')
for name in patches:
 patch=root/'patches'/name
 subprocess.run(['patch','--batch','--forward','--dry-run','-p1','-i',str(patch)],cwd=src,check=True)
 subprocess.run(['patch','--batch','--forward','-p1','-i',str(patch)],cwd=src,check=True)
tools=base/'tools';tools.mkdir()
for name,compiler in [('android-cc','clang-18'),('android-cxx','clang++-18')]:
 executable=shutil.which(compiler);assert executable,compiler
 extra=' -stdlib=libc++ -static-libstdc++' if name.endswith('cxx') else ''
 wrapper=tools/name
 wrapper.write_text('#!/bin/sh\nexec '+executable+' --target=aarch64-linux-android26 --sysroot='+str(sysroot)+' -resource-dir='+str(resource)+' -rtlib=compiler-rt -unwindlib=libunwind -fuse-ld=lld-18'+extra+' "$@"\n')
 wrapper.chmod(0o755)
config=base/'toolchain.cmake'
config.write_text(f'''set(CMAKE_SYSTEM_NAME Linux)
set(CMAKE_SYSTEM_PROCESSOR aarch64)
set(ANDROID TRUE)
set(ANDROID_ABI arm64-v8a)
set(ANDROID_PLATFORM android-26)
set(CMAKE_C_COMPILER "{tools}/android-cc")
set(CMAKE_CXX_COMPILER "{tools}/android-cxx")
set(CMAKE_AR "/usr/bin/aarch64-linux-gnu-ar")
set(CMAKE_RANLIB "/usr/bin/aarch64-linux-gnu-ranlib")
set(CMAKE_SYSROOT "{sysroot}")
set(CMAKE_FIND_ROOT_PATH "${{CMAKE_SYSROOT}}")
set(CMAKE_FIND_ROOT_PATH_MODE_PROGRAM NEVER)
set(CMAKE_FIND_ROOT_PATH_MODE_LIBRARY ONLY)
set(CMAKE_FIND_ROOT_PATH_MODE_INCLUDE ONLY)
set(CMAKE_FIND_ROOT_PATH_MODE_PACKAGE ONLY)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_C_FLAGS_INIT "-Wno-unused-command-line-argument -ffile-prefix-map={src}=.")
set(CMAKE_CXX_FLAGS_INIT "-Wno-unused-command-line-argument -ffile-prefix-map={src}=.")
set(CMAKE_SHARED_LINKER_FLAGS_INIT "-Wl,-z,max-page-size=16384 -Wl,--no-undefined")
''')
flags={'CMAKE_TOOLCHAIN_FILE':str(config),'CMAKE_BUILD_TYPE':'RelWithDebInfo','CHIAKI_ENABLE_TESTS':'OFF','CHIAKI_ENABLE_ANDROID':'ON','CHIAKI_ENABLE_FFMPEG_DECODER':'OFF','CHIAKI_LIB_ENABLE_OPUS':'OFF','CHIAKI_LIB_ENABLE_MBEDTLS':'ON','CHIAKI_LIB_MBEDTLS_EXTERNAL_PROJECT':'ON','CHIAKI_USE_SYSTEM_JERASURE':'OFF','CHIAKI_USE_SYSTEM_NANOPB':'OFF','CHIAKI_USE_SYSTEM_CURL':'OFF','FETCHCONTENT_FULLY_DISCONNECTED':'ON','CHIAKI_ENABLE_RUDP':'ON','CHIAKI_ENABLE_SPEEX':'OFF','CHIAKI_ENABLE_STEAM_SHORTCUT':'OFF','CHIAKI_ENABLE_STEAMDECK_NATIVE':'OFF','PKG_CONFIG_EXECUTABLE':'/usr/bin/false'}
for name,path in [('MBEDTLS','mbedtls'),('JSON-C','json-c'),('MINIUPNPC','miniupnp')]:flags['FETCHCONTENT_SOURCE_DIR_'+name]=str(src/'third-party'/path)
for name,lib in [('ANDROID','android'),('LOG','log'),('MEDIANDK','mediandk')]:flags['ANDROID_LIB_'+name]=str(sysroot/'usr/lib/aarch64-linux-android/26'/('lib'+lib+'.so'))
subprocess.run(['cmake','-S',str(src),'-B',str(base/'out'),'-G','Ninja']+['-D'+k+'='+v for k,v in flags.items()],check=True)
subprocess.run(['cmake','--build',str(base/'out'),'--target','chiaki-jni','-j2'],check=True)
lib=base/'libchiaki-jni.so';shutil.copyfile(base/'out/android/app/libchiaki-jni.so',lib)
subprocess.run(['aarch64-linux-gnu-strip','--strip-unneeded',str(lib)],check=True)
dynamic=subprocess.check_output(['readelf','-d',str(lib)],text=True)
assert 'libc.so.6' not in dynamic and 'libc++.so' not in dynamic
assert '[libc.so]' in dynamic
symbols=subprocess.check_output(['readelf','-Ws',str(lib)],text=True)
assert 'Java_com_metallic_chiaki_lib_ChiakiNative_sessionGetDiagnostics' in symbols
manifest={'upstreamCommit':revision,'ndk':'26.1.10909125','compiler':subprocess.check_output(['clang-18','--version'],text=True).splitlines()[0],'abi':'arm64-v8a','api':26,'patches':{name:hashlib.sha256((root/'patches'/name).read_bytes()).hexdigest() for name in patches},'sha256':hashlib.sha256(lib.read_bytes()).hexdigest(),'nativeRebuilt':True,'bitReproducible':False,'experimentalAudioBuffer':a.experimental_audio_buffer}
(base/'NativeBuild.json').write_text(json.dumps(manifest,indent=2)+'\n')
print(json.dumps(manifest,indent=2));print('Built:',lib)
