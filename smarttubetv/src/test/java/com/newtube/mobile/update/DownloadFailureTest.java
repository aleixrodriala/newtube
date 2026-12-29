package com.newtube.mobile.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Application;
import android.content.Context;
import android.system.ErrnoException;
import android.system.OsConstants;

import com.liskovsoft.appupdatechecker2.core.InvalidApkException;
import com.liskovsoft.appupdatechecker2.other.downloadmanager.DownloadManager.HttpException;
import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.ProtocolException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/** What the update sheet says about a failed download (DownloadFailure). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class DownloadFailureTest {
    private final Context mContext = RuntimeEnvironment.getApplication();

    @Test
    public void networkErrorsBlameTheConnection() {
        String connection = mContext.getString(R.string.mobile_update_download_failed_connection);

        assertEquals(connection, describe(new UnknownHostException("github.com")));
        assertEquals(connection, describe(new SocketTimeoutException("Download stalled at 5 bytes")));
        assertEquals(connection, describe(new ProtocolException("unexpected end of stream")));
        assertEquals(connection, describe(new SocketException("Connection reset")
                .initCause(new ErrnoException("recvfrom", OsConstants.ECONNRESET))));
    }

    @Test
    public void aServerErrorShowsItsCode() {
        assertEquals(mContext.getString(R.string.mobile_update_download_failed_http, 403), describe(new HttpException(403)));
    }

    @Test
    public void aFullPhoneIsNotAConnectionError() {
        assertEquals(mContext.getString(R.string.mobile_update_download_failed_space),
                describe(new IOException("write failed: ENOSPC", new ErrnoException("write", OsConstants.ENOSPC))));
    }

    @Test
    public void aFileThatIsNotTheUpdateIsInvalid() {
        assertEquals(mContext.getString(R.string.mobile_update_download_failed_invalid),
                describe(new InvalidApkException("Too small for an APK: 100 bytes")));
    }

    @Test
    public void anythingElseKeepsThePlainText() {
        assertNull(DownloadFailure.describe(mContext, null));
        assertNull(describe(new IllegalStateException("Another update download is in progress")));
        assertNull(describe(new FileNotFoundException("update.apk: open failed: EACCES")));
        assertNull(describe(new IOException("write failed: EIO", new ErrnoException("write", OsConstants.EIO))));
    }

    /** Wrapped the way the shared downloader reports it. */
    private String describe(Throwable cause) {
        return DownloadFailure.describe(mContext, new IllegalStateException("Install path is null", new IllegalStateException(cause)));
    }
}
