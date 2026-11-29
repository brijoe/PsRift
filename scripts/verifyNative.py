"""Verify the reviewed unmodified reference ARM64 backend restored at user request."""
from pathlib import Path
import hashlib
import json
import sys

root = Path(__file__).resolve().parents[1]
library = root / 'android/app/src/main/jniLibs/arm64-v8a/libchiaki-jni.so'
expected = '932bf0dca10e0d9f5443b0f622c3e7aa7f8a7ec45fc9cf283712a6ae1bc9bcdc'
manifest=json.loads((root/'android/native/BackendManifest.json').read_text())
if manifest['sha256']!=expected:
    sys.exit('Native manifest does not match the reviewed library hash.')
for name,digest in manifest['patches'].items():
    if hashlib.sha256((root/'patches'/name).read_bytes()).hexdigest()!=digest:
        sys.exit('Native source patch changed; rebuild and update provenance deliberately.')
actual = hashlib.sha256(library.read_bytes()).hexdigest()
if actual != expected:
    sys.exit('Native binary mismatch; review provenance before packaging.')
if manifest.get('nativeRebuilt') is not False or manifest.get('patches'):
    sys.exit('Reference rollback must not claim applied native patches.')
revision=__import__('subprocess').check_output(['git','rev-parse','HEAD'],cwd=root/'vendor/momiji',text=True).strip()
if revision!=manifest['upstreamCommit']:
    sys.exit('Pinned source commit differs from reviewed native provenance.')
print('PASS: unmodified ARM64 JNI and pinned source match official Momiji v1.1.5.')
