package io.github.nemesis720.gust;

/** Turns raw audio samples into one loudness value (0-1) per 50 ms. */
final class Loudness {
    static final int STEP_MS = 50;
    private float[] steps = new float[4096];
    private int count, inStep;
    private double sum;
    private final int perStep;

    Loudness(int sampleRate, int channels) { perStep = Math.max(1, sampleRate * Math.max(1, channels) * STEP_MS / 1000); }

    /** Sample formats, numbered as Android does. */
    static final int PCM16 = 2, PCM8 = 3, FLOAT = 4, PCM24 = 21, PCM32 = 22;

    static boolean knows(int format) { return format == PCM16 || format == PCM8 || format == FLOAT || format == PCM24 || format == PCM32; }

    void add(java.nio.ByteBuffer b, int format) {
        int size = format == PCM8 ? 1 : format == PCM16 ? 2 : format == PCM24 ? 3 : 4;
        while (b.remaining() >= size) {
            float v;
            if (format == PCM16) v = b.getShort() / 32768f;
            else if (format == FLOAT) v = b.getFloat();
            else if (format == PCM32) v = b.getInt() / 2147483648f;
            else if (format == PCM8) v = ((b.get() & 255) - 128) / 128f;
            else { int low = b.get() & 255, mid = b.get() & 255; v = (b.get() << 16 | mid << 8 | low) / 8388608f; }
            sum += v * v;
            if (++inStep == perStep) flush();
        }
    }

    private void flush() {
        if (count == steps.length) steps = java.util.Arrays.copyOf(steps, count * 2);
        steps[count++] = (float) Math.sqrt(sum / inStep);
        sum = 0; inStep = 0;
    }

    /** Scaled so the loud parts of a quiet recording still move the grass. */
    float[] finish() {
        if (inStep > 0) flush();
        return soFar(count);
    }

    /** What is known up to now, with silence for the rest of the expected length. */
    float[] soFar(int length) {
        float[] out = java.util.Arrays.copyOf(steps, Math.max(length, count));
        java.util.Arrays.fill(out, count, out.length, 0);
        if (count == 0) return out;
        float[] sorted = java.util.Arrays.copyOf(steps, count);
        java.util.Arrays.sort(sorted);
        float top = Math.max(.01f, sorted[(int) ((count - 1) * .97f)]);
        for (int i = 0; i < count; i++) out[i] = Math.min(1, out[i] / top);
        return out;
    }

    /** Loudness as wind: each moment compared with the seconds around it, so even a dense song moves in waves. */
    static float[] sway(float[] steps) {
        int n = steps.length, near = 200 / STEP_MS, far = 4000 / STEP_MS;
        double[] sum = new double[n + 1];
        for (int i = 0; i < n; i++) sum[i + 1] = sum[i] + steps[i];
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            float a = mean(sum, i - near, i + near + 1), b = mean(sum, i - far, i + far + 1);
            out[i] = Math.max(0, Math.min(1, .15f + .45f * b + 2.4f * (a - b)));
        }
        return out;
    }

    private static float mean(double[] sum, int from, int to) {
        from = Math.max(0, from); to = Math.min(sum.length - 1, to);
        return (float) ((sum[to] - sum[from]) / Math.max(1, to - from));
    }

    /** The value at a time in milliseconds, blended between steps. Silent outside the song. */
    static float at(float[] steps, float ms) {
        float x = ms / STEP_MS;
        int i = (int) Math.floor(x);
        if (i < 0 || i + 1 >= steps.length) return 0;
        return steps[i] + (steps[i + 1] - steps[i]) * (x - i);
    }
}
