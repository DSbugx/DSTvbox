package com.github.tvbox.osc.player;

import com.github.tvbox.osc.util.AppLogRecorder;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.orhanobut.hawk.Hawk;

/**
 * Global V75 smooth-playback guard for Huawei Smart Screen V75 (Honghu 818, Android 10 / API 29).
 *
 * When enabled (default ON):
 * 1. Adaptive multi-variant HLS/DASH prefers <= 30fps tracks (while still allowing single-variant 4K60).
 * 2. Single-variant 4K/2K > 45fps streams use uniform 30fps frame pacing so V75's 120Hz MEMC
 *    interpolates cleanly without Honghu 818's chaotic ~44fps hardware-ceiling judder.
 * 3. Backup IJK decoder enables AVDISCARD_NONREF non-reference B-frame skipping and 30fps cap.
 */
public final class V75SmoothGuard {

    public static final String HAWK_KEY = "v75_smooth_guard";

    private V75SmoothGuard() {
    }

    public static boolean isEnabled() {
        return Hawk.get(HAWK_KEY, true);
    }

    public static void setEnabled(boolean enabled) {
        Hawk.put(HAWK_KEY, enabled);
    }

    /**
     * Only pace down ultra-high-resolution high-frame-rate streams (>= 1440p and > 45fps).
     * 1080p 60fps and 4K 24/25/30fps remain 100% untouched.
     */
    public static boolean shouldHalfRatePace(Format format) {
        if (!isEnabled() || format == null) {
            return false;
        }
        boolean isHighRes = format.width >= 2560 || format.height >= 1440;
        boolean isHighFps = format.frameRate != Format.NO_VALUE && format.frameRate > 45.0f;
        return isHighRes && isHighFps;
    }

    public static void applyTrackSelectorParameters(DefaultTrackSelector trackSelector) {
        if (trackSelector == null) {
            return;
        }
        boolean enabled = isEnabled();
        try {
            DefaultTrackSelector.Parameters.Builder builder = trackSelector.buildUponParameters();
            if (enabled) {
                builder.setMaxVideoFrameRate(30)
                        .setExceedVideoConstraintsIfNecessary(true)
                        .setExceedRendererCapabilitiesIfNecessary(true);
            } else {
                builder.setMaxVideoFrameRate(Integer.MAX_VALUE)
                        .setExceedVideoConstraintsIfNecessary(true)
                        .setExceedRendererCapabilitiesIfNecessary(true);
            }
            trackSelector.setParameters(builder.build());
            AppLogRecorder.get().record("V75SmoothGuard",
                    "TrackSelector configured | smoothGuard=" + enabled + " maxFpsPref=" + (enabled ? "30" : "unlimited"));
        } catch (Throwable e) {
            AppLogRecorder.get().record("V75SmoothGuard",
                    "TrackSelector config skipped: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }
}
