package com.github.tvbox.osc.player;

import android.content.Context;
import android.media.MediaCrypto;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Handler;

import androidx.annotation.Nullable;

import com.github.tvbox.osc.util.AppLogRecorder;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.ExoPlaybackException;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.mediacodec.MediaCodecAdapter;
import com.google.android.exoplayer2.mediacodec.MediaCodecInfo;
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector;
import com.google.android.exoplayer2.mediacodec.MediaCodecUtil;
import com.google.android.exoplayer2.util.MimeTypes;
import com.google.android.exoplayer2.video.MediaCodecVideoRenderer;
import com.google.android.exoplayer2.video.VideoRendererEventListener;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * Custom ExoPlayer video renderer for Huawei Smart Screen V75 (Honghu 818 / Android 10).
 * - Routes Dolby Vision Profile 7/8 to native HEVC (OMX.hisi.video.decoder.hevc) for HDR10 base layer.
 * - Detects Dolby Vision Profile 5 (IPTPQc2) when no hardware DV decoder is used and triggers GL correction.
 * - Layer 0 (always-on, zero quality loss): requests real-time KEY_PRIORITY=0 and safe KEY_OPERATING_RATE
 *   for 4K >=45fps streams so Hisilicon VDEC avoids power-saving downclocking.
 * - Layer 1 + Layer 2 ("流畅模式", per-video manual toggle, default OFF):
 *   * Layer 1 (V75PreDecodeFilterMediaSource) drops non-reference B-frames BEFORE MediaCodec decode.
 *   * Layer 2 fallback engages uniform 30fps output pacing only if the stream has 0 non-ref B-frames.
 *   * Overload auto-fuse: disengages smooth mode if decoder drops still >= 15% over a 120-frame window,
 *     preventing double-dropping regression.
 */
public class V75MediaCodecVideoRenderer extends MediaCodecVideoRenderer {

    private static final int SETTLE_FRAMES = 120;
    private static final int FUSE_WINDOW_FRAMES = 120;
    private static final int FUSE_DROP_THRESHOLD_PCT = 15;
    private static final int FALLBACK_CHECK_FRAMES = 120;

    private static volatile boolean sLastHalfRateActive = false;
    private static volatile float sMeasuredFps = -1f;

    private long fpsWindowStartMs = 0L;
    private int fpsWindowFrames = 0;

    private boolean streamEligibleForSmooth = false;
    private boolean lastObservedSmoothEnabled = false;
    private boolean halfRatePacingActive = false;
    private long halfRateFrameSeq = 0L;
    private long lastEvaluatedPtsUs = C.TIME_UNSET;
    private boolean skipCurrentFrame = false;
    private long renderedByUsCount = 0L;

    private int settleFramesRemaining = SETTLE_FRAMES;
    private int enableElapsedFrames = 0;
    private long preDropBaselineAtEnable = 0L;
    private int windowFrames = 0;
    private int windowDroppedFrames = 0;

    private boolean currentHardwareDvDecoder = false;
    private int lastFormatWidth = -1;
    private int lastFormatHeight = -1;
    private float lastFormatFps = Format.NO_VALUE;

    public static boolean isLastHalfRateActive() {
        return sLastHalfRateActive;
    }

    public static float getMeasuredFps() {
        return sMeasuredFps;
    }

    public V75MediaCodecVideoRenderer(
            Context context,
            MediaCodecAdapter.Factory codecAdapterFactory,
            MediaCodecSelector mediaCodecSelector,
            long allowedJoiningTimeMs,
            boolean enableDecoderFallback,
            @Nullable Handler eventHandler,
            @Nullable VideoRendererEventListener eventListener,
            int maxDroppedFramesToNotify) {
        super(context, codecAdapterFactory, mediaCodecSelector, allowedJoiningTimeMs,
                enableDecoderFallback, eventHandler, eventListener, maxDroppedFramesToNotify);
    }

