package com.github.tvbox.osc.ui.fragment;

import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.os.Handler;
import android.text.TextUtils;
import android.view.View;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.widget.ImageView;
import com.github.tvbox.osc.server.ControlManager;
import com.github.tvbox.osc.ui.tv.QRCodeGen;
import com.github.tvbox.osc.player.V75NightAudioEffect;
import com.github.tvbox.osc.player.V75SmoothGuard;
import com.github.tvbox.osc.util.AppLogRecorder;
import com.github.tvbox.osc.util.LocalConfigManager;
import xyz.doikki.videoplayer.exo.V75HlsPrefetchManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.api.DanmakuApi;
import com.github.tvbox.osc.base.BaseActivity;
import com.github.tvbox.osc.base.BaseLazyFragment;
import com.github.tvbox.osc.bean.IJKCode;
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
import com.github.tvbox.osc.ui.dialog.DanmuApiDialog;
import com.github.tvbox.osc.ui.dialog.SearchRemoteTvDialog;
import com.github.tvbox.osc.ui.dialog.SelectDialog;
import com.github.tvbox.osc.ui.dialog.XWalkInitDialog;
import com.github.tvbox.osc.util.DanmuHelper;
import com.github.tvbox.osc.util.FastClickCheckUtil;
import com.github.tvbox.osc.util.FileUtils;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.HistoryHelper;
import com.github.tvbox.osc.util.LOG;
import com.github.tvbox.osc.util.OkGoHelper;
import com.github.tvbox.osc.util.PlayerHelper;
import com.github.tvbox.osc.viewmodel.SourceViewModel;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.callback.FileCallback;
import com.lzy.okgo.model.Progress;
import com.lzy.okgo.model.Response;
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

import okhttp3.HttpUrl;
import tv.danmaku.ijk.media.player.IjkMediaPlayer;

/**
 * @author pj567
 * @date :2020/12/23
 * @description:
 */
public class ModelSettingFragment extends BaseLazyFragment {
    private static final int REQUEST_LOCAL_CONFIG = 1001;
    private TextView tvDebugOpen;
    private TextView tvMediaCodec;
    private TextView tvParseWebView;
    private TextView tvPlay;
    private TextView tvRender;
    private TextView tvScale;
    private TextView tvApi;
    private TextView tvApiLine;
    private View llApi;
    private View llApiHistory;
    private View llApiLine;
    private TextView tvHomeApi;
    private TextView tvDns;
    private TextView tvHomeRec;
    private TextView tvHistoryNum;
    private TextView tvHistoryMerge;
    private TextView tvSearchView;
    private TextView tvShowPreviewText;
    private TextView tvFastSearchText;
    private TextView tvm3u8AdText;
    private TextView tvAutoSwitchLineText;
    private TextView tvRecStyleText;
    private TextView tvIjkCachePlay;
    private TextView tvHomeDefaultShow;
    private ApiDialog apiDialog;
    private boolean selectLocalLive;
    private TextView tvDanmuOpenText;
    private TextView tvDanmuApiText;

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
        tvFastSearchText = findViewById(R.id.showFastSearchText);
        tvFastSearchText.setText(Hawk.get(HawkConfig.FAST_SEARCH_MODE, true) ? "开启" : "关闭");
        tvm3u8AdText = findViewById(R.id.m3u8AdText);
        applySettingToggleStyle(tvm3u8AdText, Hawk.get(HawkConfig.M3U8_PURIFY, false));
        tvDanmuOpenText = findViewById(R.id.danmuOpenText);
        tvDanmuOpenText.setText(DanmuHelper.isOpen() ? "开启" : "关闭");
        tvDanmuApiText = findViewById(R.id.danmuApiText);
        refreshDanmuApiText();
        tvAutoSwitchLineText = findViewById(R.id.autoSwitchLineText);
        applySettingToggleStyle(tvAutoSwitchLineText, Hawk.get(HawkConfig.AUTO_SWITCH_LINE, true));
        tvRecStyleText = findViewById(R.id.showRecStyleText);
        tvRecStyleText.setText(Hawk.get(HawkConfig.HOME_REC_STYLE, false) ? "是" : "否");
        tvShowPreviewText = findViewById(R.id.showPreviewText);
        tvShowPreviewText.setText(Hawk.get(HawkConfig.SHOW_PREVIEW, false) ? "开启" : "关闭");
        tvDebugOpen = findViewById(R.id.tvDebugOpen);
        tvParseWebView = findViewById(R.id.tvParseWebView);
        tvMediaCodec = findViewById(R.id.tvMediaCodec);
        tvPlay = findViewById(R.id.tvPlay);
        tvRender = findViewById(R.id.tvRenderType);
        tvScale = findViewById(R.id.tvScaleType);
        llApi = findViewById(R.id.llApi);
        llApiHistory = findViewById(R.id.llApiHistory);
        llApiLine = findViewById(R.id.llApiLine);
        tvApi = findViewById(R.id.tvApi);
        tvApiLine = findViewById(R.id.tvApiLine);
        tvHomeApi = findViewById(R.id.tvHomeApi);
        tvDns = findViewById(R.id.tvDns);
        tvHomeRec = findViewById(R.id.tvHomeRec);
        tvHistoryNum = findViewById(R.id.tvHistoryNum);
        tvHistoryMerge = findViewById(R.id.tvHistoryMerge);
        tvSearchView = findViewById(R.id.tvSearchView);
        tvIjkCachePlay = findViewById(R.id.tvIjkCachePlay);
        tvMediaCodec.setText(Hawk.get(HawkConfig.IJK_CODEC, "硬解码"));
        tvDebugOpen.setText(Hawk.get(HawkConfig.DEBUG_OPEN, false) ? "已打开" : "已关闭");
        tvParseWebView.setText(Hawk.get(HawkConfig.PARSE_WEBVIEW, true) ? "系统自带" : "XWalkView");
        applySettingValueStyle(tvApi, Hawk.get(HawkConfig.API_URL, ""), false);
        refreshApiLineText();

