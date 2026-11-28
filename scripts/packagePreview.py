"""Build a versioned preview bundle from committed sources only.
Expands Git submodules; never archives working-directory credentials or caches.
Does not build/sign/upload anything by itself.
"""
from pathlib import Path
import argparse
import hashlib
import io
import json
import shutil
import subprocess
import tarfile

parser = argparse.ArgumentParser()
parser.add_argument('--version', required=True)
parser.add_argument('--apk', type=Path, required=True)
parser.add_argument('--output', type=Path, help='New output directory; existing directories are never overwritten')
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
commit = subprocess.check_output(['git','rev-parse','HEAD'],cwd=root,text=True).strip()
version = args.version
if not __import__('re').fullmatch(r'[A-Za-z0-9.]+(?:-[A-Za-z0-9.]+)*', version):
    raise SystemExit('Unsafe version')
destination = args.output.resolve() if args.output else root/'dist'/version
destination.mkdir(parents=True,exist_ok=False)
name = f'PsRift-{version}'
apk = destination/(name+'-android-arm64-debug.apk')
shutil.copyfile(args.apk,apk)
manifest={'version':version,'sourceCommit':commit,'androidSigningClass':'debug','nativeRebuilt':False,'components':[],'excludedMachineLocalFiles':[]}
source = destination/(name+'-source-with-submodules.tar.gz')

def add_git_archive(out, repo, prefix):
    data = subprocess.check_output(['git','archive','--format=tar','HEAD'],cwd=repo)
    with tarfile.open(fileobj=io.BytesIO(data)) as archive:
        for info in archive:
            if info.isdir(): continue
            leaf=Path(info.name).name
            if leaf == 'local.properties' or leaf == '.env' or leaf.startswith('.env.') or leaf.endswith(('.keystore','.jks')):
                manifest['excludedMachineLocalFiles'].append(prefix+'/'+info.name)
                continue
            if info.isfile():
                content=archive.extractfile(info)
                info.name=prefix+'/'+info.name
                out.addfile(info,content)
            elif info.issym():
                info.name=prefix+'/'+info.name;out.addfile(info)
    manifest['components'].append({'path':prefix,'commit':subprocess.check_output(['git','rev-parse','HEAD'],cwd=repo,text=True).strip()})
    gitlinks=subprocess.check_output(['git','ls-files','--stage','-z'],cwd=repo).decode().split('\0')
    for line in filter(None,gitlinks):
        meta,path=line.split('\t',1)
        if meta.startswith('160000 '):
            child=repo/path
            actual=subprocess.check_output(['git','rev-parse','HEAD'],cwd=child,text=True).strip()
            expected=meta.split()[1]
            if actual!=expected: raise RuntimeError(f'Submodule not initialized/pinned: {prefix}/{path}')
            add_git_archive(out,child,prefix+'/'+path)

with tarfile.open(source,'w:gz') as archive:
    add_git_archive(archive,root,name)
    content=json.dumps(manifest,indent=2).encode()
    info=tarfile.TarInfo(name+'/SOURCE_MANIFEST.json');info.size=len(content);archive.addfile(info,io.BytesIO(content))
(destination/'BUILD_MANIFEST.json').write_text(json.dumps(manifest,indent=2))
checks=[]
for file in sorted(destination.iterdir()):
    if file.is_file():checks.append(hashlib.sha256(file.read_bytes()).hexdigest()+'  '+file.name)
(destination/'SHA256SUMS').write_text('\n'.join(checks)+'\n')
print(destination)
