package com.parker.autolock.nativecore;

/**
 * Minimal Java/JNI boundary. No Android framework work is performed in native code.
 */
public final class NativePolicyBridge {
    static {
        System.loadLibrary("autolock_engine");
    }

    private NativePolicyBridge() {}

    public static boolean isLocked(long limitMillis, long usedMillis) {
        return nativeIsLocked(limitMillis, usedMillis);
    }

    private static native boolean nativeIsLocked(long limitMillis, long usedMillis);
}
