package com.gamerunner.lan;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded per-address retry limit for the room's private invitation. */
public final class RoomAttemptLimiter {
    private static final int MAX_TRACKED = 128, MAX_ATTEMPTS = 12;
    private static final long WINDOW_MS = 60_000;
    private static final class Window {
        final long start;
        int count;
        Window(long start) { this.start = start; }
    }
    private final Map<String, Window> windows = new LinkedHashMap<>(16, .75f, true);
    public synchronized boolean allow(String address, long nowMs) {
        Window w = windows.get(address);
        if (w == null || nowMs - w.start >= WINDOW_MS || nowMs < w.start) {
            w = new Window(nowMs);
            windows.put(address, w);
        }
        if (windows.size() > MAX_TRACKED) windows.remove(windows.keySet().iterator().next());
        return ++w.count <= MAX_ATTEMPTS;
    }
}
