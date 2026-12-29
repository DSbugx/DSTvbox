package com.github.tvbox.osc.player;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.github.tvbox.osc.util.AppLogRecorder;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.util.MimeTypes;

/**
 * 华为智慧屏 V75 (Honghu 818) 杜比视界智能适配助手：
 * - Profile 7/8 (dvhe.07 / dvhe.08 / dvh1.08)：强制路由到原生 HEVC 硬解 (OMX.hisi.video.decoder.hevc)，直出 4K 10-bit HDR10 兼容层；
 * - Profile 5 (dvhe.05 / dvh1.05)：无 HDR10 兼容层，自动激活 V75GlRenderView 的 SMPTE ST 2128 IPT-PQ-C2 -> BT.709 GPU 实时色彩还原着色器，消除绿/紫偏色。
 */
public final class V75DolbyVisionHelper {

    private static volatile boolean profile5Active = false;
    private static volatile boolean glRenderAttached = false;
    private static volatile boolean autoReloadPending = false;
    private static volatile Runnable onProfile5NeedGlListener = null;
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private V75DolbyVisionHelper() {}

    public static int detectProfile(@Nullable Format format) {
        if (format == null) return 0;
        String mime = format.sampleMimeType;
        String codecs = format.codecs;
        boolean isDv = MimeTypes.VIDEO_DOLBY_VISION.equals(mime)
                || (!TextUtils.isEmpty(codecs) && (codecs.startsWith("dvhe.") || codecs.startsWith("dvh1.") || codecs.startsWith("dav1.")));
        if (!isDv) return 0;
        if (!TextUtils.isEmpty(codecs)) {
            if (codecs.startsWith("dvhe.05") || codecs.startsWith("dvh1.05")) return 5;
            if (codecs.startsWith("dvhe.07") || codecs.startsWith("dvh1.07")) return 7;
            if (codecs.startsWith("dvhe.08") || codecs.startsWith("dvh1.08")) return 8;
            if (codecs.startsWith("dvhe.04") || codecs.startsWith("dvh1.04")) return 4;
        }
        return 8; // 默认按兼容层处理
    }

    public static boolean isProfile5Active() {
        return profile5Active;
    }

    public static void setProfile5Active(boolean active) {
        profile5Active = active;
    }

    public static boolean isGlRenderAttached() {
        return glRenderAttached;
    }

    public static void setGlRenderAttached(boolean attached) {
        glRenderAttached = attached;
    }

    public static void setOnProfile5NeedGlListener(@Nullable Runnable listener) {
        onProfile5NeedGlListener = listener;
    }

    public static void resetForNewVideo() {
        profile5Active = false;
        autoReloadPending = false;
    }

    public static void notifyProfile5Detected() {
        profile5Active = true;
        if (!glRenderAttached && !autoReloadPending) {
            autoReloadPending = true;
            AppLogRecorder.get().record("V75DolbyVision",
                    "Detected DV Profile 5 on SurfaceView -> requesting auto-switch to V75GlRenderView IPTPQc2 shader");
            final Runnable listener = onProfile5NeedGlListener;
            if (listener != null) {
                MAIN_HANDLER.post(listener);
            }
        }
    }
}
