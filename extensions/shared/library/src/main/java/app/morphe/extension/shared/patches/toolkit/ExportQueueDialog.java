package app.morphe.extension.shared.patches.toolkit;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import app.morphe.extension.shared.patches.PhenotypeFlagManager.Theme;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight on-demand Queue & Status Viewer for active or paused exports.
 * Uses a recycled {@link ListView} adapter so 10,000+ queued items scroll without lag.
 */
public final class ExportQueueDialog {

    private ExportQueueDialog() {}

    public static void show(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        float density = activity.getResources().getDisplayMetrics().density;
        show(activity, density, Theme.get(activity));
    }

    public static void show(Activity activity, float density, Theme theme) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        final MediaExportEngine engine = MediaExportEngine.getInstance(activity);
        final ExportSessionLedger ledger = engine.getLedger();
        final Handler handler = new Handler(Looper.getMainLooper());

        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (16 * density), (int) (14 * density), (int) (16 * density), (int) (14 * density));
        GradientDrawable rootBg = new GradientDrawable();
        rootBg.setColor(theme.surface);
        rootBg.setCornerRadius(20 * density);
        root.setBackground(rootBg);

        // Header
        TextView tvTitle = new TextView(activity);
        tvTitle.setText("Export Queue");
        tvTitle.setTextSize(17f);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setTextColor(theme.textPrimary);
        root.addView(tvTitle);

        TextView tvSummary = new TextView(activity);
        tvSummary.setTextSize(12f);
        tvSummary.setTextColor(theme.textSecondary);
        tvSummary.setPadding(0, (int) (4 * density), 0, (int) (8 * density));
        root.addView(tvSummary);

        ProgressBar overallBar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        overallBar.setMax(1000);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (6 * density));
        barLp.bottomMargin = (int) (10 * density);
        overallBar.setLayoutParams(barLp);
        root.addView(overallBar);

        // Filter pills: All | Active | Pending | Done | Failed
        final ExportSessionLedger.ItemStatus[] selectedFilter = new ExportSessionLedger.ItemStatus[]{null};
        final List<TextView> filterPills = new ArrayList<>();
        final String[] filterLabels = {"All", "Active", "Pending", "Done", "Failed"};
        final ExportSessionLedger.ItemStatus[] filterTargets = {
                null,
                ExportSessionLedger.ItemStatus.ACTIVE,
                ExportSessionLedger.ItemStatus.PENDING,
                ExportSessionLedger.ItemStatus.PUBLISHED,
                ExportSessionLedger.ItemStatus.FAILED
        };

        HorizontalScrollView hFilterScroll = new HorizontalScrollView(activity);
        hFilterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filterRow = new LinearLayout(activity);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        hFilterScroll.addView(filterRow);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = (int) (8 * density);
        hFilterScroll.setLayoutParams(hLp);
        root.addView(hFilterScroll);

        // Recycled ListView
        final List<ExportSessionLedger.EntrySnapshot> displayed = new ArrayList<>();
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return displayed.size(); }
            @Override public Object getItem(int pos) { return displayed.get(pos); }
            @Override public long getItemId(int pos) { return pos; }

            @Override
            public View getView(int pos, View convertView, ViewGroup parent) {
                RowHolder holder;
                if (convertView == null) {
                    LinearLayout row = new LinearLayout(activity);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding((int) (10 * density), (int) (8 * density), (int) (10 * density), (int) (8 * density));

                    LinearLayout top = new LinearLayout(activity);
                    top.setOrientation(LinearLayout.HORIZONTAL);
                    top.setGravity(Gravity.CENTER_VERTICAL);

                    TextView tvName = new TextView(activity);
                    tvName.setTextSize(12.5f);
                    tvName.setTypeface(null, Typeface.BOLD);
                    tvName.setTextColor(theme.textPrimary);
                    tvName.setSingleLine(true);
                    tvName.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                    tvName.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    top.addView(tvName);

                    TextView tvSize = new TextView(activity);
                    tvSize.setTextSize(11f);
                    tvSize.setTextColor(theme.textSecondary);
                    tvSize.setPadding((int) (8 * density), 0, 0, 0);
                    top.addView(tvSize);

                    TextView tvDetail = new TextView(activity);
                    tvDetail.setTextSize(11f);
                    tvDetail.setPadding(0, (int) (2 * density), 0, 0);

                    row.addView(top);
                    row.addView(tvDetail);

                    holder = new RowHolder(tvName, tvSize, tvDetail);
                    row.setTag(holder);
                    convertView = row;
                } else {
                    holder = (RowHolder) convertView.getTag();
                }

                ExportSessionLedger.EntrySnapshot item = displayed.get(pos);
                holder.tvName.setText(item.filename);
                holder.tvSize.setText(item.totalBytes > 0L ? MediaExportEngine.formatBytes(item.totalBytes) : "");

                String statusLine;
                int statusColor = theme.textSecondary;
                if (item.status == ExportSessionLedger.ItemStatus.ACTIVE) {
                    int pct = item.totalBytes > 0L ? (int) Math.min(100L, (item.bytesDownloaded * 100L) / item.totalBytes) : 0;
                    statusLine = "Downloading • " + MediaExportEngine.formatBytes(item.bytesDownloaded)
                            + (item.totalBytes > 0L ? " (" + pct + "%)" : "");
                    statusColor = theme.primary;
                } else if (item.status == ExportSessionLedger.ItemStatus.PUBLISHED) {
                    statusLine = "Saved";
                    statusColor = theme.isDark ? 0xFF81C784 : 0xFF2E7D32;
                } else if (item.status == ExportSessionLedger.ItemStatus.FAILED) {
                    statusLine = "Failed" + (item.error.isEmpty() ? "" : ": " + item.error);
                    statusColor = theme.isDark ? 0xFFFFB4AB : 0xFFBA1A1A;
                } else {
                    if (item.bytesDownloaded > 0L) {
                        statusLine = "Paused (" + MediaExportEngine.formatBytes(item.bytesDownloaded) + " saved)"
                                + (item.error.isEmpty() ? "" : " • " + item.error);
                    } else {
                        statusLine = item.error.isEmpty() ? "Queued" : item.error;
                    }
                }
                holder.tvDetail.setText(statusLine);
                holder.tvDetail.setTextColor(statusColor);
                return convertView;
            }
        };

        ListView listView = new ListView(activity);
        listView.setAdapter(adapter);
        listView.setDivider(new ColorDrawable(theme.outline));
        listView.setDividerHeight(1);
        LinearLayout.LayoutParams lvLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lvLp.bottomMargin = (int) (10 * density);
        listView.setLayoutParams(lvLp);
        root.addView(listView);

        // Footer Controls
        LinearLayout footer = new LinearLayout(activity);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        TextView btnRetryFailed = makePillButton(activity, "Retry Failed", theme.primary, theme.surfaceContainer, density);
        btnRetryFailed.setVisibility(View.GONE);
        footer.addView(btnRetryFailed);

        TextView btnPauseResume = makePillButton(activity, "Pause", theme.onPrimaryContainer, theme.primaryContainer, density);
        footer.addView(btnPauseResume);

        TextView btnCancel = makePillButton(activity, "Cancel Export", theme.isDark ? 0xFFFFB4AB : 0xFFBA1A1A, theme.surfaceContainer, density);
        footer.addView(btnCancel);

        TextView btnClose = makePillButton(activity, "Close", theme.textPrimary, theme.surfaceContainer, density);
        footer.addView(btnClose);
        root.addView(footer);

        Runnable refreshView = () -> {
            if (!dialog.isShowing()) return;
            ExportSessionLedger.SessionSnapshot snap = engine.getSnapshot();
            String speedStr = snap.speedMBs >= 0.1 ? String.format(Locale.US, " • %.1f MB/s", snap.speedMBs) : "";
            String etaStr = MediaExportEngine.formatEta(snap.etaSeconds);
            String stateStr = snap.state == ExportSessionLedger.SessionState.RUNNING
                    ? "Downloading"
                    : (snap.state == ExportSessionLedger.SessionState.PAUSED ? "Paused"
                    : (snap.state == ExportSessionLedger.SessionState.COMPLETED ? "Completed" : "Cancelled"));

            tvTitle.setText("Export Queue (" + stateStr + ")");
            tvSummary.setText(String.format(Locale.US,
                    "%d active • %d pending • %d done • %d failed\n%s / %s%s%s",
                    snap.activeCount, snap.pendingCount, snap.doneCount, snap.failedCount,
                    MediaExportEngine.formatBytes(snap.downloadedBytes),
                    MediaExportEngine.formatBytes(snap.totalEstimatedBytes),
                    speedStr,
                    etaStr.isEmpty() ? "" : " • " + etaStr));

            overallBar.setProgress((int) Math.min(1000L, (snap.downloadedBytes * 1000L) / Math.max(1L, snap.totalEstimatedBytes)));

            int[] counts = {snap.totalCount, snap.activeCount, snap.pendingCount, snap.doneCount, snap.failedCount};
            for (int i = 0; i < filterPills.size(); i++) {
                boolean active = filterTargets[i] == selectedFilter[0];
                TextView pill = filterPills.get(i);
                pill.setText(filterLabels[i] + " (" + counts[i] + ")");
                pill.setTextColor(active ? theme.onPrimaryContainer : theme.textSecondary);
                GradientDrawable pBg = new GradientDrawable();
                pBg.setCornerRadius(12 * density);
                pBg.setColor(active ? theme.primaryContainer : theme.surfaceContainer);
                pill.setBackground(pBg);
            }

            displayed.clear();
            displayed.addAll(ledger.getSnapshots(selectedFilter[0]));
            adapter.notifyDataSetChanged();

            boolean hasRemaining = (snap.pendingCount + snap.activeCount) > 0;
            if (snap.state == ExportSessionLedger.SessionState.RUNNING) {
                btnPauseResume.setVisibility(View.VISIBLE);
                btnPauseResume.setText("Pause");
                btnCancel.setVisibility(View.VISIBLE);
                btnRetryFailed.setVisibility(View.GONE);
            } else if (snap.state == ExportSessionLedger.SessionState.PAUSED && hasRemaining) {
                btnPauseResume.setVisibility(View.VISIBLE);
                btnPauseResume.setText("Resume");
                btnCancel.setVisibility(View.VISIBLE);
                btnRetryFailed.setVisibility(snap.failedCount > 0 ? View.VISIBLE : View.GONE);
            } else {
                btnPauseResume.setVisibility(View.GONE);
                btnCancel.setVisibility(View.GONE);
                btnRetryFailed.setVisibility(snap.failedCount > 0 ? View.VISIBLE : View.GONE);
            }
        };

        for (int i = 0; i < filterLabels.length; i++) {
            final ExportSessionLedger.ItemStatus target = filterTargets[i];
            TextView pill = makePillButton(activity, filterLabels[i], theme.textSecondary, theme.surfaceContainer, density);
            pill.setOnClickListener(v -> {
                selectedFilter[0] = target;
                refreshView.run();
            });
            filterPills.add(pill);
            filterRow.addView(pill);
        }

        btnPauseResume.setOnClickListener(v -> {
            ExportSessionLedger.SessionState st = engine.getSnapshot().state;
            if (st == ExportSessionLedger.SessionState.RUNNING) {
                ExportForegroundService.pauseExport(activity);
            } else {
                ExportForegroundService.resumeExport(activity);
            }
            refreshView.run();
        });

        btnRetryFailed.setOnClickListener(v -> {
            if (engine.prepareRetryFailed()) {
                ExportForegroundService.startExport(activity);
                Toast.makeText(activity, "Retrying failed items...", Toast.LENGTH_SHORT).show();
                refreshView.run();
            }
        });

        btnCancel.setOnClickListener(v -> {
            ExportForegroundService.cancelExport(activity);
            refreshView.run();
        });

        btnClose.setOnClickListener(v -> dialog.dismiss());

        final Runnable ticker = new Runnable() {
            @Override
            public void run() {
                if (!dialog.isShowing()) return;
                refreshView.run();
                handler.postDelayed(this, 750L);
            }
        };

        dialog.setOnDismissListener(d -> handler.removeCallbacksAndMessages(null));
        dialog.setContentView(root);
        dialog.show();

        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int sw = activity.getResources().getDisplayMetrics().widthPixels;
            int sh = activity.getResources().getDisplayMetrics().heightPixels;
            w.setLayout(Math.min((int) (sw * 0.94f), (int) (520 * density)),
                    Math.min((int) (sh * 0.80f), (int) (640 * density)));
        }
        handler.post(ticker);
    }

    private static TextView makePillButton(Activity activity, String text, int fg, int bg, float density) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextSize(11.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(fg);
        tv.setPadding((int) (10 * density), (int) (6 * density), (int) (10 * density), (int) (6 * density));
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(12 * density);
        gd.setColor(bg);
        tv.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = (int) (6 * density);
        tv.setLayoutParams(lp);
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private static final class RowHolder {
        final TextView tvName;
        final TextView tvSize;
        final TextView tvDetail;

        RowHolder(TextView tvName, TextView tvSize, TextView tvDetail) {
            this.tvName = tvName;
            this.tvSize = tvSize;
            this.tvDetail = tvDetail;
        }
    }
}
