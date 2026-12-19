#!/usr/bin/env python3
"""Repository-level checks for the AutoLock native policy boundary.

Python is a development/CI tool only; it is not embedded in the Android app.
"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
required = [
    "app/src/main/cpp/CMakeLists.txt",
    "app/src/main/cpp/autolock_engine.cpp",
    "app/src/main/cpp/policy_math.c",
    "app/src/main/cpp/policy_math.h",
    "app/src/main/java/com/parker/autolock/nativecore/NativePolicy.kt",
    "app/src/main/java/com/parker/autolock/nativecore/NativePolicyBridge.java",
]
missing = [path for path in required if not (ROOT / path).is_file()]
if missing:
    raise SystemExit("Missing native-engine files: " + ", ".join(missing))

cmake = (ROOT / required[0]).read_text()
cpp = (ROOT / required[1]).read_text()
c_source = (ROOT / required[2]).read_text()
java = (ROOT / required[5]).read_text()
gradle = (ROOT / "app/build.gradle.kts").read_text()
workflow = (ROOT / ".github/workflows/android.yml").read_text()

checks = {
    "C and C++ are configured in CMake": "LANGUAGES C CXX" in cmake,
    "JNI bridge calls the pure C policy": "autolock_is_locked" in cpp,
    "C policy clamps invalid elapsed usage": "used_millis < 0" in c_source,
    "Java bridge loads the native library": 'System.loadLibrary("autolock_engine")' in java,
    "Android Gradle configures CMake": "CMakeLists.txt" in gradle,
    "CI runs Python source checks": "verify_native_sources.py" in workflow,
    "existing application ID is preserved": 'applicationId = "com.parker.autolock"' in gradle,
    "existing signing alias is preserved": 'keyAlias = "androiddebugkey"' in gradle,
    "AutoLock 2.0 version is configured": '"2.0.$autoLockBuildNumber"' in gradle,
    "BuildConfig version metadata is enabled": "buildConfig = true" in gradle,
    "GitHub releases use the AutoLock 2.0 tag": "tag_name: v2.0." in workflow,
}
failed = [name for name, passed in checks.items() if not passed]
for name, passed in checks.items():
    print(("PASS" if passed else "FAIL") + ": " + name)
if failed:
    raise SystemExit("Native source verification failed: " + "; ".join(failed))
print("AutoLock 2.0 native source checks passed.")
