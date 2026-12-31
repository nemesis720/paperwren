package io.github.nemesis720.gust;

import java.util.Random;

/** The grass blades, far to near, so near blades paint over the rest. Far blades use fewer points. */
final class Field {
    static final int FLOATS = 6;
    /** Fog lies between these depths, so the grass is drawn in four parts. */
    static final float[] PARTS = {19, 6.5f, 2.2f};
    private static final float NEAR = 1.3f, FAR = 58;

    final float[] data;
    /** first[i] is where part i starts; first[4] is the end. */
    final int[] first = new int[5];

    private static float[][] shape(float... level) {
        int n = level.length - 1, k = 0;
        float[][] s = new float[(n - 1) * 6 + 3][];
        for (int i = 0; i < n - 1; i++) {
            float a = level[i], b = level[i + 1];
            for (float[] v : new float[][] {{-1, a}, {1, a}, {-1, b}, {-1, b}, {1, a}, {1, b}}) s[k++] = v;
        }
        s[k++] = new float[] {-1, level[n - 1]}; s[k++] = new float[] {1, level[n - 1]}; s[k] = new float[] {0, 1};
        return s;
    }
    private static final float[][] CLOSE = shape(0, .36f, .70f, 1), MIDDLE = shape(0, .55f, 1), DISTANT = shape(.1f, 1);

    Field(float focal) {
        Random r = new Random(7);
        int rows = 210, k = 0, part = 0;
        float[] v = new float[rows * 170 * 15 * FLOATS];
        for (int i = rows - 1; i >= 0; i--) {
            float row = (float) (NEAR * Math.pow(FAR / NEAR, (i + .5) / rows));
            while (part < 3 && row < PARTS[part]) first[++part] = k / FLOATS;
            float[][] shape = row > 15 ? DISTANT : row > 5 ? MIDDLE : CLOSE;
            int across = row > 15 ? 165 : row > 5 ? 145 : row > 2 ? 125 : 105;
            for (int j = 0; j < across; j++) {
                float z = row * (1 + (r.nextFloat() - .5f) * .03f);
                float wide = row < 2.2f ? 1.9f : 1.45f;                      // near blades can lean in from outside
                float x = ((j + r.nextFloat()) / across - .5f) * wide * z / focal;
                float rand = r.nextFloat();
float tall = height(x, z, r);
                for (float[] s : shape) { v[k++] = x; v[k++] = z; v[k++] = rand; v[k++] = tall; v[k++] = s[0]; v[k++] = s[1]; }
            }
        }
        while (part < 4) first[++part] = k / FLOATS;
        data = java.util.Arrays.copyOf(v, k);
    }

    /** Clumps of taller and shorter grass, with undergrowth between them and a few long strands standing clear. */
    static float height(float x, float z, Random r) {
        float clump = .55f * patch(x * .9f, z * .7f) + .45f * patch(x * 2.6f + 9, z * 2.1f + 4);
        float kind = r.nextFloat(), any = r.nextFloat();
        if (kind < .34f) return .22f + .34f * any;                                    // undergrowth
        if (kind > .955f) return 1.12f + .42f * any;                                  // long strands
        return (.46f + .34f * any + .14f * r.nextFloat()) * (.62f + .85f * clump);
    }

    /** Smooth noise from 0 to 1. */
    private static float patch(float x, float y) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y);
        float a = x - i, b = y - j;
        a = a * a * (3 - 2 * a); b = b * b * (3 - 2 * b);
        return (corner(i, j) * (1 - a) + corner(i + 1, j) * a) * (1 - b) + (corner(i, j + 1) * (1 - a) + corner(i + 1, j + 1) * a) * b;
    }
    private static float corner(int i, int j) {
        int h = i * 374761393 + j * 668265263;
        h = (h ^ h >>> 13) * 1274126177;
        return ((h ^ h >>> 16) & 0xFFFF) / 65535f;
    }
}
