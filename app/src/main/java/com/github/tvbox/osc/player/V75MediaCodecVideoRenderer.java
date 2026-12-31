package com.github.tvbox.osc.player;

import android.content.Context;
import android.media.MediaCrypto;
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
 * - Routes Dolby Vision Profile 7/8 to native HEVC (OMX.hisi.video.decoder.hevc) for accurate HDR10 base layer playback.
 * - Detects Dolby Vision Profile 5 (IPTPQc2) when no hardware DV decoder is used and triggers V75GlRenderView correction.
 * - Adaptive Drop-Rate Guard: lets Honghu 818 play 4K60 streams at full native 60fps when hardware keeps up
 *   (e.g. 3840x1608 8-bit/HDR10, 3840x2160 8-bit), and automatically latches into uniform 30fps pacing only if
 *   2 consecutive 120-frame post-warmup windows exceed 15% real frame drops, with a zero-render watchdog.
 */
public class V75MediaCodecVideoRenderer extends MediaCodecVideoRenderer {

    private static final int WARMUP_FRAMES = 180;
    private static final int DROP_WINDOW_FRAMES = 120;
    private static final int DROP_THRESHOLD_PCT = 15;
    private static final int REQUIRED_HIGH_DROP_WINDOWS = 2;

    private static volatile boolean sLastHalfRateActive = false;

    private boolean adaptiveGuardCandidate = false;
    private boolean halfRatePacingActive = false;
    private long halfRateFrameSeq = 0L;
    private long lastEvaluatedPtsUs = C.TIME_UNSET;
    private boolean skipCurrentFrame = false;
    private long renderedByUsCount = 0L;

    private boolean ptsRateVerified = false;
    private long lastPtsSampleUs = C.TIME_UNSET;
    private int highFpsIntervalHits = 0;
    private int lowFpsIntervalHits = 0;

    private int warmupFramesRemaining = WARMUP_FRAMES;
    private int windowFrames = 0;
    private int windowDroppedFrames = 0;
    private int consecutiveHighDropWindows = 0;

    private boolean currentHardwareDvDecoder = false;
    private int lastFormatWidth = -1;
    private int lastFormatHeight = -1;
    private float lastFormatFps = Format.NO_VALUE;

