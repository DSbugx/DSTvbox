package com.github.tvbox.osc.player;

import android.content.Context;
import android.media.MediaCrypto;
import android.os.Handler;

import androidx.annotation.Nullable;

import com.github.tvbox.osc.util.AppLogRecorder;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.mediacodec.MediaCodecAdapter;
import com.google.android.exoplayer2.mediacodec.MediaCodecInfo;
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector;
import com.google.android.exoplayer2.video.MediaCodecVideoRenderer;
import com.google.android.exoplayer2.video.VideoRendererEventListener;

/**
 * Custom ExoPlayer video renderer for Huawei Smart Screen V75 (Honghu 818 / Android 10).
 * Keeps ExoPlayer's native frame-release & drop pipeline 100% intact (preventing frozen frames)
 * while logging active codec, resolution, and frame rate telemetry to AppLogRecorder.
 */
public class V75MediaCodecVideoRenderer extends MediaCodecVideoRenderer {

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
        AppLogRecorder.get().record("V75Decoder",
                "VideoCodec=" + (codecInfo != null ? codecInfo.name : "unknown")
                        + " " + format.width + "x" + format.height
                        + "@" + format.frameRate + "fps"
                        + " smoothGuard=" + V75SmoothGuard.isEnabled());
        return config;
    }
}
