package com.github.tvbox.osc.ui.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.SurfaceView;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.github.tvbox.osc.R;
import com.github.tvbox.osc.server.ControlManager;
import com.github.tvbox.osc.ui.tv.QRCodeGen;
import com.github.tvbox.osc.util.AppLogRecorder;
import com.github.tvbox.osc.util.SelfTestRunner;

import java.util.concurrent.atomic.AtomicBoolean;

public final class SelfTestDialog {

    public static Dialog show(final Context context, final Runnable onLogSizeChanged) {
        if (context == null) return null;
        if (context instanceof Activity && (((Activity) context).isFinishing() || ((Activity) context).isDestroyed())) {
            return null;
        }
        final BaseDialog dialog = new BaseDialog(context, R.style.V75ModalDialogStyle);
        dialog.setContentView(R.layout.dialog_v75_selftest);
        dialog.setCanceledOnTouchOutside(false);

        final TextView header = dialog.findViewById(R.id.tvSelfTestHeader);
        final SurfaceView surfaceView = dialog.findViewById(R.id.svSelfTestPreview);
        final ScrollView scroll = dialog.findViewById(R.id.svSelfTestLog);
        final TextView logView = dialog.findViewById(R.id.tvSelfTestLog);
        final View btnQr = dialog.findViewById(R.id.btnSelfTestQr);
        final View btnClose = dialog.findViewById(R.id.btnSelfTestClose);

        if (surfaceView != null) {
            surfaceView.setZOrderMediaOverlay(true);
        }

        final SelfTestRunner[] runnerHolder = new SelfTestRunner[1];
        final AtomicBoolean dismissed = new AtomicBoolean(false);

        if (btnQr != null) {
            btnQr.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (runnerHolder[0] != null) runnerHolder[0].cancel();
                    dialog.dismiss();
                    showQrExport(context);
                }
            });
        }
        if (btnClose != null) {
            btnClose.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (runnerHolder[0] != null) runnerHolder[0].cancel();
                    dialog.dismiss();
                }
            });
        }

        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                dismissed.set(true);
                if (runnerHolder[0] != null) runnerHolder[0].cancel();
                if (onLogSizeChanged != null) onLogSizeChanged.run();
            }
        });
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setGravity(android.view.Gravity.CENTER);
            dialog.getWindow().setLayout(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        if (btnClose != null) {
            btnClose.post(new Runnable() {
                @Override
                public void run() {
                    if (dialog.isShowing()) btnClose.requestFocus();
                }
            });
        }

        SelfTestRunner runner = new SelfTestRunner(context, surfaceView, new SelfTestRunner.Listener() {
            @Override
            public void onStep(String status, String id, String title, String detail) {
                if (dismissed.get() || !dialog.isShowing() || logView == null) return;
                logView.append("[" + status + "] " + id + " " + title + "\n  " + detail + "\n");
                if (scroll != null) {
                    scroll.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!dismissed.get() && dialog.isShowing()) {
                                scroll.fullScroll(ScrollView.FOCUS_DOWN);
                            }
                        }
                    });
                }
            }

            @Override
            public void onComplete(int pass, int warn, int fail, long elapsedMs, String fullReport) {
                if (dismissed.get() || !dialog.isShowing()) return;
                if (header != null) {
                    header.setText("通过 " + pass + " · 警告 " + warn + " · 失败 " + fail);
                    header.setTextColor(fail == 0 ? Color.parseColor("#34D399") : Color.parseColor("#F87171"));
                }
                if (logView != null) {
                    logView.append("\n>>> 全部结果已写入日志，可点击下方「扫码下载测试日志」导出分析。\n");
                }
                if (scroll != null) {
                    scroll.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!dismissed.get() && dialog.isShowing()) {
                                scroll.fullScroll(ScrollView.FOCUS_DOWN);
                            }
                        }
                    });
                }
                if (onLogSizeChanged != null) onLogSizeChanged.run();
            }
        });
        runnerHolder[0] = runner;
        runner.start();
        return dialog;
    }

    private static void showQrExport(Context context) {
        if (context instanceof Activity && (((Activity) context).isFinishing() || ((Activity) context).isDestroyed())) {
            return;
        }
        ControlManager.get().startServer();
        String base = ControlManager.get().getAddress(false);
        if (TextUtils.isEmpty(base)) {
            Toast.makeText(context, "局域网服务未启动，请检查电视网络", Toast.LENGTH_SHORT).show();
            return;
        }
        String cleanBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        String url = cleanBase + "/log/page";
        Bitmap qr = QRCodeGen.generateBitmap(url, 420, 420, 2);
        new V75ModalDialog(context)
                .setTitleText("扫码下载自检日志")
                .setQrBitmap(qr)
                .setMessageText("手机扫码或在局域网浏览器打开，点击「下载完整日志」即可导出（当前大小：" + AppLogRecorder.get().getReadableSize() + "）")
                .setMessageCentered(true)
                .setHighlightText(url)
                .setPositiveButton("关闭", null)
                .show();
    }
}
