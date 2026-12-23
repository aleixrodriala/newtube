package com.newtube.mobile.ui.playback;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.newtube.mobile.ui.common.MobileSnackbar;

import java.util.Formatter;
import java.util.Locale;

/**
 * NEWTUBE(share-time, issue #83): the watch page's Share sheet. As in YouTube's, a switch
 * beside the title, labelled with the time alone ("3:19"), makes the link open where the video was
 * when Share was tapped; it is off each time the sheet opens. Below it, copy the link or hand it
 * to the phone's own share sheet.
 *
 * <p>A plain {@link BottomSheetDialog}, built here and shown by the player (showPlayerSheet).</p>
 */
final class ShareSheet {

    private ShareSheet() {
    }

    /**
     * The second a link can start at, rounded as the player's clock shows it; 0 = only from the
     * beginning: a live stream has no fixed position, and a finished video nothing left to show.
     */
    static int startSecond(long positionMs, long durationMs, boolean isLive) {
        long second = (positionMs + 500) / 1000;
        boolean ended = durationMs > 0 && second >= durationMs / 1000;
        return isLive || ended ? 0 : (int) Math.max(0, second);
    }

    /** The sheet for {@code videoId}; {@code startSec} comes from {@link #startSecond}. */
    static BottomSheetDialog create(@NonNull Activity activity, @NonNull String videoId, int startSec) {
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View content = LayoutInflater.from(activity).inflate(R.layout.sheet_mobile_share, null);
        dialog.setContentView(content);

        SwitchMaterial startAt = content.findViewById(R.id.share_sheet_start_at);
        if (startSec > 0) {
            String time = PlayerTimeBar.formatTime(new StringBuilder(), new Formatter(Locale.getDefault()),
                    startSec * 1000L);
            startAt.setText(time);
            startAt.setContentDescription(activity.getString(R.string.mobile_share_start_at, time));
        } else {
            startAt.setVisibility(View.GONE);
        }

        content.findViewById(R.id.share_sheet_copy).setOnClickListener(v -> {
            dialog.dismiss();
            copy(activity, link(videoId, startAt.isChecked() ? startSec : 0));
        });
        content.findViewById(R.id.share_sheet_apps).setOnClickListener(v -> {
            dialog.dismiss();
            send(activity, link(videoId, startAt.isChecked() ? startSec : 0));
        });
        return dialog;
    }

    private static String link(String videoId, int startSec) {
        return Utils.convertToFullVideoUrl(videoId, startSec).toString();
    }

    private static void copy(Activity activity, String link) {
        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(activity.getString(R.string.mobile_watch_share), link));
        // Android 13+ confirms a copy itself; earlier versions get ours.
        if (Build.VERSION.SDK_INT < 33) {
            MobileSnackbar.show(activity, R.string.mobile_share_link_copied);
        }
    }

    private static void send(Activity activity, String link) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT, activity.getString(R.string.mobile_watch_share_subject));
        intent.putExtra(Intent.EXTRA_TEXT, link);
        activity.startActivity(Intent.createChooser(intent, activity.getString(R.string.mobile_watch_share)));
    }
}
