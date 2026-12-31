package io.github.nemesis720.gust;

/** Three winds with their own headings, which turn slowly, and the heading of the waves the song makes. */
final class Air {
    private static final float[] HEADING = {.35f, 2.75f, -1.75f}, SWING = {.9f, .8f, 1.1f}, RATE = {.071f, .093f, .127f}, SPEED = {.30f, .42f, .80f};
    /** d0 d1 d2 o0 o1 o2 sd, two numbers each. x is right, y is away from the viewer. */
    final float[] v = new float[14];
    private double t;

    Air(double start) { t = start; step(0, 0); }

    void step(float dt, float wind) {
        t += dt;
        for (int i = 0; i < 3; i++) {
            double a = HEADING[i] + SWING[i] * Math.sin(t * RATE[i] + i * 2.1);
            v[2 * i] = (float) Math.cos(a); v[2 * i + 1] = (float) Math.sin(a);
            float go = dt * SPEED[i] * (.35f + 1.15f * wind);
            for (int k = 0; k < 2; k++) v[6 + 2 * i + k] = wrap(v[6 + 2 * i + k] + go * v[2 * i + k]);
        }
        double s = -1.0 + 2.2 * Math.sin(t * .083);
        v[12] = (float) Math.cos(s); v[13] = (float) Math.sin(s);
    }

    /** Keeps numbers small enough to stay precise. Hours apart, so the one-frame change goes unseen. */
    private static float wrap(float x) { return x > 4000 ? x - 8000 : x < -4000 ? x + 8000 : x; }
}
