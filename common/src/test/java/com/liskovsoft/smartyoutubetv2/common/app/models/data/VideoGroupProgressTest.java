package com.liskovsoft.smartyoutubetv2.common.app.models.data;

import static org.junit.Assert.assertEquals;

import android.app.Application;

import com.liskovsoft.smartyoutubetv2.common.app.models.playback.service.VideoStateService;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class VideoGroupProgressTest {
    @Test
    public void cardUsesLocalProgressOnlyWhenTheServerDidNotSendOne() {
        Video saved = new Video();
        saved.videoId = "test-video";
        VideoStateService.instance(RuntimeEnvironment.getApplication())
                .save(new VideoStateService.State(saved, 300_000, 600_000));

        assertEquals(100f, addCard(saved.videoId, 100), 0f);
        assertEquals(42f, addCard(saved.videoId, 42), 0f);
        assertEquals(0f, addCard(saved.videoId, 0), 0f);
        assertEquals(50f, addCard(saved.videoId, -1), 0f);
    }

    private static float addCard(String videoId, int progress) {
        Video card = new Video();
        card.videoId = videoId;
        card.percentWatched = progress;
        VideoGroup group = new VideoGroup();
        group.add(card);
        return group.getVideos().get(0).percentWatched;
    }
}
