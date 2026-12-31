package io.github.nemesis720.gust;

/** One look for everything: the scene, the screens, menus and the notification. */
final class Theme {
    final String name;
    final int style;                                  // Android style for cursors, ripples and scroll bars
    final int ink, panel, text, soft, accent;         // background, raised surfaces, main and quiet text, highlights
    final boolean still;
    /** rain, motes, sun, moon, lightning */
    final float[] weather;
    /** dark, mid, pale sky; low, high grass; fog; ink */
    final float[][] c;

    private Theme(String name, int style, int[] ui, float[] weather, int... scene) {
        this.name = name; this.style = style; this.weather = weather;
        ink = 0xFF000000 | ui[0]; panel = 0xFF000000 | ui[1]; text = 0xFF000000 | ui[2]; soft = 0xFF000000 | ui[3]; accent = 0xFF000000 | ui[4];
        still = weather == null;
        c = new float[7][];
        for (int i = 0; i < 7; i++) c[i] = rgb(i < scene.length ? scene[i] : ink);
    }

    static float[] rgb(int v) { return new float[] {(v >> 16 & 255) / 255f, (v >> 8 & 255) / 255f, (v & 255) / 255f}; }

    static final Theme[] ALL = {
        new Theme("Storm", R.style.Storm, new int[] {0x0E1615, 0x1C2826, 0xF1EBD8, 0xB3BEB4, 0xC7D08F}, new float[] {1, 0, 0, 0, 1},
                0x151B1D, 0x566365, 0xBAC4B2, 0x18240F, 0xA3AB6C, 0x929E90),
        new Theme("Evening", R.style.Evening, new int[] {0x1D1418, 0x33232A, 0xFFEBD6, 0xD3B4A8, 0xF5B971}, new float[] {0, .9f, 1, 0, 0},
                0x3B3F5E, 0xA1717C, 0xF6C08D, 0x2B2714, 0xD9A650, 0xD99F86),
        new Theme("Night", R.style.Night, new int[] {0x070D18, 0x14202F, 0xE4ECF4, 0x9DB0C4, 0x9CC7EA}, new float[] {0, 1, 0, 1, 0},
                0x060B17, 0x1C2A42, 0x506A85, 0x08131A, 0x537F8C, 0x2F475E),
        new Theme("Plain", R.style.Plain, new int[] {0x111111, 0x222222, 0xF2F2F2, 0xB0B0B0, 0xF2F2F2}, null),
    };

    static Theme saved(android.content.Context c) { return ALL[Math.max(0, Math.min(c.getSharedPreferences("gust", 0).getInt("theme", 0), ALL.length - 1))]; }

    static int fade(int colour, float alpha) { return colour & 0xFFFFFF | Math.round(255 * alpha) << 24; }
}
