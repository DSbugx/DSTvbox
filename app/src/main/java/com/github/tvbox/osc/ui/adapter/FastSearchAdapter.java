package com.github.tvbox.osc.ui.adapter;

import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;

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

    public FastSearchAdapter() {
        super(R.layout.item_fast_search_v75, new ArrayList<>());
    }

    @Override
    protected void convert(BaseViewHolder helper, Movie.Video item) {
        helper.setText(R.id.tvName, item.name != null ? item.name.trim() : "");
        SourceBean source = ApiConfig.get().getSource(item.sourceKey);
        String siteName = source != null ? source.getName() : "";
        helper.setVisible(R.id.tvSite, !TextUtils.isEmpty(siteName));
        if (!TextUtils.isEmpty(siteName)) {
            helper.setText(R.id.tvSite, siteName);
        }
        boolean hasNote = item.note != null && !item.note.trim().isEmpty();
        helper.setVisible(R.id.tvNote, hasNote);
        if (hasNote) {
            helper.setText(R.id.tvNote, item.note.trim());
        }
        ImageView ivThumb = helper.getView(R.id.ivThumb);
        if (!TextUtils.isEmpty(item.pic)) {
            ImgUtil.load(
                    item.pic,
                    ivThumb,
                    AutoSizeUtils.mm2px(mContext, 8),
                    AutoSizeUtils.mm2px(mContext, 180),
                    AutoSizeUtils.mm2px(mContext, 256),
                    item.name
            );
        } else {
            Log.d(TAG, "empty image for item: " + item.name);
            ivThumb.setImageDrawable(ImgUtil.createTextDrawable(item.name));
        }
    }
}