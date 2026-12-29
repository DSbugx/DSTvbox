package com.fongmi.android.tv.ui.dialog;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.utils.AppLogRecorder;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.QRCode;
import com.fongmi.android.tv.utils.ResUtil;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public final class LogExportDialog {

    public static void show(FragmentActivity activity, Runnable onChanged) {
        PermissionUtil.requestLocalNetwork(activity, granted -> {
            if (!granted || activity.isFinishing() || activity.isDestroyed()) return;
            if (!Server.get().start()) {
                Notify.show(R.string.server_start_failed);
                return;
            }
            String url = Server.get().getAddress() + "/log/page";
            Bitmap qr = QRCode.getWhiteBitmap(url, QRCode.DEFAULT_SIZE, 4);

            LinearLayout container = new LinearLayout(activity);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setGravity(Gravity.CENTER_HORIZONTAL);
            int pad = ResUtil.dp2px(20);
            container.setPadding(pad, pad, pad, pad / 2);

            if (qr != null) {
                ImageView iv = new ImageView(activity);
                int size = ResUtil.dp2px(QRCode.DEFAULT_SIZE);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
                iv.setLayoutParams(lp);
                iv.setImageBitmap(qr);
                container.addView(iv);
            }

            TextView tip = new TextView(activity);
            tip.setText(activity.getString(R.string.setting_debug_log_tip, url, AppLogRecorder.get().getReadableSize()));
            tip.setTextSize(14f);
            tip.setGravity(Gravity.CENTER);
            tip.setPadding(0, ResUtil.dp2px(12), 0, 0);
            container.addView(tip);

            new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.setting_debug_log)
                    .setView(container)
                    .setNeutralButton(R.string.setting_debug_log_clear, (dialog, which) -> {
                        AppLogRecorder.get().clear();
                        if (onChanged != null) onChanged.run();
                        Notify.show(R.string.setting_debug_log_cleared);
                    })
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
        });
    }
}
