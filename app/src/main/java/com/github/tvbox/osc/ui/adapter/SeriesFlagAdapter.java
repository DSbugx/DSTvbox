package com.github.tvbox.osc.ui.adapter;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.View;
import android.widget.TextView;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.bean.VodInfo;

import java.util.ArrayList;

/**
 * @author pj567
 * @date :2020/12/22
 * @description:
 */
public class SeriesFlagAdapter extends BaseQuickAdapter<VodInfo.VodSeriesFlag, BaseViewHolder> {
    public SeriesFlagAdapter() {
        super(R.layout.item_series_flag, new ArrayList<>());
    }

    @Override
    protected void convert(BaseViewHolder helper, VodInfo.VodSeriesFlag item) {
        TextView tvSeries = helper.getView(R.id.tvSeriesFlag);
        View select = helper.getView(R.id.tvSeriesFlagSelect);
        if (item.selected) {
            select.setVisibility(View.VISIBLE);
            tvSeries.setTextColor(0xFF38BDF8);
            tvSeries.setTypeface(null, Typeface.BOLD);
        } else {
            select.setVisibility(View.GONE);
            tvSeries.setTextColor(0xFFCBD5E1);
            tvSeries.setTypeface(null, Typeface.NORMAL);
        }
        helper.setText(R.id.tvSeriesFlag, item.name);
        Activity hostActivity = (helper.itemView.getContext() instanceof Activity) ? (Activity) helper.itemView.getContext() : null;
        View mSeriesGroupTv = hostActivity != null ? hostActivity.findViewById(R.id.mSeriesGroupTv) : null;
        View mGridViewQuality = hostActivity != null ? hostActivity.findViewById(R.id.mGridViewQuality) : null;
        helper.itemView.setNextFocusUpId(R.id.tvPlay);
        if (mGridViewQuality != null && mGridViewQuality.getVisibility() == View.VISIBLE) {
            helper.itemView.setNextFocusDownId(R.id.mGridViewQuality);
        } else {
            helper.itemView.setNextFocusDownId(R.id.mGridView);
        }
        if (helper.getLayoutPosition() == getData().size() - 1) {
            if (mSeriesGroupTv != null && mSeriesGroupTv.getVisibility() == View.VISIBLE) {
                helper.itemView.setNextFocusRightId(R.id.mSeriesSortTv);
            } else {
                helper.itemView.setId(View.generateViewId());
                helper.itemView.setNextFocusRightId(helper.itemView.getId());
            }
        } else {
            helper.itemView.setNextFocusRightId(View.NO_ID);
        }
    }
}