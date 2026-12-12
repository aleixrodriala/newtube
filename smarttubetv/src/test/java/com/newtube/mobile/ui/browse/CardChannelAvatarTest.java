package com.newtube.mobile.ui.browse;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import org.junit.Test;

/** #146: which Home/Subscriptions cards get the channel avatar. */
public class CardChannelAvatarTest {
    @Test
    public void aPlainVideoHasOne() {
        assertTrue(VideoCardAdapter.VideoViewHolder.hasChannelAvatar(video("dQw4w9WgXcQ", null, "3:33")));
    }

    @Test
    public void aMusicVideoWithItsHiddenRadioPlaylistHasOne() {
        assertTrue(VideoCardAdapter.VideoViewHolder.hasChannelAvatar(
                video("dQw4w9WgXcQ", "RDdQw4w9WgXcQ", "3:33")));
    }

    @Test
    public void aMixOrPlaylistCardHasNone() {
        assertFalse(VideoCardAdapter.VideoViewHolder.hasChannelAvatar(video("dQw4w9WgXcQ", "RDdQw4w9WgXcQ", "Mix")));
        assertFalse(VideoCardAdapter.VideoViewHolder.hasChannelAvatar(video("dQw4w9WgXcQ", "PLabc", "50 videos")));
        assertFalse(VideoCardAdapter.VideoViewHolder.hasChannelAvatar(video(null, "PLabc", null)));
    }

    private static Video video(String videoId, String playlistId, String badge) {
        Video video = new Video();
        video.videoId = videoId;
        video.playlistId = playlistId;
        video.badge = badge;
        return video;
    }
}
