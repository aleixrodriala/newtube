package com.newtube.mobile.ui.dialog;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.app.Application;

import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionCategory;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.OptionItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.UiOptionItem;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** A strings list holds actions (Cancel/Confirm), so its rows carry no checkbox (#222). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
public class DialogRowAdapterStringListTest {
    private final OptionItem mCancel = UiOptionItem.from("Cancel");
    private final OptionItem mConfirm = UiOptionItem.from("Confirm");
    private final List<OptionItem> mOptions = Arrays.asList(mCancel, mConfirm);

    @Test
    public void stringsAreDrawnLikeButtons() {
        DialogRowAdapter strings = rows(OptionCategory.from(-1, OptionCategory.TYPE_STRING_LIST, null, mOptions));
        int button = rows(OptionCategory.singleButton(mConfirm)).getItemViewType(0);

        assertEquals(2, strings.getItemCount());
        assertEquals(button, strings.getItemViewType(0));
        assertEquals(button, strings.getItemViewType(1));
    }

    @Test
    public void checkedListsKeepTheirCheckboxes() {
        DialogRowAdapter checked = rows(OptionCategory.from(-1, OptionCategory.TYPE_CHECKBOX_LIST, null, mOptions));
        int button = rows(OptionCategory.singleButton(mConfirm)).getItemViewType(0);

        assertNotEquals(button, checked.getItemViewType(0));
    }

    private static DialogRowAdapter rows(OptionCategory category) {
        DialogRowAdapter adapter = new DialogRowAdapter(null, null);
        adapter.submit(Collections.singletonList(category), null, null);
        return adapter;
    }
}
