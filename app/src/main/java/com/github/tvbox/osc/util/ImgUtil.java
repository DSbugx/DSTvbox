package com.github.tvbox.osc.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.widget.ImageView;

import androidx.annotation.Nullable;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.load.model.LazyHeaders;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.FitCenter;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.RequestOptions;
import com.bumptech.glide.request.target.Target;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.base.App;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import me.jessyan.autosize.utils.AutoSizeUtils;

public class ImgUtil {
    private static final Map<String, Drawable> drawableCache = new HashMap<>();
    public static int defaultWidth = 244;
    public static int defaultHeight = 320;

    public static class Style {
        public float ratio;
        public String type;

        public Style(float ratio, String type) {
            this.ratio = ratio;
            this.type = type;
        }
    }

    public static boolean isBase64Image(String picUrl) {
        return picUrl != null && picUrl.startsWith("data:image");
    }

    public static Style initStyle() {
        String bStyle = ApiConfig.get().getHomeSourceBean().getStyle();
        if (!bStyle.isEmpty()) {
            try {
                JSONObject jsonObject = new JSONObject(bStyle);
                return new Style((float) jsonObject.getDouble("ratio"), jsonObject.getString("type"));
            } catch (JSONException ignored) {
            }
        }
        return null;
    }

    public static int spanCountByStyle(Style style, int defaultCount) {
        int spanCount = defaultCount;
        if ("rect".equals(style.type)) {
            if (style.ratio >= 1.7) {
                spanCount = 3;
            } else if (style.ratio >= 1.3) {
                spanCount = 4;
            }
        } else if ("list".equals(style.type)) {
            spanCount = 1;
        }
        return spanCount;
    }

    public static int getStyleDefaultWidth(Style style) {
        int styleDefaultWidth = 280;
        if (style.ratio < 1) styleDefaultWidth = 214;
        if (style.ratio > 1.7) styleDefaultWidth = 380;
        return styleDefaultWidth;
    }

