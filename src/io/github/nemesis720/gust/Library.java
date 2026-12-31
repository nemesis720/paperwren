package io.github.nemesis720.gust;

import android.content.*;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.util.*;

/** The songs inside the one folder the person picked. Nothing else on the phone is readable. */
final class Library {
    interface Listener { void libraryChanged(); }

    private static final int VERSION = 1;
    private static Library instance;
    static synchronized Library get(Context c) {
        if (instance == null) instance = new Library(c.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int job;                         // main thread only; a new scan makes older ones stop
    private volatile int latest;
    List<Track> tracks = new ArrayList<Track>();     // main thread only, replaced and never edited
    boolean scanning, folderLost;
    Listener listener;

    private Library(Context c) {
        context = c;
        prefs = c.getSharedPreferences("gust", 0);
        if (folder() != null) { tracks = sorted(read()); }
    }

    Uri folder() { String s = prefs.getString("folder", null); return s == null ? null : Uri.parse(s); }

    void choose(Uri tree) {
        ContentResolver r = context.getContentResolver();
        r.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        Uri old = folder();
        if (old != null && !old.equals(tree)) {
            try { r.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (SecurityException gone) { /* already released */ }
        }
        prefs.edit().putString("folder", tree.toString()).apply();
        tracks = new ArrayList<Track>();
        scan();
    }

    void scan() {
        final Uri tree = folder();
        if (tree == null) return;
        final int me = latest = ++job;
        final Map<String, Track> known = new HashMap<String, Track>();
        for (Track t : tracks) known.put(t.uri, t);
        scanning = true;
        tell();
        new Thread("scan") {
            @Override public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                List<Track> found = new ArrayList<Track>();
                boolean ok = false;
                try { list(tree, found, known, me); ok = true; }
                catch (Exception e) { android.util.Log.w("Gust", "Folder could not be read", e); }
                if (!ok) { publish(null, me, true); return; }
                List<Track> fresh = new ArrayList<Track>();
                for (Track t : found) if (!t.tagged) fresh.add(t);
                publish(found, me, fresh.isEmpty());
                for (int i = 0; i < fresh.size(); i++) {
                    if (latest != me) return;
                    Track done = tag(fresh.get(i));
                    found.set(found.indexOf(fresh.get(i)), done);
                    if (i % 40 == 39) publish(found, me, false);
                }
                if (!fresh.isEmpty()) publish(found, me, true);
                if (latest == me) write(found);
            }
        }.start();
    }

    private void publish(List<Track> found, final int me, final boolean last) {
        final List<Track> copy = found == null ? null : sorted(new ArrayList<Track>(found));
        main.post(new Runnable() {
            @Override public void run() {
                if (me != job) return;
                folderLost = copy == null;
                if (copy != null) tracks = copy;
                if (last) scanning = false;
                tell();
            }
        });
    }

    private void tell() { if (listener != null) listener.libraryChanged(); }

    private void list(Uri tree, List<Track> out, Map<String, Track> known, int me) throws Exception {
        String[] want = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};
        ArrayDeque<String> folders = new ArrayDeque<String>();
        Set<String> seen = new HashSet<String>();
        String root = DocumentsContract.getTreeDocumentId(tree);
        folders.add(root);
        while (!folders.isEmpty() && latest == me) {
            String id = folders.poll();
            if (!seen.add(id)) continue;
            Cursor c = null;
            try {
                c = context.getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), want, null, null, null);
                if (c == null) throw new IOException("no listing");
                while (c.moveToNext()) {
                    String child = c.getString(0), name = c.getString(1), mime = c.getString(2);
                    if (name == null) name = "";
                    if (Document.MIME_TYPE_DIR.equals(mime)) { if (!name.startsWith(".")) folders.add(child); continue; }
                    if (!isAudio(name, mime)) continue;
                    Track t = new Track();
                    t.uri = DocumentsContract.buildDocumentUriUsingTree(tree, child).toString();
                    t.size = c.getLong(3); t.modified = c.getLong(4);
                    int dot = name.lastIndexOf('.');
                    t.title = dot > 0 ? name.substring(0, dot) : name;
                    Track k = known.get(t.uri);
                    out.add(k != null && k.tagged && k.size == t.size && k.modified == t.modified ? k : t);
                }
            } catch (Exception e) {
                if (id.equals(root)) throw e;          // one unreadable subfolder should not hide the rest
            } finally { if (c != null) c.close(); }
        }
    }

    static boolean isAudio(String name, String mime) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".m3u") || n.endsWith(".m3u8") || n.endsWith(".pls") || n.endsWith(".mid") || n.endsWith(".midi")) return false;
        if (mime != null && (mime.startsWith("audio/") || mime.equals("application/ogg"))) return true;
        for (String e : new String[] {".mp3", ".m4a", ".flac", ".ogg", ".opus", ".wav", ".aac"}) if (n.endsWith(e)) return true;
        return false;
    }

    private Track tag(Track old) {
        Track t = new Track();
        t.uri = old.uri; t.title = old.title; t.size = old.size; t.modified = old.modified; t.tagged = true;
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(context, Uri.parse(t.uri));
            t.title = or(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE), t.title);
            t.artist = or(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST), "");
            t.album = or(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM), "");
            t.ms = number(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            t.number = 1000 * number(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER))
                     + number(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER));
        } catch (RuntimeException unreadable) { /* the file name stays as the title */ }
        try { m.release(); } catch (Exception ignored) { }
        return t;
    }

    private static String or(String s, String other) { return s == null || s.trim().isEmpty() ? other : s.trim(); }

    static int number(String s) {                       // tags say "3" or "3/12"
        int v = 0;
        for (int i = 0; s != null && i < s.length() && Character.isDigit(s.charAt(i)) && v < 100000000; i++) v = v * 10 + s.charAt(i) - '0';
        return v;
    }

    static List<Track> sorted(List<Track> l) {
        final java.text.Collator c = java.text.Collator.getInstance();
        Collections.sort(l, new Comparator<Track>() {
            @Override public int compare(Track a, Track b) { int k = c.compare(a.title, b.title); return k != 0 ? k : a.uri.compareTo(b.uri); }
        });
        return l;
    }

    // Tags are slow to read, so they are kept in the app's own storage.
    private File cache() { return new File(context.getFilesDir(), "library"); }

    private void write(List<Track> l) {
        File tmp = new File(context.getFilesDir(), "library.new");
        try {
            DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)));
            try {
                o.writeInt(VERSION); o.writeInt(l.size());
                for (Track t : l) {
                    o.writeUTF(t.uri); o.writeUTF(cut(t.title)); o.writeUTF(cut(t.artist)); o.writeUTF(cut(t.album));
                    o.writeInt(t.ms); o.writeInt(t.number); o.writeLong(t.size); o.writeLong(t.modified);
                }
            } finally { o.close(); }
            if (!tmp.renameTo(cache())) tmp.delete();
        } catch (IOException e) { tmp.delete(); }
    }
    private static String cut(String s) { return s.length() > 1000 ? s.substring(0, 1000) : s; }

    private List<Track> read() {
        List<Track> l = new ArrayList<Track>();
        if (!cache().exists()) return l;
        try {
            DataInputStream i = new DataInputStream(new BufferedInputStream(new FileInputStream(cache())));
            try {
                if (i.readInt() != VERSION) return l;
                for (int n = i.readInt(); n > 0; n--) {
                    Track t = new Track();
                    t.uri = i.readUTF(); t.title = i.readUTF(); t.artist = i.readUTF(); t.album = i.readUTF();
                    t.ms = i.readInt(); t.number = i.readInt(); t.size = i.readLong(); t.modified = i.readLong(); t.tagged = true;
                    l.add(t);
                }
            } finally { i.close(); }
        } catch (IOException e) { return new ArrayList<Track>(); }
        return l;
    }
}
