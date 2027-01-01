package com.github.tvbox.osc.player.controller;

import android.app.Activity;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Message;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.webkit.WebView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;

import com.chad.library.adapter.base.BaseQuickAdapter;
import com.github.tvbox.osc.R;
import com.github.tvbox.osc.api.ApiConfig;
import com.github.tvbox.osc.base.App;
import com.github.tvbox.osc.bean.IJKCode;
import com.github.tvbox.osc.bean.ParseBean;
import com.github.tvbox.osc.bean.SourceBean;
import com.github.tvbox.osc.server.ControlManager;
import com.github.tvbox.osc.server.RemoteServer;
import com.github.tvbox.osc.subtitle.widget.SimpleSubtitleView;
import android.util.TypedValue;
import com.google.android.exoplayer2.ui.CaptionStyleCompat;
import com.google.android.exoplayer2.ui.SubtitleView;
import com.github.tvbox.osc.ui.adapter.ParseAdapter;
import com.github.tvbox.osc.ui.adapter.SelectDialogAdapter;
import com.github.tvbox.osc.player.V75AudioPreset;
import com.github.tvbox.osc.player.V75VideoEnhance;
import com.github.tvbox.osc.ui.dialog.SelectDialog;
import com.github.tvbox.osc.ui.dialog.V75EnhanceDrawerDialog;
import com.github.tvbox.osc.ui.dialog.V75PlayerMoreDialog;
import com.github.tvbox.osc.util.FastClickCheckUtil;
import com.github.tvbox.osc.util.DanmuHelper;
import com.github.tvbox.osc.util.HawkConfig;
import com.github.tvbox.osc.util.LOG;
import com.github.tvbox.osc.util.M3u8;
import com.github.tvbox.osc.util.PlayerHelper;
import com.github.tvbox.osc.util.ScreenUtils;
import com.github.tvbox.osc.util.SubtitleHelper;
import com.github.tvbox.osc.util.VideoParseRuler;
import com.github.tvbox.osc.util.thunder.Jianpian;
import com.github.tvbox.osc.util.thunder.Thunder;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.callback.AbsCallback;
import com.lzy.okgo.model.HttpHeaders;
import com.lzy.okgo.model.Response;
import com.orhanobut.hawk.Hawk;
import com.owen.tvrecyclerview.widget.TvRecyclerView;
import com.owen.tvrecyclerview.widget.V7LinearLayoutManager;

import org.jetbrains.annotations.NotNull;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.xwalk.core.XWalkView;

import java.io.UnsupportedEncodingException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import java.util.Date;
import java.util.Map;
import java.util.Locale;

import xyz.doikki.videoplayer.player.VideoView;

import static xyz.doikki.videoplayer.util.PlayerUtils.stringForTime;
import static xyz.doikki.videoplayer.util.PlayerUtils.safeTimeMs;

