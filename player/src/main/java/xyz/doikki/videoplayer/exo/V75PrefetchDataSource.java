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
 * ExoPlayer DataSource wrapper that transparently accelerates BOTH:
 * 1. HLS (.m3u8) streams via V75HlsPrefetchManager (3-thread segment prefetch).
 * 2. Single-file VOD & local proxy streams (MP4/MKV/Quark 127.0.0.1:5266/fishplay)
 *    via a dedicated 12 MB asynchronous Read-Ahead Ring Buffer so short proxy/CDN
 *    dips never stall ExoPlayer decoding.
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
    private static final long MIN_STREAM_READ_AHEAD_LENGTH = 512L * 1024L;
    private static final int RING_BUFFER_CAPACITY = 12 * 1024 * 1024;
    private static final int PRODUCER_CHUNK_SIZE = 64 * 1024;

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

    private ReadAheadSession readAheadSession;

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
        closeReadAhead();
        memoryBytes = null;
        memoryOffset = 0;
        capturingPlaylist = false;
        playlistBuffer = null;
        playlistUrl = null;
        currentUri = dataSpec.uri;

        boolean prefetchEnabled = V75HlsPrefetchManager.isEnabled();
        boolean isHttp = false;
        boolean isPlaylist = false;
        if (prefetchEnabled && dataSpec.uri != null) {
            String scheme = dataSpec.uri.getScheme();
            isHttp = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
            if (isHttp) {
                String url = dataSpec.uri.toString();
                String lower = url.toLowerCase();
                isPlaylist = lower.contains(".m3u8") || lower.contains("type=hls") || lower.contains("format=hls");
                if (dataSpec.position == 0 && dataSpec.length == C.LENGTH_UNSET) {
                    if (isPlaylist) {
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
        }

        long openedLength = upstream.open(dataSpec);
        boolean shouldReadAhead = prefetchEnabled
                && isHttp
                && !isPlaylist
                && (dataSpec.length == C.LENGTH_UNSET || dataSpec.length >= MIN_STREAM_READ_AHEAD_LENGTH)
                && (openedLength == C.LENGTH_UNSET || openedLength >= MIN_STREAM_READ_AHEAD_LENGTH);
        if (shouldReadAhead) {
            readAheadSession = new ReadAheadSession(upstream);
            readAheadSession.start();
        }
        return openedLength;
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
        if (readAheadSession != null) {
            return readAheadSession.read(buffer, offset, length);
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

    private void closeReadAhead() {
        if (readAheadSession != null) {
            readAheadSession.stop();
            readAheadSession = null;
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
        closeReadAhead();
        if (memoryBytes != null) {
            memoryBytes = null;
            memoryOffset = 0;
            return;
        }
        upstream.close();
    }

    /**
     * Dedicated 12 MB circular byte buffer fed by a background producer thread.
     * Smooths out bitrate spikes and local proxy / cloud-drive chunk handoff stalls.
     */
    private static final class ReadAheadSession {
        private final DataSource source;
        private final byte[] ring = new byte[RING_BUFFER_CAPACITY];
        private final Object lock = new Object();

        private int readPos = 0;
        private int writePos = 0;
        private int available = 0;
        private boolean eof = false;
        private volatile boolean closed = false;
        private IOException producerError = null;
        private Thread producerThread;

        ReadAheadSession(DataSource source) {
            this.source = source;
        }

        void start() {
            producerThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    byte[] tmp = new byte[PRODUCER_CHUNK_SIZE];
                    try {
                        while (!closed) {
                            int n = source.read(tmp, 0, tmp.length);
                            if (n == C.RESULT_END_OF_INPUT) {
                                synchronized (lock) {
                                    eof = true;
                                    lock.notifyAll();
                                }
                                return;
                            }
                            if (n <= 0) {
                                continue;
                            }
                            int srcOffset = 0;
                            int remaining = n;
                            synchronized (lock) {
                                while (remaining > 0 && !closed) {
                                    while (available == RING_BUFFER_CAPACITY && !closed) {
                                        try {
                                            lock.wait(200);
                                        } catch (InterruptedException ie) {
                                            return;
                                        }
                                    }
                                    if (closed) return;
                                    int free = RING_BUFFER_CAPACITY - available;
                                    int toWrite = Math.min(remaining, free);
                                    int firstPart = Math.min(toWrite, RING_BUFFER_CAPACITY - writePos);
                                    System.arraycopy(tmp, srcOffset, ring, writePos, firstPart);
                                    int secondPart = toWrite - firstPart;
                                    if (secondPart > 0) {
                                        System.arraycopy(tmp, srcOffset + firstPart, ring, 0, secondPart);
                                    }
                                    writePos = (writePos + toWrite) % RING_BUFFER_CAPACITY;
                                    available += toWrite;
                                    srcOffset += toWrite;
                                    remaining -= toWrite;
                                    lock.notifyAll();
                                }
                            }
                        }
                    } catch (IOException ioe) {
                        if (!closed) {
                            synchronized (lock) {
                                producerError = ioe;
                                lock.notifyAll();
                            }
                        }
                    } catch (Throwable t) {
                        if (!closed) {
                            synchronized (lock) {
                                producerError = new IOException(t);
                                lock.notifyAll();
                            }
                        }
                    }
                }
            }, "v75-stream-readahead");
            producerThread.setDaemon(true);
            producerThread.start();
        }

        int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) return 0;
            synchronized (lock) {
                while (available == 0 && !eof && producerError == null && !closed) {
                    try {
                        lock.wait(200);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Read-ahead interrupted", ie);
                    }
                }
                if (available > 0) {
                    int toRead = Math.min(length, available);
                    int firstPart = Math.min(toRead, RING_BUFFER_CAPACITY - readPos);
                    System.arraycopy(ring, readPos, buffer, offset, firstPart);
                    int secondPart = toRead - firstPart;
                    if (secondPart > 0) {
                        System.arraycopy(ring, 0, buffer, offset + firstPart, secondPart);
                    }
                    readPos = (readPos + toRead) % RING_BUFFER_CAPACITY;
                    available -= toRead;
                    lock.notifyAll();
                    return toRead;
                }
                if (producerError != null) {
                    throw producerError;
                }
                return C.RESULT_END_OF_INPUT;
            }
        }

        void stop() {
            closed = true;
            synchronized (lock) {
                lock.notifyAll();
            }
            if (source instanceof OkHttpDataSource) {
                ((OkHttpDataSource) source).cancelActiveCall();
            }
            Thread t = producerThread;
            producerThread = null;
            if (t != null && t != Thread.currentThread()) {
                t.interrupt();
                try {
                    t.join(250L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }
}
