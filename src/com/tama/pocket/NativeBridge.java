package com.tama.pocket;

public class NativeBridge {
    static { System.loadLibrary("tama_bridge"); }
    public static native String nativeInit(String corePath, String romPath, String sysDir, String saveDir);
    public static native void nativeRun();
    public static native void nativeSetButton(int id, boolean pressed);
    public static native int[] nativeFrame();
    public static native boolean nativeSaveState(String path);
    public static native boolean nativeLoadState(String path);
    public static native boolean nativeSaveRam(String path);
    public static native boolean nativeLoadRam(String path);
    public static native int nativeFbWidth();
    public static native int nativeFbHeight();
    public static native void nativeClose();
    public static native int nativePullAudio(short[] out);
    public static native int nativeSampleRate();
    public static native double nativeFps();
    public static native void nativeSetUart(boolean on);
    public static native boolean nativeGetUart();
    public static native void nativeSetOption(String key, int val);
    public static native String nativeGetUartLog();
    public static native void nativeClearUartLog();
}
