"""Verify the reviewed unmodified reference ARM64 backend restored at user request."""
from pathlib import Path
import hashlib
import json
import sys

root = Path(__file__).resolve().parents[1]
library = root / 'android/app/src/main/jniLibs/arm64-v8a/libchiaki-jni.so'
expected = '19b4d421bb3b4ef6733e19622eded41b10e91ecbde2747a49832042ce6e7f084'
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
print('PASS: unmodified ARM64 JNI SHA256 matches official Momiji v1.1.4 reference library.')
