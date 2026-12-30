package com.github.tvbox.osc.player;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 华为智慧屏 V75 纯 16-bit PCM 多功能影院音效处理器（零 HAL 依赖、零 .so、零延迟）：
 * 1. 5.1/7.1 多声道清晰下混（1.15x 中置人声优先）
 * 2. 四档实时影院音效预设（借鉴 JamesDSP RBJ 二阶 Biquad 级联 + M/S 声场拓宽 + 软限幅防破音）：
 *    - PRESET_ORIGINAL (0): 原声直出
 *    - PRESET_VOCAL    (1): 人声增强（2.2kHz +3.5dB 人声频段抬升 + 100Hz 微收）
 *    - PRESET_CINEMA   (2): 影院环绕（65Hz 帝瓦雷低频 +3dB + 10kHz 空气感 +2dB + M/S 声场 +25%）
 *    - PRESET_NIGHT    (3): 夜间防爆音（+5.1dB 轻声对白抬升 + 5:1 动态压缩 + -3.1dBFS 峰值硬限幅）
 */
public final class V75DialogueDownmixProcessor extends BaseAudioProcessor {

    private static final float NIGHT_PRE_GAIN = 1.80f;
    private static final float NIGHT_THRESHOLD = 0.22f;
    private static final float NIGHT_RATIO = 5.0f;
    private static final float NIGHT_CEILING = 0.70f;
    private static final float ENV_ATTACK = 0.025f;
    private static final float ENV_RELEASE = 0.0006f;

    private final AtomicInteger lastInputChannels = new AtomicInteger(0);
    private final AtomicLong totalFramesProcessed = new AtomicLong(0);
    private float nightEnvelope = 0f;

    private int activePresetForFilters = -1;
    private int activeSampleRate = 48000;

