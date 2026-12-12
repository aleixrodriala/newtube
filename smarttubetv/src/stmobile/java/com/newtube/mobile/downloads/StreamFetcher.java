package com.newtube.mobile.downloads;

import android.util.Log;

import androidx.annotation.Nullable;

import com.liskovsoft.sharedutils.okhttp.OkHttpManager;
import com.newtube.mobile.player.MediaHttpClient;

import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Fetches one googlevideo stream into a file, resumable, in bounded {@code Range} chunks.
 *
 * <p>Chunks rather than one long GET for the same reason the player reads ranges: googlevideo
 * paces an unbounded transfer to roughly playback speed on most itags, while ranged reads are
 * served at line rate. The {@code Range} header is the only range mechanism used here - the
 * {@code range=} query mirror is a parked experiment with a 416/poisoned-cache post-mortem in
 * HANDOFF, and nothing about downloads changes that verdict.
 *
 * <p>Uses the player's media client ({@link MediaHttpClient}): the shared API client carries
 * the InnerTube interceptors (authorization, visitor headers) that googlevideo answers with
 * 403, plus a 45 s call timeout that would cut a large chunk on a slow link.
 */
final class StreamFetcher {
    private static final String TAG = StreamFetcher.class.getSimpleName();
    static final long CHUNK_BYTES = 10L * 1024 * 1024;
    private static final int MAX_ATTEMPTS = 8;
    private static final Pattern CONTENT_RANGE =
            Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+|\\*)", Pattern.CASE_INSENSITIVE);

    interface Progress {
        /** @return false to abort the transfer. */
        boolean onBytes(long fileBytes, long totalBytes);
    }

    /** Thrown when the server refuses the URL (403/404/410): the link expired or the network changed. */
    static final class UrlRefusedException extends IOException {
        UrlRefusedException(int code) {
            super("stream refused: HTTP " + code);
        }
    }

    static final class CancelledException extends IOException {
        CancelledException() {
            super("cancelled");
        }
    }

    /** An inconsistent response must not be appended or retried as a broken connection. */
    private static final class InvalidRangeException extends IOException {
        InvalidRangeException() {
            super("inconsistent stream range");
        }
    }

    interface Sleeper {
        void sleep(long delayMs) throws InterruptedException;
    }

    private final OkHttpClient mClient;
    private final String mUserAgent;
    private final Sleeper mSleeper;

    StreamFetcher(String userAgent) {
        this(userAgent, MediaHttpClient.create(OkHttpManager.instance().getClient()), Thread::sleep);
    }

    StreamFetcher(String userAgent, OkHttpClient client, Sleeper sleeper) {
        mClient = client;
        mUserAgent = userAgent;
        mSleeper = sleeper;
    }

    /**
     * Appends to {@code target} from its current length until the stream ends.
     *
     * @param expectedLength content length from the format info, or -1 when unknown
     * @return the final file length
     */
    long fetch(String url, File target, long expectedLength, Progress progress) throws IOException {
        long total = expectedLength > 0 ? expectedLength : -1;
        int attempt = 0;

        while (true) {
            long position = target.length(); // also resumes a transfer interrupted during the last read
            if (total > 0 && position == total) {
                return position;
            }
            if (total > 0 && position > total) {
                position = 0; // a larger file cannot be a prefix of this stream
            }
            if (!progress.onBytes(position, total)) {
                throw new CancelledException();
            }

            long end = total > 0 ? Math.min(position + CHUNK_BYTES, total) - 1 : position + CHUNK_BYTES - 1;
            Request request = new Request.Builder()
                    .url(url)
                    .header("User-Agent", mUserAgent)
                    .header("Accept-Encoding", "identity")
                    .header("Range", "bytes=" + position + "-" + end)
                    .build();

            try (Response response = mClient.newCall(request).execute()) {
                int code = response.code();
                if (code == 403 || code == 410 || code == 404) {
                    throw new UrlRefusedException(code);
                }
                if (code == 416) {
                    // A refusal only proves EOF when the server confirms the exact size on disk.
                    if (total <= 0 && position > 0 && response.headers("Content-Range").size() == 1
                            && ("bytes */" + position).equalsIgnoreCase(response.header("Content-Range"))) {
                        return position;
                    }
                    throw new InvalidRangeException();
                }
                if (code != 206 && code != 200) {
                    throw new IOException("stream HTTP " + code);
                }

                ResponseBody body = response.body();
                if (body == null || body.contentLength() == 0) {
                    throw new EOFException("empty stream body");
                }

                long expectedBytes;
                if (code == 206) {
                    Range range = new Range(response, position, end, total);
                    total = range.total;
                    expectedBytes = range.length;
                } else {
                    // Server ignored the range. Only a full response can replace the part.
                    if (response.header("Content-Range") != null) {
                        throw new InvalidRangeException();
                    }
                    position = 0;
                    if (total <= 0) {
                        total = body.contentLength();
                    }
                    expectedBytes = total;
                }
                if (body.contentLength() >= 0 && body.contentLength() != expectedBytes) {
                    throw new InvalidRangeException();
                }

                long start = position;
                try (InputStream in = body.byteStream();
                     RandomAccessFile out = new RandomAccessFile(target, "rw")) {
                    if (start > 0 && out.length() != start) {
                        throw new IOException("part changed during request");
                    }
                    out.seek(start);
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    long lastReport = System.currentTimeMillis();
                    while ((n = in.read(buf)) > 0) {
                        if (expectedBytes > 0 && position - start + n > expectedBytes) {
                            // Chunked responses may have no Content-Length to check up front.
                            if (position > start) {
                                out.setLength(start);
                            }
                            throw new InvalidRangeException();
                        }
                        if (position == 0) {
                            out.setLength(0);
                        }
                        out.write(buf, 0, n);
                        position += n;
                        long now = System.currentTimeMillis();
                        if (now - lastReport >= 250) {
                            lastReport = now;
                            if (!progress.onBytes(position, total)) {
                                throw new CancelledException();
                            }
                        }
                    }
                }

                if (position == start || position - start < expectedBytes) {
                    throw new EOFException("short stream body");
                }
                if (code == 200 || position == total) {
                    return position;
                }
                // A short 206 with an unknown total is still a range. Ask for the next byte.
                attempt = 0;
            } catch (UrlRefusedException | CancelledException | InvalidRangeException e) {
                throw e;
            } catch (IOException e) {
                attempt++;
                if (attempt >= MAX_ATTEMPTS) {
                    throw e;
                }
                long backoffMs = Math.min(15_000, 1_000L << Math.min(attempt, 4));
                Log.w(TAG, "chunk failed (" + attempt + "/" + MAX_ATTEMPTS + "), retry in "
                        + backoffMs + "ms: " + e.getClass().getSimpleName());
                try {
                    mSleeper.sleep(backoffMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new CancelledException();
                }
            }
        }
    }

    /** Best-effort single GET to a file (thumbnails); null on any failure. */
    @Nullable
    File fetchSmall(String url, File target) {
        // Building the request is inside the guard too: a non-http URL (a local file:// card image
        // of a deleted download) throws IllegalArgumentException there, which used to fail the job.
        try (Response response = mClient.newCall(new Request.Builder().url(url)
                .header("User-Agent", mUserAgent).build()).execute()) {
            ResponseBody body = response.body();
            if (!response.isSuccessful() || body == null) {
                return null;
            }
            try (InputStream in = body.byteStream(); OutputStream out = new FileOutputStream(target)) {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            }
            return target;
        } catch (IOException | RuntimeException e) {
            //noinspection ResultOfMethodCallIgnored
            target.delete();
            return null;
        }
    }

    /** A 206 may serve a smaller piece, but must start exactly at the append offset. */
    private static final class Range {
        final long length;
        final long total;

        Range(Response response, long position, long end, long knownTotal) throws InvalidRangeException {
            String header = response.header("Content-Range");
            Matcher range = CONTENT_RANGE.matcher(header != null ? header : "");
            if (!range.matches() || response.headers("Content-Range").size() != 1) {
                throw new InvalidRangeException();
            }
            try {
                long first = Long.parseLong(range.group(1));
                long last = Long.parseLong(range.group(2));
                total = "*".equals(range.group(3)) ? knownTotal : Long.parseLong(range.group(3));
                if (first != position || last < first || last > end
                        || (total >= 0 && last >= total) || (knownTotal > 0 && total != knownTotal)) {
                    throw new InvalidRangeException();
                }
                length = last - first + 1;
            } catch (NumberFormatException e) {
                throw new InvalidRangeException();
            }
        }
    }
}
