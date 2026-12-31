package io.github.nemesis720.gust;

import java.util.Random;

/** Play order. Knows nothing about Android, so it can be tested on its own. */
final class Queue {
    static final int OFF = 0, ALL = 1, ONE = 2;
    private int[] order = new int[0];
    private int pos;
    private final Random random;
    boolean shuffle;
    int repeat = OFF;

    Queue(Random random) { this.random = random; }

    int size() { return order.length; }
    int current() { return order.length == 0 ? -1 : order[pos]; }

    void start(int n, int first) {
        order = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        pos = n == 0 ? 0 : Math.max(0, Math.min(first, n - 1));
        if (shuffle) mix();
    }

    void setShuffle(boolean on) {
        int now = current();
        shuffle = on;
        if (now < 0) return;
        for (int i = 0; i < order.length; i++) order[i] = i;
        pos = now;
        if (on) mix();
    }

    /** Current track first, the rest in random order. */
    private void mix() {
        if (order.length == 0) return;
        swap(0, pos);
        pos = 0;
        for (int i = order.length - 1; i > 1; i--) swap(i, 1 + random.nextInt(i));
    }

    private void swap(int a, int b) { int t = order[a]; order[a] = order[b]; order[b] = t; }

    /** Next track, or -1 at the end. A tap on Next always moves on, even with repeat-one. */
    int next(boolean byUser) {
        if (order.length == 0) return -1;
        if (repeat == ONE && !byUser) return current();
        if (pos + 1 < order.length) return order[++pos];
        if (repeat == OFF && !byUser) return -1;
        if (shuffle && order.length > 2) {
            int last = current();
            for (int i = order.length - 1; i > 0; i--) swap(i, random.nextInt(i + 1));
            if (order[0] == last) swap(0, order.length - 1);
        }
        pos = 0;
        return current();
    }

    int previous() {
        if (order.length == 0) return -1;
        pos = pos > 0 ? pos - 1 : order.length - 1;
        return current();
    }
}
