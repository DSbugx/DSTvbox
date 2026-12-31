package com.github.tvbox.osc.ui.activity;

import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.base.BaseActivity;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.bean.VodInfo;
import com.github.tvbox.osc.cache.RoomDataManger;
import com.github.tvbox.osc.event.RefreshEvent;
import com.github.tvbox.osc.ui.adapter.HistoryAdapter;
import com.github.tvbox.osc.ui.dialog.ConfirmClearDialog;
import com.github.tvbox.osc.util.FastClickCheckUtil;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.HistoryHelper;
import com.github.tvbox.osc.util.ImgUtil;
import com.github.tvbox.osc.util.V75WatchProgressStore;
import com.orhanobut.hawk.Hawk;
import com.owen.tvrecyclerview.widget.TvRecyclerView;
import com.owen.tvrecyclerview.widget.V7GridLayoutManager;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import me.jessyan.autosize.utils.AutoSizeUtils;

/**
 * 观看历史页 — 方案 H2-A 无边界沉浸光晕影院版（适配华为智慧屏 V75 4K）
 */
public class HistoryActivity extends BaseActivity {
    private View tvDelete;
    private View tvClear;
    private TextView tvManageLabel;
    private TextView tvDelTip;
    private TextView tvHistoryCount;
    private TextView tvClock;

    private FrameLayout heroAmbientLayer;
    private ImageView ivHeroBackdrop;
    private LinearLayout heroStage;
    private ImageView ivHeroPoster;
    private TextView tvHeroTitle;
    private TextView tvHeroSource;
    private TextView tvHeroTime;
    private TextView tvHeroProgress;
    private android.widget.ProgressBar pbHeroProgress;
    private TextView btnHeroPlay;
    private TextView btnHeroSwitch;
    private TextView btnHeroRemove;

    private TextView tvSectionAll;
    private TvRecyclerView mGridView;
    private LinearLayout emptyLayout;
    private TextView tvBottomHint;

    public static HistoryAdapter historyAdapter;
    private boolean delMode = false;
    private int selectedPosition = 0;
    private String lastBoundHeroKey = null;
    private ConfirmClearDialog confirmClearDialog;

    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private final Runnable clockRunnable = new Runnable() {
        @Override
        public void run() {
            updateClock();
            clockHandler.postDelayed(this, 30_000L);
        }
    };

    @Override
    protected int getLayoutResID() {
        return R.layout.activity_history;
    }

    @Override
    protected boolean shouldRefreshAutoSize() {
        return true;
    }

    @Override
    protected void init() {
        HawkConfig.hotVodDelete = false;
        delMode = false;
        initView();
        initData();
        clockHandler.post(clockRunnable);
    }

    private void updateClock() {
        if (tvClock != null) {
            tvClock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
        }
    }

    private void toggleDelMode() {
        if (historyAdapter == null || historyAdapter.getData().isEmpty()) {
            delMode = false;
            HawkConfig.hotVodDelete = false;
            updateDelModeUi();
            return;
        }
        delMode = !delMode;
        HawkConfig.hotVodDelete = delMode;
        historyAdapter.notifyDataSetChanged();
        updateDelModeUi();
    }

    private void updateDelModeUi() {
        tvDelTip.setVisibility(delMode ? View.VISIBLE : View.GONE);
        tvManageLabel.setText(delMode ? "完成管理" : "批量管理");
        tvDelete.setSelected(delMode);
        if (delMode) {
            tvBottomHint.setText("批量删除中   ·   确定 删除选中影片   ·   返回 退出管理");
        } else {
            tvBottomHint.setText("确定 续播   ·   ▲ 操作当前影片   ·   长按 聚合换源   ·   返回 退出");
        }
    }

