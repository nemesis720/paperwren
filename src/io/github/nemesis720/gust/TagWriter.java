package io.github.nemesis720.gust;

import java.io.*;
import java.nio.charset.Charset;
import java.util.*;

/**
 * Makes a copy of an MP3 or FLAC file with a new title, artist and album.
 * Everything else, including the cover, other tags and every byte of sound, is copied as it is.
 * Anything it does not fully understand is refused, never guessed at.
 */
final class TagWriter {
    static final class Unsupported extends IOException { Unsupported(String why) { super(why); } }

    private static final Charset UTF8 = Charset.forName("UTF-8"), UTF16 = Charset.forName("UTF-16LE"), ASCII = Charset.forName("US-ASCII");
    private static final int LARGEST = 32 << 20;

    static void write(File from, File to, String title, String artist, String album) throws IOException {
        RandomAccessFile in = new RandomAccessFile(from, "r");
        try {
            byte[] head = new byte[10];
            if (in.length() < 128) throw new Unsupported("too short");
            in.readFully(head);
            byte[] start;
            long sound;
            if (head[0] == 'f' && head[1] == 'L' && head[2] == 'a' && head[3] == 'C') {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                sound = flac(in, o, title, artist, album);
                start = o.toByteArray();
            } else if (head[0] == 'I' && head[1] == 'D' && head[2] == '3') {
                int version = head[3], size = safe(head, 6);
                if (version != 3 && version != 4) throw new Unsupported("old tag");
                if (head[5] != 0 || size > LARGEST || 10L + size >= in.length()) throw new Unsupported("unusual tag");
                byte[] body = new byte[size];
                in.readFully(body);
                sound = 10L + size;
                needMp3(in, sound);
                start = id3(body, version, title, artist, album);
            } else {
                sound = 0;
                if (!sync(head, 0)) throw new Unsupported("not MP3 or FLAC");
                start = id3(new byte[0], 3, title, artist, album);
            }
            OutputStream out = new BufferedOutputStream(new FileOutputStream(to), 1 << 16);
            try {
                out.write(start);
                in.seek(sound);
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            } finally { out.close(); }
            if (to.length() != start.length + in.length() - sound) throw new IOException("incomplete copy");
        } finally { in.close(); }
    }

    // ---- MP3: ID3 2.3 and 2.4
    private static boolean sync(byte[] b, int i) { return (b[i] & 255) == 255 && (b[i + 1] & 0xE0) == 0xE0 && (b[i + 1] & 6) != 0; }

    private static void needMp3(RandomAccessFile in, long at) throws IOException {
        byte[] b = new byte[(int) Math.min(4096, in.length() - at)];
        in.seek(at);
        in.readFully(b);
        for (int i = 0; i + 1 < b.length; i++) { if (sync(b, i)) return; if (b[i] != 0) break; }
        throw new Unsupported("not MP3 inside");
    }

    private static int safe(byte[] b, int i) throws IOException {
        for (int k = 0; k < 4; k++) if (b[i + k] < 0) throw new Unsupported("bad size");
        return b[i] << 21 | b[i + 1] << 14 | b[i + 2] << 7 | b[i + 3];
    }
    private static int plain(byte[] b, int i) { return (b[i] & 255) << 24 | (b[i + 1] & 255) << 16 | (b[i + 2] & 255) << 8 | b[i + 3] & 255; }

