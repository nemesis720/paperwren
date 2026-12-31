package io.github.nemesis720.gust;

import android.content.*;
import android.net.Uri;
import java.io.*;

/**
 * Puts new details into the music file itself. The original is kept in the app's storage until the new file has been
 * read back and compared. If the phone dies half way, the next start puts the original back.
 */
final class FileEditor {
    private static File dir(Context c) { File d = new File(c.getFilesDir(), "edit"); d.mkdirs(); return d; }

    /** Throws TagWriter.Unsupported, with the file untouched, when this kind of file cannot be changed. */
    static synchronized void apply(Context c, String uri, String title, String artist, String album) throws IOException {
        File d = dir(c), original = new File(d, "original"), made = new File(d, "made"), note = new File(d, "note");
        if (note.exists()) recover(c);
        if (note.exists()) throw new IOException("An earlier change is still being undone");
        try {
            try {
                InputStream in = open(c, uri);
                try { copy(in, new FileOutputStream(original)); } finally { in.close(); }
                TagWriter.write(original, made, title, artist, album);
                DataOutputStream o = new DataOutputStream(new FileOutputStream(note));
                try { o.writeUTF(uri); } finally { o.close(); }
            } catch (IOException e) { note.delete(); throw e; }
            try {
                put(c, uri, made);
                if (!same(c, uri, made)) throw new IOException("The file did not save correctly");
                note.delete();
            } catch (IOException e) { recover(c); throw e; }
        } catch (SecurityException e) {
            if (note.exists()) recover(c);
            throw new IOException("No permission", e);
        } finally { made.delete(); if (!note.exists()) original.delete(); }
    }

    /** Undoes a change that never finished. */
    static synchronized void recover(Context c) {
        File d = dir(c), original = new File(d, "original"), note = new File(d, "note");
        if (!note.exists()) return;
        try {
            DataInputStream i = new DataInputStream(new FileInputStream(note));
            String uri;
            try { uri = i.readUTF(); } finally { i.close(); }
            if (!same(c, uri, original)) put(c, uri, original);
            if (same(c, uri, original)) { note.delete(); original.delete(); }
        } catch (EOFException neverStarted) { note.delete(); original.delete(); }
        catch (IOException | SecurityException e) { android.util.Log.w("Gust", "The original is still kept", e); }
    }

    private static InputStream open(Context c, String uri) throws IOException {
        InputStream in = c.getContentResolver().openInputStream(Uri.parse(uri));
        if (in == null) throw new IOException("The file could not be opened");
        return in;
    }

    private static void put(Context c, String uri, File from) throws IOException {
        android.os.ParcelFileDescriptor p = c.getContentResolver().openFileDescriptor(Uri.parse(uri), "rwt");
        if (p == null) throw new IOException("The file could not be changed");
        InputStream in = new FileInputStream(from);
        try { copy(in, new android.os.ParcelFileDescriptor.AutoCloseOutputStream(p)); } finally { in.close(); }
    }

    private static void copy(InputStream in, FileOutputStream out) throws IOException {
        try {
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            out.getFD().sync();
        } finally { out.close(); }
    }

    private static boolean same(Context c, String uri, File f) throws IOException {
        InputStream a = new BufferedInputStream(open(c, uri), 1 << 16), b = new BufferedInputStream(new FileInputStream(f), 1 << 16);
        try {
            for (int x, y; ; ) { x = a.read(); y = b.read(); if (x != y) return false; if (x < 0) return true; }
        } finally { a.close(); b.close(); }
    }
}
