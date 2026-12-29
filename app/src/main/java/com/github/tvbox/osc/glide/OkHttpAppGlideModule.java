package com.github.tvbox.osc.glide;

import android.content.Context;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.GlideBuilder;
import com.bumptech.glide.Registry;
import com.bumptech.glide.annotation.GlideModule;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.bitmap_recycle.LruBitmapPool;
import com.bumptech.glide.load.engine.cache.LruResourceCache;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.module.AppGlideModule;
import com.bumptech.glide.request.RequestOptions;

import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.Dns;
import okhttp3.OkHttpClient;

@GlideModule
public class OkHttpAppGlideModule extends AppGlideModule {

    private static final long V75_GLIDE_CACHE_BYTES = 32L * 1024L * 1024L;

    @Override
    public void applyOptions(@NonNull Context context, @NonNull GlideBuilder builder) {
        // V75 4K UI: halve poster bitmap RAM via RGB_565 and cap cache pools to prevent 4K playback GC stalls
        builder.setDefaultRequestOptions(
                new RequestOptions()
                        .format(DecodeFormat.PREFER_RGB_565)
                        .disallowHardwareConfig()
        );
        builder.setMemoryCache(new LruResourceCache(V75_GLIDE_CACHE_BYTES));
        builder.setBitmapPool(new LruBitmapPool(V75_GLIDE_CACHE_BYTES));
    }

    @Override
    public void registerComponents(@NonNull Context context, @NonNull Glide glide, @NonNull Registry registry) {
        // V75: Fast 3s connect timeout + IPv4 preference + drop poisoned IPv6 blackhole records
        OkHttpClient imageClient = com.github.catvod.net.OkHttp.client().newBuilder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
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
                        if (!v4.isEmpty()) {
                            return v4;
                        }
                        if (!v6Clean.isEmpty()) {
                            return v6Clean;
                        }
                        throw new UnknownHostException("Blocked poisoned IPv6 for " + hostname);
                    }
                })
                .build();
        registry.replace(GlideUrl.class, InputStream.class, new OkHttpUrlLoader.Factory(imageClient));
    }

    @Override
    public boolean isManifestParsingEnabled() {
        return false;
    }
}