    public static Bitmap decodeBase64ToBitmap(String base64Str) {
        String base64Data = base64Str.substring(base64Str.indexOf(",") + 1);
        byte[] decodedBytes = android.util.Base64.decode(base64Data, android.util.Base64.DEFAULT);
        return BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.length);
    }

    public static void load(String url, ImageView view, int roundingRadius) {
        load(url, view, roundingRadius, 0, 0, null);
    }

    public static void load(String url, ImageView view, int roundingRadius, int newWidth, int newHeight) {
        load(url, view, roundingRadius, newWidth, newHeight, null);
    }

    private static RequestManager getSafeRequestManager(ImageView view) {
        if (view != null) {
            Context ctx = view.getContext();
            Activity act = findActivity(ctx);
            if (act != null) {
                if (act.isFinishing() || act.isDestroyed()) {
                    return null;
                }
                try {
                    return Glide.with(view);
                } catch (Throwable ignored) {
                }
            }
        }
        return Glide.with(App.getInstance());
    }

    private static Activity findActivity(Context ctx) {
        Context cur = ctx;
        while (cur instanceof ContextWrapper) {
            if (cur instanceof Activity) return (Activity) cur;
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }

    private static int[] clampPosterDecodeSize(int w, int h) {
        if (w <= 0 || h <= 0) return new int[]{300, 420};
        final int maxDim = 512;
        if (w <= maxDim && h <= maxDim) return new int[]{w, h};
        float scale = Math.min((float) maxDim / w, (float) maxDim / h);
        return new int[]{Math.max(120, Math.round(w * scale)), Math.max(120, Math.round(h * scale))};
    }

    public static void load(String url, ImageView view, int roundingRadius, int newWidth, int newHeight, String label, ImageView.ScaleType scaleType) {
        if (view == null) return;
        view.setScaleType(scaleType);
        Drawable fallback = createTextDrawable(TextUtils.isEmpty(label) ? "DS·放映厅" : label, newWidth, newHeight, roundingRadius);
        Drawable placeholder = createImagePlaceholderDrawable(newWidth, newHeight, roundingRadius);
        if (isInvalidImageUrl(url)) {
            view.setImageDrawable(fallback);
            return;
        }
        RequestManager rm = getSafeRequestManager(view);
        if (rm == null) return;
        int[] sz = clampPosterDecodeSize(newWidth, newHeight);
        RequestOptions options = new RequestOptions()
                .format(roundingRadius > 0 ? DecodeFormat.PREFER_ARGB_8888 : DecodeFormat.PREFER_RGB_565)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .dontAnimate()
                .override(sz[0], sz[1]);
        if (roundingRadius > 0) {
            options = options.transform(new CenterCrop(), new RoundedCorners(roundingRadius));
        } else {
            options = options.transform(new CenterCrop());
        }
        rm.asBitmap()
                .load(getUrl(url))
                .placeholder(placeholder)
                .error(fallback)
                .listener(getListener(view, scaleType, fallback))
                .apply(options)
                .into(view);
    }

    public static void load(String url, ImageView view, int roundingRadius, int newWidth, int newHeight, String label) {
        if (view == null) return;
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Drawable fallback = createTextDrawable(TextUtils.isEmpty(label) ? "DS·放映厅" : label, newWidth, newHeight, roundingRadius);
        Drawable placeholder = createImagePlaceholderDrawable(newWidth, newHeight, roundingRadius);
        if (isInvalidImageUrl(url)) {
            view.setImageDrawable(fallback);
            return;
        }
        RequestManager rm = getSafeRequestManager(view);
        if (rm == null) return;
        int[] sz = clampPosterDecodeSize(newWidth, newHeight);
        RequestOptions options = new RequestOptions()
                .format(roundingRadius > 0 ? DecodeFormat.PREFER_ARGB_8888 : DecodeFormat.PREFER_RGB_565)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .dontAnimate()
                .override(sz[0], sz[1]);
        if (roundingRadius > 0) {
            options = options.transform(new CenterCrop(), new RoundedCorners(roundingRadius));
        } else {
            options = options.transform(new CenterCrop());
        }
        rm.asBitmap()
                .load(getUrl(url))
                .placeholder(placeholder)
                .error(fallback)
                .listener(getListener(view, ImageView.ScaleType.CENTER_CROP, fallback))
                .apply(options)
                .into(view);
    }

    public static void loadUrl(String url, ImageView view) {
        load(url, view, 10);
    }

    public static void loadVideoScreenshot(String uri, ImageView imageView, long frameTimeMicros) {
        RequestOptions requestOptions = RequestOptions.frameOf(frameTimeMicros * 1000)
                .transform(new CenterCrop(), new RoundedCorners(10));
        Glide.with(App.getInstance())
                .load(uri)
                .skipMemoryCache(true)
                .apply(requestOptions)
                .into(imageView);
    }

    public static int getRandomColor() {
        Random random = new Random();
        return Color.argb(255, random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }

    public static Drawable createTextDrawable(String text) {
        return createTextDrawable(text, 0, 0, AutoSizeUtils.mm2px(App.getInstance(), 10));
    }

    private static Drawable createTextDrawable(String text, int width, int height, float cornerRadius) {
        return createDefaultPosterDrawable(width, height, cornerRadius);
    }

    private static Drawable createImagePlaceholderDrawable(int width, int height, float cornerRadius) {
        return createDefaultPosterDrawable(width, height, cornerRadius);
    }

    private static Drawable createDefaultPosterDrawable(int width, int height, float cornerRadius) {
        // 统一规范占位图尺寸为轻量 240x336，全站海报墙复用同一份缓存，避免主线程反复解码多份大图
        int targetW = (cornerRadius <= 0) ? 240 : Math.min(240, width > 0 ? width : 200);
        int targetH = (cornerRadius <= 0) ? 336 : Math.min(336, height > 0 ? height : 280);
        int radiusKey = cornerRadius <= 0 ? 0 : Math.round(cornerRadius);
        String key = "v75_c2_poster_" + targetW + "x" + targetH + "_" + radiusKey;
        Drawable cached = drawableCache.get(key);
        if (cached != null) return cached;

        Bitmap bitmap = Bitmap.createBitmap(targetW, targetH, radiusKey > 0 ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565);
        Canvas canvas = new Canvas(bitmap);
        RectF dstRect = new RectF(0f, 0f, targetW, targetH);
        if (radiusKey > 0) {
            android.graphics.Path clipPath = new android.graphics.Path();
            clipPath.addRoundRect(dstRect, radiusKey, radiusKey, android.graphics.Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clipPath);
        }

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Bitmap src = BitmapFactory.decodeResource(App.getInstance().getResources(), com.github.tvbox.osc.R.drawable.v75_default_poster);
        if (src != null && src.getWidth() > 0 && src.getHeight() > 0) {
            float srcRatio = (float) src.getWidth() / src.getHeight();
            float dstRatio = (float) targetW / targetH;
            android.graphics.Rect srcRect;
            if (srcRatio > dstRatio) {
                int cropW = Math.round(src.getHeight() * dstRatio);
                int left = (src.getWidth() - cropW) / 2;
                srcRect = new android.graphics.Rect(left, 0, left + cropW, src.getHeight());
            } else {
                int cropH = Math.round(src.getWidth() / dstRatio);
                int top = (src.getHeight() - cropH) / 2;
                srcRect = new android.graphics.Rect(0, top, src.getWidth(), top + cropH);
            }
            canvas.drawBitmap(src, srcRect, dstRect, paint);
            // V75: never recycle decodeResource() bitmaps (HarmonyOS AwareBitmapCacher may still reference them)
        } else {
            paint.setColor(Color.parseColor("#1A0C14"));
            canvas.drawRect(dstRect, paint);
        }
        if (radiusKey > 0) {
            canvas.restore();
        }

        Drawable drawable = new BitmapDrawable(App.getInstance().getResources(), bitmap);
        if (drawableCache.size() >= 12) {
            drawableCache.clear();
        }
        drawableCache.put(key, drawable);
        return drawable;
    }

    public static void clearCache() {
        drawableCache.clear();
    }

    public static void clearMemoryCache() {
        clearCache();
        try {
            Glide.get(App.getInstance()).clearMemory();
            LOG.i("echo-img-clear-memory-cache");
        } catch (Throwable th) {
            LOG.i("echo-img-clear-memory-cache-error:" + th.getMessage());
        }
    }

    private static Object getUrl(String url) {
        if (url.startsWith("data:")) return url;
        String header = null;
        String referer = null;
        String ua = null;
        String cookie = null;
        if (url.contains("@Headers=")) {
            header = url.split("@Headers=")[1].split("@")[0];
            try {
                header = URLDecoder.decode(header, "UTF-8");
            } catch (UnsupportedEncodingException ignored) {
            }
        }
        if (url.contains("@Cookie=")) cookie = url.split("@Cookie=")[1].split("@")[0];
        if (url.contains("@User-Agent=")) ua = url.split("@User-Agent=")[1].split("@")[0];
        if (url.contains("@Referer=")) referer = url.split("@Referer=")[1].split("@")[0];
        url = url.split("@")[0];
        if (TextUtils.isEmpty(url)) return null;

        LazyHeaders.Builder builder = new LazyHeaders.Builder();
        Map<String, String> headers = new HashMap<>();
        if (!TextUtils.isEmpty(header)) {
            try {
                JsonObject jsonInfo = new Gson().fromJson(header, JsonObject.class);
                for (String key : jsonInfo.keySet()) {
                    putHeader(headers, key, jsonInfo.get(key).getAsString());
                }
            } catch (Throwable ignored) {
            }
        }
        putHeader(headers, "Cookie", cookie);
        if (!TextUtils.isEmpty(ua)) putHeader(headers, "User-Agent", ua);
        if (!TextUtils.isEmpty(referer)) putHeader(headers, "Referer", referer);
        for (Map.Entry<String, String> entry : headers.entrySet()) builder.setHeader(entry.getKey(), entry.getValue());
        return new GlideUrl(url, builder.build());
    }

    public static Object getImageModel(String url) {
        return getUrl(url);
    }

    private static boolean isInvalidImageUrl(String url) {
        if (TextUtils.isEmpty(url)) return true;
        url = url.trim();
        if (TextUtils.isEmpty(url)) return true;
        return hasEmptyProxyParam(url, "img");
    }

    private static boolean hasEmptyProxyParam(String url, String key) {
        if (!url.startsWith("proxy://") && !url.contains("/proxy?")) return false;
        int queryIndex = url.indexOf('?');
        String query = queryIndex >= 0 ? url.substring(queryIndex + 1) : url.substring("proxy://".length());
        String[] pairs = query.split("&");
        for (String pair : pairs) {
            int eqIndex = pair.indexOf('=');
            if (eqIndex < 0) continue;
            if (key.equals(pair.substring(0, eqIndex)) && TextUtils.isEmpty(pair.substring(eqIndex + 1))) {
                return true;
            }
        }
        return false;
    }

    private static void putHeader(Map<String, String> headers, String key, String value) {
        if (TextUtils.isEmpty(key) || TextUtils.isEmpty(value)) return;
        headers.put(key, value.trim());
    }

    private static RequestListener<Bitmap> getListener(final ImageView view, final ImageView.ScaleType scaleType, final Drawable fallback) {
        return new RequestListener<Bitmap>() {
            @Override
            public boolean onLoadFailed(@Nullable GlideException e, Object model, Target<Bitmap> target, boolean isFirstResource) {
                view.setScaleType(scaleType);
                view.setImageDrawable(fallback);
                return true;
            }

            @Override
            public boolean onResourceReady(Bitmap resource, Object model, Target<Bitmap> target, DataSource dataSource, boolean isFirstResource) {
                view.setScaleType(scaleType);
                return false;
            }
        };
    }
}
