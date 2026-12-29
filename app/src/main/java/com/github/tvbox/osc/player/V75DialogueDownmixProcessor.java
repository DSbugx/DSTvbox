package com.github.tvbox.osc.player;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Downmixes 5.1 (6ch) / 7.1 (8ch) PCM audio into crisp 2.0 stereo with boosted Center-channel
 * dialogue so Huawei V75 built-in speakers never lose human voices on surround Blu-ray tracks.
 */
public final class V75DialogueDownmixProcessor extends BaseAudioProcessor {

    private final AtomicInteger lastInputChannels = new AtomicInteger(0);
    private final AtomicLong totalFramesProcessed = new AtomicLong(0);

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
        if (ch < 6) {
            return AudioFormat.NOT_SET;
        }
        return new AudioFormat(inputAudioFormat.sampleRate, 2, C.ENCODING_PCM_16BIT);
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int inChannels = inputAudioFormat.channelCount;
        int position = inputBuffer.position();
        int limit = inputBuffer.limit();
        int frameBytes = inChannels * 2;
        int frameCount = (limit - position) / frameBytes;
        if (frameCount <= 0) return;

        ByteBuffer out = replaceOutputBuffer(frameCount * 4);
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
            out.putShort(clampShort(left));
            out.putShort(clampShort(right));
        }
        totalFramesProcessed.addAndGet(frameCount);
        inputBuffer.position(position + frameCount * frameBytes);
        out.flip();
    }

    private static short clampShort(float v) {
        if (v > 32767f) return 32767;
        if (v < -32768f) return -32768;
        return (short) Math.round(v);
    }
}