    // 级联二阶 Biquad 滤波器（最多 2 级，左右声道独立状态，零堆分配）
    private final Biquad bq1L = new Biquad();
    private final Biquad bq1R = new Biquad();
    private final Biquad bq2L = new Biquad();
    private final Biquad bq2R = new Biquad();
    private short[] inScratch = new short[0];
    private short[] outScratch = new short[0];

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
        activeSampleRate = inputAudioFormat.sampleRate > 0 ? inputAudioFormat.sampleRate : 48000;
        activePresetForFilters = -1;
        // 5.1/7.1 始终下混；立体声始终挂载本处理器以便播放中实时切换 4 档音效预设无需重建管线
        if (ch >= 6 || ch == 2) {
            return new AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT);
        }
        return AudioFormat.NOT_SET;
    }

    @Override
    protected void onFlush() {
        nightEnvelope = 0f;
        bq1L.reset();
        bq1R.reset();
        bq2L.reset();
        bq2R.reset();
    }

    private void ensureFiltersConfigured(int preset) {
        if (preset == activePresetForFilters) return;
        activePresetForFilters = preset;
        bq1L.reset();
        bq1R.reset();
        bq2L.reset();
        bq2R.reset();
        if (preset == V75AudioPreset.PRESET_VOCAL) {
            // 人声频段 2200Hz +3.5dB (Q=0.9) + 低频浑浊段 100Hz -2.0dB
            bq1L.setPeaking(activeSampleRate, 2200.0, 0.9, 3.5);
            bq1R.copyCoeffsFrom(bq1L);
            bq2L.setLowShelf(activeSampleRate, 100.0, 0.707, -2.0);
            bq2R.copyCoeffsFrom(bq2L);
        } else if (preset == V75AudioPreset.PRESET_CINEMA) {
            // 帝瓦雷低频 65Hz +3.0dB + 10kHz 空气感 +2.0dB
            bq1L.setLowShelf(activeSampleRate, 65.0, 0.707, 3.0);
            bq1R.copyCoeffsFrom(bq1L);
            bq2L.setHighShelf(activeSampleRate, 10000.0, 0.707, 2.0);
            bq2R.copyCoeffsFrom(bq2L);
        }
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int inChannels = inputAudioFormat.channelCount;
        int position = inputBuffer.position();
        int limit = inputBuffer.limit();
        int frameBytes = inChannels * 2;
        int frameCount = (limit - position) / frameBytes;
        if (frameCount <= 0) return;

        int preset = V75AudioPreset.getPreset();
        ensureFiltersConfigured(preset);
        ByteBuffer out = replaceOutputBuffer(frameCount * 4);

        if (inChannels == 2 && preset == V75AudioPreset.PRESET_ORIGINAL) {
            // 原声直出批量零计算直通（原生 ByteBuffer 块拷贝）
            int copyBytes = frameCount * frameBytes;
            int savedLimit = inputBuffer.limit();
            inputBuffer.limit(position + copyBytes);
            out.put(inputBuffer);
            inputBuffer.limit(savedLimit);
        } else {
            int inSamples = frameCount * inChannels;
            int outSamples = frameCount * 2;
            if (inScratch.length < inSamples) inScratch = new short[inSamples];
            if (outScratch.length < outSamples) outScratch = new short[outSamples];
            inputBuffer.asShortBuffer().get(inScratch, 0, inSamples);
            if (inChannels >= 6) {
                int idx = 0;
                int oIdx = 0;
                for (int i = 0; i < frameCount; i++) {
                    short fl = inScratch[idx];
                    short fr = inScratch[idx + 1];
                    short fc = inScratch[idx + 2];
                    short ls = inScratch[idx + 4];
                    short rs = inScratch[idx + 5];
                    short lrs = inChannels > 6 ? inScratch[idx + 6] : 0;
                    short rrs = inChannels > 7 ? inScratch[idx + 7] : 0;
                    idx += inChannels;
                    float left = 0.72f * fl + 1.15f * fc + 0.42f * ls + 0.30f * lrs;
                    float right = 0.72f * fr + 1.15f * fc + 0.42f * rs + 0.30f * rrs;
                    processStereoSampleToArray(preset, left, right, outScratch, oIdx);
                    oIdx += 2;
                }
            } else {
                int idx = 0;
                for (int i = 0; i < frameCount; i++) {
                    float left = inScratch[idx];
                    float right = inScratch[idx + 1];
                    processStereoSampleToArray(preset, left, right, outScratch, idx);
                    idx += 2;
                }
            }
            out.asShortBuffer().put(outScratch, 0, outSamples);
            out.position(outSamples * 2);
        }
        totalFramesProcessed.addAndGet(frameCount);
        inputBuffer.position(position + frameCount * frameBytes);
        out.flip();
    }

    private void processStereoSampleToArray(int preset, float left, float right, short[] dst, int offset) {
        if (preset == V75AudioPreset.PRESET_VOCAL) {
            left = bq2L.process(bq1L.process(left)) * 0.92f;
            right = bq2R.process(bq1R.process(right)) * 0.92f;
            left = softLimit(left);
            right = softLimit(right);
        } else if (preset == V75AudioPreset.PRESET_CINEMA) {
            left = bq2L.process(bq1L.process(left)) * 0.88f;
            right = bq2R.process(bq1R.process(right)) * 0.88f;
            // M/S 声场拓宽：仅增强侧声道 +25%，保持中置对白清晰扎实
            float mid = 0.5f * (left + right);
            float side = 0.5f * (left - right) * 1.25f;
            left = softLimit(mid + side);
            right = softLimit(mid - side);
        } else if (preset == V75AudioPreset.PRESET_NIGHT) {
            float gain = computeNightGain(left, right);
            left *= gain;
            right *= gain;
        }
        dst[offset] = clampShort(left);
        dst[offset + 1] = clampShort(right);
    }

    private static float softLimit(float x) {
        final float limit = 29491f; // ~ -0.9 dBFS
        float ax = Math.abs(x);
        if (ax <= limit) return x;
        float excess = (ax - limit) / 32768f;
        float limited = limit + (32767f - limit) * (excess / (1f + excess));
        return x >= 0 ? limited : -limited;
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

    /**
     * 标准 RBJ Audio EQ Cookbook 二阶 Biquad 滤波器
     */
    private static final class Biquad {
        float b0 = 1f, b1 = 0f, b2 = 0f, a1 = 0f, a2 = 0f;
        float z1 = 0f, z2 = 0f;

        void reset() {
            z1 = 0f;
            z2 = 0f;
        }

        void copyCoeffsFrom(Biquad other) {
            this.b0 = other.b0;
            this.b1 = other.b1;
            this.b2 = other.b2;
            this.a1 = other.a1;
            this.a2 = other.a2;
        }

        void setPeaking(int sampleRate, double freq, double q, double gainDb) {
            double a = Math.pow(10.0, gainDb / 40.0);
            double w0 = 2.0 * Math.PI * freq / sampleRate;
            double cosW = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * q);
            double nb0 = 1.0 + alpha * a;
            double nb1 = -2.0 * cosW;
            double nb2 = 1.0 - alpha * a;
            double na0 = 1.0 + alpha / a;
            double na1 = -2.0 * cosW;
            double na2 = 1.0 - alpha / a;
            normalize(nb0, nb1, nb2, na0, na1, na2);
        }

        void setLowShelf(int sampleRate, double freq, double q, double gainDb) {
            double a = Math.pow(10.0, gainDb / 40.0);
            double w0 = 2.0 * Math.PI * freq / sampleRate;
            double cosW = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * q);
            double twoSqrtAAlpha = 2.0 * Math.sqrt(a) * alpha;
            double nb0 = a * ((a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha);
            double nb1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW);
            double nb2 = a * ((a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha);
            double na0 = (a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha;
            double na1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW);
            double na2 = (a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha;
            normalize(nb0, nb1, nb2, na0, na1, na2);
        }

        void setHighShelf(int sampleRate, double freq, double q, double gainDb) {
            double a = Math.pow(10.0, gainDb / 40.0);
            double w0 = 2.0 * Math.PI * freq / sampleRate;
            double cosW = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * q);
            double twoSqrtAAlpha = 2.0 * Math.sqrt(a) * alpha;
            double nb0 = a * ((a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha);
            double nb1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW);
            double nb2 = a * ((a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha);
            double na0 = (a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha;
            double na1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW);
            double na2 = (a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha;
            normalize(nb0, nb1, nb2, na0, na1, na2);
        }

        private void normalize(double nb0, double nb1, double nb2, double na0, double na1, double na2) {
            b0 = (float) (nb0 / na0);
            b1 = (float) (nb1 / na0);
            b2 = (float) (nb2 / na0);
            a1 = (float) (na1 / na0);
            a2 = (float) (na2 / na0);
        }

        float process(float in) {
            float out = b0 * in + z1;
            z1 = b1 * in - a1 * out + z2;
            z2 = b2 * in - a2 * out;
            return out;
        }
    }
}
