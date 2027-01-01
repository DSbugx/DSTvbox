package com.github.tvbox.osc.player;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Pair;

import com.github.tvbox.osc.util.AudioTrackMemory;
import com.github.tvbox.osc.util.LOG;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.audio.AudioSink;
import com.google.android.exoplayer2.audio.DefaultAudioSink;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.Renderer;
import com.google.android.exoplayer2.RenderersFactory;
import com.google.android.exoplayer2.analytics.AnalyticsListener;
import com.google.android.exoplayer2.mediacodec.MediaCodecInfo;
import com.google.android.exoplayer2.mediacodec.MediaCodecSelector;
import com.google.android.exoplayer2.mediacodec.MediaCodecUtil;
import com.google.android.exoplayer2.video.ColorInfo;
import com.google.android.exoplayer2.video.VideoRendererEventListener;
import com.google.android.exoplayer2.Tracks;
import com.google.android.exoplayer2.decoder.DecoderCounters;
import com.google.android.exoplayer2.source.TrackGroup;
import com.google.android.exoplayer2.source.TrackGroupArray;
import com.google.android.exoplayer2.text.Cue;
import com.google.android.exoplayer2.text.CueGroup;
import com.google.android.exoplayer2.text.TextOutput;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.trackselection.MappingTrackSelector;
import com.google.android.exoplayer2.util.MimeTypes;

import java.util.ArrayList;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import xyz.doikki.videoplayer.exo.ExoMediaPlayer;
import xyz.doikki.videoplayer.exo.V75HlsPrefetchManager;

public class ExoPlayer extends ExoMediaPlayer {

    private static final long BUFFERING_TIMEOUT_MS = 15_000;
    private static final long RECOVERY_SUCCESS_PROGRESS_MS = 5_000;
    private static AudioTrackMemory memory;
    private final V75NightAudioEffect nightAudioEffect = new V75NightAudioEffect();
    private volatile long internalSubtitleDelayUs;
    private OnCuesListener onCuesListener;
    private boolean defaultSubtitleTrackSelected;
    private boolean defaultSubtitleTrackSelectionClosed;
    private Handler bufferingHandler;
    private boolean vodPlaybackReady;
    private boolean bufferingRecoveryAttempted;
    private long bufferingRecoveryReadyPosition = C.TIME_UNSET;
    private long bufferingPosition;
    private long bufferingBufferedPosition;
    private int telemetryRebufferCount = 0;
    private boolean telemetryWasReady = false;
    private static volatile java.lang.ref.WeakReference<ExoPlayer> sActiveInstance = null;
    private long lastStatsRendered = -1L;
    private long lastStatsTimeMs = 0L;
    private int lastMeasuredFps = -1;

    public static final class V75LiveStats {
        public final int width;
        public final int height;
        public final String videoBadge;
        public final int fps;
        public final boolean halfRateActive;
        public final int bitrateMbps;
        public final int audioChannels;
        public final boolean softwareVideo;
        public final float dropRatePct;
        public final boolean validDropSample;

        public V75LiveStats(int width, int height, String videoBadge, int fps, boolean halfRateActive,
                            int bitrateMbps, int audioChannels, boolean softwareVideo,
                            float dropRatePct, boolean validDropSample) {
            this.width = width;
            this.height = height;
            this.videoBadge = videoBadge;
            this.fps = fps;
            this.halfRateActive = halfRateActive;
            this.bitrateMbps = bitrateMbps;
            this.audioChannels = audioChannels;
            this.softwareVideo = softwareVideo;
            this.dropRatePct = dropRatePct;
            this.validDropSample = validDropSample;
        }
    }

    public static boolean isActiveExoSession() {
        java.lang.ref.WeakReference<ExoPlayer> ref = sActiveInstance;
        ExoPlayer inst = ref != null ? ref.get() : null;
        return inst != null && inst.mInternalPlayer != null;
    }

    public static V75LiveStats getActiveLiveStats() {
        java.lang.ref.WeakReference<ExoPlayer> ref = sActiveInstance;
        ExoPlayer p = ref != null ? ref.get() : null;
        return p != null ? p.captureLiveStats() : null;
    }

