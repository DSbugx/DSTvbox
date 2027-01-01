package com.github.tvbox.osc.ui.dialog;

import android.content.Context;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.github.tvbox.osc.R;

import org.greenrobot.eventbus.EventBus;
import org.jetbrains.annotations.NotNull;

public class DescDialog extends BaseDialog {

    public DescDialog(@NonNull @NotNull Context context) {
        super(context);
        setContentView(R.layout.dialog_desc);
        setCanceledOnTouchOutside(true);
        View backdrop = findViewById(R.id.descRootBackdrop);
        if (backdrop != null) {
            backdrop.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss();
                }
            });
        }
    }

    public void setDescribe(String describe) {
        TextView tvDescribe = findViewById(R.id.describe);
        if (tvDescribe != null) {
            tvDescribe.setText(formatDescription(describe));
            tvDescribe.requestFocus();
            tvDescribe.requestFocusFromTouch();
        }
    }

    private String formatDescription(String raw) {
        if (TextUtils.isEmpty(raw)) return "暂无简介";
        String text = raw.trim();
        // 将爬虫挤在一行的元信息字段自动分行排版，提升大屏阅读观感
        text = text.replaceAll("(?<!\n)(别名[:：]|类型[:：]|国家[:：]|地区[:：]|导演[:：]|主演[:：]|演员[:：]|时间[:：]|年份[:：]|语言[:：]|片长[:：]|评分[:：]|源站[:：]|剧情[:：]|简介[:：])", "\n$1");
        text = text.replaceAll("^\n+", "");
        text = text.replaceAll("\n{3,}", "\n\n");
        return text;
    }

    private void init(Context context) {
        EventBus.getDefault().register(this);
        setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                EventBus.getDefault().unregister(this);
            }
        });
    }

    @Override
    public void show() {
        super.show();
        if (!isShowing()) return;
        Window window = getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }
        final View focusView = findViewById(R.id.describe);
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
