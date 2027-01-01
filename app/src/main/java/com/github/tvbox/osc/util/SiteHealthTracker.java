package com.github.tvbox.osc.util;

import android.os.SystemClock;
import android.text.TextUtils;

import com.github.tvbox.osc.bean.SourceBean;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 聚合搜索站源健康度与响应耗时追踪器（仅作用于聚合搜索调度，不影响单源浏览）：
 * - 按 EMA 平滑记录每个站源的响应耗时，聚合搜索优先调度快源；
 * - 连续失败 3 次自动进入 5 分钟冷却期，跳过死源提速；一旦成功立即重置冷却。
 */
public final class SiteHealthTracker {

    private static final int FAIL_THRESHOLD = 3;
    private static final long COOLDOWN_MS = 300_000L; // 5 minutes
    private static final long DEFAULT_EMA_MS = 1500L;

    private static final class SiteState {
        volatile long emaMs = DEFAULT_EMA_MS;
        volatile int consecutiveFails = 0;
        volatile long cooldownUntilMs = 0L;
    }

    private static final ConcurrentHashMap<String, SiteState> STATES = new ConcurrentHashMap<>();

    private SiteHealthTracker() {
    }

    public static boolean isInCooldown(String sourceKey) {
        if (TextUtils.isEmpty(sourceKey)) return false;
        SiteState st = STATES.get(sourceKey);
        if (st == null) return false;
        long now = SystemClock.elapsedRealtime();
        if (st.cooldownUntilMs > now) {
            return true;
        }
        if (st.cooldownUntilMs != 0L) {
            st.cooldownUntilMs = 0L;
            st.consecutiveFails = 0;
        }
        return false;
    }

    public static void recordSuccess(String sourceKey, long elapsedMs) {
        if (TextUtils.isEmpty(sourceKey)) return;
        SiteState st = getOrCreate(sourceKey);
        st.consecutiveFails = 0;
        st.cooldownUntilMs = 0L;
        long clamped = Math.max(50L, Math.min(elapsedMs, 15_000L));
        st.emaMs = (st.emaMs * 7L + clamped * 3L) / 10L;
    }

    public static void recordFailure(String sourceKey) {
        if (TextUtils.isEmpty(sourceKey)) return;
        SiteState st = getOrCreate(sourceKey);
        int fails = ++st.consecutiveFails;
        if (fails >= FAIL_THRESHOLD) {
            st.cooldownUntilMs = SystemClock.elapsedRealtime() + COOLDOWN_MS;
            st.consecutiveFails = 0;
        }
    }

    public static long getEmaMs(String sourceKey) {
        if (TextUtils.isEmpty(sourceKey)) return DEFAULT_EMA_MS;
        SiteState st = STATES.get(sourceKey);
        return st != null ? st.emaMs : DEFAULT_EMA_MS;
    }

    public static void sortByHealth(List<SourceBean> list, final SourceBean homeSource) {
        if (list == null || list.size() <= 1) return;
        Collections.sort(list, new Comparator<SourceBean>() {
            @Override
            public int compare(SourceBean a, SourceBean b) {
                if (a == b) return 0;
                if (homeSource != null) {
                    if (a == homeSource) return -1;
                    if (b == homeSource) return 1;
                }
                if (a == null) return 1;
                if (b == null) return -1;
                return Long.compare(getEmaMs(a.getKey()), getEmaMs(b.getKey()));
            }
        });
    }

    private static SiteState getOrCreate(String key) {
        SiteState st = STATES.get(key);
        if (st == null) {
            SiteState created = new SiteState();
            SiteState prev = STATES.putIfAbsent(key, created);
            st = prev != null ? prev : created;
        }
        return st;
    }
}
