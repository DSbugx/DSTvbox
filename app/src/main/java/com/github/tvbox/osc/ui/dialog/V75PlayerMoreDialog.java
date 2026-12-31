package com.github.tvbox.osc.ui.dialog;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.github.tvbox.osc.R;

/**
 * Full-height right-side liquid-glass drawer ("更多") for the V75 Golden-7 player bar.
 * Houses audio/video enhancement, per-video smooth mode, audio sync, intro/outro skip,
 * refresh/replay, player engine, and decoder.
 */
public class V75PlayerMoreDialog extends Dialog {

    public interface OnActionListener {
        void onEnhance();
        void onToggleSmoothMode();
        void onAudioSync();
        void onSkipStart();
        void onSkipEnd();
        void onRefresh();
        void onReplay();
        void onSwitchPlayer();
        void onSwitchDecode();
    }

    private final String enhanceText;
    private final String smoothModeText;
    private final boolean smoothModeActive;
    private final String audioSyncText;
    private final String startText;
    private final String endText;
    private final String playerText;
    private final String decodeText;
    private final OnActionListener listener;

    public V75PlayerMoreDialog(
            @NonNull Context context,
            String enhanceText,
            String smoothModeText,
            boolean smoothModeActive,
            String audioSyncText,
            String startText,
            String endText,
            String playerText,
            String decodeText,
            OnActionListener listener) {
        super(context, R.style.CustomDialogStyleDim);
        this.enhanceText = enhanceText;
        this.smoothModeText = smoothModeText;
        this.smoothModeActive = smoothModeActive;
        this.audioSyncText = audioSyncText;
        this.startText = startText;
        this.endText = endText;
        this.playerText = playerText;
        this.decodeText = decodeText;
        this.listener = listener;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dialog_v75_player_more);
        setCanceledOnTouchOutside(true);

        bindValue(R.id.tvMoreEnhanceVal, enhanceText, "画质 · 帝瓦雷音效");
        bindValue(R.id.tvMoreSmoothModeVal, smoothModeText, "已关闭 · 卡顿时开启");
        TextView tvSmooth = findViewById(R.id.tvMoreSmoothModeVal);
        if (tvSmooth != null) {
            tvSmooth.setTextColor(Color.parseColor(smoothModeActive ? "#38BDF8" : "#94A3B8"));
        }
        bindValue(R.id.tvMoreAudioSyncVal, audioSyncText, "0 ms (默认)");
        bindValue(R.id.tvMoreStartVal, startText, "00:00");
        bindValue(R.id.tvMoreEndVal, endText, "00:00");
        bindValue(R.id.tvMorePlayerVal, playerText, "EXO播放器");
        bindValue(R.id.tvMoreDecodeVal, decodeText, "硬解");

        bindClick(R.id.rowMoreEnhance, () -> { if (listener != null) listener.onEnhance(); });
        bindClick(R.id.rowMoreSmoothMode, () -> { if (listener != null) listener.onToggleSmoothMode(); });
        bindClick(R.id.rowMoreAudioSync, () -> { if (listener != null) listener.onAudioSync(); });
        bindClick(R.id.rowMoreStart, () -> { if (listener != null) listener.onSkipStart(); });
        bindClick(R.id.rowMoreEnd, () -> { if (listener != null) listener.onSkipEnd(); });
        bindClick(R.id.rowMoreRefresh, () -> { if (listener != null) listener.onRefresh(); });
        bindClick(R.id.rowMoreRetry, () -> { if (listener != null) listener.onReplay(); });
        bindClick(R.id.rowMorePlayer, () -> { if (listener != null) listener.onSwitchPlayer(); });
        bindClick(R.id.rowMoreDecode, () -> { if (listener != null) listener.onSwitchDecode(); });

        View first = findViewById(R.id.rowMoreEnhance);
        if (first != null) {
            first.post(first::requestFocus);
        }
    }

    private void bindValue(int id, String val, String fallback) {
        TextView tv = findViewById(id);
        if (tv != null) {
            String display = (val != null && !val.trim().isEmpty()) ? val.trim() : fallback;
            tv.setText(display);
        }
    }

    private void bindClick(int id, Runnable action) {
        View v = findViewById(id);
        if (v != null) {
            v.setOnClickListener(view -> {
                dismiss();
                action.run();
            });
            v.setOnKeyListener((view, keyCode, event) -> {
                if (event.getAction() == android.view.KeyEvent.ACTION_DOWN
                        && keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                    dismiss();
                    return true;
                }
                return false;
            });
        }
    }

    @Override
    public void show() {
        super.show();
        Window window = getWindow();
        if (window != null) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.END;
            lp.dimAmount = 0f;
            window.setAttributes(lp);
        }
    }
}
