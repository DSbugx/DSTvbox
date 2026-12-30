package com.github.tvbox.osc.ui.adapter;

import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;

import androidx.core.view.ViewCompat;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.bean.Movie;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.util.ImgUtil;

import java.util.ArrayList;

import me.jessyan.autosize.utils.AutoSizeUtils;

public class FastSearchAdapter extends BaseQuickAdapter<Movie.Video, BaseViewHolder> {
    private static final String TAG = "FastSearchAdapter";
    private int thumbWidthPx = 0;
    private int thumbHeightPx = 0;

    public FastSearchAdapter() {
        super(R.layout.item_fast_search_v75, new ArrayList<>());
    }

    private void ensureThumbSize() {
        if (thumbWidthPx <= 0 || thumbHeightPx <= 0) {
            if (mContext != null) {
                thumbWidthPx = AutoSizeUtils.mm2px(mContext, 180);
                thumbHeightPx = AutoSizeUtils.mm2px(mContext, 256);
            } else {
                thumbWidthPx = 180;
                thumbHeightPx = 256;
            }
        }
    }

    @Override
    protected void convert(BaseViewHolder helper, Movie.Video item) {
        if (helper.itemView != null && !helper.itemView.isFocused()) {
            helper.itemView.animate().cancel();
            helper.itemView.setScaleX(1.0f);
            helper.itemView.setScaleY(1.0f);
            ViewCompat.setTranslationZ(helper.itemView, 0f);
        }
        helper.setText(R.id.tvName, item.name != null ? item.name.trim() : "");
        SourceBean source = ApiConfig.get().getSource(item.sourceKey);
        String siteName = source != null ? source.getName() : "";
        helper.setVisible(R.id.tvSite, !TextUtils.isEmpty(siteName));
        if (!TextUtils.isEmpty(siteName)) {
            helper.setText(R.id.tvSite, siteName);
        }
        boolean hasNote = item.note != null && !item.note.trim().isEmpty();
        helper.setGone(R.id.tvNote, hasNote);
        if (hasNote) {
            helper.setText(R.id.tvNote, item.note.trim());
        }
        ImageView ivThumb = helper.getView(R.id.ivThumb);
        if (!TextUtils.isEmpty(item.pic)) {
            ensureThumbSize();
            ImgUtil.load(
                    item.pic,
                    ivThumb,
                    0,
                    thumbWidthPx,
                    thumbHeightPx,
                    item.name
            );
        } else {
            Log.d(TAG, "empty image for item: " + item.name);
            ivThumb.setImageDrawable(ImgUtil.createTextDrawable(item.name));
        }
    }
}