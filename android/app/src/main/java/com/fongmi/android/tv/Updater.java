package com.fongmi.android.tv;

import android.app.Activity;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.fongmi.android.tv.databinding.DialogUpdateBinding;
import com.fongmi.android.tv.service.UpdateService;
import com.fongmi.android.tv.utils.Github;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.PermissionUtil;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.UpdateInstaller;
import com.github.catvod.utils.Logger;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.lang.ref.WeakReference;

/**
 * 应用内更新（对齐 FongMi/TV 上游架构 + 国内镜像链）。
 *
 * - 全局单例 + 状态机（checking/downloading/paused/ready），杜绝叠窗与重复检查
 * - 检查走 Github 双通道（官方 API → jsDelivr 降级），10s 短超时快速失败
 * - 下载/校验在前台服务 UpdateService 中进行，切页面、锁屏不中断
 * - 下载完成后经 digest + 签名校验再拉起安装
 */
public class Updater {

    /** 弹窗阶段：更新说明 → 下载 → 校验 → 安装；失败可在弹窗内直接重试 */
    private enum Step {IDLE, DOWNLOADING, PAUSED, VERIFYING, INSTALLING, READY, ERROR}

    private Step step = Step.IDLE;
    private String message = "";
    private WeakReference<Activity> activity = new WeakReference<>(null);
    private DialogUpdateBinding binding;
    private AlertDialog dialog;
    private UpdatePackage update;
    private File ready;
    private boolean forced;
    private volatile boolean checking;
    private volatile boolean downloading;
    private volatile boolean paused;

    private static class Loader {
        static final Updater INSTANCE = new Updater();
    }

    private Updater() {
    }

    public static Updater get() {
        return Loader.INSTANCE;
    }

    /**
     * @param force  true=用户手动检查（设置页）；false=自动检查
     */
    public void start(Activity activity, boolean force) {
        Logger.d("Updater: start force=" + force + " activity=" + activity);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (force) {
            Notify.show(R.string.update_check);
            Setting.putUpdate(true);
        }
        if (!Setting.getUpdate()) return;
        this.forced = force;
        this.activity = new WeakReference<>(activity);
        if (ready != null && !ready.isFile()) {
            // 安装包已被清理，重新走检查流程
            ready = null;
            step = Step.IDLE;
        }
        if (downloading || paused || ready != null) {
            // 已有进行中的更新/待安装包，直接回到弹窗，不再重复下载
            if (force) App.post(this::show);
            return;
        }
        if (checking) return;
        checking = true;
        App.execute(this::check);
    }

    private void check() {
        try {
            UpdatePackage result = Github.check();
            App.post(() -> onChecked(result, null));
        } catch (Exception e) {
            Logger.e("Updater", e);
            String msg = e.getMessage();
            App.post(() -> onChecked(null, msg));
        }
    }

    private void onChecked(UpdatePackage result, String error) {
        Logger.d("Updater: checked result=" + (result != null ? result.version() : "null") + " error=" + error);
        checking = false;
        if (error != null) {
            if (forced) Notify.show(ResUtil.getString(R.string.update_check_failed, error));
            return;
        }
        if (result == null) {
            if (forced) showLatest();
            return;
        }
        this.update = result;
        step = Step.IDLE;
        show();
    }

    // ==================== 弹窗 ====================

