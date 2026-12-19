#include <jni.h>
#include <cstdint>
#include "policy_math.h"

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_parker_autolock_nativecore_NativePolicyBridge_nativeIsLocked(
    JNIEnv*,
    jclass,
    jlong limit_millis,
    jlong used_millis
) {
    const auto limit = static_cast<int64_t>(limit_millis);
    const auto used = static_cast<int64_t>(used_millis);
    return autolock_is_locked(limit, used) ? JNI_TRUE : JNI_FALSE;
}
