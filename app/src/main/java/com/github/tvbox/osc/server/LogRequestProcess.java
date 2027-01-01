package com.github.tvbox.osc.server;

import android.os.Build;

import com.github.tvbox.osc.BuildConfig;
import com.github.tvbox.osc.util.AppLogRecorder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

import fi.iki.elonen.NanoHTTPD;

public class LogRequestProcess implements RequestProcess {

    private String norm(String fileName) {
        if (fileName == null) return "";
        String p = fileName.trim();
        while (p.startsWith("//")) p = p.substring(1);
        if (!p.startsWith("/")) p = "/" + p;
        return p;
    }

    @Override
    public boolean isRequest(NanoHTTPD.IHTTPSession session, String fileName) {
        String p = norm(fileName);
        return "/log/page".equals(p) || "/log/download".equals(p) || "/log/clear".equals(p);
    }

    @Override
    public NanoHTTPD.Response doResponse(NanoHTTPD.IHTTPSession session, String fileName, Map<String, String> params, Map<String, String> files) {
        String p = norm(fileName);
        if ("/log/download".equals(p)) return serveLogDownload();
        if ("/log/clear".equals(p)) return serveLogClear();
        return serveLogPage();
    }

    private NanoHTTPD.Response serveLogPage() {
        String preview = escapeHtml(AppLogRecorder.get().getTailPreview(120));
        String testSummary = AppLogRecorder.get().getLastSelfTestSummary();
        String testBlock = (testSummary != null && !testSummary.isEmpty())
                ? "<div style=\"background:#052e16;border:1px solid #10b981;border-radius:8px;padding:12px;margin-bottom:16px;\"><div style=\"font-weight:700;color:#34d399;margin-bottom:6px;\">最近一次一键自检报告</div><pre style=\"margin:0;border:none;background:transparent;padding:0;max-height:36vh;\">" + escapeHtml(testSummary) + "</pre></div>"
                : "";
        String sizeText = escapeHtml(AppLogRecorder.get().getReadableSize());
        String deviceInfo = escapeHtml(Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        String html = "<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>DS·放映厅 调试日志下载</title>"
                + "<style>body{font-family:-apple-system,BlinkMacSystemFont,sans-serif;margin:0;padding:20px;background:#0f172a;color:#e2e8f0;}"
                + "h1{font-size:20px;margin:0 0 6px;} .meta{font-size:13px;color:#94a3b8;margin-bottom:16px;}"
                + ".actions{display:flex;gap:10px;flex-wrap:wrap;margin-bottom:16px;}"
                + "a.btn{display:inline-block;padding:10px 16px;border-radius:8px;text-decoration:none;font-weight:600;font-size:14px;}"
                + ".primary{background:#10b981;color:#052e16;} .sec{background:#334155;color:#f8fafc;} .danger{background:#7f1d1d;color:#fecaca;}"
                + "pre{background:#020617;border:1px solid #1e293b;border-radius:8px;padding:12px;overflow:auto;font-size:12px;line-height:1.5;max-height:68vh;white-space:pre-wrap;word-break:break-all;}"
                + "</style></head><body>"
                + "<h1>DS·放映厅 v" + escapeHtml(BuildConfig.VERSION_NAME) + " 调试日志</h1>"
                + "<div class=\"meta\">" + deviceInfo + " · 日志大小: " + sizeText + "</div>"
                + "<div class=\"actions\">"
                + "<a class=\"btn primary\" href=\"/log/download\">下载完整日志文件 (.log)</a>"
                + "<a class=\"btn sec\" href=\"/log/page\">刷新预览</a>"
                + "<a class=\"btn danger\" href=\"/log/clear\">清空日志</a>"
                + "</div>"
                + testBlock + "<pre>" + preview + "</pre>"
                + "</body></html>";
        NanoHTTPD.Response resp = NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/html; charset=utf-8", html);
        resp.addHeader("Cache-Control", "no-store");
        return resp;
    }

    private NanoHTTPD.Response serveLogDownload() {
        String content = AppLogRecorder.get().buildExportContent();
        String ts = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String filename = "DSFangYingTing_V75_" + ts + ".log";
        NanoHTTPD.Response resp = NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/plain; charset=utf-8", content);
        resp.addHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
        resp.addHeader("Cache-Control", "no-store");
        return resp;
    }

    private NanoHTTPD.Response serveLogClear() {
        AppLogRecorder.get().clear();
        NanoHTTPD.Response resp = NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.REDIRECT, "text/plain; charset=utf-8", "Cleared");
        resp.addHeader("Location", "/log/page");
        resp.addHeader("Cache-Control", "no-store");
        return resp;
    }

    private String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
