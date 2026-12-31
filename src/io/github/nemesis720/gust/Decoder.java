package io.github.nemesis720.gust;

import android.content.Context;
import android.media.*;
import android.net.Uri;
import android.os.SystemClock;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Reads a track ahead of time to learn how loud it is. Uses the file itself, so it needs no microphone permission. */
final class Decoder extends Thread {
    interface Done { void loudness(String uri, float[] steps); }

    private static final long LONGEST_US = 3 * 3600 * 1000000L;
    private static final int KEEP = 400, TRIES = 3;
    private final Context context;
    private final Track track;
    private final Done done;
    volatile boolean cancelled;

    Decoder(Context context, Track track, Done done) {
        super("loudness");
        this.context = context; this.track = track; this.done = done;
    }

    @Override public void run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        File kept = new File(new File(context.getCacheDir(), "loud"), Integer.toHexString(track.uri.hashCode()) + "-" + Long.toHexString(track.size) + "-" + Long.toHexString(track.modified));
        float[] steps = read(kept);
        // The phone may be short of decoders for a moment, so one failure is not the last word.
        for (int i = 0; steps == null && i < TRIES && !cancelled; i++) {
            if (i > 0) SystemClock.sleep(1500 * i);
            try { steps = cancelled ? null : decode(); }
            catch (Exception | OutOfMemoryError e) { android.util.Log.w("Gust", "Loudness, try " + (i + 1), e); }
            if (steps != null && !cancelled) write(kept, steps);
        }
        if (!cancelled && steps != null) done.loudness(track.uri, steps);
    }

    private float[] decode() throws Exception {
        MediaExtractor in = new MediaExtractor();
        MediaCodec codec = null;
        try {
            in.setDataSource(context, Uri.parse(track.uri), null);
            MediaFormat format = null;
            for (int i = 0; i < in.getTrackCount() && format == null; i++) {
                MediaFormat f = in.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("audio/")) { in.selectTrack(i); format = f; }
            }
            if (format == null) throw new IOException("no sound in the file");
            long us = format.containsKey(MediaFormat.KEY_DURATION) ? format.getLong(MediaFormat.KEY_DURATION) : track.ms * 1000L;
            if (us > LONGEST_US) throw new IOException("too long");
            int expected = (int) (us / 1000 / Loudness.STEP_MS);
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            Loudness loud = null;
            int samples = Loudness.PCM16;
            boolean fed = false;
            long heard = SystemClock.uptimeMillis(), told = heard;
            while (!cancelled) {
                if (!fed) {
                    int i = codec.dequeueInputBuffer(5000);
                    if (i >= 0) {
                        int n = in.readSampleData(codec.getInputBuffer(i), 0);
                        if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; }
                        else { codec.queueInputBuffer(i, 0, n, in.getSampleTime(), 0); in.advance(); }
                    }
                }
                int o = codec.dequeueOutputBuffer(info, 5000);
                long now = SystemClock.uptimeMillis();
                if (o < 0 && o != MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (now - heard > 15000) throw new IOException("the decoder stopped answering");
                    continue;
                }
                heard = now;
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || loud == null) {
                    MediaFormat f = codec.getOutputFormat();
                    samples = f.containsKey("pcm-encoding") ? f.getInteger("pcm-encoding") : Loudness.PCM16;      // high-resolution songs use others
                    if (!Loudness.knows(samples)) throw new IOException("sample format " + samples);
                    if (loud == null) loud = new Loudness(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                }
                if (o < 0) continue;
                ByteBuffer b = codec.getOutputBuffer(o);
                if (b != null && info.size > 0) {
                    b.position(info.offset); b.limit(info.offset + info.size);
                    loud.add(b.order(ByteOrder.nativeOrder()), samples);
                }
                codec.releaseOutputBuffer(o, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    float[] all = loud.finish();
                    if (all.length < 2) throw new IOException("nothing was decoded");
                    return all;
                }
                if (now - told > 700) { told = now; done.loudness(track.uri, loud.soFar(expected)); }       // the bars fill in as it reads
            }
            return null;
        } finally {
            if (codec != null) codec.release();
            in.release();
        }
    }

    // Measured songs are kept in the app's cache, so the bars are there at once next time.
    private static float[] read(File f) {
        if (f.length() < 2) return null;
        byte[] b = new byte[(int) f.length()];
        try {
            DataInputStream i = new DataInputStream(new FileInputStream(f));
            try { i.readFully(b); } finally { i.close(); }
        } catch (IOException e) { return null; }
        f.setLastModified(System.currentTimeMillis());
        float[] v = new float[b.length];
        for (int i = 0; i < b.length; i++) v[i] = (b[i] & 255) / 255f;
        return v;
    }

    private static void write(File f, float[] v) {
        byte[] b = new byte[v.length];
        for (int i = 0; i < v.length; i++) b[i] = (byte) Math.round(v[i] * 255);
        f.getParentFile().mkdirs();
        File tmp = new File(f.getPath() + ".new");
        try {
            FileOutputStream o = new FileOutputStream(tmp);
            try { o.write(b); } finally { o.close(); }
            if (!tmp.renameTo(f)) tmp.delete();
        } catch (IOException e) { tmp.delete(); }
        File[] all = f.getParentFile().listFiles();
        if (all == null || all.length <= KEEP) return;
        File oldest = all[0];
        for (File k : all) if (k.lastModified() < oldest.lastModified()) oldest = k;
        oldest.delete();
    }
}
