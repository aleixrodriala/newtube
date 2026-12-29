package com.newtube.mobile.update;

import android.content.Context;
import android.system.ErrnoException;
import android.system.OsConstants;

import androidx.annotation.Nullable;

import com.liskovsoft.appupdatechecker2.core.InvalidApkException;
import com.liskovsoft.appupdatechecker2.other.downloadmanager.DownloadManager.HttpException;
import com.liskovsoft.smartyoutubetv2.tv.R;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.SocketException;

/** NEWTUBE(update-errors): turns what stopped an update download into a sentence for the update sheet. */
public final class DownloadFailure {
    private DownloadFailure() {
    }

    /** @return null when the cause isn't one the user can make sense of */
    @Nullable
    public static String describe(Context context, @Nullable Throwable error) {
        HttpException http = find(error, HttpException.class);
        if (http != null) {
            return context.getString(R.string.mobile_update_download_failed_http, http.code);
        }

        if (find(error, InvalidApkException.class) != null) {
            return context.getString(R.string.mobile_update_download_failed_invalid);
        }

        ErrnoException errno = find(error, ErrnoException.class);
        if (errno != null && (errno.errno == OsConstants.ENOSPC || errno.errno == OsConstants.EDQUOT)) {
            return context.getString(R.string.mobile_update_download_failed_space);
        }

        // A socket failure can carry an errno too (ECONNRESET); any other errno is about the file
        boolean file = find(error, FileNotFoundException.class) != null
                || errno != null && find(error, SocketException.class) == null;
        if (!file && find(error, IOException.class) != null) {
            return context.getString(R.string.mobile_update_download_failed_connection);
        }

        return null;
    }

    @Nullable
    private static <T extends Throwable> T find(@Nullable Throwable error, Class<T> type) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return type.cast(cause);
            }
        }

        return null;
    }
}
