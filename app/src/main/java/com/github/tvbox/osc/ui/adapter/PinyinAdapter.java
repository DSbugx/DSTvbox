package com.github.tvbox.osc.ui.adapter;

import android.graphics.Color;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.chad.library.adapter.base.BaseViewHolder;
import com.github.tvbox.osc.R;

import java.util.ArrayList;
import java.util.Locale;

public class PinyinAdapter extends BaseQuickAdapter<String, BaseViewHolder> {
    private boolean suggestionMode = false;

    public PinyinAdapter() {
        super(R.layout.item_search_word_v75, new ArrayList<>());
    }

    public void setSuggestionMode(boolean suggestionMode) {
        this.suggestionMode = suggestionMode;
    }

    @Override
    protected void convert(BaseViewHolder helper, String item) {
        LinearLayout llCard = helper.getView(R.id.llWordCard);
        TextView tvRank = helper.getView(R.id.tvRank);
        ImageView ivSuggestIcon = helper.getView(R.id.ivSuggestIcon);
        helper.setText(R.id.tvSearchWord, item);

        int pos = helper.getAdapterPosition();
        if (suggestionMode) {
            tvRank.setVisibility(View.GONE);
            ivSuggestIcon.setVisibility(View.VISIBLE);
            llCard.setBackgroundResource(R.drawable.shape_v75_word_card);
        } else {
            ivSuggestIcon.setVisibility(View.GONE);
            tvRank.setVisibility(View.VISIBLE);
            int rank = Math.max(1, pos + 1);
            tvRank.setText(String.format(Locale.US, "%02d", rank));
            if (rank <= 3) {
                tvRank.setTextColor(Color.parseColor("#FBBF24"));
                llCard.setBackgroundResource(R.drawable.shape_v75_word_card_top3);
            } else {
                tvRank.setTextColor(Color.parseColor("#94A3B8"));
                llCard.setBackgroundResource(R.drawable.shape_v75_word_card);
            }
        }
    }
}