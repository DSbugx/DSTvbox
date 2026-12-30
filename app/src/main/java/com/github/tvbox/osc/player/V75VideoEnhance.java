package com.github.tvbox.osc.player;

import com.orhanobut.hawk.Hawk;

/**
 * 华为智慧屏 V75 轻量级 OpenGL ES 画质增强预设管理
 * 默认原画直出（保护 4K 10-bit HDR10 零拷贝硬通路），SDR 老片/模糊片源可按需开启 CAS 锐化与影院调色
 */
public final class V75VideoEnhance {
    public static final int MODE_ORIGINAL = 0; // 原画直出（原生 SurfaceView）
    public static final int MODE_SHARP = 1;    // 清晰锐化（AMD CAS 自适应锐化）
    public static final int MODE_CINEMA = 2;   // 影院质感（轻锐化 + 微对比 + 暖影院色温）
    public static final int MODE_VIVID = 3;    // 鲜艳通透（轻锐化 + 通透饱和度）

    private static final String HAWK_KEY = "v75_video_enhance_mode";
    private static volatile int cachedMode = -1;

    private V75VideoEnhance() {}

    public static int getMode() {
        // V75 Plan B: always keep hardware SurfaceView passthrough (let Honghu hardware engine handle PQ/MEMC)
        if (cachedMode != MODE_ORIGINAL) {
            cachedMode = MODE_ORIGINAL;
            try {
                Hawk.put(HAWK_KEY, MODE_ORIGINAL);
            } catch (Throwable ignored) {
            }
        }
        return MODE_ORIGINAL;
    }

    public static void setMode(int mode) {
        cachedMode = MODE_ORIGINAL;
        try {
            Hawk.put(HAWK_KEY, MODE_ORIGINAL);
        } catch (Throwable ignored) {
        }
    }

    public static boolean isGlEnhanceActive() {
        return false;
    }

    public static String getModeName(int mode) {
        switch (clamp(mode)) {
            case MODE_SHARP:
                return "清晰锐化 (CAS)";
            case MODE_CINEMA:
                return "影院质感";
            case MODE_VIVID:
                return "鲜艳通透";
            default:
                return "原画直出 (HDR直通)";
        }
    }

    public static String getShortLabel(int mode) {
        switch (clamp(mode)) {
            case MODE_SHARP:
                return "画质·锐化";
            case MODE_CINEMA:
                return "画质·影院";
            case MODE_VIVID:
                return "画质·通透";
            default:
                return "画质·原画";
        }
    }

    // 返回 [sharpness, contrast, saturation, warmth]
    public static float[] getShaderParams(int mode) {
        switch (clamp(mode)) {
            case MODE_SHARP:
                return new float[]{0.55f, 1.03f, 1.02f, 0.00f};
            case MODE_CINEMA:
                return new float[]{0.32f, 1.08f, 1.06f, 0.04f};
            case MODE_VIVID:
                return new float[]{0.38f, 1.06f, 1.18f, -0.01f};
            default:
                return new float[]{0.00f, 1.00f, 1.00f, 0.00f};
        }
    }

    private static int clamp(int m) {
        if (m < MODE_ORIGINAL || m > MODE_VIVID) return MODE_ORIGINAL;
        return m;
    }
}