    private V75LiveStats captureLiveStats() {
        if (mInternalPlayer == null) return null;
        try {
            Format vf = mInternalPlayer.getVideoFormat();
            Format af = mInternalPlayer.getAudioFormat();
            DecoderCounters vc = mInternalPlayer.getVideoDecoderCounters();
            int w = vf != null ? Math.max(0, vf.width) : 0;
            int h = vf != null ? Math.max(0, vf.height) : 0;
            String badge = "";
            if (vf != null) {
                int dvProfile = V75DolbyVisionHelper.detectProfile(vf);
                if (dvProfile > 0) {
                    badge = "杜比视界";
                } else if (vf.colorInfo != null && vf.colorInfo.colorTransfer == C.COLOR_TRANSFER_ST2084) {
                    badge = "HDR10";
                } else if (vf.colorInfo != null && vf.colorInfo.colorTransfer == C.COLOR_TRANSFER_HLG) {
                    badge = "HLG";
                } else if (w >= 2500 && vf.sampleMimeType != null && vf.sampleMimeType.contains("hevc")) {
                    badge = "H.265";
                }
            }
            int fps = -1;
            int bitrateMbps = (vf != null && vf.bitrate > 0) ? Math.max(1, Math.round(vf.bitrate / 1_000_000f)) : -1;
            int audioCh = (af != null && af.channelCount > 0) ? af.channelCount : -1;
            boolean sw = false;
            String vCodec = activeVideoDecoderName != null ? activeVideoDecoderName.toLowerCase(java.util.Locale.US) : "";
            if (!vCodec.isEmpty()) {
                sw = vCodec.contains("google") || vCodec.contains("c2.android") || vCodec.contains("ffmpeg");
            }
            float dropPct = 0f;
            boolean validDrop = false;
            if (vc != null) {
                vc.ensureUpdated();
                long rendered = vc.renderedOutputBufferCount;
                long dropped = vc.droppedBufferCount;
                long total = rendered + dropped;
                if (total >= 15L) {
                    dropPct = (dropped * 100f) / total;
                    validDrop = true;
                }
                long nowMs = android.os.SystemClock.elapsedRealtime();
                if (lastStatsRendered >= 0L && rendered >= lastStatsRendered && nowMs > lastStatsTimeMs + 300L) {
                    float inst = ((rendered - lastStatsRendered) * 1000f) / (nowMs - lastStatsTimeMs);
                    if (inst >= 0f && inst <= 125f) {
                        lastMeasuredFps = Math.round(inst);
                    }
                    lastStatsRendered = rendered;
                    lastStatsTimeMs = nowMs;
                } else if (lastStatsRendered < 0L || rendered < lastStatsRendered) {
                    lastStatsRendered = rendered;
                    lastStatsTimeMs = nowMs;
                }
            }
            if (lastMeasuredFps > 0) {
                fps = lastMeasuredFps;
            } else if (vf != null && vf.frameRate > 0f) {
                fps = Math.round(vf.frameRate);
            }
            boolean halfRate = V75SmoothGuard.isEnabled() && (V75SmoothGuard.isPreDecodeActive() || V75MediaCodecVideoRenderer.isLastHalfRateActive());
            return new V75LiveStats(w, h, badge, fps, halfRate, bitrateMbps, audioCh, sw, dropPct, validDrop);
        } catch (Throwable ignored) {
            return null;
        }
    }
    private volatile String activeVideoDecoderName = "unknown";
    private volatile String activeAudioDecoderName = "unknown";
    private static volatile Boolean sFfmpegAvailable = null;
    private final Runnable playbackTelemetryRunnable = new Runnable() {
        @Override
        public void run() {
            logPlaybackTelemetry("periodic");
            if (bufferingHandler != null && mInternalPlayer != null) {
                bufferingHandler.postDelayed(this, 30_000L);
            }
        }
    };
    private final Runnable bufferingTimeout = new Runnable() {
        @Override
        public void run() {
            if (!shouldCheckBuffering()) return;
            long position = mInternalPlayer.getCurrentPosition();
            long bufferedPosition = mInternalPlayer.getBufferedPosition();
            if (position != bufferingPosition || bufferedPosition > bufferingBufferedPosition) {
                scheduleBufferingCheck();
                return;
            }
            LOG.i("echo-exo-buffering-stalled position=" + position
                    + ", buffered=" + bufferedPosition + ", loading=" + mInternalPlayer.isLoading()
                    + ", speed=" + mInternalPlayer.getPlaybackParameters().speed
                    + ", totalBuffered=" + mInternalPlayer.getTotalBufferedDuration()
                    + ", recoveryAttempted=" + bufferingRecoveryAttempted
                    + ", recoveryReadyPosition=" + bufferingRecoveryReadyPosition);
            logBufferingDecoders("stalled");
            if (bufferingRecoveryAttempted) {
                mInternalPlayer.stop();
                onPlayerError(new PlaybackException("echo-exo-buffering-stalled-after-recovery", null,
                        PlaybackException.ERROR_CODE_TIMEOUT));
                return;
            }
            bufferingRecoveryAttempted = true;
            // 同一次持续卡死只重载一次；确认恢复播放后，后续独立卡顿可以再次恢复。
            mInternalPlayer.setMediaSource(mMediaSource, position);
            mInternalPlayer.prepare();
            mInternalPlayer.setPlayWhenReady(true);
        }
    };

