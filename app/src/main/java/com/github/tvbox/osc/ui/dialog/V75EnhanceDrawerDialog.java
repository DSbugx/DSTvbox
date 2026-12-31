package com.github.tvbox.osc.ui.dialog;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.player.V75AudioPreset;
import com.github.tvbox.osc.player.V75VideoEnhance;

/**
 * 播放器右侧「视听增强」边看边调二合一液态玻璃抽屉（画质增强 + 影院音效，调整即生效）
 */
public class V75EnhanceDrawerDialog extends BaseDialog {

    public interface OnEnhanceChangeListener {
        void onNeedReloadRenderer();
    }

    private final TextView[] videoBtns = new TextView[4];
    private final TextView[] audioBtns = new TextView[4];
    private final OnEnhanceChangeListener changeListener;

    public V75EnhanceDrawerDialog(@NonNull Context context, OnEnhanceChangeListener listener) {
        super(context);
        this.changeListener = listener;
        setContentView(R.layout.dialog_v75_enhance);
        setCanceledOnTouchOutside(true);
        initViews();
    }

    private void initViews() {
        View root = findViewById(android.R.id.content);
        if (root != null) {
            root.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss();
                }
            });
        }

        videoBtns[0] = findViewById(R.id.btnVideoOriginal);
        videoBtns[1] = findViewById(R.id.btnVideoSharp);
        videoBtns[2] = findViewById(R.id.btnVideoCinema);
        videoBtns[3] = findViewById(R.id.btnVideoVivid);

        audioBtns[0] = findViewById(R.id.btnAudioOriginal);
        audioBtns[1] = findViewById(R.id.btnAudioVocal);
        audioBtns[2] = findViewById(R.id.btnAudioCinema);
        audioBtns[3] = findViewById(R.id.btnAudioNight);

        View.OnKeyListener leftCloseListener = new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                    dismiss();
                    return true;
                }
                return false;
            }
        };
        // 左列按钮按 ◀ 直接收起抽屉回到播放画面
        if (videoBtns[0] != null) videoBtns[0].setOnKeyListener(leftCloseListener);
        if (videoBtns[2] != null) videoBtns[2].setOnKeyListener(leftCloseListener);
        if (audioBtns[0] != null) audioBtns[0].setOnKeyListener(leftCloseListener);
        if (audioBtns[2] != null) audioBtns[2].setOnKeyListener(leftCloseListener);

        for (int i = 0; i < 4; i++) {
            final int mode = i;
            if (videoBtns[i] != null) videoBtns[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean wasGl = V75VideoEnhance.isGlEnhanceActive();
                    V75VideoEnhance.setMode(mode);
                    boolean nowGl = V75VideoEnhance.isGlEnhanceActive();
                    refreshSelection();
                    if (wasGl != nowGl && changeListener != null) {
                        Toast.makeText(getContext(), "画质已切换：" + V75VideoEnhance.getModeName(mode), Toast.LENGTH_SHORT).show();
                        changeListener.onNeedReloadRenderer();
                    } else {
                        com.github.tvbox.osc.player.render.V75GlRenderView.requestActiveRender();
                        Toast.makeText(getContext(), "画质实时生效：" + V75VideoEnhance.getModeName(mode), Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        for (int i = 0; i < 4; i++) {
            final int preset = i;
            if (audioBtns[i] != null) audioBtns[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    V75AudioPreset.setPreset(preset);
                    refreshSelection();
                    Toast.makeText(getContext(), "音效实时生效：" + V75AudioPreset.getPresetName(preset), Toast.LENGTH_SHORT).show();
                }
            });
        }

        refreshSelection();
    }

    @Override
    public void show() {
        super.show();
        if (!isShowing()) return;
        Window window = getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        final int activeVideo = V75VideoEnhance.getMode();
        final int vIdx = (activeVideo >= 0 && activeVideo < 4) ? activeVideo : 0;
        final TextView target = (videoBtns[vIdx] != null) ? videoBtns[vIdx] : audioBtns[0];
        if (target != null) {
            target.post(new Runnable() {
                @Override
                public void run() {
                    if (isShowing() && target != null) {
                        target.requestFocus();
                    }
                }
            });
        }
    }

    private void refreshSelection() {
        int curVideo = V75VideoEnhance.getMode();
        int curAudio = V75AudioPreset.getPreset();
        for (int i = 0; i < 4; i++) {
            boolean vSel = (i == curVideo);
            if (videoBtns[i] != null) {
                videoBtns[i].setSelected(vSel);
                videoBtns[i].setTypeface(Typeface.DEFAULT, vSel ? Typeface.BOLD : Typeface.NORMAL);
                videoBtns[i].setTextColor(vSel ? Color.WHITE : Color.parseColor("#CBD5E1"));
            }

            boolean aSel = (i == curAudio);
            if (audioBtns[i] != null) {
                audioBtns[i].setSelected(aSel);
                audioBtns[i].setTypeface(Typeface.DEFAULT, aSel ? Typeface.BOLD : Typeface.NORMAL);
                audioBtns[i].setTextColor(aSel ? Color.WHITE : Color.parseColor("#CBD5E1"));
            }
        }
    }
}
