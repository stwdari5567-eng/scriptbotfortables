package com.example.carpenterbot;

final class Native {
    static { System.loadLibrary("carpenterbot"); }
    static native boolean start(TapService service, String script, int cycles);
    static native void stop();
    static native boolean isRunning();
    private Native() {}
}
