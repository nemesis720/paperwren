package io.github.nemesis720.gust;

/** Turns raw audio samples into one loudness value (0-1) per 50 ms. */
final class Loudness {
    static final int STEP_MS = 50;
    private float[] steps = new float[4096];
    private int count, inStep;
    private double sum;
    private final int perStep;

    Loudness(int sampleRate, int channels) { perStep = Math.max(1, sampleRate * Math.max(1, channels) * STEP_MS / 1000); }

    void add(java.nio.ShortBuffer s) {
        while (s.hasRemaining()) {
            float v = s.get() / 32768f;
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
        float[] out = java.util.Arrays.copyOf(steps, count);
        if (count == 0) return out;
        float[] sorted = out.clone();
        java.util.Arrays.sort(sorted);
        float top = Math.max(.01f, sorted[(int) ((count - 1) * .97f)]);
        for (int i = 0; i < count; i++) out[i] = Math.min(1, out[i] / top);
        return out;
    }
}
