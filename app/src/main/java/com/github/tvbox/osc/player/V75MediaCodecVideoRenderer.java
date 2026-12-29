package com.github.tvbox.osc.player;

import android.content.Context;
import android.media.MediaCrypto;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Handler;

import androidx.annotation.Nullable;

import com.github.tvbox.osc.util.AppLogRecorder;
import com.google.android.exoplayer2.ExoPlaybackException;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.mediacodec.MediaCodecAdapter;
import com.google.android.exoplayer2.mediacodec.MediaCodecInfo;
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector;
import com.google.android.exoplayer2.video.MediaCodecVideoRenderer;
import com.google.android.exoplayer2.video.VideoRendererEventListener;

/**
 * Custom ExoPlayer video renderer tuned for Huawei Smart Screen V75 (Honghu 818 / Android 10):
 * 1. Injects MediaFormat.KEY_PRIORITY = 0 (highest realtime priority) for hardware MediaCodec.
 * 2. When V75SmoothGuard is ON and stream is >= 1440p & > 45fps, uniformly drops alternate output
 *    frames to deliver a rock-solid 30fps cadence for V75's native 120Hz MEMC instead of erratic ~44fps judder.
 */
public class V75MediaCodecVideoRenderer extends MediaCodecVideoRenderer {

    private boolean smoothPace30Active = false;
    private boolean dropAlternateFrame = false;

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

    @Override
    protected MediaCodecAdapter.Configuration getMediaCodecConfiguration(
            MediaCodecInfo codecInfo,
            Format format,
            @Nullable MediaCrypto crypto,
            float codecOperatingRate) {
        MediaCodecAdapter.Configuration config =
                super.getMediaCodecConfiguration(codecInfo, format, crypto, codecOperatingRate);
        if (config != null && config.mediaFormat != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                config.mediaFormat.setInteger(MediaFormat.KEY_PRIORITY, 0);
            } catch (Throwable ignored) {
            }
        }
        smoothPace30Active = V75SmoothGuard.shouldHalfRatePace(format);
        dropAlternateFrame = false;
        AppLogRecorder.get().record("V75Decoder",
                "VideoCodec=" + (codecInfo != null ? codecInfo.name : "unknown")
                        + " " + format.width + "x" + format.height
                        + "@" + format.frameRate + "fps"
                        + " KEY_PRIORITY=0"
                        + " smoothPace30=" + smoothPace30Active);
        return config;
    }

    @Override
    protected void onPositionReset(long positionUs, boolean joining) throws ExoPlaybackException {
        dropAlternateFrame = false;
        super.onPositionReset(positionUs, joining);
    }

    @Override
    protected boolean shouldDropOutputBuffer(long earlyUs, long elapsedRealtimeUs, boolean isLastBuffer) {
        if (smoothPace30Active && !isLastBuffer) {
            dropAlternateFrame = !dropAlternateFrame;
            if (dropAlternateFrame) {
                return true;
            }
        }
        return super.shouldDropOutputBuffer(earlyUs, elapsedRealtimeUs, isLastBuffer);
    }
}