    private void show() {
        Activity a = activity.get();
        if (a == null || a.isFinishing() || a.isDestroyed() || update == null) return;
        Logger.d("Updater: show dialog " + update.version());
        if (dialog != null && dialog.isShowing()) {
            updateDialogState();
            return;
        }
        binding = DialogUpdateBinding.inflate(LayoutInflater.from(a));
        binding.desc.setText(update.notes() != null ? cleanNotes(update.notes()) : ResUtil.getString(R.string.update_no_notes));
        dialog = new MaterialAlertDialogBuilder(a)
                .setTitle(ResUtil.getString(R.string.update_version, update.version()))
                .setView(binding.getRoot())
                .setPositiveButton(R.string.update_confirm, null)
                .setNegativeButton(R.string.dialog_negative, null)
                .setCancelable(false)
                .create();
        dialog.setOnDismissListener(d -> {
            if (dialog == d) {
                dialog = null;
                binding = null;
            }
        });
        dialog.show();
        styleDarkCinemaDialog(dialog);
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(this::confirm);
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(this::cancel);
        int maxHeight = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.5f);
        binding.getRoot().post(() -> {
            if (binding == null || binding.getRoot().getHeight() <= maxHeight) return;
            ViewGroup.LayoutParams params = binding.getRoot().getLayoutParams();
            params.height = maxHeight;
            binding.getRoot().setLayoutParams(params);
        });
        updateDialogState();
    }

    private void showLatest() {
        Activity a = activity.get();
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        if (dialog != null && dialog.isShowing()) return;
        binding = DialogUpdateBinding.inflate(LayoutInflater.from(a));
        binding.desc.setText(BuildConfig.VERSION_NAME);
        dialog = new MaterialAlertDialogBuilder(a)
                .setTitle(ResUtil.getString(R.string.update_latest))
                .setView(binding.getRoot())
                .setPositiveButton(R.string.update_confirm, null)
                .setNegativeButton(R.string.dialog_negative, null)
                .create();
        dialog.setOnDismissListener(d -> {
            if (dialog == d) {
                dialog = null;
                binding = null;
            }
        });
        dialog.show();
        styleDarkCinemaDialog(dialog);
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setVisibility(View.GONE);
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setText(R.string.update_confirm);
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(v -> dismiss());
    }

    /** Apply live CinemaTheme styling with Noto Sans SC typography and clear focus highlight. */
    private void styleDarkCinemaDialog(AlertDialog d) {
        if (d == null) return;
        com.fongmi.android.tv.utils.CinemaTheme.Palette p = com.fongmi.android.tv.utils.CinemaTheme.current();
        android.graphics.Typeface tf = null;
        try {
            tf = androidx.core.content.res.ResourcesCompat.getFont(d.getContext(), R.font.kdy_font);
        } catch (Throwable ignored) {
        }
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(com.fongmi.android.tv.utils.CinemaTheme.dialogBg());
        }
        TextView titleView = d.findViewById(androidx.appcompat.R.id.alertTitle);
        if (titleView != null) {
            titleView.setTextColor(p.text);
            titleView.setTextSize(19);
            if (tf != null) titleView.setTypeface(tf, android.graphics.Typeface.BOLD);
        }
        if (binding != null && binding.desc != null) {
            if (tf != null) binding.desc.setTypeface(tf);
            binding.desc.setTextColor(p.textMuted);
            binding.progress.status.setTextColor(p.text);
            binding.progress.detail.setTextColor(p.textMuted);
            if (tf != null) binding.progress.status.setTypeface(tf, android.graphics.Typeface.BOLD);
            if (tf != null) binding.progress.detail.setTypeface(tf);
        }
        int[] btnIds = {DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE};
        for (int id : btnIds) {
            Button btn = d.getButton(id);
            if (btn != null) {
                btn.setBackgroundTintList(null);
                btn.setBackground(com.fongmi.android.tv.utils.CinemaTheme.secondaryBtnBg());
                btn.setTextColor(com.fongmi.android.tv.utils.CinemaTheme.pillTextColors());
                if (tf != null) btn.setTypeface(tf, android.graphics.Typeface.BOLD);
                btn.setTextSize(14);
                btn.setPadding(ResUtil.dp2px(18), ResUtil.dp2px(8), ResUtil.dp2px(18), ResUtil.dp2px(8));
            }
        }
    }

    /** 去掉更新说明里的 Markdown 标记 */
    private static String cleanNotes(String notes) {
        return notes.replaceAll("(?m)^#+\\s*", "").replace("**", "").replace("`", "").replaceAll("(?m)^(\\s*)[-*]\\s+", "$1• ").trim();
    }

    private void setStep(Step step) {
        setStep(step, "");
    }

    private void setStep(Step step, String message) {
        this.step = step;
        this.message = message;
        updateDialogState();
    }

    private void updateDialogState() {
        if (dialog == null || !dialog.isShowing() || binding == null) return;
        boolean idle = step == Step.IDLE;
        binding.scroll.setVisibility(idle ? View.VISIBLE : View.GONE);
        binding.progress.getRoot().setVisibility(idle ? View.GONE : View.VISIBLE);
        if (!idle) {
            // 进入下载态后内容变短，解除之前为更新日志锁定的高度，避免弹窗中间大片空白
            ViewGroup.LayoutParams params = binding.getRoot().getLayoutParams();
            if (params != null && params.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                binding.getRoot().setLayoutParams(params);
            }
        }
        boolean working = step == Step.DOWNLOADING || step == Step.VERIFYING || step == Step.INSTALLING;
        binding.progress.loading.getRoot().setVisibility(working ? View.VISIBLE : View.GONE);
        binding.progress.bar.setVisibility(step == Step.DOWNLOADING || step == Step.PAUSED ? View.VISIBLE : View.GONE);
        binding.progress.detail.setVisibility(step == Step.DOWNLOADING ? View.VISIBLE : View.GONE);
        switch (step) {
            case IDLE:
                setButtons(ResUtil.getString(R.string.update_confirm), ResUtil.getString(R.string.dialog_negative));
                break;
            case DOWNLOADING:
                binding.progress.status.setText(R.string.update_downloading);
                setButtons(ResUtil.getString(R.string.update_pause), ResUtil.getString(R.string.dialog_negative));
                break;
            case PAUSED:
                binding.progress.status.setText(R.string.update_paused);
                setButtons(ResUtil.getString(R.string.update_resume), ResUtil.getString(R.string.dialog_negative));
                break;
            case VERIFYING:
                binding.progress.status.setText("下载完成，正在校验安装包…");
                setButtons(null, null);
                break;
            case INSTALLING:
                binding.progress.status.setText("准备就绪，正在打开安装界面…");
                setButtons(null, null);
                break;
            case READY:
                binding.progress.status.setText(message.isEmpty() ? "新版本已下载好，可以安装了" : message);
                setButtons("立即安装", "稍后");
                break;
            case ERROR:
                binding.progress.status.setText(message);
                setButtons("重试", ResUtil.getString(R.string.dialog_negative));
                break;
        }
    }

    private void setButtons(String positive, String negative) {
        Button pos = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        Button neg = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
        pos.setVisibility(positive == null ? View.GONE : View.VISIBLE);
        neg.setVisibility(negative == null ? View.GONE : View.VISIBLE);
        if (positive != null) pos.setText(positive);
        if (negative != null) neg.setText(negative);
        if (positive != null) pos.post(pos::requestFocus);
    }

    private void confirm(View view) {
        Logger.d("Updater: confirm clicked step=" + step);
        if (update == null) return;
        switch (step) {
            case PAUSED:
                UpdateService.resume();
                paused = false;
                downloading = true;
                setStep(Step.DOWNLOADING);
                return;
            case DOWNLOADING:
                UpdateService.pause();
                return;
            case READY:
                if (ready != null && ready.isFile()) {
                    install(ready);
                    return;
                }
                break;
            case VERIFYING:
            case INSTALLING:
                return;
        }
        ready = null;
        downloading = true;
        paused = false;
        if (binding != null) {
            binding.progress.bar.setProgress(0);
            binding.progress.detail.setText("正在连接…");
        }
        setStep(Step.DOWNLOADING);
        Activity a = activity.get();
        if (a instanceof androidx.fragment.app.FragmentActivity && !PermissionUtil.hasNotificationPermission()) {
            // Android 13+ 通知权限：未授权先请求，授权与否都继续下载（进度在弹窗内也可见）
            PermissionUtil.requestNotification((androidx.fragment.app.FragmentActivity) a, granted -> beginDownload());
        } else {
            beginDownload();
        }
    }

    private void beginDownload() {
        if (update == null || !downloading) return;
        UpdateService.start(update);
    }

    private void cancel(View view) {
        Logger.d("Updater: cancel clicked downloading=" + downloading);
        if (downloading || paused) {
            UpdateService.cancel();
            downloading = false;
            paused = false;
            step = Step.IDLE;
        } else if (step == Step.IDLE) {
            // 未开始下载就取消：关闭自动检查更新（对齐上游语义）
            Setting.putUpdate(false);
        }
        dismiss();
    }

    private void dismiss() {
        try {
            if (dialog != null) dialog.dismiss();
        } catch (Exception ignored) {
        }
    }

    /** Activity 销毁时收起弹窗，下载由服务继续并经通知栏呈现 */
    public void onActivityDestroyed(Activity activity) {
        if (this.activity.get() != activity) return;
        App.post(() -> {
            try {
                if (dialog != null) dialog.dismiss();
            } catch (Exception ignored) {
            }
        });
    }

    // ==================== 服务回调（下载线程 → 主线程） ====================

    public void onProgress(int percent, long speed, long eta) {
        App.post(() -> {
            if (paused) {
                // 从通知栏"继续"后收到首个进度，恢复下载态
                paused = false;
                downloading = true;
                setStep(Step.DOWNLOADING);
            }
            if (binding == null) return;
            if (percent >= 0) binding.progress.bar.setProgress(percent);
            StringBuilder sb = new StringBuilder(percent < 0 ? "" : percent + "%");
            if (speed > 0) sb.append(sb.length() > 0 ? " · " : "").append(Formatter.formatFileSize(App.get(), speed)).append("/s");
            if (eta > 0) sb.append(" · ").append(ResUtil.getString(R.string.update_remaining, DateUtils.formatElapsedTime(eta)));
            if (sb.length() > 0) binding.progress.detail.setText(sb);
        });
    }

    public void onVerifying() {
        App.post(() -> {
            if (downloading) setStep(Step.VERIFYING);
        });
    }

    public void onPaused() {
        App.post(() -> {
            downloading = false;
            paused = true;
            setStep(Step.PAUSED);
        });
    }

    public void onSuccess(File file) {
        Logger.d("Updater: onSuccess " + file);
        App.post(() -> {
            downloading = false;
            paused = false;
            ready = file;
            install(file);
        });
    }

    /** 先在弹窗里说明即将打开安装界面，稍作停留再拉起系统安装器，避免界面突然跳转 */
    private void install(File file) {
        setStep(Step.INSTALLING);
        App.post(() -> {
            // checkPermission=true：无安装权限时先保存待安装文件，授权返回后由 App 自动续装
            UpdateInstaller installer = UpdateInstaller.get();
            if (installer.install(file, true)) {
                // 安装界面盖在上层；用户取消安装返回时，弹窗仍在并可再次安装
                setStep(Step.READY);
            } else if (!installer.hasInstallPermission() && installer.requestInstallPermission()) {
                onInstallBlocked("请允许「看电影」安装未知应用，返回后会自动继续安装");
            } else {
                onInstallBlocked("系统没有打开安装界面，请检查是否允许「看电影」安装应用");
            }
        }, 900);
    }

    private void onInstallBlocked(String text) {
        setStep(Step.READY, text);
        if (dialog == null || !dialog.isShowing()) Notify.show(text);
    }

    public void onError(String msg) {
        Logger.d("Updater: onError " + msg);
        App.post(() -> {
            downloading = false;
            paused = false;
            String text = ResUtil.getString(R.string.update_download_failed, msg);
            if (dialog == null || !dialog.isShowing()) Notify.show(text);
            setStep(Step.ERROR, text);
        });
    }

    public void onCancelled() {
        Logger.d("Updater: onCancelled");
        App.post(() -> {
            downloading = false;
            paused = false;
            step = Step.IDLE;
            dismiss();
        });
    }
}
