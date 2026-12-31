package xyz.doikki.videoplayer.exo;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Toggleable 3-thread concurrent HLS segment prefetcher for Huawei Smart Screen V75.
 * Bypasses single-TCP-connection throttling on VOD m3u8 servers by prefetching the next 3
 * segments in parallel into a bounded RAM cache (max 4 segments / 24 MB total).
 * Any prefetch error is silently ignored so ExoPlayer's primary fetch path is never disrupted.
 */
public final class V75HlsPrefetchManager {

    private static final String TAG = "V75Prefetch";
    private static final int PREFETCH_AHEAD_COUNT = 3;
    private static final int MAX_CACHED_SEGMENTS = 3;
    private static final int MAX_SINGLE_SEGMENT_BYTES = 6 * 1024 * 1024;
    private static final long MAX_TOTAL_CACHE_BYTES = 16L * 1024L * 1024L;

    private static volatile boolean sEnabled = true;
    private static final AtomicLong sGeneration = new AtomicLong(0);
    private static volatile List<String> sPlaylistSegments = Collections.emptyList();
    private static volatile Map<String, Integer> sSegmentIndexMap = Collections.emptyMap();

    private static final ConcurrentHashMap<String, byte[]> sCompletedCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Future<?>> sInflightTasks = new ConcurrentHashMap<>();
    private static final AtomicLong sCachedBytes = new AtomicLong(0);

