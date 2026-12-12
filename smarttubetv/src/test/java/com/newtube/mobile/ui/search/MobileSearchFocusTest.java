package com.newtube.mobile.ui.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 27, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MobileSearchFocusTest {
    @Test
    public void touchSubmitDoesNotReloadSuggestionsUntilTheFieldIsFocusedAgain() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout root = new LinearLayout(activity);
        EditText input = new EditText(activity) {
            @Override public boolean isInTouchMode() { return true; }
        };
        root.addView(input);
        activity.setContentView(root);
        assertTrue(input.requestFocus());
        int[] requests = {0};
        input.setOnFocusChangeListener((view, focused) -> {
            if (focused) requests[0]++;
        });

        MobileSearchActivity.clearSearchFocus(input, root);

        assertFalse(input.hasFocus());
        assertTrue(root.isFocused());
        assertEquals(0, requests[0]);
        assertTrue(input.requestFocus());
        assertEquals(1, requests[0]);
    }
}