    private void resetSmoothTracking(boolean clearPacing) {
        halfRateFrameSeq = 0L;
        lastEvaluatedPtsUs = C.TIME_UNSET;
        skipCurrentFrame = false;
        renderedByUsCount = 0L;
        settleFramesRemaining = SETTLE_FRAMES;
        windowFrames = 0;
        windowDroppedFrames = 0;
        if (clearPacing) {
            halfRatePacingActive = false;
            sLastHalfRateActive = false;
            enableElapsedFrames = 0;
            preDropBaselineAtEnable = V75SmoothGuard.getPreDecodeDroppedCount();
        }
    }

    @Override
    protected List<MediaCodecInfo> getDecoderInfos(
            MediaCodecSelector mediaCodecSelector,
            Format format,
            boolean requiresSecureDecoder) throws MediaCodecUtil.DecoderQueryException {
        int dvProfile = V75DolbyVisionHelper.detectProfile(format);
        if (dvProfile == 7 || dvProfile == 8 || dvProfile == 4) {
            List<MediaCodecInfo> hevcDecoders =
                    mediaCodecSelector.getDecoderInfos(MimeTypes.VIDEO_H265, requiresSecureDecoder, false);
            if (hevcDecoders != null && !hevcDecoders.isEmpty()) {
                return hevcDecoders;
            }
        }
        return super.getDecoderInfos(mediaCodecSelector, format, requiresSecureDecoder);
    }

    @Override
    protected MediaCodecAdapter.Configuration getMediaCodecConfiguration(
            MediaCodecInfo codecInfo,
            Format format,
            @Nullable MediaCrypto crypto,
            float codecOperatingRate) {
        MediaCodecAdapter.Configuration config =
                super.getMediaCodecConfiguration(codecInfo, format, crypto, codecOperatingRate);
        int dvProfile = V75DolbyVisionHelper.detectProfile(format);
        String cName = (codecInfo != null && codecInfo.name != null) ? codecInfo.name.toLowerCase(java.util.Locale.US) : "";
        boolean hardwareDvDecoder = cName.contains("dolby-vision") || cName.contains("dolbyvision") || cName.contains(".dv.");
        boolean isSoftware = cName.startsWith("omx.google.") || cName.startsWith("c2.android.");
        if (dvProfile == 5 && !hardwareDvDecoder) {
            V75DolbyVisionHelper.notifyProfile5Detected();
        } else {
            V75DolbyVisionHelper.setProfile5Active(false);
        }

        // Layer 0 (zero quality loss): hint real-time priority only; never force KEY_OPERATING_RATE
        // on Honghu 818 (Android 10), which triggers clock jitter on 4K 49/50fps streams (err -22).
        if (config != null && config.mediaFormat != null && !isSoftware && format != null
                && (format.width >= 2500 || format.height >= 1400)
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                config.mediaFormat.setInteger(MediaFormat.KEY_PRIORITY, 0);
            } catch (Throwable ignored) {
            }
        }

        currentHardwareDvDecoder = hardwareDvDecoder;
        lastFormatWidth = format != null ? format.width : -1;
        lastFormatHeight = format != null ? format.height : -1;
        lastFormatFps = format != null ? format.frameRate : Format.NO_VALUE;
        streamEligibleForSmooth = V75SmoothGuard.shouldSmoothModeApply(format) && !hardwareDvDecoder && dvProfile == 0;
        V75SmoothGuard.setCurrentVideoEligible(streamEligibleForSmooth);
        lastObservedSmoothEnabled = V75SmoothGuard.isEnabled();
        resetSmoothTracking(true);

