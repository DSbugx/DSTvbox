package com.github.tvbox.osc.util;

import android.text.TextUtils;

import com.orhanobut.hawk.Hawk;

import java.util.Locale;

/**
 * 轻量级观影进度与时长存储（用于观影记录 / 我的收藏 / 影片详情 B1 悬浮展台实时展示播放进度条与时间）
 */
public final class V75WatchProgressStore {

    public static final class ProgressInfo {
        public long positionMs;
        public long durationMs;
        public String episodeName;
        public long updatedAt;

        public int getPercent() {
            if (durationMs <= 0 || positionMs <= 0) return 0;
            int pct = (int) Math.round((positionMs * 100.0) / durationMs);
            return Math.max(0, Math.min(100, pct));
        }

        public int getProgressPermille() {
            if (durationMs <= 0 || positionMs <= 0) return 0;
            int pm = (int) Math.round((positionMs * 1000.0) / durationMs);
            return Math.max(0, Math.min(1000, pm));
        }

        public String formatSummary(String prefix) {
            String posStr = formatTime(positionMs);
            if (durationMs > 0) {
                return prefix + " " + posStr + " / " + formatTime(durationMs) + " · " + getPercent() + "%";
            }
            return prefix + " " + posStr;
        }
    }

    private static final String KEY_PREFIX = "v75_wp_";

    private V75WatchProgressStore() {}

    private static String buildKey(String sourceKey, String vodId) {
        if (TextUtils.isEmpty(vodId)) return null;
        return KEY_PREFIX + MD5.string2MD5((sourceKey == null ? "" : sourceKey) + "|" + vodId);
    }

    public static void save(String sourceKey, String vodId, long positionMs, long durationMs, String episodeName) {
        String key = buildKey(sourceKey, vodId);
        if (key == null || positionMs <= 0) return;
        try {
            String ep = episodeName == null ? "" : episodeName.replace("	", " ").trim();
            String payload = positionMs + "	" + Math.max(0L, durationMs) + "	" + System.currentTimeMillis() + "	" + ep;
            Hawk.put(key, payload);
        } catch (Throwable ignored) {
        }
    }

    public static ProgressInfo get(String sourceKey, String vodId) {
        String key = buildKey(sourceKey, vodId);
        if (key == null) return null;
        try {
            String raw = Hawk.get(key, "");
            if (TextUtils.isEmpty(raw)) return null;
            String[] parts = raw.split("	", -1);
            if (parts.length < 3) return null;
            ProgressInfo info = new ProgressInfo();
            info.positionMs = Long.parseLong(parts[0]);
            info.durationMs = Long.parseLong(parts[1]);
            info.updatedAt = Long.parseLong(parts[2]);
            info.episodeName = parts.length >= 4 ? parts[3] : "";
            return info.positionMs > 0 ? info : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void remove(String sourceKey, String vodId) {
        String key = buildKey(sourceKey, vodId);
        if (key == null) return;
        try {
            Hawk.delete(key);
        } catch (Throwable ignored) {
        }
    }

    public static String formatTime(long ms) {
        if (ms <= 0) return "00:00";
        long totalSec = ms / 1000L;
        long h = totalSec / 3600L;
        long m = (totalSec % 3600L) / 60L;
        long s = totalSec % 60L;
        if (h > 0) {
            return String.format(Locale.getDefault(), "%02d:%02d:%02d", h, m, s);
        }
        return String.format(Locale.getDefault(), "%02d:%02d", m, s);
    }
}
