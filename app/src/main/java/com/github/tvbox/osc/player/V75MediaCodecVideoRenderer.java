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
 * - Detects Dolby Vision Profile 5 (IPTPQc2) and triggers V75GlRenderView GPU color-space correction automatically.
 * - Enforces PTS-deduplicated 30fps even-frame pacing on >=1440p >45fps streams via skipOutputBuffer
 *   with an automatic zero-render watchdog so black screens are impossible.
 */
public class V75MediaCodecVideoRenderer extends MediaCodecVideoRenderer {

    private static volatile boolean sLastHalfRateActive = false;
    private boolean halfRatePacingActive = false;
    private long halfRateFrameSeq = 0L;
    private long lastEvaluatedPtsUs = C.TIME_UNSET;
    private boolean skipCurrentFrame = false;
    private long renderedByUsCount = 0L;
    private boolean ptsRateVerified = false;
    private long lastPtsSampleUs = C.TIME_UNSET;
    private int highFpsIntervalHits = 0;
    private int lowFpsIntervalHits = 0;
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

    private void resetPacingState(boolean clearPtsVerification) {
        halfRateFrameSeq = 0L;
        lastEvaluatedPtsUs = C.TIME_UNSET;
        skipCurrentFrame = false;
        renderedByUsCount = 0L;
        lastPtsSampleUs = C.TIME_UNSET;
        if (clearPtsVerification) {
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
        halfRatePacingActive = V75SmoothGuard.shouldHalfRatePace(format) && !hardwareDvDecoder;
        resetPacingState(true);
        sLastHalfRateActive = halfRatePacingActive;
        AppLogRecorder.get().record("V75Decoder",
                "VideoCodec=" + (codecInfo != null ? codecInfo.name : "unknown")
                        + " " + format.width + "x" + format.height
                        + "@" + format.frameRate + "fps"
                        + " dvProfile=" + dvProfile
                        + " glDv5=" + V75DolbyVisionHelper.isProfile5Active()
                        + " smoothGuard=" + V75SmoothGuard.isEnabled()
                        + " halfRatePace=" + halfRatePacingActive);
        return config;
    }

    @Override
    protected void onPositionReset(long positionUs, boolean joining) throws ExoPlaybackException {
        // Same-stream seek / rebuffer resume: keep verified PTS rate so 30fps pacing engages at 0ms
        resetPacingState(false);
        super.onPositionReset(positionUs, joining);
    }

    @Override
    protected void onDisabled() {
        lastFormatWidth = -1;
        lastFormatHeight = -1;
        lastFormatFps = Format.NO_VALUE;
        currentHardwareDvDecoder = false;
        resetPacingState(true);
        super.onDisabled();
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
        if (format != null && (format.width != lastFormatWidth || format.height != lastFormatHeight || Float.compare(format.frameRate, lastFormatFps) != 0)) {
            lastFormatWidth = format.width;
            lastFormatHeight = format.height;
            lastFormatFps = format.frameRate;
            halfRatePacingActive = V75SmoothGuard.shouldHalfRatePace(format) && !currentHardwareDvDecoder;
            resetPacingState(true);
            sLastHalfRateActive = halfRatePacingActive;
        }
        if (halfRatePacingActive && codec != null && !isDecodeOnlyBuffer && !isLastBuffer) {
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
                                "halfRatePace confirmed by real PTS (highHits=" + highFpsIntervalHits + ")");
                    } else if (lowFpsIntervalHits >= 4) {
                        halfRatePacingActive = false;
                        sLastHalfRateActive = false;
                        skipCurrentFrame = false;
                        AppLogRecorder.get().record("V75Decoder",
                                "halfRatePace disabled: real PTS <=43fps (lowHits=" + lowFpsIntervalHits + ")");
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
        if (processed && halfRatePacingActive) {
            renderedByUsCount++;
            lastEvaluatedPtsUs = C.TIME_UNSET;
        }
        return processed;
    }
}
