package com.github.tvbox.osc.util;

import android.content.Context;
import android.text.TextUtils;

import com.github.tvbox.osc.bean.AbsSortXml;
import com.google.gson.Gson;
import com.orhanobut.hawk.Hawk;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Manages one-click Config Localization for Huawei Smart Screen V75.
 * Persists the active config JSON atomically in private app storage (zero external storage
 * permission required) alongside its source URL and sync timestamp so cold starts launch
 * instantaneously from local disk without network waiting.
 */
public final class LocalConfigManager {

    private static final String DIR_NAME = "v75_local_cfg";
    private static final String FILE_NAME = "local_config.json";
    private static final String KEY_ENABLED = "v75_local_cfg_enabled";
    private static final String KEY_URL = "v75_local_cfg_url";
    private static final String KEY_TIME = "v75_local_cfg_time";

    private LocalConfigManager() {
    }

    public static File getLocalConfigFile(Context context) {
        File dir = new File(context.getFilesDir(), DIR_NAME);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, FILE_NAME);
    }

    public static boolean isEnabled() {
        return Hawk.get(KEY_ENABLED, false);
    }

    public static String getSavedUrl() {
        return Hawk.get(KEY_URL, "");
    }

    public static long getSavedTime() {
        return Hawk.get(KEY_TIME, 0L);
    }

    public static boolean hasValidLocalConfig(Context context, String currentApiUrl) {
        if (context == null || TextUtils.isEmpty(currentApiUrl) || !isEnabled()) {
            return false;
        }
        String savedUrl = getSavedUrl();
        if (TextUtils.isEmpty(savedUrl) || !currentApiUrl.trim().equals(savedUrl.trim())) {
            return false;
        }
        File f = getLocalConfigFile(context);
        return f.exists() && f.isFile() && f.length() > 0;
    }

    public static synchronized boolean saveLocalConfigAtomic(Context context, String apiUrl, String json) {
        if (context == null || TextUtils.isEmpty(apiUrl) || TextUtils.isEmpty(json)) {
            return false;
        }
        File target = getLocalConfigFile(context);
        File tmp = new File(target.getParentFile(), FILE_NAME + ".tmp");
        try {
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(json.getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            if (target.exists() && !target.delete()) {
                // fallback overwrite below
            }
            if (!tmp.renameTo(target)) {
                try (FileOutputStream fos = new FileOutputStream(target)) {
                    fos.write(json.getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
                tmp.delete();
            }
            long now = System.currentTimeMillis();
            Hawk.put(KEY_ENABLED, true);
            Hawk.put(KEY_URL, apiUrl.trim());
            Hawk.put(KEY_TIME, now);
            AppLogRecorder.get().record("LocalConfig",
                    "Saved local snapshot | bytes=" + target.length() + " url=" + apiUrl.trim());
            return true;
        } catch (Throwable e) {
            if (tmp.exists()) {
                tmp.delete();
            }
            AppLogRecorder.get().record("LocalConfig",
                    "Save failed: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return false;
        }
    }

    public static String readLocalConfig(Context context) throws Exception {
        File f = getLocalConfigFile(context);
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream((int) Math.max(1024, f.length()))) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    public static synchronized void clearLocalConfig(Context context) {
        Hawk.put(KEY_ENABLED, false);
        Hawk.put(KEY_URL, "");
        Hawk.put(KEY_TIME, 0L);
        if (context != null) {
            File f = getLocalConfigFile(context);
            if (f.exists()) {
                f.delete();
            }
        }
        AppLogRecorder.get().record("LocalConfig", "Cleared local config snapshot");
    }

    public static String getStatusLabel(Context context, String currentApiUrl) {
        if (hasValidLocalConfig(context, currentApiUrl)) {
            long ts = getSavedTime();
            if (ts > 0) {
                String fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date(ts));
                return "已本地化 " + fmt;
            }
            return "已本地化";
        }
        if (isEnabled() && !TextUtils.isEmpty(getSavedUrl())) {
            return "源已变更(需同步)";
        }
        return "未本地化";
    }

    private static final String HOME_SORT_FILE = "home_sort_cache.json";
    private static final String KEY_HOME_SORT_SOURCE = "v75_home_sort_source";

    public static void saveHomeSortSnapshotAsync(final Context context, final String sourceKey, final AbsSortXml absXml) {
        if (context == null || TextUtils.isEmpty(sourceKey) || absXml == null) return;
        final Context appCtx = context.getApplicationContext();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String json = new Gson().toJson(absXml);
                    if (TextUtils.isEmpty(json) || json.length() < 20) return;
                    File dir = new File(appCtx.getFilesDir(), DIR_NAME);
                    if (!dir.exists()) dir.mkdirs();
                    File target = new File(dir, HOME_SORT_FILE);
                    File tmp = new File(dir, HOME_SORT_FILE + ".tmp");
                    try (FileOutputStream fos = new FileOutputStream(tmp)) {
                        fos.write(json.getBytes(StandardCharsets.UTF_8));
                        fos.flush();
                    }
                    if (target.exists()) target.delete();
                    if (!tmp.renameTo(target)) {
                        try (FileOutputStream fos = new FileOutputStream(target)) {
                            fos.write(json.getBytes(StandardCharsets.UTF_8));
                            fos.flush();
                        }
                        tmp.delete();
                    }
                    Hawk.put(KEY_HOME_SORT_SOURCE, sourceKey);
                } catch (Throwable ignored) {
                }
            }
        }, "v75-home-sort-save");
        t.setDaemon(true);
        t.start();
    }

    public static boolean hasHomeSortSnapshot(Context context, String expectedSourceKey) {
        if (context == null || TextUtils.isEmpty(expectedSourceKey)) return false;
        try {
            String savedKey = Hawk.get(KEY_HOME_SORT_SOURCE, "");
            if (!expectedSourceKey.equals(savedKey)) return false;
            File f = new File(new File(context.getFilesDir(), DIR_NAME), HOME_SORT_FILE);
            return f.exists() && f.isFile() && f.length() > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static AbsSortXml loadHomeSortSnapshot(Context context, String expectedSourceKey) {
        if (context == null || TextUtils.isEmpty(expectedSourceKey)) return null;
        try {
            String savedKey = Hawk.get(KEY_HOME_SORT_SOURCE, "");
            if (!expectedSourceKey.equals(savedKey)) return null;
            File f = new File(new File(context.getFilesDir(), DIR_NAME), HOME_SORT_FILE);
            if (!f.exists() || !f.isFile() || f.length() <= 0) return null;
            try (FileInputStream fis = new FileInputStream(f);
                 ByteArrayOutputStream bos = new ByteArrayOutputStream((int) Math.max(1024, f.length()))) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = fis.read(buf)) != -1) {
                    bos.write(buf, 0, n);
                }
                String json = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                return new Gson().fromJson(json, AbsSortXml.class);
            }
        } catch (Throwable ignored) {
            return null;
        }
    }
}
