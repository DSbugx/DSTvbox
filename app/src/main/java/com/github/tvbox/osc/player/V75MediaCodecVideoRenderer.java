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
import com.google.android.exoplayer2.mediacodec.MediaCodecUtil;
import com.google.android.exoplayer2.util.MimeTypes;
import com.google.android.exoplayer2.video.MediaCodecVideoRenderer;
import com.google.android.exoplayer2.video.VideoRendererEventListener;

import java.util.List;

/**
 * Custom ExoPlayer video renderer for Huawei Smart Screen V75 (Honghu 818 / Android 10).
 * - Routes Dolby Vision Profile 7/8 to native HEVC (OMX.hisi.video.decoder.hevc) for accurate HDR10 base layer playback.
 * - Detects Dolby Vision Profile 5 (IPTPQc2) and triggers V75GlRenderView GPU color-space correction automatically.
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
    protected List<MediaCodecInfo> getDecoderInfos(
            MediaCodecSelector mediaCodecSelector,
            Format format,
            boolean requiresSecureDecoder) throws MediaCodecUtil.DecoderQueryException {
        int dvProfile = V75DolbyVisionHelper.detectProfile(format);
        if (dvProfile == 7 || dvProfile == 8 || dvProfile == 4) {
            // V75 的 OMX.hisi.video.decoder.dolby-vision 会将输出错标为 SMPTE170M，
            // 对含 HDR10/SDR 兼容层的 DV P7/P8 强制回落到原生 HEVC 硬解可直出正确 4K HDR10 色彩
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
        if (dvProfile == 5) {
            V75DolbyVisionHelper.notifyProfile5Detected();
        } else {
            V75DolbyVisionHelper.setProfile5Active(false);
        }
        AppLogRecorder.get().record("V75Decoder",
                "VideoCodec=" + (codecInfo != null ? codecInfo.name : "unknown")
                        + " " + format.width + "x" + format.height
                        + "@" + format.frameRate + "fps"
                        + " dvProfile=" + dvProfile
                        + " glDv5=" + V75DolbyVisionHelper.isProfile5Active()
                        + " smoothGuard=" + V75SmoothGuard.isEnabled());
        return config;
    }
}
