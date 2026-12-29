package com.github.tvbox.osc.player;

import android.media.audiofx.DynamicsProcessing;
import android.os.Build;

import com.github.tvbox.osc.util.AppLogRecorder;
import com.orhanobut.hawk.Hawk;

/**
 * Night anti-blast (DRC) processor for Huawei Smart Screen V75 (Android 10 / API 29).
 * Boosts quiet movie dialogue (+6 dB) while compressing loud explosions (6:1 above -18 dB)
 * and limiting sudden peaks (-3 dB brickwall limiter).
 */
public final class V75NightAudioEffect {

    public static final String HAWK_KEY = "v75_night_mode";

    private DynamicsProcessing dynamics;
    private int attachedSessionId = 0;

    public static boolean isEnabled() {
        return Hawk.get(HAWK_KEY, false);
    }

    public static void setEnabled(boolean enabled) {
        Hawk.put(HAWK_KEY, enabled);
    }

    public synchronized void attach(int audioSessionId) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        if (audioSessionId <= 0) return;
        boolean enabled = isEnabled();
        if (!enabled) {
            release();
            return;
        }
        if (dynamics != null && attachedSessionId == audioSessionId) {
            try {
                dynamics.setEnabled(true);
            } catch (Throwable ignored) {
            }
            return;
        }
        release();
        try {
            DynamicsProcessing.Config config = new DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    false, 0,
                    true, 1,
                    false, 0,
                    true
            ).build();
            DynamicsProcessing dp = new DynamicsProcessing(0, audioSessionId, config);

            // MBC Band 0: lift quiet voices (+6 dB) and compress loud peaks (6:1 above -18 dB)
            DynamicsProcessing.MbcBand band = new DynamicsProcessing.MbcBand(
                    true,
                    20000f,
                    5.0f,
                    120.0f,
                    6.0f,
                    -18.0f,
                    6.0f,
                    -60.0f,
                    1.0f,
                    6.0f,
                    0.0f
            );
            dp.setMbcBandAllChannelsTo(0, band);

            // Output Limiter: hard ceiling at -3 dB to eliminate sudden blasts
            DynamicsProcessing.Limiter limiter = new DynamicsProcessing.Limiter(
                    true,
                    true,
                    0,
                    1.0f,
                    60.0f,
                    10.0f,
                    -3.0f,
                    0.0f
            );
            dp.setLimiterAllChannelsTo(limiter);
            dp.setEnabled(true);

            this.dynamics = dp;
            this.attachedSessionId = audioSessionId;
            AppLogRecorder.get().record("NightAudio", "DynamicsProcessing attached | session=" + audioSessionId + " preGain=+6dB ratio=6:1 limiter=-3dB");
        } catch (Throwable e) {
            AppLogRecorder.get().record("NightAudio", "DynamicsProcessing attach failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            release();
        }
    }

    public synchronized void release() {
        if (dynamics != null) {
            try {
                dynamics.setEnabled(false);
                dynamics.release();
            } catch (Throwable ignored) {
            }
            dynamics = null;
            attachedSessionId = 0;
        }
    }
}