    public ExoPlayer(Context context) {
        super(context);
        setLoadControl(new DefaultLoadControl.Builder()
                .setTargetBufferBytes(128 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .setBufferDurationsMs(15_000, 45_000, 1_500, 5_000)
                .setBackBuffer(10_000, false)
                .build());
        setRenderersFactory(buildRenderersFactory(context));
        LOG.i("echo-exo-low-memory-load-control");
        memory = AudioTrackMemory.getInstance(context);
    }

    @Override
    public void initPlayer() {
        super.initPlayer();
        sActiveInstance = new java.lang.ref.WeakReference<>(this);
        lastStatsRendered = -1L;
        lastStatsTimeMs = 0L;
        lastMeasuredFps = -1;
        V75SmoothGuard.resetForNewVideo();
        V75SmoothGuard.applyTrackSelectorParameters(trackSelector);
        if (mInternalPlayer != null) {
            mInternalPlayer.setWakeMode(C.WAKE_MODE_NETWORK);
            mInternalPlayer.setSeekParameters(com.google.android.exoplayer2.SeekParameters.CLOSEST_SYNC);
            mInternalPlayer.setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF);
            mInternalPlayer.setAudioAttributes(
                    new AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.CONTENT_TYPE_MOVIE)
                            .build(),
                    false
            );
        }
        bufferingHandler = new Handler(mInternalPlayer.getApplicationLooper());
        mInternalPlayer.addAnalyticsListener(new AnalyticsListener() {
            @Override
            public void onVideoDecoderInitialized(EventTime eventTime, String decoderName, long initializedTimestampMs, long initializationDurationMs) {
                activeVideoDecoderName = decoderName != null ? decoderName : "unknown";
            }

            @Override
            public void onAudioDecoderInitialized(EventTime eventTime, String decoderName, long initializedTimestampMs, long initializationDurationMs) {
                activeAudioDecoderName = decoderName != null ? decoderName : "unknown";
            }
        });
        mInternalPlayer.addListener(new Player.Listener() {
            @Override
            public void onTracksChanged(Tracks tracks) {
                loadDefaultSubtitleTrackBeforeReady();
            }

            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    telemetryWasReady = true;
                    if (bufferingHandler != null) {
                        bufferingHandler.removeCallbacks(playbackTelemetryRunnable);
                        bufferingHandler.postDelayed(playbackTelemetryRunnable, 30_000L);
                    }
                    if (mInternalPlayer != null) nightAudioEffect.attach(mInternalPlayer.getAudioSessionId());
                    defaultSubtitleTrackSelectionClosed = true;
                    vodPlaybackReady = !mInternalPlayer.isCurrentMediaItemLive()
                            && mInternalPlayer.isCurrentMediaItemSeekable() && mInternalPlayer.getDuration() > 0;
                    if (bufferingRecoveryAttempted && bufferingRecoveryReadyPosition == C.TIME_UNSET) {
                        bufferingRecoveryReadyPosition = mInternalPlayer.getCurrentPosition();
                    }
                } else if (playbackState == Player.STATE_BUFFERING && shouldCheckBuffering()) {
                    if (telemetryWasReady) {
                        telemetryRebufferCount++;
                    }
                    logBufferingDecoders("start");
                }
                scheduleBufferingCheck();
            }

