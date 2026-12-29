package com.github.tvbox.osc.util;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * Ensures local subtitle files (.srt/.ass/.ssa/.vtt/.sub) encoded in GBK/GB18030 or UTF-16
 * are transparently converted to clean UTF-8 in app cache so Chinese subtitles never garble on V75.
 */
public final class SubtitleCharsetHelper {

    private static final int MAX_SUBTITLE_BYTES = 8 * 1024 * 1024;

    private SubtitleCharsetHelper() {
    }

    public static String ensureUtf8Path(Context context, String path) {
        if (context == null || path == null || path.isEmpty()) {
            return path;
        }
        String lower = path.toLowerCase();
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("content://")) {
            return path;
        }
        File src = new File(path);
        if (!src.exists() || !src.isFile() || !src.canRead()) {
            return path;
        }
        long len = src.length();
        if (len <= 0 || len > MAX_SUBTITLE_BYTES) {
            return path;
        }
        try {
            byte[] raw = readAllBytes(src);
            if (raw.length == 0) {
                return path;
            }
            // UTF-8 with BOM
            if (raw.length >= 3 && (raw[0] & 0xFF) == 0xEF && (raw[1] & 0xFF) == 0xBB && (raw[2] & 0xFF) == 0xBF) {
                return path;
            }
            Charset detected = null;
            int offset = 0;
            if (raw.length >= 2 && (raw[0] & 0xFF) == 0xFF && (raw[1] & 0xFF) == 0xFE) {
                detected = StandardCharsets.UTF_16LE;
                offset = 2;
            } else if (raw.length >= 2 && (raw[0] & 0xFF) == 0xFE && (raw[1] & 0xFF) == 0xFF) {
                detected = StandardCharsets.UTF_16BE;
                offset = 2;
            } else if (isValidUtf8(raw)) {
                return path;
            } else {
                detected = Charset.isSupported("GB18030") ? Charset.forName("GB18030") : Charset.forName("GBK");
            }

            String text = new String(raw, offset, raw.length - offset, detected);
            String ext = ".srt";
            int dot = path.lastIndexOf('.');
            if (dot > 0 && dot >= path.length() - 6) {
                ext = path.substring(dot);
            }
            File out = new File(context.getCacheDir(), "v75_sub_utf8_" + Math.abs(path.hashCode()) + ext);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(text.getBytes(StandardCharsets.UTF_8));
            }
            AppLogRecorder.get().record("Subtitle",
                    "Converted local subtitle " + detected.name() + " -> UTF-8: " + out.getName());
            return out.getAbsolutePath();
        } catch (Throwable e) {
            AppLogRecorder.get().record("Subtitle",
                    "Charset check skipped: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return path;
        }
    }

    private static boolean isValidUtf8(byte[] bytes) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            decoder.decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    private static byte[] readAllBytes(File file) throws Exception {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream((int) file.length())) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }
}
