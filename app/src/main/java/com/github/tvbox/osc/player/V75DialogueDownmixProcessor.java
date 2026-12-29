package com.github.tvbox.osc.player;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Dual-purpose PCM audio processor for Huawei Smart Screen V75:
 * 1. Downmixes 5.1 (6ch) / 7.1 (8ch) PCM into crisp 2.0 stereo with 1.15x center-channel dialogue boost.
 * 2. When Night Anti-Blast DRC (V75NightAudioEffect) is enabled, applies real-time soft-knee
 *    dynamic range compression (+5 dB quiet dialogue lift, 5:1 compression above -13 dBFS) and
 *    a -3 dBFS brickwall peak limiter in pure PCM — bypassing V75's missing DynamicsProcessing HAL.
 */
public final class V75DialogueDownmixProcessor extends BaseAudioProcessor {

    private static final float NIGHT_PRE_GAIN = 1.80f;      // +5.1 dB quiet dialogue boost
    private static final float NIGHT_THRESHOLD = 0.22f;     // ~ -13 dBFS compression knee
    private static final float NIGHT_RATIO = 5.0f;          // 5:1 compression above threshold
    private static final float NIGHT_CEILING = 0.70f;       // ~ -3.1 dBFS brickwall ceiling
    private static final float ENV_ATTACK = 0.025f;
    private static final float ENV_RELEASE = 0.0006f;

    private final AtomicInteger lastInputChannels = new AtomicInteger(0);
    private final AtomicLong totalFramesProcessed = new AtomicLong(0);
    private float nightEnvelope = 0f;

    public int getLastInputChannels() {
        return lastInputChannels.get();
    }

    public long getTotalFramesProcessed() {
        return totalFramesProcessed.get();
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat) throws UnhandledAudioFormatException {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioFormat.NOT_SET;
        }
        int ch = inputAudioFormat.channelCount;
        lastInputChannels.set(ch);
        if (ch >= 6) {
            return new AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT);
        }
        if (ch == 2 && V75NightAudioEffect.isEnabled()) {
            return new AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT);
        }
        return AudioFormat.NOT_SET;
    }

    @Override
    protected void onFlush() {
        nightEnvelope = 0f;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int inChannels = inputAudioFormat.channelCount;
        int position = inputBuffer.position();
        int limit = inputBuffer.limit();
        int frameBytes = inChannels * 2;
        int frameCount = (limit - position) / frameBytes;
        if (frameCount <= 0) return;

        boolean nightDrc = V75NightAudioEffect.isEnabled();
        ByteBuffer out = replaceOutputBuffer(frameCount * 4);

        if (inChannels >= 6) {
            for (int i = 0; i < frameCount; i++) {
                short fl = inputBuffer.getShort();
                short fr = inputBuffer.getShort();
                short fc = inputBuffer.getShort();
                inputBuffer.getShort(); // LFE
                short ls = inputBuffer.getShort();
                short rs = inputBuffer.getShort();
                short lrs = 0;
                short rrs = 0;
                for (int extra = 6; extra < inChannels; extra++) {
                    short s = inputBuffer.getShort();
                    if (extra == 6) lrs = s;
                    else if (extra == 7) rrs = s;
                }
                float left = 0.72f * fl + 1.15f * fc + 0.42f * ls + 0.30f * lrs;
                float right = 0.72f * fr + 1.15f * fc + 0.42f * rs + 0.30f * rrs;
                if (nightDrc) {
                    float gain = computeNightGain(left, right);
                    left *= gain;
                    right *= gain;
                }
                out.putShort(clampShort(left));
                out.putShort(clampShort(right));
            }
        } else {
            for (int i = 0; i < frameCount; i++) {
                float left = inputBuffer.getShort();
                float right = inputBuffer.getShort();
                if (nightDrc) {
                    float gain = computeNightGain(left, right);
                    left *= gain;
                    right *= gain;
                }
                out.putShort(clampShort(left));
                out.putShort(clampShort(right));
            }
        }
        totalFramesProcessed.addAndGet(frameCount);
        inputBuffer.position(position + frameCount * frameBytes);
        out.flip();
    }

    private float computeNightGain(float left, float right) {
        float peak = Math.max(Math.abs(left), Math.abs(right)) * (NIGHT_PRE_GAIN / 32768.0f);
        if (peak > nightEnvelope) {
            nightEnvelope += (peak - nightEnvelope) * ENV_ATTACK;
        } else {
            nightEnvelope += (peak - nightEnvelope) * ENV_RELEASE;
        }
        float gain = NIGHT_PRE_GAIN;
        if (nightEnvelope > NIGHT_THRESHOLD) {
            float compressed = NIGHT_THRESHOLD + (nightEnvelope - NIGHT_THRESHOLD) / NIGHT_RATIO;
            gain *= (compressed / nightEnvelope);
        }
        float postPeak = Math.max(Math.abs(left), Math.abs(right)) * (gain / 32768.0f);
        if (postPeak > NIGHT_CEILING) {
            gain *= (NIGHT_CEILING / postPeak);
        }
        return gain;
    }

    private static short clampShort(float v) {
        if (v > 32767f) return 32767;
        if (v < -32768f) return -32768;
        return (short) Math.round(v);
    }
}
