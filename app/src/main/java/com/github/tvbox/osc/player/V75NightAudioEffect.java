package com.github.tvbox.osc.player;

import com.github.tvbox.osc.util.AppLogRecorder;
import com.orhanobut.hawk.Hawk;

/**
 * Night anti-blast (DRC) state manager for Huawei Smart Screen V75.
 * Note: V75 HarmonyOS audio HAL does not ship AOSP libdynamicsprocessing (returns Error -3),
 * so Night DRC is executed directly in pure-Java 16-bit PCM inside V75DialogueDownmixProcessor.
 */
public final class V75NightAudioEffect {

    public static final String HAWK_KEY = "v75_night_mode";
    private static volatile Boolean cachedEnabled = null;

    public static boolean isEnabled() {
        Boolean cached = cachedEnabled;
        if (cached != null) {
            return cached;
        }
        boolean val = Hawk.get(HAWK_KEY, false);
        cachedEnabled = val;
        return val;
    }

    public static void setEnabled(boolean enabled) {
        cachedEnabled = enabled;
        Hawk.put(HAWK_KEY, enabled);
    }

    public synchronized void attach(int audioSessionId) {
        if (isEnabled()) {
            AppLogRecorder.get().record("NightAudio",
                    "Software PCM Night DRC active | session=" + audioSessionId + " preGain=+5dB ratio=5:1 ceiling=-3dB");
        }
    }

    public synchronized void release() {
        // Pure-PCM processor requires no native AudioEffect release
    }
}
