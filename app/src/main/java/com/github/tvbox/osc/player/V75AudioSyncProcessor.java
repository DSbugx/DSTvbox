package com.github.tvbox.osc.player;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;

/**
 * 华为智慧屏 V75 纯 Java 16-bit PCM 双向音画同步处理器（±500ms，50ms 步进，零视频队列干扰）。
 *
 * 原理说明：
 * - 不篡改 MediaCodecVideoRenderer 输出时间戳，彻底规避鸿鹄 818 仅 4-8 帧 HEVC 输出队列死锁；
 * - ExoPlayer DefaultAudioSink 以提交的输入字节校验连续性，以 AudioTrack 实际输出帧推进主时钟；
 * - offset > 0（声音延后）：插入对应时长静音帧，AudioTrack 输出头前移使画面超前声音 offset ms；
 * - offset < 0（声音提前）：丢弃对应时长输入 PCM 帧，使声音超前画面 |offset| ms；
 * - 500ms @ 48kHz / 16-bit / 2ch 仅占 ~96 KB 临时缓冲，Seek/切集 onFlush() 自动清零重对齐。
 */
public final class V75AudioSyncProcessor extends BaseAudioProcessor {

    public static final int MIN_OFFSET_MS = -500;
    public static final int MAX_OFFSET_MS = 500;
    public static final int STEP_MS = 50;

    private static final int MAX_SILENCE_CHUNK_MS = 100;

    private static volatile int targetOffsetMs = 0;

    private int sampleRate = 48000;
    private int bytesPerFrame = 4;
    private long appliedOffsetFrames = 0L;

    public static int getOffsetMs() {
        return targetOffsetMs;
    }

    public static void setOffsetMs(int offsetMs) {
        int clamped = Math.max(MIN_OFFSET_MS, Math.min(MAX_OFFSET_MS, offsetMs));
        targetOffsetMs = clamped;
    }

    public static void resetOffset() {
        targetOffsetMs = 0;
    }

    public static String formatOffsetLabel(int offsetMs) {
        if (offsetMs == 0) return "0 ms (默认)";
        return (offsetMs > 0 ? "+" : "") + offsetMs + " ms";
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat) throws UnhandledAudioFormatException {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount <= 0) {
            return AudioFormat.NOT_SET;
        }
        this.sampleRate = inputAudioFormat.sampleRate > 0 ? inputAudioFormat.sampleRate : 48000;
        this.bytesPerFrame = inputAudioFormat.channelCount * 2;
        this.appliedOffsetFrames = 0L;
        return inputAudioFormat;
    }

    @Override
    protected void onFlush() {
        this.appliedOffsetFrames = 0L;
    }

    @Override
    protected void onReset() {
        this.appliedOffsetFrames = 0L;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int remainingBytes = inputBuffer.remaining();
        if (remainingBytes <= 0 || bytesPerFrame <= 0) {
            return;
        }
        int inputFrames = remainingBytes / bytesPerFrame;
        if (inputFrames <= 0) {
            inputBuffer.position(inputBuffer.limit());
            return;
        }

        long targetFrames = ((long) targetOffsetMs * (long) sampleRate) / 1000L;
        long deltaFrames = targetFrames - appliedOffsetFrames;

        if (deltaFrames == 0L) {
            ByteBuffer out = replaceOutputBuffer(remainingBytes);
            out.put(inputBuffer);
            out.flip();
            return;
        }

        if (deltaFrames > 0L) {
            // 声音延后：分块插入静音帧，避免单次分配过大缓冲区
            long maxChunkFrames = Math.max(1L, ((long) MAX_SILENCE_CHUNK_MS * (long) sampleRate) / 1000L);
            int insertFrames = (int) Math.min(deltaFrames, maxChunkFrames);
            int silenceBytes = insertFrames * bytesPerFrame;
            ByteBuffer out = replaceOutputBuffer(silenceBytes + remainingBytes);
            for (int i = 0; i < silenceBytes; i++) {
                out.put((byte) 0);
            }
            out.put(inputBuffer);
            out.flip();
            appliedOffsetFrames += insertFrames;
            return;
        }

        // deltaFrames < 0：声音提前，丢弃对应帧数的输入 PCM
        int dropFrames = (int) Math.min((long) inputFrames, -deltaFrames);
        int dropBytes = dropFrames * bytesPerFrame;
        inputBuffer.position(inputBuffer.position() + dropBytes);
        appliedOffsetFrames -= dropFrames;

        int leftBytes = inputBuffer.remaining();
        if (leftBytes > 0) {
            ByteBuffer out = replaceOutputBuffer(leftBytes);
            out.put(inputBuffer);
            out.flip();
        }
    }
}
