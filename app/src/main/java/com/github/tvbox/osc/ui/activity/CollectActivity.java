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
import com.github.tvbox.osc.cache.RoomDataManger;
import com.github.tvbox.osc.cache.VodCollect;
import com.github.tvbox.osc.event.RefreshEvent;
import com.github.tvbox.osc.ui.adapter.CollectAdapter;
import com.github.tvbox.osc.ui.adapter.HistoryAdapter;
import com.github.tvbox.osc.ui.dialog.ConfirmClearDialog;
import com.github.tvbox.osc.util.FastClickCheckUtil;
import com.github.tvbox.osc.util.HawkConfig;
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
 * 我的收藏页 — 方案 C1 无边界沉浸展台版（与主页 A1 / 历史页 H2-A 完全统一）
 */
public class CollectActivity extends BaseActivity {
    private View tvDelete;
    private View tvClear;
    private TextView tvManageLabel;
    private TextView tvDelTip;
    private TextView tvCollectCount;
    private TextView tvClock;

    private FrameLayout heroAmbientLayer;
    private ImageView ivHeroBackdrop;
    private LinearLayout heroStage;
    private ImageView ivHeroPoster;
    private TextView tvHeroTitle;
    private TextView tvHeroSource;
    private TextView tvHeroTime;
    private TextView tvHeroSubtitle;
    private android.widget.ProgressBar pbHeroProgress;
    private TextView btnHeroPlay;
    private TextView btnHeroSwitch;
    private TextView btnHeroRemove;

    private TextView tvSectionAll;
    private TvRecyclerView mGridView;
    private LinearLayout emptyLayout;
    private TextView btnEmptyBack;
    private TextView tvBottomHint;