    private static byte[] id3(byte[] old, int version, String title, String artist, String album) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        text(o, version, "TIT2", title); text(o, version, "TPE1", artist); text(o, version, "TALB", album);
        int i = 0;
        while (i + 10 <= old.length && old[i] != 0) {
            for (int k = 0; k < 4; k++) if (!(old[i + k] >= 'A' && old[i + k] <= 'Z' || old[i + k] >= '0' && old[i + k] <= '9')) throw new Unsupported("bad frame");
            int size = version == 4 ? safe(old, i + 4) : plain(old, i + 4);
            if (size < 0 || size > old.length - i - 10) throw new Unsupported("bad frame size");
            String id = new String(old, i, 4, ASCII);
            if (!id.equals("TIT2") && !id.equals("TPE1") && !id.equals("TALB")) o.write(old, i, 10 + size);
            i += 10 + size;
        }
        for (; i < old.length; i++) if (old[i] != 0) throw new Unsupported("bytes after the tags");
        o.write(new byte[1024]);                                            // room for the next change
        int n = o.size();
        ByteArrayOutputStream all = new ByteArrayOutputStream(n + 10);
        all.write(new byte[] {'I', 'D', '3', (byte) version, 0, 0, (byte) (n >> 21 & 127), (byte) (n >> 14 & 127), (byte) (n >> 7 & 127), (byte) (n & 127)});
        o.writeTo(all);
        return all.toByteArray();
    }

    private static void text(ByteArrayOutputStream o, int version, String id, String s) throws IOException {
        if (s.isEmpty()) return;
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        if (version == 4) { b.write(3); b.write(s.getBytes(UTF8)); }
        else { b.write(1); b.write(0xFF); b.write(0xFE); b.write(s.getBytes(UTF16)); }
        int n = b.size();
        o.write(id.getBytes(ASCII));
        if (version == 4) o.write(new byte[] {(byte) (n >> 21 & 127), (byte) (n >> 14 & 127), (byte) (n >> 7 & 127), (byte) (n & 127)});
        else o.write(new byte[] {(byte) (n >> 24), (byte) (n >> 16), (byte) (n >> 8), (byte) n});
        o.write(0); o.write(0);
        b.writeTo(o);
    }

    // ---- FLAC: one block of comments among the others
    private static long flac(RandomAccessFile in, ByteArrayOutputStream o, String title, String artist, String album) throws IOException {
        List<byte[]> blocks = new ArrayList<byte[]>();
        List<Integer> kinds = new ArrayList<Integer>();
        long at = 4;
        int all = 0, comments = -1;
        for (boolean last = false; !last; ) {
            in.seek(at);
            int h = in.readInt(), kind = h >>> 24 & 127, size = h & 0xFFFFFF;
            last = h < 0;
            if (kind == 127 || at + 4 + size >= in.length() || (all += size) > LARGEST) throw new Unsupported("bad block");
            byte[] b = new byte[size];
            in.readFully(b);
            at += 4 + size;
            if (kind == 4) { if (comments >= 0) throw new Unsupported("two comment blocks"); comments = blocks.size(); }
            blocks.add(b); kinds.add(kind);
        }
        if (kinds.get(0) != 0) throw new Unsupported("no stream info");
        byte[] made = comments(comments < 0 ? null : blocks.get(comments), title, artist, album);
        if (made.length > 0xFFFFFF) throw new Unsupported("too many comments");
        if (comments < 0) { blocks.add(1, made); kinds.add(1, 4); } else blocks.set(comments, made);
        o.write("fLaC".getBytes(ASCII));
        for (int i = 0; i < blocks.size(); i++) {
            int n = blocks.get(i).length;
            o.write(kinds.get(i) | (i == blocks.size() - 1 ? 128 : 0));
            o.write(n >> 16); o.write(n >> 8); o.write(n);
            o.write(blocks.get(i));
        }
        return at;
    }

    private static int little(byte[] b, int i) throws IOException {
        if (i < 0 || i + 4 > b.length) throw new Unsupported("bad comments");
        return b[i] & 255 | (b[i + 1] & 255) << 8 | (b[i + 2] & 255) << 16 | (b[i + 3] & 255) << 24;
    }
    private static void little(OutputStream o, int v) throws IOException { o.write(v); o.write(v >> 8); o.write(v >> 16); o.write(v >> 24); }

    private static byte[] comments(byte[] old, String title, String artist, String album) throws IOException {
        byte[] maker = "Gust".getBytes(ASCII);
        List<byte[]> lines = new ArrayList<byte[]>();
        String[][] ours = {{"TITLE=", title}, {"ARTIST=", artist}, {"ALBUM=", album}};
        for (String[] f : ours) if (!f[1].isEmpty()) lines.add((f[0] + f[1]).getBytes(UTF8));
        if (old != null) {
            int n = little(old, 0), i = 4 + n;
            if (n < 0 || i > old.length) throw new Unsupported("bad comments");
            maker = Arrays.copyOfRange(old, 4, i);
            int count = little(old, i);
            i += 4;
            for (int k = 0; k < count; k++) {
                n = little(old, i);
                i += 4;
                if (n < 0 || n > old.length - i) throw new Unsupported("bad comments");
                byte[] line = Arrays.copyOfRange(old, i, i + n);
                i += n;
                String s = new String(line, UTF8).toUpperCase(Locale.ROOT);
                if (!s.startsWith("TITLE=") && !s.startsWith("ARTIST=") && !s.startsWith("ALBUM=")) lines.add(line);
            }
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        little(o, maker.length); o.write(maker);
        little(o, lines.size());
        for (byte[] l : lines) { little(o, l.length); o.write(l); }
        return o.toByteArray();
    }
}
