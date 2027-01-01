package com.github.tvbox.osc.ui.adapter;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tvbox.osc.R;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class FastListAdapter extends BaseQuickAdapter<String, BaseViewHolder> {
    private static final String ALL_NAME = "\u5168\u90e8";
    private String selectedName = ALL_NAME;
    private int totalCount = 0;
    private final Map<String, Integer> siteCounts = new HashMap<>();

    public FastListAdapter() {
        super(R.layout.item_fast_site_v75, new ArrayList<>());
    }

    @Override
    protected void convert(BaseViewHolder helper, String item) {
        View row = helper.getView(R.id.llSiteRow);
        View activeBar = helper.getView(R.id.vActiveBar);
        TextView textView = helper.getView(R.id.tvSearchWord);
        TextView countView = helper.getView(R.id.tvSiteCount);

        // 完整保留原始站源名称
        textView.setText(item);
        int count = getCountForName(item);
        countView.setText(String.valueOf(count));
        updateRowState(row, activeBar, textView, countView, item);
    }

    private int getCountForName(String name) {
        if (TextUtils.equals(name, ALL_NAME)) {
            return totalCount;
        }
        Integer c = siteCounts.get(name);
        return c != null ? c : 0;
    }

    public void setSelectedName(String selectedName) {
        this.selectedName = TextUtils.isEmpty(selectedName) ? ALL_NAME : selectedName;
    }

    public String getSelectedName() {
        return selectedName;
    }

    public int getSelectedPositionIndex() {
        for (int i = 0; i < getData().size(); i++) {
            if (TextUtils.equals(getData().get(i), selectedName)) {
                return i;
            }
        }
        return 0;
    }

    public void updateCounts(int total, Map<String, Integer> counts, ViewGroup parent) {
        this.totalCount = Math.max(0, total);
        this.siteCounts.clear();
        if (counts != null) {
            this.siteCounts.putAll(counts);
        }
        refreshVisibleSelection(parent);
    }

    public void refreshVisibleSelection(ViewGroup parent) {
        if (parent == null) return;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            TextView tvName = child.findViewById(R.id.tvSearchWord);
            TextView tvCount = child.findViewById(R.id.tvSiteCount);
            View activeBar = child.findViewById(R.id.vActiveBar);
            if (tvName != null && tvCount != null && activeBar != null) {
                String name = tvName.getText().toString();
                tvCount.setText(String.valueOf(getCountForName(name)));
                updateRowState(child, activeBar, tvName, tvCount, name);
            }
        }
    }

    private void updateRowState(View row, View activeBar, TextView textView, TextView countView, String item) {
        boolean selected = TextUtils.equals(item, selectedName);
        row.setSelected(selected);
        countView.setSelected(selected);
        activeBar.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        textView.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        textView.setTextColor(selected ? Color.WHITE : Color.parseColor("#CBD5E1"));
        countView.setTextColor(selected ? Color.parseColor("#07101F") : Color.parseColor("#CBD5E1"));
    }
}