public class VodController extends BaseController {
    private static final float PORTRAIT_EPISODE_SWIPE_DP = 80f;
    private static final long PORTRAIT_EPISODE_TITLE_SHOW_MS = 3000L;
    private boolean portraitEpisodeSwipeTriggered;
    private final Runnable portraitEpisodeTitleRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isBottomVisible()) mTopRoot1.setVisibility(GONE);
        }
    };

    public VodController(@NonNull @NotNull Context context) {
        super(context);
        mHandlerCallback = new HandlerCallback() {
            @Override
            public void callback(Message msg) {
                switch (msg.what) {
                    case 1000: { // seek 刷新
                        hidePauseRoot();
                        mProgressRoot.setVisibility(VISIBLE);
                        break;
                    }
                    case 1001: { // seek 关闭
                        mProgressRoot.setVisibility(GONE);
                        if (videoPlayState == VideoView.STATE_PAUSED && !isBottomVisible()) {
                            syncPauseDockMeta();
                            showPauseRoot();
                            mPlayTitle.setVisibility(VISIBLE);
                        }
                        break;
                    }
                    case 1002: { // 显示底部菜单
                        updateDanmuSearchUiBtn();
                        hidePauseRoot();
                        mPlayTitle.setVisibility(GONE);
                        mBottomRoot.setVisibility(VISIBLE);
                        setPauseOverlaySuppressed(true);
                        mTopRoot1.setVisibility(VISIBLE);
                        mTopRoot2.setVisibility(VISIBLE);
                        mPlayLoadNetSpeedRightTop.setVisibility(GONE);
                        net_play_speed.setVisibility(VISIBLE);
                        mPlayPauseTime.setVisibility(VISIBLE);
                        seekTime.setVisibility(GONE);
                        boolean isPortrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
                        backBtn.setVisibility(ScreenUtils.isTv(context) || isPortrait ? INVISIBLE : VISIBLE);
                        showLockView();
                        final boolean focusMore = pendingFocusMoreBtn;
                        pendingFocusMoreBtn = false;
                        mBottomRoot.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isBottomVisible()) return;
                                if (focusMore && mMoreBtn != null && mMoreBtn.getVisibility() == VISIBLE) {
                                    mMoreBtn.requestFocus();
                                } else if (mNextBtn != null && mNextBtn.getVisibility() == VISIBLE) {
                                    mNextBtn.requestFocus();
                                } else if (mPreBtn != null && mPreBtn.getVisibility() == VISIBLE) {
                                    mPreBtn.requestFocus();
                                } else if (mMoreBtn != null && mMoreBtn.getVisibility() == VISIBLE) {
                                    mMoreBtn.requestFocus();
                                } else if (mSeekBar != null && mSeekBar.isEnabled()) {
                                    mSeekBar.requestFocus();
                                }
                            }
                        });
                        break;
                    }
                    case 1003: { // 隐藏底部菜单
                        mBottomRoot.setVisibility(GONE);
                        setPauseOverlaySuppressed(false);
                        mTopRoot1.setVisibility(GONE);
                        mPlayLoadNetSpeedRightTop.setVisibility(GONE);
                        if (videoPlayState == VideoView.STATE_PAUSED && mProgressRoot.getVisibility() != VISIBLE) {
                            syncPauseDockMeta();
                            showPauseRoot();
                            mPlayTitle.setVisibility(VISIBLE);
                        } else {
                            hidePauseRoot();
                            mPlayTitle.setVisibility(GONE);
                        }
                        backBtn.setVisibility(INVISIBLE);
                        mHandler.removeCallbacks(lockRunnable);
                        if (mLockView != null) {
                            mLockView.setVisibility(INVISIBLE);
                        }
                        break;
                    }
                    case 1004: { // 设置速度
                        if (isInPlaybackState()) {
                            try {
                                float speed = (float) mPlayerConfig.getDouble("sp");
                                mControlWrapper.setSpeed(speed);
                            } catch (JSONException e) {
                                e.printStackTrace();
                            }
                        } else
                            mHandler.sendEmptyMessageDelayed(1004, 100);
                        break;
                    }
                }
            }
        };
    }

    @Override
    public boolean onDown(MotionEvent e) {
        portraitEpisodeSwipeTriggered = false;
        return super.onDown(e);
    }

    @Override
    public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
        if (isPortraitEpisodeSwipe(e1, e2)) {
            if (!portraitEpisodeSwipeTriggered && Math.abs(e2.getY() - e1.getY()) >= portraitEpisodeSwipeThreshold()) {
                portraitEpisodeSwipeTriggered = true;
                if (listener != null) {
                    if (e2.getY() < e1.getY()) listener.playNext(false);
                    else listener.playPre();
                    showPortraitEpisodeTitle();
                }
            }
            return true;
        }
        return super.onScroll(e1, e2, distanceX, distanceY);
    }

    private boolean isPortraitEpisodeSwipe(MotionEvent e1, MotionEvent e2) {
        if (e1 == null || e2 == null || !canHandleGesture(e1)) return false;
        if (getResources().getConfiguration().orientation != Configuration.ORIENTATION_PORTRAIT) return false;
        return Math.abs(e2.getY() - e1.getY()) > Math.abs(e2.getX() - e1.getX());
    }

    private float portraitEpisodeSwipeThreshold() {
        return getResources().getDisplayMetrics().density * PORTRAIT_EPISODE_SWIPE_DP;
    }

    private void showPortraitEpisodeTitle() {
        if (isBottomVisible()) return;
        mHandler.removeCallbacks(portraitEpisodeTitleRunnable);
        mTopRoot1.setVisibility(VISIBLE);
        mHandler.postDelayed(portraitEpisodeTitleRunnable, PORTRAIT_EPISODE_TITLE_SHOW_MS);
    }

    SeekBar mSeekBar;
    TextView mCurrentTime;
    TextView mTotalTime;
    boolean mIsDragging;
    private boolean mSeekBarKeyTracking;
    LinearLayout mProgressRoot;
    TextView mProgressText;
    TextView mSeekDelta;
    TextView mSeekHint;
    android.widget.ProgressBar mSeekProgressBar;
    TextView mPauseCurrTime;
    TextView mPauseTotalTime;
    TextView mPauseVideoSize;
    TextView mPauseBufferSpeed;
    TextView mBottomBufferSpeed;
    TextView mBottomTelemetry;
    private static final long BACK_EXIT_INTERVAL_MS = 2000L;
    private long lastBackExitTime = 0L;
    private Toast backExitToast;
    TextView mPauseClock;
    android.widget.ProgressBar mPauseProgressBar;
    private boolean pendingFocusMoreBtn = false;
    ImageView mProgressIcon;
    ImageView mLockView;
    LinearLayout mBottomRoot;
    LinearLayout mPlayBtnGroup;
    LinearLayout mTopRoot1;
    LinearLayout mTopRoot2;
    LinearLayout mParseRoot;
    TvRecyclerView mGridParseView;
    TextView mPlayTitle;
    TextView mPlayTitle1;
    TextView mPlayLabel;
    TextView mPlayLoadNetSpeedRightTop;
    TextView mNextBtn;
    TextView mPreBtn;
    TextView mPlayerScaleBtn;
    TextView mEpisodeBtn;
    TextView mAudioPresetBtn;
    TextView mVideoEnhanceBtn;
    public TextView mPlayerSpeedBtn;
    TextView mPlayerBtn;
    TextView mPlayerIJKBtn;
    TextView mPlayerRetry;
    TextView mPlayrefresh;
    public TextView mPlayerTimeStartEndText;
    public TextView mPlayerTimeStartBtn;
    public TextView mPlayerTimeSkipBtn;
    public TextView mPlayerTimeResetBtn;
    TextView mPlayPauseTime;
    TextView mPlayLoadNetSpeed;
    TextView mVideoSize;
    public SimpleSubtitleView mSubtitleView;
    public SimpleSubtitleView mLyricView;
    public SubtitleView mExoSubtitleView;
    TextView mZimuBtn;
    TextView mAudioTrackBtn;
    TextView mVideoTrackBtn;
    TextView mDanmuSettingBtn;
    TextView mDanmuSearchUiBtn;
    public TextView mLandscapePortraitBtn;
    private View backBtn;//返回键
    private boolean isClickBackBtn;
    TextView seekTime; //右上角进度时间显示
    TextView mScreenDisplay; //增加屏显开关
    LinearLayout tv_screen_display; //增加屏显布局
    TextView mCastBtn;
    TextView mMoreBtn;
    TextView net_play_speed;
    private boolean hasDanmu = false;
    private boolean showParse;

    LockRunnable lockRunnable = new LockRunnable();
    private boolean isLock = false;
    private boolean previewMode = false;
    Handler myHandle;
    Runnable myRunnable;
    int myHandleSeconds = 10000;//闲置多少毫秒秒关闭底栏  默认6秒

    int videoPlayState = 0;

    private final Runnable myRunnable2 = new Runnable() {
        @SuppressLint("SetTextI18n")
        @Override
        public void run() {
            Date date = new Date();
            @SuppressLint("SimpleDateFormat") SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm");
            String clockStr = timeFormat.format(date);
            mPlayPauseTime.setText(clockStr);
            if (mPauseClock != null) {
                mPauseClock.setText(clockStr);
            }
            long mSpeed = mControlWrapper.getTcpSpeed();
            String speed = PlayerHelper.getDisplaySpeed(mSpeed,false);
            String speedBps = PlayerHelper.getDisplaySpeedBps(mSpeed,true);
            mPlayLoadNetSpeedRightTop.setText(speedBps);
            mPlayLoadNetSpeed.setText(speed);
            net_play_speed.setText(speedBps);
            updateBufferSpeedPill(mSpeed);
            int[] mVideoSizes = mControlWrapper.getVideoSize();
            int vw = mVideoSizes != null && mVideoSizes.length > 0 ? mVideoSizes[0] : 0;
            int vh = mVideoSizes != null && mVideoSizes.length > 1 ? mVideoSizes[1] : 0;
            updateVideoTelemetryViews(vw, vh);

            mHandler.postDelayed(this, 1000);
        }
    };
    
    private void showLockView() {
        if (previewMode || getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) isLock = false;
            mHandler.removeCallbacks(lockRunnable);
            if (mLockView != null) {
                mLockView.setVisibility(INVISIBLE);
            }
            return;
        }
        mLockView.setVisibility(ScreenUtils.isTv(getContext()) ? INVISIBLE : VISIBLE);
        mHandler.removeCallbacks(lockRunnable);
        if (isLock) {
            mHandler.postDelayed(lockRunnable, 3000);
        }
    }

    public void setPreviewMode(boolean previewMode) {
        this.previewMode = previewMode;
        mHandler.removeCallbacks(lockRunnable);
        if (mLockView != null) {
            mLockView.setVisibility(INVISIBLE);
        }
    }

    @Override
    protected void initView() {
        super.initView();
        mCurrentTime = findViewById(R.id.curr_time);
        mTotalTime = findViewById(R.id.total_time);
        mPlayTitle = findViewById(R.id.tv_info_name);
        mPlayTitle1 = findViewById(R.id.tv_info_name1);
        mPlayLabel = findViewById(R.id.play_label);
        mPlayLoadNetSpeedRightTop = findViewById(R.id.tv_play_load_net_speed_right_top);
        mSeekBar = findViewById(R.id.seekBar);
        CircleThumbDrawable seekThumb = new CircleThumbDrawable(getContext());
        mSeekBar.setThumb(seekThumb);
        mSeekBar.setThumbOffset(seekThumb.getIntrinsicWidth() / 2);
        mProgressRoot = findViewById(R.id.tv_progress_container);
        mProgressIcon = findViewById(R.id.tv_progress_icon);
        mProgressText = findViewById(R.id.tv_progress_text);
        mSeekDelta = findViewById(R.id.tv_seek_delta);
        mSeekHint = findViewById(R.id.tv_seek_hint);
        mSeekProgressBar = findViewById(R.id.pb_seek_progress);
        mPauseCurrTime = findViewById(R.id.tv_pause_curr_time);
        mPauseTotalTime = findViewById(R.id.tv_pause_total_time);
        mPauseVideoSize = findViewById(R.id.tv_pause_videosize);
        mPauseBufferSpeed = findViewById(R.id.tv_pause_buffer_speed);
        mBottomBufferSpeed = findViewById(R.id.tv_bottom_buffer_speed);
        mBottomTelemetry = findViewById(R.id.tv_bottom_telemetry);
        mPauseClock = findViewById(R.id.tv_pause_clock);
        mPauseProgressBar = findViewById(R.id.pb_pause_progress);
        mBottomRoot = findViewById(R.id.bottom_container);
        mTopRoot1 = findViewById(R.id.tv_top_l_container);
        mTopRoot2 = findViewById(R.id.tv_top_r_container);
        mPlayBtnGroup = findViewById(R.id.play_btn_group);
        tv_screen_display = findViewById(R.id.tv_screen_display);
        net_play_speed = findViewById(R.id.net_play_speed);
        mParseRoot = findViewById(R.id.parse_root);
        mGridParseView = findViewById(R.id.mGridParseView);
        mPlayerRetry = findViewById(R.id.play_retry);
        mPlayrefresh = findViewById(R.id.play_refresh);
        mNextBtn = findViewById(R.id.play_next);
        mPreBtn = findViewById(R.id.play_pre);
        mPlayerScaleBtn = findViewById(R.id.play_scale);
        mEpisodeBtn = findViewById(R.id.play_episode_btn);
        mAudioPresetBtn = findViewById(R.id.play_audio_preset);
        mVideoEnhanceBtn = findViewById(R.id.play_video_enhance);
        if (mAudioPresetBtn != null) {
            mAudioPresetBtn.setText("视听增强");
            mAudioPresetBtn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    showEnhanceDrawerDialog();
                }
            });
        }
        if (mVideoEnhanceBtn != null) {
            mVideoEnhanceBtn.setVisibility(View.GONE);
            mVideoEnhanceBtn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    showEnhanceDrawerDialog();
                }
            });
        }
        if (mEpisodeBtn != null) {
            mEpisodeBtn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    hideBottom();
                    if (listener != null) listener.showEpisodeDialog();
                }
            });
        }
        mPlayerSpeedBtn = findViewById(R.id.play_speed);
        mPlayerBtn = findViewById(R.id.play_player);
        mPlayerIJKBtn = findViewById(R.id.play_ijk);
        mPlayerTimeStartEndText = findViewById(R.id.play_time_start_end_text);
        mPlayerTimeStartBtn = findViewById(R.id.play_time_start);
        mPlayerTimeSkipBtn = findViewById(R.id.play_time_end);
        mPlayerTimeResetBtn = findViewById(R.id.play_time_reset);
        mPlayPauseTime = findViewById(R.id.tv_sys_time);
        mPlayLoadNetSpeed = findViewById(R.id.tv_play_load_net_speed);
        mVideoSize = findViewById(R.id.tv_videosize);
        mSubtitleView = findViewById(R.id.subtitle_view);
        mLyricView = findViewById(R.id.lyric_view);
        mExoSubtitleView = findViewById(R.id.exo_subtitle_view);
        mZimuBtn = findViewById(R.id.zimu_select);
        mAudioTrackBtn = findViewById(R.id.audio_track_select);
        mVideoTrackBtn = findViewById(R.id.video_track_select);
        mDanmuSettingBtn = findViewById(R.id.danmu_setting);
        mDanmuSearchUiBtn = findViewById(R.id.danmu_search_ui);
        mLandscapePortraitBtn = findViewById(R.id.landscape_portrait);
        backBtn = findViewById(R.id.tv_back);
        seekTime = findViewById(R.id.tv_seek_time);
        mScreenDisplay = findViewById(R.id.screen_display);
        mCastBtn = findViewById(R.id.play_cast);
        mMoreBtn = findViewById(R.id.play_more_btn);
        if (mMoreBtn != null) {
            mMoreBtn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    showPlayerMoreDialog();
                }
            });
        }
        updateDanmuBtn();
        updateDanmuSearchUiBtn();
        backBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
                    setLandscapePortrait();
                    hideBottom();
                    return;
                }
                if (getContext() instanceof Activity) {
                    isClickBackBtn = true;
                    ((Activity) getContext()).onBackPressed();
                }
            }
        });
        mLockView = findViewById(R.id.tv_lock);
        mLockView.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                isLock = !isLock;
                mLockView.setImageResource(isLock ? R.drawable.icon_lock : R.drawable.icon_unlock);
                if (isLock) {
                    Message obtain = Message.obtain();
                    obtain.what = 1003;//隐藏底部菜单
                    mHandler.sendMessage(obtain);
                }
                showLockView();
            }
        });
        View rootView = findViewById(R.id.rootView);
        rootView.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (previewMode) {
                    return false;
                }
                if (isLock) {
                    if (event.getAction() == MotionEvent.ACTION_UP) {
                        showLockView();
                    }
                }
                return isLock;
            }
        });

        initSubtitleInfo();

        myHandle = new Handler();
        myRunnable = new Runnable() {
            @Override
            public void run() {
                hideBottom();
            }
        };

        mPlayPauseTime.post(new Runnable() {
            @Override
            public void run() {
                mHandler.post(myRunnable2);
            }
        });

        mGridParseView.setLayoutManager(new V7LinearLayoutManager(getContext(), 0, false));
        ParseAdapter parseAdapter = new ParseAdapter();
        parseAdapter.setOnItemClickListener(new BaseQuickAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(BaseQuickAdapter adapter, View view, int position) {
                ParseBean parseBean = parseAdapter.getItem(position);
                // 当前默认解析需要刷新
                int currentDefault = parseAdapter.getData().indexOf(ApiConfig.get().getDefaultParse());
                parseAdapter.notifyItemChanged(currentDefault);
                ApiConfig.get().setDefaultParse(parseBean);
                parseAdapter.notifyItemChanged(position);
                listener.changeParse(parseBean);
                hideBottom();
            }
        });
        mGridParseView.setAdapter(parseAdapter);
        parseAdapter.setNewData(ApiConfig.get().getParseBeanList());

        mSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }

                updateSeekBarTime(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                beginSeekBarTracking();
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                finishSeekBarTracking();
            }
        });
        mSeekBar.setOnHoverListener(new OnHoverListener() {
            @Override
            public boolean onHover(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_HOVER_ENTER:
                        keepSeekBarActive();
                        v.setSelected(true);
                        v.refreshDrawableState();
                        v.jumpDrawablesToCurrentState();
                        v.invalidate();
                        break;
                    case MotionEvent.ACTION_HOVER_MOVE:
                        keepSeekBarActive();
                        break;
                    case MotionEvent.ACTION_HOVER_EXIT:
                        v.setSelected(false);
                        v.refreshDrawableState();
                        v.jumpDrawablesToCurrentState();
                        v.invalidate();
                        break;
                }
                return false;
            }
        });
        mSeekBar.setOnFocusChangeListener(new OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    boolean hasParse = mParseRoot.getVisibility() == VISIBLE && mGridParseView.getAdapter() != null && mGridParseView.getAdapter().getItemCount() > 0;
                    mSeekBar.setNextFocusUpId(hasParse ? R.id.mGridParseView : R.id.seekBar);
                    mSeekBar.setNextFocusDownId(R.id.play_next);
                    keepSeekBarActive();
                    v.setSelected(true);
                    v.refreshDrawableState();
                    v.jumpDrawablesToCurrentState();
                    v.invalidate();
                } else {
                    v.setSelected(false);
                    v.refreshDrawableState();
                    v.jumpDrawablesToCurrentState();
                    v.invalidate();
                    if (mSeekBarKeyTracking) {
                        finishSeekBarTracking();
                    }
                }
            }
        });
        mSeekBar.setOnKeyListener(new OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return false;
                }
                if (!isInPlaybackState()) {
                    return true;
                }
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    beginSeekBarTracking();
                    mSeekBarKeyTracking = true;
                    v.setSelected(true);
                    v.jumpDrawablesToCurrentState();
                    v.invalidate();
                    moveSeekBarByKey(keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                    return true;
                } else if (event.getAction() == KeyEvent.ACTION_UP) {
                    v.setSelected(v.hasFocus());
                    v.jumpDrawablesToCurrentState();
                    v.invalidate();
                    if (mSeekBarKeyTracking) {
                        finishSeekBarTracking();
                    }
                    return true;
                }
                return true;
            }
        });
        mSeekBar.setOnGenericMotionListener(new OnGenericMotionListener() {
            @Override
            public boolean onGenericMotion(View v, MotionEvent event) {
                if (event.getAction() != MotionEvent.ACTION_SCROLL || !isInPlaybackState()) {
                    return false;
                }
                float scroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL);
                if (scroll == 0) {
                    scroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
                }
                if (scroll == 0) {
                    return false;
                }
                beginSeekBarTracking();
                moveSeekBarByKey(scroll > 0 ? 1 : -1);
                finishSeekBarTracking();
                return true;
            }
        });
        mPlayerRetry.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.replay(true);
                hideBottom();
            }
        });
        mPlayrefresh.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.replay(false);
                hideBottom();
            }
        });
        mNextBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                listener.playNext(false);
                hideBottom();
            }
        });
        setOnTvLongClickListener(mNextBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                FastClickCheckUtil.check(view);
                listener.showEpisodeDialog();
                hideBottom();
                return true;
            }
        });
        mPreBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                listener.playPre();
                hideBottom();
            }
        });
        setOnTvLongClickListener(mPreBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                FastClickCheckUtil.check(view);
                listener.showEpisodeDialog();
                hideBottom();
                return true;
            }
        });
        mPlayerScaleBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                showScaleDialog();
            }
        });
        setOnTvLongClickListener(mPlayerScaleBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                FastClickCheckUtil.check(view);
                try {
                    mPlayerConfig.put("sc", 0);
                    updatePlayerCfgView();
                    listener.updatePlayerCfg();
                    mControlWrapper.setScreenScaleType(0);
                } catch (JSONException e) {
                    e.printStackTrace();
                }
                return true;
            }
        });
        mPlayerSpeedBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                showSpeedDialog();
            }
        });

        setOnTvLongClickListener(mPlayerSpeedBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                FastClickCheckUtil.check(view);
                try {
                    mPlayerConfig.put("sp", 1.0f);
                    updatePlayerCfgView();
                    listener.updatePlayerCfg();
                    speed_old = 1.0f;
                    mControlWrapper.setSpeed(1.0f);
                } catch (JSONException e) {
                    e.printStackTrace();
                }
                return true;
            }
        });
        mPlayerBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                try {
                    int playerType = mPlayerConfig.getInt("pl");
                    ArrayList<Integer> exsitPlayerTypes = PlayerHelper.getExistPlayerTypes();
                    int playerTypeIdx = 0;
                    int playerTypeSize = exsitPlayerTypes.size();
                    for(int i = 0; i<playerTypeSize; i++) {
                        if (playerType == exsitPlayerTypes.get(i)) {
                            if (i == playerTypeSize - 1) {
                                playerTypeIdx = 0;
                            } else {
                                playerTypeIdx = i + 1;
                            }
                        }
                    }
                    playerType = exsitPlayerTypes.get(playerTypeIdx);
                    mPlayerConfig.put("pl", playerType);
                    updatePlayerCfgView();
                    listener.updatePlayerCfg();
                    listener.replay(false);
                    listener.setAllowSwitchPlayer(false);
                    hideBottom();
                } catch (JSONException e) {
                    e.printStackTrace();
                }
            }
        });

        setOnTvLongClickListener(mPlayerBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                FastClickCheckUtil.check(view);
                try {
                    int playerType = mPlayerConfig.getInt("pl");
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
                    dialog.setTip("请选择播放器");
        dialog.setZeroDim(true);
                    dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
                        @Override
                        public void click(Integer value, int pos) {
                            try {
                                dialog.cancel();
                                int thisPlayType = players.get(pos);
                                if (thisPlayType != playerType) {
                                    mPlayerConfig.put("pl", thisPlayType);
                                    updatePlayerCfgView();
                                    listener.updatePlayerCfg();
                                    listener.replay(false);
                                    listener.setAllowSwitchPlayer(false);
                                    hideBottom();
                                }
                            } catch (Exception e) {
                                e.printStackTrace();
                            }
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
                } catch (JSONException e) {
                    e.printStackTrace();
                }
                return true;
            }
        });
        mPlayerIJKBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                try {
                    String ijk = mPlayerConfig.getString("ijk");
                    List<IJKCode> codecs = ApiConfig.get().getIjkCodes();
                    for (int i = 0; i < codecs.size(); i++) {
                        if (ijk.equals(codecs.get(i).getName())) {
                            if (i >= codecs.size() - 1)
                                ijk = codecs.get(0).getName();
                            else {
                                ijk = codecs.get(i + 1).getName();
                            }
                            break;
                        }
                    }
                    mPlayerConfig.put("ijk", ijk);
                    updatePlayerCfgView();
                    listener.updatePlayerCfg();
                    listener.replay(false);
                    hideBottom();
                } catch (JSONException e) {
                    e.printStackTrace();
                }
            }
        });
