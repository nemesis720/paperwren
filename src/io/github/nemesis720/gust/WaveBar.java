package io.github.nemesis720.gust;

import android.content.Context;
import android.graphics.*;
import android.widget.SeekBar;

/** A seek bar drawn as the song's own loudness. A plain line until that is known. */
final class WaveBar extends SeekBar {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private float[] loud;
    private float[] bars;
    int accent = 0xFFFFFFFF, rest = 0x55FFFFFF;

    WaveBar(Context c) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        setPadding((int) (4 * dp), 0, (int) (4 * dp), 0);
        setBackground(null); setThumb(null); setProgressDrawable(null);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void setLoudness(float[] l) { loud = l; bars = null; invalidate(); }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); bars = null; }

    /** The loudest moment inside each bar's share of the song. */
    static float[] squeeze(float[] loud, int n) {
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            int from = (int) ((long) i * loud.length / n), to = Math.max(from + 1, (int) ((long) (i + 1) * loud.length / n));
            float sum = 0;
            for (int k = from; k < to && k < loud.length; k++) sum += loud[k];
            out[i] = sum / (to - from);
        }
        return out;
    }

    @Override protected synchronized void onDraw(Canvas c) {
        float left = getPaddingLeft(), width = getWidth() - left - getPaddingRight(), mid = getHeight() / 2f;
        float at = getMax() == 0 ? 0 : (float) getProgress() / getMax();
        if (loud == null || loud.length < 2) {
            paint.setStrokeWidth(3 * dp);
            paint.setColor(rest); c.drawLine(left, mid, left + width, mid, paint);
            paint.setColor(accent); if (at > 0) c.drawLine(left, mid, left + width * at, mid, paint);
            c.drawCircle(left + width * at, mid, 6 * dp, paint);
            return;
        }
        if (bars == null) bars = squeeze(loud, Math.max(10, (int) (width / (5 * dp))));
        paint.setStrokeWidth(2.4f * dp);
        for (int i = 0; i < bars.length; i++) {
            float x = left + width * (i + .5f) / bars.length, tall = (1.2f + 17 * bars[i]) * dp;
            paint.setColor((i + .5f) / bars.length <= at ? accent : rest);
            c.drawLine(x, mid - tall, x, mid + tall, paint);
        }
        paint.setColor(accent);
        c.drawCircle(left + width * at, mid, 5 * dp, paint);
    }
}
