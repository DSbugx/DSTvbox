package com.github.tvbox.osc.util;

import android.content.Context;
import android.os.Build;
import android.os.Process;
import android.text.TextUtils;

import com.github.tvbox.osc.BuildConfig;
import com.orhanobut.hawk.Hawk;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class AppLogRecorder {

    private static final long MAX_FILE_BYTES = 4L * 1024L * 1024L;
    private static final int MAX_EXPORT_BYTES = 8 * 1024 * 1024;
    private static final String LOG_DIR = "logs";
    private static final String CURRENT_LOG = "tvbox_current.log";
    private static final String PREV_1_LOG = "tvbox_prev_1.log";
    private static final String PREV_2_LOG = "tvbox_prev_2.log";

    private static final AppLogRecorder INSTANCE = new AppLogRecorder();

    private final Object writeLock = new Object();
    private BufferedWriter currentWriter;
    private volatile File logDir;
    private volatile boolean started;
    private volatile String lastSelfTestSummary = "";

    public static AppLogRecorder get() {
        return INSTANCE;
    }

    private AppLogRecorder() {
    }

    public synchronized void start(Context context) {
        if (started || context == null) return;
        File dir = new File(context.getApplicationContext().getFilesDir(), LOG_DIR);
        if (!dir.exists()) dir.mkdirs();
        this.logDir = dir;
        this.started = true;
        String dmInfo = "unknown";
        try {
            android.util.DisplayMetrics dm = context.getApplicationContext().getResources().getDisplayMetrics();
            int swDp = context.getApplicationContext().getResources().getConfiguration().smallestScreenWidthDp;
            dmInfo = dm.widthPixels + "x" + dm.heightPixels + " density=" + dm.density + " dpi=" + dm.densityDpi + " swDp=" + swDp;
        } catch (Throwable ignored) {
        }
        record("AppLogRecorder", "Session started | version=" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ") | model=" + Build.MODEL + " | sdk=" + Build.VERSION.SDK_INT + " | abis=" + Arrays.toString(Build.SUPPORTED_ABIS) + " | display=" + dmInfo);
        installCrashRecorder();
        startLogcatThread();
    }

    private void installCrashRecorder() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable throwable) {
                try {
                    StringWriter sw = new StringWriter();
                    throwable.printStackTrace(new PrintWriter(sw));
                    record("FATAL_CRASH", "Thread=" + thread.getName() + "\n" + sw.toString());
                } catch (Throwable ignored) {
                }
                if (previous != null) previous.uncaughtException(thread, throwable);
            }
        });
    }

    private void startLogcatThread() {
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                int pid = Process.myPid();
                int retries = 0;
                while (started && retries < 15) {
                    try {
                        String[] cmd = (retries == 0)
                                ? new String[]{"/system/bin/logcat", "-v", "threadtime", "--pid=" + pid, "*:I"}
                                : new String[]{"/system/bin/logcat", "-v", "threadtime", "-T", "1", "--pid=" + pid, "*:I"};
                        runLogcat(cmd);
                    } catch (Throwable err) {
                        if (retries == 0) {
                            record("AppLogRecorder", "logcat err: " + err.getMessage());
                        }
                    }
                    retries++;
                    if (!started) break;
                    try {
                        Thread.sleep(3000L);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
            }
        }, "AppLogRecorder");
        worker.setDaemon(true);
        worker.start();
    }

    private void runLogcat(String[] cmd) throws Exception {
        java.lang.Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while (started && (line = reader.readLine()) != null) {
                if (isNoisyAuditLine(line)) continue;
                appendRawLine(line);
            }
        } finally {
            proc.destroy();
        }
    }

    private static boolean isNoisyAuditLine(String line) {
        return line != null && line.contains("avc: denied") && line.contains("type=1400 audit(");
    }

    public void record(String tag, String message) {
        if (logDir == null) return;
        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
        appendRawLine(ts + " [APP/" + tag + "] " + message);
    }

    private void closeWriterLocked() {
        if (currentWriter != null) {
            try {
                currentWriter.flush();
                currentWriter.close();
            } catch (Throwable ignored) {
            }
            currentWriter = null;
        }
    }

    private void appendRawLine(String line) {
        File dir = this.logDir;
        if (dir == null || line == null) return;
        synchronized (writeLock) {
            try {
                File current = new File(dir, CURRENT_LOG);
                if (current.exists() && current.length() >= MAX_FILE_BYTES) {
                    closeWriterLocked();
                    rotateLogs(dir);
                }
                if (currentWriter == null || !current.exists()) {
                    closeWriterLocked();
                    currentWriter = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(current, true), StandardCharsets.UTF_8));
                }
                currentWriter.write(line);
                currentWriter.newLine();
                currentWriter.flush();
            } catch (Throwable ignored) {
                closeWriterLocked();
            }
        }
    }

    private void rotateLogs(File dir) {
        File f2 = new File(dir, PREV_2_LOG);
        File f1 = new File(dir, PREV_1_LOG);
        File f0 = new File(dir, CURRENT_LOG);
        if (f2.exists()) f2.delete();
        if (f1.exists()) f1.renameTo(f2);
        if (f0.exists()) f0.renameTo(f1);
    }

    public long getTotalSizeBytes() {
        File dir = this.logDir;
        if (dir == null) return 0L;
        long total = 0L;
        for (File f : getOrderedLogFiles(dir)) {
            if (f.exists()) total += f.length();
        }
        return total;
    }

    public String getReadableSize() {
        long bytes = getTotalSizeBytes();
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }

    public void clear() {
        File dir = this.logDir;
        if (dir == null) return;
        synchronized (writeLock) {
            closeWriterLocked();
            for (File f : getOrderedLogFiles(dir)) {
                if (f.exists()) f.delete();
            }
        }
        record("AppLogRecorder", "Logs cleared by user");
    }

    public String getTailPreview(int maxLines) {
        File dir = this.logDir;
        if (dir == null) return "Log recorder not initialized.";
        File current = new File(dir, CURRENT_LOG);
        if (!current.exists()) return "No logs recorded yet.";
        ArrayDeque<String> queue = new ArrayDeque<>(maxLines);
        synchronized (writeLock) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(current), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (queue.size() >= maxLines) queue.removeFirst();
                    queue.addLast(line);
                }
            } catch (Throwable e) {
                return "Failed to read log preview: " + e.getMessage();
            }
        }
        if (queue.isEmpty()) return "Log file is empty.";
        StringBuilder sb = new StringBuilder();
        for (String line : queue) sb.append(line).append('\n');
        return sb.toString();
    }

    public String buildExportContent() {
        StringBuilder out = new StringBuilder();
        String now = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        out.append("================ DS·放映厅 (com.ds.tv) 调试日志 ================\n");
        out.append("Export Time : ").append(now).append("\n");
        out.append("App Version : ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n");
        out.append("Device      : ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append(" (").append(Build.DEVICE).append(")\n");
        out.append("Android SDK : ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        out.append("ABIs        : ").append(Arrays.toString(Build.SUPPORTED_ABIS)).append("\n");
        try {
            String api = Hawk.get(HawkConfig.API_URL, "");
            out.append("Active API  : ").append(TextUtils.isEmpty(api) ? "none" : api).append("\n");
        } catch (Throwable ignored) {
        }
        out.append("==================================================================\n\n");

        File dir = this.logDir;
        if (dir == null) {
            out.append("[Log recorder not initialized]\n");
            return out.toString();
        }
        synchronized (writeLock) {
            for (File f : getOrderedLogFiles(dir)) {
                if (!f.exists() || f.length() == 0) continue;
                out.append("--- FILE: ").append(f.getName()).append(" (").append(f.length()).append(" bytes) ---\n");
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (out.length() + line.length() > MAX_EXPORT_BYTES) {
                            out.append("\n[... truncated at 8MB export limit ...]\n");
                            return out.toString();
                        }
                        out.append(line).append('\n');
                    }
                } catch (Throwable e) {
                    out.append("[Read error: ").append(e.getMessage()).append("]\n");
                }
                out.append('\n');
            }
        }
        return out.toString();
    }

    private List<File> getOrderedLogFiles(File dir) {
        List<File> list = new ArrayList<>(3);
        list.add(new File(dir, PREV_2_LOG));
        list.add(new File(dir, PREV_1_LOG));
        list.add(new File(dir, CURRENT_LOG));
        return list;
    }

    public void setLastSelfTestSummary(String summary) {
        this.lastSelfTestSummary = summary == null ? "" : summary;
    }

    public String getLastSelfTestSummary() {
        return lastSelfTestSummary == null ? "" : lastSelfTestSummary;
    }

}
