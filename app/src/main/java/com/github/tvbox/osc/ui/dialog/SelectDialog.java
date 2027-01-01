package com.github.tvbox.osc.ui.dialog;

import android.content.Context;
import android.os.Bundle;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter;
import android.view.View;
import android.view.ViewGroup;
import com.owen.tvrecyclerview.widget.GridLayoutManager;
import com.owen.tvrecyclerview.widget.TvRecyclerView;
import com.owen.tvrecyclerview.widget.V7GridLayoutManager;
import com.owen.tvrecyclerview.widget.V7LinearLayoutManager;
import me.jessyan.autosize.utils.AutoSizeUtils;

import org.jetbrains.annotations.NotNull;

import java.util.List;

public class SelectDialog<T> extends BaseDialog {
    private int itemLayoutResId = R.layout.item_dialog_select;
    private boolean zeroDim = false;

    public SelectDialog(@NonNull @NotNull Context context) {
        super(context);
        setContentView(R.layout.dialog_select);
    }

    public SelectDialog(@NonNull @NotNull Context context, int resId) {
        super(context);
        setContentView(resId);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    public void setTip(String tip) {
        ((TextView) findViewById(R.id.title)).setText(tip);
    }

    public void setZeroDim(boolean zeroDim) {
        this.zeroDim = zeroDim;
    }

    /**
     * 方案 A：首页数据源精致双列微卡片抽屉（固定 2 列、约 60% 宽、右上角源计数、独立底栏防截断）
     */
    public void configureTwoColumnSiteDrawer(int totalCount) {
        this.itemLayoutResId = R.layout.item_dialog_site_card;
        View root = findViewById(R.id.cl_root);
        if (root != null) {
            ViewGroup.LayoutParams lp = root.getLayoutParams();
            if (lp != null) {
                lp.width = AutoSizeUtils.mm2px(getContext(), 580);
                root.setLayoutParams(lp);
            }
        }
        TvRecyclerView tvRecyclerView = findViewById(R.id.list);
        if (tvRecyclerView != null) {
            RecyclerView.LayoutManager lm = tvRecyclerView.getLayoutManager();
            if (!(lm instanceof V7GridLayoutManager) || ((V7GridLayoutManager) lm).getSpanCount() != 2) {
                tvRecyclerView.setLayoutManager(new V7GridLayoutManager(getContext(), 2));
            }
        }
        TextView tvCount = findViewById(R.id.tvSelectCount);
        if (tvCount != null) {
            if (totalCount > 0) {
                tvCount.setVisibility(View.VISIBLE);
                tvCount.setText("共 " + totalCount + " 源");
            } else {
                tvCount.setVisibility(View.GONE);
            }
        }
        TextView tvHint = findViewById(R.id.tvSelectHint);
        if (tvHint != null) {
            tvHint.setText("确定 切换数据源   ·   返回 关闭");
        }
    }

    public void setAdapter(SelectDialogAdapter.SelectDialogInterface<T> sourceBeanSelectDialogInterface,
                           DiffUtil.ItemCallback<T> sourceBeanItemCallback,
                           List<T> data, int select) {
        final int selectIdx = select;
        SelectDialogAdapter<T> adapter = new SelectDialogAdapter<>(sourceBeanSelectDialogInterface, sourceBeanItemCallback, itemLayoutResId);
        adapter.setData(data, select);
        TvRecyclerView tvRecyclerView = findViewById(R.id.list);
        if (tvRecyclerView.getLayoutManager() == null) {
            tvRecyclerView.setLayoutManager(new V7LinearLayoutManager(getContext()));
        }
        tvRecyclerView.setAdapter(adapter);
        tvRecyclerView.setSelectedPosition(select);
        if (select<10){
            tvRecyclerView.setSelection(select);
        }
        tvRecyclerView.post(new Runnable() {
            @Override
            public void run() {
                if (selectIdx >= 10) {
                    tvRecyclerView.smoothScrollToPosition(selectIdx);
                    tvRecyclerView.setSelectionWithSmooth(selectIdx);
                }
            }
        });
    }


    @Override
    public void show() {
        super.show();
        if (!isShowing()) return;
        android.view.Window window = getWindow();
        if (window != null) {
            if (zeroDim) {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                android.view.WindowManager.LayoutParams lp = window.getAttributes();
                lp.dimAmount = 0f;
                window.setAttributes(lp);
                window.setWindowAnimations(0);
            }
            window.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.MATCH_PARENT);
        }
        final android.view.View focusView = findViewById(R.id.list);
        if (focusView != null) {
            focusView.post(new Runnable() {
                @Override
                public void run() {
                    if (isShowing()) {
                        focusView.requestFocus();
                    }
                }
            });
        }
    }
}
