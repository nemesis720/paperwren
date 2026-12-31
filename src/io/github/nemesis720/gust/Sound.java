package io.github.nemesis720.gust;

import android.content.SharedPreferences;
import android.media.audiofx.Equalizer;

/** The phone's own equalizer, kept on one sound session so that it stays from song to song. */
final class Sound {
    static final int CUSTOM = -1;
    static final String[] NAMES = {"Flat", "Bass", "Treble", "Vocal", "Rock", "Soft"};
    /** In decibels at HZ. Phones differ in their bands, so a preset is a curve and each band takes its place on it. */
    private static final float[] HZ = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    private static final float[][] CURVES = {
        {0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
        {6, 6, 5, 2.5f, 0, 0, 0, 0, 0, 0},
        {0, 0, 0, 0, 0, 0, 1.5f, 3.5f, 5, 6},
        {-3, -3, -2, 0, 2, 4, 4, 3, 0, -1},
        {5, 4, 3, 1, -1, -1, 0.5f, 3, 4, 4.5f},
        {2, 2, 1, 0, 0, -1, -2, -3, -4, -5},
    };

    private final SharedPreferences prefs;
    private final int session;
    private Equalizer eq;
    boolean on;
    int preset;
    int low = -1500, high = 1500;             // hundredths of a decibel
    int[] centres = {}, levels = {};          // Hz, and hundredths of a decibel

    Sound(SharedPreferences prefs, int session) {
        this.prefs = prefs; this.session = session;
        on = prefs.getBoolean("eq", false);
        preset = Math.max(CUSTOM, Math.min(NAMES.length - 1, prefs.getInt("eqPreset", 0)));
        if (on) open();
    }

    /** False when this phone has none that apps may use. */
    boolean open() {
        if (eq != null) return true;
        try {
            eq = new Equalizer(0, session);
            short[] range = eq.getBandLevelRange();
            low = range[0]; high = range[1];
            int n = eq.getNumberOfBands();
            centres = new int[n];
            for (int i = 0; i < n; i++) centres[i] = eq.getCenterFreq((short) i) / 1000;
            levels = parse(prefs.getString("eqLevels", ""), n);
            if (preset != CUSTOM || levels == null) levels = curve(Math.max(0, preset), centres, low, high);
            if (n > 0 && apply()) return true;
        } catch (RuntimeException | LinkageError e) { android.util.Log.w("Gust", "No equalizer", e); }
        close();
        return false;
    }

    private void close() { if (eq != null) try { eq.release(); } catch (RuntimeException gone) { /* already gone */ } eq = null; }

    private boolean apply() {
        for (int i = 0; i < levels.length; i++) eq.setBandLevel((short) i, (short) levels[i]);
        return eq.setEnabled(on) == Equalizer.SUCCESS;
    }

    /** Puts the settings in force. Android can take the equalizer away, for example when its sound system restarts. */
    private void renew() {
        save();
        try { if (eq != null && apply()) return; } catch (RuntimeException e) { android.util.Log.w("Gust", "Equalizer lost", e); }
        close();
        open();
    }

    /** A new song begins. */
    void check() { if (on) try { if (eq == null || !eq.hasControl() || !eq.getEnabled()) renew(); } catch (RuntimeException e) { renew(); } }

    void turn(boolean on) { this.on = on; renew(); }

    void choose(int which) { preset = which; on = true; levels = curve(which, centres, low, high); renew(); }

    void band(int i, int level) {
        levels[i] = Math.max(low, Math.min(high, level));
        preset = CUSTOM;
        if (!on) { on = true; renew(); return; }
        try { if (eq != null) { eq.setBandLevel((short) i, (short) levels[i]); return; } } catch (RuntimeException e) { /* below */ }
        renew();
    }

    void save() { prefs.edit().putBoolean("eq", on).putInt("eqPreset", preset).putString("eqLevels", print(levels)).apply(); }

    // ---- plain sums
    static int[] curve(int which, int[] centres, int low, int high) {
        int[] out = new int[centres.length];
        for (int i = 0; i < out.length; i++) out[i] = Math.max(low, Math.min(high, Math.round(100 * at(CURVES[which], centres[i]))));
        return out;
    }

    private static float at(float[] curve, float hz) {
        if (hz <= HZ[0]) return curve[0];
        for (int i = 1; i < HZ.length; i++) if (hz <= HZ[i]) {
            float t = (float) (Math.log(hz / HZ[i - 1]) / Math.log(HZ[i] / HZ[i - 1]));
            return curve[i - 1] + (curve[i] - curve[i - 1]) * t;
        }
        return curve[HZ.length - 1];
    }

    static String print(int[] v) { StringBuilder s = new StringBuilder(); for (int i : v) s.append(s.length() == 0 ? "" : ",").append(i); return s.toString(); }

    /** Null unless there are exactly n numbers. */
    static int[] parse(String s, int n) {
        String[] p = s.split(",");
        if (p.length != n) return null;
        int[] v = new int[n];
        try { for (int i = 0; i < n; i++) v[i] = Integer.parseInt(p[i]); } catch (NumberFormatException e) { return null; }
        return v;
    }

    static String hz(int f) { return f < 1000 ? f + " Hz" : (f % 1000 < 100 ? "" + f / 1000 : f / 1000 + "." + f % 1000 / 100) + " kHz"; }
    static String db(int level) { int d = Math.round(level / 100f); return (d > 0 ? "+" : d < 0 ? "\u2212" : "") + Math.abs(d) + " dB"; }
}