        AppLogRecorder.get().record("V75Decoder",
                "VideoCodec=" + (codecInfo != null ? codecInfo.name : "unknown")
                        + " " + (format != null ? format.width : 0) + "x" + (format != null ? format.height : 0)
                        + "@" + (format != null ? format.frameRate : -1f) + "fps"
                        + " dvProfile=" + dvProfile
                        + " glDv5=" + V75DolbyVisionHelper.isProfile5Active()
                        + " smoothEligible=" + streamEligibleForSmooth
                        + " smoothMode=" + lastObservedSmoothEnabled);
        return config;
    }

    @Override
    protected void onPositionReset(long positionUs, boolean joining) throws ExoPlaybackException {
        // Preserve per-video smooth mode across seek/rebuffer, but reset overload fuse & FPS window
        fpsWindowStartMs = 0L;
        fpsWindowFrames = 0;
        resetSmoothTracking(false);
        super.onPositionReset(positionUs, joining);
    }

    @Override
    protected void onProcessedOutputBuffer(long presentationTimeUs) {
        super.onProcessedOutputBuffer(presentationTimeUs);
        long nowMs = android.os.SystemClock.elapsedRealtime();
        if (fpsWindowStartMs == 0L) {
            fpsWindowStartMs = nowMs;
            fpsWindowFrames = 1;
        } else {
            fpsWindowFrames++;
            long elapsed = nowMs - fpsWindowStartMs;
            if (elapsed >= 1000L) {
                sMeasuredFps = (fpsWindowFrames * 1000f) / (float) elapsed;
                fpsWindowStartMs = nowMs;
                fpsWindowFrames = 0;
            }
        }
    }

    @Override
    protected void onDisabled() {
        lastFormatWidth = -1;
        lastFormatHeight = -1;
        lastFormatFps = Format.NO_VALUE;
        currentHardwareDvDecoder = false;
        streamEligibleForSmooth = false;
        lastObservedSmoothEnabled = false;
        fpsWindowStartMs = 0L;
        fpsWindowFrames = 0;
        sMeasuredFps = -1f;
        resetSmoothTracking(true);
        V75SmoothGuard.resetForNewVideo();
        super.onDisabled();
    }

    @Override
    protected void dropOutputBuffer(MediaCodecAdapter codec, int index, long presentationTimeUs) {
        if (halfRatePacingActive && streamEligibleForSmooth && V75SmoothGuard.isEnabled() && settleFramesRemaining <= 0) {
            windowDroppedFrames++;
        }
        super.dropOutputBuffer(codec, index, presentationTimeUs);
    }

    @Override
    protected boolean processOutputBuffer(
            long positionUs,
            long elapsedRealtimeUs,
            @Nullable MediaCodecAdapter codec,
            @Nullable ByteBuffer buffer,
            int bufferIndex,
            int bufferFlags,
            int sampleCount,
            long bufferPresentationTimeUs,
            boolean isDecodeOnlyBuffer,
            boolean isLastBuffer,
            Format format) throws ExoPlaybackException {
        if (format != null && (format.width != lastFormatWidth
                || format.height != lastFormatHeight
                || Float.compare(format.frameRate, lastFormatFps) != 0)) {
            lastFormatWidth = format.width;
            lastFormatHeight = format.height;
            lastFormatFps = format.frameRate;
            int dvProfile = V75DolbyVisionHelper.detectProfile(format);
            streamEligibleForSmooth = V75SmoothGuard.shouldSmoothModeApply(format) && !currentHardwareDvDecoder && dvProfile == 0;
            V75SmoothGuard.setCurrentVideoEligible(streamEligibleForSmooth);
            resetSmoothTracking(true);
        }

        boolean smoothEnabled = streamEligibleForSmooth && V75SmoothGuard.isEnabled();
        if (smoothEnabled != lastObservedSmoothEnabled) {
            lastObservedSmoothEnabled = smoothEnabled;
            resetSmoothTracking(true);
        }

        if (smoothEnabled && codec != null && !isDecodeOnlyBuffer && !isLastBuffer) {
            // If Layer 1 pre-decode filter is actively dropping non-ref B-frames, never stack Layer 2 pacing on top
            boolean layer1Active = (V75SmoothGuard.getPreDecodeDroppedCount() - preDropBaselineAtEnable) > 0L;
            if (layer1Active && halfRatePacingActive) {
                halfRatePacingActive = false;
                sLastHalfRateActive = false;
                skipCurrentFrame = false;
            }

            if (halfRatePacingActive && bufferPresentationTimeUs != lastEvaluatedPtsUs) {
                lastEvaluatedPtsUs = bufferPresentationTimeUs;
                long seq = halfRateFrameSeq++;
                if (seq >= 12L && renderedByUsCount == 0L) {
                    halfRatePacingActive = false;
                    sLastHalfRateActive = false;
                    skipCurrentFrame = false;
                    V75SmoothGuard.triggerAutoFuse(100);
                } else {
                    skipCurrentFrame = (seq & 1L) == 1L;
                }
            }
            if (skipCurrentFrame) {
                skipOutputBuffer(codec, bufferIndex, bufferPresentationTimeUs);
                lastEvaluatedPtsUs = C.TIME_UNSET;
                skipCurrentFrame = false;
                return true;
            }
        } else if (halfRatePacingActive || sLastHalfRateActive || skipCurrentFrame) {
            halfRatePacingActive = false;
            sLastHalfRateActive = false;
            skipCurrentFrame = false;
        }

        boolean processed = super.processOutputBuffer(
                positionUs,
                elapsedRealtimeUs,
                codec,
                buffer,
                bufferIndex,
                bufferFlags,
                sampleCount,
                bufferPresentationTimeUs,
                isDecodeOnlyBuffer,
                isLastBuffer,
                format);

        if (processed && smoothEnabled && !isDecodeOnlyBuffer && !isLastBuffer) {
            if (halfRatePacingActive) {
                renderedByUsCount++;
                lastEvaluatedPtsUs = C.TIME_UNSET;
            }
            enableElapsedFrames++;
            boolean layer1Active = (V75SmoothGuard.getPreDecodeDroppedCount() - preDropBaselineAtEnable) > 0L;

            // Layer 2 fallback: if 120 frames elapsed with 0 pre-decode B-frame drops, engage uniform 30fps pacing
            if (!layer1Active && !halfRatePacingActive && enableElapsedFrames >= FALLBACK_CHECK_FRAMES) {
                halfRatePacingActive = true;
                sLastHalfRateActive = true;
                halfRateFrameSeq = 0L;
                renderedByUsCount = 0L;
                lastEvaluatedPtsUs = C.TIME_UNSET;
                skipCurrentFrame = false;
                settleFramesRemaining = SETTLE_FRAMES;
                windowFrames = 0;
                windowDroppedFrames = 0;
                AppLogRecorder.get().record("V75Decoder",
                        "Smooth mode fallback: no non-ref B-frames found, engaged uniform 30fps pacing");
            }

            // Overload auto-fuse: ONLY guard Layer 2 (post-decode half-rate pacing) against double-dropping.
            // Never auto-disable Layer 1 (pre-decode non-ref B-frame filter), which genuinely reduces decoder load.
            if (halfRatePacingActive && !layer1Active) {
                if (settleFramesRemaining > 0) {
                    settleFramesRemaining--;
                } else {
                    windowFrames++;
                    if (windowFrames >= FUSE_WINDOW_FRAMES) {
                        int dropPct = (windowDroppedFrames * 100) / windowFrames;
                        if (dropPct >= FUSE_DROP_THRESHOLD_PCT) {
                            halfRatePacingActive = false;
                            sLastHalfRateActive = false;
                            skipCurrentFrame = false;
                            lastObservedSmoothEnabled = false;
                            V75SmoothGuard.triggerAutoFuse(dropPct);
                        }
                        windowFrames = 0;
                        windowDroppedFrames = 0;
                    }
                }
            }
        }
        return processed;
    }
}
