package com.github.tvbox.osc.ui.adapter;

import android.text.TextUtils;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.bean.VodInfo;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.ImgUtil;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

import me.jessyan.autosize.utils.AutoSizeUtils;

public class HistoryAdapter extends BaseQuickAdapter<VodInfo, BaseViewHolder> {

    public HistoryAdapter() {
        super(R.layout.item_history_v75, new ArrayList<>());
    }

    @Override
    protected void convert(BaseViewHolder helper, VodInfo item) {
        FrameLayout tvDel = helper.getView(R.id.delFrameLayout);
        tvDel.setVisibility(HawkConfig.hotVodDelete ? View.VISIBLE : View.GONE);

        TextView tvSourceTag = helper.getView(R.id.tvSourceTag);
        String sourceLabel = formatSourceName(item.sourceKey);
        if (TextUtils.isEmpty(sourceLabel)) {
            tvSourceTag.setVisibility(View.GONE);
        } else {
            tvSourceTag.setVisibility(View.VISIBLE);
            tvSourceTag.setText(sourceLabel);
        }

        helper.setText(R.id.tvName, cleanTitle(item.name));

        TextView tvSubInfo = helper.getView(R.id.tvSubInfo);
        String subText = buildCompactSubInfo(item);
        if (TextUtils.isEmpty(subText)) {
            tvSubInfo.setVisibility(View.GONE);
        } else {
            tvSubInfo.setVisibility(View.VISIBLE);
            tvSubInfo.setText(subText);
        }

        ImageView ivThumb = helper.getView(R.id.ivThumb);
        if (!TextUtils.isEmpty(item.pic)) {
            ImgUtil.load(
                    item.pic,
                    ivThumb,
                    AutoSizeUtils.mm2px(mContext, 8),
                    AutoSizeUtils.mm2px(mContext, ImgUtil.defaultWidth),
                    AutoSizeUtils.mm2px(mContext, ImgUtil.defaultHeight),
                    item.name
            );
        } else {
            ivThumb.setImageDrawable(ImgUtil.createTextDrawable(item.name));
        }
    }

    public static String formatSourceName(String sourceKey) {
        if (TextUtils.isEmpty(sourceKey)) return "";
        SourceBean bean = ApiConfig.get().getSource(sourceKey);
        String raw = bean != null ? bean.getName() : "";
        if (TextUtils.isEmpty(raw)) return "聚合";
        // Strip leading emoji/ornamental separators like "👽┆玩偶┆4K" -> "玩偶 4K"
        String cleaned = raw.replace("┆", " ").replace("|", " ").trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cleaned.length(); i++) {
            char c = cleaned.charAt(i);
            int type = Character.getType(c);
            if (type == Character.SURROGATE || type == Character.OTHER_SYMBOL) {
                continue;
            }
            sb.append(c);
        }
        String result = sb.toString().replaceAll("\\s+", " ").trim();
        return TextUtils.isEmpty(result) ? raw.trim() : result;
    }

    public static String cleanTitle(String rawTitle) {
        if (TextUtils.isEmpty(rawTitle)) return "";
        return rawTitle.trim();
    }

    public static String cleanPlayNote(String playNote) {
        if (TextUtils.isEmpty(playNote)) return "";
        String s = playNote.trim();
        // Remove noisy file-size prefixes like "[11.61GB]" or "[35.40GB] "
        s = s.replaceAll("\\[\\s*\\d+(?:\\.\\d+)?\\s*[GMKTBgmktb]+\\s*\\]", "").trim();
        // Remove leading punctuation/separators left after stripping size tags
        s = s.replaceAll("^[\\s\\-_·|｜/]+", "").trim();
        return s;
    }

    public static String formatRelativeTime(long timestampMs, boolean includeClock) {
        if (timestampMs <= 0L) return "";
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.setTimeInMillis(timestampMs);

        int nowYear = now.get(Calendar.YEAR);
        int targetYear = target.get(Calendar.YEAR);
        int nowDay = now.get(Calendar.DAY_OF_YEAR);
        int targetDay = target.get(Calendar.DAY_OF_YEAR);

        String clock = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(timestampMs));
        if (nowYear == targetYear && nowDay == targetDay) {
            return includeClock ? ("今天 " + clock) : "今天";
        }
        Calendar yesterday = Calendar.getInstance();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);
        if (yesterday.get(Calendar.YEAR) == targetYear
                && yesterday.get(Calendar.DAY_OF_YEAR) == targetDay) {
            return includeClock ? ("昨天 " + clock) : "昨天";
        }
        long diffDays = (now.getTimeInMillis() - timestampMs) / (24L * 3600L * 1000L);
        if (diffDays >= 2 && diffDays <= 7) {
            return diffDays + "天前";
        }
        return new SimpleDateFormat("MM-dd", Locale.getDefault()).format(new Date(timestampMs));
    }

    private static String buildCompactSubInfo(VodInfo item) {
        String note = cleanPlayNote(item.playNote);
        String time = formatRelativeTime(item.updateTime, false);
        if (!TextUtils.isEmpty(note) && !TextUtils.isEmpty(time)) {
            return note + " · " + time;
        } else if (!TextUtils.isEmpty(note)) {
            return note;
        } else if (!TextUtils.isEmpty(time)) {
            return time;
        }
        return "";
    }
}