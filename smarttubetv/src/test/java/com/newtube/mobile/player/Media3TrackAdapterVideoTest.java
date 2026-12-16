package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;

import com.google.common.collect.ImmutableList;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.ExoFormatItem;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Arrays;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class Media3TrackAdapterVideoTest {
    private DefaultTrackSelector selector;
    private Media3TrackAdapter adapter;

    @Before
    public void setUp() {
        selector = new DefaultTrackSelector(RuntimeEnvironment.getApplication());
        adapter = new Media3TrackAdapter(selector);
    }

    @After
    public void tearDown() {
        selector.release();
    }

    @Test
    public void reusedHlsIdKeepsTheChosenResolutionAcrossSourceChanges() {
        Format low = hd().buildUpon().setWidth(426).setHeight(240).build();
        Format high = hd().buildUpon().setFrameRate(25).build();
        offer(low, high);
        FormatItem choice = adapter.getFormats(FormatItem.TYPE_VIDEO).get(0);
        adapter.selectFormat(choice);
        assertPinned(high);

        adapter.onSourceChanged();
        offer(low, hd());
        assertPinned(hd());
        adapter.selectFormat(ExoFormatItem.from(choice.toString()));
        assertPinned(hd());
    }

    @Test
    public void reusedIdHonorsCodecFamilyAndHighFrameRate() {
        Format vp9 = hd().buildUpon().setSampleMimeType(MimeTypes.VIDEO_VP9)
                .setCodecs("vp09.00.40.08").setFrameRate(60).build();
        offer(vp9);
        FormatItem choice = adapter.getFormats(FormatItem.TYPE_VIDEO).get(0);
        offer(hd().buildUpon().setFrameRate(60).build(), vp9.buildUpon().setFrameRate(30).build(),
                vp9.buildUpon().setFrameRate(Format.NO_VALUE).build(), vp9);
        adapter.selectFormat(choice);
        assertPinned(vp9);
    }

    @Test
    public void missingMetadataOnEitherSideStillAllowsAnExactId() {
        Format missing = hd().buildUpon().setCodecs(null).setFrameRate(Format.NO_VALUE)
                .setWidth(Format.NO_VALUE).setHeight(Format.NO_VALUE).build();
        Format high = hd().buildUpon().setFrameRate(60).build();
        offer(missing);
        FormatItem incomplete = adapter.getFormats(FormatItem.TYPE_VIDEO).get(0);
        offer(high);
        adapter.selectFormat(incomplete);
        assertPinned(high);

        adapter.selectFormat(adapter.getFormats(FormatItem.TYPE_VIDEO).get(0));
        adapter.onSourceChanged();
        offer(missing, high.buildUpon().setId("other").build());
        assertPinned(missing);
    }

    @Test
    public void aPresetStillLeavesAdaptiveSelectionUnderItsCeiling() {
        offer(hd(), hd().buildUpon().setWidth(1280).setHeight(720).build());
        adapter.selectFormat(adapter.getFormats(FormatItem.TYPE_VIDEO).get(0));
        adapter.selectFormat(ExoFormatItem.fromVideoSpec("1280,720,30,avc", true));
        assertTrue(selector.getParameters().overrides.isEmpty());
        assertEquals(1280, selector.getParameters().maxVideoHeight);
    }

    private static Format hd() {
        return new Format.Builder().setId("1:").setSampleMimeType(MimeTypes.VIDEO_H264)
                .setCodecs("avc1.640028").setWidth(1920).setHeight(1080).setFrameRate(30).build();
    }

    private void offer(Format... formats) {
        int[] support = new int[formats.length];
        Arrays.fill(support, C.FORMAT_HANDLED);
        adapter.onTracksChanged(new Tracks(ImmutableList.of(new Tracks.Group(
                new TrackGroup("video", formats), true, support, new boolean[formats.length]))));
    }

    private void assertPinned(Format expected) {
        assertEquals(1, selector.getParameters().overrides.size());
        TrackSelectionOverride override = selector.getParameters().overrides.values().iterator().next();
        assertEquals(1, override.trackIndices.size());
        assertEquals(expected, override.mediaTrackGroup.getFormat(override.trackIndices.get(0)));
    }
}
