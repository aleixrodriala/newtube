package com.newtube.mobile.ui.playback;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import androidx.recyclerview.widget.RecyclerView;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** #129: Up next repaints rows whose videos DeArrow changed in place. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class RelatedRowsSyncTest {
    @Test
    public void aVideoChangedInPlaceRepaintsItsRowOnly() {
        Video a = video("aaaaaaaaaaa");
        Video b = video("bbbbbbbbbbb");
        Video c = video("ccccccccccc");
        RelatedVideoAdapter adapter = new RelatedVideoAdapter((video, thumbnail) -> { });
        adapter.submitList(new ArrayList<>(Arrays.asList(a, b, c))); // first list: applied at once
        List<Integer> changed = new ArrayList<>();
        adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onItemRangeChanged(int positionStart, int itemCount) {
                for (int i = 0; i < itemCount; i++) {
                    changed.add(positionStart + i);
                }
            }

            @Override
            public void onItemRangeChanged(int positionStart, int itemCount, Object payload) {
                onItemRangeChanged(positionStart, itemCount);
            }
        });

        b.deArrowTitle = "A plain title";
        adapter.refreshItems(Collections.singletonList(b));

        assertEquals(Collections.singletonList(1), changed);
    }

    @Test
    public void anotherInstanceWithTheSameIdIsNotThisRow() {
        Video a = video("aaaaaaaaaaa");
        RelatedVideoAdapter adapter = new RelatedVideoAdapter((video, thumbnail) -> { });
        adapter.submitList(new ArrayList<>(Collections.singletonList(a)));
        List<Integer> changed = new ArrayList<>();
        adapter.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override
            public void onItemRangeChanged(int positionStart, int itemCount, Object payload) {
                changed.add(positionStart);
            }
        });

        adapter.refreshItems(Collections.singletonList(video("aaaaaaaaaaa")));

        assertEquals(Collections.emptyList(), changed);
    }

    private static Video video(String id) {
        Video video = new Video();
        video.videoId = id;
        video.title = "t " + id;
        return video;
    }
}