//        增加播放页面片头片尾时间重置
        mPlayerTimeResetBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                try {
                    mPlayerConfig.put("et", 0);
                    mPlayerConfig.put("st", 0);
                    updatePlayerCfgView();
                    listener.updatePlayerCfg();
                } catch (JSONException e) {
                    e.printStackTrace();
                }
            }
        });
        mPlayerTimeStartBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                try {
                    int current = safeTimeMs(mControlWrapper.getCurrentPosition());
                    int duration = safeTimeMs(mControlWrapper.getDuration());
                    if (current > duration / 2) return;
                    mPlayerConfig.put("st",current/1000);
                    updatePlayerCfgView();
                    listener.updatePlayerCfg();
                } catch (JSONException e) {
                    e.printStackTrace();
                }
            }
        });
        setOnTvLongClickListener(mPlayerTimeStartBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                try {
                    mPlayerConfig.put("st", 0);
                    updatePlayerCfgView();
                    listener.updatePlayerCfg();
                } catch (JSONException e) {
                    e.printStackTrace();
                }
                return true;
            }
        });
        mPlayerTimeSkipBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                myHandle.removeCallbacks(myRunnable);
                myHandle.postDelayed(myRunnable, myHandleSeconds);
                try {
                    int current = safeTimeMs(mControlWrapper.getCurrentPosition());
                    int duration = safeTimeMs(mControlWrapper.getDuration());
                    if (current < duration / 2) return;
                    mPlayerConfig.put("et", (duration - current)/1000);
                    updatePlayerCfgView();
                    listener.updatePlayerCfg();
                } catch (JSONException e) {
                    e.printStackTrace();
                }
            }
        });
        setOnTvLongClickListener(mPlayerTimeSkipBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                try {
                    mPlayerConfig.put("et", 0);
                    updatePlayerCfgView();
                    listener.updatePlayerCfg();
                } catch (JSONException e) {
                    e.printStackTrace();
                }
                return true;
            }
        });
        mZimuBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                FastClickCheckUtil.check(view);
                listener.selectSubtitle();
                hideBottom();
            }
        });
        setOnTvLongClickListener(mZimuBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                mSubtitleView.setVisibility(View.GONE);
                mSubtitleView.destroy();
                mSubtitleView.clearSubtitleCache();
                mSubtitleView.isInternal = false;
                mLyricView.setVisibility(View.GONE);
                mLyricView.destroy();
                mLyricView.clearSubtitleCache();
                mExoSubtitleView.setVisibility(View.GONE);
                hideBottom();
                Toast.makeText(getContext(), "字幕已关闭", Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        mAudioTrackBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                FastClickCheckUtil.check(view);
                listener.selectAudioTrack();
                hideBottom();
            }
        });
        mVideoTrackBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                FastClickCheckUtil.check(view);
                listener.selectVideoTrack();
                hideBottom();
            }
        });
        mDanmuSettingBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                FastClickCheckUtil.check(view);
                listener.showDanmuSetting();
            }
        });
        setOnTvLongClickListener(mDanmuSettingBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                FastClickCheckUtil.check(view);
                boolean opened = listener.toggleDanmu();
                hideBottom();
                Toast.makeText(getContext(), opened ? "弹幕已开启" : "弹幕已临时关闭", Toast.LENGTH_SHORT).show();
                return true;
            }
        });
        mDanmuSearchUiBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                listener.searchDanmuUi(false);
                hideBottom();
            }
        });
        setOnTvLongClickListener(mDanmuSearchUiBtn, new OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                listener.searchDanmuUi(true);
                hideBottom();
                return true;
            }
        });
        mLandscapePortraitBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                FastClickCheckUtil.check(view);
                setLandscapePortrait();
                hideBottom();
            }
        });
        //屏显
        int disPlay = Hawk.get(HawkConfig.SCREEN_DISPLAY, GONE);
        mTopRoot2.setVisibility(disPlay);
        tv_screen_display.setVisibility(disPlay);
        seekTime.setVisibility(GONE);
        net_play_speed.setVisibility(disPlay);
        mPlayPauseTime.setVisibility(disPlay);
        mScreenDisplay.setTextColor(disPlay==VISIBLE?getResources().getColor(R.color.color_02F8E1): Color.WHITE);
        mScreenDisplay.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                int disPlay =(Hawk.get(HawkConfig.SCREEN_DISPLAY, GONE) == VISIBLE) ? GONE : VISIBLE;
                tv_screen_display.setVisibility(disPlay);
                seekTime.setVisibility(GONE);
                net_play_speed.setVisibility(disPlay);
                if(disPlay==VISIBLE)mPlayPauseTime.setVisibility(disPlay);
                Hawk.put(HawkConfig.SCREEN_DISPLAY, disPlay);
                mScreenDisplay.setTextColor(disPlay==VISIBLE?getResources().getColor(R.color.color_02F8E1): Color.WHITE);
                hideBottom();
            }
        });
        mCastBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                if (listener != null) listener.clickCast();
            }
        });
        mCastBtn.setVisibility(GONE);
        if (mPreBtn != null && mMoreBtn != null) {
            mPreBtn.setNextFocusLeftId(R.id.play_more_btn);
            mMoreBtn.setNextFocusRightId(R.id.play_pre);
        }
    }

    private void showScaleDialog() {
        try {
            int scaleType = mPlayerConfig.getInt("sc");
            ArrayList<Integer> scales = new ArrayList<>();
            for (int i = 0; i <= 8; i++) scales.add(i);
            SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
            dialog.setTip("请选择画面尺寸");
        dialog.setZeroDim(true);
            dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
                @Override
                public void click(Integer value, int pos) {
                    try {
                        dialog.cancel();
                        mPlayerConfig.put("sc", value);
                        updatePlayerCfgView();
                        listener.updatePlayerCfg();
                        mControlWrapper.setScreenScaleType(value);
                    } catch (JSONException e) {
                        e.printStackTrace();
                    }
                }

                @Override
                public String getDisplay(Integer value) {
                    return PlayerHelper.getScaleName(value);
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
            }, scales, scaleType);
            dialog.show();
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    private void showSpeedDialog() {
        try {
            float speed = (float) mPlayerConfig.getDouble("sp");
            ArrayList<Float> speeds = new ArrayList<>();
            float[] speedOptions = {0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.25f, 2.5f, 3.0f};
            for (float value : speedOptions) speeds.add(value);
            int defaultPos = speeds.indexOf(speed);
            SelectDialog<Float> dialog = new SelectDialog<>(mActivity);
            dialog.setTip("请选择播放倍速");
        dialog.setZeroDim(true);
            dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Float>() {
                @Override
                public void click(Float value, int pos) {
                    try {
                        dialog.cancel();
                        mPlayerConfig.put("sp", value);
                        updatePlayerCfgView();
                        listener.updatePlayerCfg();
                        speed_old = value;
                        mControlWrapper.setSpeed(value);
                    } catch (JSONException e) {
                        e.printStackTrace();
                    }
                }

                @Override
                public String getDisplay(Float value) {
                    return value + "x";
                }
            }, new DiffUtil.ItemCallback<Float>() {
                @Override
                public boolean areItemsTheSame(@NonNull @NotNull Float oldItem, @NonNull @NotNull Float newItem) {
                    return oldItem.equals(newItem);
                }

                @Override
                public boolean areContentsTheSame(@NonNull @NotNull Float oldItem, @NonNull @NotNull Float newItem) {
                    return oldItem.equals(newItem);
                }
            }, speeds, defaultPos < 0 ? 1 : defaultPos);
            dialog.show();
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    private void hideLiveAboutBtn() {
        if (mControlWrapper != null && mControlWrapper.getDuration() == 0) {
            mPlayerSpeedBtn.setVisibility(GONE);
            mPlayerTimeStartEndText.setVisibility(GONE);
            mPlayerTimeStartBtn.setVisibility(GONE);
            mPlayerTimeSkipBtn.setVisibility(GONE);
            mPlayerTimeResetBtn.setVisibility(GONE);
        } else {
            mPlayerSpeedBtn.setVisibility(View.VISIBLE);
            mPlayerTimeStartEndText.setVisibility(GONE);
            mPlayerTimeStartBtn.setVisibility(GONE);
            mPlayerTimeSkipBtn.setVisibility(GONE);
            mPlayerTimeResetBtn.setVisibility(GONE);
        }
    }

    public void initLandscapePortraitBtnInfo() {
        boolean isPortrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        if (mCurrentTime != null) mCurrentTime.setVisibility(isPortrait ? GONE : VISIBLE);
        if (mTotalTime != null) mTotalTime.setVisibility(isPortrait ? GONE : VISIBLE);
        if (isPortrait) {
            if (backBtn != null) backBtn.setVisibility(INVISIBLE);
            if (mLockView != null) mLockView.setVisibility(INVISIBLE);
        }
        updatePortraitMenu(isPortrait);

        if (mLandscapePortraitBtn == null) return;
        boolean showButton = false;
        if (mControlWrapper != null && mActivity != null && !ScreenUtils.isTv(mActivity)) {
            int[] videoSize = mControlWrapper.getVideoSize();
            int width = videoSize[0];
            int height = videoSize[1];
            long duration = safeTimeMs(mControlWrapper.getDuration());
            boolean shortVideo = duration > 0 && duration < 12 * 60 * 1000L;
            showButton = width > 0 && height > 0 && (width <= height || shortVideo) && ScreenUtils.getSqrt(mActivity) < 10.0;
        }
        mLandscapePortraitBtn.setVisibility(showButton ? VISIBLE : GONE);
        if (showButton) mLandscapePortraitBtn.setText(isPortrait ? "横屏" : "竖屏");
    }

    private void updatePortraitMenu(boolean isPortrait) {
        if (isPortrait) {
            mParseRoot.setVisibility(GONE);
            mPlayLabel.setVisibility(GONE);
            mPlayrefresh.setVisibility(GONE);
            mPlayerScaleBtn.setVisibility(GONE);
            mPlayerIJKBtn.setVisibility(GONE);
            mPlayerTimeStartEndText.setVisibility(GONE);
            mPlayerTimeStartBtn.setVisibility(GONE);
            mPlayerTimeSkipBtn.setVisibility(GONE);
            mPlayerTimeResetBtn.setVisibility(GONE);
            mCastBtn.setVisibility(GONE);
            mZimuBtn.setVisibility(GONE);
            mAudioTrackBtn.setVisibility(GONE);
            mVideoTrackBtn.setVisibility(GONE);
            mDanmuSettingBtn.setVisibility(GONE);
            mDanmuSearchUiBtn.setVisibility(GONE);
            mScreenDisplay.setVisibility(GONE);
            return;
        }

        mParseRoot.setVisibility(showParse ? VISIBLE : GONE);
        mPlayrefresh.setVisibility(GONE);
        if (mPlayerRetry != null) mPlayerRetry.setVisibility(GONE);
        mPlayerScaleBtn.setVisibility(VISIBLE);
        mPlayerTimeStartEndText.setVisibility(GONE);
        mPlayerTimeStartBtn.setVisibility(GONE);
        mPlayerTimeSkipBtn.setVisibility(GONE);
        mPlayerTimeResetBtn.setVisibility(GONE);
        if (mPlayerBtn != null) mPlayerBtn.setVisibility(GONE);
        if (mPlayerIJKBtn != null) mPlayerIJKBtn.setVisibility(GONE);
        mZimuBtn.setVisibility(VISIBLE);
        if (mAudioTrackBtn != null) mAudioTrackBtn.setVisibility(VISIBLE);
        mScreenDisplay.setVisibility(GONE);
        mCastBtn.setVisibility(GONE);
        if (mMoreBtn != null) mMoreBtn.setVisibility(VISIBLE);
        if (mPlayerConfig != null) updatePlayerCfgView();
        updateDanmuBtn();
        updateDanmuSearchUiBtn();
    }

    void setLandscapePortrait() {
        if (mActivity == null) return;
        if (mActivity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            mLandscapePortraitBtn.setText("竖屏");
            mActivity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else {
            mLandscapePortraitBtn.setText("横屏");
            mActivity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        initLandscapePortraitBtnInfo();
    }

    void initSubtitleInfo() {
        int subtitleTextSize = SubtitleHelper.getTextSize(mActivity);
        mSubtitleView.setTextSize(subtitleTextSize);
        if (mExoSubtitleView != null) {
            mExoSubtitleView.setApplyEmbeddedStyles(false);
            mExoSubtitleView.setApplyEmbeddedFontSizes(false);
            mExoSubtitleView.setStyle(new CaptionStyleCompat(
                    Color.WHITE,
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    Color.BLACK,
                    null
            ));
            mExoSubtitleView.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleTextSize);
        }
    }

    @Override
    protected int getLayoutId() {
        return R.layout.player_vod_control_view;
    }

    public void showParse(boolean userJxList) {
        showParse = userJxList;
        boolean isPortrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        mParseRoot.setVisibility(showParse && !isPortrait ? VISIBLE : GONE);
    }

    private JSONObject mPlayerConfig = null;

    public void setPlayerConfig(JSONObject playerCfg) {
        this.mPlayerConfig = playerCfg;
        updatePlayerCfgView();
    }

    void updatePlayerCfgView() {
        try {
            int playerType = mPlayerConfig.getInt("pl");
            mPlayerBtn.setText(getPlayerShortName(playerType));
            mPlayerScaleBtn.setText(PlayerHelper.getScaleName(mPlayerConfig.getInt("sc")));
            mPlayerIJKBtn.setText(getCodecShortName(mPlayerConfig.getString("ijk")));
            mPlayerIJKBtn.setVisibility(GONE);
            mPlayerScaleBtn.setText(PlayerHelper.getScaleName(mPlayerConfig.getInt("sc")));
            mPlayerSpeedBtn.setText(mPlayerConfig.getDouble("sp") + "x");
            int start = mPlayerConfig.getInt("st");
            int end = mPlayerConfig.getInt("et");
            mPlayerTimeStartBtn.setText(start == 0 ? "片头" : stringForTime(start * 1000));
            mPlayerTimeSkipBtn.setText(end == 0 ? "片尾" : stringForTime(end * 1000));
            mAudioTrackBtn.setVisibility((playerType == 1 || playerType == 2) ? VISIBLE : GONE);
            mVideoTrackBtn.setVisibility(GONE);
        } catch (JSONException e) {
            e.printStackTrace();
        }
    }

    private String getPlayerShortName(int playerType) {
        String playerName = PlayerHelper.getPlayerName(playerType);
        return playerName;
    }

    private String getCodecShortName(String codecName) {
        if ("硬解码".equals(codecName)) {
            return "硬解";
        }
        if ("软解码".equals(codecName)) {
            return "软解";
        }
        return codecName;
    }

    public void setTitle(String playTitleInfo) {
        mPlayTitle.setText(playTitleInfo);
        mPlayTitle1.setText(playTitleInfo);
    }

    public void setUrlTitle(String playTitleInfo) {
        mPlayTitle.setText(playTitleInfo);
    }

    public void resetSpeed() {
        skipEnd = true;
        mHandler.removeMessages(1004);
        mHandler.sendEmptyMessageDelayed(1004, 100);
    }

    public void setHasDanmu(boolean hasDanmu) {
        this.hasDanmu = hasDanmu;
        updateDanmuBtn();
    }

    public void updateDanmuBtn() {
        if (mDanmuSettingBtn == null) return;
        mDanmuSettingBtn.setVisibility(GONE);
        updatePlayLabelVisibility();
    }

    public void updateDanmuSearchUiBtn() {
        if (mDanmuSearchUiBtn == null) return;
        boolean hasDanmuSearchUi = ApiConfig.get().hasDanmuSearchUi();
        mDanmuSearchUiBtn.setVisibility(GONE);
        updatePlayLabelVisibility();
    }

    private void updatePlayLabelVisibility() {
        if (mPlayLabel == null || mPlayBtnGroup == null) return;
        boolean isDanmuMenuVisible = false;
        boolean isScreenDisplayNext = false;
        for (int i = 0; i < mPlayBtnGroup.getChildCount(); i++) {
            View child = mPlayBtnGroup.getChildAt(i);
            if (child.getVisibility() != VISIBLE) continue;
            if (child == mDanmuSettingBtn) {
                isDanmuMenuVisible = true;
                continue;
            }
            if (isDanmuMenuVisible) {
                isScreenDisplayNext = child == mScreenDisplay;
                break;
            }
        }
        mPlayLabel.setVisibility(GONE);
    }

    public interface VodControlListener {
        void playNext(boolean rmProgress);

        void playPre();

        void showEpisodeDialog();

        void prepared();

        void changeParse(ParseBean pb);

        void updatePlayerCfg();

        void replay(boolean replay);

        void hotSwapVideoRenderer();

        void errReplay();

        void selectSubtitle();

        void selectAudioTrack();

        void selectVideoTrack();

        void showDanmuSetting();

        boolean toggleDanmu();

        void searchDanmuUi(boolean longClick);

        void startPlayUrl(String url, HashMap<String, String> headers);

        void onM3u8ProxyUrl(String proxyUrl, String sourceUrl);

        void clickCast();

        void setAllowSwitchPlayer(boolean isAllow);
    }

    public void setListener(VodControlListener listener) {
        this.listener = listener;
    }

    private VodControlListener listener;

    private boolean skipEnd = true;

    private void keepSeekBarActive() {
        if (myHandle != null && myRunnable != null) {
            myHandle.removeCallbacks(myRunnable);
            myHandle.postDelayed(myRunnable, myHandleSeconds);
        }
        mHandler.removeMessages(1002);
        mHandler.removeMessages(1003);
        if (mBottomRoot != null && mBottomRoot.getVisibility() != VISIBLE) {
            mHandler.sendEmptyMessage(1002);
        }
    }

    private void beginSeekBarTracking() {
        keepSeekBarActive();
        if (mIsDragging) {
            return;
        }
        mIsDragging = true;
        mControlWrapper.stopProgress();
        mControlWrapper.stopFadeOut();
    }

    private void finishSeekBarTracking() {
        keepSeekBarActive();
        long newPosition = getSeekBarPosition(mSeekBar.getProgress());
        mControlWrapper.seekTo(newPosition);
        mIsDragging = false;
        mSeekBarKeyTracking = false;
        mControlWrapper.startProgress();
        mControlWrapper.startFadeOut();
    }

    private long getSeekBarPosition(int progress) {
        long duration = safeTimeMs(mControlWrapper.getDuration());
        int max = mSeekBar == null ? 0 : mSeekBar.getMax();
        if (duration <= 0 || max <= 0) {
            return 0;
        }
        return (duration * progress) / max;
    }

    private void updateSeekBarTime(int progress) {
        long newPosition = getSeekBarPosition(progress);
        if (mCurrentTime != null) {
            mCurrentTime.setText(stringForTime(safeTimeMs(newPosition)));
        }
    }

    private void moveSeekBarByKey(int dir) {
        int duration = safeTimeMs(mControlWrapper.getDuration());
        if (duration <= 0 || mSeekBar.getMax() <= 0) {
            return;
        }
        int progress = mSeekBar.getProgress() + getSeekBarKeyProgress(duration) * dir;
        if (progress < 0) {
            progress = 0;
        } else if (progress > mSeekBar.getMax()) {
            progress = mSeekBar.getMax();
        }
        mSeekBar.setProgress(progress);
        updateSeekBarTime(progress);
        updateSeekUI(safeTimeMs(mControlWrapper.getCurrentPosition()), safeTimeMs(getSeekBarPosition(progress)), duration);
    }

    private int getSeekBarKeyProgress(int duration) {
        long increment;
        if (duration > 3 * 60 * 60 * 1000) {
            increment = 5 * 60 * 1000;
        } else if (duration > 30 * 60 * 1000) {
            increment = 60 * 1000;
        } else if (duration > 15 * 60 * 1000) {
            increment = 30 * 1000;
        } else if (duration > 10 * 60 * 1000) {
            increment = 15 * 1000;
        } else {
            increment = 10 * 1000;
        }
        return Math.max(1, (int) (increment * mSeekBar.getMax() / duration));
    }

    @SuppressLint("SetTextI18n")
    @Override
    protected void setProgress(int duration, int position) {

        if (mIsDragging) {
            return;
        }
        super.setProgress(duration, position);
        if (skipEnd && position != 0 && duration != 0) {
            int et = 0;
            try {
                et = mPlayerConfig.getInt("et");
            } catch (JSONException e) {
                e.printStackTrace();
            }
            if (et > 0 && position + (et * 1000) >= duration) {
                skipEnd = false;
                listener.playNext(true);
            }
        }
        // V75: skip main-thread HUD redraws and String.format allocations while controller UI is hidden
        if (videoPlayState == VideoView.STATE_PAUSED) {
            if (mPauseCurrTime != null) mPauseCurrTime.setText(stringForTime(position));
            if (mPauseTotalTime != null) mPauseTotalTime.setText(stringForTime(duration));
            if (mPauseProgressBar != null && duration > 0) {
                mPauseProgressBar.setProgress((int) (position * 1.0 / duration * mPauseProgressBar.getMax()));
            }
        }
        boolean hudVisible = (mBottomRoot != null && mBottomRoot.getVisibility() == VISIBLE)
                || (mProgressRoot != null && mProgressRoot.getVisibility() == VISIBLE);
        if (!hudVisible) {
            return;
        }
        mCurrentTime.setText(stringForTime(position));
        mTotalTime.setText(stringForTime(duration));
        if (duration > 0) {
            mSeekBar.setEnabled(true);
            int pos = (int) (position * 1.0 / duration * mSeekBar.getMax());
            mSeekBar.setProgress(pos);
        } else {
            mSeekBar.setEnabled(false);
        }
        int percent = mControlWrapper.getBufferedPercentage();
        if (percent >= 95) {
            mSeekBar.setSecondaryProgress(mSeekBar.getMax());
        } else {
            mSeekBar.setSecondaryProgress(percent * 10);
        }
    }

    private static String formatSeekTime(int timeMs) {
        int totalSeconds = Math.max(0, timeMs) / 1000;
        int seconds = totalSeconds % 60;
        int minutes = (totalSeconds / 60) % 60;
        int hours = totalSeconds / 3600;
        return hours > 0
                ? String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds);
    }

    private boolean simSlideStart = false;
    private int simSeekPosition = 0;
    private long simSlideOffset = 0;
    private long lastSlideTime = 0;

    public void tvSlideStop() {
        if (!simSlideStart)
            return;
        mControlWrapper.seekTo(simSeekPosition);
        if (!mControlWrapper.isPlaying())
            mControlWrapper.start();
        simSlideStart = false;
        simSeekPosition = 0;
        simSlideOffset = 0;
    }
    public void tvSlideStart(int dir) {
        int duration = safeTimeMs(mControlWrapper.getDuration());
        if (duration <= 0)
            return;

        long currentTime = System.currentTimeMillis();
        final int baseSkip = 10000; // 基础跳转10秒
        final float accelerationFactor = 2.0f; // 连续操作时的加速因子
        final long threshold = 800; // 操作间隔阈值500ms

        if (!simSlideStart) {
            simSlideStart = true;
            simSlideOffset = (long) baseSkip * dir;
        } else {
            if (currentTime - lastSlideTime <= threshold) {
                simSlideOffset += (baseSkip * accelerationFactor * dir);
            } else {
                simSlideOffset = (long) baseSkip * dir;
            }
        }
        lastSlideTime = currentTime;
        int currentPosition = safeTimeMs(mControlWrapper.getCurrentPosition());
        int position = (int) (currentPosition + simSlideOffset);
        if (position > duration) position = duration;
        if (position < 0) position = 0;
        updateSeekUI(currentPosition, position, duration);
        simSeekPosition = position;
    }

    @Override
    protected void updateSeekUI(int curr, int seekTo, int duration) {
        super.updateSeekUI(curr, seekTo, duration);
        boolean forward = seekTo >= curr;
        if (forward) {
            mProgressIcon.setImageResource(R.drawable.exo_icon_fastforward);
        } else {
            mProgressIcon.setImageResource(R.drawable.exo_icon_rewind);
        }
        mProgressText.setText(stringForTime(seekTo) + " / " + stringForTime(duration));
        if (mSeekDelta != null) {
            int deltaSec = (seekTo - curr) / 1000;
            String sign = deltaSec >= 0 ? "+" : "-";
            int absSec = Math.abs(deltaSec);
            String deltaLabel = absSec >= 60
                    ? String.format(Locale.getDefault(), "%s%d分%02d秒", sign, absSec / 60, absSec % 60)
                    : (sign + absSec + "秒");
            mSeekDelta.setText(deltaLabel);
        }
        if (mSeekHint != null) {
            mSeekHint.setText(forward ? "快进中 · 松开跳转" : "快退中 · 松开跳转");
        }
        if (mSeekProgressBar != null && duration > 0) {
            int max = mSeekProgressBar.getMax();
            int currP = (int) (Math.max(0, curr) * 1.0 / duration * max);
            int targetP = (int) (Math.max(0, seekTo) * 1.0 / duration * max);
            mSeekProgressBar.setProgress(Math.min(currP, targetP));
            mSeekProgressBar.setSecondaryProgress(Math.max(currP, targetP));
        }
        mHandler.sendEmptyMessage(1000);
        mHandler.removeMessages(1001);
        mHandler.sendEmptyMessageDelayed(1001, 1000);
    }

    @Override
    protected void onPlayStateChanged(int playState) {
        super.onPlayStateChanged(playState);
        videoPlayState = playState;
        switch (playState) {
            case VideoView.STATE_IDLE:
                break;
            case VideoView.STATE_PLAYING:
                initLandscapePortraitBtnInfo();
                startProgress();
                break;
            case VideoView.STATE_PAUSED:
                mTopRoot1.setVisibility(GONE);
//                mTopRoot2.setVisibility(GONE);
                mPlayLoadNetSpeedRightTop.setVisibility(GONE);
                if (isBottomVisible()) {
                    hideBottom();
                }
                syncPauseDockMeta();
                showPauseRoot();
                mPlayTitle.setVisibility(VISIBLE);
                break;
            case VideoView.STATE_ERROR:
                listener.errReplay();
                break;
            case VideoView.STATE_PREPARED:
                mPlayLoadNetSpeed.setVisibility(GONE);
                hideLiveAboutBtn();
                listener.prepared();
                break;
            case VideoView.STATE_BUFFERED:
            case VideoView.STATE_PREPARING:
            case VideoView.STATE_BUFFERING:
                mPlayLoadNetSpeed.setVisibility(GONE);
                break;
            case VideoView.STATE_PLAYBACK_COMPLETED:
                listener.playNext(true);
                break;
        }
    }

    public boolean isBottomVisible() {
        return mBottomRoot.getVisibility() == VISIBLE;
    }

    private void updateBufferSpeedPill(long speedBytesPerSec) {
        if (mControlWrapper == null) return;
        boolean pauseVisible = mPauseRoot != null && mPauseRoot.getVisibility() == VISIBLE;
        boolean bottomVisible = mBottomRoot != null && mBottomRoot.getVisibility() == VISIBLE;
        if (!pauseVisible && !bottomVisible) return;

        long duration = mControlWrapper.getDuration();
        long position = mControlWrapper.getCurrentPosition();
        int pct = mControlWrapper.getBufferedPercentage();
        if (pct < 0) pct = 0;
        if (pct > 100) pct = 100;

        if (mPauseProgressBar != null && mPauseProgressBar.getMax() > 0) {
            mPauseProgressBar.setSecondaryProgress(Math.round(mPauseProgressBar.getMax() * (pct / 100f)));
        }
        if (mSeekBar != null && mSeekBar.getMax() > 0) {
            mSeekBar.setSecondaryProgress(Math.round(mSeekBar.getMax() * (pct / 100f)));
        }

        boolean showPausePill = mPauseBufferSpeed != null && pauseVisible;
        boolean showBottomPill = mBottomBufferSpeed != null && bottomVisible;
        if (!showPausePill && !showBottomPill) return;
        int bufferSec = 0;
        if (duration > 0 && pct > 0) {
            long bufPos = (long) (duration * (pct / 100.0));
            bufferSec = (int) Math.max(0L, (bufPos - position) / 1000L);
        }

        String label;
        int color;
        if (speedBytesPerSec <= 0L && bufferSec >= 10) {
            label = "已缓冲 · 余量 " + bufferSec + "s";
            color = android.graphics.Color.parseColor("#6EE7B7");
        } else {
            String spd = PlayerHelper.getDisplaySpeed(Math.max(0L, speedBytesPerSec), false);
            if (spd == null || spd.trim().isEmpty()) {
                spd = "0 KB/s";
            }
            label = bufferSec > 0 ? ("↓ " + spd + " · 缓存 " + bufferSec + "s") : ("↓ " + spd);
            if (speedBytesPerSec >= 2L * 1024L * 1024L) {
                color = android.graphics.Color.parseColor("#7DD3FC");
            } else if (speedBytesPerSec > 0L && speedBytesPerSec < 800L * 1024L) {
                color = android.graphics.Color.parseColor("#FCD34D");
            } else if (speedBytesPerSec <= 0L) {
                color = android.graphics.Color.parseColor("#94A3B8");
            } else {
                color = android.graphics.Color.parseColor("#BAE6FD");
            }
        }
        if (showPausePill) {
            mPauseBufferSpeed.setText(label);
            mPauseBufferSpeed.setTextColor(color);
            mPauseBufferSpeed.setVisibility(VISIBLE);
        }
        if (showBottomPill) {
            mBottomBufferSpeed.setText(label);
            mBottomBufferSpeed.setTextColor(color);
            mBottomBufferSpeed.setVisibility(VISIBLE);
        }
    }

    private void updateVideoTelemetryViews(int fallbackW, int fallbackH) {
        boolean pauseVisible = mPauseRoot != null && mPauseRoot.getVisibility() == VISIBLE;
        boolean bottomVisible = mBottomRoot != null && mBottomRoot.getVisibility() == VISIBLE;
        if (!pauseVisible && !bottomVisible) return;

        com.github.tvbox.osc.player.ExoPlayer.V75LiveStats stats =
                com.github.tvbox.osc.player.ExoPlayer.getActiveLiveStats();
        int w = (stats != null && stats.width > 0) ? stats.width : fallbackW;
        int h = (stats != null && stats.height > 0) ? stats.height : fallbackH;

        String resText = "";
        if (w > 0 && h > 0) {
            resText = w + "×" + h;
            if (stats != null && stats.videoBadge != null && !stats.videoBadge.isEmpty()) {
                resText = resText + " · " + stats.videoBadge;
            }
        }
        if (mVideoSize != null) {
            if (!resText.isEmpty()) {
                mVideoSize.setText(resText);
                mVideoSize.setVisibility(VISIBLE);
            } else {
                mVideoSize.setVisibility(GONE);
            }
        }
        if (mPauseVideoSize != null && pauseVisible) {
            if (!resText.isEmpty()) {
                mPauseVideoSize.setText(resText);
                mPauseVideoSize.setVisibility(VISIBLE);
            } else {
                mPauseVideoSize.setVisibility(GONE);
            }
        }

        if (mBottomTelemetry == null || !bottomVisible) return;
        if (stats == null || w <= 0 || h <= 0) {
            mBottomTelemetry.setVisibility(GONE);
            return;
        }

        boolean glEnhance = com.github.tvbox.osc.player.V75VideoEnhance.isGlEnhanceActive();
        String decodeLabel;
        int decodeColor;
        if (glEnhance) {
            decodeLabel = "增强";
            decodeColor = android.graphics.Color.parseColor("#38BDF8");
        } else if (stats.softwareVideo) {
            decodeLabel = "软解";
            decodeColor = android.graphics.Color.parseColor("#FBBF24");
        } else {
            decodeLabel = "硬解";
            decodeColor = android.graphics.Color.parseColor("#34D399");
        }

        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        int dotStart = sb.length();
        sb.append("● ");
        sb.setSpan(new android.text.style.ForegroundColorSpan(decodeColor),
                dotStart, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(decodeLabel);

        if (stats.fps > 0) {
            sb.append("  |  ").append(String.valueOf(stats.fps)).append(" fps");
            if (stats.halfRateActive) {
                sb.append(" · 流畅");
            }
        }
        if (stats.bitrateMbps > 0) {
            sb.append("  |  ").append(String.valueOf(stats.bitrateMbps)).append(" Mbps");
        }
        if (stats.audioChannels >= 8) {
            sb.append("  |  7.1 环绕");
        } else if (stats.audioChannels >= 6) {
            sb.append("  |  5.1 环绕");
        } else if (stats.audioChannels == 2) {
            sb.append("  |  立体声");
        } else if (stats.audioChannels == 1) {
            sb.append("  |  单声道");
        }

        if (stats.validDropSample) {
            sb.append("  |  ");
            int hStart = sb.length();
            int hColor;
            if (stats.dropRatePct <= 2.0f) {
                sb.append("流畅");
                hColor = android.graphics.Color.parseColor("#34D399");
            } else if (stats.dropRatePct <= 10.0f) {
                sb.append("轻度丢帧 ").append(String.valueOf(Math.round(stats.dropRatePct))).append("%");
                hColor = android.graphics.Color.parseColor("#FBBF24");
            } else {
                sb.append("丢帧 ").append(String.valueOf(Math.round(stats.dropRatePct))).append("%");
                hColor = android.graphics.Color.parseColor("#FB7185");
            }
            sb.setSpan(new android.text.style.ForegroundColorSpan(hColor),
                    hStart, sb.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        mBottomTelemetry.setText(sb);
        mBottomTelemetry.setVisibility(VISIBLE);
    }

    private void syncPauseDockMeta() {
        if (mControlWrapper != null) {
            updateBufferSpeedPill(mControlWrapper.getTcpSpeed());
            int[] szArr = mControlWrapper.getVideoSize();
            int vw = szArr != null && szArr.length > 0 ? szArr[0] : 0;
            int vh = szArr != null && szArr.length > 1 ? szArr[1] : 0;
            updateVideoTelemetryViews(vw, vh);
        }
        if (mPauseVideoSize != null && mVideoSize != null) {
            CharSequence sz = mVideoSize.getText();
            if (sz != null && sz.length() > 0) {
                mPauseVideoSize.setText(sz);
                mPauseVideoSize.setVisibility(VISIBLE);
            } else {
                mPauseVideoSize.setVisibility(GONE);
            }
        }
        if (mPauseClock != null) {
            CharSequence clk = mPlayPauseTime != null ? mPlayPauseTime.getText() : null;
            if (clk != null && clk.length() > 0) {
                mPauseClock.setText(clk);
            } else {
                mPauseClock.setText(new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date()));
            }
        }
        if (mControlWrapper != null) {
            int dur = safeTimeMs(mControlWrapper.getDuration());
            int pos = safeTimeMs(mControlWrapper.getCurrentPosition());
            if (mPauseCurrTime != null) mPauseCurrTime.setText(stringForTime(pos));
            if (mPauseTotalTime != null) mPauseTotalTime.setText(stringForTime(dur));
            if (mPauseProgressBar != null && dur > 0) {
                mPauseProgressBar.setProgress((int) (pos * 1.0 / dur * mPauseProgressBar.getMax()));
            }
        }
    }

    void showBottom() {
        pendingFocusMoreBtn = false;
        mHandler.removeMessages(1003);
        mHandler.sendEmptyMessage(1002);
    }

    void showUpBottom() {
        pendingFocusMoreBtn = true;
        mHandler.removeMessages(1003);
        mHandler.sendEmptyMessage(1002);
    }

    void hideBottom() {
        mHandler.removeMessages(1002);
        mHandler.sendEmptyMessage(1003);
    }


    private void showPlayerMoreDialog() {
        if (mActivity == null || mActivity.isFinishing() || (android.os.Build.VERSION.SDK_INT >= 17 && mActivity.isDestroyed())) return;
        myHandle.removeCallbacks(myRunnable);
        setPauseOverlaySuppressed(true);
        hideBottom();
        String enhanceVal = "画质 · 帝瓦雷音效";
        String audioSyncVal = com.github.tvbox.osc.player.V75AudioSyncProcessor.formatOffsetLabel(
                com.github.tvbox.osc.player.V75AudioSyncProcessor.getOffsetMs());
        String startVal = mPlayerTimeStartBtn != null && mPlayerTimeStartBtn.getText() != null ? mPlayerTimeStartBtn.getText().toString() : "00:00";
        String endVal = mPlayerTimeSkipBtn != null && mPlayerTimeSkipBtn.getText() != null ? mPlayerTimeSkipBtn.getText().toString() : "00:00";
        String playerVal = mPlayerBtn != null && mPlayerBtn.getText() != null ? mPlayerBtn.getText().toString() : "EXO播放器";
        String decodeVal = mPlayerIJKBtn != null && mPlayerIJKBtn.getText() != null ? mPlayerIJKBtn.getText().toString() : "硬解";
        boolean isExoActive = com.github.tvbox.osc.player.ExoPlayer.isActiveExoSession();
        boolean smoothOn = com.github.tvbox.osc.player.V75SmoothGuard.isEnabled();
        boolean smoothEligible = com.github.tvbox.osc.player.V75SmoothGuard.isCurrentVideoEligible();
        String smoothModeVal;
        if (smoothOn) {
            long preSaved = com.github.tvbox.osc.player.V75SmoothGuard.getPreDecodeDroppedCount();
            smoothModeVal = preSaved > 0L ? ("已开启 · 已省 " + preSaved + " 帧") : "已开启 · 仅本片生效";
        } else if (!isExoActive || !smoothEligible) {
            smoothModeVal = "已关闭 · 当前无需开启";
        } else {
            smoothModeVal = "已关闭 · 卡顿时开启";
        }
        V75PlayerMoreDialog dialog = new V75PlayerMoreDialog(
                mActivity,
                enhanceVal,
                smoothModeVal,
                smoothOn,
                audioSyncVal,
                startVal,
                endVal,
                playerVal,
                decodeVal,
                new V75PlayerMoreDialog.OnActionListener() {
                    @Override public void onEnhance() { showEnhanceDrawerDialog(); }
                    @Override public void onToggleSmoothMode() {
                        if (!com.github.tvbox.osc.player.ExoPlayer.isActiveExoSession()) {
                            android.widget.Toast.makeText(mActivity, "流畅模式仅适用于 EXO 硬解内核", android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        boolean cur = com.github.tvbox.osc.player.V75SmoothGuard.isEnabled();
                        if (!cur && !com.github.tvbox.osc.player.V75SmoothGuard.isCurrentVideoEligible()) {
                            android.widget.Toast.makeText(mActivity, "当前片源无需降帧，保持原片流畅播放", android.widget.Toast.LENGTH_SHORT).show();
                            return;
                        }
                        boolean next = !cur;
                        com.github.tvbox.osc.player.V75SmoothGuard.setEnabledForCurrentVideo(next);
                        android.widget.Toast.makeText(mActivity,
                                next ? "已开启流畅模式（仅本片生效）" : "已关闭流畅模式，恢复原片帧率",
                                android.widget.Toast.LENGTH_SHORT).show();
                        if (mControlWrapper != null) {
                            int[] sz = mControlWrapper.getVideoSize();
                            updateVideoTelemetryViews(sz != null && sz.length > 0 ? sz[0] : 0, sz != null && sz.length > 1 ? sz[1] : 0);
                        }
                    }
                    @Override public void onAudioSync() { showAudioSyncDialog(); }
                    @Override public void onSkipStart() { if (mPlayerTimeStartBtn != null) mPlayerTimeStartBtn.performClick(); }
                    @Override public void onSkipEnd() { if (mPlayerTimeSkipBtn != null) mPlayerTimeSkipBtn.performClick(); }
                    @Override public void onRefresh() { if (mPlayrefresh != null) mPlayrefresh.performClick(); }
                    @Override public void onReplay() { if (mPlayerRetry != null) mPlayerRetry.performClick(); }
                    @Override public void onSwitchPlayer() { if (mPlayerBtn != null) mPlayerBtn.performClick(); }
                    @Override public void onSwitchDecode() { if (mPlayerIJKBtn != null) mPlayerIJKBtn.performClick(); }
                }
        );
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                setPauseOverlaySuppressed(false);
            }
        });
        dialog.show();
    }

    private void showAudioSyncDialog() {
        if (mActivity == null || mActivity.isFinishing()) return;
        myHandle.removeCallbacks(myRunnable);
        setPauseOverlaySuppressed(true);
        hideBottom();
        final List<Integer> offsets = new ArrayList<>();
        for (int ms = com.github.tvbox.osc.player.V75AudioSyncProcessor.MIN_OFFSET_MS;
             ms <= com.github.tvbox.osc.player.V75AudioSyncProcessor.MAX_OFFSET_MS;
             ms += com.github.tvbox.osc.player.V75AudioSyncProcessor.STEP_MS) {
            offsets.add(ms);
        }
        int current = com.github.tvbox.osc.player.V75AudioSyncProcessor.getOffsetMs();
        int currentIdx = offsets.indexOf(current);
        if (currentIdx < 0) currentIdx = offsets.indexOf(0);
        SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
        dialog.setTip("音画同步（正值声音延后 · 负值声音提前）");
        dialog.setZeroDim(true);
        dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
            @Override
            public void click(Integer value, int pos) {
                com.github.tvbox.osc.player.V75AudioSyncProcessor.setOffsetMs(value);
                com.github.tvbox.osc.util.AppLogRecorder.get().record("V75AudioSync", "offset_ms=" + value);
                Toast.makeText(getContext(), "音画同步已生效："
                        + com.github.tvbox.osc.player.V75AudioSyncProcessor.formatOffsetLabel(value),
                        Toast.LENGTH_SHORT).show();
            }

            @Override
            public String getDisplay(Integer val) {
                return com.github.tvbox.osc.player.V75AudioSyncProcessor.formatOffsetLabel(val);
            }
        }, new androidx.recyclerview.widget.DiffUtil.ItemCallback<Integer>() {
            @Override
            public boolean areItemsTheSame(@androidx.annotation.NonNull Integer oldItem, @androidx.annotation.NonNull Integer newItem) {
                return oldItem.equals(newItem);
            }

            @Override
            public boolean areContentsTheSame(@androidx.annotation.NonNull Integer oldItem, @androidx.annotation.NonNull Integer newItem) {
                return oldItem.equals(newItem);
            }
        }, offsets, currentIdx);
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                setPauseOverlaySuppressed(false);
            }
        });
        dialog.show();
    }

    private void showEnhanceDrawerDialog() {
        if (mActivity == null || mActivity.isFinishing() || (android.os.Build.VERSION.SDK_INT >= 17 && mActivity.isDestroyed())) return;
        myHandle.removeCallbacks(myRunnable);
        setPauseOverlaySuppressed(true);
        hideBottom();
        V75EnhanceDrawerDialog dialog = new V75EnhanceDrawerDialog(mActivity, new V75EnhanceDrawerDialog.OnEnhanceChangeListener() {
            @Override
            public void onNeedReloadRenderer() {
                if (listener != null) {
                    listener.hotSwapVideoRenderer();
                }
            }
        });
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                setPauseOverlaySuppressed(false);
            }
        });
        dialog.show();
    }

    private void showAudioPresetDialog() {
        myHandle.removeCallbacks(myRunnable);
        setPauseOverlaySuppressed(true);
        final List<Integer> presets = java.util.Arrays.asList(
                V75AudioPreset.PRESET_ORIGINAL,
                V75AudioPreset.PRESET_VOCAL,
                V75AudioPreset.PRESET_CINEMA,
                V75AudioPreset.PRESET_NIGHT
        );
        SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
        dialog.setTip("影院音效增强 (纯PCM)");
        dialog.setZeroDim(true);
        dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
            @Override
            public void click(Integer value, int pos) {
                V75AudioPreset.setPreset(value);
                if (mAudioPresetBtn != null) {
                    mAudioPresetBtn.setText(V75AudioPreset.getShortLabel(value));
                }
                Toast.makeText(getContext(), "已切换音效：" + V75AudioPreset.getPresetName(value), Toast.LENGTH_SHORT).show();
            }

            @Override
            public String getDisplay(Integer val) {
                return V75AudioPreset.getPresetName(val);
            }
        }, new androidx.recyclerview.widget.DiffUtil.ItemCallback<Integer>() {
            @Override
            public boolean areItemsTheSame(@androidx.annotation.NonNull Integer oldItem, @androidx.annotation.NonNull Integer newItem) {
                return oldItem.equals(newItem);
            }

            @Override
            public boolean areContentsTheSame(@androidx.annotation.NonNull Integer oldItem, @androidx.annotation.NonNull Integer newItem) {
                return oldItem.equals(newItem);
            }
        }, presets, V75AudioPreset.getPreset());
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                if (isBottomVisible()) {
                    myHandle.postDelayed(myRunnable, myHandleSeconds);
                } else {
                    setPauseOverlaySuppressed(false);
                }
            }
        });
        dialog.show();
    }

    private void showVideoEnhanceDialog() {
        myHandle.removeCallbacks(myRunnable);
        setPauseOverlaySuppressed(true);
        final List<Integer> modes = java.util.Arrays.asList(
                V75VideoEnhance.MODE_ORIGINAL,
                V75VideoEnhance.MODE_SHARP,
                V75VideoEnhance.MODE_CINEMA,
                V75VideoEnhance.MODE_VIVID
        );
        SelectDialog<Integer> dialog = new SelectDialog<>(mActivity);
        dialog.setTip("画质增强 (CAS锐化)");
        dialog.setZeroDim(true);
        dialog.setAdapter(new SelectDialogAdapter.SelectDialogInterface<Integer>() {
            @Override
            public void click(Integer value, int pos) {
                boolean wasGl = V75VideoEnhance.isGlEnhanceActive();
                V75VideoEnhance.setMode(value);
                boolean nowGl = V75VideoEnhance.isGlEnhanceActive();
                if (mVideoEnhanceBtn != null) {
                    mVideoEnhanceBtn.setText(V75VideoEnhance.getShortLabel(value));
                }
                if (wasGl != nowGl && listener != null) {
                    Toast.makeText(getContext(), "已切换画质：" + V75VideoEnhance.getModeName(value) + "（重载渲染器生效）", Toast.LENGTH_SHORT).show();
                    listener.replay(false);
                } else {
                    Toast.makeText(getContext(), "已实时应用：" + V75VideoEnhance.getModeName(value), Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public String getDisplay(Integer val) {
                return V75VideoEnhance.getModeName(val);
            }
        }, new androidx.recyclerview.widget.DiffUtil.ItemCallback<Integer>() {
            @Override
            public boolean areItemsTheSame(@androidx.annotation.NonNull Integer oldItem, @androidx.annotation.NonNull Integer newItem) {
                return oldItem.equals(newItem);
            }

            @Override
            public boolean areContentsTheSame(@androidx.annotation.NonNull Integer oldItem, @androidx.annotation.NonNull Integer newItem) {
                return oldItem.equals(newItem);
            }
        }, modes, V75VideoEnhance.getMode());
        dialog.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(android.content.DialogInterface d) {
                if (isBottomVisible()) {
                    myHandle.postDelayed(myRunnable, myHandleSeconds);
                } else {
                    setPauseOverlaySuppressed(false);
                }
            }
        });
        dialog.show();
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        myHandle.removeCallbacks(myRunnable);
        if (super.onKeyEvent(event)) {
            return true;
        }
        int keyCode = event.getKeyCode();
        int action = event.getAction();
        if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && keyCode == KeyEvent.KEYCODE_MENU) {
            listener.showEpisodeDialog();
            hideBottom();
            return true;
        }
        if (isBottomVisible()) {
            mHandler.removeMessages(1002);
            mHandler.removeMessages(1003);
            myHandle.postDelayed(myRunnable, myHandleSeconds);
            return super.dispatchKeyEvent(event);
        }
        if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                && videoPlayState == VideoView.STATE_ERROR
                && (keyCode == KeyEvent.KEYCODE_DPAD_UP
                || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)) {
            showBottom();
            myHandle.postDelayed(myRunnable, myHandleSeconds);
            return true;
        }
        boolean isInPlayback = isInPlaybackState();
        if (action == KeyEvent.ACTION_DOWN) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (isInPlayback) {
                    tvSlideStart(keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                    return true;
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                if (isInPlayback) {
                    if (event.getRepeatCount() == 0) togglePlay();
                    return true;
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                if (!isBottomVisible()) {
                    showBottom();
                    myHandle.postDelayed(myRunnable, myHandleSeconds);
                    return true;
                }
            }
        } else if (action == KeyEvent.ACTION_UP) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (isInPlayback) {
                    tvSlideStop();
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }


    private boolean fromLongPress;
    private float speed_old = 1.0f;

    private void speedPlayStart(){
        fromLongPress = true;
        try {
            speed_old = (float) mPlayerConfig.getDouble("sp");
            float speed = 3.0f;
            mPlayerConfig.put("sp", speed);
            updatePlayerCfgView();
            listener.updatePlayerCfg();
            mControlWrapper.setSpeed(speed);
            findViewById(R.id.play_speed_3_container).setVisibility(View.VISIBLE);
        } catch (JSONException f) {
            f.printStackTrace();
        }
    }
    private void speedPlayEnd(){
        if (fromLongPress) {
            fromLongPress =false;
            try {
                float speed = speed_old;
                mPlayerConfig.put("sp", speed);
                updatePlayerCfgView();
                listener.updatePlayerCfg();
                mControlWrapper.setSpeed(speed);
            } catch (JSONException f) {
                f.printStackTrace();
            }
            findViewById(R.id.play_speed_3_container).setVisibility(View.GONE);
        }
    }
    @Override
    public void onLongPress(MotionEvent e) {
        if (videoPlayState!=VideoView.STATE_PAUSED) {
            speedPlayStart();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP) {
            speedPlayEnd();
        }
        return super.onTouchEvent(e);
    }

    /**
     * 为播放菜单按钮补充遥控器确认键的长按处理。
     * 部分电视盒子不会把确认键长按分发为 View.OnLongClickListener。
     */
    private void setOnTvLongClickListener(final View view, final OnLongClickListener listener) {
        view.setOnLongClickListener(listener);
        view.setOnKeyListener(new OnKeyListener() {
            private boolean longPressTriggered;
            private final Runnable longPressRunnable = new Runnable() {
                @Override
                public void run() {
                    if (view.hasFocus() && view.isShown()) {
                        longPressTriggered = true;
                        view.performLongClick();
                    }
                }
            };

            private boolean isConfirmKey(int keyCode) {
                return keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                        || keyCode == KeyEvent.KEYCODE_ENTER
                        || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                        || keyCode == KeyEvent.KEYCODE_BUTTON_A;
            }

            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (!isConfirmKey(keyCode)) {
                    return false;
                }
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        longPressTriggered = false;
                        view.removeCallbacks(longPressRunnable);
                        view.postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout());
                    }
                    return true;
                }
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    view.removeCallbacks(longPressRunnable);
                    if (!longPressTriggered) {
                        view.performClick();
                    }
                    return true;
                }
                return true;
            }
        });
    }


    private final Handler mmHandler = new Handler();
    private Runnable mLongPressRunnable;
    private static final long LONG_PRESS_DELAY = ViewConfiguration.getLongPressTimeout();
    private boolean isLongPressTriggered = false;

    private boolean setMinPlayTimeChange(String typeEt,boolean increase){
        myHandle.removeCallbacks(myRunnable);
        myHandle.postDelayed(myRunnable, myHandleSeconds);
        try {
            int currentValue = mPlayerConfig.optInt(typeEt, 0);
            if(currentValue!=0){
                int newValue = increase ? currentValue + 1 : currentValue - 1;
                if(newValue < 0) {
                    newValue = 0;
                }
                mPlayerConfig.put(typeEt,newValue);
                updatePlayerCfgView();
                listener.updatePlayerCfg();
                return true;
            }
        } catch (JSONException e) {
            e.printStackTrace();
        }
        return false;
    }
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isBottomVisible()) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP ) {
                if(mPlayerTimeStartBtn.hasFocus()){
                    if(setMinPlayTimeChange("st",true)){
                        return true;
                    }
                }
                View focusedView = mPlayBtnGroup.findFocus();
                if (focusedView instanceof TextView && mSeekBar != null && mSeekBar.isEnabled()) {
                    mSeekBar.requestFocus();
                    return true;
                }
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN ) {
                if(mPlayerTimeStartBtn.hasFocus()){
                    if(setMinPlayTimeChange("st",false))return true;
                }
                if (mSeekBar != null && mSeekBar.hasFocus()) {
                    if (mPlayBtnGroup != null) mPlayBtnGroup.requestFocus();
                    return true;
                }
                View focusedView = mPlayBtnGroup.findFocus();
                if (focusedView instanceof TextView) {
                    hideBottom();
                    return true;
                }
            }
            return super.onKeyDown(keyCode, event);
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP && event.getRepeatCount() == 0) {
            isLongPressTriggered = false;
            mLongPressRunnable = new Runnable() {
                @Override
                public void run() {
                    speedPlayStart();
                    isLongPressTriggered = true;
                }
            };
            mmHandler.postDelayed(mLongPressRunnable, LONG_PRESS_DELAY);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            // 移除长按回调
            if (mLongPressRunnable != null) {
                mmHandler.removeCallbacks(mLongPressRunnable);
                mLongPressRunnable = null;
            }
            if (isLongPressTriggered) {
                speedPlayEnd();
            } else {
                if (!isBottomVisible()) {
                    if (listener != null) {
                        listener.showEpisodeDialog();
                    } else {
                        showBottom();
                        myHandle.postDelayed(myRunnable, myHandleSeconds);
                    }
                }else {
                    return super.onKeyUp(keyCode, event);
                }
            }
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean onSingleTapConfirmed(MotionEvent e) {
        myHandle.removeCallbacks(myRunnable);
        if (!isBottomVisible()) {
            showBottom();
            // 闲置计时关闭
            myHandle.postDelayed(myRunnable, myHandleSeconds);
        } else {
            hideBottom();
        }
        return true;
    }
    
    private class LockRunnable implements Runnable {
        @Override
        public void run() {
            mLockView.setVisibility(INVISIBLE);
        }
    }
    
    private void resetBackExitGuard() {
        lastBackExitTime = 0L;
        if (backExitToast != null) {
            backExitToast.cancel();
            backExitToast = null;
        }
    }

    @Override
    public boolean onBackPressed() {
        if (isClickBackBtn) {
            isClickBackBtn = false;
            resetBackExitGuard();
            if (isBottomVisible()) {
                hideBottom();
            }
            return false;
        }
        if (super.onBackPressed()) {
            return true;
        }
        if (isBottomVisible()) {
            hideBottom();
            resetBackExitGuard();
            return true;
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if (lastBackExitTime == 0L || now - lastBackExitTime > BACK_EXIT_INTERVAL_MS) {
            lastBackExitTime = now;
            if (backExitToast != null) {
                backExitToast.cancel();
            }
            backExitToast = Toast.makeText(getContext(), "再按一次返回退出播放", Toast.LENGTH_SHORT);
            backExitToast.show();
            return true;
        }
        resetBackExitGuard();
        return false;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mHandler != null) {
            mHandler.removeCallbacksAndMessages(null);
        }
        if (myHandle != null) {
            myHandle.removeCallbacksAndMessages(null);
        }
        if (mmHandler != null) {
            mmHandler.removeCallbacksAndMessages(null);
        }
        resetBackExitGuard();
    }


    //尝试去bom
    public String getWebPlayUrlIfNeeded(String webPlayUrl) {
        if (webPlayUrl != null && !webPlayUrl.contains("127.0.0.1:9978") &&  webPlayUrl.contains(".m3u8")) {
            try {
                String urlEncode = URLEncoder.encode(webPlayUrl, "UTF-8");
                LOG.i("echo-BOM-------");
                return ControlManager.get().getAddress(true) + "proxy?go=bom&url=" + urlEncode;
            } catch (UnsupportedEncodingException e) {
                e.printStackTrace();
            }
        }
        return webPlayUrl;
    }

    public String encodeUrl(String url) {
        try {
            return URLEncoder.encode(url, "UTF-8");
        } catch (Exception e) {
            return url;
        }
    }

    public boolean switchPlayer(){
        try {
            int playerType= mPlayerConfig.getInt("pl");
            int p_type = (playerType == 1) ? playerType + 1 : (playerType == 2) ? playerType - 1 : playerType;
            if (p_type != playerType) {
                LOG.i("echo-switchPlayer: " + playerType + " -> " + p_type);
//                Toast.makeText(getContext(), "切换到"+(p_type==1?"IJK":"EXO"), Toast.LENGTH_SHORT).show();
                mPlayerConfig.put("pl", p_type);
                updatePlayerCfgView();
                listener.updatePlayerCfg();
            }else {
                LOG.i("echo-switchPlayer: skip unsupported playerType=" + playerType);
                return true;
            }
        }catch (Exception e){
            LOG.i("echo-switchPlayer error: " + e.getMessage());
            return true;
        }
        return false;
    }

    public void playM3u8(final String url, final HashMap<String, String> headers) {
        if(url.contains("url=")){
            listener.startPlayUrl(url, headers);
            return;
        }
        OkGo.getInstance().cancelTag("m3u8-1");
        OkGo.getInstance().cancelTag("m3u8-2");
        final HttpHeaders okGoHeaders = new HttpHeaders();
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                okGoHeaders.put(entry.getKey(), entry.getValue());
            }
        }
        OkGo.<String>get(url)
                .tag("m3u8-1")
                .headers(okGoHeaders)
                .execute(new AbsCallback<String>() {
                    @Override
                    public void onSuccess(Response<String> response) {
                        String content = response.body();
                        if (!content.startsWith("#EXTM3U")) {
                            listener.startPlayUrl(url, headers);
                            return;
                        }
                        String forwardUrl = extractForwardUrl(url, content);
                        if (forwardUrl.isEmpty()) {
                            LOG.i("echo-m3u81-to-play");
                            processM3u8Content(url, content, headers);
                        } else {
                            fetchAndProcessForwardUrl(forwardUrl, headers, okGoHeaders, url);
                        }
                    }

                    @Override
                    public String convertResponse(okhttp3.Response response) throws Throwable {
                        return response.body().string();
                    }

                    @Override
                    public void onError(Response<String> response) {
                        super.onError(response);
                        LOG.e("echo-m3u8请求错误1: " + response.getException());
                        listener.startPlayUrl(url, headers);
                    }
                });
    }

    private String extractForwardUrl(String baseUrl, String content) {
        String[] lines = content.split("\\r?\\n",50);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                // 只需要找接下来的几行
                for (int j = i + 1; j < lines.length; j++) {
                    String targetLine = lines[j].trim();
                    if (targetLine.isEmpty()) continue;
                    if (isValidM3u8Line(targetLine)) {
                        return resolveForwardUrl(baseUrl, targetLine);
                    }
                }
            }
        }
        return "";
    }

    private boolean isValidM3u8Line(String line) {
        return !line.startsWith("#") && (line.endsWith(".m3u8") || line.contains(".m3u8?"));
    }

    private void processM3u8Content(String url, String content, HashMap<String, String> headers) {
        String basePath = getBasePath(url);
        RemoteServer.m3u8Content = M3u8.purify(basePath, content);
        if (RemoteServer.m3u8Content == null || M3u8.currentAdCount==0) {
            LOG.i("echo-m3u8内容解析：未检测到广告");
            listener.startPlayUrl(url, headers);
        } else {
            String proxyUrl = ControlManager.get().getAddress(true) + "proxyM3u8";
            listener.onM3u8ProxyUrl(proxyUrl, url);
            listener.startPlayUrl(proxyUrl, headers);
            Toast.makeText(getContext(), "已移除视频广告 "+M3u8.currentAdCount+" 条", Toast.LENGTH_SHORT).show();
        }
    }

    private void fetchAndProcessForwardUrl(final String forwardUrl, final HashMap<String, String> headers,
                                           HttpHeaders okGoHeaders, final String fallbackUrl) {
        OkGo.<String>get(forwardUrl)
                .tag("m3u8-2")
                .headers(okGoHeaders)
                .execute(new AbsCallback<String>() {
                    @Override
                    public void onSuccess(Response<String> response) {
                        String content = response.body();
                        LOG.i("echo-m3u82-to-play");
                        processM3u8Content(forwardUrl, content, headers);
                    }
                    @Override
                    public String convertResponse(okhttp3.Response response) throws Throwable {
                        return response.body().string();
                    }
                    @Override
                    public void onError(Response<String> response) {
                        super.onError(response);
                        LOG.e("echo-重定向 m3u8 请求错误: " + response.getException());
                        listener.startPlayUrl(fallbackUrl, headers);
                    }
                });
    }

    private String getBasePath(String url) {
        int ilast = url.lastIndexOf('/');
        return url.substring(0, ilast + 1);
    }

    private String resolveForwardUrl(String baseUrl, String line) {
        try {
            // 使用 URL 构造器自动解析相对路径
            URL base = new URL(baseUrl);
            URL resolved = new URL(base, line);
            return resolved.toString();
        } catch (MalformedURLException e) {
            // 出现异常时可以记录日志，并返回原始 line
            LOG.e("echo-resolveForwardUrl异常: " + e.getMessage());
            return line;
        }
    }

    public String firstUrlByArray(String url)
    {
        try {
            JSONArray urlArray = new JSONArray(url);
            for (int i = 0; i < urlArray.length(); i++) {
                String item = urlArray.getString(i);
                if (item.contains("http")) {
                    url = item;
                    break; // 找到第一个立即终止循环
                }
            }
        } catch (JSONException e) {
        }
        return url;
    }

    public void evaluateScript(SourceBean sourceBean,String url, WebView web_view, XWalkView xWalk_view){
        String clickSelector = sourceBean.getClickSelector().trim();
        clickSelector=clickSelector.isEmpty()?VideoParseRuler.getHostScript(url):clickSelector;
        if (!clickSelector.isEmpty()) {
            String selector;
            if (clickSelector.contains(";") && !clickSelector.endsWith(";")) {
                String[] parts = clickSelector.split(";", 2);
                if (!url.contains(parts[0])) {
                    return;
                }
                selector = parts[1].trim();
            } else {
                selector = clickSelector.trim();
            }
            // 构造点击的 JS 代码
            String js = selector;
//            if(!selector.contains("click()"))js+=".click();";
            LOG.i("echo-javascript:" + js);
            if(web_view!=null){
                //4.4以上才支持这种写法
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                    web_view.evaluateJavascript(js, null);
                } else {
                    web_view.loadUrl("javascript:" + js);
                }
            }
            if(xWalk_view!=null){
                //4.0+开始全部支持这种写法
                xWalk_view.evaluateJavascript(js, null);
            }
        }
    }

    public void stopOther()
    {
        Thunder.stop(false);//停止磁力下载
        Jianpian.finish();//停止p2p下载
        App.getInstance().setDashData(null);
    }

    private static class CircleThumbDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int normalSize;
        private final int activeSize;
        private final float strokeWidth;
        private boolean active;

        CircleThumbDrawable(Context context) {
            normalSize = dp(context, 12);
            activeSize = dp(context, 16);
            strokeWidth = dp(context, 2);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(Color.WHITE);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokeWidth);
            strokePaint.setColor(Color.parseColor("#FF4081"));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            float cx = bounds.exactCenterX();
            float cy = bounds.exactCenterY();
            int size = active ? activeSize : normalSize;
            float radius = Math.max(0, size / 2f - strokeWidth / 2f);
            canvas.drawCircle(cx, cy, radius, fillPaint);
            canvas.drawCircle(cx, cy, radius, strokePaint);
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] stateSet) {
            boolean newActive = false;
            if (stateSet != null) {
                for (int state : stateSet) {
                    if (state == android.R.attr.state_pressed
                            || state == android.R.attr.state_focused
                            || state == android.R.attr.state_selected) {
                        newActive = true;
                        break;
                    }
                }
            }
            if (active == newActive) {
                return false;
            }
            active = newActive;
            invalidateSelf();
            return true;
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return activeSize;
        }

        @Override
        public int getIntrinsicHeight() {
            return activeSize;
        }

        private static int dp(Context context, float value) {
            return (int) (value * context.getResources().getDisplayMetrics().density + 0.5f);
        }
    }
}
