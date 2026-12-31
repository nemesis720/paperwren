package io.github.nemesis720.gust;

import android.content.Context;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.util.LruCache;
import java.io.*;
import java.util.*;

/** Album art: the picture you chose for a song, or the one inside its file. Used from the main thread. */
final class Covers {
    interface Got { void cover(Bitmap b); }          // null when the song has none

    static final int SMALL = 168, LARGE = 480;       // pixels
    private static final int KEPT = 800, LARGEST = 40 << 20, WAITING = 60, FILES = 3000;
    private static Covers instance;
    static Covers get(Context c) { if (instance == null) instance = new Covers(c.getApplicationContext()); return instance; }

    private static final class Job { String key; Track track; int px; final List<Got> got = new ArrayList<Got>(); }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object none = new Object();
    private final LruCache<String, Object> memory;
    private final ArrayDeque<Job> jobs = new ArrayDeque<Job>();       // newest first: that is what is on the screen now
    private final Map<String, Job> open = new HashMap<String, Job>();
    private boolean busy;

    private Covers(Context c) {
        context = c;
        memory = new LruCache<String, Object>((int) Math.min(24 << 20, Runtime.getRuntime().maxMemory() / 8)) {
            @Override protected int sizeOf(String k, Object v) { return v instanceof Bitmap ? ((Bitmap) v).getByteCount() : 64; }
        };
    }

    /** Changes whenever the picture may have. */
    static String key(Track t) { return t.cover != null ? "mine/" + t.cover : t.uri + "/" + t.size + "/" + t.modified; }

    void want(Track t, int px, Got got) {
        String key = px + "/" + key(t);
        Object have = memory.get(key);
        if (have != null) { got.cover(have == none ? null : (Bitmap) have); return; }
        Job j = open.get(key);
        if (j == null) {
            j = new Job(); j.key = key; j.track = t; j.px = px;
            open.put(key, j);
        } else jobs.remove(j);                       // it moves to the front, unless it is being read already
        j.got.add(got);
        if (j != reading) jobs.addFirst(j);
        for (Iterator<Job> i = jobs.descendingIterator(); jobs.size() > WAITING && i.hasNext(); ) {       // rows that scrolled away
            Job old = i.next();
            if (old.px == SMALL && old != j) { i.remove(); open.remove(old.key); }
        }
        work();
    }

    private Job reading;
    private void work() {
        if (busy) return;
        final Job j = reading = jobs.pollFirst();
        if (j == null) return;
        busy = true;
        new Thread("cover") { @Override public void run() {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            Bitmap b = null;
            try { b = j.track.cover != null ? fit(file(context, j.track.cover).getPath(), null, j.px) : inFile(j.track, j.px); }
            catch (RuntimeException | OutOfMemoryError e) { android.util.Log.w("Gust", "Album art", e); }
            final Bitmap done = b;
            main.post(new Runnable() { @Override public void run() {
                memory.put(j.key, done == null ? none : done);
                open.remove(j.key);
                busy = false; reading = null;
                for (Got g : j.got) g.cover(done);
                work();
            } });
        } }.start();
    }

    // ---- the picture inside the music file. A small copy waits in the cache, so lists are quick next time.
    private Bitmap inFile(Track t, int px) {
        File dir = new File(context.getCacheDir(), "art"), kept = new File(dir, Integer.toHexString(t.uri.hashCode()) + "-" + Long.toHexString(t.size) + "-" + Long.toHexString(t.modified) + "-" + px);
        if (kept.exists()) return kept.length() == 0 ? null : BitmapFactory.decodeFile(kept.getPath());
        byte[] raw;
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try { m.setDataSource(context, Uri.parse(t.uri)); raw = m.getEmbeddedPicture(); }
        finally { try { m.release(); } catch (Exception ignored) { } }
        Bitmap b = raw == null ? null : fit(null, raw, px);
        dir.mkdirs();
        try { write(b, kept); } catch (IOException e) { kept.delete(); }
        File[] all = dir.listFiles();
        if (all != null && all.length > FILES) for (int i = 0; i < 200; i++) all[i].delete();
        return b;
    }

    private static void write(Bitmap b, File to) throws IOException {
        File tmp = new File(to.getPath() + ".new");
        FileOutputStream o = new FileOutputStream(tmp);
        boolean ok = true;
        try { if (b != null) ok = b.compress(Bitmap.CompressFormat.JPEG, 90, o); } finally { o.close(); }
        if (!ok || !tmp.renameTo(to)) { tmp.delete(); throw new IOException("picture not saved"); }
    }

    /** The middle square of a picture, at most px wide. From a file or from memory. */
    private static Bitmap fit(String path, byte[] raw, int px) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        decode(path, raw, o);
        int side = Math.min(o.outWidth, o.outHeight);
        if (side <= 0) return null;
        boolean photo = path != null && "image/jpeg".equals(o.outMimeType);
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample(side, px);
        Bitmap b = decode(path, raw, o);
        if (b == null) return null;
        side = Math.min(b.getWidth(), b.getHeight());
        Matrix turn = new Matrix();
        if (side > px) turn.postScale((float) px / side, (float) px / side);
        if (photo) turn.postRotate(angle(path));
        return Bitmap.createBitmap(b, (b.getWidth() - side) / 2, (b.getHeight() - side) / 2, side, side, turn, true);
    }

    private static Bitmap decode(String path, byte[] raw, BitmapFactory.Options o) { return raw != null ? BitmapFactory.decodeByteArray(raw, 0, raw.length, o) : BitmapFactory.decodeFile(path, o); }

    /** The largest power of two that still leaves at least px. */
    static int sample(int side, int px) { int s = 1; while (side / (s * 2) >= px) s *= 2; return s; }

    /** Phone cameras save photos on their side, with a note about which way is up. */
    private static int angle(String path) {
        try {
            int o = new ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            return o == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : o == ExifInterface.ORIENTATION_ROTATE_180 ? 180 : o == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        } catch (IOException e) { return 0; }
    }

    // ---- pictures you chose, kept in the app's own storage
    private static File dir(Context c) { return new File(c.getFilesDir(), "covers"); }
    private static File file(Context c, String name) { return new File(dir(c), name); }

    /** Copies the picture into PaperWren and gives its new name. Not for the main thread. */
    static String keep(Context c, Uri from) throws IOException {
        File tmp = new File(c.getCacheDir(), "picture");
        try {
            InputStream in = c.getContentResolver().openInputStream(from);
            if (in == null) throw new IOException("no picture");
            try {
                FileOutputStream o = new FileOutputStream(tmp);
                try {
                    byte[] b = new byte[1 << 16];
                    long all = 0;
                    for (int n; (n = in.read(b)) > 0; ) { all += n; if (all > LARGEST) throw new IOException("too large"); o.write(b, 0, n); }
                } finally { o.close(); }
            } finally { in.close(); }
            Bitmap b = fit(tmp.getPath(), null, KEPT);
            if (b == null) throw new IOException("not a picture");
            dir(c).mkdirs();
            String name = UUID.randomUUID().toString();
            write(b, file(c, name));
            return name;
        } finally { tmp.delete(); }
    }

    /** Deletes the pictures no song uses any more. */
    static void tidy(Context c, Collection<String> used) {
        File[] all = dir(c).listFiles();
        if (all != null) for (File f : all) if (!used.contains(f.getName())) f.delete();
    }
}
