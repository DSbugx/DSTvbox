package com.github.tvbox.osc.ui.dialog;

import android.content.Context;
import android.graphics.Bitmap;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.github.tvbox.osc.R;

/**
 * Unified V75 Obsidian Glass Modal Dialog (replaces Android white AlertDialog).
 */
public class V75ModalDialog extends BaseDialog {
    private final TextView tvTitle;
    private final View flQrTray;
    private final ImageView ivQr;
    private final TextView tvMessage;
    private final TextView tvHighlight;
    private final TextView btnNeutral;
    private final TextView btnNegative;
    private final TextView btnPositive;

    public V75ModalDialog(@NonNull Context context) {
        super(context, R.style.V75ModalDialogStyle);
        setContentView(R.layout.dialog_v75_modal);
        setCanceledOnTouchOutside(true);
        tvTitle = findViewById(R.id.tvModalTitle);
        flQrTray = findViewById(R.id.flModalQrTray);
        ivQr = findViewById(R.id.ivModalQr);
        tvMessage = findViewById(R.id.tvModalMessage);
        tvHighlight = findViewById(R.id.tvModalHighlight);
        btnNeutral = findViewById(R.id.btnModalNeutral);
        btnNegative = findViewById(R.id.btnModalNegative);
        btnPositive = findViewById(R.id.btnModalPositive);
    }

    public V75ModalDialog setTitleText(String title) {
        if (tvTitle != null) tvTitle.setText(title == null ? "" : title);
        return this;
    }

    public V75ModalDialog setMessageText(String message) {
        if (tvMessage != null) {
            if (TextUtils.isEmpty(message)) {
                tvMessage.setVisibility(View.GONE);
            } else {
                tvMessage.setVisibility(View.VISIBLE);
                tvMessage.setText(message);
            }
        }
        return this;
    }

    public V75ModalDialog setMessageCentered(boolean centered) {
        if (tvMessage != null) {
            tvMessage.setGravity(centered ? Gravity.CENTER : Gravity.START);
        }
        return this;
    }

    public V75ModalDialog setHighlightText(String text) {
        if (tvHighlight != null) {
            if (TextUtils.isEmpty(text)) {
                tvHighlight.setVisibility(View.GONE);
            } else {
                tvHighlight.setVisibility(View.VISIBLE);
                tvHighlight.setText(text);
            }
        }
        return this;
    }

    public V75ModalDialog setQrBitmap(Bitmap bitmap) {
        if (flQrTray != null && ivQr != null) {
            if (bitmap != null) {
                ivQr.setImageBitmap(bitmap);
                flQrTray.setVisibility(View.VISIBLE);
            } else {
                flQrTray.setVisibility(View.GONE);
            }
        }
        return this;
    }

    public V75ModalDialog setPositiveButton(String label, final Runnable action) {
        if (btnPositive != null && !TextUtils.isEmpty(label)) {
            btnPositive.setText(label);
            btnPositive.setVisibility(View.VISIBLE);
            btnPositive.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss();
                    if (action != null) action.run();
                }
            });
        }
        return this;
    }

    public V75ModalDialog setNegativeButton(String label, final Runnable action) {
        if (btnNegative != null && !TextUtils.isEmpty(label)) {
            btnNegative.setText(label);
            btnNegative.setVisibility(View.VISIBLE);
            btnNegative.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss();
                    if (action != null) action.run();
                }
            });
        }
        return this;
    }

    public V75ModalDialog setNeutralButton(String label, final Runnable action) {
        if (btnNeutral != null && !TextUtils.isEmpty(label)) {
            btnNeutral.setText(label);
            btnNeutral.setVisibility(View.VISIBLE);
            btnNeutral.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss();
                    if (action != null) action.run();
                }
            });
        }
        return this;
    }

    @Override
    public void show() {
        super.show();
        if (btnPositive != null && btnPositive.getVisibility() == View.VISIBLE) {
            btnPositive.post(new Runnable() {
                @Override
                public void run() {
                    if (isShowing()) btnPositive.requestFocus();
                }
            });
        } else if (btnNegative != null && btnNegative.getVisibility() == View.VISIBLE) {
            btnNegative.post(new Runnable() {
                @Override
                public void run() {
                    if (isShowing()) btnNegative.requestFocus();
                }
            });
        }
    }
}
