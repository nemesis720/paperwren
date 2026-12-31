package io.github.nemesis720.gust;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Reads a track ahead of time to learn how loud it is. Uses the file itself, so it needs no microphone permission. */
final class Decoder extends Thread {
    interface Done { void loudness(String uri, float[] steps); }

    private static final long LONGEST_US = 20 * 60 * 1000000L;
    private final Context context;
    private final String uri;
    private final Done done;
    volatile boolean cancelled;

    Decoder(Context context, String uri, Done done) {
        super("loudness");
        this.context = context; this.uri = uri; this.done = done;
        setPriority(MIN_PRIORITY);
    }

    @Override public void run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        try {
            float[] steps = decode();
            if (!cancelled && steps != null) done.loudness(uri, steps);
        } catch (Exception | OutOfMemoryError e) {
            android.util.Log.w("Gust", "No loudness for this track", e);   // the wind just blows evenly
        }
    }

    private float[] decode() throws Exception {
        MediaExtractor in = new MediaExtractor();
        MediaCodec codec = null;
        try {
            in.setDataSource(context, Uri.parse(uri), null);
            MediaFormat format = null;
            for (int i = 0; i < in.getTrackCount() && format == null; i++) {
                MediaFormat f = in.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) { in.selectTrack(i); format = f; }
            }
            if (format == null || format.containsKey(MediaFormat.KEY_DURATION) && format.getLong(MediaFormat.KEY_DURATION) > LONGEST_US) return null;
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            Loudness loud = null;
            boolean fed = false;
            int idle = 0;
            while (!cancelled && idle < 500) {
                if (!fed) {
                    int i = codec.dequeueInputBuffer(5000);
                    if (i >= 0) {
                        int n = in.readSampleData(codec.getInputBuffer(i), 0);
                        if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                        else { codec.queueInputBuffer(i, 0, n, in.getSampleTime(), 0); in.advance(); }
                    }
                }
                int o = codec.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f = codec.getOutputFormat();
                    if (f.containsKey("pcm-encoding") && f.getInteger("pcm-encoding") != AudioFormat.ENCODING_PCM_16BIT) return null;
                    if (loud == null) loud = new Loudness(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                } else if (o >= 0) {
                    idle = 0;
                    if (loud == null) loud = new Loudness(format.getInteger(MediaFormat.KEY_SAMPLE_RATE), format.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    ByteBuffer b = codec.getOutputBuffer(o);
                    if (b != null && info.size > 0) {
                        b.position(info.offset); b.limit(info.offset + info.size);
                        loud.add(b.order(ByteOrder.nativeOrder()).asShortBuffer());
                    }
                    codec.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return loud.finish();
                } else idle++;
            }
            return null;
        } finally {
            if (codec != null) codec.release();
            in.release();
        }
    }
}
