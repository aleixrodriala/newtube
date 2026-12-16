package com.newtube.mobile.downloads;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class StreamFetcherTest {
    @Rule public TemporaryFolder files = new TemporaryFolder();

    private static final String URL = "https://media.invalid/stream";
    private final Queue<Response.Builder> replies = new ArrayDeque<>();
    private final List<String> requests = new ArrayList<>();
    private final List<Long> delays = new ArrayList<>();
    private final OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
        requests.add(chain.request().header("Range"));
        return replies.remove().request(chain.request()).build();
    }).build();
    private final StreamFetcher fetcher = new StreamFetcher("test-agent", client, delays::add);
    private File part;

    @Before public void createPart() throws Exception {
        part = files.newFile();
    }

    private void reply(int status, String range, String data) {
        reply(status, range, data, false);
    }

    private void reply(int status, String range, String data, boolean chunked) {
        Buffer bytes = new Buffer().writeUtf8(data);
        Response.Builder response = new Response.Builder().protocol(Protocol.HTTP_1_1)
                .code(status).message("fixture")
                .body(ResponseBody.create(bytes, null, chunked ? -1 : bytes.size()));
        if (range != null) response.header("Content-Range", range);
        replies.add(response);
    }

    private long fetch(long length) throws IOException {
        return fetcher.fetch(URL, part, length, (done, total) -> true);
    }

    /**
     * Pixel 09-26: re-downloading a deleted download passed its local file:// card image as the
     * thumbnail URL; OkHttp's request builder threw outside the guard and failed the whole job.
     */
    @Test
    public void aNonHttpThumbnailUrlIsSkippedNotThrown() throws Exception {
        File target = File.createTempFile("thumb", ".jpg");
        //noinspection ResultOfMethodCallIgnored
        target.delete();
        StreamFetcher fetcher = new StreamFetcher("test-agent");

        assertNull(fetcher.fetchSmall("file:///data/user/0/io.github.aleixrodriala.arc/files/downloads/x.jpg", target));
        assertFalse(target.exists());
    }

    @Test
    public void resumesUsingExactOffsetsEvenWhenServerSuppliesASmallerPiece() throws Exception {
        Files.writeString(part.toPath(), "ABCD");
        reply(206, "bytes 4-5/8", "EF");
        reply(206, "bytes 6-7/*", "GH");
        assertEquals(8, fetch(-1));
        assertEquals("ABCDEFGH", Files.readString(part.toPath()));
        assertEquals(Arrays.asList("bytes=4-" + (StreamFetcher.CHUNK_BYTES + 3), "bytes=6-7"), requests);
        assertTrue(delays.isEmpty());
    }

    @Test
    public void shortUnknownRangeNeedsEvidenceOfEnd() throws Exception {
        reply(206, "bytes 0-1/*", "AB");
        reply(206, "bytes 2-3/*", "CD");
        reply(416, "bytes */4", "");
        assertEquals(4, fetch(-1));
        assertEquals("ABCD", Files.readString(part.toPath()));
        assertEquals(3, requests.size());
    }

    @Test
    public void wholeBodyReplacesPrefixWhenServerIgnoresRange() throws Exception {
        Files.writeString(part.toPath(), "ZZZZ");
        reply(200, null, "ABCDEFGH");
        assertEquals(8, fetch(8));
        assertEquals("ABCDEFGH", Files.readString(part.toPath()));
        assertEquals(Arrays.asList("bytes=4-7"), requests);
    }

    @Test
    public void chunkedWholeBodyCanSupplyAnUnknownLength() throws Exception {
        reply(200, null, "ABCDEFGH", true);
        assertEquals(8, fetch(-1));
        assertEquals("ABCDEFGH", Files.readString(part.toPath()));
    }

    @Test
    public void oversizedPartRestartsWhileExactPartNeedsNoRequest() throws Exception {
        Files.writeString(part.toPath(), "OLD-LONG-PART");
        reply(206, "bytes 0-3/4", "ABCD");
        assertEquals(4, fetch(4));
        assertEquals(4, fetch(4));
        assertEquals("ABCD", Files.readString(part.toPath()));
        assertEquals(Arrays.asList("bytes=0-3"), requests);
    }

    @Test
    public void rejectsWrongOffsetInvalidBoundsChangedTotalAndMissingOrMalformedRange() throws Exception {
        Files.writeString(part.toPath(), "ABCD");
        for (String range : Arrays.asList("bytes 0-3/8", "bytes 5-7/8", "bytes 4-3/8", "bytes 4-8/8",
                "bytes 4-7/9", "bytes 4-7/6", "bytes 4-7/9999999999999999999999", "garbage", null)) {
            reject(206, range, "ABCD", 8);
        }
        reject(206, "bytes 4-5/6", "EF", 8);
        reject(206, "bytes 4-7/8", "EFGHZZ", 8);
        reject(206, "bytes 4-7/8", "EF", 8);
        reject(200, null, "ABCD", 8);
        reject(200, "bytes 4-7/8", "EFGH", -1);
    }

    @Test
    public void rangeRefusalAloneCannotFinishAnEmptyOrIncompletePart() throws Exception {
        reject(416, null, "", -1);
        reject(416, "bytes */0", "", -1);
        Files.writeString(part.toPath(), "ABCD");
        reject(416, "bytes */4", "", 8);
        reject(416, "bytes */8", "", 8);
        reject(416, "bytes */8", "", -1);
        reject(416, "bytes */3", "", -1);
        reject(416, null, "", -1);
    }

    private void reject(int code, String range, String data, long length) throws Exception {
        int before = requests.size();
        String prefix = Files.readString(part.toPath());
        reply(code, range, data);
        assertThrows(IOException.class, () -> fetch(length));
        assertEquals(prefix, Files.readString(part.toPath()));
        assertEquals(before + 1, requests.size());
        assertTrue(delays.isEmpty());
    }

    @Test
    public void overlongChunkedRangeRollsBackBytesAlreadyWritten() throws Exception {
        Files.writeString(part.toPath(), "ABCD");
        reply(206, "bytes 4-65539/65540", "X".repeat(65537), true);
        assertThrows(IOException.class, () -> fetch(65540));
        assertEquals("ABCD", Files.readString(part.toPath()));
        assertTrue(delays.isEmpty());
    }

    @Test
    public void interruptedBodyResumesFromBytesActuallyWritten() throws Exception {
        Files.writeString(part.toPath(), "ABCD");
        reply(206, "bytes 4-7/8", "EF", true);
        reply(206, "bytes 6-7/8", "GH");
        assertEquals(8, fetch(8));
        assertEquals("ABCDEFGH", Files.readString(part.toPath()));
        assertEquals(Arrays.asList("bytes=4-7", "bytes=6-7"), requests);
        assertEquals(Arrays.asList(2000L), delays);
    }

    @Test
    public void repeatedEmptyBodiesSpendTheRetryBudget() throws Exception {
        Files.writeString(part.toPath(), "ABCD");
        for (int i = 0; i < 8; i++) {
            reply(206, "bytes 4-7/8", "", i % 2 == 0);
        }
        assertThrows(IOException.class, () -> fetch(8));
        assertEquals(8, requests.size());
        assertEquals(Arrays.asList(2000L, 4000L, 8000L, 15000L, 15000L, 15000L, 15000L), delays);
        assertEquals("ABCD", Files.readString(part.toPath()));
    }

    @Test
    public void refusedUrlStillGoesStraightToRouteRecovery() throws Exception {
        Files.writeString(part.toPath(), "ABCD");
        for (int status : new int[]{403, 404, 410}) {
            reply(status, null, "");
            assertThrows(StreamFetcher.UrlRefusedException.class, () -> fetch(8));
        }
        assertEquals(3, requests.size());
        assertTrue(delays.isEmpty());
        assertEquals("ABCD", Files.readString(part.toPath()));
    }

    @Test
    public void cancellationBetweenRangesDoesNotRetry() throws Exception {
        reply(206, "bytes 0-3/8", "ABCD");
        assertThrows(StreamFetcher.CancelledException.class, () ->
                fetcher.fetch(URL, part, 8, (done, total) -> done == 0));
        assertEquals(1, requests.size());
        assertTrue(delays.isEmpty());
        assertEquals("ABCD", Files.readString(part.toPath()));
    }
}
