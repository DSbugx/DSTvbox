package com.github.tvbox.osc.ui.adapter;

import android.text.TextUtils;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.cache.VodCollect;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.ImgUtil;

import java.util.ArrayList;

import me.jessyan.autosize.utils.AutoSizeUtils;

public class CollectAdapter extends BaseQuickAdapter<VodCollect, BaseViewHolder> {

    public CollectAdapter() {
        super(R.layout.item_history_v75, new ArrayList<>());
    }

    @Override
    protected void convert(BaseViewHolder helper, VodCollect item) {
        FrameLayout tvDel = helper.getView(R.id.delFrameLayout);
        tvDel.setVisibility(HawkConfig.hotVodDelete ? View.VISIBLE : View.GONE);

        TextView tvSourceTag = helper.getView(R.id.tvSourceTag);
        String sourceLabel = HistoryAdapter.formatSourceName(item.sourceKey);
        if (TextUtils.isEmpty(sourceLabel)) {
            tvSourceTag.setVisibility(View.GONE);
        } else {
            tvSourceTag.setVisibility(View.VISIBLE);
            tvSourceTag.setText(sourceLabel);
        }

        helper.setText(R.id.tvName, HistoryAdapter.cleanTitle(item.name));

        TextView tvSubInfo = helper.getView(R.id.tvSubInfo);
        String timeText = HistoryAdapter.formatRelativeTime(item.updateTime, false);
        if (TextUtils.isEmpty(timeText)) {
            tvSubInfo.setVisibility(View.GONE);
        } else {
            tvSubInfo.setVisibility(View.VISIBLE);
            tvSubInfo.setText(timeText + " 收藏");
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
}