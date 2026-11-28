"""Verify the exact, unmodified upstream ARM64 backend shipped by this development build."""
from pathlib import Path
import hashlib
import sys

root = Path(__file__).resolve().parents[1]
library = root / 'android/app/src/main/jniLibs/arm64-v8a/libchiaki-jni.so'
expected = '19b4d421bb3b4ef6733e19622eded41b10e91ecbde2747a49832042ce6e7f084'
actual = hashlib.sha256(library.read_bytes()).hexdigest()
if actual != expected:
    sys.exit('Native binary mismatch; review provenance before packaging.')
print('PASS: Momiji v1.1.4 ARM64 JNI SHA256 matches pinned artifact.')