    private static final ExecutorService sExecutor = Executors.newFixedThreadPool(3, new ThreadFactory() {
        private final AtomicInteger count = new AtomicInteger(1);

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "v75-hls-prefetch-" + count.getAndIncrement());
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        }
    });

    private V75HlsPrefetchManager() {
    }

    public static boolean isEnabled() {
        return sEnabled;
    }

    public static void setEnabled(boolean enabled) {
        sEnabled = enabled;
        if (!enabled) {
            clear();
        }
    }

    public static void clear() {
        sGeneration.incrementAndGet();
        for (Future<?> f : sInflightTasks.values()) {
            try {
                f.cancel(true);
            } catch (Throwable ignored) {
            }
        }
        sInflightTasks.clear();
        sCompletedCache.clear();
        sCachedBytes.set(0);
        sPlaylistSegments = Collections.emptyList();
        sSegmentIndexMap = Collections.emptyMap();
    }

    public static void registerPlaylist(String playlistUrl, String m3u8Text) {
        if (!sEnabled || playlistUrl == null || m3u8Text == null || !m3u8Text.contains("#EXTM3U")) {
            return;
        }
        try {
            URI baseUri = new URI(playlistUrl);
            List<String> segments = new ArrayList<>();
            Map<String, Integer> indexMap = new HashMap<>();
            String[] lines = m3u8Text.split("\\r?\\n");
            for (String raw : lines) {
                String line = raw.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                // Skip nested master playlists (.m3u8)
                String lower = line.toLowerCase();
                if (lower.contains(".m3u8")) {
                    return;
                }
                String resolved = baseUri.resolve(line).toString();
                if (!indexMap.containsKey(resolved)) {
                    indexMap.put(resolved, segments.size());
                    segments.add(resolved);
                }
            }
            if (!segments.isEmpty()) {
                sPlaylistSegments = segments;
                sSegmentIndexMap = indexMap;
                Log.i(TAG, "Registered HLS playlist segments=" + segments.size());
            }
        } catch (Throwable ignored) {
        }
    }

    public static byte[] takeCachedAndPrefetchNext(
            String segmentUrl,
            OkHttpClient client,
            Map<String, String> headers,
            String userAgent) {
        if (!sEnabled || segmentUrl == null) {
            return null;
        }
        Integer idxObj = sSegmentIndexMap.get(segmentUrl);
        if (idxObj != null) {
            int idx = idxObj;
            evictOlderThan(idx);
            triggerPrefetchAhead(idx, client, headers, userAgent);
        }
        byte[] hit = sCompletedCache.remove(segmentUrl);
        if (hit != null) {
            sCachedBytes.addAndGet(-hit.length);
            return hit;
        }
        // If already inflight, wait briefly (up to 400ms) so we don't duplicate an almost-done download
        Future<?> inflight = sInflightTasks.get(segmentUrl);
        if (inflight != null && !inflight.isCancelled()) {
            try {
                inflight.get(400, TimeUnit.MILLISECONDS);
                hit = sCompletedCache.remove(segmentUrl);
                if (hit != null) {
                    sCachedBytes.addAndGet(-hit.length);
                    return hit;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static void evictOlderThan(int currentIdx) {
        List<String> segments = sPlaylistSegments;
        if (segments.isEmpty()) return;
        int limit = Math.min(currentIdx, segments.size());
        for (int i = Math.max(0, limit - 6); i < limit; i++) {
            String oldUrl = segments.get(i);
            byte[] removed = sCompletedCache.remove(oldUrl);
            if (removed != null) {
                sCachedBytes.addAndGet(-removed.length);
            }
            Future<?> oldTask = sInflightTasks.remove(oldUrl);
            if (oldTask != null) {
                oldTask.cancel(true);
            }
        }
    }

    private static void triggerPrefetchAhead(
            int currentIdx,
            final OkHttpClient client,
            final Map<String, String> headers,
            final String userAgent) {
        if (client == null) return;
        List<String> segments = sPlaylistSegments;
        if (segments.isEmpty()) return;
        final long gen = sGeneration.get();
        final Map<String, String> headerCopy = headers != null ? new HashMap<>(headers) : Collections.<String, String>emptyMap();

        for (int step = 1; step <= PREFETCH_AHEAD_COUNT; step++) {
            int nextIdx = currentIdx + step;
            if (nextIdx >= segments.size()) break;
            final String targetUrl = segments.get(nextIdx);
            if (sCompletedCache.containsKey(targetUrl) || sInflightTasks.containsKey(targetUrl)) {
                continue;
            }
            if (sCompletedCache.size() >= MAX_CACHED_SEGMENTS || sCachedBytes.get() >= MAX_TOTAL_CACHE_BYTES) {
                break;
            }
            Future<?> future = sExecutor.submit(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (!sEnabled || sGeneration.get() != gen) return;
                        Request.Builder rb = new Request.Builder().url(targetUrl);
                        if (userAgent != null && !userAgent.isEmpty()) {
                            rb.header("User-Agent", userAgent);
                        }
                        for (Map.Entry<String, String> e : headerCopy.entrySet()) {
                            if (e.getKey() != null && e.getValue() != null) {
                                rb.header(e.getKey(), e.getValue());
                            }
                        }
                        try (Response resp = client.newCall(rb.build()).execute()) {
                            if (!resp.isSuccessful()) return;
                            ResponseBody body = resp.body();
                            if (body == null) return;
                            long contentLen = body.contentLength();
                            if (contentLen > MAX_SINGLE_SEGMENT_BYTES) return;
                            InputStream is = body.byteStream();
                            ByteArrayOutputStream bos = new ByteArrayOutputStream(
                                    contentLen > 0 ? (int) contentLen : 256 * 1024);
                            byte[] buf = new byte[16384];
                            int n;
                            int total = 0;
                            while ((n = is.read(buf)) != -1) {
                                if (!sEnabled || sGeneration.get() != gen || Thread.currentThread().isInterrupted()) {
                                    return;
                                }
                                total += n;
                                if (total > MAX_SINGLE_SEGMENT_BYTES) {
                                    return;
                                }
                                bos.write(buf, 0, n);
                            }
                            if (sGeneration.get() != gen) return;
                            byte[] data = bos.toByteArray();
                            if (sCachedBytes.get() + data.length <= MAX_TOTAL_CACHE_BYTES
                                    && sCompletedCache.size() < MAX_CACHED_SEGMENTS + 2) {
                                byte[] prev = sCompletedCache.put(targetUrl, data);
                                if (prev == null) {
                                    sCachedBytes.addAndGet(data.length);
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                        // Silently ignore prefetch failures so main ExoPlayer playback is never affected
                    } finally {
                        sInflightTasks.remove(targetUrl);
                    }
                }
            });
            sInflightTasks.put(targetUrl, future);
        }
    }
}
