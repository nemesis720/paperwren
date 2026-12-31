package io.github.nemesis720.gust;

import java.util.Random;

/** The grass blades: far rows first, so near blades paint over them. */
final class Field {
    static final int ROWS = 110, PER_ROW = 76, FLOATS = 6, VERTS = 9;
    private static final float[][] SHAPE = {{-1, 0}, {1, 0}, {-1, .5f}, {-1, .5f}, {1, 0}, {1, .5f}, {-1, .5f}, {1, .5f}, {0, 1}};

    static float[] build(float focal) {
        Random r = new Random(7);
        float[] v = new float[ROWS * PER_ROW * VERTS * FLOATS];
        int k = 0;
        for (int i = ROWS - 1; i >= 0; i--) {
            for (int j = 0; j < PER_ROW; j++) {
                float z = (float) (.75 * Math.pow(75, (i + r.nextFloat()) / ROWS));
                float x = ((j + r.nextFloat()) / PER_ROW - .5f) * 1.7f * z / focal - (z < 4 ? .3f : 0);
                float rand = r.nextFloat(), tall = .72f + .5f * r.nextFloat();
                for (float[] s : SHAPE) {
                    v[k++] = x; v[k++] = z; v[k++] = rand; v[k++] = tall; v[k++] = s[0]; v[k++] = s[1];
                }
            }
        }
        return v;
    }
}
