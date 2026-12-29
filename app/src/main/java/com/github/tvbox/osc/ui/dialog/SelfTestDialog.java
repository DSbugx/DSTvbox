package com.github.tvbox.osc.ui.dialog;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.SurfaceView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.github.tvbox.osc.server.ControlManager;
import com.github.tvbox.osc.ui.tv.QRCodeGen;
import com.github.tvbox.osc.util.AppLogRecorder;
import com.github.tvbox.osc.util.SelfTestRunner;

public final class SelfTestDialog {

    public static void show(final Context context, final Runnable onLogSizeChanged) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 24, 32, 16);
        root.setBackgroundColor(Color.parseColor("#111827"));

        TextView header = new TextView(context);
        header.setText("正在执行 V75 一键全面自检（含声画实播）...");
        header.setTextColor(Color.parseColor("#34D399"));
        header.setTextSize(16f);
        header.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(header);

        SurfaceView surfaceView = new SurfaceView(context);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(480, 270);
        svLp.gravity = Gravity.CENTER_HORIZONTAL;
        svLp.topMargin = 16;
        svLp.bottomMargin = 16;
        root.addView(surfaceView, svLp);

        ScrollView scroll = new ScrollView(context);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 360);
        final TextView logView = new TextView(context);
        logView.setTextColor(Color.parseColor("#E5E7EB"));
        logView.setTextSize(13f);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setText("初始化测试引擎...\n");
        scroll.addView(logView);
        root.addView(scroll, scLp);

        final SelfTestRunner[] runnerHolder = new SelfTestRunner[1];
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("影视仓库 · 一键自检")
                .setView(root)
                .setNeutralButton("扫码下载测试日志", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (runnerHolder[0] != null) runnerHolder[0].cancel();
                        showQrExport(context);
                    }
                })
                .setPositiveButton("关闭", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (runnerHolder[0] != null) runnerHolder[0].cancel();
                    }
                })
                .create();

        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                if (runnerHolder[0] != null) runnerHolder[0].cancel();
                if (onLogSizeChanged != null) onLogSizeChanged.run();
            }
        });
        dialog.show();

        SelfTestRunner runner = new SelfTestRunner(context, surfaceView, new SelfTestRunner.Listener() {
            @Override
            public void onStep(String status, String id, String title, String detail) {
                logView.append("[" + status + "] " + id + " " + title + "\n  " + detail + "\n");
                scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
            }

            @Override
            public void onComplete(int pass, int warn, int fail, long elapsedMs, String fullReport) {
                header.setText("自检完成：通过 " + pass + " · 警告 " + warn + " · 失败 " + fail + "（已同步日志）");
                header.setTextColor(fail == 0 ? Color.parseColor("#34D399") : Color.parseColor("#F87171"));
                logView.append("\n>>> 全部结果已写入日志，可点击下方「扫码下载测试日志」导出分析。\n");
                scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
                if (onLogSizeChanged != null) onLogSizeChanged.run();
            }
        });
        runnerHolder[0] = runner;
        runner.start();
    }

    private static void showQrExport(Context context) {
        ControlManager.get().startServer();
        String base = ControlManager.get().getAddress(false);
        if (TextUtils.isEmpty(base)) {
            Toast.makeText(context, "局域网服务未启动，请检查网络", Toast.LENGTH_SHORT).show();
            return;
        }
        String cleanBase = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        String url = cleanBase + "/log/page";
        Bitmap qr = QRCodeGen.generateBitmap(url, 420, 420, 2);
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(36, 36, 36, 20);
        if (qr != null) {
            ImageView iv = new ImageView(context);
            iv.setImageBitmap(qr);
            box.addView(iv, new LinearLayout.LayoutParams(420, 420));
        }
        TextView tip = new TextView(context);
        tip.setText("手机扫码打开即可查看自检报告并下载完整日志\n" + url + "\n当前日志大小：" + AppLogRecorder.get().getReadableSize());
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(0, 20, 0, 0);
        box.addView(tip);
        new AlertDialog.Builder(context)
                .setTitle("扫码下载测试日志")
                .setView(box)
                .setPositiveButton("关闭", null)
                .show();
    }
}
