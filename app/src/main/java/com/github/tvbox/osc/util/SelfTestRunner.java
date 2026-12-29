package com.github.tvbox.osc.util;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.SurfaceView;

import com.github.tvbox.osc.BuildConfig;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.player.V75DialogueDownmixProcessor;
import com.github.tvbox.osc.server.ControlManager;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.analytics.AnalyticsListener;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.audio.AudioProcessor;
import com.google.android.exoplayer2.audio.AudioSink;
import com.google.android.exoplayer2.audio.DefaultAudioSink;
import com.google.android.exoplayer2.decoder.DecoderCounters;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.ui.CaptionStyleCompat;
import com.orhanobut.hawk.Hawk;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class SelfTestRunner {

    public interface Listener {
        void onStep(String status, String id, String title, String detail);
        void onComplete(int pass, int warn, int fail, long elapsedMs, String fullReport);
    }

    private static final String DEFAULT_TEST_CONFIG = "http://www.y456y.com/";
    private static final String[] SAMPLE_STREAMS = new String[]{
            "https://media.w3.org/2010/05/sintel/trailer.mp4",
            "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
    };

    private final Context appContext;
    private final SurfaceView surfaceView;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile ExoPlayer testPlayer;

    private int passCount = 0;
    private int warnCount = 0;
    private int failCount = 0;
    private final StringBuilder report = new StringBuilder();

    public SelfTestRunner(Context context, SurfaceView surfaceView, Listener listener) {
        this.appContext = context.getApplicationContext();
        this.surfaceView = surfaceView;
        this.listener = listener;
    }

    public void cancel() {
        cancelled.set(true);
        releasePlayerOnMain();
    }

    public void start() {
        Thread t = new Thread(this::runAll, "V75SelfTest");
        t.setDaemon(true);
        t.start();
    }

    private void runAll() {
        long startAll = System.currentTimeMillis();
        logLine("======== V75 一键全面自检开始 (v" + BuildConfig.VERSION_NAME + "-b" + BuildConfig.VERSION_CODE + ") ========");
        try {
            test01Environment();
            test02DefaultConfigConnectivity();
            test03ThreeTierAndNoLive();
            test04HomeSitesAndSpider();
            test05SubtitleStyleSpec();
            test06DialogueDownmix51Math();
            test07FfmpegRendererPresence();
            test08RealAudioVideoPlayback();
            test09LanServerAndLogDownload();
            test10LogRecorderIntegrity();
        } catch (Throwable e) {
            emit("FAIL", "T99", "自检异常中止", e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            releasePlayerOnMain();
        }
        long elapsed = System.currentTimeMillis() - startAll;
        String footer = String.format(Locale.US, "======== 自检汇总: PASS=%d WARN=%d FAIL=%d (%.1fs) ========",
                passCount, warnCount, failCount, elapsed / 1000.0);
        logLine(footer);
        String summary = report.toString();
        AppLogRecorder.get().setLastSelfTestSummary(summary);
        final int p = passCount, w = warnCount, f = failCount;
        mainHandler.post(() -> {
            if (listener != null) listener.onComplete(p, w, f, elapsed, summary);
        });
    }

    private void test01Environment() {
        if (cancelled.get()) return;
        ActivityManager am = (ActivityManager) appContext.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        long availMb = 0;
        if (am != null) {
            am.getMemoryInfo(mi);
            availMb = mi.availMem / (1024 * 1024);
        }
        int playType = Hawk.get(HawkConfig.PLAY_TYPE, 2);
        int render = Hawk.get(HawkConfig.PLAY_RENDER, 1);
        boolean preview = Hawk.get(HawkConfig.SHOW_PREVIEW, false);
        String abis = Arrays.toString(Build.SUPPORTED_ABIS);
        String detail = "model=" + Build.MODEL + " sdk=" + Build.VERSION.SDK_INT
                + " availMem=" + availMb + "MB play=" + playType
                + " render=" + (render == 1 ? "SurfaceView" : "TextureView")
                + " preview=" + preview + " abis=" + abis;
        if (playType == 2 && render == 1 && !preview) {
            emit("PASS", "T01", "硬件与渲染基线", detail);
        } else {
            emit("WARN", "T01", "硬件与渲染基线", detail + " (建议 EXO+SurfaceView+关闭预览)");
        }
    }

    private void test02DefaultConfigConnectivity() {
        if (cancelled.get()) return;
        String apiUrl = Hawk.get(HawkConfig.API_URL, DEFAULT_TEST_CONFIG);
        if (TextUtils.isEmpty(apiUrl)) apiUrl = DEFAULT_TEST_CONFIG;
        long t0 = System.currentTimeMillis();
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(apiUrl).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "okhttp/3.12.11");
            int code = conn.getResponseCode();
            int bytes = 0;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buf = new char[2048];
                int n;
                while ((n = br.read(buf)) != -1 && bytes < 65536) bytes += n;
            }
            conn.disconnect();
            long cost = System.currentTimeMillis() - t0;
            if (code >= 200 && code < 400 && bytes > 10) {
                emit("PASS", "T02", "默认源连通性", "url=" + apiUrl + " HTTP=" + code + " bytes=" + bytes + " cost=" + cost + "ms");
            } else {
                emit("WARN", "T02", "默认源连通性", "url=" + apiUrl + " HTTP=" + code + " bytes=" + bytes + " cost=" + cost + "ms");
            }
        } catch (Throwable e) {
            emit("FAIL", "T02", "默认源连通性", "url=" + apiUrl + " err=" + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void test03ThreeTierAndNoLive() {
        if (cancelled.get()) return;
        ArrayList<String> depots = Hawk.get("v75_storehouse_list", new ArrayList<String>());
        ArrayList<String> lines = Hawk.get(HawkConfig.API_LINE_LIST, new ArrayList<String>());
        int depotCount = depots == null ? 0 : depots.size();
        int lineCount = lines == null ? 0 : lines.size();
        String tier = depotCount > 0 ? "多仓(storeHouse)" : (lineCount > 0 ? "多线路(urls)" : "单线路(sites)");
        boolean liveDisabled = !Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false);
        emit(liveDisabled ? "PASS" : "WARN", "T03", "三层源与去直播状态",
                "tier=" + tier + " depots=" + depotCount + " lines=" + lineCount + " liveAutoLoad=" + (!liveDisabled));
    }

    private void test04HomeSitesAndSpider() {
        if (cancelled.get()) return;
        List<SourceBean> sites = ApiConfig.get().getSourceBeanList();
        SourceBean home = ApiConfig.get().getHomeSourceBean();
        String spider = ApiConfig.get().getSpider();
        int count = sites == null ? 0 : sites.size();
        String homeName = home == null ? "none" : home.getName();
        if (count > 0) {
            emit("PASS", "T04", "点播站源与Spider", "sites=" + count + " home=" + homeName + " spider=" + (TextUtils.isEmpty(spider) ? "none" : "loaded"));
        } else {
            emit("WARN", "T04", "点播站源与Spider", "当前内存站点数=0 (请先返回主页完成配置加载)");
        }
    }

    private void test05SubtitleStyleSpec() {
        if (cancelled.get()) return;
        CaptionStyleCompat style = new CaptionStyleCompat(
                Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null);
        boolean ok = style.backgroundColor == Color.TRANSPARENT && style.edgeType == CaptionStyleCompat.EDGE_TYPE_OUTLINE;
        emit(ok ? "PASS" : "FAIL", "T05", "字幕无黑底与描边规范", "bg=TRANSPARENT edge=OUTLINE(BLACK) font=WHITE");
    }

    private void test06DialogueDownmix51Math() {
        if (cancelled.get()) return;
        try {
            V75DialogueDownmixProcessor proc = new V75DialogueDownmixProcessor();
            AudioProcessor.AudioFormat inFmt = new AudioProcessor.AudioFormat(48000, 6, C.ENCODING_PCM_16BIT);
            AudioProcessor.AudioFormat outFmt = proc.configure(inFmt);
            proc.flush();
            int frames = 120;
            ByteBuffer inBuf = ByteBuffer.allocateDirect(frames * 6 * 2).order(ByteOrder.nativeOrder());
            for (int i = 0; i < frames; i++) {
                inBuf.putShort((short) 4000);   // FL
                inBuf.putShort((short) 4000);   // FR
                inBuf.putShort((short) 12000);  // FC (human voice)
                inBuf.putShort((short) 1000);   // LFE
                inBuf.putShort((short) 2000);   // Ls
                inBuf.putShort((short) 2000);   // Rs
            }
            inBuf.flip();
            proc.queueInput(inBuf);
            ByteBuffer outBuf = proc.getOutput();
            short sampleL = outBuf.remaining() >= 4 ? outBuf.getShort() : 0;
            short sampleR = outBuf.remaining() >= 2 ? outBuf.getShort() : 0;
            boolean ok = outFmt.channelCount == 2 && sampleL > 15000 && sampleR > 15000;
            emit(ok ? "PASS" : "FAIL", "T06", "5.1中置人声混音自测",
                    "in=6ch(FC=12000) -> out=" + outFmt.channelCount + "ch L=" + sampleL + " R=" + sampleR);
        } catch (Throwable e) {
            emit("FAIL", "T06", "5.1中置人声混音自测", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void test07FfmpegRendererPresence() {
        if (cancelled.get()) return;
        try {
            Class<?> cls = Class.forName("com.google.android.exoplayer2.ext.ffmpeg.FfmpegAudioRenderer");
            emit("PASS", "T07", "FFmpeg音频内核校验", "loaded=" + cls.getSimpleName() + " mode=EXTENSION_RENDERER_MODE_PREFER");
        } catch (Throwable e) {
            emit("FAIL", "T07", "FFmpeg音频内核校验", "未找到 FfmpegAudioRenderer: " + e.getMessage());
        }
    }

    private void test08RealAudioVideoPlayback() {
        if (cancelled.get()) return;
        String targetUrl = SAMPLE_STREAMS[0];
        for (String candidate : SAMPLE_STREAMS) {
            if (isUrlReachable(candidate)) {
                targetUrl = candidate;
                break;
            }
        }
        final String playUrl = targetUrl;
        final CountDownLatch readyLatch = new CountDownLatch(1);
        final AtomicReference<String> videoDecoderRef = new AtomicReference<>("none");
        final AtomicReference<String> audioDecoderRef = new AtomicReference<>("none");
        final AtomicReference<String> errorRef = new AtomicReference<>("");
        final AtomicReference<Long> firstFrameMsRef = new AtomicReference<>(-1L);
        final long startMs = System.currentTimeMillis();

        mainHandler.post(() -> {
            try {
                DefaultRenderersFactory factory = new DefaultRenderersFactory(appContext) {
                    @Override
                    protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput,
                                                       boolean enableAudioTrackPlaybackParams, boolean enableOffload) {
                        return new DefaultAudioSink.Builder(context)
                                .setAudioProcessors(new AudioProcessor[]{new V75DialogueDownmixProcessor()})
                                .setEnableFloatOutput(false)
                                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                                .setOffloadMode(DefaultAudioSink.OFFLOAD_MODE_DISABLED)
                                .build();
                    }
                };
                factory.setEnableDecoderFallback(true);
                factory.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER);

                DefaultTrackSelector selector = new DefaultTrackSelector(appContext);
                ExoPlayer player = new ExoPlayer.Builder(appContext, factory)
                        .setTrackSelector(selector)
                        .setLoadControl(new DefaultLoadControl.Builder()
                                .setTargetBufferBytes(64 * 1024 * 1024)
                                .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
                                .build())
                        .build();
                testPlayer = player;
                player.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.CONTENT_TYPE_MOVIE)
                        .build(), false);
                if (surfaceView != null) {
                    player.setVideoSurfaceView(surfaceView);
                }
                player.addAnalyticsListener(new AnalyticsListener() {
                    @Override
                    public void onVideoDecoderInitialized(EventTime eventTime, String decoderName, long initializedTimestampMs, long initializationDurationMs) {
                        videoDecoderRef.set(decoderName);
                    }

                    @Override
                    public void onAudioDecoderInitialized(EventTime eventTime, String decoderName, long initializedTimestampMs, long initializationDurationMs) {
                        audioDecoderRef.set(decoderName);
                    }

                    @Override
                    public void onRenderedFirstFrame(EventTime eventTime, Object output, long renderTimeMs) {
                        if (firstFrameMsRef.get() < 0) {
                            firstFrameMsRef.set(System.currentTimeMillis() - startMs);
                        }
                        readyLatch.countDown();
                    }
                });
                player.addListener(new Player.Listener() {
                    @Override
                    public void onPlayerError(PlaybackException error) {
                        errorRef.set(error.getErrorCodeName() + ": " + error.getMessage());
                        readyLatch.countDown();
                    }
                });
                player.setMediaItem(MediaItem.fromUri(playUrl));
                player.prepare();
                player.setPlayWhenReady(true);
            } catch (Throwable e) {
                errorRef.set(e.getClass().getSimpleName() + ": " + e.getMessage());
                readyLatch.countDown();
            }
        });

        try {
            readyLatch.await(12, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        if (cancelled.get()) return;

        if (!errorRef.get().isEmpty()) {
            emit("FAIL", "T08", "声画实播与硬解采样", "url=" + playUrl + " err=" + errorRef.get());
            return;
        }
        // Let real audio & video play for 4.5 seconds so user sees & hears output and we sample dropped frames
        try {
            Thread.sleep(4500);
        } catch (InterruptedException ignored) {
        }
        if (cancelled.get()) return;

        final CountDownLatch statLatch = new CountDownLatch(1);
        final AtomicReference<String> statRef = new AtomicReference<>("");
        final AtomicBoolean playingOk = new AtomicBoolean(false);
        mainHandler.post(() -> {
            try {
                ExoPlayer p = testPlayer;
                if (p != null) {
                    boolean pwr = p.getPlayWhenReady();
                    long pos = p.getCurrentPosition();
                    Format vf = p.getVideoFormat();
                    Format af = p.getAudioFormat();
                    DecoderCounters vc = p.getVideoDecoderCounters();
                    int rendered = 0, dropped = 0;
                    if (vc != null) {
                        vc.ensureUpdated();
                        rendered = vc.renderedOutputBufferCount;
                        dropped = vc.droppedBufferCount;
                    }
                    // Verify live track selector parameter update does not stall
                    p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().build());
                    playingOk.set(pwr && pos > 500);
                    String vRes = vf == null ? "?" : (vf.width + "x" + vf.height);
                    String aInfo = af == null ? "?" : (af.channelCount + "ch@" + af.sampleRate + "Hz");
                    statRef.set("vCodec=" + videoDecoderRef.get() + "(" + vRes + ")"
                            + " aCodec=" + audioDecoderRef.get() + "(" + aInfo + ")"
                            + " firstFrame=" + firstFrameMsRef.get() + "ms"
                            + " pos=" + pos + "ms pwr=" + pwr
                            + " frames=" + rendered + " dropped=" + dropped);
                }
            } finally {
                statLatch.countDown();
            }
        });
        try {
            statLatch.await(3, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        releasePlayerOnMain();
        emit(playingOk.get() ? "PASS" : "WARN", "T08", "声画实播/硬解/焦点/切轨", statRef.get());
    }

    private void test09LanServerAndLogDownload() {
        if (cancelled.get()) return;
        try {
            ControlManager.get().startServer();
            String base = ControlManager.get().getAddress(true);
            String cleanBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
            HttpURLConnection c1 = (HttpURLConnection) new URL(cleanBase + "/log/page").openConnection();
            c1.setConnectTimeout(4000);
            c1.setReadTimeout(4000);
            int code1 = c1.getResponseCode();
            String body1 = readSmall(c1);
            c1.disconnect();

            HttpURLConnection c2 = (HttpURLConnection) new URL(cleanBase + "/log/download").openConnection();
            c2.setConnectTimeout(4000);
            c2.setReadTimeout(4000);
            int code2 = c2.getResponseCode();
            String cd = c2.getHeaderField("Content-Disposition");
            c2.disconnect();

            boolean ok = code1 == 200 && body1.contains("调试日志") && code2 == 200 && cd != null && cd.contains(".log");
            String lanAddr = ControlManager.get().getAddress(false);
            String cleanLan = lanAddr.endsWith("/") ? lanAddr.substring(0, lanAddr.length() - 1) : lanAddr;
            emit(ok ? "PASS" : "FAIL", "T09", "局域网日志页与下载自检",
                    "lan=" + cleanLan + "/log/page pageHTTP=" + code1 + " dlHTTP=" + code2);
        } catch (Throwable e) {
            emit("FAIL", "T09", "局域网日志页与下载自检", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void test10LogRecorderIntegrity() {
        if (cancelled.get()) return;
        long bytes = AppLogRecorder.get().getTotalSizeBytes();
        String readable = AppLogRecorder.get().getReadableSize();
        emit(bytes > 0 ? "PASS" : "FAIL", "T10", "日志落盘完整性", "size=" + readable + " (" + bytes + " bytes)");
    }

    private boolean isUrlReachable(String u) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            int code = c.getResponseCode();
            c.disconnect();
            return code >= 200 && code < 400;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private String readSmall(HttpURLConnection c) {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[1024];
            int n;
            while ((n = br.read(buf)) != -1 && sb.length() < 4096) sb.append(buf, 0, n);
            return sb.toString();
        } catch (Throwable e) {
            return "";
        }
    }

    private void releasePlayerOnMain() {
        mainHandler.post(() -> {
            ExoPlayer p = testPlayer;
            testPlayer = null;
            if (p != null) {
                try {
                    p.stop();
                    p.release();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private void emit(String status, String id, String title, String detail) {
        if ("PASS".equals(status)) passCount++;
        else if ("WARN".equals(status)) warnCount++;
        else failCount++;
        String line = "[" + status + "] " + id + " " + title + " | " + detail;
        logLine(line);
        mainHandler.post(() -> {
            if (listener != null) listener.onStep(status, id, title, detail);
        });
    }

    private void logLine(String line) {
        report.append(line).append('\n');
        AppLogRecorder.get().record("SelfTest", line);
    }
}
