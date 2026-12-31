package io.github.nemesis720.gust;

/** Colours of the living background. Shared look for every app in the suite. */
final class Theme {
    static final int INK = 0xFF0D1417, PANEL = 0xFF172024, CREAM = 0xFFF3E9D2, SOFT = 0xFFB4BBB3, LINE = 0xFF27322F;

    final String name;
    final int accent;
    final float rain;
    final boolean lightning, still;
    /** dark, mid, pale sky; low, high grass; fog */
    final float[][] c;

    private Theme(String name, int accent, float rain, boolean lightning, boolean still, int... rgb) {
        this.name = name; this.accent = accent; this.rain = rain; this.lightning = lightning; this.still = still;
        c = new float[rgb.length][];
        for (int i = 0; i < rgb.length; i++)
            c[i] = new float[] {(rgb[i] >> 16 & 255) / 255f, (rgb[i] >> 8 & 255) / 255f, (rgb[i] & 255) / 255f};
    }

    static final Theme[] ALL = {
        new Theme("Storm", 0xFFC9CF9A, 1, true, false, 0x161B1D, 0x546060, 0xB2BBA8, 0x212D1D, 0x9EA470, 0x96A08F),
        new Theme("Evening", 0xFFF0C987, 0, false, false, 0x3A4560, 0x9A7F86, 0xF2C79A, 0x2C3320, 0xD6B870, 0xD9B391),
        new Theme("Night", 0xFFA9C4DE, 0, false, false, 0x070C16, 0x1D2A3D, 0x4A6178, 0x0C161B, 0x587283, 0x31465A),
        new Theme("Plain", 0xFFC9CF9A, 0, false, true, 0x0D1417, 0x0D1417, 0x0D1417, 0x0D1417, 0x0D1417, 0x0D1417),
    };
}
