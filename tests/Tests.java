package io.github.nemesis720.gust;
import java.io.*;
import java.nio.*;
import java.util.*;
public class Tests {
    static Track song(String id, long size, long time) { Track t = new Track(); t.id = id; t.size = size; t.modified = time; return t; }
    static int n;
    static void is(boolean ok, String what) { n++; if (!ok) throw new AssertionError(what); }
    public static void main(String[] x) throws Exception {
        Queue q = new Queue(new Random(1));
        is(q.current() == -1 && q.next(true) == -1 && q.previous() == -1, "empty");
        q.start(3, 1);
        is(q.current() == 1 && q.next(false) == 2 && q.next(false) == -1 && q.current() == 2, "stops at the end");
        is(q.next(true) == 0 && q.previous() == 2, "a tap wraps round");
        q.repeat = Queue.ONE; is(q.next(false) == 2 && q.next(true) == 0, "repeat one");
        q.repeat = Queue.ALL; q.start(2, 1); is(q.next(false) == 0, "repeat all");
        q.start(1, 0); is(q.next(false) == 0, "single song");
        for (int size = 1; size < 40; size++) for (int first = 0; first < size; first++) {
            q.repeat = Queue.OFF; q.shuffle = true; q.start(size, first);
            is(q.current() == first, "shuffle starts with the chosen song");
            Set<Integer> s = new HashSet<Integer>(); s.add(first);
            for (int k; (k = q.next(false)) >= 0; ) is(s.add(k), "no song twice");
            is(s.size() == size, "every song once");
            int last = q.current(), again = q.next(true);
            is(size < 3 || again != last, "no repeat across the reshuffle");
            int now = q.current(); q.setShuffle(false); is(q.current() == now, "turning shuffle off keeps the song");
            is(q.next(true) == (now + 1) % size, "then continues in list order");
        }
        Loudness l = new Loudness(44100, 2); short[] a = new short[44100 * 2 * 2];
        for (int i = 0; i < a.length; i++) a[i] = (short) (Math.sin(i * .05) * (i < a.length / 2 ? 300 : 3000));
        ByteBuffer raw = ByteBuffer.allocate(a.length * 2).order(ByteOrder.LITTLE_ENDIAN); raw.asShortBuffer().put(a); l.add(raw, Loudness.PCM16); float[] f = l.finish();
        is(f.length == 40, "40 steps in 2 seconds"); is(f[5] < .15 && f[35] > .9, "quiet then loud");
        float[] beat = new float[400]; for (int i = 0; i < 400; i++) beat[i] = .8f + .15f * (float) Math.sin(i * .2);
        float lo = 1, hi = 0; float[] sw = Loudness.sway(beat); for (int i = 100; i < 300; i++) { lo = Math.min(lo, sw[i]); hi = Math.max(hi, sw[i]); is(sw[i] >= 0 && sw[i] <= 1, "sway range"); }
        is(hi - lo > .4, "a dense song still makes waves"); is(Loudness.at(sw, -50) == 0 && Loudness.at(sw, 1e6f) == 0 && Loudness.sway(new float[0]).length == 0, "sway edges");
        Field field = new Field(1.1f); is(field.first[0] == 0 && field.first[4] * Field.FLOATS == field.data.length, "field parts");
        for (int i = 0; i < 4; i++) is(field.first[i + 1] > field.first[i] && (field.first[i + 1] - field.first[i]) % 3 == 0, "whole triangles");
        Air air = new Air(0); for (int i = 0; i < 2000000; i++) air.step(.05f, 1); for (float k : air.v) is(Math.abs(k) <= 4001, "air stays small");
        is(new Loudness(44100, 2).finish().length == 0, "no sound");
        is(Library.number("3/12") == 3 && Library.number(null) == 0 && Library.number("x") == 0, "track numbers");
        is(Library.isAudio("a.FLAC", null) && Library.isAudio("a", "audio/mpeg") && !Library.isAudio("a.m3u", "audio/x-mpegurl") && !Library.isAudio("cover.jpg", "image/jpeg"), "audio files");
        is(MainActivity.time(3723000).equals("1:02:03") && MainActivity.time(65000).equals("1:05"), "times");
        is(WaveBar.squeeze(new float[] {0, 1, .5f, .5f}, 2)[0] == .5f && WaveBar.squeeze(new float[] {1, 1}, 5).length == 5, "bars");
        int[] kinds = {Loudness.PCM8, Loudness.PCM16, Loudness.PCM24, Loudness.PCM32, Loudness.FLOAT};
        for (int kind : kinds) {
            Loudness k = new Loudness(8000, 1); ByteBuffer b = ByteBuffer.allocate(64000).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < 16000; i++) {
                double v = Math.sin(i * .3) * (i < 8000 ? .1 : .8);
                if (kind == Loudness.PCM8) b.put((byte) Math.round(v * 127 + 128)); else if (kind == Loudness.PCM16) b.putShort((short) (v * 32767));
                else if (kind == Loudness.PCM32) b.putInt((int) (v * 2147483647d)); else if (kind == Loudness.FLOAT) b.putFloat((float) v);
                else { int q24 = (int) (v * 8388607); b.put((byte) q24); b.put((byte) (q24 >> 8)); b.put((byte) (q24 >> 16)); }
            }
            b.flip(); k.add(b, kind); float[] so = k.soFar(100); float[] g = k.finish();
            is(g.length == 40 && Math.abs(g[5] - .125) < .02 && g[30] > .97 && so.length == 100 && so[99] == 0, "sample format " + kind);
        }
        File f0 = File.createTempFile("gust", ""); f0.delete();
        Store st = new Store(f0);
        is(st.create("Rain") && !st.create("rain") && !st.create("") && st.create("Run"), "playlist names");
        is(st.add("Rain", Arrays.asList("a", "b", "a", "c")) == 3 && st.add("Rain", Arrays.asList("b")) == 0, "no song twice in a list");
        st.swap("Rain", "a", "c"); st.remove("Rain", "b");
        is(st.rename("Rain", "RAIN") && !st.rename("RAIN", "Run") && st.names().equals(Arrays.asList("RAIN", "Run")), "rename keeps the order");
        Map<String, Store.Edit> ch = new HashMap<String, Store.Edit>(); ch.put("a", new Store.Edit("\u0997\u09be\u09a8", "", "x")); ch.put("b", new Store.Edit("t", "u", "v")); st.edit(ch);
        ch.clear(); ch.put("b", null); st.edit(ch);
        Store again = new Store(f0);
        is(again.songs("RAIN").equals(Arrays.asList("c", "a")) && again.edits.size() == 1 && again.edits.get("a").title.equals("\u0997\u09be\u09a8"), "saved and read back");
        again.delete("Run"); is(new Store(f0).names().size() == 1, "delete"); f0.delete();
        List<Track> was = Arrays.asList(song("a", 1, 1), song("b", 2, 2), song("c", 3, 3), song("d", 4, 4), song("mine", -1, 0));
        is(new Changes(was, was).none() && new Changes(was, was).toString().equals("Your library is up to date"), "no change");
        Changes c1 = new Changes(was, Arrays.asList(song("a", 1, 1), song("x/b", 2, 2), song("c", 9, 9), song("new", 5, 5), song("new2", 6, 6), song("mine", 7, 7)));
        is(c1.added == 2 && c1.removed == 1 && c1.updated == 1 && c1.moved.equals(Collections.singletonMap("b", "x/b")), "changes " + c1);
        is(c1.toString().equals("2 songs added, 1 removed, 1 moved, 1 updated"), c1.toString());
        Changes c2 = new Changes(Arrays.asList(song("a", 1, 1), song("b", 1, 1)), Arrays.asList(song("c", 1, 1)));
        is(c2.moved.isEmpty() && c2.added == 1 && c2.removed == 2, "twins are never guessed"); is(new Changes(new ArrayList<Track>(), Arrays.asList(song("a", 1, 1))).toString().equals("1 song added"), "one song");
        File f1 = File.createTempFile("gust", ""); f1.delete(); Store mv = new Store(f1); mv.create("L"); mv.add("L", Arrays.asList("a", "b", "c"));
        mv.edit(Collections.singletonMap("b", new Store.Edit("T", "", ""))); mv.move(Collections.singletonMap("b", "x/b")); mv = new Store(f1);
        is(mv.songs("L").equals(Arrays.asList("a", "x/b", "c")) && mv.edits.containsKey("x/b") && !mv.edits.containsKey("b"), "a moved song keeps its playlists and names"); f1.delete();
        File f2 = File.createTempFile("gust", ""); f2.delete(); Store art = new Store(f2); art.create("L"); art.add("L", Arrays.asList("a"));
        art.cover(Arrays.asList("a", "b"), "one"); art.cover(Arrays.asList("b"), "two"); art.move(Collections.singletonMap("a", "x/a")); art = new Store(f2);
        is(art.covers.size() == 2 && art.covers.get("x/a").equals("one") && art.covers.get("b").equals("two"), "pictures are kept and follow their song");
        art.cover(Arrays.asList("b", "x/a"), null); art = new Store(f2); is(art.covers.isEmpty() && art.names().size() == 1, "back to the file's own picture");
        RandomAccessFile old = new RandomAccessFile(f2, "rw"); old.setLength(old.length() - 4); old.close(); art = new Store(f2);      // as 0.4 wrote it
        is(art.names().size() == 1 && art.songs("L").equals(Arrays.asList("a")) == false && art.songs("L").equals(Arrays.asList("x/a")) && art.covers.isEmpty(), "a file from 0.4 still opens"); f2.delete();
        is(Covers.sample(4000, 480) == 8 && Covers.sample(479, 480) == 1 && Covers.sample(960, 480) == 2, "picture sizes");
        int[] centres = {60, 230, 910, 3600, 14000};
        for (int i = 0; i < Sound.NAMES.length; i++) for (int v : Sound.curve(i, centres, -300, 300)) is(Math.abs(v) <= 300, "within the phone's range");
        int[] bass = Sound.curve(1, centres, -1500, 1500); is(bass[0] == 600 && bass[1] > 200 && bass[3] == 0 && Sound.curve(0, centres, -1500, 1500)[2] == 0, "bass " + Arrays.toString(bass));
        is(Arrays.equals(Sound.parse(Sound.print(bass), 5), bass) && Sound.parse("", 5) == null && Sound.parse("1,x", 2) == null, "levels kept");
        is(Sound.hz(60).equals("60 Hz") && Sound.hz(3600).equals("3.6 kHz") && Sound.hz(14000).equals("14 kHz") && Sound.db(-300).equals("\u22123 dB") && Sound.db(0).equals("0 dB"), "labels");
        System.out.println(n + " checks passed");
    }
}
