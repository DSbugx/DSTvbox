package com.github.catvod.net;

import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.github.tvbox.osc.util.OkGoHelper;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import okhttp3.Dns;

public class OkDns implements Dns {

    private static final long CACHE_TTL_MS = 300_000L; // 5 minutes
    private static final int MAX_CACHE_ENTRIES = 128;

    private static final class CacheEntry {
        final List<InetAddress> addresses;
        final long expiresAtMs;

        CacheEntry(List<InetAddress> addresses, long expiresAtMs) {
            this.addresses = addresses;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private final ConcurrentHashMap<String, String> hosts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CacheEntry> dnsCache = new ConcurrentHashMap<>();

    public void addAll(List<String> hosts) {
        if (hosts == null) return;
        for (String host : hosts) {
            if (host == null) continue;
            String[] splits = host.split("=", 2);
            if (splits.length == 2) this.hosts.put(splits[0].trim(), splits[1].trim());
        }
        dnsCache.clear();
    }

    public void clear() {
        hosts.clear();
        dnsCache.clear();
    }

    private String get(String hostname) {
        String target = hosts.get(hostname);
        if (target != null) return target;
        for (Map.Entry<String, String> entry : hosts.entrySet()) {
            if (hostname.contains(entry.getKey())) return entry.getValue();
        }
        return hostname;
    }

    private static boolean isPollutedIpv6(InetAddress addr) {
        if (!(addr instanceof Inet6Address)) return false;
        String ip = addr.getHostAddress();
        if (ip == null) return false;
        String lower = ip.toLowerCase();
        return lower.startsWith("2a03:2880:") || lower.startsWith("2001::");
    }

    private static List<InetAddress> orderIpv4First(List<InetAddress> raw) {
        if (raw == null || raw.isEmpty()) return raw;
        List<InetAddress> v4 = new ArrayList<>(raw.size());
        List<InetAddress> v6 = new ArrayList<>();
        for (InetAddress addr : raw) {
            if (addr instanceof Inet4Address) {
                v4.add(addr);
            } else if (!isPollutedIpv6(addr)) {
                v6.add(addr);
            }
        }
        if (!v4.isEmpty()) {
            v4.addAll(v6);
            return Collections.unmodifiableList(v4);
        }
        return v6.isEmpty() ? raw : Collections.unmodifiableList(v6);
    }

    @NonNull
    @Override
    public List<InetAddress> lookup(@NonNull String hostname) throws UnknownHostException {
        String target = get(hostname);
        Dns dns = OkGoHelper.dnsOverHttps != null ? OkGoHelper.dnsOverHttps : Dns.SYSTEM;
        String cacheKey = System.identityHashCode(dns) + ":" + target;
        long now = SystemClock.elapsedRealtime();

        CacheEntry cached = dnsCache.get(cacheKey);
        if (cached != null && cached.expiresAtMs > now && !cached.addresses.isEmpty()) {
            return cached.addresses;
        }
        List<InetAddress> resolved = orderIpv4First(dns.lookup(target));
        if (resolved != null && !resolved.isEmpty()) {
            if (dnsCache.size() >= MAX_CACHE_ENTRIES) {
                dnsCache.clear();
            }
            dnsCache.put(cacheKey, new CacheEntry(resolved, now + CACHE_TTL_MS));
        }
        return resolved;
    }
}