        applyDnsStatusStyle(tvDns, Hawk.get(HawkConfig.DOH_URL, 0));
        applySettingValueStyle(tvHomeRec, getHomeRecName(Hawk.get(HawkConfig.HOME_REC, HawkConfig.DEFAULT_HOME_REC)), true);
        applySettingValueStyle(tvHistoryNum, HistoryHelper.getHistoryNumName(Hawk.get(HawkConfig.HISTORY_NUM, 0)), true);
        applySettingToggleStyle(tvHistoryMerge, Hawk.get(HawkConfig.HISTORY_MERGE, false));
        tvSearchView.setText(getSearchView(Hawk.get(HawkConfig.SEARCH_VIEW, 0)));
        applySettingValueStyle(tvHomeApi, ApiConfig.get().getHomeSourceBean().getName(), true);
        applySettingValueStyle(tvScale, PlayerHelper.getScaleName(Hawk.get(HawkConfig.PLAY_SCALE, 0)), true);
        applySettingValueStyle(tvPlay, PlayerHelper.getPlayerName(Hawk.get(HawkConfig.PLAY_TYPE, 2)), true);
        tvRender.setText(PlayerHelper.getRenderName(Hawk.get(HawkConfig.PLAY_RENDER, 0)));
        tvIjkCachePlay.setText(Hawk.get(HawkConfig.IJK_CACHE_PLAY, false) ? "开启" : "关闭");
        tvHomeDefaultShow = findViewById(R.id.tvHomeText);
        tvHomeDefaultShow.setText(Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false) ? "直播" : "点播");
        findViewById(R.id.llDebug).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                Hawk.put(HawkConfig.DEBUG_OPEN, !Hawk.get(HawkConfig.DEBUG_OPEN, false));
                tvDebugOpen.setText(Hawk.get(HawkConfig.DEBUG_OPEN, false) ? "已打开" : "已关闭");
            }
        });
        findViewById(R.id.llParseWebVew).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                boolean useSystem = !Hawk.get(HawkConfig.PARSE_WEBVIEW, true);
                Hawk.put(HawkConfig.PARSE_WEBVIEW, useSystem);
                tvParseWebView.setText(Hawk.get(HawkConfig.PARSE_WEBVIEW, true) ? "系统自带" : "XWalkView");
                if (!useSystem) {
                    Toast.makeText(mContext, "注意: XWalkView只适用于部分低Android版本，Android5.0以上推荐使用系统自带", Toast.LENGTH_LONG).show();
                    XWalkInitDialog dialog = new XWalkInitDialog(mContext);
                    dialog.setOnListener(new XWalkInitDialog.OnListener() {
                        @Override
                        public void onchange() {
                        }
                    });
                    dialog.show();
                }
            }
        });
        findViewById(R.id.llBackup).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                BackupDialog dialog = new BackupDialog(mActivity);
                dialog.show();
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
        final TextView tvStoreHouse = findViewById(R.id.tvStoreHouse);
        final TextView tvDebugLogSize = findViewById(R.id.tvDebugLogSize);
        if (tvDebugLogSize != null) {
            tvDebugLogSize.setText(AppLogRecorder.get().getReadableSize() + " ›");
        }
        final ArrayList<String> initDepots = Hawk.get("v75_storehouse_list", new ArrayList<String>());
        if (tvStoreHouse != null) {
            if (initDepots == null || initDepots.isEmpty()) {
                applyStoreHouseStyle(tvStoreHouse, "");
            } else {
                String activeDepotUrl = Hawk.get("v75_storehouse_active", "");
                String activeName = HistoryHelper.getApiLineName(initDepots.get(0));
                for (String d : initDepots) {
                    if (HistoryHelper.getApiLineUrl(d).equals(activeDepotUrl)) {
                        activeName = HistoryHelper.getApiLineName(d);
                        break;
                    }
                }
                applyStoreHouseStyle(tvStoreHouse, TextUtils.isEmpty(activeName) ? "多仓" : activeName);
            }
        }
        View llStoreHouse = findViewById(R.id.llStoreHouse);
        if (llStoreHouse != null) {
            llStoreHouse.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    final ArrayList<String> depots = Hawk.get("v75_storehouse_list", new ArrayList<String>());
                    if (depots == null || depots.isEmpty()) {
                        Toast.makeText(mContext, "当前未导入多仓(storeHouse)配置", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    final String[] names = new String[depots.size()];
                    String activeUrl = Hawk.get("v75_storehouse_active", "");
                    int checked = 0;
                    for (int i = 0; i < depots.size(); i++) {
                        String name = HistoryHelper.getApiLineName(depots.get(i));
                        String url = HistoryHelper.getApiLineUrl(depots.get(i));
                        names[i] = TextUtils.isEmpty(name) ? url : name;
                        if (url.equals(activeUrl)) checked = i;
                    }
                    new AlertDialog.Builder(mContext)
                            .setTitle("选择仓库 (storeHouse)")
                            .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    dialog.dismiss();
                                    String chosenUrl = HistoryHelper.getApiLineUrl(depots.get(which));
                                    Hawk.put("v75_storehouse_active", chosenUrl);
                                    Hawk.put(HawkConfig.API_URL, chosenUrl);
                                    applyStoreHouseStyle(tvStoreHouse, names[which]);
                                    Toast.makeText(mContext, "已切换仓库: " + names[which] + "，返回主页生效", Toast.LENGTH_SHORT).show();
                                }
                            })
                            .show();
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
                    LinearLayout box = new LinearLayout(mContext);
                    box.setOrientation(LinearLayout.VERTICAL);
                    box.setGravity(Gravity.CENTER_HORIZONTAL);
                    box.setPadding(36, 36, 36, 20);
                    if (qr != null) {
                        ImageView iv = new ImageView(mContext);
                        iv.setImageBitmap(qr);
                        box.addView(iv, new LinearLayout.LayoutParams(420, 420));
                    }
                    TextView tip = new TextView(mContext);
                    tip.setText("手机扫码或局域网浏览器打开下载完整日志\n" + url + "\n当前日志大小：" + AppLogRecorder.get().getReadableSize());
                    tip.setGravity(Gravity.CENTER);
                    tip.setPadding(0, 20, 0, 0);
                    box.addView(tip);
                    new AlertDialog.Builder(mContext)
                            .setTitle("调试日志（扫码下载）")
                            .setView(box)
                            .setNeutralButton("清空日志", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    AppLogRecorder.get().clear();
                                    if (tvDebugLogSize != null) tvDebugLogSize.setText(AppLogRecorder.get().getReadableSize() + " ›");
                                    Toast.makeText(mContext, "调试日志已清空", Toast.LENGTH_SHORT).show();
                                }
                            })
                            .setPositiveButton("关闭", null)
                            .show();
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

        final TextView tvNightAudio = findViewById(R.id.tvNightAudio);
        if (tvNightAudio != null) {
            tvNightAudio.setText(V75NightAudioEffect.isEnabled() ? "开启" : "关闭");
        }
        View llNightAudio = findViewById(R.id.llNightAudio);
        if (llNightAudio != null) {
            llNightAudio.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean next = !V75NightAudioEffect.isEnabled();
                    V75NightAudioEffect.setEnabled(next);
                    if (tvNightAudio != null) tvNightAudio.setText(next ? "开启" : "关闭");
                    AppLogRecorder.get().record("NightAudio", "User toggled night DRC mode: " + next);
                    Toast.makeText(mContext, next ? "夜间防爆音已开启（下次起播生效）" : "夜间防爆音已关闭", Toast.LENGTH_SHORT).show();
                }
            });
        }
        final TextView tvLocalizeConfig = findViewById(R.id.tvLocalizeConfig);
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
                    AlertDialog.Builder builder = new AlertDialog.Builder(mActivity)
                            .setTitle("配置本地化（极速秒开）")
                            .setMessage("当前状态：" + status + "\n当前接口：" + currentUrl
                                    + "\n\n点击「立即本地化」将一次性拉取当前配置与主爬虫包固化到本地，下次启动优先读取本地快照，无需等待网络。")
                            .setPositiveButton("立即本地化", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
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
                            })
                            .setNegativeButton("关闭", null);
                    if (LocalConfigManager.isEnabled()) {
                        builder.setNeutralButton("清除本地化", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                LocalConfigManager.clearLocalConfig(mContext);
                                applyLocalizeStatusStyle(tvLocalizeConfig, LocalConfigManager.getStatusLabel(mContext, Hawk.get(HawkConfig.API_URL, "")));
                                Toast.makeText(mContext, "已清除本地化快照，下次启动将联网拉取", Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                    builder.show();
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
                    SelfTestDialog.show(mContext, new Runnable() {
                        @Override
                        public void run() {
                            if (tvDebugLogSize != null) {
                                tvDebugLogSize.setText(AppLogRecorder.get().getReadableSize() + " ›");
                            }
                        }
                    });
                }
            });
        }

        findViewById(R.id.llAbout).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                AboutDialog dialog = new AboutDialog(mActivity);
                dialog.show();
            }
        });
        findViewById(R.id.llWp).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                if (!ApiConfig.get().wallpaper.isEmpty())
                    OkGo.<File>get(ApiConfig.get().wallpaper).execute(new FileCallback(requireActivity().getFilesDir().getAbsolutePath(), "wp") {
                        @Override
                        public void onSuccess(Response<File> response) {
                            ((BaseActivity) requireActivity()).changeWallpaper(true);
                        }

                        @Override
                        public void onError(Response<File> response) {
                            super.onError(response);
                        }

                        @Override
                        public void downloadProgress(Progress progress) {
                            super.downloadProgress(progress);
                        }
                    });
            }
        });
        findViewById(R.id.llWpRecovery).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                File wp = new File(requireActivity().getFilesDir().getAbsolutePath() + "/wp");
                if (wp.exists())
                    wp.delete();
                ((BaseActivity) requireActivity()).changeWallpaper(true);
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
                            applySettingValueStyle(tvHomeApi, ApiConfig.get().getHomeSourceBean().getName(), true);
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
                    dialog.show();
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
                dialog.show();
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
                        refreshApiLineText();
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
                        refreshApiLineText();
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
                dialog.show();
            }
        });

        findViewById(R.id.llApiLine).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ArrayList<String> apiLines = Hawk.get(HawkConfig.API_LINE_LIST, new ArrayList<String>());
                if (apiLines.isEmpty()) {
                    Toast.makeText(mContext, "线路列表为空", Toast.LENGTH_SHORT).show();
                    return;
                }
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
                        if (newApi.isEmpty()) {
                            return;
                        }
                        Hawk.put(HawkConfig.API_URL, newApi);
                        Hawk.put(HawkConfig.LIVE_API_URL, newApi);
                        HistoryHelper.setLiveApiHistory(newApi);
                        applySettingValueStyle(tvApi, newApi, false);
                        refreshApiLineText();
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
                dialog.show();
            }
        });


        findViewById(R.id.llMediaCodec).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                List<IJKCode> ijkCodes = ApiConfig.get().getIjkCodes();
                if (ijkCodes == null || ijkCodes.size() == 0)
                    return;
                FastClickCheckUtil.check(v);

                int defaultPos = 0;
                String ijkSel = Hawk.get(HawkConfig.IJK_CODEC, "硬解码");
                for (int j = 0; j < ijkCodes.size(); j++) {
                    if (ijkSel.equals(ijkCodes.get(j).getName())) {
                        defaultPos = j;
                        break;
                    }
                }

                SelectDialog<IJKCode> dialog = new SelectDialog<>(mActivity);
                dialog.setTip("请选择IJK解码");
                dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<IJKCode>() {
                    @Override
                    public void click(IJKCode value, int pos) {
                        value.selected(true);
                        tvMediaCodec.setText(value.getName());
                    }

                    @Override
                    public String getDisplay(IJKCode val) {
                        return val.getName();
                    }
                }, new DiffUtil.ItemCallback<IJKCode>() {
                    @Override
                    public boolean areItemsTheSame(@NonNull @NotNull IJKCode oldItem, @NonNull @NotNull IJKCode newItem) {
                        return oldItem == newItem;
                    }

                    @Override
                    public boolean areContentsTheSame(@NonNull @NotNull IJKCode oldItem, @NonNull @NotNull IJKCode newItem) {
                        return oldItem.getName().equals(newItem.getName());
                    }
                }, ijkCodes, defaultPos);
                dialog.show();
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
                dialog.show();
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
                dialog.show();
            }
        });
        findViewById(R.id.llRender).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                int defaultPos = Hawk.get(HawkConfig.PLAY_RENDER, 0);
                ArrayList<Integer> renders = new ArrayList<>();
                renders.add(0);
                renders.add(1);
                SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
                dialog.setTip("请选择默认渲染方式");
                dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
                    @Override
                    public void click(Integer value, int pos) {
                        Hawk.put(HawkConfig.PLAY_RENDER, value);
                        tvRender.setText(PlayerHelper.getRenderName(value));
                        PlayerHelper.init();
                    }

                    @Override
                    public String getDisplay(Integer val) {
                        return PlayerHelper.getRenderName(val);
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
                dialog.show();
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
                dialog.show();
            }
        });
        findViewById(R.id.llSearchView).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                int defaultPos = Hawk.get(HawkConfig.SEARCH_VIEW, 0);
                ArrayList<Integer> types = new ArrayList<>();
                types.add(0);
                types.add(1);
                SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
                dialog.setTip("请选择搜索视图");
                dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
                    @Override
                    public void click(Integer value, int pos) {
                        Hawk.put(HawkConfig.SEARCH_VIEW, value);
                        tvSearchView.setText(getSearchView(value));
                    }

                    @Override
                    public String getDisplay(Integer val) {
                        return getSearchView(val);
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
                dialog.show();
            }
        });
        SettingActivity.callback = new SettingActivity.DevModeCallback() {
            @Override
            public void onChange() {
                findViewById(R.id.llDebug).setVisibility(View.VISIBLE);
            }
        };

        findViewById(R.id.showPreview).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                Hawk.put(HawkConfig.SHOW_PREVIEW, !Hawk.get(HawkConfig.SHOW_PREVIEW, false));
                tvShowPreviewText.setText(Hawk.get(HawkConfig.SHOW_PREVIEW, false) ? "开启" : "关闭");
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
                dialog.show();
            }
        });
        findViewById(R.id.showFastSearch).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                Hawk.put(HawkConfig.FAST_SEARCH_MODE, !Hawk.get(HawkConfig.FAST_SEARCH_MODE, true));
                tvFastSearchText.setText(Hawk.get(HawkConfig.FAST_SEARCH_MODE, true) ? "开启" : "关闭");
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
        findViewById(R.id.danmuOpen).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                boolean open = !DanmuHelper.isOpen();
                DanmuHelper.setOpen(open);
                tvDanmuOpenText.setText(open ? "开启" : "关闭");
                EventBus.getDefault().post(new RefreshEvent(RefreshEvent.TYPE_SET_DANMU_SETTINGS, open));
            }
        });
        findViewById(R.id.danmuApi).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                DanmuApiDialog dialog = new DanmuApiDialog(mActivity);
                dialog.setOnListener(new DanmuApiDialog.OnListener() {
                    @Override
                    public void onChange(String api) {
                        refreshDanmuApiText();
                    }
                });
                dialog.show();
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
        findViewById(R.id.llHomeRecStyle).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                Hawk.put(HawkConfig.HOME_REC_STYLE, !Hawk.get(HawkConfig.HOME_REC_STYLE, false));
                tvRecStyleText.setText(Hawk.get(HawkConfig.HOME_REC_STYLE, false) ? "是" : "否");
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

        //下次进入
        findViewById(R.id.tvHomeLive).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FastClickCheckUtil.check(v);
                Hawk.put(HawkConfig.DEFAULT_LOAD_LIVE, !Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false));
                tvHomeDefaultShow.setText(Hawk.get(HawkConfig.DEFAULT_LOAD_LIVE, false) ? "直播" : "点播");
            }
        });

        findViewById(R.id.llIjkCachePlay).setOnClickListener((view -> onClickIjkCachePlay(view)));
        findViewById(R.id.llClearCache).setOnClickListener((view -> onClickClearCache(view)));
    }

    private void restartAppAfterConfigChanged() {
        Toast.makeText(mContext, "配置已切换,即将重新加载!", Toast.LENGTH_SHORT).show();
        clearConfigSwitchCache();
        new Handler().postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mActivity != null && !mActivity.isFinishing()) {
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
        Toast.makeText(mContext, "缓存已清空,即将回到主页!", Toast.LENGTH_LONG).show();
        new Handler().postDelayed(new Runnable() {
            @Override
            public void run() {
                restartApp();
            }
        }, 2500);
    }

    private void refreshApiLineText() {
        if (tvApiLine == null) return;
        ArrayList<String> apiLines = Hawk.get(HawkConfig.API_LINE_LIST, new ArrayList<String>());
        String current = Hawk.get(HawkConfig.API_URL, "");
        boolean showLine = HistoryHelper.isApiLineUrl(current);
        if (llApiLine != null) {
            llApiLine.setVisibility(showLine ? View.VISIBLE : View.GONE);
        }
        updateApiRowWeight(showLine);
        String lineName = "";
        if (showLine) {
            for (String apiLine : apiLines) {
                if (current.equals(HistoryHelper.getApiLineUrl(apiLine))) {
                    lineName = HistoryHelper.getApiLineName(apiLine);
                    break;
                }
            }
        }
        tvApiLine.setText(lineName);
    }

    private void refreshDanmuApiText() {
        if (tvDanmuApiText == null) return;
        if (DanmakuApi.isUseDefault()) {
            tvDanmuApiText.setText("默认");
            return;
        }
        String custom = Hawk.get(HawkConfig.DANMU_API, "");
        if (!custom.isEmpty()) {
            tvDanmuApiText.setText("自定义");
            return;
        }
        String config = ApiConfig.get().getDanmaku();
        tvDanmuApiText.setText(config.isEmpty() ? "默认" : "接口");
    }

    private void updateApiRowWeight(boolean showLine) {
        // V75 E1 竖向分组卡片布局中每行卡片均为等高独立行，不再动态写入 Horizontal weight 避免纵向异常拉伸
    }

    private void restartApp() {
        if (mContext == null) return;
        Intent intent = mContext.getPackageManager().getLaunchIntentForPackage(mContext.getPackageName());
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
            System.exit(0);
        }
    }

    private void onClickIjkCachePlay(View v) {
        FastClickCheckUtil.check(v);
        Hawk.put(HawkConfig.IJK_CACHE_PLAY, !Hawk.get(HawkConfig.IJK_CACHE_PLAY, false));
        tvIjkCachePlay.setText(Hawk.get(HawkConfig.IJK_CACHE_PLAY, false) ? "开启" : "关闭");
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
                if (mActivity != null) {
                    mActivity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            restartAppAfterCacheCleared();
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

    @Override
    public void onDestroyView() {
        if (v75ClockHandler != null && v75ClockRunnable != null) {
            v75ClockHandler.removeCallbacks(v75ClockRunnable);
        }
        v75ClockHandler = null;
        v75ClockRunnable = null;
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

    String getSearchView(int type) {
        if (type == 0) {
            return "文字列表";
        } else {
            return "缩略图";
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
