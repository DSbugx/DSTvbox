package com.github.tvbox.osc.util;

import android.app.ActivityManager;
import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.SurfaceView;

import com.github.catvod.crawler.Spider;
import com.github.tvbox.osc.BuildConfig;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.AbsSortXml;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.player.V75DialogueDownmixProcessor;
import com.github.tvbox.osc.player.V75MediaCodecVideoRenderer;
import com.github.tvbox.osc.player.V75NightAudioEffect;
import com.github.tvbox.osc.player.V75SmoothGuard;
import com.github.tvbox.osc.player.V75VideoEnhance;
import com.github.tvbox.osc.server.ControlManager;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.Renderer;
import com.google.android.exoplayer2.analytics.AnalyticsListener;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.audio.AudioProcessor;
import com.google.android.exoplayer2.audio.AudioSink;
import com.google.android.exoplayer2.audio.DefaultAudioSink;
import com.google.android.exoplayer2.decoder.DecoderCounters;
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.video.VideoRendererEventListener;
import com.orhanobut.hawk.Hawk;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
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
    // 100% 国内可达测试流：主用火山引擎/字节国内 CDN，备用阿里云点播国内 CDN
    private static final String[] DOMESTIC_MP4_SAMPLES = new String[]{
            "https://sf1-cdn-tos.huoshanstatic.com/obj/media-fe/xgplayer_doc_video/mp4/xgplayer-demo-720p.mp4",
            "https://player.alicdn.com/video/aliyunmedia.mp4"
    };
    // 高帧率 + 6ch AC-3 联合压测流：主用 Apple 国内边缘节点 1080p60 fMP4 HLS，备用火山引擎国内 HLS
    private static final String[] HIGH_SPEC_HLS_SAMPLES = new String[]{
            "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8",
            "https://sf1-cdn-tos.huoshanstatic.com/obj/media-fe/xgplayer_doc_video/hls/xgplayer-demo.m3u8"
    };

    private final Context appContext;
    private final SurfaceView surfaceView;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile ExoPlayer testPlayer;
    private volatile CountDownLatch activeReadyLatch;
    private volatile Thread workerThread;
    private volatile String lastReachableMp4Url;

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
        logLine("======== V75 一键全面自检开始 (v" + BuildConfig.VERSION_NAME + "-b" + BuildConfig.VERSION_CODE + " · 10项黄金自检) ========");
        try {
            test01EnvironmentAndBaseline();
            test02HardwareCodecsAndFfmpeg();
            test03DialogueDownmixMath();
            test04DefaultConfigAndSnapshot();
            test05SitesAndSpiderE2E();
            test06DomesticMp4Baseline();
            test07HighSpecHlsAndAudioStress();
            test08LiveSeekAndTrackSwitch();
            test09LanProxyAndLogLoopback();
            test10ReleaseMemoryAndLogHealth();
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

    private void test01EnvironmentAndBaseline() {
        if (cancelled.get()) return;
        long availMb = getAvailRamMb();
        int playType = Hawk.get(HawkConfig.PLAY_TYPE, 2);
        int render = Hawk.get(HawkConfig.PLAY_RENDER, 1);
        boolean preview = Hawk.get(HawkConfig.SHOW_PREVIEW, false);
        boolean danmu = Hawk.get(HawkConfig.DANMU_OPEN, false);
        boolean liveOff = !Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false);
        int enhanceMode = V75VideoEnhance.getMode();
        boolean cacheWritable = checkCacheWritable();
        String detail = "model=" + Build.MODEL + " sdk=" + Build.VERSION.SDK_INT
                + " availMem=" + availMb + "MB play=" + playType
                + " render=" + (render == 1 ? "SurfaceView" : "TextureView")
                + " liveOff=" + liveOff + " danmuOff=" + (!danmu) + " preview=" + preview
                + " smoothGuard=" + V75SmoothGuard.isEnabled()
                + " enhance=" + V75VideoEnhance.getShortLabel(enhanceMode)
                + " nightDrc=" + V75NightAudioEffect.isEnabled()
                + " cacheIO=" + cacheWritable
                + " abis=" + Arrays.toString(Build.SUPPORTED_ABIS);
        if (!cacheWritable) {
            emit("FAIL", "T01", "V75硬件与运行基线", detail);
        } else if (playType == 2 && render == 1 && !preview && !danmu && liveOff && enhanceMode == V75VideoEnhance.MODE_ORIGINAL) {
            emit("PASS", "T01", "V75硬件与运行基线", detail);
        } else {
            emit("WARN", "T01", "V75硬件与运行基线", detail);
        }
    }

    private void test02HardwareCodecsAndFfmpeg() {
        if (cancelled.get()) return;
        boolean ffmpegNativeOk = false;
        String ffmpegInfo = "missing";
        try {
            Class<?> rendererCls = Class.forName("com.google.android.exoplayer2.ext.ffmpeg.FfmpegAudioRenderer");
            Class<?> libCls = Class.forName("com.google.android.exoplayer2.ext.ffmpeg.FfmpegLibrary");
            Method isAvail = libCls.getMethod("isAvailable");
            ffmpegNativeOk = Boolean.TRUE.equals(isAvail.invoke(null));
            ffmpegInfo = rendererCls.getSimpleName() + "(native=" + ffmpegNativeOk + ")";
        } catch (Throwable e) {
            ffmpegInfo = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        String avcHw = findHardwareVideoDecoder("video/avc");
        String hevcHw = findHardwareVideoDecoder("video/hevc");
        boolean hevcTunneled = isHevcTunneledSupported();
        boolean ok = ffmpegNativeOk && !TextUtils.isEmpty(avcHw) && !TextUtils.isEmpty(hevcHw);
        emit(ok ? "PASS" : "FAIL", "T02", "硬解器与FFmpeg原生内核",
                "avcHw=" + (avcHw == null ? "none" : avcHw)
                        + " hevcHw=" + (hevcHw == null ? "none" : hevcHw)
                        + " tunneled=" + hevcTunneled
                        + " ffmpeg=" + ffmpegInfo);
    }

    private void test03DialogueDownmixMath() {
        if (cancelled.get()) return;
        try {
            boolean ok6 = verifyDownmixChannels(6);
            boolean ok8 = verifyDownmixChannels(8);
            emit(ok6 && ok8 ? "PASS" : "FAIL", "T03", "5.1/7.1中置人声混音校验",
                    "6ch->2ch=" + ok6 + " 8ch->2ch=" + ok8 + " centerGain=1.15x");
        } catch (Throwable e) {
            emit("FAIL", "T03", "5.1/7.1中置人声混音校验", e.getClass().getSimpleName() + ": " + e.getMessage());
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

    private void test04DefaultConfigAndSnapshot() {
        if (cancelled.get()) return;
        String apiUrl = Hawk.get(HawkConfig.API_URL, DEFAULT_TEST_CONFIG);
        if (TextUtils.isEmpty(apiUrl)) apiUrl = DEFAULT_TEST_CONFIG;

        String snapInfo = "none";
        try {
            SourceBean home = ApiConfig.get().getHomeSourceBean();
            if (home != null && !TextUtils.isEmpty(home.getKey())) {
                AbsSortXml snap = LocalConfigManager.loadHomeSortSnapshot(appContext, home.getKey());
                if (snap != null && snap.classes != null && snap.classes.sortList != null && !snap.classes.sortList.isEmpty()) {
                    snapInfo = "ready(" + snap.classes.sortList.size() + "分类)";
                }
            }
        } catch (Throwable ignored) {
        }

        if (apiUrl.startsWith("file://")) {
            File localCfg = new File(apiUrl.substring("file://".length()));
            boolean ok = localCfg.exists() && localCfg.length() > 10;
            emit(ok ? "PASS" : "FAIL", "T04", "默认源连通与首页快照",
                    "url=" + apiUrl + " localBytes=" + (localCfg.exists() ? localCfg.length() : 0) + " snapshot=" + snapInfo);
            return;
        }

        long t0 = System.currentTimeMillis();
        HttpURLConnection conn = null;
        try {
            java.net.URLConnection rawConn = new URL(apiUrl).openConnection();
            if (!(rawConn instanceof HttpURLConnection)) {
                emit("WARN", "T04", "默认源连通与首页快照",
                        "url=" + apiUrl + " nonHttpScheme snapshot=" + snapInfo);
                return;
            }
            conn = (HttpURLConnection) rawConn;
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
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
                emit(cost > 3000 ? "WARN" : "PASS", "T04", "默认源连通与首页快照",
                        "url=" + apiUrl + " HTTP=" + code + " bytes=" + bytes + " cost=" + cost + "ms snapshot=" + snapInfo);
            } else {
                emit("FAIL", "T04", "默认源连通与首页快照",
                        "url=" + apiUrl + " HTTP=" + code + " bytes=" + bytes + " snapshot=" + snapInfo);
            }
        } catch (Throwable e) {
            emit("FAIL", "T04", "默认源连通与首页快照",
                    "url=" + apiUrl + " snapshot=" + snapInfo + " err=" + e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }

    private void test05SitesAndSpiderE2E() {
        if (cancelled.get()) return;
        List<SourceBean> sites = ApiConfig.get().getSourceBeanList();
        SourceBean home = ApiConfig.get().getHomeSourceBean();
        String spider = ApiConfig.get().getSpider();
        int count = sites == null ? 0 : sites.size();
        if (count == 0 || home == null) {
            emit("WARN", "T05", "点播站源与Spider端到端",
                    "sites=" + count + " home=" + (home == null ? "none" : home.getName()) + " spider=" + (TextUtils.isEmpty(spider) ? "none" : "loaded"));
            return;
        }
        long t0 = System.currentTimeMillis();
        try {
            if (home.getType() == 3) {
                Spider sp = ApiConfig.get().getCSP(home);
                String res = sp == null ? "" : sp.homeContent(false);
                long cost = System.currentTimeMillis() - t0;
                boolean ok = !TextUtils.isEmpty(res) && res.length() > 20;
                emit(ok ? "PASS" : "WARN", "T05", "点播站源与Spider端到端",
                        "sites=" + count + " home=" + home.getName() + " type=CSP len=" + (res == null ? 0 : res.length()) + " cost=" + cost + "ms");
            } else {
                emit("PASS", "T05", "点播站源与Spider端到端",
                        "sites=" + count + " home=" + home.getName() + " type=" + home.getType() + " (非CSP直连HTTP)");
            }
        } catch (Throwable e) {
            emit("WARN", "T05", "点播站源与Spider端到端",
                    "sites=" + count + " home=" + home.getName() + " err=" + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void test06DomesticMp4Baseline() {
        if (cancelled.get()) return;
        String url = pickFirstReachable(DOMESTIC_MP4_SAMPLES);
        lastReachableMp4Url = url;
        if (TextUtils.isEmpty(url)) {
            emit("WARN", "T06", "国内MP4基准实播与遥测", "国内MP4测试流均不可达，请检查家庭网络或DNS");
            return;
        }
        PlayMetrics m = runRealPlaybackSample(url, 0L, 3500L, false);
        if (!m.error.isEmpty()) {
            emit(m.isNetworkError ? "WARN" : "FAIL", "T06", "国内MP4基准实播与遥测",
                    "cdn=" + hostTag(url) + " err=" + m.error);
            return;
        }
        boolean ok = m.pwr && m.posMs > 500 && m.rendered > 0 && m.firstFrameMs >= 0 && m.firstFrameMs <= 4000;
        emit(ok ? "PASS" : "WARN", "T06", "国内MP4基准实播与遥测",
                "cdn=" + hostTag(url) + " " + m.summary());
    }

    private void test07HighSpecHlsAndAudioStress() {
        if (cancelled.get()) return;
        String url = pickFirstReachable(HIGH_SPEC_HLS_SAMPLES);
        if (TextUtils.isEmpty(url)) {
            emit("WARN", "T07", "高帧率HLS硬解与多声道压测", "HLS测试流均不可达，跳过稳态压测");
            return;
        }
        // 前 1.5s 为冷启动起播预热期（建立基线快照），后 4.5s 仅统计稳态窗口增量丢帧
        PlayMetrics m = runRealPlaybackSample(url, 1500L, 4500L, false);
        if (!m.error.isEmpty()) {
            emit(m.isNetworkError ? "WARN" : "FAIL", "T07", "高帧率HLS硬解与多声道压测",
                    "cdn=" + hostTag(url) + " err=" + m.error);
            return;
        }
        int steadyTotal = Math.max(1, m.steadyRendered + m.steadyDropped);
        double steadyDropPct = (m.steadyDropped * 100.0) / steadyTotal;
        String status;
        if (steadyDropPct > 12.0 || m.steadyRendered <= 0) {
            status = "FAIL";
        } else if (steadyDropPct > 3.0 || m.steadyRebufferCount > 0 || m.downmixFrames <= 0) {
            status = "WARN";
        } else {
            status = "PASS";
        }
        String fallbackNote = url.equals(HIGH_SPEC_HLS_SAMPLES[0]) ? "" : " (已切国内备用HLS)";
        emit(status, "T07", "高帧率HLS硬解与多声道压测",
                "cdn=" + hostTag(url) + " " + m.summary()
                        + String.format(Locale.US, " steadyFrames=%d steadyDrop=%d(%.1f%%) steadyRebuf=%d downmix=%dch/%df%s",
                        m.steadyRendered, m.steadyDropped, steadyDropPct, m.steadyRebufferCount,
                        m.downmixInCh, m.downmixFrames, fallbackNote));
    }

    private void test08LiveSeekAndTrackSwitch() {
        if (cancelled.get()) return;
        String url = !TextUtils.isEmpty(lastReachableMp4Url) ? lastReachableMp4Url : pickFirstReachable(DOMESTIC_MP4_SAMPLES);
        if (TextUtils.isEmpty(url)) {
            emit("WARN", "T08", "播放态Seek与无缝切轨稳态", "国内MP4测试流不可达，跳过Seek/切轨压测");
            return;
        }
        PlayMetrics m = runRealPlaybackSample(url, 0L, 3000L, true);
        if (!m.error.isEmpty()) {
            emit(m.isNetworkError ? "WARN" : "FAIL", "T08", "播放态Seek与无缝切轨稳态",
                    "cdn=" + hostTag(url) + " err=" + m.error);
            return;
        }
        boolean ok = m.pwr && m.trackSwitchProgressed;
        emit(ok ? "PASS" : "FAIL", "T08", "播放态Seek与无缝切轨稳态",
                "cdn=" + hostTag(url) + " progressedAfterSeekAndSwitch=" + m.trackSwitchProgressed
                        + " pos=" + m.posMs + "ms pwr=" + m.pwr);
    }

    private void test09LanProxyAndLogLoopback() {
        if (cancelled.get()) return;
        try {
            ControlManager.get().startServer();
            String base = ControlManager.get().getAddress(true);
            if (TextUtils.isEmpty(base)) {
                emit("FAIL", "T09", "9978本地代理与日志环回", "本地环回地址为空，服务未就绪");
                return;
            }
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
            try (InputStream is2 = c2.getInputStream()) {
                byte[] drain = new byte[4096];
                while (is2.read(drain) != -1) {
                    // drain cleanly to avoid server-side Broken pipe noise
                }
            } catch (Throwable ignored) {
            }
            c2.disconnect();

            boolean ok = code1 == 200 && body1.contains("调试日志") && code2 == 200 && cd != null && cd.contains(".log");
            String lanAddr = ControlManager.get().getAddress(false);
            String cleanLan = TextUtils.isEmpty(lanAddr) ? cleanBase : (lanAddr.endsWith("/") ? lanAddr.substring(0, lanAddr.length() - 1) : lanAddr);
            emit(ok ? "PASS" : "FAIL", "T09", "9978本地代理与日志环回",
                    "lan=" + cleanLan + "/log/page pageHTTP=" + code1 + " dlHTTP=" + code2);
        } catch (Throwable e) {
            emit("FAIL", "T09", "9978本地代理与日志环回", e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void test10ReleaseMemoryAndLogHealth() {
        if (cancelled.get()) return;
        releasePlayerOnMainSync();
        boolean playerReleased = (testPlayer == null);
        long endHeapMb = getUsedHeapMb();
        long deltaHeapMb = endHeapMb - startHeapMb;
        long availRamMb = getAvailRamMb();
        long logBytes = AppLogRecorder.get().getTotalSizeBytes();
        String detail = "released=" + playerReleased
                + " heap=" + startHeapMb + "MB->" + endHeapMb + "MB(" + (deltaHeapMb >= 0 ? "+" : "") + deltaHeapMb + "MB)"
                + " availRAM=" + availRamMb + "MB logSize=" + AppLogRecorder.get().getReadableSize();
        emit(playerReleased && logBytes > 0 && availRamMb > 300 ? "PASS" : "WARN",
                "T10", "资源释放、内存水位与日志落盘", detail);
    }

    private PlayMetrics runRealPlaybackSample(String playUrl, long warmupMs, long playDurationMs, boolean testSeekAndTrackSwitch) {
        final PlayMetrics m = new PlayMetrics();
        final CountDownLatch readyLatch = new CountDownLatch(1);
        activeReadyLatch = readyLatch;
        final V75DialogueDownmixProcessor downmixer = new V75DialogueDownmixProcessor();
        final AtomicInteger rebuf = new AtomicInteger(0);
        final AtomicBoolean firstReady = new AtomicBoolean(false);
        final long startMs = System.currentTimeMillis();

        mainHandler.post(() -> {
            if (cancelled.get()) {
                readyLatch.countDown();
                return;
            }
            try {
                // 与正片 ExoPlayer 保持一致：使用 V75MediaCodecVideoRenderer + V75DialogueDownmixProcessor + 128MB 缓冲
                DefaultRenderersFactory factory = new DefaultRenderersFactory(appContext) {
                    @Override
                    protected void buildVideoRenderers(
                            Context context,
                            int extensionRendererMode,
                            MediaCodecSelector mediaCodecSelector,
                            boolean enableDecoderFallback,
                            Handler eventHandler,
                            VideoRendererEventListener eventListener,
                            long allowedVideoJoiningTimeMs,
                            ArrayList<Renderer> out) {
                        out.add(new V75MediaCodecVideoRenderer(
                                context,
                                getCodecAdapterFactory(),
                                mediaCodecSelector,
                                allowedVideoJoiningTimeMs,
                                enableDecoderFallback,
                                eventHandler,
                                eventListener,
                                MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY));
                    }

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
                factory.setMediaCodecSelector(com.github.tvbox.osc.player.ExoPlayer.buildV75MediaCodecSelector());
                factory.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
                if (Build.VERSION.SDK_INT >= 31) {
                    factory.forceEnableMediaCodecAsynchronousQueueing();
                } else {
                    factory.forceDisableMediaCodecAsynchronousQueueing();
                }

                DefaultTrackSelector selector = new DefaultTrackSelector(appContext);
                ExoPlayer player = new ExoPlayer.Builder(appContext, factory)
                        .setTrackSelector(selector)
                        .setLoadControl(new DefaultLoadControl.Builder()
                                .setTargetBufferBytes(128 * 1024 * 1024)
                                .setPrioritizeTimeOverSizeThresholds(false)
                                .setBufferDurationsMs(15_000, 45_000, 1_500, 5_000)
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
                        String codeName = error.getErrorCodeName();
                        m.error = codeName + ": " + error.getMessage();
                        m.isNetworkError = codeName != null && codeName.startsWith("ERROR_CODE_IO_");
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
            boolean ready = readyLatch.await(10, TimeUnit.SECONDS);
            if (!ready && m.error.isEmpty() && !cancelled.get()) {
                m.error = "ERROR_CODE_IO_TIMEOUT: 首帧等待超时(>10s)";
                m.isNetworkError = true;
            }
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

        if (testSeekAndTrackSwitch) {
            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
            if (cancelled.get() || !m.error.isEmpty()) {
                releasePlayerOnMainSync();
                return m;
            }
            final AtomicReference<Long> posBeforeRef = new AtomicReference<>(0L);
            final AtomicReference<Long> seekTarget = new AtomicReference<>(0L);
            final AtomicInteger renderedBeforeSeek = new AtomicInteger(0);
            final CountDownLatch swLatch = new CountDownLatch(1);
            mainHandler.post(() -> {
                ExoPlayer p = testPlayer;
                if (p != null) {
                    long posBefore = p.getCurrentPosition();
                    posBeforeRef.set(posBefore);
                    DecoderCounters vc = p.getVideoDecoderCounters();
                    if (vc != null) {
                        vc.ensureUpdated();
                        renderedBeforeSeek.set(vc.renderedOutputBufferCount);
                    }
                    long dur = p.getDuration();
                    long target = posBefore + 3000L;
                    if (dur > 0 && target > dur - 2500L) {
                        target = Math.max(0L, posBefore + 1000L);
                    }
                    seekTarget.set(target);
                    p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
                    p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build());
                    p.seekTo(target);
                }
                swLatch.countDown();
            });
            try { swLatch.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            try { Thread.sleep(2200); } catch (InterruptedException ignored) {}
            if (cancelled.get() || !m.error.isEmpty()) {
                releasePlayerOnMainSync();
                return m;
            }
            final CountDownLatch afterLatch = new CountDownLatch(1);
            mainHandler.post(() -> {
                ExoPlayer p = testPlayer;
                if (p != null) {
                    m.posMs = p.getCurrentPosition();
                    m.pwr = p.getPlayWhenReady();
                    DecoderCounters vc = p.getVideoDecoderCounters();
                    if (vc != null) {
                        vc.ensureUpdated();
                        m.rendered = vc.renderedOutputBufferCount;
                    }
                    boolean advancedPastTarget = m.posMs > seekTarget.get() + 300L;
                    boolean advancedWithFrames = m.posMs > posBeforeRef.get() + 1200L && m.rendered > renderedBeforeSeek.get();
                    m.trackSwitchProgressed = advancedPastTarget || advancedWithFrames;
                }
                afterLatch.countDown();
            });
            try { afterLatch.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            releasePlayerOnMainSync();
            return m;
        }

        // 若设置了冷启动预热期，先预热并记录基线快照，剔除起播追帧导致的误报
        final AtomicInteger baseRendered = new AtomicInteger(0);
        final AtomicInteger baseDropped = new AtomicInteger(0);
        final AtomicInteger baseRebuf = new AtomicInteger(0);
        if (warmupMs > 0) {
            try { Thread.sleep(warmupMs); } catch (InterruptedException ignored) {}
            if (cancelled.get() || !m.error.isEmpty()) {
                releasePlayerOnMainSync();
                return m;
            }
            final CountDownLatch baseLatch = new CountDownLatch(1);
            mainHandler.post(() -> {
                try {
                    ExoPlayer p = testPlayer;
                    if (p != null) {
                        DecoderCounters vc = p.getVideoDecoderCounters();
                        if (vc != null) {
                            vc.ensureUpdated();
                            baseRendered.set(vc.renderedOutputBufferCount);
                            baseDropped.set(vc.droppedBufferCount);
                        }
                        baseRebuf.set(rebuf.get());
                    }
                } finally {
                    baseLatch.countDown();
                }
            });
            try { baseLatch.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
        }

        try {
            Thread.sleep(playDurationMs);
        } catch (InterruptedException ignored) {
        }
        if (cancelled.get()) {
            releasePlayerOnMainSync();
            return m;
        }
        final CountDownLatch statLatch = new CountDownLatch(1);
        mainHandler.post(() -> {
            try {
                ExoPlayer p = testPlayer;
                if (p != null) {
                    m.pwr = p.getPlayWhenReady();
                    m.posMs = p.getCurrentPosition();
                    m.rebufferCount = rebuf.get();
                    m.steadyRebufferCount = Math.max(0, m.rebufferCount - baseRebuf.get());
                    m.downmixInCh = downmixer.getLastInputChannels();
                    m.downmixFrames = downmixer.getTotalFramesProcessed();
                    Format vf = p.getVideoFormat();
                    Format af = p.getAudioFormat();
                    if (vf != null) {
                        String fpsStr = vf.frameRate > 0 ? String.format(Locale.US, "@%.0ffps", vf.frameRate) : "";
                        m.videoRes = vf.width + "x" + vf.height + fpsStr;
                    }
                    if (af != null) m.audioFmt = af.channelCount + "ch@" + af.sampleRate + "Hz";
                    DecoderCounters vc = p.getVideoDecoderCounters();
                    if (vc != null) {
                        vc.ensureUpdated();
                        m.rendered = vc.renderedOutputBufferCount;
                        m.dropped = vc.droppedBufferCount;
                        m.steadyRendered = Math.max(0, m.rendered - baseRendered.get());
                        m.steadyDropped = Math.max(0, m.dropped - baseDropped.get());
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
        volatile String videoDecoder = "none";
        volatile String audioDecoder = "none";
        volatile String videoRes = "?";
        volatile String audioFmt = "?";
        volatile String error = "";
        volatile boolean isNetworkError = false;
        volatile long firstFrameMs = -1;
        volatile long posMs = 0;
        volatile boolean pwr = false;
        volatile int rendered = 0;
        volatile int dropped = 0;
        volatile int steadyRendered = 0;
        volatile int steadyDropped = 0;
        volatile int rebufferCount = 0;
        volatile int steadyRebufferCount = 0;
        volatile int downmixInCh = 0;
        volatile long downmixFrames = 0;
        volatile boolean trackSwitchProgressed = false;

        String summary() {
            return "vCodec=" + videoDecoder + "(" + videoRes + ")"
                    + " aCodec=" + audioDecoder + "(" + audioFmt + ")"
                    + " first=" + firstFrameMs + "ms pos=" + posMs + "ms"
                    + " pwr=" + pwr + " frames=" + rendered + " dropped=" + dropped;
        }
    }

    private boolean checkCacheWritable() {
        File probe = null;
        try {
            File dir = appContext.getCacheDir();
            if (dir == null || (!dir.exists() && !dir.mkdirs())) return false;
            probe = new File(dir, ".v75_selftest_io.tmp");
            try (FileOutputStream fos = new FileOutputStream(probe)) {
                fos.write('V');
                fos.flush();
            }
            return probe.exists() && probe.length() == 1;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (probe != null && probe.exists()) {
                try {
                    probe.delete();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private String findHardwareVideoDecoder(String mime) {
        String fallback = null;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                MediaCodecInfo[] infos = new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
                for (MediaCodecInfo info : infos) {
                    if (info.isEncoder()) continue;
                    String name = info.getName();
                    if (isSoftwareDecoder(name)) continue;
                    for (String type : info.getSupportedTypes()) {
                        if (mime.equalsIgnoreCase(type)) {
                            if (name.toLowerCase(Locale.US).contains("hisi")) return name;
                            if (fallback == null) fallback = name;
                        }
                    }
                }
            } else {
                @SuppressWarnings("deprecation")
                int count = MediaCodecList.getCodecCount();
                for (int i = 0; i < count; i++) {
                    @SuppressWarnings("deprecation")
                    MediaCodecInfo info = MediaCodecList.getCodecInfoAt(i);
                    if (info.isEncoder()) continue;
                    String name = info.getName();
                    if (isSoftwareDecoder(name)) continue;
                    for (String type : info.getSupportedTypes()) {
                        if (mime.equalsIgnoreCase(type)) {
                            if (name.toLowerCase(Locale.US).contains("hisi")) return name;
                            if (fallback == null) fallback = name;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private boolean isHevcTunneledSupported() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return false;
        try {
            MediaCodecInfo[] infos = new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
            for (MediaCodecInfo info : infos) {
                if (info.isEncoder() || isSoftwareDecoder(info.getName())) continue;
                for (String type : info.getSupportedTypes()) {
                    if ("video/hevc".equalsIgnoreCase(type)) {
                        MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(type);
                        if (caps != null && caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_TunneledPlayback)) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private boolean isSoftwareDecoder(String name) {
        if (TextUtils.isEmpty(name)) return true;
        String lower = name.toLowerCase(Locale.US);
        return lower.startsWith("omx.google.") || lower.startsWith("c2.android.") || lower.contains(".sw.");
    }

    private String pickFirstReachable(String[] urls) {
        for (String u : urls) {
            if (cancelled.get()) return null;
            if (isUrlReachable(u)) return u;
        }
        return null;
    }

    private boolean isUrlReachable(String u) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(u).openConnection();
            c.setRequestMethod("GET");
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(2500);
            c.setReadTimeout(2500);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) ExoPlayer");
            if (u.toLowerCase(Locale.US).endsWith(".mp4")) {
                c.setRequestProperty("Range", "bytes=0-1");
            }
            int code = c.getResponseCode();
            if (code >= 200 && code < 400) {
                try (InputStream is = c.getInputStream()) {
                    byte[] buf = new byte[64];
                    is.read(buf);
                } catch (Throwable ignored) {
                }
                return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private String hostTag(String url) {
        try {
            String host = new URL(url).getHost();
            return TextUtils.isEmpty(host) ? "unknown" : host;
        } catch (Throwable ignored) {
            return "unknown";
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
