package com.github.tvbox.osc.ui.dialog;

import android.content.Context;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.github.tvbox.osc.BuildConfig;
import com.github.tvbox.osc.R;

import org.jetbrains.annotations.NotNull;

public class AboutDialog extends BaseDialog {
    private final View btnClose;

    public AboutDialog(@NonNull @NotNull Context context) {
        super(context, R.style.V75ModalDialogStyle);
        setContentView(R.layout.dialog_about);
        setCanceledOnTouchOutside(true);
        TextView tvVer = findViewById(R.id.tvAboutVerBadge);
        if (tvVer != null) {
            tvVer.setText("v" + BuildConfig.VERSION_NAME);
        }
        btnClose = findViewById(R.id.btnAboutClose);
        if (btnClose != null) {
            btnClose.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss();
                }
            });
        }
    }

    @Override
    public void show() {
        super.show();
        if (btnClose != null) {
            btnClose.post(new Runnable() {
                @Override
                public void run() {
                    if (isShowing()) btnClose.requestFocus();
                }
            });
        }
    }
}