            @Override
            public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
                scheduleBufferingCheck();
            }

            @Override
            public void onPlaybackSuppressionReasonChanged(int playbackSuppressionReason) {
                scheduleBufferingCheck();
            }

            @Override
            public void onCues(CueGroup cueGroup) {
                OnCuesListener listener = onCuesListener;
                if (listener != null) {
                    listener.onCues(cueGroup.cues);
                }
            }
        });
        LOG.i("echo-exo-cues-listener-ready");
    }

    @Override
    public void setDataSource(String path, Map<String, String> headers) {
        telemetryRebufferCount = 0;
        telemetryWasReady = false;
        lastStatsRendered = -1L;
        lastStatsTimeMs = 0L;
        lastMeasuredFps = -1;
        activeVideoDecoderName = "unknown";
        activeAudioDecoderName = "unknown";
        V75HlsPrefetchManager.clear();
        resetBufferingRecovery();
        defaultSubtitleTrackSelected = false;
        defaultSubtitleTrackSelectionClosed = false;
        V75SmoothGuard.resetForNewVideo();
        super.setDataSource(path, headers);
        if (mMediaSource != null && !(mMediaSource instanceof V75PreDecodeFilterMediaSource)) {
            mMediaSource = new V75PreDecodeFilterMediaSource(mMediaSource);
        }
    }

    @Override
    public void prepareAsync() {
        if (mMediaSource != null && !(mMediaSource instanceof V75PreDecodeFilterMediaSource)) {
            mMediaSource = new V75PreDecodeFilterMediaSource(mMediaSource);
        }
        super.prepareAsync();
    }

    private boolean shouldCheckBuffering() {
        return mInternalPlayer != null && mMediaSource != null && vodPlaybackReady
                && mInternalPlayer.getPlaybackState() == Player.STATE_BUFFERING
                && mInternalPlayer.getPlayWhenReady()
                && mInternalPlayer.getPlaybackSuppressionReason() == Player.PLAYBACK_SUPPRESSION_REASON_NONE
                && !mInternalPlayer.isCurrentMediaItemLive();
    }

    private void scheduleBufferingCheck() {
        if (bufferingHandler == null) return;
        bufferingHandler.removeCallbacks(bufferingTimeout);
        if (!shouldCheckBuffering()) return;
        bufferingPosition = mInternalPlayer.getCurrentPosition();
        // READY 可能只短暂出现，必须在 READY 之后实际推进进度，才重置恢复次数。
        if (bufferingRecoveryAttempted && bufferingRecoveryReadyPosition != C.TIME_UNSET
                && bufferingPosition - bufferingRecoveryReadyPosition >= RECOVERY_SUCCESS_PROGRESS_MS) {
            LOG.i("echo-exo-buffering-recovery-succeeded readyPosition=" + bufferingRecoveryReadyPosition
                    + ", position=" + bufferingPosition);
            bufferingRecoveryAttempted = false;
            bufferingRecoveryReadyPosition = C.TIME_UNSET;
        }
        bufferingBufferedPosition = mInternalPlayer.getBufferedPosition();
        bufferingHandler.postDelayed(bufferingTimeout, BUFFERING_TIMEOUT_MS);
    }

    private void resetBufferingRecovery() {
        if (bufferingHandler != null) bufferingHandler.removeCallbacks(bufferingTimeout);
        vodPlaybackReady = false;
        bufferingRecoveryAttempted = false;
        bufferingRecoveryReadyPosition = C.TIME_UNSET;
    }

    private void logBufferingDecoders(String stage) {
        logBufferingDecoder(stage, "audio", mInternalPlayer.getAudioFormat(), mInternalPlayer.getAudioDecoderCounters());
        logBufferingDecoder(stage, "video", mInternalPlayer.getVideoFormat(), mInternalPlayer.getVideoDecoderCounters());
    }

    private void logBufferingDecoder(String stage, String type, Format format, DecoderCounters counters) {
        String counts = "none";
        if (counters != null) {
            counters.ensureUpdated();
            counts = "queued=" + counters.queuedInputBufferCount + ", rendered=" + counters.renderedOutputBufferCount
                    + ", skipped=" + counters.skippedOutputBufferCount + ", dropped=" + counters.droppedBufferCount;
        }
        LOG.i("echo-exo-buffering-decoder stage=" + stage + ", type=" + type
                + ", format=" + format + ", counters=" + counts);
    }

    @Override
    public void seekTo(long time) {
        bufferingRecoveryAttempted = false;
        bufferingRecoveryReadyPosition = C.TIME_UNSET;
        super.seekTo(time);
        scheduleBufferingCheck();
    }

    @Override
    public void reset() {
        V75HlsPrefetchManager.clear();
        resetBufferingRecovery();
        super.reset();
    }

    @Override
    public void release() {
        V75HlsPrefetchManager.clear();
        resetBufferingRecovery();
        if (bufferingHandler != null) {
            bufferingHandler.removeCallbacks(playbackTelemetryRunnable);
        }
        logPlaybackTelemetry("release");
        V75SmoothGuard.resetForNewVideo();
        nightAudioEffect.release();
        java.lang.ref.WeakReference<ExoPlayer> ref = sActiveInstance;
        if (ref != null && ref.get() == this) {
            sActiveInstance = null;
        }
        super.release();
        bufferingHandler = null;
    }

    private void logPlaybackTelemetry(String stage) {
        if (mInternalPlayer == null) return;
        Format vf = mInternalPlayer.getVideoFormat();
        DecoderCounters vc = mInternalPlayer.getVideoDecoderCounters();
        if (vf == null && vc == null) return;
        int rendered = vc != null ? vc.renderedOutputBufferCount : 0;
        int skipped = vc != null ? vc.skippedOutputBufferCount : 0;
        int dropped = vc != null ? vc.droppedBufferCount : 0;
        int total = rendered + dropped;
        float dropPct = total > 0 ? (dropped * 100f / total) : 0f;
        float realFps = V75MediaCodecVideoRenderer.getMeasuredFps();
        String realFpsTag = realFps > 0f ? (" realFps=" + String.format(java.util.Locale.US, "%.1f", realFps)) : "";
        String res = vf != null ? (vf.width + "x" + vf.height + "@" + String.format(java.util.Locale.US, "%.1f", vf.frameRate) + "fps" + realFpsTag) : "unknown";
        String colorTag = formatColorInfo(vf != null ? vf.colorInfo : null);
        String renderTag = V75DolbyVisionHelper.isGlRenderAttached() ? "GL" : "SurfaceView";
        com.github.tvbox.osc.util.AppLogRecorder.get().record("V75Playback",
                "stage=" + stage
                        + " render=" + renderTag
                        + " res=" + res
                        + " color=" + colorTag
                        + " vCodec=" + activeVideoDecoderName
                        + " aCodec=" + activeAudioDecoderName
                        + " rendered=" + rendered
                        + " skipped=" + skipped
                        + " dropped=" + dropped
                        + " dropRate=" + String.format(java.util.Locale.US, "%.1f%%", dropPct)
                        + " rebuf=" + telemetryRebufferCount
                        + " smoothMode=" + V75SmoothGuard.isEnabled()
                        + " preDrop=" + V75SmoothGuard.getPreDecodeDroppedCount()
                        + " smoothPace=" + V75MediaCodecVideoRenderer.isLastHalfRateActive()
                        + " asyncQueue=" + (android.os.Build.VERSION.SDK_INT >= 31));
    }

    private RenderersFactory buildRenderersFactory(Context context) {
        DefaultRenderersFactory factory = new SubtitleOffsetRenderersFactory(context, new SubtitleDelayProvider() {
            @Override
            public long getDelayUs() {
                return internalSubtitleDelayUs;
            }
        })
                .setEnableDecoderFallback(true)
                .setMediaCodecSelector(buildV75MediaCodecSelector())
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON);
        // V75 (Android 10 / API 29): Hisilicon OMX.hisi.video.decoder.* suffers severe lock contention
        // (up to 51.6% frame drops even on 1080p AVC) under API 29 async queueing. Only enable on API 31+.
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            factory.forceEnableMediaCodecAsynchronousQueueing();
        } else {
            factory.forceDisableMediaCodecAsynchronousQueueing();
        }
        return factory;
    }

    private static String formatColorInfo(ColorInfo ci) {
        if (ci == null) return "SDR";
        if (ci.colorTransfer == C.COLOR_TRANSFER_ST2084) return "HDR10/PQ";
        if (ci.colorTransfer == C.COLOR_TRANSFER_HLG) return "HLG";
        if (ci.colorSpace == C.COLOR_SPACE_BT2020) return "BT2020";
        return "SDR/BT709";
    }

    private static boolean isFfmpegAudioAvailable() {
        Boolean cached = sFfmpegAvailable;
        if (cached != null) return cached;
        boolean ok = false;
        try {
            Class<?> libCls = Class.forName("com.google.android.exoplayer2.ext.ffmpeg.FfmpegLibrary");
            Method m = libCls.getMethod("isAvailable");
            ok = Boolean.TRUE.equals(m.invoke(null));
        } catch (Throwable ignored) {
        }
        sFfmpegAvailable = ok;
        return ok;
    }

    /**
     * 音视频分流解码选择器：
     * - 视频轨严格走海思硬件解码优先 (MediaCodecSelector.DEFAULT)；
     * - 当内置 FFmpeg .so 可用时，将 AC3/EAC3/DTS/TrueHD/MLP/FLAC 直接路由给 FfmpegAudioRenderer，
     *   规避华为 API 29 系统音频解码器对多声道编码的无声、爆音与漂移问题。
     */
    public static MediaCodecSelector buildV75MediaCodecSelector() {
        return new MediaCodecSelector() {
            @Override
            public List<MediaCodecInfo> getDecoderInfos(String mimeType, boolean requiresSecureDecoder, boolean requiresTunnelingDecoder)
                    throws MediaCodecUtil.DecoderQueryException {
                if (mimeType != null && isFfmpegAudioAvailable() && isPreferFfmpegAudioMime(mimeType)) {
                    return java.util.Collections.emptyList();
                }
                return MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder);
            }
        };
    }

    private static boolean isPreferFfmpegAudioMime(String mimeType) {
        return MimeTypes.AUDIO_AC3.equals(mimeType)
                || MimeTypes.AUDIO_E_AC3.equals(mimeType)
                || MimeTypes.AUDIO_E_AC3_JOC.equals(mimeType)
                || MimeTypes.AUDIO_DTS.equals(mimeType)
                || MimeTypes.AUDIO_DTS_HD.equals(mimeType)
                || MimeTypes.AUDIO_TRUEHD.equals(mimeType)
                || "audio/mlp".equalsIgnoreCase(mimeType);
    }

    public TrackInfo getTrackInfo() {
        TrackInfo data = new TrackInfo();
        MappingTrackSelector.MappedTrackInfo mappedInfo = trackSelector.getCurrentMappedTrackInfo();
        if (mappedInfo == null) return data;

        for (int rendererIndex = 0; rendererIndex < mappedInfo.getRendererCount(); rendererIndex++) {
            int type = mappedInfo.getRendererType(rendererIndex);
            if (type != C.TRACK_TYPE_AUDIO && type != C.TRACK_TYPE_VIDEO && type != C.TRACK_TYPE_TEXT) continue;

            TrackGroupArray groups = mappedInfo.getTrackGroups(rendererIndex);
            for (int groupIndex = 0; groupIndex < groups.length; groupIndex++) {
                TrackGroup group = groups.get(groupIndex);
                for (int trackIndex = 0; trackIndex < group.length; trackIndex++) {
                    Format fmt = group.getFormat(trackIndex);
                    if (type == C.TRACK_TYPE_TEXT && isUndeclaredClosedCaptionTrack(fmt)) continue;
                    String language = getLanguage(fmt);
                    String detail = type == C.TRACK_TYPE_VIDEO ? getVideoName(fmt) : getName(fmt);
                    TrackInfoBean bean = new TrackInfoBean();
                    bean.language = language;
                    bean.name = buildDisplayName(type == C.TRACK_TYPE_AUDIO ? "\u97f3\u8f68" : type == C.TRACK_TYPE_VIDEO ? "\u89c6\u8f68" : "\u5b57\u5e55",
                            type == C.TRACK_TYPE_AUDIO ? data.getAudio().size() + 1 : type == C.TRACK_TYPE_VIDEO ? data.getVideo().size() + 1 : data.getSubtitle().size() + 1,
                            language, detail);
                    bean.renderId = rendererIndex;
                    bean.trackGroupId = groupIndex;
                    bean.trackId = trackIndex;
                    bean.groupIndex = groupIndex;
                    bean.index = trackIndex;
                    bean.selected = isCurrentTrackSelected(fmt, type);
                    bean.bitmapSubtitle = type == C.TRACK_TYPE_TEXT && isBitmapSubtitle(fmt);

                    if (type == C.TRACK_TYPE_AUDIO) {
                        data.addAudio(bean);
                    } else if (type == C.TRACK_TYPE_VIDEO) {
                        data.addVideo(bean);
                    } else {
                        data.addSubtitle(bean);
                    }
                }
            }
        }
        return data;
    }

    public void setTrack(int groupIndex, int trackIndex, String playKey) {
        MappingTrackSelector.MappedTrackInfo mappedInfo = trackSelector.getCurrentMappedTrackInfo();
        setTrack(findAudioRendererIndex(mappedInfo), groupIndex, trackIndex, playKey);
    }

    public void setTrack(TrackInfoBean track, String playKey) {
        if (track == null) return;
        setTrack(track.renderId, track.trackGroupId, track.trackId, playKey);
    }

    private void setTrack(int rendererIndex, int groupIndex, int trackIndex, String playKey) {
        try {
            MappingTrackSelector.MappedTrackInfo mappedInfo = trackSelector.getCurrentMappedTrackInfo();
            if (mappedInfo == null) {
                LOG.i("echo-setTrack: MappedTrackInfo is null");
                return;
            }
            if (rendererIndex == C.INDEX_UNSET || rendererIndex < 0 || rendererIndex >= mappedInfo.getRendererCount()) {
                LOG.i("echo-setTrack: No renderer found");
                return;
            }

            TrackGroupArray groups = mappedInfo.getTrackGroups(rendererIndex);
            if (!isTrackIndexValid(groups, groupIndex, trackIndex)) {
                LOG.i("echo-setTrack: Invalid track index - group:" + groupIndex + ", track:" + trackIndex);
                return;
            }
            DefaultTrackSelector.SelectionOverride override =
                    new DefaultTrackSelector.SelectionOverride(groupIndex, trackIndex);
            DefaultTrackSelector.Parameters.Builder builder = trackSelector.buildUponParameters();
            builder.setRendererDisabled(rendererIndex, false);
            builder.clearSelectionOverrides(rendererIndex);
            builder.setSelectionOverride(rendererIndex, groups, override);
            trackSelector.setParameters(builder.build());

            if (mappedInfo.getRendererType(rendererIndex) == C.TRACK_TYPE_AUDIO && !playKey.isEmpty()) {
                memory.save(playKey, groupIndex, trackIndex);
            }
        } catch (Exception e) {
            LOG.i("echo-setTrack error: " + e.getMessage());
        }
    }

    public void loadDefaultTrack(String playKey) {
        Pair<Integer, Integer> pair = memory.exoLoad(playKey);
        if (pair == null) return;

        MappingTrackSelector.MappedTrackInfo mappedInfo = trackSelector.getCurrentMappedTrackInfo();
        if (mappedInfo == null) return;

        int audioRendererIndex = findAudioRendererIndex(mappedInfo);
        if (audioRendererIndex == C.INDEX_UNSET) return;

        setTrack(audioRendererIndex, pair.first, pair.second, "");
    }

    public void loadDefaultSubtitleTrack() {
        if (defaultSubtitleTrackSelected) return;
        TrackInfo trackInfo = getTrackInfo();
        List<TrackInfoBean> subtitles = trackInfo.getSubtitle();
        if (subtitles.isEmpty()) return;

        defaultSubtitleTrackSelected = true;
        TrackInfoBean target = subtitles.get(0);
        for (TrackInfoBean subtitle : subtitles) {
            if ("国语".equals(subtitle.language)) {
                target = subtitle;
                break;
            }
        }
        setTrack(target, "");
    }

    private void loadDefaultSubtitleTrackBeforeReady() {
        if (defaultSubtitleTrackSelectionClosed) return;
        loadDefaultSubtitleTrack();
    }

    public void setOnCuesListener(OnCuesListener listener) {
        onCuesListener = listener;
    }

    public void setInternalSubtitleDelay(int milliseconds) {
        internalSubtitleDelayUs = milliseconds * 1000L;
    }

    private int findAudioRendererIndex(MappingTrackSelector.MappedTrackInfo mappedInfo) {
        if (mappedInfo == null) return C.INDEX_UNSET;
        for (int i = 0; i < mappedInfo.getRendererCount(); i++) {
            if (mappedInfo.getRendererType(i) == C.TRACK_TYPE_AUDIO) {
                return i;
            }
        }
        return C.INDEX_UNSET;
    }

    private boolean isTrackIndexValid(TrackGroupArray groups, int groupIndex, int trackIndex) {
        if (groupIndex < 0 || groupIndex >= groups.length) return false;
        TrackGroup group = groups.get(groupIndex);
        return trackIndex >= 0 && trackIndex < group.length;
    }

    private boolean isBitmapSubtitle(Format format) {
        if (format == null || format.sampleMimeType == null) return false;
        String mimeType = format.sampleMimeType.toLowerCase();
        return mimeType.contains("pgs") || mimeType.contains("dvb") || mimeType.contains("vobsub");
    }

    private boolean isUndeclaredClosedCaptionTrack(Format format) {
        if (format == null || format.accessibilityChannel != Format.NO_VALUE) return false;
        return MimeTypes.APPLICATION_CEA608.equals(format.sampleMimeType)
                || MimeTypes.APPLICATION_CEA708.equals(format.sampleMimeType);
    }

    private boolean isCurrentTrackSelected(Format format, int trackType) {
        if (mInternalPlayer == null) return false;
        Tracks tracks = mInternalPlayer.getCurrentTracks();
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != trackType || !group.isSelected()) continue;
            for (int i = 0; i < group.length; i++) {
                if (group.isTrackSelected(i) && isSameFormat(format, group.getTrackFormat(i))) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isSameFormat(Format a, Format b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.id != null && b.id != null && a.id.equals(b.id)) return true;
        return a.equals(b);
    }

    private static final Map<String, String> LANG_MAP = new HashMap<>();

    static {
        LANG_MAP.put("zh", "\u56fd\u8bed");
        LANG_MAP.put("zh-cn", "\u56fd\u8bed");
        LANG_MAP.put("cmn", "\u56fd\u8bed");
        LANG_MAP.put("chi", "\u56fd\u8bed");
        LANG_MAP.put("zho", "\u56fd\u8bed");
        LANG_MAP.put("chs", "\u56fd\u8bed");
        LANG_MAP.put("yue", "\u7ca4\u8bed");
        LANG_MAP.put("zh-hk", "\u7ca4\u8bed");
        LANG_MAP.put("zh-yue", "\u7ca4\u8bed");
        LANG_MAP.put("en", "\u82f1\u8bed");
        LANG_MAP.put("en-us", "\u82f1\u8bed");
        LANG_MAP.put("eng", "\u82f1\u8bed");
        LANG_MAP.put("ja", "\u65e5\u8bed");
        LANG_MAP.put("jpn", "\u65e5\u8bed");
        LANG_MAP.put("ko", "\u97e9\u8bed");
        LANG_MAP.put("kor", "\u97e9\u8bed");
        LANG_MAP.put("th", "\u6cf0\u8bed");
        LANG_MAP.put("tha", "\u6cf0\u8bed");
    }

    private String getLanguage(Format fmt) {
        String language = matchLanguage(fmt.language);
        if (!language.isEmpty()) {
            return language;
        }
        return matchLanguage((fmt.label == null ? "" : fmt.label) + " "
                + (fmt.id == null ? "" : fmt.id) + " "
                + (fmt.codecs == null ? "" : fmt.codecs));
    }

    private String matchLanguage(String text) {
        if (text == null) return "";
        String value = text.toLowerCase();
        String mapped = LANG_MAP.get(value);
        if (mapped != null) return mapped;
        if (value.contains("yue") || value.contains("cantonese") || value.contains("\u7ca4") || value.contains("\u5e7f\u4e1c")) {
            return "\u7ca4\u8bed";
        }
        if (value.contains("zh") || value.contains("chi") || value.contains("zho") || value.contains("chs")
                || value.contains("cht") || value.contains("cmn") || value.contains("\u4e2d")
                || value.contains("\u56fd\u8bed") || value.contains("\u666e\u901a\u8bdd")) {
            return "\u56fd\u8bed";
        }
        if (value.contains("en") || value.contains("eng") || value.contains("english") || value.contains("\u82f1")) {
            return "\u82f1\u8bed";
        }
        if (value.contains("ja") || value.contains("jpn") || value.contains("japanese") || value.contains("\u65e5")) {
            return "\u65e5\u8bed";
        }
        if (value.contains("ko") || value.contains("kor") || value.contains("korean") || value.contains("\u97e9")) {
            return "\u97e9\u8bed";
        }
        if (value.contains("tha") || value.contains("thai") || value.contains("th")) {
            return "\u6cf0\u8bed";
        }
        return "";
    }

    private String getName(Format fmt) {
        String channelLabel;
        if (fmt.channelCount <= 0) {
            channelLabel = "";
        } else if (fmt.channelCount == 1) {
            channelLabel = "\u5355\u58f0\u9053";
        } else if (fmt.channelCount == 2) {
            channelLabel = "\u7acb\u4f53\u58f0";
        } else {
            channelLabel = fmt.channelCount + " \u58f0\u9053";
        }

        String codec = "";
        if (fmt.codecs != null && !fmt.codecs.isEmpty()) {
            codec = fmt.codecs.toUpperCase();
        }
        if (fmt.sampleMimeType != null && fmt.sampleMimeType.contains("/")) {
            String mime = fmt.sampleMimeType.substring(fmt.sampleMimeType.indexOf('/') + 1);
            if (codec.isEmpty()) {
                codec = mime.toUpperCase();
            }
        }
        StringBuilder builder = new StringBuilder();
        appendPart(builder, fmt.label);
        appendPart(builder, codec);
        appendPart(builder, channelLabel);
        return builder.toString();
    }

    private String getVideoName(Format fmt) {
        StringBuilder builder = new StringBuilder();
        appendPart(builder, fmt.label);
        if (fmt.width > 0 && fmt.height > 0) {
            appendPart(builder, fmt.width + "x" + fmt.height);
        }
        if (fmt.codecs != null && !fmt.codecs.isEmpty()) {
            appendPart(builder, fmt.codecs.toUpperCase());
        } else if (fmt.sampleMimeType != null && fmt.sampleMimeType.contains("/")) {
            appendPart(builder, fmt.sampleMimeType.substring(fmt.sampleMimeType.indexOf('/') + 1).toUpperCase());
        }
        return builder.toString();
    }

    private String buildDisplayName(String prefix, int number, String language, String detail) {
        StringBuilder builder = new StringBuilder(prefix).append(number);
        if (language != null && !language.isEmpty()) {
            builder.append(" - ").append(language);
        }
        if (detail != null && !detail.isEmpty()) {
            builder.append(" ").append(detail);
        }
        return builder.toString();
    }

    private void appendPart(StringBuilder builder, String value) {
        if (value == null) return;
        String part = value.trim();
        if (part.isEmpty() || "und".equalsIgnoreCase(part) || "\u672a\u77e5".equals(part)) return;
        if (builder.length() > 0) {
            builder.append(" / ");
        }
        builder.append(part);
    }

    public interface OnCuesListener {
        void onCues(List<Cue> cues);
    }

    private interface SubtitleDelayProvider {
        long getDelayUs();
    }

    private static final class SubtitleOffsetRenderersFactory extends DefaultRenderersFactory {
        private final SubtitleDelayProvider subtitleDelayProvider;

        SubtitleOffsetRenderersFactory(Context context, SubtitleDelayProvider subtitleDelayProvider) {
            super(context);
            this.subtitleDelayProvider = subtitleDelayProvider;
        }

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
        protected void buildTextRenderers(Context context, TextOutput output, Looper outputLooper,
                                          int extensionRendererMode, ArrayList<Renderer> out) {
            int firstRendererIndex = out.size();
            super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, out);
            for (int i = firstRendererIndex; i < out.size(); i++) {
                Renderer renderer = out.get(i);
                out.set(i, (Renderer) Proxy.newProxyInstance(Renderer.class.getClassLoader(),
                        new Class<?>[]{Renderer.class},
                        new SubtitleOffsetRendererHandler(renderer, subtitleDelayProvider)));
            }
        }

        @Override
        protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput,
                                           boolean enableAudioTrackPlaybackParams, boolean enableOffload) {
            return new DefaultAudioSink.Builder(context)
                    .setAudioProcessors(new com.google.android.exoplayer2.audio.AudioProcessor[]{
                            new V75DialogueDownmixProcessor(),
                            new V75AudioSyncProcessor()
                    })
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setOffloadMode(DefaultAudioSink.OFFLOAD_MODE_DISABLED)
                    .build();
        }
    }

    private static final class SubtitleOffsetRendererHandler implements InvocationHandler {
        private final Renderer renderer;
        private final SubtitleDelayProvider subtitleDelayProvider;

        SubtitleOffsetRendererHandler(Renderer renderer, SubtitleDelayProvider subtitleDelayProvider) {
            this.renderer = renderer;
            this.subtitleDelayProvider = subtitleDelayProvider;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            Object[] invokeArgs = args;
            long delayUs = subtitleDelayProvider.getDelayUs();
            if (delayUs != 0L && args != null && args.length > 0
                    && args[0] instanceof Long && "render".equals(method.getName())) {
                invokeArgs = args.clone();
                long positionUs = (Long) invokeArgs[0];
                invokeArgs[0] = Math.max(0L, positionUs - delayUs);
            }
            try {
                return method.invoke(renderer, invokeArgs);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }
}