    private void initView() {
        EventBus.getDefault().register(this);

        tvDelete = findViewById(R.id.tvDelete);
        tvClear = findViewById(R.id.tvClear);
        tvManageLabel = findViewById(R.id.tvManageLabel);
        tvDelTip = findViewById(R.id.tvDelTip);
        tvHistoryCount = findViewById(R.id.tvHistoryCount);
        tvClock = findViewById(R.id.tvClock);

        heroAmbientLayer = findViewById(R.id.heroAmbientLayer);
        ivHeroBackdrop = findViewById(R.id.ivHeroBackdrop);
        heroStage = findViewById(R.id.heroStage);
        ivHeroPoster = findViewById(R.id.ivHeroPoster);
        tvHeroTitle = findViewById(R.id.tvHeroTitle);
        tvHeroSource = findViewById(R.id.tvHeroSource);
        tvHeroTime = findViewById(R.id.tvHeroTime);
        tvHeroProgress = findViewById(R.id.tvHeroProgress);
        pbHeroProgress = findViewById(R.id.pbHeroProgress);
        btnHeroPlay = findViewById(R.id.btnHeroPlay);
        btnHeroSwitch = findViewById(R.id.btnHeroSwitch);
        btnHeroRemove = findViewById(R.id.btnHeroRemove);

        tvSectionAll = findViewById(R.id.tvSectionAll);
        mGridView = findViewById(R.id.mGridView);
        emptyLayout = findViewById(R.id.emptyLayout);
        tvBottomHint = findViewById(R.id.tvBottomHint);

        mGridView.setHasFixedSize(true);
        mGridView.setLayoutManager(new V7GridLayoutManager(this.mContext, 6));
        historyAdapter = new HistoryAdapter();
        mGridView.setAdapter(historyAdapter);

        tvDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleDelMode();
            }
        });

        tvClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (historyAdapter.getData().isEmpty() || isFinishing() || isDestroyed()) return;
                if (confirmClearDialog != null && confirmClearDialog.isShowing()) {
                    confirmClearDialog.dismiss();
                }
                confirmClearDialog = new ConfirmClearDialog(mContext, "History");
                confirmClearDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface d) {
                        confirmClearDialog = null;
                        if (isFinishing() || isDestroyed()) return;
                        if (delMode) {
                            delMode = false;
                            HawkConfig.hotVodDelete = false;
                            updateDelModeUi();
                        }
                        syncUiStateAfterDataChange(true);
                    }
                });
                confirmClearDialog.show();
            }
        });

        // 顶栏按下键：有记录落到 Hero 主按钮，无记录保持安全
        View.OnKeyListener topBarDownListener = new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (!historyAdapter.getData().isEmpty()) {
                        btnHeroPlay.requestFocus();
                        return true;
                    }
                }
                return false;
            }
        };
        tvDelete.setOnKeyListener(topBarDownListener);
        tvClear.setOnKeyListener(topBarDownListener);

        // Hero 操作按钮按下键：精准回到刚才选中的那张海报（记忆焦点位置）
        View.OnKeyListener heroDownListener = new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    focusGridItem(selectedPosition);
                    return true;
                }
                return false;
            }
        };
        btnHeroPlay.setOnKeyListener(heroDownListener);
        btnHeroSwitch.setOnKeyListener(heroDownListener);
        btnHeroRemove.setOnKeyListener(heroDownListener);

        btnHeroPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                VodInfo current = getCurrentSelectedVod();
                if (current != null) {
                    openVodDetailOrSearch(current);
                }
            }
        });

        btnHeroSwitch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                VodInfo current = getCurrentSelectedVod();
                if (current != null) {
                    openFastSearch(current);
                }
            }
        });

        btnHeroRemove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                removeRecordAt(selectedPosition, false);
            }
        });

        // 列表顶部按上键：进入 Hero 焦点续播按钮区
        mGridView.setOnInBorderKeyEventListener(new TvRecyclerView.OnInBorderKeyEventListener() {
            @Override
            public boolean onInBorderKeyEvent(int direction, View focused) {
                if (direction == View.FOCUS_UP) {
                    if (!historyAdapter.getData().isEmpty()) {
                        btnHeroPlay.requestFocus();
                        return true;
                    } else {
                        tvDelete.requestFocus();
                        return true;
                    }
                }
                return false;
            }
        });

        mGridView.setOnItemListener(new TvRecyclerView.OnItemListener() {
            @Override
            public void onItemPreSelected(TvRecyclerView parent, View itemView, int position) {
                if (itemView == null) return;
                itemView.animate().cancel();
                itemView.animate().scaleX(1.0f).scaleY(1.0f)
                        .setDuration(120)
                        .setInterpolator(new DecelerateInterpolator(2.0f))
                        .start();
            }

            @Override
            public void onItemSelected(TvRecyclerView parent, View itemView, int position) {
                if (itemView == null) return;
                itemView.animate().cancel();
                itemView.animate().scaleX(1.04f).scaleY(1.04f)
                        .setDuration(120)
                        .setInterpolator(new DecelerateInterpolator(2.0f))
                        .start();
                if (position >= 0 && position < historyAdapter.getData().size()) {
                    selectedPosition = position;
                    bindHero(historyAdapter.getData().get(position));
                }
            }

            @Override
            public void onItemClick(TvRecyclerView parent, View itemView, int position) {
            }
        });

        historyAdapter.setOnItemClickListener(new BaseQuickAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(BaseQuickAdapter adapter, View view, int position) {
                FastClickCheckUtil.check(view);
                if (position < 0 || position >= historyAdapter.getData().size()) return;
                VodInfo vodInfo = historyAdapter.getData().get(position);
                if (vodInfo == null) return;
                if (delMode) {
                    removeRecordAt(position, true);
                } else {
                    openVodDetailOrSearch(vodInfo);
                }
            }
        });

        historyAdapter.setOnItemLongClickListener(new BaseQuickAdapter.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(BaseQuickAdapter adapter, View view, int position) {
                if (position < 0 || position >= historyAdapter.getData().size()) return true;
                VodInfo vodInfo = historyAdapter.getData().get(position);
                if (vodInfo != null) {
                    openFastSearch(vodInfo);
                }
                return true;
            }
        });
    }

    private VodInfo getCurrentSelectedVod() {
        List<VodInfo> list = historyAdapter.getData();
        if (list == null || list.isEmpty()) return null;
        if (selectedPosition < 0 || selectedPosition >= list.size()) {
            selectedPosition = 0;
        }
        return list.get(selectedPosition);
    }

    private void openVodDetailOrSearch(VodInfo vodInfo) {
        Bundle bundle = new Bundle();
        bundle.putString("id", vodInfo.id);
        bundle.putString("sourceKey", vodInfo.sourceKey);
        SourceBean sourceBean = ApiConfig.get().getSource(vodInfo.sourceKey);
        if (sourceBean != null) {
            bundle.putString("title", vodInfo.name);
            bundle.putString("picture", vodInfo.pic);
            jumpActivity(DetailActivity.class, bundle);
        } else {
            openFastSearch(vodInfo);
        }
    }

    private void openFastSearch(VodInfo vodInfo) {
        Bundle bundle = new Bundle();
        bundle.putString("title", vodInfo.name);
        if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
            jumpActivity(FastSearchActivity.class, bundle);
        } else {
            jumpActivity(SearchActivity.class, bundle);
        }
    }

    private void removeRecordAt(int position, boolean keepFocusInGrid) {
        List<VodInfo> list = historyAdapter.getData();
        if (list == null || position < 0 || position >= list.size()) return;
        VodInfo target = list.get(position);
        historyAdapter.remove(position);
        if (target != null) {
            RoomDataManger.deleteVodRecord(target.sourceKey, target);
        }
        int newSize = historyAdapter.getData().size();
        if (newSize == 0) {
            selectedPosition = 0;
            if (delMode) {
                delMode = false;
                HawkConfig.hotVodDelete = false;
                updateDelModeUi();
            }
            syncUiStateAfterDataChange(true);
            return;
        }
        if (position >= newSize) {
            selectedPosition = newSize - 1;
        } else {
            selectedPosition = position;
        }
        lastBoundHeroKey = null;
        syncUiStateAfterDataChange(false);
        if (keepFocusInGrid) {
            focusGridItem(selectedPosition);
        } else {
            btnHeroPlay.requestFocus();
        }
    }

    private void focusGridItem(final int targetPos) {
        List<VodInfo> list = historyAdapter.getData();
        if (list == null || list.isEmpty()) return;
        final int safePos = Math.max(0, Math.min(targetPos, list.size() - 1));
        selectedPosition = safePos;
        mGridView.post(new Runnable() {
            @Override
            public void run() {
                RecyclerView.ViewHolder vh = mGridView.findViewHolderForAdapterPosition(safePos);
                if (vh != null && vh.itemView != null) {
                    vh.itemView.requestFocus();
                } else {
                    mGridView.setSelection(safePos);
                    mGridView.requestFocus();
                }
            }
        });
    }

    private void bindHero(VodInfo vodInfo) {
        if (vodInfo == null) return;
        String key = (vodInfo.sourceKey != null ? vodInfo.sourceKey : "") + "|" + (vodInfo.id != null ? vodInfo.id : vodInfo.name);
        if (key.equals(lastBoundHeroKey)) return;
        lastBoundHeroKey = key;

        tvHeroTitle.setText(HistoryAdapter.cleanTitle(vodInfo.name));

        String sourceName = HistoryAdapter.formatSourceName(vodInfo.sourceKey);
        if (TextUtils.isEmpty(sourceName)) {
            tvHeroSource.setVisibility(View.GONE);
        } else {
            tvHeroSource.setVisibility(View.VISIBLE);
            tvHeroSource.setText(sourceName);
        }

        String timeText = HistoryAdapter.formatRelativeTime(vodInfo.updateTime, true);
        if (TextUtils.isEmpty(timeText)) {
            tvHeroTime.setVisibility(View.GONE);
        } else {
            tvHeroTime.setVisibility(View.VISIBLE);
            tvHeroTime.setText("上次观看 · " + timeText);
        }

        V75WatchProgressStore.ProgressInfo wp = V75WatchProgressStore.get(vodInfo.sourceKey, vodInfo.id);
        String cleanedNote = HistoryAdapter.cleanPlayNote(vodInfo.playNote);
        if (wp != null) {
            String epLabel = !TextUtils.isEmpty(wp.episodeName) ? wp.episodeName : cleanedNote;
            String prefix = !TextUtils.isEmpty(epLabel) ? ("已播放 " + epLabel + " ·") : "已播放";
            tvHeroProgress.setText(wp.formatSummary(prefix));
            if (pbHeroProgress != null) {
                pbHeroProgress.setProgress(wp.durationMs > 0 ? wp.getProgressPermille() : 180);
            }
        } else if (!TextUtils.isEmpty(cleanedNote)) {
            tvHeroProgress.setText("上次看到 · " + cleanedNote);
            if (pbHeroProgress != null) pbHeroProgress.setProgress(0);
        } else if (!TextUtils.isEmpty(vodInfo.playNote)) {
            tvHeroProgress.setText("上次看到 · " + vodInfo.playNote.trim());
            if (pbHeroProgress != null) pbHeroProgress.setProgress(0);
        } else {
            tvHeroProgress.setText("上次观看记录已就绪，点击即可续播");
            if (pbHeroProgress != null) pbHeroProgress.setProgress(0);
        }

        ivHeroPoster.setAlpha(0.75f);
        ivHeroPoster.animate().alpha(1.0f).setDuration(180).start();
        if (heroAmbientLayer != null) heroAmbientLayer.setVisibility(View.GONE);

        if (!TextUtils.isEmpty(vodInfo.pic)) {
            ImgUtil.load(
                    vodInfo.pic,
                    ivHeroPoster,
                    AutoSizeUtils.mm2px(mContext, 12),
                    AutoSizeUtils.mm2px(mContext, ImgUtil.defaultWidth),
                    AutoSizeUtils.mm2px(mContext, ImgUtil.defaultHeight),
                    vodInfo.name
            );
        } else {
            ivHeroPoster.setImageDrawable(ImgUtil.createTextDrawable(vodInfo.name));
        }
    }

    private void syncUiStateAfterDataChange(boolean requestDefaultFocus) {
        List<VodInfo> list = historyAdapter.getData();
        int count = list != null ? list.size() : 0;
        tvHistoryCount.setText("共 " + count + " 部");

        if (count == 0) {
            heroAmbientLayer.setVisibility(View.GONE);
            heroStage.setVisibility(View.GONE);
            tvSectionAll.setVisibility(View.GONE);
            mGridView.setVisibility(View.GONE);
            emptyLayout.setVisibility(View.VISIBLE);
            tvBottomHint.setText("返回 退出历史记录");
            if (requestDefaultFocus) {
                tvDelete.requestFocus();
            }
        } else {
            heroAmbientLayer.setVisibility(View.GONE);
            heroStage.setVisibility(View.VISIBLE);
            tvSectionAll.setVisibility(View.VISIBLE);
            mGridView.setVisibility(View.VISIBLE);
            emptyLayout.setVisibility(View.GONE);
            updateDelModeUi();
            if (selectedPosition < 0 || selectedPosition >= count) {
                selectedPosition = 0;
            }
            bindHero(list.get(selectedPosition));
            if (requestDefaultFocus) {
                focusGridItem(selectedPosition);
            }
        }
    }

    private void initData() {
        int historyLimit = HistoryHelper.getHisNum(Hawk.get(HawkConfig.HISTORY_NUM, 0));
        List<VodInfo> allVodRecord = RoomDataManger.getAllVodRecord(historyLimit);
        List<VodInfo> vodInfoList = new ArrayList<>();
        if (allVodRecord != null) {
            for (VodInfo vodInfo : allVodRecord) {
                if (vodInfo.playNote != null && !vodInfo.playNote.isEmpty()) {
                    vodInfo.note = "上次看到" + vodInfo.playNote;
                }
                vodInfoList.add(vodInfo);
            }
        }
        lastBoundHeroKey = null;
        selectedPosition = 0;
        historyAdapter.setNewData(vodInfoList);
        syncUiStateAfterDataChange(true);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void refresh(RefreshEvent event) {
        if (event.type == RefreshEvent.TYPE_HISTORY_REFRESH) {
            initData();
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null && event.getAction() == KeyEvent.ACTION_DOWN
                && event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP
                && mGridView != null && btnHeroPlay != null && mGridView.hasFocus()) {
            View focused = getCurrentFocus();
            if (focused != null) {
                int pos = mGridView.getChildAdapterPosition(focused);
                if (pos == androidx.recyclerview.widget.RecyclerView.NO_POSITION) {
                    View itemView = mGridView.findContainingItemView(focused);
                    if (itemView != null) {
                        pos = mGridView.getChildAdapterPosition(itemView);
                    }
                }
                int spanCount = 6;
                if (mGridView.getLayoutManager() instanceof androidx.recyclerview.widget.GridLayoutManager) {
                    spanCount = ((androidx.recyclerview.widget.GridLayoutManager) mGridView.getLayoutManager()).getSpanCount();
                }
                if (pos >= 0 && pos < spanCount) {
                    btnHeroPlay.requestFocus();
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDestroy() {
        if (confirmClearDialog != null) {
            try {
                if (confirmClearDialog.isShowing()) {
                    confirmClearDialog.dismiss();
                }
            } catch (Exception ignored) {
            }
            confirmClearDialog = null;
        }
        clockHandler.removeCallbacksAndMessages(null);
        HawkConfig.hotVodDelete = false;
        delMode = false;
        EventBus.getDefault().unregister(this);
        if (historyAdapter != null && mGridView != null && mGridView.getAdapter() == historyAdapter) {
            historyAdapter = null;
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (delMode) {
            toggleDelMode();
            return;
        }
        super.onBackPressed();
    }
}
