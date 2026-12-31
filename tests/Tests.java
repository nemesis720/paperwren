package io.github.nemesis720.gust;
import java.nio.ShortBuffer;
import java.util.*;
public class Tests {
    static int n;
    static void is(boolean ok, String what) { n++; if (!ok) throw new AssertionError(what); }
    public static void main(String[] x) {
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
        l.add(ShortBuffer.wrap(a)); float[] f = l.finish();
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
        System.out.println(n + " checks passed");
    }
}
