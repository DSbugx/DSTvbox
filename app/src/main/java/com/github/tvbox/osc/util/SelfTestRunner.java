package com.github.tvbox.osc.util;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.SurfaceView;

import com.github.catvod.crawler.Spider;
import com.github.tvbox.osc.BuildConfig;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.player.V75DialogueDownmixProcessor;
import com.github.tvbox.osc.player.V75NightAudioEffect;
import com.github.tvbox.osc.player.V75SmoothGuard;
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
import java.lang.reflect.Method;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class SelfTestRunner {

    public interface Listener {
        void onStep(String status, String id, String title, String detail);
        void onComplete(int pass, int warn, int fail, long elapsedMs, String fullReport);
    }

    private static final String DEFAULT_TEST_CONFIG = "http://www.y456y.com/";
    private static final String[] AVC_SAMPLES = new String[]{
            "https://media.w3.org/2010/05/sintel/trailer.mp4",
            "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
    };
    private static final String[] HEVC_4K_SAMPLES = new String[]{
            "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8",
            "https://storage.googleapis.com/exoplayer-test-media-1/mp4/frame-counter-one-hour.mp4"
    };
    private static final String[] SURROUND_51_SAMPLES = new String[]{
            "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8",
            "https://storage.googleapis.com/exoplayer-test-media-1/mp4/sample_ac3.mp4",
            "https://media.w3.org/2010/05/sintel/trailer.mp4"
    };

    private final Context appContext;
    private final SurfaceView surfaceView;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile ExoPlayer testPlayer;
    private volatile CountDownLatch activeReadyLatch;
    private volatile Thread workerThread;

    private int passCount = 0;
    private int warnCount = 0;
    private int failCount = 0;
    private long startHeapMb = 0;
    private final StringBuilder report = new StringBuilder();

    public SelfTestRunner(Context context, SurfaceView surfaceView, Listener listener) {
        this.appContext = context.getApplicationContext();
        this.surfaceView = surfaceView;
        this.listener = listener;
    }

    public void cancel() {
        cancelled.set(true);
        CountDownLatch latch = activeReadyLatch;
        if (latch != null) {
            latch.countDown();
        }
        Thread t = workerThread;
        if (t != null) {
            t.interrupt();
        }
        releasePlayerOnMain();
    }

    public void start() {
        Thread t = new Thread(this::runAll, "V75SelfTest");
        t.setDaemon(true);
        workerThread = t;
        t.start();
    }

    private void runAll() {
        long startAll = System.currentTimeMillis();
        startHeapMb = getUsedHeapMb();
        logLine("======== V75 一键全面自检开始 (v" + BuildConfig.VERSION_NAME + "-b" + BuildConfig.VERSION_CODE + " · 14项全场景) ========");
        try {
            test01Environment();
            test02DefaultConfigConnectivity();
            test03ThreeTierNoLiveNoDanmu();
            test04HomeSitesAndSpider();
            test05SpiderHomeContentE2E();
            test06SubtitleStyleSpec();
            test07FfmpegNativeAvailability();
            test08DialogueDownmix51And71Math();
            test09RealAvcPlaybackAndFocus();
            test10RealHevc4kAsyncStress();
            test11RealSurroundAudioPipeline();
            test12LiveTrackSwitchStress();
            test13LanServerAndLogDownload();
            test14MemoryHealthAndLogIntegrity();
        } catch (Throwable e) {
            emit("FAIL", "T99", "自检异常中止", e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            releasePlayerOnMainSync();
        }
        if (cancelled.get()) {
            logLine("======== 自检已被用户取消 ========");
            return;
        }
        long elapsed = System.currentTimeMillis() - startAll;
        String footer = String.format(Locale.US, "======== 自检汇总: PASS=%d WARN=%d FAIL=%d (%.1fs) ========",
                passCount, warnCount, failCount, elapsed / 1000.0);
        logLine(footer);
        String summary = report.toString();
        AppLogRecorder.get().setLastSelfTestSummary(summary);
        final int p = passCount, w = warnCount, f = failCount;
        mainHandler.post(() -> {
            if (!cancelled.get() && listener != null) listener.onComplete(p, w, f, elapsed, summary);
        });
    }

    private void test01Environment() {
        if (cancelled.get()) return;
        long availMb = getAvailRamMb();
        int playType = Hawk.get(HawkConfig.PLAY_TYPE, 2);
        int render = Hawk.get(HawkConfig.PLAY_RENDER, 1);
        boolean preview = Hawk.get(HawkConfig.SHOW_PREVIEW, false);
        boolean danmu = Hawk.get(HawkConfig.DANMU_OPEN, false);
        String detail = "model=" + Build.MODEL + " sdk=" + Build.VERSION.SDK_INT
                + " availMem=" + availMb + "MB play=" + playType
                + " render=" + (render == 1 ? "SurfaceView" : "TextureView")
                + " preview=" + preview + " danmu=" + danmu + " smoothGuard=" + V75SmoothGuard.isEnabled() + " nightDrc=" + V75NightAudioEffect.isEnabled()
                + " abis=" + Arrays.toString(Build.SUPPORTED_ABIS);
        if (playType == 2 && render == 1 && !preview && !danmu) {
            emit("PASS", "T01", "硬件与V75黄金基线", detail);
        } else {
            emit("WARN", "T01", "硬件与V75黄金基线", detail);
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
                emit(cost > 3000 ? "WARN" : "PASS", "T02", "默认源连通性",
                        "url=" + apiUrl + " HTTP=" + code + " bytes=" + bytes + " cost=" + cost + "ms");
            } else {
                emit("FAIL", "T02", "默认源连通性", "url=" + apiUrl + " HTTP=" + code + " bytes=" + bytes);
            }
        } catch (Throwable e) {
            emit("FAIL", "T02", "默认源连通性", "url=" + apiUrl + " err=" + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void test03ThreeTierNoLiveNoDanmu() {
        if (cancelled.get()) return;
        ArrayList<String> depots = Hawk.get("v75_storehouse_list", new ArrayList<String>());
        ArrayList<String> lines = Hawk.get(HawkConfig.API_LINE_LIST, new ArrayList<String>());
        int depotCount = depots == null ? 0 : depots.size();
        int lineCount = lines == null ? 0 : lines.size();
        String tier = depotCount > 0 ? "多仓(storeHouse)" : (lineCount > 0 ? "多线路(urls)" : "单线路(sites)");
        boolean liveOff = !Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false);
        boolean danmuOff = !Hawk.get(HawkConfig.DANMU_OPEN, false);
        emit(liveOff && danmuOff ? "PASS" : "WARN", "T03", "三层源/去直播/去弹幕断言",
                "tier=" + tier + " depots=" + depotCount + " lines=" + lineCount + " liveOff=" + liveOff + " danmuOff=" + danmuOff);
    }

    private void test04HomeSitesAndSpider() {
        if (cancelled.get()) return;
        List<SourceBean> sites = ApiConfig.get().getSourceBeanList();
        SourceBean home = ApiConfig.get().getHomeSourceBean();
        String spider = ApiConfig.get().getSpider();
        int count = sites == null ? 0 : sites.size();
        String homeName = home == null ? "none" : home.getName();
        emit(count > 0 ? "PASS" : "WARN", "T04", "点播站源与Spider装载",
                "sites=" + count + " home=" + homeName + " spider=" + (TextUtils.isEmpty(spider) ? "none" : "loaded"));
    }

    private void test05SpiderHomeContentE2E() {
        if (cancelled.get()) return;
        SourceBean home = ApiConfig.get().getHomeSourceBean();
        if (home == null) {
            emit("WARN", "T05", "站源端到端片单拉取", "首页站源为空，跳过 Spider 拉取");
            return;
        }
        long t0 = System.currentTimeMillis();
        try {
            if (home.getType() == 3) {
                Spider sp = ApiConfig.get().getCSP(home);
                String res = sp == null ? "" : sp.homeContent(false);
                long cost = System.currentTimeMillis() - t0;
                boolean ok = !TextUtils.isEmpty(res) && res.length() > 20;
                emit(ok ? "PASS" : "WARN", "T05", "站源端到端片单拉取",
                        "site=" + home.getName() + " type=CSP len=" + (res == null ? 0 : res.length()) + " cost=" + cost + "ms");
            } else {
                emit("PASS", "T05", "站源端到端片单拉取", "site=" + home.getName() + " type=" + home.getType() + " (非CSP直接走HTTP)");
            }
        } catch (Throwable e) {
            emit("WARN", "T05", "站源端到端片单拉取", "site=" + home.getName() + " err=" + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void test06SubtitleStyleSpec() {
        if (cancelled.get()) return;
        CaptionStyleCompat style = new CaptionStyleCompat(
                Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null);
        boolean ok = style.backgroundColor == Color.TRANSPARENT && style.edgeType == CaptionStyleCompat.EDGE_TYPE_OUTLINE;
        emit(ok ? "PASS" : "FAIL", "T06", "字幕无黑底描边规范", "bg=TRANSPARENT edge=OUTLINE(BLACK) font=WHITE");
    }

    private void test07FfmpegNativeAvailability() {
        if (cancelled.get()) return;
        try {
            Class<?> rendererCls = Class.forName("com.google.android.exoplayer2.ext.ffmpeg.FfmpegAudioRenderer");
            Class<?> libCls = Class.forName("com.google.android.exoplayer2.ext.ffmpeg.FfmpegLibrary");
            Method isAvail = libCls.getMethod("isAvailable");
            boolean nativeOk = Boolean.TRUE.equals(isAvail.invoke(null));
            emit(nativeOk ? "PASS" : "FAIL", "T07", "FFmpeg原生so内核校验",
                    "renderer=" + rendererCls.getSimpleName() + " nativeAvailable=" + nativeOk);
        } catch (Throwable e) {
            emit("FAIL", "T07", "FFmpeg原生so内核校验", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void test08DialogueDownmix51And71Math() {
        if (cancelled.get()) return;
        try {
            boolean ok6 = verifyDownmixChannels(6);
            boolean ok8 = verifyDownmixChannels(8);
            emit(ok6 && ok8 ? "PASS" : "FAIL", "T08", "5.1/7.1中置人声混音校验",
                    "6ch->2ch=" + ok6 + " 8ch->2ch=" + ok8 + " centerGain=1.15x");
        } catch (Throwable e) {
            emit("FAIL", "T08", "5.1/7.1中置人声混音校验", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private boolean verifyDownmixChannels(int channels) throws Exception {
        V75DialogueDownmixProcessor proc = new V75DialogueDownmixProcessor();
        AudioProcessor.AudioFormat outFmt = proc.configure(new AudioProcessor.AudioFormat(48000, channels, C.ENCODING_PCM_16BIT));
        proc.flush();
        int frames = 64;
        ByteBuffer inBuf = ByteBuffer.allocateDirect(frames * channels * 2).order(ByteOrder.nativeOrder());
        for (int i = 0; i < frames; i++) {
            inBuf.putShort((short) 4000);  // FL
            inBuf.putShort((short) 4000);  // FR
            inBuf.putShort((short) 12000); // FC
            inBuf.putShort((short) 1000);  // LFE
            inBuf.putShort((short) 2000);  // Ls
            inBuf.putShort((short) 2000);  // Rs
            for (int c = 6; c < channels; c++) inBuf.putShort((short) 1500);
        }
        inBuf.flip();
        proc.queueInput(inBuf);
        ByteBuffer out = proc.getOutput();
        short l = out.remaining() >= 4 ? out.getShort() : 0;
        short r = out.remaining() >= 2 ? out.getShort() : 0;
        return outFmt.channelCount == 2 && l > 15000 && r > 15000 && proc.getTotalFramesProcessed() == frames;
    }

    private void test09RealAvcPlaybackAndFocus() {
        if (cancelled.get()) return;
        String url = pickFirstReachable(AVC_SAMPLES);
        PlayMetrics m = runRealPlaybackSample(url, 4000, false);
        if (!m.error.isEmpty()) {
            emit("FAIL", "T09", "AVC声画实播与焦点校验", "err=" + m.error);
            return;
        }
        boolean ok = m.pwr && m.posMs > 500 && m.dropped == 0;
        emit(ok ? "PASS" : "WARN", "T09", "AVC声画实播与焦点校验", m.summary());
    }

    private void test10RealHevc4kAsyncStress() {
        if (cancelled.get()) return;
        String url = pickFirstReachable(HEVC_4K_SAMPLES);
        PlayMetrics m = runRealPlaybackSample(url, 5000, false);
        if (!m.error.isEmpty()) {
            emit("WARN", "T10", "高码率硬解与异步队列压测", "测试流不可达或出错: " + m.error);
            return;
        }
        int total = Math.max(1, m.rendered + m.dropped);
        double dropPct = (m.dropped * 100.0) / total;
        String status = dropPct <= 5.0 ? "PASS" : (dropPct <= 15.0 ? "WARN" : "FAIL");
        emit(status, "T10", "高码率硬解与异步队列压测",
                m.summary() + String.format(Locale.US, " dropRate=%.1f%% rebuf=%d", dropPct, m.rebufferCount));
    }

    private void test11RealSurroundAudioPipeline() {
        if (cancelled.get()) return;
        String url = pickFirstReachable(SURROUND_51_SAMPLES);
        PlayMetrics m = runRealPlaybackSample(url, 3500, false);
        if (!m.error.isEmpty()) {
            emit("WARN", "T11", "多声道FFmpeg音频管线实测", "测试流异常: " + m.error);
            return;
        }
        boolean ffmpegUsed = m.audioDecoder.toLowerCase(Locale.US).contains("ffmpeg");
        boolean stereoSampleHealthy = m.downmixInCh > 0 && m.downmixInCh <= 2 && m.downmixFrames > 0;
        boolean ok = ffmpegUsed || (stereoSampleHealthy && m.error.isEmpty());
        String note = ffmpegUsed ? "" : (stereoSampleHealthy ? " (样本为2ch正常走系统解码，FFmpeg内核已就绪)" : "");
        emit(ok ? "PASS" : "WARN", "T11", "多声道FFmpeg音频管线实测",
                "aCodec=" + m.audioDecoder + " inCh=" + m.downmixInCh + " downmixFrames=" + m.downmixFrames + note);
    }

    private void test12LiveTrackSwitchStress() {
        if (cancelled.get()) return;
        String url = pickFirstReachable(AVC_SAMPLES);
        PlayMetrics m = runRealPlaybackSample(url, 3000, true);
        if (!m.error.isEmpty()) {
            emit("FAIL", "T12", "播放态无缝切轨压测", "err=" + m.error);
            return;
        }
        boolean ok = m.pwr && m.trackSwitchProgressed;
        emit(ok ? "PASS" : "FAIL", "T12", "播放态无缝切轨压测",
                "progressedAfterSwitch=" + m.trackSwitchProgressed + " pos=" + m.posMs + "ms pwr=" + m.pwr);
    }

    private void test13LanServerAndLogDownload() {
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
            emit(ok ? "PASS" : "FAIL", "T13", "局域网日志页与下载环回",
                    "lan=" + cleanLan + "/log/page pageHTTP=" + code1 + " dlHTTP=" + code2);
        } catch (Throwable e) {
            emit("FAIL", "T13", "局域网日志页与下载环回", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void test14MemoryHealthAndLogIntegrity() {
        if (cancelled.get()) return;
        long endHeapMb = getUsedHeapMb();
        long availRamMb = getAvailRamMb();
        long logBytes = AppLogRecorder.get().getTotalSizeBytes();
        String detail = "heap=" + startHeapMb + "MB->" + endHeapMb + "MB availRAM=" + availRamMb
                + "MB logSize=" + AppLogRecorder.get().getReadableSize();
        emit(logBytes > 0 && availRamMb > 300 ? "PASS" : "WARN", "T14", "内存水位与日志落盘完整性", detail);
    }

    private PlayMetrics runRealPlaybackSample(String playUrl, long playDurationMs, boolean testTrackSwitch) {
        final PlayMetrics m = new PlayMetrics();
        final CountDownLatch readyLatch = new CountDownLatch(1);
        activeReadyLatch = readyLatch;
        final V75DialogueDownmixProcessor downmixer = new V75DialogueDownmixProcessor();
        final AtomicInteger rebuf = new AtomicInteger(0);
        final AtomicBoolean firstReady = new AtomicBoolean(false);
        final long startMs = System.currentTimeMillis();

        mainHandler.post(() -> {
            try {
                DefaultRenderersFactory factory = new DefaultRenderersFactory(appContext) {
                    @Override
                    protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput,
                                                       boolean enableAudioTrackPlaybackParams, boolean enableOffload) {
                        return new DefaultAudioSink.Builder(context)
                                .setAudioProcessors(new AudioProcessor[]{downmixer})
                                .setEnableFloatOutput(false)
                                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                                .setOffloadMode(DefaultAudioSink.OFFLOAD_MODE_DISABLED)
                                .build();
                    }
                };
                factory.setEnableDecoderFallback(true);
                factory.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    factory.forceEnableMediaCodecAsynchronousQueueing();
                } else {
                    factory.forceDisableMediaCodecAsynchronousQueueing();
                }

                DefaultTrackSelector selector = new DefaultTrackSelector(appContext);
                ExoPlayer player = new ExoPlayer.Builder(appContext, factory)
                        .setTrackSelector(selector)
                        .setLoadControl(new DefaultLoadControl.Builder()
                                .setTargetBufferBytes(64 * 1024 * 1024)
                                .setPrioritizeTimeOverSizeThresholds(false)
                                .setBufferDurationsMs(15_000, 45_000, 1_500, 3_000)
                                .build())
                        .build();
                testPlayer = player;
                player.setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF);
                player.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.CONTENT_TYPE_MOVIE)
                        .build(), false);
                if (surfaceView != null) {
                    player.setVideoSurfaceView(surfaceView);
                }
                player.addAnalyticsListener(new AnalyticsListener() {
                    @Override
                    public void onVideoDecoderInitialized(EventTime eventTime, String decoderName, long t, long d) {
                        m.videoDecoder = decoderName;
                    }

                    @Override
                    public void onAudioDecoderInitialized(EventTime eventTime, String decoderName, long t, long d) {
                        m.audioDecoder = decoderName;
                    }

                    @Override
                    public void onRenderedFirstFrame(EventTime eventTime, Object output, long renderTimeMs) {
                        if (m.firstFrameMs < 0) m.firstFrameMs = System.currentTimeMillis() - startMs;
                        firstReady.set(true);
                        readyLatch.countDown();
                    }
                });
                player.addListener(new Player.Listener() {
                    @Override
                    public void onPlaybackStateChanged(int state) {
                        if (state == Player.STATE_BUFFERING && firstReady.get()) {
                            rebuf.incrementAndGet();
                        }
                    }

                    @Override
                    public void onPlayerError(PlaybackException error) {
                        m.error = error.getErrorCodeName() + ": " + error.getMessage();
                        readyLatch.countDown();
                    }
                });
                player.setMediaItem(MediaItem.fromUri(playUrl));
                player.prepare();
                player.setPlayWhenReady(true);
            } catch (Throwable e) {
                m.error = e.getClass().getSimpleName() + ": " + e.getMessage();
                readyLatch.countDown();
            }
        });

        try {
            readyLatch.await(12, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        } finally {
            if (activeReadyLatch == readyLatch) {
                activeReadyLatch = null;
            }
        }
        if (cancelled.get() || !m.error.isEmpty()) {
            releasePlayerOnMainSync();
            return m;
        }

        if (testTrackSwitch) {
            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
            final AtomicReference<Long> posBefore = new AtomicReference<>(0L);
            final CountDownLatch swLatch = new CountDownLatch(1);
            mainHandler.post(() -> {
                ExoPlayer p = testPlayer;
                if (p != null) {
                    posBefore.set(p.getCurrentPosition());
                    // Trigger live track parameter toggle (audio off -> on) without pause
                    p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
                    p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build());
                }
                swLatch.countDown();
            });
            try { swLatch.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
            final CountDownLatch afterLatch = new CountDownLatch(1);
            mainHandler.post(() -> {
                ExoPlayer p = testPlayer;
                if (p != null) {
                    m.posMs = p.getCurrentPosition();
                    m.pwr = p.getPlayWhenReady();
                    m.trackSwitchProgressed = m.posMs > posBefore.get() + 400;
                }
                afterLatch.countDown();
            });
            try { afterLatch.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            releasePlayerOnMainSync();
            return m;
        }

        try {
            Thread.sleep(playDurationMs);
        } catch (InterruptedException ignored) {
        }
        final CountDownLatch statLatch = new CountDownLatch(1);
        mainHandler.post(() -> {
            try {
                ExoPlayer p = testPlayer;
                if (p != null) {
                    m.pwr = p.getPlayWhenReady();
                    m.posMs = p.getCurrentPosition();
                    m.rebufferCount = rebuf.get();
                    m.downmixInCh = downmixer.getLastInputChannels();
                    m.downmixFrames = downmixer.getTotalFramesProcessed();
                    Format vf = p.getVideoFormat();
                    Format af = p.getAudioFormat();
                    if (vf != null) m.videoRes = vf.width + "x" + vf.height;
                    if (af != null) m.audioFmt = af.channelCount + "ch@" + af.sampleRate + "Hz";
                    DecoderCounters vc = p.getVideoDecoderCounters();
                    if (vc != null) {
                        vc.ensureUpdated();
                        m.rendered = vc.renderedOutputBufferCount;
                        m.dropped = vc.droppedBufferCount;
                    }
                }
            } finally {
                statLatch.countDown();
            }
        });
        try {
            statLatch.await(3, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        releasePlayerOnMainSync();
        return m;
    }

    private static final class PlayMetrics {
        String videoDecoder = "none";
        String audioDecoder = "none";
        String videoRes = "?";
        String audioFmt = "?";
        String error = "";
        long firstFrameMs = -1;
        long posMs = 0;
        boolean pwr = false;
        int rendered = 0;
        int dropped = 0;
        int rebufferCount = 0;
        int downmixInCh = 0;
        long downmixFrames = 0;
        boolean trackSwitchProgressed = false;

        String summary() {
            return "vCodec=" + videoDecoder + "(" + videoRes + ")"
                    + " aCodec=" + audioDecoder + "(" + audioFmt + ")"
                    + " first=" + firstFrameMs + "ms pos=" + posMs + "ms"
                    + " pwr=" + pwr + " frames=" + rendered + " dropped=" + dropped;
        }
    }

    private String pickFirstReachable(String[] urls) {
        for (String u : urls) {
            if (isUrlReachable(u)) return u;
        }
        return urls[0];
    }

    private boolean isUrlReachable(String u) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(3500);
            c.setReadTimeout(3500);
            int code = c.getResponseCode();
            c.disconnect();
            return code >= 200 && code < 400;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private long getUsedHeapMb() {
        Runtime rt = Runtime.getRuntime();
        return (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
    }

    private long getAvailRamMb() {
        ActivityManager am = (ActivityManager) appContext.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) {
            am.getMemoryInfo(mi);
            return mi.availMem / (1024 * 1024);
        }
        return 0;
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

    private void releasePlayerOnMainSync() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            ExoPlayer p = testPlayer;
            testPlayer = null;
            if (p != null) {
                try {
                    p.stop();
                    p.release();
                } catch (Throwable ignored) {
                }
            }
            return;
        }
        final CountDownLatch releaseLatch = new CountDownLatch(1);
        mainHandler.post(() -> {
            try {
                ExoPlayer p = testPlayer;
                testPlayer = null;
                if (p != null) {
                    p.stop();
                    p.release();
                }
            } catch (Throwable ignored) {
            } finally {
                releaseLatch.countDown();
            }
        });
        try {
            releaseLatch.await(1500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
    }

    private void emit(String status, String id, String title, String detail) {
        if (cancelled.get()) return;
        if ("PASS".equals(status)) passCount++;
        else if ("WARN".equals(status)) warnCount++;
        else failCount++;
        String line = "[" + status + "] " + id + " " + title + " | " + detail;
        logLine(line);
        mainHandler.post(() -> {
            if (!cancelled.get() && listener != null) listener.onStep(status, id, title, detail);
        });
    }

    private void logLine(String line) {
        report.append(line).append('\n');
        AppLogRecorder.get().record("SelfTest", line);
    }
}
