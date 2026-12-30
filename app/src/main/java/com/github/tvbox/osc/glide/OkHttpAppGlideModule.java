package com.github.tvbox.osc.glide;

import android.content.Context;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.Registry;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.bitmap_recycle.LruBitmapPool;
import com.bumptech.glide.load.engine.cache.InternalCacheDiskCacheFactory;
import com.bumptech.glide.load.engine.cache.LruResourceCache;
import com.bumptech.glide.load.engine.executor.GlideExecutor;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.module.AppGlideModule;
import com.bumptech.glide.request.RequestOptions;
import com.github.tvbox.osc.util.SSL.SSLSocketFactoryCompat;

import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.security.cert.CertificateException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.X509TrustManager;

import okhttp3.ConnectionPool;
import okhttp3.Dispatcher;
import okhttp3.Dns;
import okhttp3.OkHttpClient;

@GlideModule
public class OkHttpAppGlideModule extends AppGlideModule {

    private static final long V75_GLIDE_MEM_CACHE_BYTES = 48L * 1024L * 1024L;
    private static final long V75_GLIDE_BITMAP_POOL_BYTES = 32L * 1024L * 1024L;
    private static final long V75_GLIDE_DISK_CACHE_BYTES = 250L * 1024L * 1024L;

    @Override
    public void applyOptions(@NonNull Context context, @NonNull GlideBuilder builder) {
        // V75 4K UI: RGB_565 halves poster RAM; 8-thread source executor prevents dead image hosts from blocking fast posters
        builder.setDefaultRequestOptions(
                new RequestOptions()
                        .format(DecodeFormat.PREFER_RGB_565)
                        .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                        .disallowHardwareConfig()
        );
        builder.setMemoryCache(new LruResourceCache(V75_GLIDE_MEM_CACHE_BYTES));
        builder.setBitmapPool(new LruBitmapPool(V75_GLIDE_BITMAP_POOL_BYTES));
        builder.setDiskCache(new InternalCacheDiskCacheFactory(context, "v75_glide_disk", V75_GLIDE_DISK_CACHE_BYTES));
        builder.setSourceExecutor(
                GlideExecutor.newSourceBuilder()
                        .setThreadCount(8)
                        .setName("v75-glide-net")
                        .build()
        );
    }

    @Override
    public void registerComponents(@NonNull Context context, @NonNull Glide glide, @NonNull Registry registry) {
        // Dedicated Dispatcher & ConnectionPool completely decoupled from Spider API requests
        Dispatcher imageDispatcher = new Dispatcher();
        imageDispatcher.setMaxRequests(48);
        imageDispatcher.setMaxRequestsPerHost(16);

        OkHttpClient.Builder imgBuilder = new OkHttpClient.Builder()
                .dispatcher(imageDispatcher)
                .connectionPool(new ConnectionPool(20, 3, TimeUnit.MINUTES))
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .writeTimeout(5, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .dns(new Dns() {
                    @NonNull
                    @Override
                    public List<InetAddress> lookup(@NonNull String hostname) throws UnknownHostException {
                        List<InetAddress> all = Dns.SYSTEM.lookup(hostname);
                        List<InetAddress> v4 = new ArrayList<>();
                        List<InetAddress> v6Clean = new ArrayList<>();
                        for (InetAddress addr : all) {
                            if (addr instanceof Inet4Address) {
                                v4.add(addr);
                            } else {
                                String hostAddr = addr.getHostAddress();
                                if (hostAddr == null || !hostAddr.startsWith("2a03:2880:")) {
                                    v6Clean.add(addr);
                                }
                            }
                        }
                        if (!v4.isEmpty()) return v4;
                        if (!v6Clean.isEmpty()) return v6Clean;
                        throw new UnknownHostException("Blocked poisoned IPv6 for " + hostname);
                    }
                });
        try {
            X509TrustManager trustAll = new X509TrustManager() {
                @Override public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String authType) throws CertificateException {}
                @Override public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String authType) throws CertificateException {}
                @Override public java.security.cert.X509Certificate[] getAcceptedIssuers() { return new java.security.cert.X509Certificate[]{}; }
            };
            SSLSocketFactory sslFactory = new SSLSocketFactoryCompat(trustAll);
            imgBuilder.sslSocketFactory(sslFactory, trustAll);
            imgBuilder.hostnameVerifier((hostname, session) -> true);
        } catch (Throwable ignored) {
        }
        registry.replace(GlideUrl.class, InputStream.class, new OkHttpUrlLoader.Factory(imgBuilder.build()));
    }

    @Override
    public boolean isManifestParsingEnabled() {
        return false;
    }
}