    public static CollectAdapter collectAdapter;
    private boolean delMode = false;
    private int selectedPosition = 0;
    private String lastBoundHeroKey = null;
    private boolean hasResumedOnce = false;
    private ConfirmClearDialog confirmClearDialog = null;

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
        return R.layout.activity_collect;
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
        if (collectAdapter == null || collectAdapter.getData().isEmpty()) {
            delMode = false;
            HawkConfig.hotVodDelete = false;
            updateDelModeUi();
            return;
        }
        delMode = !delMode;
        HawkConfig.hotVodDelete = delMode;
        collectAdapter.notifyDataSetChanged();
        updateDelModeUi();
    }

    private void updateDelModeUi() {
        tvDelTip.setVisibility(delMode ? View.VISIBLE : View.GONE);
        tvManageLabel.setText(delMode ? "完成管理" : "批量管理");
        tvDelete.setSelected(delMode);
        if (delMode) {
            tvBottomHint.setText("批量管理中   ·   确定 取消收藏选中影片   ·   返回 退出管理");
        } else {
            tvBottomHint.setText("确定 观看   ·   ▲ 操作当前影片   ·   长按 聚合换源   ·   返回 退出");
        }
    }

    private void initView() {
        EventBus.getDefault().register(this);

        tvDelete = findViewById(R.id.tvDelete);
        tvClear = findViewById(R.id.tvClear);
        tvManageLabel = findViewById(R.id.tvManageLabel);
        tvDelTip = findViewById(R.id.tvDelTip);
        tvCollectCount = findViewById(R.id.tvCollectCount);
        tvClock = findViewById(R.id.tvClock);

        heroAmbientLayer = findViewById(R.id.heroAmbientLayer);
        ivHeroBackdrop = findViewById(R.id.ivHeroBackdrop);
        heroStage = findViewById(R.id.heroStage);
        ivHeroPoster = findViewById(R.id.ivHeroPoster);
        tvHeroTitle = findViewById(R.id.tvHeroTitle);
        tvHeroSource = findViewById(R.id.tvHeroSource);
        tvHeroTime = findViewById(R.id.tvHeroTime);
        tvHeroSubtitle = findViewById(R.id.tvHeroSubtitle);
        pbHeroProgress = findViewById(R.id.pbHeroProgress);
        btnHeroPlay = findViewById(R.id.btnHeroPlay);
        btnHeroSwitch = findViewById(R.id.btnHeroSwitch);
        btnHeroRemove = findViewById(R.id.btnHeroRemove);

        tvSectionAll = findViewById(R.id.tvSectionAll);
        mGridView = findViewById(R.id.mGridView);
        emptyLayout = findViewById(R.id.emptyLayout);
        btnEmptyBack = findViewById(R.id.btnEmptyBack);
        tvBottomHint = findViewById(R.id.tvBottomHint);

        mGridView.setHasFixedSize(true);
        mGridView.setLayoutManager(new V7GridLayoutManager(this.mContext, 6));
        collectAdapter = new CollectAdapter();
        mGridView.setAdapter(collectAdapter);

        tvDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleDelMode();
            }
        });

        tvClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (collectAdapter.getData().isEmpty() || isFinishing() || isDestroyed()) return;
                if (confirmClearDialog != null && confirmClearDialog.isShowing()) {
                    confirmClearDialog.dismiss();
                }
                confirmClearDialog = new ConfirmClearDialog(mContext, "Collect");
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

        btnEmptyBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        View.OnKeyListener topBarDownListener = new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (!collectAdapter.getData().isEmpty()) {
                        btnHeroPlay.requestFocus();
                        return true;
                    }
                }
                return false;
            }
        };
        tvDelete.setOnKeyListener(topBarDownListener);
        tvClear.setOnKeyListener(topBarDownListener);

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
                VodCollect current = getCurrentSelectedCollect();
                if (current != null) {
                    openCollectDetailOrSearch(current);
                }
            }
        });

        btnHeroSwitch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                VodCollect current = getCurrentSelectedCollect();
                if (current != null) {
                    openFastSearch(current);
                }
            }
        });

        btnHeroRemove.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                removeCollectAt(selectedPosition, false);
            }
        });

        mGridView.setOnInBorderKeyEventListener(new TvRecyclerView.OnInBorderKeyEventListener() {
            @Override
            public boolean onInBorderKeyEvent(int direction, View focused) {
                if (direction == View.FOCUS_UP) {
                    if (!collectAdapter.getData().isEmpty()) {
                        btnHeroPlay.requestFocus();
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
                if (position >= 0 && position < collectAdapter.getData().size()) {
                    selectedPosition = position;
                    bindHero(collectAdapter.getData().get(position));
                }
            }

            @Override
            public void onItemClick(TvRecyclerView parent, View itemView, int position) {
            }
        });

        collectAdapter.setOnItemClickListener(new BaseQuickAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(BaseQuickAdapter adapter, View view, int position) {
                FastClickCheckUtil.check(view);
                if (position < 0 || position >= collectAdapter.getData().size()) return;
                VodCollect vodInfo = collectAdapter.getData().get(position);
                if (vodInfo == null) return;
                if (delMode) {
                    removeCollectAt(position, true);
                } else {
                    openCollectDetailOrSearch(vodInfo);
                }
            }
        });

        collectAdapter.setOnItemLongClickListener(new BaseQuickAdapter.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(BaseQuickAdapter adapter, View view, int position) {
                if (position < 0 || position >= collectAdapter.getData().size()) return true;
                VodCollect vodInfo = collectAdapter.getData().get(position);
                if (vodInfo != null) {
                    openFastSearch(vodInfo);
                }
                return true;
            }
        });
    }

    private VodCollect getCurrentSelectedCollect() {
        List<VodCollect> list = collectAdapter.getData();
        if (list == null || list.isEmpty()) return null;
        if (selectedPosition < 0 || selectedPosition >= list.size()) {
            selectedPosition = 0;
        }
        return list.get(selectedPosition);
    }

    private void openCollectDetailOrSearch(VodCollect vodInfo) {
        SourceBean source = ApiConfig.get().getSource(vodInfo.sourceKey);
        if (source != null) {
            Bundle bundle = new Bundle();
            bundle.putString("id", vodInfo.vodId);
            bundle.putString("sourceKey", vodInfo.sourceKey);
            bundle.putString("title", vodInfo.name);
            bundle.putString("picture", vodInfo.pic);
            bundle.putBoolean("collect", true);
            jumpActivity(DetailActivity.class, bundle);
        } else {
            openFastSearch(vodInfo);
        }
    }

    private void openFastSearch(VodCollect vodInfo) {
        Bundle bundle = new Bundle();
        bundle.putString("title", vodInfo.name);
        if (Hawk.get(HawkConfig.FAST_SEARCH_MODE, true)) {
            jumpActivity(FastSearchActivity.class, bundle);
        } else {
            jumpActivity(SearchActivity.class, bundle);
        }
    }

    private void removeCollectAt(int position, boolean keepFocusInGrid) {
        List<VodCollect> list = collectAdapter.getData();
        if (list == null || position < 0 || position >= list.size()) return;
        VodCollect target = list.get(position);
        collectAdapter.remove(position);
        if (target != null) {
            RoomDataManger.deleteVodCollect(target.getId());
        }
        int newSize = collectAdapter.getData().size();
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
        List<VodCollect> list = collectAdapter.getData();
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

    private void bindHero(VodCollect vodInfo) {
        if (vodInfo == null) return;
        String key = vodInfo.getId() + "|" + (vodInfo.sourceKey != null ? vodInfo.sourceKey : "") + "|" + (vodInfo.vodId != null ? vodInfo.vodId : vodInfo.name);
        if (key.equals(lastBoundHeroKey)) return;
        lastBoundHeroKey = key;

        tvHeroTitle.setText(HistoryAdapter.cleanTitle(vodInfo.name));

        SourceBean source = ApiConfig.get().getSource(vodInfo.sourceKey);
        String sourceName = HistoryAdapter.formatSourceName(vodInfo.sourceKey);
        if (TextUtils.isEmpty(sourceName)) {
            tvHeroSource.setVisibility(View.GONE);
        } else {
            tvHeroSource.setVisibility(View.VISIBLE);
            tvHeroSource.setText(source != null ? sourceName : (sourceName + " (源已变动)"));
        }

        String timeText = HistoryAdapter.formatRelativeTime(vodInfo.updateTime, false);
        if (TextUtils.isEmpty(timeText)) {
            tvHeroTime.setVisibility(View.GONE);
        } else {
            tvHeroTime.setVisibility(View.VISIBLE);
            tvHeroTime.setText("收藏于 " + timeText);
        }

        V75WatchProgressStore.ProgressInfo wp = V75WatchProgressStore.get(vodInfo.sourceKey, vodInfo.vodId);
        if (wp != null) {
            tvHeroSubtitle.setText(wp.formatSummary("观影进度"));
            if (pbHeroProgress != null) {
                pbHeroProgress.setProgress(wp.durationMs > 0 ? wp.getProgressPermille() : 180);
            }
            if (btnHeroPlay != null) btnHeroPlay.setText("▶  继续观看");
        } else {
            if (pbHeroProgress != null) pbHeroProgress.setProgress(0);
            if (btnHeroPlay != null) btnHeroPlay.setText("▶  立即观看");
            if (source != null) {
                tvHeroSubtitle.setText("尚未观看 · 支持一键播放或全网换源");
            } else {
                tvHeroSubtitle.setText("原收藏站源已变更 · 点击将自动全网聚合搜源");
            }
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
        List<VodCollect> list = collectAdapter.getData();
        int count = list != null ? list.size() : 0;
        tvCollectCount.setText("共 " + count + " 部");

        if (count == 0) {
            tvDelete.setVisibility(View.GONE);
            tvClear.setVisibility(View.GONE);
            heroAmbientLayer.setVisibility(View.GONE);
            heroStage.setVisibility(View.GONE);
            tvSectionAll.setVisibility(View.GONE);
            mGridView.setVisibility(View.GONE);
            emptyLayout.setVisibility(View.VISIBLE);
            tvBottomHint.setText("返回 退出");
            if (requestDefaultFocus) {
                btnEmptyBack.post(new Runnable() {
                    @Override
                    public void run() {
                        btnEmptyBack.requestFocus();
                    }
                });
            }
        } else {
            tvDelete.setVisibility(View.VISIBLE);
            tvClear.setVisibility(View.VISIBLE);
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
        List<VodCollect> allVodCollect = RoomDataManger.getAllVodCollect();
        List<VodCollect> list = new ArrayList<>();
        if (allVodCollect != null) {
            list.addAll(allVodCollect);
        }
        lastBoundHeroKey = null;
        selectedPosition = 0;
        collectAdapter.setNewData(list);
        syncUiStateAfterDataChange(true);
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void refresh(RefreshEvent event) {
        if (event.type == RefreshEvent.TYPE_HISTORY_REFRESH) {
            initData();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasResumedOnce) {
            refreshCollectOnResume();
        } else {
            hasResumedOnce = true;
        }
    }

    private void refreshCollectOnResume() {
        if (collectAdapter == null || isFinishing() || isDestroyed()) return;
        List<VodCollect> allVodCollect = RoomDataManger.getAllVodCollect();
        List<VodCollect> list = new ArrayList<>();
        if (allVodCollect != null) {
            list.addAll(allVodCollect);
        }
        int prevSelected = selectedPosition;
        if (list.isEmpty()) {
            selectedPosition = 0;
        } else if (prevSelected >= list.size()) {
            selectedPosition = list.size() - 1;
        } else if (prevSelected < 0) {
            selectedPosition = 0;
        }
        lastBoundHeroKey = null;
        collectAdapter.setNewData(list);
        syncUiStateAfterDataChange(true);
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
        if (collectAdapter != null && mGridView != null && mGridView.getAdapter() == collectAdapter) {
            collectAdapter = null;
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