package com.github.tvbox.osc.ui.adapter;

import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.widget.TextView;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.bean.VodInfo;
import com.owen.tvrecyclerview.widget.V7GridLayoutManager;

import java.util.ArrayList;

/**
 * @author pj567
 * @date :2020/12/22
 * @description:
 */
public class SeriesAdapter extends BaseQuickAdapter<VodInfo.VodSeries, BaseViewHolder> {
    private V7GridLayoutManager mGridLayoutManager;
    public SeriesAdapter(V7GridLayoutManager gridLayoutManager) {
        super(R.layout.item_series, new ArrayList<>());
        this.mGridLayoutManager = gridLayoutManager;
    }

    @Override
    protected void convert(BaseViewHolder helper, VodInfo.VodSeries item) {
        TextView tvSeries = helper.getView(R.id.tvSeries);
        helper.itemView.setSelected(item.selected);
        if (item.selected) {
            tvSeries.setTextColor(Color.parseColor("#7DD3FC"));
        } else {
            tvSeries.setTextColor(Color.parseColor("#F1F5F9"));
        }
        helper.setText(R.id.tvSeries, item.name);

        int spanCount = mGridLayoutManager.getSpanCount();
        int position = helper.getLayoutPosition();
        if (position < spanCount) {
            View mGridViewQuality = ((Activity) helper.itemView.getContext()).findViewById(R.id.mGridViewQuality);
            View mSeriesGroupTv = ((Activity) helper.itemView.getContext()).findViewById(R.id.mSeriesGroupTv);
            if (mGridViewQuality != null && mGridViewQuality.getVisibility() == View.VISIBLE) {
                helper.itemView.setNextFocusUpId(R.id.mGridViewQuality);
            } else if (getData().size() > 1 && mSeriesGroupTv != null && mSeriesGroupTv.getVisibility() == View.VISIBLE && position >= spanCount / 2) {
                helper.itemView.setNextFocusUpId(R.id.mSeriesSortTv);
            } else {
                helper.itemView.setNextFocusUpId(R.id.mGridViewFlag);
            }
        } else {
            helper.itemView.setNextFocusUpId(View.NO_ID);
        }
    }
}
