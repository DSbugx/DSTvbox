package com.github.tvbox.osc.ui.fragment;

import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.graphics.Bitmap;
import com.github.tvbox.osc.server.ControlManager;
import com.github.tvbox.osc.ui.tv.QRCodeGen;
import com.github.tvbox.osc.player.V75SmoothGuard;
import com.github.tvbox.osc.util.AppLogRecorder;
import com.github.tvbox.osc.util.LocalConfigManager;
import xyz.doikki.videoplayer.exo.V75HlsPrefetchManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.base.BaseActivity;
import com.github.tvbox.osc.base.BaseLazyFragment;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.event.RefreshEvent;
import com.github.tvbox.osc.ui.activity.LocalFileActivity;
import com.github.tvbox.osc.ui.activity.SettingActivity;
import com.github.tvbox.osc.ui.adapter.ApiHistoryDialogAdapter;
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter;
import com.github.tvbox.osc.ui.dialog.AboutDialog;
import com.github.tvbox.osc.ui.dialog.SelfTestDialog;
import com.github.tvbox.osc.ui.dialog.ApiDialog;
import com.github.tvbox.osc.ui.dialog.ApiHistoryDialog;
import com.github.tvbox.osc.ui.dialog.BackupDialog;
import com.github.tvbox.osc.ui.dialog.SearchRemoteTvDialog;
import com.github.tvbox.osc.ui.dialog.SelectDialog;
import com.github.tvbox.osc.ui.dialog.V75ModalDialog;
import com.github.tvbox.osc.util.FastClickCheckUtil;
import com.github.tvbox.osc.util.FileUtils;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.HistoryHelper;
import com.github.tvbox.osc.util.LOG;
import com.github.tvbox.osc.util.OkGoHelper;
import com.github.tvbox.osc.util.PlayerHelper;
import com.github.tvbox.osc.viewmodel.SourceViewModel;
import com.orhanobut.hawk.Hawk;
import com.hjq.permissions.OnPermissionCallback;
import com.hjq.permissions.Permission;
import com.hjq.permissions.XXPermissions;

import org.greenrobot.eventbus.EventBus;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import tv.danmaku.ijk.media.player.IjkMediaPlayer;

/**
 * @author pj567
 * @date :2020/12/23
 * @description:
 */
public class ModelSettingFragment extends BaseLazyFragment {
    private static final int REQUEST_LOCAL_CONFIG = 1001;
    private TextView tvPlay;
    private TextView tvScale;
    private TextView tvApi;
    private TextView tvStoreHouse;
    private TextView tvLocalizeConfig;
    private TextView tvHomeApi;
    private TextView tvDns;
    private TextView tvHomeRec;
    private TextView tvHistoryNum;
    private TextView tvHistoryMerge;
    private TextView tvm3u8AdText;
    private TextView tvAutoSwitchLineText;
    private ApiDialog apiDialog;
    private Dialog activeDialog;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean selectLocalLive;

    public static ModelSettingFragment newInstance() {
        return new ModelSettingFragment().setArguments();
    }

    public ModelSettingFragment setArguments() {
        return this;
    }

    @Override
    protected int getLayoutResID() {
        return R.layout.fragment_model;
    }

