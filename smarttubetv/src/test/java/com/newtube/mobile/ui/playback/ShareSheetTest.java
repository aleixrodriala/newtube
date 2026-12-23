package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.view.View;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.liskovsoft.smartyoutubetv2.common.misc.PhoneUi;
import com.liskovsoft.smartyoutubetv2.tv.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** NEWTUBE(share-time): the link the Share sheet hands out, from the start or from the current time. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class ShareSheetTest {
    private Activity mActivity;
    private BottomSheetDialog mSheet;
    private boolean mPhoneBefore;

    @Before
    public void setUp() {
        mPhoneBefore = PhoneUi.isEnabled();
        PhoneUi.setEnabled(true);
        mActivity = Robolectric.buildActivity(Activity.class).setup().get();
        mActivity.setTheme(R.style.Theme_NewTube);
    }

    @After
    public void tearDown() {
        mSheet.dismiss();
        PhoneUi.setEnabled(mPhoneBefore);
    }

    @Test
    public void theLinkStartsAtTheBeginningUnlessAsked() {
        SwitchMaterial startAt = show(199);
        assertEquals("3:19", startAt.getText().toString());
        assertEquals("Start at 3:19", startAt.getContentDescription().toString());
        assertFalse(startAt.isChecked());

        mSheet.findViewById(R.id.share_sheet_copy).performClick();
        assertEquals("https://youtu.be/arj7oStGLkU", copied());
        assertFalse(mSheet.isShowing());
    }

    @Test
    public void startAtIsCopiedWithTheLink() {
        show(199).performClick();
        mSheet.findViewById(R.id.share_sheet_copy).performClick();
        assertEquals("https://youtu.be/arj7oStGLkU?t=199", copied());
    }

    @Test
    public void startAtReachesTheOtherApps() {
        show(3725).performClick();
        mSheet.findViewById(R.id.share_sheet_apps).performClick();
        Intent chooser = shadowOf(mActivity).getNextStartedActivity();
        Intent send = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertEquals("https://youtu.be/arj7oStGLkU?t=3725", send.getStringExtra(Intent.EXTRA_TEXT));
    }

    @Test
    public void withNoTimeToStartAtThereIsNoSwitch() {
        assertEquals(View.GONE, show(0).getVisibility());
        mSheet.findViewById(R.id.share_sheet_copy).performClick();
        assertEquals("https://youtu.be/arj7oStGLkU", copied());
    }

    @Test
    public void theTimeIsThePlayersClock() {
        show(0);
        assertEquals(199, ShareSheet.startSecond(199_400, 844_000, false));
        assertEquals(200, ShareSheet.startSecond(199_600, 844_000, false)); // the clock reads 3:20
        assertEquals(0, ShareSheet.startSecond(300, 844_000, false));
        assertEquals(0, ShareSheet.startSecond(844_000, 844_000, false)); // ended
        assertEquals(0, ShareSheet.startSecond(199_400, 844_000, true)); // live
        assertEquals(0, ShareSheet.startSecond(-1, -1, false)); // nothing loaded yet
    }

    private SwitchMaterial show(int startSec) {
        mSheet = ShareSheet.create(mActivity, "arj7oStGLkU", startSec);
        mSheet.show();
        return mSheet.findViewById(R.id.share_sheet_start_at);
    }

    private String copied() {
        ClipboardManager clipboard = (ClipboardManager) mActivity.getSystemService(Context.CLIPBOARD_SERVICE);
        return clipboard.getPrimaryClip().getItemAt(0).getText().toString();
    }
}