    public static boolean isLastHalfRateActive() {
        return sLastHalfRateActive;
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

    private void resetPacingState(boolean clearVerificationAndLatch) {
        halfRateFrameSeq = 0L;
        lastEvaluatedPtsUs = C.TIME_UNSET;
        skipCurrentFrame = false;
        renderedByUsCount = 0L;
        lastPtsSampleUs = C.TIME_UNSET;
        warmupFramesRemaining = WARMUP_FRAMES;
        windowFrames = 0;
        windowDroppedFrames = 0;
        consecutiveHighDropWindows = 0;
        if (clearVerificationAndLatch) {
            halfRatePacingActive = false;
            sLastHalfRateActive = false;
            ptsRateVerified = false;
            highFpsIntervalHits = 0;
            lowFpsIntervalHits = 0;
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
        if (dvProfile == 5 && !hardwareDvDecoder) {
            V75DolbyVisionHelper.notifyProfile5Detected();
        } else {
            // Hardware DV decoder (e.g. OMX.hisi.video.decoder.dolby-vision) already converts IPTPqC2 to RGB/BT.2020;
            // never apply the GL DV5 shader a second time (which caused cyan/blue-green color inversion).
            V75DolbyVisionHelper.setProfile5Active(false);
        }
        currentHardwareDvDecoder = hardwareDvDecoder;
        lastFormatWidth = format != null ? format.width : -1;
        lastFormatHeight = format != null ? format.height : -1;
        lastFormatFps = format != null ? format.frameRate : Format.NO_VALUE;
        adaptiveGuardCandidate = V75SmoothGuard.shouldHalfRatePace(format) && !hardwareDvDecoder;
        resetPacingState(true);
        AppLogRecorder.get().record("V75Decoder",
                "VideoCodec=" + (codecInfo != null ? codecInfo.name : "unknown")
                        + " " + (format != null ? format.width : 0) + "x" + (format != null ? format.height : 0)
                        + "@" + (format != null ? format.frameRate : -1f) + "fps"
                        + " dvProfile=" + dvProfile
                        + " glDv5=" + V75DolbyVisionHelper.isProfile5Active()
                        + " smoothGuard=" + V75SmoothGuard.isEnabled()
                        + " adaptiveCandidate=" + adaptiveGuardCandidate);
        return config;
    }

    @Override
    protected void onPositionReset(long positionUs, boolean joining) throws ExoPlaybackException {
        // Same-stream seek / rebuffer resume:
        // - If 30fps guard is already latched, keep it active (0ms resume)
        // - If still native 60fps, reset drop window & warmup grace so transient seek drops never falsely trigger
        resetPacingState(false);
        super.onPositionReset(positionUs, joining);
    }

    @Override
    protected void onDisabled() {
        lastFormatWidth = -1;
        lastFormatHeight = -1;
        lastFormatFps = Format.NO_VALUE;
        currentHardwareDvDecoder = false;
        adaptiveGuardCandidate = false;
        resetPacingState(true);
        super.onDisabled();
    }

    @Override
    protected void dropOutputBuffer(MediaCodecAdapter codec, int index, long presentationTimeUs) {
        if (adaptiveGuardCandidate && ptsRateVerified && !halfRatePacingActive && warmupFramesRemaining <= 0) {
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
            adaptiveGuardCandidate = V75SmoothGuard.shouldHalfRatePace(format) && !currentHardwareDvDecoder;
            resetPacingState(true);
        }

        if (adaptiveGuardCandidate && codec != null && !isDecodeOnlyBuffer && !isLastBuffer) {
            if (!ptsRateVerified) {
                if (bufferPresentationTimeUs != lastPtsSampleUs) {
                    if (lastPtsSampleUs != C.TIME_UNSET) {
                        long deltaUs = bufferPresentationTimeUs - lastPtsSampleUs;
                        if (deltaUs > 0L && deltaUs < 500_000L) {
                            if (deltaUs < 23_000L) {
                                highFpsIntervalHits++;
                            } else {
                                lowFpsIntervalHits++;
                            }
                        }
                    }
                    lastPtsSampleUs = bufferPresentationTimeUs;
                    if (highFpsIntervalHits >= 4) {
                        ptsRateVerified = true;
                        AppLogRecorder.get().record("V75Decoder",
                                "Adaptive smoothGuard armed by real PTS (native 60fps monitoring)");
                    } else if (lowFpsIntervalHits >= 4) {
                        adaptiveGuardCandidate = false;
                        resetPacingState(true);
                        AppLogRecorder.get().record("V75Decoder",
                                "Adaptive smoothGuard disarmed: real PTS <=43fps (lowHits=" + lowFpsIntervalHits + ")");
                    }
                }
            }

            if (halfRatePacingActive && ptsRateVerified && bufferPresentationTimeUs != lastEvaluatedPtsUs) {
                lastEvaluatedPtsUs = bufferPresentationTimeUs;
                long seq = halfRateFrameSeq++;
                if (seq >= 12L && renderedByUsCount == 0L) {
                    // Fail-safe watchdog: if 12 frames passed without rendering, auto-disable pacing
                    halfRatePacingActive = false;
                    sLastHalfRateActive = false;
                    adaptiveGuardCandidate = false;
                    skipCurrentFrame = false;
                    AppLogRecorder.get().record("V75Decoder", "halfRatePace auto-disabled by zero-render watchdog");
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

        if (processed) {
            if (halfRatePacingActive) {
                renderedByUsCount++;
                lastEvaluatedPtsUs = C.TIME_UNSET;
            } else if (adaptiveGuardCandidate && ptsRateVerified && !isDecodeOnlyBuffer && !isLastBuffer) {
                if (warmupFramesRemaining > 0) {
                    warmupFramesRemaining--;
                } else {
                    windowFrames++;
                    if (windowFrames >= DROP_WINDOW_FRAMES) {
                        int dropPct = (windowDroppedFrames * 100) / windowFrames;
                        if (dropPct >= DROP_THRESHOLD_PCT) {
                            consecutiveHighDropWindows++;
                            if (consecutiveHighDropWindows >= REQUIRED_HIGH_DROP_WINDOWS) {
                                halfRatePacingActive = true;
                                sLastHalfRateActive = true;
                                halfRateFrameSeq = 0L;
                                renderedByUsCount = 0L;
                                lastEvaluatedPtsUs = C.TIME_UNSET;
                                skipCurrentFrame = false;
                                AppLogRecorder.get().record("V75Decoder",
                                        "Adaptive smoothGuard ENGAGED (30fps latched) | windowDrop=" + dropPct + "%");
                            }
                        } else {
                            consecutiveHighDropWindows = 0;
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