    @Override
    protected void init() {
        tvm3u8AdText = findViewById(R.id.m3u8AdText);
        applySettingToggleStyle(tvm3u8AdText, Hawk.get(HawkConfig.M3U8_PURIFY, false));
        tvAutoSwitchLineText = findViewById(R.id.autoSwitchLineText);
        applySettingToggleStyle(tvAutoSwitchLineText, Hawk.get(HawkConfig.AUTO_SWITCH_LINE, true));
        tvPlay = findViewById(R.id.tvPlay);
        tvScale = findViewById(R.id.tvScaleType);
        tvApi = findViewById(R.id.tvApi);
        tvStoreHouse = findViewById(R.id.tvStoreHouse);
        tvHomeApi = findViewById(R.id.tvHomeApi);
        tvDns = findViewById(R.id.tvDns);
        tvHomeRec = findViewById(R.id.tvHomeRec);
        tvHistoryNum = findViewById(R.id.tvHistoryNum);
        tvHistoryMerge = findViewById(R.id.tvHistoryMerge);
        applySettingValueStyle(tvApi, Hawk.get(HawkConfig.API_URL, ""), false);

        applyDnsStatusStyle(tvDns, Hawk.get(HawkConfig.DOH_URL, 0));
        applySettingValueStyle(tvHomeRec, getHomeRecName(Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)), true);
        applySettingValueStyle(tvHistoryNum, HistoryHelper.getHistoryNumName(Hawk.get(HawkConfig.HISTORY_NUM, 0)), true);
        applySettingToggleStyle(tvHistoryMerge, Hawk.get(HawkConfig.HISTORY_MERGE, false));
        SourceBean initHomeBean = ApiConfig.get().getHomeSourceBean();
        applySettingValueStyle(tvHomeApi, initHomeBean == null ? "" : initHomeBean.getName(), true);
        applySettingValueStyle(tvScale, PlayerHelper.getScaleName(Hawk.get(HawkConfig.PLAY_SCALE, 0)), true);
        applySettingValueStyle(tvPlay, PlayerHelper.getPlayerName(Hawk.get(HawkConfig.PLAY_TYPE, 2)), true);
        findViewById(R.id.llBackup).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                if (!isHostAlive()) return;
                BackupDialog dialog = new BackupDialog(mActivity);
                showTrackedDialog(dialog);
            }
        });
        final TextView tvSidebarVer = findViewById(R.id.tvSettingSidebarVersion);
        if (tvSidebarVer != null) {
            tvSidebarVer.setText("影视仓库 · v" + com.github.tvbox.osc.BuildConfig.VERSION_NAME);
        }
        final TextView tvAboutVer = findViewById(R.id.tvAboutVersion);
        if (tvAboutVer != null) {
            tvAboutVer.setText("v" + com.github.tvbox.osc.BuildConfig.VERSION_NAME + " ›");
        }
        final TextView tvDebugLogSize = findViewById(R.id.tvDebugLogSize);
        if (tvDebugLogSize != null) {
            tvDebugLogSize.setText(AppLogRecorder.get().getReadableSize() + " ›");
        }
        refreshStoreHouseSummary();
        View llStoreHouse = findViewById(R.id.llStoreHouse);
        if (llStoreHouse != null) {
            llStoreHouse.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    FastClickCheckUtil.check(v);
                    if (!isHostAlive()) return;
                    final ArrayList<String> depots = Hawk.get("v75_storehouse_list", new ArrayList<String>());
                    final ArrayList<String> apiLines = Hawk.get(HawkConfig.API_LINE_LIST, new ArrayList<String>());
                    boolean hasDepots = depots != null && !depots.isEmpty();
                    boolean hasLines = apiLines != null && !apiLines.isEmpty();
                    if (hasDepots && hasLines) {
                        ArrayList<String> modes = new ArrayList<>();
                        modes.add("切换多仓 (" + depots.size() + " 个仓库)");
                        modes.add("切换多线路 (" + apiLines.size() + " 条线路)");
                        SelectDialog<String> modeDialog = new SelectDialog<>(mActivity);
                        modeDialog.setTip("仓库与线路");
                        modeDialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<String>() {
                            @Override
                            public void click(String value, int pos) {
                                modeDialog.dismiss();
                                if (pos == 0) {
                                    showStoreHousePicker(depots);
                                } else {
                                    showApiLinePicker(apiLines);
                                }
                            }

                            @Override
                            public String getDisplay(String val) {
                                return val;
                            }
                        }, SelectDialogAdapter.stringDiff, modes, 0);
                        showTrackedDialog(modeDialog);
                    } else if (hasDepots) {
                        showStoreHousePicker(depots);
                    } else if (hasLines) {
                        showApiLinePicker(apiLines);
                    } else {
                        Toast.makeText(mContext, "当前为单线配置，无需切换仓库或线路", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
        View llDebugLog = findViewById(R.id.llDebugLog);
        if (llDebugLog != null) {
            llDebugLog.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ControlManager.get().startServer();
                    String base = ControlManager.get().getAddress(false);
                    if (TextUtils.isEmpty(base)) {
                        Toast.makeText(mContext, "局域网服务未启动，请检查电视网络连接", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String cleanBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
                    String url = cleanBase + "/log/page";
                    Bitmap qr = QRCodeGen.generateBitmap(url, 420, 420, 2);
                    if (!isHostAlive()) return;
                    V75ModalDialog logDialog = new V75ModalDialog(mActivity)
                            .setTitleText("调试日志（扫码下载）")
                            .setQrBitmap(qr)
                            .setMessageText("手机扫码或在局域网浏览器打开下载完整日志\n当前日志大小：" + AppLogRecorder.get().getReadableSize())
                            .setMessageCentered(true)
                            .setHighlightText(url)
                            .setNeutralButton("清空日志", new Runnable() {
                                @Override
                                public void run() {
                                    AppLogRecorder.get().clear();
                                    if (tvDebugLogSize != null) tvDebugLogSize.setText(AppLogRecorder.get().getReadableSize() + " ›");
                                    Toast.makeText(mContext, "调试日志已清空", Toast.LENGTH_SHORT).show();
                                }
                            })
                            .setPositiveButton("关闭", null);
                    logDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                        @Override
                        public void onDismiss(DialogInterface dialog) {
                            if (activeDialog == dialog) activeDialog = null;
                            if (tvDebugLogSize != null && isHostAlive()) {
                                tvDebugLogSize.setText(AppLogRecorder.get().getReadableSize() + " ›");
                            }
                        }
                    });
                    showTrackedDialog(logDialog);
                }
            });
        }

        final TextView tvSmoothGuard = findViewById(R.id.tvSmoothGuard);
        applySettingToggleStyle(tvSmoothGuard, V75SmoothGuard.isEnabled());
        View llSmoothGuard = findViewById(R.id.llSmoothGuard);
        if (llSmoothGuard != null) {
            llSmoothGuard.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean next = !V75SmoothGuard.isEnabled();
                    V75SmoothGuard.setEnabled(next);
                    applySettingToggleStyle(tvSmoothGuard, next);
                    AppLogRecorder.get().record("V75SmoothGuard", "User toggled V75 smooth guard: " + next);
                    Toast.makeText(mContext, next ? "V75流畅护航已开启（4K高帧率稳态30fps，下次起播生效）" : "V75流畅护航已关闭（按原片帧率输出）", Toast.LENGTH_SHORT).show();
                }
            });
        }

        tvLocalizeConfig = findViewById(R.id.tvLocalizeConfig);
        applyLocalizeStatusStyle(tvLocalizeConfig, LocalConfigManager.getStatusLabel(mContext, Hawk.get(HawkConfig.API_URL, "")));
        View llLocalizeConfig = findViewById(R.id.llLocalizeConfig);
        if (llLocalizeConfig != null) {
            llLocalizeConfig.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    FastClickCheckUtil.check(v);
                    final String currentUrl = Hawk.get(HawkConfig.API_URL, "");
                    if (TextUtils.isEmpty(currentUrl)) {
                        Toast.makeText(mContext, "请先设置接口地址", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String status = LocalConfigManager.getStatusLabel(mContext, currentUrl);
                    if (!isHostAlive()) return;
                    V75ModalDialog locDialog = new V75ModalDialog(mActivity)
                            .setTitleText("配置本地化（极速秒开）")
                            .setMessageText("当前状态：" + status
                                    + "\n\n点击「立即本地化」将一次性拉取当前配置与主爬虫包固化到本地，下次启动优先读取本地快照，无需等待网络。")
                            .setHighlightText(currentUrl)
                            .setNegativeButton("关闭", null)
                            .setPositiveButton("立即本地化", new Runnable() {
                                @Override
                                public void run() {
                                    applyLocalizeStatusStyle(tvLocalizeConfig, "同步中...");
                                    Toast.makeText(mContext, "正在拉取配置与爬虫包到本地...", Toast.LENGTH_SHORT).show();
                                    ApiConfig.get().localizeCurrentConfig(mActivity, new ApiConfig.LoadConfigCallback() {
                                        @Override
                                        public void success() {
                                            if (mActivity != null && !mActivity.isFinishing()) {
                                                mActivity.runOnUiThread(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        applyLocalizeStatusStyle(tvLocalizeConfig, LocalConfigManager.getStatusLabel(mContext, Hawk.get(HawkConfig.API_URL, "")));
                                                        Toast.makeText(mContext, "配置与爬虫包已本地化，下次启动将优先本地秒开", Toast.LENGTH_LONG).show();
                                                    }
                                                });
                                            }
                                        }

                                        @Override
                                        public void notice(String info) {
                                        }

                                        @Override
                                        public void error(final String msg) {
                                            if (mActivity != null && !mActivity.isFinishing()) {
                                                mActivity.runOnUiThread(new Runnable() {
                                                    @Override
                                                    public void run() {
                                                        applyLocalizeStatusStyle(tvLocalizeConfig, LocalConfigManager.getStatusLabel(mContext, Hawk.get(HawkConfig.API_URL, "")));
                                                        Toast.makeText(mContext, "本地化失败（已保留原有本地快照）：" + msg, Toast.LENGTH_LONG).show();
                                                    }
                                                });
                                            }
                                        }
                                    });
                                }
                            });
                    if (LocalConfigManager.isEnabled()) {
                        locDialog.setNeutralButton("清除本地化", new Runnable() {
                            @Override
                            public void run() {
                                LocalConfigManager.clearLocalConfig(mContext);
                                applyLocalizeStatusStyle(tvLocalizeConfig, LocalConfigManager.getStatusLabel(mContext, Hawk.get(HawkConfig.API_URL, "")));
                                Toast.makeText(mContext, "已清除本地化快照，下次启动将联网拉取", Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                    showTrackedDialog(locDialog);
                }
            });
        }

        final TextView tvMultiPrefetch = findViewById(R.id.tvMultiPrefetch);
        applySettingToggleStyle(tvMultiPrefetch, V75HlsPrefetchManager.isEnabled());
        View llMultiPrefetch = findViewById(R.id.llMultiPrefetch);
        if (llMultiPrefetch != null) {
            llMultiPrefetch.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean next = !V75HlsPrefetchManager.isEnabled();
                    Hawk.put("v75_multi_prefetch", next);
                    V75HlsPrefetchManager.setEnabled(next);
                    applySettingToggleStyle(tvMultiPrefetch, next);
                    AppLogRecorder.get().record("V75Prefetch", "User toggled multi-thread prefetch: " + next);
                    Toast.makeText(mContext, next ? "多线程并发预拉已开启（3线程预拉HLS切片）" : "多线程并发预拉已关闭（单线程顺序拉流）", Toast.LENGTH_SHORT).show();
                }
            });
        }

        initV75CategorySidebar();

        View llSelfTest = findViewById(R.id.llSelfTest);
        if (llSelfTest != null) {
            llSelfTest.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!isHostAlive()) return;
                    Dialog stDialog = SelfTestDialog.show(mActivity, new Runnable() {
                        @Override
                        public void run() {
                            if (tvDebugLogSize != null && isHostAlive()) {
                                tvDebugLogSize.setText(AppLogRecorder.get().getReadableSize() + " ›");
                            }
                        }
                    });
                    if (stDialog != null) {
                        activeDialog = stDialog;
                    }
                }
            });
        }

        findViewById(R.id.llAbout).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                if (!isHostAlive()) return;
                AboutDialog dialog = new AboutDialog(mActivity);
                showTrackedDialog(dialog);
            }
        });
        findViewById(R.id.llHomeApi).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                List<SourceBean> sites = ApiConfig.get().getSwitchSourceBeanList();
                if (sites.size() > 0) {
                    SelectDialog<SourceBean> dialog = new SelectDialog<>(mActivity);
                    dialog.setTip("请选择首页数据源");
                    int select = sites.indexOf(ApiConfig.get().getHomeSourceBean());
                    if (select<0) select = 0;
                    dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<SourceBean>() {
                        @Override
                        public void click(SourceBean value, int pos) {
                            dialog.dismiss();
                            ApiConfig.get().setSourceBean(value);
                            SourceBean curHome = ApiConfig.get().getHomeSourceBean();
                            applySettingValueStyle(tvHomeApi, curHome == null ? "" : curHome.getName(), true);
                            EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_HOME_SOURCE_CHANGE));
                        }

                        @Override
                        public String getDisplay(SourceBean val) {
                            return val.getName();
                        }
                    }, new DiffUtil.ItemCallback<SourceBean>() {
                        @Override
                        public boolean areItemsTheSame(@NonNull @NotNull SourceBean oldItem, @NonNull @NotNull SourceBean newItem) {
                            return oldItem == newItem;
                        }

                        @Override
                        public boolean areContentsTheSame(@NonNull @NotNull SourceBean oldItem, @NonNull @NotNull SourceBean newItem) {
                            return oldItem.getKey().equals(newItem.getKey());
                        }
                    }, sites, select);
                    showTrackedDialog(dialog);
                }
            }
        });
        findViewById(R.id.llDns).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                int dohUrl = Hawk.get(HawkConfig.DOH_URL, 0);

                SelectDialog<String> dialog = new SelectDialog<>(mActivity);
                dialog.setTip("请选择安全DNS");
                dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<String>() {
                    @Override
                    public void click(String value, int pos) {
                        applyDnsStatusStyle(tvDns, pos);
                        Hawk.put(HawkConfig.DOH_URL, pos);
//                        String url = OkGoHelper.getDohUrl(pos);
//                        OkGoHelper.dnsOverHttps.setUrl(url.isEmpty() ? null : HttpUrl.get(url));
                        OkGoHelper.reloadDns();
                        IjkMediaPlayer.toggleDotPort(pos > 0);
                    }

                    @Override
                    public String getDisplay(String val) {
                        return val;
                    }
                }, new DiffUtil.ItemCallback<String>() {
                    @Override
                    public boolean areItemsTheSame(@NonNull @NotNull String oldItem, @NonNull @NotNull String newItem) {
                        return oldItem.equals(newItem);
                    }

                    @Override
                    public boolean areContentsTheSame(@NonNull @NotNull String oldItem, @NonNull @NotNull String newItem) {
                        return oldItem.equals(newItem);
                    }
                }, OkGoHelper.dnsHttpsList, dohUrl);
                showTrackedDialog(dialog);
            }
        });
        findViewById(R.id.llApi).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                apiDialog = new ApiDialog(mActivity);
                ApiDialog dialog = apiDialog;
                EventBus.getDefault().register(dialog);
                dialog.setOnListener(new ApiDialog.OnListener() {
                    @Override
                    public void onchange(String api) {
                        String oldApi = Hawk.get(HawkConfig.API_URL, "");
                        Hawk.put(HawkConfig.API_URL, api);
                        if (!HistoryHelper.isApiLineHistory(api)) {
                            HistoryHelper.clearApiLineList();
                        }
                        applySettingValueStyle(tvApi, api, false);
                        refreshStoreHouseSummary();
                        if (!oldApi.equals(api)) {
                            restartAppAfterConfigChanged();
                        }
                    }

                    @Override
                    public void onLocalConfig(boolean live) {
                        openLocalConfig(live);
                    }
                });
                dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        ((BaseActivity) mActivity).hideSysBar();
                        EventBus.getDefault().unregister(dialog);
                        apiDialog = null;
                    }
                });
                dialog.show();
            }
        });

        findViewById(R.id.llApiHistory).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ArrayList<String> history = Hawk.get(HawkConfig.API_HISTORY, new ArrayList<String>());
                if (history.isEmpty())
                    return;
                String current = Hawk.get(HawkConfig.API_URL, "");
                int idx = 0;
                if (history.contains(current))
                    idx = history.indexOf(current);
                ApiHistoryDialog dialog = new ApiHistoryDialog(mActivity);
                dialog.setTip("历史配置列表");
                dialog.setAdapter(new ApiHistoryDialogAdapter.SelectDialogInterface() {
                    @Override
                    public void click(String value) {
                        String oldApi = Hawk.get(HawkConfig.API_URL, "");
                        if (!HistoryHelper.isApiLineHistory(value)) {
                            HistoryHelper.clearApiLineList();
                        }
                        Hawk.put(HawkConfig.API_URL, value);
                        Hawk.put(HawkConfig.LIVE_API_URL, value);
                        HistoryHelper.setLiveApiHistory(value);
                        applySettingValueStyle(tvApi, value, false);
                        refreshStoreHouseSummary();
                        dialog.dismiss();
                        if (!oldApi.equals(value)) {
                            restartAppAfterConfigChanged();
                        }
                    }

                    @Override
                    public void del(String value, ArrayList<String> data) {
                        Hawk.put(HawkConfig.API_HISTORY, data);
                    }
                }, history, idx);
                showTrackedDialog(dialog);
            }
        });

        findViewById(R.id.llScale).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                int defaultPos = Hawk.get(HawkConfig.PLAY_SCALE, 0);
                ArrayList<Integer> players = new ArrayList<>();
                players.add(0);
                players.add(1);
                players.add(2);
                players.add(3);
                players.add(4);
                players.add(5);
                players.add(6);
                players.add(7);
                players.add(8);
                SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
                dialog.setTip("请选择默认画面缩放");
                dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
                    @Override
                    public void click(Integer value, int pos) {
                        Hawk.put(HawkConfig.PLAY_SCALE, value);
                        applySettingValueStyle(tvScale, PlayerHelper.getScaleName(value), true);
                    }

                    @Override
                    public String getDisplay(Integer val) {
                        return PlayerHelper.getScaleName(val);
                    }
                }, new DiffUtil.ItemCallback<Integer>() {
                    @Override
                    public boolean areItemsTheSame(@NonNull @NotNull Integer oldItem, @NonNull @NotNull Integer newItem) {
                        return oldItem.intValue() == newItem.intValue();
                    }

                    @Override
                    public boolean areContentsTheSame(@NonNull @NotNull Integer oldItem, @NonNull @NotNull Integer newItem) {
                        return oldItem.intValue() == newItem.intValue();
                    }
                }, players, defaultPos);
                showTrackedDialog(dialog);
            }
        });
        findViewById(R.id.llPlay).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                int playerType = Hawk.get(HawkConfig.PLAY_TYPE, 2);
                int defaultPos = 0;
                ArrayList<Integer> players = PlayerHelper.getExistPlayerTypes();
                ArrayList<Integer> renders = new ArrayList<>();
                for(int p = 0; p<players.size(); p++) {
                    renders.add(p);
                    if (players.get(p) == playerType) {
                        defaultPos = p;
                    }
                }
                SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
                dialog.setTip("请选择默认播放器");
                dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
                    @Override
                    public void click(Integer value, int pos) {
                        Integer thisPlayerType = players.get(pos);
                        Hawk.put(HawkConfig.PLAY_TYPE, thisPlayerType);
                        applySettingValueStyle(tvPlay, PlayerHelper.getPlayerName(thisPlayerType), true);
                        PlayerHelper.init();
                    }

                    @Override
                    public String getDisplay(Integer val) {
                        Integer playerType = players.get(val);
                        return PlayerHelper.getPlayerName(playerType);
                    }
                }, new DiffUtil.ItemCallback<Integer>() {
                    @Override
                    public boolean areItemsTheSame(@NonNull @NotNull Integer oldItem, @NonNull @NotNull Integer newItem) {
                        return oldItem.intValue() == newItem.intValue();
                    }

                    @Override
                    public boolean areContentsTheSame(@NonNull @NotNull Integer oldItem, @NonNull @NotNull Integer newItem) {
                        return oldItem.intValue() == newItem.intValue();
                    }
                }, renders, defaultPos);
                showTrackedDialog(dialog);
            }
        });
        findViewById(R.id.llHomeRec).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                int defaultPos = Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC);
                ArrayList<Integer> types = new ArrayList<>();
                types.add(0);
                types.add(1);
                types.add(2);
                SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
                dialog.setTip("请选择首页列表数据");
                dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
                    @Override
                    public void click(Integer value, int pos) {
                        Hawk.put(HawkConfig.HOME_REC, value);
                        applySettingValueStyle(tvHomeRec, getHomeRecName(value), true);
                        EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_HOME_SOURCE_CHANGE));
                    }

                    @Override
                    public String getDisplay(Integer val) {
                        return getHomeRecName(val);
                    }
                }, new DiffUtil.ItemCallback<Integer>() {
                    @Override
                    public boolean areItemsTheSame(@NonNull @NotNull Integer oldItem, @NonNull @NotNull Integer newItem) {
                        return oldItem.intValue() == newItem.intValue();
                    }

                    @Override
                    public boolean areContentsTheSame(@NonNull @NotNull Integer oldItem, @NonNull @NotNull Integer newItem) {
                        return oldItem.intValue() == newItem.intValue();
                    }
                }, types, defaultPos);
                showTrackedDialog(dialog);
            }
        });
        findViewById(R.id.llHistoryNum).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                int defaultPos = Hawk.get(HawkConfig.HISTORY_NUM, 0);
                ArrayList<Integer> types = new ArrayList<>();
                types.add(0);
                types.add(1);
                types.add(2);
                SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
                dialog.setTip("保留历史记录数量");
                dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
                    @Override
                    public void click(Integer value, int pos) {
                        Hawk.put(HawkConfig.HISTORY_NUM, value);
                        applySettingValueStyle(tvHistoryNum, HistoryHelper.getHistoryNumName(value), true);
                    }

                    @Override
                    public String getDisplay(Integer val) {
                        return HistoryHelper.getHistoryNumName(val);
                    }
                }, new DiffUtil.ItemCallback<Integer>() {
                    @Override
                    public boolean areItemsTheSame(@NonNull @NotNull Integer oldItem, @NonNull @NotNull Integer newItem) {
                        return oldItem.intValue() == newItem.intValue();
                    }

                    @Override
                    public boolean areContentsTheSame(@NonNull @NotNull Integer oldItem, @NonNull @NotNull Integer newItem) {
                        return oldItem.intValue() == newItem.intValue();
                    }
                }, types, defaultPos);
                showTrackedDialog(dialog);
            }
        });
        findViewById(R.id.m3u8Ad).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                boolean is_purify=Hawk.get(HawkConfig.M3U8_PURIFY, false);
                Hawk.put(HawkConfig.M3U8_PURIFY, !is_purify);
                applySettingToggleStyle(tvm3u8AdText, !is_purify);
            }
        });
        findViewById(R.id.autoSwitchLine).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                boolean enable = !Hawk.get(HawkConfig.AUTO_SWITCH_LINE, true);
                Hawk.put(HawkConfig.AUTO_SWITCH_LINE, enable);
                applySettingToggleStyle(tvAutoSwitchLineText, enable);
            }
        });

        findViewById(R.id.llHistoryMerge).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                boolean historyMerge = !Hawk.get(HawkConfig.HISTORY_MERGE, false);
                Hawk.put(HawkConfig.HISTORY_MERGE, historyMerge);
                applySettingToggleStyle(tvHistoryMerge, historyMerge);
            }
        });

        findViewById(R.id.llClearCache).setOnClickListener((view -> onClickClearCache(view)));
    }

    private void restartAppAfterConfigChanged() {
        if (!isHostAlive()) return;
        Toast.makeText(mContext, "配置已切换,即将重新加载!", Toast.LENGTH_SHORT).show();
        clearConfigSwitchCache();
        mainHandler.removeCallbacksAndMessages(null);
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isHostAlive()) {
                    mActivity.onBackPressed();
                }
            }
        }, 2500);
    }

    private void clearConfigSwitchCache() {
        try {
            SourceViewModel.clearRuntimeCache();
//            FileUtils.clearSpiderCacheFiles();
            LOG.i("echo-clear-config-switch-cache");
        } catch (Exception e) {
            LOG.i("echo-clear-config-switch-cache-error:" + e.getMessage());
            e.printStackTrace();
        }
    }

    private void restartAppAfterCacheCleared() {
        if (!isHostAlive()) return;
        Toast.makeText(mContext, "缓存已清空,即将回到主页!", Toast.LENGTH_LONG).show();
        mainHandler.removeCallbacksAndMessages(null);
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isHostAlive()) {
                    restartApp();
                }
            }
        }, 2500);
    }

    private void refreshStoreHouseSummary() {
        if (tvLocalizeConfig != null && mContext != null) {
            applyLocalizeStatusStyle(tvLocalizeConfig, LocalConfigManager.getStatusLabel(mContext, Hawk.get(HawkConfig.API_URL, "")));
        }
        if (tvStoreHouse == null) return;
        ArrayList<String> depots = Hawk.get("v75_storehouse_list", new ArrayList<String>());
        ArrayList<String> apiLines = Hawk.get(HawkConfig.API_LINE_LIST, new ArrayList<String>());
        String currentApi = Hawk.get(HawkConfig.API_URL, "");
        String activeDepotName = "";
        if (depots != null && !depots.isEmpty()) {
            String activeDepotUrl = Hawk.get("v75_storehouse_active", "");
            activeDepotName = HistoryHelper.getApiLineName(depots.get(0));
            for (String d : depots) {
                if (HistoryHelper.getApiLineUrl(d).equals(activeDepotUrl)) {
                    activeDepotName = HistoryHelper.getApiLineName(d);
                    break;
                }
            }
            if (TextUtils.isEmpty(activeDepotName)) activeDepotName = "多仓";
        }
        String activeLineName = "";
        if (apiLines != null && !apiLines.isEmpty()) {
            for (String line : apiLines) {
                if (currentApi.equals(HistoryHelper.getApiLineUrl(line))) {
                    activeLineName = HistoryHelper.getApiLineName(line);
                    break;
                }
            }
            if (TextUtils.isEmpty(activeLineName)) {
                activeLineName = HistoryHelper.getApiLineName(apiLines.get(0));
            }
        }
        if (!TextUtils.isEmpty(activeDepotName) && !TextUtils.isEmpty(activeLineName)) {
            applyStoreHouseStyle(tvStoreHouse, activeDepotName + " · " + activeLineName);
        } else if (!TextUtils.isEmpty(activeDepotName)) {
            applyStoreHouseStyle(tvStoreHouse, activeDepotName);
        } else if (!TextUtils.isEmpty(activeLineName)) {
            applyStoreHouseStyle(tvStoreHouse, activeLineName);
        } else {
            applyStoreHouseStyle(tvStoreHouse, "");
        }
    }

    private void showStoreHousePicker(final ArrayList<String> depots) {
        if (!isHostAlive() || depots == null || depots.isEmpty()) return;
        String activeUrl = Hawk.get("v75_storehouse_active", "");
        int checked = 0;
        for (int i = 0; i < depots.size(); i++) {
            if (HistoryHelper.getApiLineUrl(depots.get(i)).equals(activeUrl)) {
                checked = i;
                break;
            }
        }
        SelectDialog<String> storeDialog = new SelectDialog<>(mActivity);
        storeDialog.setTip("选择仓库 (storeHouse)");
        storeDialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<String>() {
            @Override
            public void click(String value, int pos) {
                storeDialog.dismiss();
                String chosenUrl = HistoryHelper.getApiLineUrl(value);
                String chosenName = HistoryHelper.getApiLineName(value);
                String oldApi = Hawk.get(HawkConfig.API_URL, "");
                if (TextUtils.isEmpty(chosenUrl)) return;
                Hawk.put("v75_storehouse_active", chosenUrl);
                Hawk.put(HawkConfig.API_URL, chosenUrl);
                applySettingValueStyle(tvApi, chosenUrl, false);
                refreshStoreHouseSummary();
                if (!oldApi.equals(chosenUrl)) {
                    restartAppAfterConfigChanged();
                } else {
                    Toast.makeText(mContext, "当前已处于仓库: " + (TextUtils.isEmpty(chosenName) ? chosenUrl : chosenName), Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public String getDisplay(String val) {
                String name = HistoryHelper.getApiLineName(val);
                return TextUtils.isEmpty(name) ? HistoryHelper.getApiLineUrl(val) : name;
            }
        }, SelectDialogAdapter.stringDiff, depots, checked);
        showTrackedDialog(storeDialog);
    }

    private void showApiLinePicker(final ArrayList<String> apiLines) {
        if (!isHostAlive() || apiLines == null || apiLines.isEmpty()) return;
        String current = Hawk.get(HawkConfig.API_URL, "");
        int idx = 0;
        for (int i = 0; i < apiLines.size(); i++) {
            if (current.equals(HistoryHelper.getApiLineUrl(apiLines.get(i)))) {
                idx = i;
                break;
            }
        }
        SelectDialog<String> dialog = new SelectDialog<>(mActivity);
        dialog.setTip("线路选择");
        dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<String>() {
            @Override
            public void click(String value, int pos) {
                String newApi = HistoryHelper.getApiLineUrl(value);
                String oldApi = Hawk.get(HawkConfig.API_URL, "");
                if (TextUtils.isEmpty(newApi)) {
                    return;
                }
                Hawk.put(HawkConfig.API_URL, newApi);
                Hawk.put(HawkConfig.LIVE_API_URL, newApi);
                HistoryHelper.setLiveApiHistory(newApi);
                applySettingValueStyle(tvApi, newApi, false);
                refreshStoreHouseSummary();
                dialog.dismiss();
                if (!oldApi.equals(newApi)) {
                    restartAppAfterConfigChanged();
                }
            }

            @Override
            public String getDisplay(String val) {
                return HistoryHelper.getApiLineName(val);
            }
        }, SelectDialogAdapter.stringDiff, apiLines, idx);
        showTrackedDialog(dialog);
    }

    private void restartApp() {
        if (mContext == null) return;
        Intent intent = mContext.getPackageManager().getLaunchIntentForPackage(mContext.getPackageName());
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            if (mActivity != null && !mActivity.isFinishing()) {
                mActivity.finishAffinity();
            }
            mainHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    android.os.Process.killProcess(android.os.Process.myPid());
                    System.exit(0);
                }
            }, 250);
        }
    }

    private void openLocalConfig(boolean live) {
        selectLocalLive = live;
        if (!XXPermissions.isGranted(mContext, Permission.Group.STORAGE)) {
            Toast.makeText(getContext(), "请选择文件前需要先授予存储权限", Toast.LENGTH_SHORT).show();
            XXPermissions.with(mActivity)
                    .permission(Permission.Group.STORAGE)
                    .request(new OnPermissionCallback() {
                        @Override
                        public void onGranted(List<String> permissions, boolean all) {
                            if (all) {
                                Toast.makeText(getContext(), "已获得存储权限", Toast.LENGTH_SHORT).show();
                                openLocalFileActivity(selectLocalLive);
                            }
                        }

                        @Override
                        public void onDenied(List<String> permissions, boolean never) {
                            if (never) {
                                Toast.makeText(getContext(), "获取存储权限失败,请在系统设置中开启", Toast.LENGTH_SHORT).show();
                                XXPermissions.startPermissionActivity(mActivity, permissions);
                            } else {
                                Toast.makeText(getContext(), "获取存储权限失败", Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
            return;
        }
        openLocalFileActivity(live);
    }

    private void openLocalFileActivity(boolean live) {
        Intent intent = new Intent(mContext, LocalFileActivity.class);
        intent.putExtra(LocalFileActivity.EXTRA_LIVE, live);
        startActivityForResult(intent, REQUEST_LOCAL_CONFIG);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_LOCAL_CONFIG || resultCode != android.app.Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        String api = localConfigToApi(data.getData());
        if (api == null || api.isEmpty()) {
            Toast.makeText(getContext(), "读取本地配置失败", Toast.LENGTH_SHORT).show();
            return;
        }
        if (apiDialog != null) {
            apiDialog.setLocalApi(api, selectLocalLive);
        }
    }

    private String localConfigToApi(Uri uri) {
        String path = getPathFromUri(uri);
        if (path == null || path.isEmpty()) {
            path = copyUriToLocalConfig(uri);
        }
        if (path == null || path.isEmpty()) {
            return "";
        }
        String storageRoot = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (path.startsWith(storageRoot)) {
            return "clan://localhost/" + path.substring(storageRoot.length()).replaceFirst("^/+", "");
        }
        path = copyUriToLocalConfig(uri);
        if (path != null && path.startsWith(storageRoot)) {
            return "clan://localhost/" + path.substring(storageRoot.length()).replaceFirst("^/+", "");
        }
        return "";
    }

    private String getPathFromUri(Uri uri) {
        try {
            if ("file".equalsIgnoreCase(uri.getScheme())) {
                return uri.getPath();
            }
            if (DocumentsContract.isDocumentUri(mContext, uri)) {
                String docId = DocumentsContract.getDocumentId(uri);
                if ("com.android.externalstorage.documents".equals(uri.getAuthority())) {
                    String[] split = docId.split(":");
                    if (split.length > 1 && "primary".equalsIgnoreCase(split[0])) {
                        return Environment.getExternalStorageDirectory().getAbsolutePath() + "/" + split[1];
                    }
                }
                if ("com.android.providers.downloads.documents".equals(uri.getAuthority()) && docId.startsWith("raw:")) {
                    return docId.substring(4);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String copyUriToLocalConfig(Uri uri) {
        InputStream input = null;
        FileOutputStream output = null;
        try {
            input = mContext.getContentResolver().openInputStream(uri);
            if (input == null) return "";
            File dir = new File(FileUtils.getExternalCachePath(), "config");
            if (!dir.exists()) dir.mkdirs();
            File file = new File(dir, getDisplayName(uri));
            output = new FileOutputStream(file);
            byte[] buffer = new byte[8192];
            int length;
            while ((length = input.read(buffer)) != -1) {
                output.write(buffer, 0, length);
            }
            return file.getAbsolutePath();
        } catch (Throwable th) {
            th.printStackTrace();
            return "";
        } finally {
            try {
                if (output != null) output.close();
            } catch (Throwable ignored) {
            }
            try {
                if (input != null) input.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private String getDisplayName(Uri uri) {
        String name = "local_config.json";
        Cursor cursor = null;
        try {
            cursor = mContext.getContentResolver().query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    String displayName = cursor.getString(index);
                    if (displayName != null && !displayName.isEmpty()) {
                        name = displayName;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return name;
    }

    private void onClickClearCache(View v) {
        FastClickCheckUtil.check(v);
        String cachePath = FileUtils.getCachePath();
        File cacheDir = new File(cachePath);
        new Thread(() -> {
            try {
                ApiConfig.get().clearSpiderCache();
                if(cacheDir.exists())FileUtils.cleanDirectory(cacheDir);
                FileUtils.clearSpiderCacheFiles();
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                if (isHostAlive()) {
                    mActivity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (isHostAlive()) {
                                restartAppAfterCacheCleared();
                            }
                        }
                    });
                }
            }
        }).start();
    }

    public static SearchRemoteTvDialog loadingSearchRemoteTvDialog;
    public static List<String> remoteTvHostList;
    public static boolean foundRemoteTv;

    private android.os.Handler v75ClockHandler;
    private Runnable v75ClockRunnable;
    private android.widget.TextView[] v75Tabs;
    private View[] v75Panels;
    private int v75ActiveTab = 0;

    private void initV75CategorySidebar() {
        final android.widget.TextView tvClock = findViewById(R.id.tvSettingClock);
        if (tvClock != null) {
            v75ClockHandler = new android.os.Handler(android.os.Looper.getMainLooper());
            v75ClockRunnable = new Runnable() {
                @Override
                public void run() {
                    tvClock.setText(new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(new java.util.Date()));
                    if (v75ClockHandler != null) {
                        v75ClockHandler.postDelayed(this, 30000);
                    }
                }
            };
            v75ClockRunnable.run();
        }

        v75Tabs = new android.widget.TextView[]{
                findViewById(R.id.tabSource),
                findViewById(R.id.tabPlay),
                findViewById(R.id.tabHabit),
                findViewById(R.id.tabMaint)
        };
        v75Panels = new View[]{
                findViewById(R.id.panelSource),
                findViewById(R.id.panelPlay),
                findViewById(R.id.panelHabit),
                findViewById(R.id.panelMaint)
        };
        final int[] firstCardIds = new int[]{
                R.id.llApi,
                R.id.llPlay,
                R.id.llHomeRec,
                R.id.llSelfTest
        };
        final int[] tabIds = new int[]{
                R.id.tabSource,
                R.id.tabPlay,
                R.id.tabHabit,
                R.id.tabMaint
        };

        for (int i = 0; i < v75Tabs.length; i++) {
            final int idx = i;
            android.widget.TextView tab = v75Tabs[i];
            if (tab == null) continue;
            tab.setNextFocusRightId(firstCardIds[i]);
            tab.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    if (hasFocus) {
                        selectV75Tab(idx);
                    }
                }
            });
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectV75Tab(idx);
                    View target = findViewById(firstCardIds[idx]);
                    if (target != null) target.requestFocus();
                }
            });
        }

        // Bind left D-pad from each panel's cards back to its owning category tab
        int[][] panelCardIds = new int[][]{
                {R.id.llApi, R.id.llHomeApi, R.id.llLocalizeConfig, R.id.llStoreHouse, R.id.llApiHistory},
                {R.id.llPlay, R.id.llScale, R.id.llSmoothGuard, R.id.llMultiPrefetch},
                {R.id.llHomeRec, R.id.autoSwitchLine, R.id.m3u8Ad, R.id.llDns, R.id.llHistoryNum, R.id.llHistoryMerge},
                {R.id.llSelfTest, R.id.llClearCache, R.id.llBackup, R.id.llDebugLog, R.id.llAbout}
        };
        for (int p = 0; p < panelCardIds.length; p++) {
            int backTabId = tabIds[p];
            for (int cid : panelCardIds[p]) {
                View card = findViewById(cid);
                if (card != null) {
                    card.setNextFocusLeftId(backTabId);
                }
            }
        }

        selectV75Tab(0);
        if (v75Tabs[0] != null) {
            v75Tabs[0].post(new Runnable() {
                @Override
                public void run() {
                    if (isAdded() && getView() != null && v75Tabs != null && v75Tabs[0] != null) {
                        v75Tabs[0].requestFocus();
                    }
                }
            });
        }
    }

    private void selectV75Tab(int index) {
        if (v75Tabs == null || v75Panels == null || index < 0 || index >= v75Tabs.length) return;
        v75ActiveTab = index;
        for (int i = 0; i < v75Tabs.length; i++) {
            boolean active = (i == index);
            if (v75Tabs[i] != null) {
                v75Tabs[i].setSelected(active);
                v75Tabs[i].setTypeface(android.graphics.Typeface.DEFAULT, active ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
                v75Tabs[i].setTextColor(active ? android.graphics.Color.WHITE : android.graphics.Color.parseColor("#94A3B8"));
            }
            if (v75Panels[i] != null) {
                v75Panels[i].setVisibility(active ? View.VISIBLE : View.GONE);
            }
        }
    }

    private boolean isHostAlive() {
        return isAdded() && mActivity != null && !mActivity.isFinishing() && !mActivity.isDestroyed();
    }

    private void showTrackedDialog(Dialog dialog) {
        if (dialog == null || !isHostAlive()) return;
        dismissTrackedDialog();
        activeDialog = dialog;
        dialog.show();
    }

    private void dismissTrackedDialog() {
        if (activeDialog != null) {
            try {
                if (activeDialog.isShowing()) {
                    activeDialog.dismiss();
                }
            } catch (Exception ignored) {
            }
            activeDialog = null;
        }
    }

    @Override
    public void onDestroyView() {
        mainHandler.removeCallbacksAndMessages(null);
        dismissTrackedDialog();
        if (apiDialog != null) {
            try {
                if (EventBus.getDefault().isRegistered(apiDialog)) {
                    EventBus.getDefault().unregister(apiDialog);
                }
                if (apiDialog.isShowing()) {
                    apiDialog.dismiss();
                }
            } catch (Exception ignored) {
            }
            apiDialog = null;
        }
        if (v75ClockHandler != null && v75ClockRunnable != null) {
            v75ClockHandler.removeCallbacks(v75ClockRunnable);
        }
        v75ClockHandler = null;
        v75ClockRunnable = null;
        v75Tabs = null;
        v75Panels = null;
        super.onDestroyView();
        SettingActivity.callback = null;
    }

    String getHomeRecName(int type) {
        if (type == 1) {
            return "站点推荐";
        } else if (type == 2) {
            return "观看历史";
        } else {
            return "豆瓣热播";
        }
    }

    private void applySettingToggleStyle(TextView tv, boolean enabled) {
        if (tv == null) return;
        tv.setText(enabled ? "● 开启" : "○ 关闭");
        tv.setBackgroundResource(enabled ? R.drawable.bg_v75_setting_toggle_on : R.drawable.bg_v75_setting_toggle_off);
        tv.setTextColor(android.graphics.Color.parseColor(enabled ? "#6EE7B7" : "#94A3B8"));
        tv.setTypeface(null, enabled ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private void applySettingValueStyle(TextView tv, String value, boolean withChevron) {
        if (tv == null) return;
        boolean empty = TextUtils.isEmpty(value);
        if (empty) {
            tv.setText("○ 未设置");
            tv.setBackgroundResource(R.drawable.bg_v75_setting_toggle_off);
            tv.setTextColor(android.graphics.Color.parseColor("#94A3B8"));
            tv.setTypeface(null, android.graphics.Typeface.NORMAL);
        } else {
            tv.setText(withChevron ? (value + " ›") : value);
            tv.setBackgroundResource(R.drawable.bg_v75_setting_value_pill);
            tv.setTextColor(android.graphics.Color.parseColor("#BAE6FD"));
            tv.setTypeface(null, android.graphics.Typeface.BOLD);
        }
    }

    private void applyDnsStatusStyle(TextView tv, int pos) {
        if (tv == null) return;
        String label = (pos >= 0 && pos < OkGoHelper.dnsHttpsList.size())
                ? OkGoHelper.dnsHttpsList.get(pos) : "关闭";
        boolean enabled = pos > 0 && !"关闭".equals(label);
        if (enabled) {
            tv.setText("● " + label);
            tv.setBackgroundResource(R.drawable.bg_v75_setting_toggle_on);
            tv.setTextColor(android.graphics.Color.parseColor("#6EE7B7"));
            tv.setTypeface(null, android.graphics.Typeface.BOLD);
        } else {
            tv.setText("○ 关闭");
            tv.setBackgroundResource(R.drawable.bg_v75_setting_toggle_off);
            tv.setTextColor(android.graphics.Color.parseColor("#94A3B8"));
            tv.setTypeface(null, android.graphics.Typeface.NORMAL);
        }
    }

    private void applyLocalizeStatusStyle(TextView tv, String status) {
        if (tv == null) return;
        String safe = TextUtils.isEmpty(status) ? "未本地化" : status;
        if (safe.contains("同步中")) {
            tv.setText(safe);
            tv.setBackgroundResource(R.drawable.bg_v75_setting_value_pill);
            tv.setTextColor(android.graphics.Color.parseColor("#BAE6FD"));
            tv.setTypeface(null, android.graphics.Typeface.BOLD);
        } else if (safe.contains("已本地化") || safe.contains("已缓存")) {
            tv.setText("● " + safe);
            tv.setBackgroundResource(R.drawable.bg_v75_setting_toggle_on);
            tv.setTextColor(android.graphics.Color.parseColor("#6EE7B7"));
            tv.setTypeface(null, android.graphics.Typeface.BOLD);
        } else {
            tv.setText("○ " + safe);
            tv.setBackgroundResource(R.drawable.bg_v75_setting_toggle_off);
            tv.setTextColor(android.graphics.Color.parseColor("#94A3B8"));
            tv.setTypeface(null, android.graphics.Typeface.NORMAL);
        }
    }

    private void applyStoreHouseStyle(TextView tv, String depotName) {
        if (tv == null) return;
        if (TextUtils.isEmpty(depotName) || "未配置".equals(depotName)) {
            tv.setText("○ 未配置");
            tv.setBackgroundResource(R.drawable.bg_v75_setting_toggle_off);
            tv.setTextColor(android.graphics.Color.parseColor("#94A3B8"));
            tv.setTypeface(null, android.graphics.Typeface.NORMAL);
        } else {
            tv.setText(depotName + " ›");
            tv.setBackgroundResource(R.drawable.bg_v75_setting_value_pill);
            tv.setTextColor(android.graphics.Color.parseColor("#BAE6FD"));
            tv.setTypeface(null, android.graphics.Typeface.BOLD);
        }
    }
}
