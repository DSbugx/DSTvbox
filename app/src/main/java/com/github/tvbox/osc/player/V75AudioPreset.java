package com.github.tvbox.osc.player;

import com.orhanobut.hawk.Hawk;

/**
 * 华为智慧屏 V75 纯 PCM 影院音效预设管理（零 HAL 依赖，与夜间防爆音双向同步）
 */
public final class V75AudioPreset {
    public static final int PRESET_ORIGINAL = 0; // 原声直出
    public static final int PRESET_VOCAL = 1;    // 人声增强
    public static final int PRESET_CINEMA = 2;   // 影院环绕（帝瓦雷低频+声场拓宽）
    public static final int PRESET_NIGHT = 3;    // 夜间防爆音

    private static final String HAWK_KEY = "v75_audio_preset";
    private static volatile int cachedPreset = -1;

    private V75AudioPreset() {}

    public static int getPreset() {
        if (cachedPreset >= 0) {
            // 兼容旧开关：若外部把夜间防爆音打开且当前不是夜间模式，则同步为夜间模式
            if (V75NightAudioEffect.isEnabled() && cachedPreset != PRESET_NIGHT) {
                cachedPreset = PRESET_NIGHT;
            }
            return cachedPreset;
        }
        int saved = Hawk.get(HAWK_KEY, -1);
        if (saved < 0) {
            saved = V75NightAudioEffect.isEnabled() ? PRESET_NIGHT : PRESET_ORIGINAL;
        }
        cachedPreset = clampPreset(saved);
        return cachedPreset;
    }

    public static void setPreset(int preset) {
        int safe = clampPreset(preset);
        cachedPreset = safe;
        Hawk.put(HAWK_KEY, safe);
        V75NightAudioEffect.setEnabled(safe == PRESET_NIGHT);
    }

    public static String getPresetName(int preset) {
        switch (clampPreset(preset)) {
            case PRESET_VOCAL:
                return "人声增强";
            case PRESET_CINEMA:
                return "影院环绕";
            case PRESET_NIGHT:
                return "夜间防爆音";
            default:
                return "原声直出";
        }
    }

    public static String getShortLabel(int preset) {
        switch (clampPreset(preset)) {
            case PRESET_VOCAL:
                return "音效·人声";
            case PRESET_CINEMA:
                return "音效·影院";
            case PRESET_NIGHT:
                return "音效·夜间";
            default:
                return "音效·原声";
        }
    }

    private static int clampPreset(int p) {
        if (p < PRESET_ORIGINAL || p > PRESET_NIGHT) return PRESET_ORIGINAL;
        return p;
    }
}
