package com.newtube.mobile.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

import android.app.Application;
import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.exoplayer.dash.DashSegmentIndex;
import androidx.media3.exoplayer.dash.manifest.DashManifest;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class LiveDashManifestParserTest {
    private static final String BASE = "https://media.invalid/live.mpd";
    private final LiveDashManifestParser parser = new LiveDashManifestParser();

    @Test
    public void staleWindowCannotDuplicateTheTailOnTheNextRefresh() throws IOException {
        DashManifest manifest = live(100, 102, 200);
        assertSame(manifest, live(99, 101, 199));
        assertEquals(200_000, manifest.publishTimeMs);
        // The sequence still matters when a CDN supplies a missing or newer timestamp.
        assertSame(manifest, live(99, 101, -1));
        assertSame(manifest, live(99, 101, 201));
        assertSame(manifest, live(101, 103, 202));
        assertWindow(manifest, 100, 103);
    }

    @Test
    public void sameHeadCanAdvancePublishTimeWithoutAddingSegments() throws IOException {
        DashManifest manifest = live(100, 102, 200);
        assertSame(manifest, live(101, 102, 201));
        assertEquals(201_000, manifest.publishTimeMs);
        assertSame(manifest, live(100, 102, 199));
        assertSame(manifest, live(100, 102, -1));
        assertEquals(201_000, manifest.publishTimeMs);
        assertWindow(manifest, 100, 102);
    }

    @Test
    public void aGrowingYoungStreamKeepsItsLastKnownPublishTime() throws IOException {
        live(0, 1, 200);
        assertEquals(200_000, live(0, 2, -1).publishTimeMs);
        DashManifest next = live(0, 3, 199);
        assertEquals(200_000, next.publishTimeMs);
        assertWindow(next, 0, 3);
        assertEquals(201_000, live(1, 4, 201).publishTimeMs);
        assertWindow(next, 0, 4);
    }

    @Test
    public void staleYoungWindowCannotUndoTheFirstDvrSlide() throws IOException {
        DashManifest manifest = live(0, 2, 200);
        assertEquals(200_000, live(0, 2, -1).publishTimeMs);
        assertSame(manifest, live(1, 3, 201));
        assertSame(manifest, live(0, 2, 200));
        assertWindow(live(2, 4, 202), 0, 4);
    }

    @Test
    public void restartedStreamAndNewPeriodCanStartAtLowerSequences() throws IOException {
        DashManifest first = live(100, 102, 200);
        DashManifest restarted = parse(0, 2, 205, 202, "a", true);
        assertNotSame(first, restarted);
        assertWindow(restarted, 0, 2);
        // A cached pre-restart response can have a much higher sequence than the new stream.
        assertSame(restarted, live(100, 102, -1));
        DashManifest nextPeriod = parse(1, 1, 206, 202, "b", true);
        assertNotSame(restarted, nextPeriod);
        assertWindow(nextPeriod, 1, 1);
    }

    @Test
    public void staticRecordingPassesThroughAfterLivePlayback() throws IOException {
        live(100, 102, 200);
        DashManifest recording = parse(0, 1, 201, 0, "a", false);
        assertFalse(recording.dynamic);
        assertWindow(recording, 0, 1);
    }

    private DashManifest live(int first, int last, int published) throws IOException {
        return parse(first, last, published, 0, "a", true);
    }

    private DashManifest parse(int first, int last, int published, int start, String period,
            boolean dynamic) throws IOException {
        StringBuilder segments = new StringBuilder();
        for (int i = first; i <= last; i++) {
            segments.append("<SegmentURL media=\"").append(i).append(".m4s\"/>");
        }
        String xml = "<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" "
                + (dynamic ? "type=\"dynamic\"" : "type=\"static\" mediaPresentationDuration=\"PT2S\"")
                + " availabilityStartTime=\"" + Instant.ofEpochSecond(start) + "\""
                + (published < 0 ? "" : " publishTime=\"" + Instant.ofEpochSecond(published) + "\"")
                + "><Period id=\"" + period + "\" start=\"PT0S\"><AdaptationSet mimeType=\"video/mp4\">"
                + "<Representation id=\"137\" bandwidth=\"1000000\" codecs=\"avc1.4d401f\">"
                + "<SegmentList timescale=\"1\" startNumber=\"" + first + "\" presentationTimeOffset=\"" + first + "\">"
                + "<SegmentTimeline><S t=\"" + first + "\" d=\"1\" r=\"" + (last - first) + "\"/></SegmentTimeline>"
                + segments + "</SegmentList></Representation></AdaptationSet></Period></MPD>";
        return parser.parse(Uri.parse(BASE), new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

    private static void assertWindow(DashManifest manifest, int first, int last) {
        DashSegmentIndex index = manifest.getPeriod(0).adaptationSets.get(0).representations.get(0).getIndex();
        assertEquals(0, index.getFirstSegmentNum());
        assertEquals(last - first + 1, index.getSegmentCount(C.TIME_UNSET));
        for (int i = first; i <= last; i++) {
            assertEquals(i + ".m4s", index.getSegmentUrl(i - first).resolveUri(BASE).getLastPathSegment());
            assertEquals(i * 1_000_000L, index.getTimeUs(i - first));
        }
    }
}
