package xyz.doikki.videoplayer.exo;

import android.net.Uri;

import androidx.annotation.Nullable;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.TransferListener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import okhttp3.OkHttpClient;

/**
 * ExoPlayer DataSource wrapper that transparently hooks into V75HlsPrefetchManager.
 * - Captures .m3u8 playlists to register segment order.
 * - Serves prefetched segments directly from RAM (0ms latency) and kicks off 3-thread
 *   concurrent prefetch of the next 3 segments.
 * - Falls back seamlessly to upstream OkHttpDataSource on any miss or Range request.
 */
public final class V75PrefetchDataSource implements DataSource {

    public static final class Factory implements DataSource.Factory {
        private final DataSource.Factory upstreamFactory;
        private final OkHttpClient client;
        private volatile Map<String, String> defaultHeaders = Collections.emptyMap();
        private volatile String userAgent;

        public Factory(DataSource.Factory upstreamFactory, OkHttpClient client) {
            this.upstreamFactory = upstreamFactory;
            this.client = client;
        }

        public void setHeaders(Map<String, String> headers, String userAgent) {
            this.defaultHeaders = headers != null ? headers : Collections.<String, String>emptyMap();
            this.userAgent = userAgent;
        }

        @Override
        public DataSource createDataSource() {
            return new V75PrefetchDataSource(
                    upstreamFactory.createDataSource(),
                    client,
                    defaultHeaders,
                    userAgent);
        }
    }

    private static final int MAX_PLAYLIST_CAPTURE_BYTES = 2 * 1024 * 1024;

    private final DataSource upstream;
    private final OkHttpClient client;
    private final Map<String, String> defaultHeaders;
    private final String userAgent;

    private byte[] memoryBytes;
    private int memoryOffset;
    private Uri currentUri;

    private boolean capturingPlaylist;
    private String playlistUrl;
    private ByteArrayOutputStream playlistBuffer;

    public V75PrefetchDataSource(
            DataSource upstream,
            OkHttpClient client,
            Map<String, String> defaultHeaders,
            String userAgent) {
        this.upstream = upstream;
        this.client = client;
        this.defaultHeaders = defaultHeaders;
        this.userAgent = userAgent;
    }

    @Override
    public void addTransferListener(TransferListener transferListener) {
        upstream.addTransferListener(transferListener);
    }

    @Override
    public long open(DataSpec dataSpec) throws IOException {
        memoryBytes = null;
        memoryOffset = 0;
        capturingPlaylist = false;
        playlistBuffer = null;
        playlistUrl = null;
        currentUri = dataSpec.uri;

        if (V75HlsPrefetchManager.isEnabled()
                && dataSpec.uri != null
                && dataSpec.position == 0
                && dataSpec.length == C.LENGTH_UNSET) {
            String scheme = dataSpec.uri.getScheme();
            if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                String url = dataSpec.uri.toString();
                String lower = url.toLowerCase();
                if (lower.contains(".m3u8") || lower.contains("type=hls") || lower.contains("format=hls")) {
                    capturingPlaylist = true;
                    playlistUrl = url;
                    playlistBuffer = new ByteArrayOutputStream(16384);
                } else {
                    byte[] hit = V75HlsPrefetchManager.takeCachedAndPrefetchNext(
                            url, client, defaultHeaders, userAgent);
                    if (hit != null) {
                        memoryBytes = hit;
                        memoryOffset = 0;
                        return hit.length;
                    }
                }
            }
        }
        return upstream.open(dataSpec);
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (memoryBytes != null) {
            int remaining = memoryBytes.length - memoryOffset;
            if (remaining <= 0) {
                return C.RESULT_END_OF_INPUT;
            }
            int toCopy = Math.min(length, remaining);
            System.arraycopy(memoryBytes, memoryOffset, buffer, offset, toCopy);
            memoryOffset += toCopy;
            return toCopy;
        }
        int bytesRead = upstream.read(buffer, offset, length);
        if (capturingPlaylist && playlistBuffer != null) {
            if (bytesRead > 0) {
                if (playlistBuffer.size() + bytesRead <= MAX_PLAYLIST_CAPTURE_BYTES) {
                    playlistBuffer.write(buffer, offset, bytesRead);
                } else {
                    capturingPlaylist = false;
                    playlistBuffer = null;
                }
            } else if (bytesRead == C.RESULT_END_OF_INPUT) {
                finishPlaylistCapture();
            }
        }
        return bytesRead;
    }

    private void finishPlaylistCapture() {
        if (!capturingPlaylist || playlistBuffer == null) return;
        capturingPlaylist = false;
        try {
            String text = new String(playlistBuffer.toByteArray(), StandardCharsets.UTF_8);
            V75HlsPrefetchManager.registerPlaylist(playlistUrl, text);
        } catch (Throwable ignored) {
        } finally {
            playlistBuffer = null;
        }
    }

    @Nullable
    @Override
    public Uri getUri() {
        return memoryBytes != null ? currentUri : upstream.getUri();
    }

    @Override
    public Map<String, List<String>> getResponseHeaders() {
        return memoryBytes != null ? Collections.<String, List<String>>emptyMap() : upstream.getResponseHeaders();
    }

    @Override
    public void close() throws IOException {
        if (capturingPlaylist) {
            finishPlaylistCapture();
        }
        if (memoryBytes != null) {
            memoryBytes = null;
            memoryOffset = 0;
            return;
        }
        upstream.close();
    }
}
