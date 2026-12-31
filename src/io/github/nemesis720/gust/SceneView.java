package io.github.nemesis720.gust;

import android.content.Context;
import android.opengl.*;
import android.os.*;
import java.io.*;
import java.nio.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** The living field. Draws about 30 frames a second while music plays and nothing at all once the wind has settled. */
final class SceneView extends GLSurfaceView implements GLSurfaceView.Renderer {
    interface Wind { float now(); }                     // 0 (still) to 1 (storm)

    private static final int FRAME_MS = 33, WIDTH = 720;
    private static final String[] COLOURS = {"dark", "mid", "pale", "low", "high", "fog"};
    private static final float HORIZON = .5f, FOCAL = 1.1f;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Wind source;
    private volatile Theme theme;
    private volatile float wind, travel, time, flash;
    private boolean running, moving, still;
    private long last, settleUntil;
    private float nextFlash = 18;
    private int w = 1, h = 1, sky, grass, mist, quad, field, count;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = SystemClock.uptimeMillis();
            float dt = Math.min(.1f, (now - last) / 1000f);
            last = now;
            float target = moving ? .12f + .88f * source.now() : 0;
            wind += (target - wind) * (1 - (float) Math.exp(-dt * (target > wind ? 2.2f : .9f)));
            time += dt; travel += dt * (.35f + 1.9f * wind);
            // One soft glow every half minute or so. Never tied to the beat, so it cannot strobe.
            if (theme.lightning && moving && time > nextFlash) { flash = 1; nextFlash = time + 24 + (float) Math.random() * 20; }
            flash *= (float) Math.exp(-dt * 2.4f);
            requestRender();
            if (moving || now < settleUntil) handler.postDelayed(this, FRAME_MS); else running = false;
        }
    };

    SceneView(Context c, Theme theme, Wind source) {
        super(c);
        this.theme = theme; this.source = source;
        time = 40 + (float) Math.random() * 200; travel = time; nextFlash += time;
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8, 8, 8, 0, 0, 0);
        setPreserveEGLContextOnPause(true);
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Playing and on screen. "still" is for people who turned animations off. */
    void set(Theme theme, boolean moving, boolean still) {
        this.theme = theme; this.still = still;
        if (this.moving && !moving) settleUntil = SystemClock.uptimeMillis() + 5000;
        this.moving = moving;
        if (still) { stop(); wind = .4f; flash = 0; }
        else if (moving && !running) { running = true; last = SystemClock.uptimeMillis(); handler.post(tick); }
        requestRender();
    }

    void stop() { running = false; handler.removeCallbacks(tick); }

    @Override protected void onSizeChanged(int vw, int vh, int ow, int oh) {
        super.onSizeChanged(vw, vh, ow, oh);
        if (vw > WIDTH) getHolder().setFixedSize(WIDTH, Math.round((float) WIDTH * vh / vw));     // the screen scales it up for free
    }

    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }

    // ---- drawing thread
    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        String noise = read("noise.glsl");
        sky = program(read("quad.vert"), noise + read("sky.frag"));
        grass = program(noise + read("grass.vert"), read("grass.frag"));
        mist = program(read("quad.vert"), noise + read("mist.frag"));
        quad = buffer(new float[] {-1, -1, 3, -1, -1, 3});
        float[] blades = Field.build(FOCAL);
        count = blades.length / Field.FLOATS;
        field = buffer(blades);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
    }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) { this.w = w; this.h = h; GLES20.glViewport(0, 0, w, h); }

    @Override public void onDrawFrame(GL10 gl) {
        Theme t = theme;
        GLES20.glClearColor(t.c[0][0], t.c[0][1], t.c[0][2], 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        if (t.still) return;
        GLES20.glDisable(GLES20.GL_BLEND);
        full(sky, t);
        use(grass, t);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, field);
        int a = GLES20.glGetAttribLocation(grass, "a"), b = GLES20.glGetAttribLocation(grass, "b");
        GLES20.glEnableVertexAttribArray(a); GLES20.glEnableVertexAttribArray(b);
        GLES20.glVertexAttribPointer(a, 4, GLES20.GL_FLOAT, false, 24, 0);
        GLES20.glVertexAttribPointer(b, 2, GLES20.GL_FLOAT, false, 24, 16);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count);
        GLES20.glDisableVertexAttribArray(a); GLES20.glDisableVertexAttribArray(b);
        GLES20.glEnable(GLES20.GL_BLEND);
        full(mist, t);
    }

    private void full(int p, Theme t) {
        use(p, t);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quad);
        int l = GLES20.glGetAttribLocation(p, "p");
        GLES20.glEnableVertexAttribArray(l);
        GLES20.glVertexAttribPointer(l, 2, GLES20.GL_FLOAT, false, 0, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3);
        GLES20.glDisableVertexAttribArray(l);
    }

    private void use(int p, Theme t) {
        GLES20.glUseProgram(p);
        GLES20.glUniform2f(at(p, "res"), w, h);
        GLES20.glUniform1f(at(p, "hor"), HORIZON); GLES20.glUniform1f(at(p, "foc"), FOCAL);
        GLES20.glUniform1f(at(p, "time"), time); GLES20.glUniform1f(at(p, "travel"), travel);
        GLES20.glUniform1f(at(p, "wind"), wind); GLES20.glUniform1f(at(p, "flash"), flash);
        GLES20.glUniform1f(at(p, "rain"), t.rain);
        for (int i = 0; i < COLOURS.length; i++) GLES20.glUniform3fv(at(p, COLOURS[i]), 1, t.c[i], 0);
    }

    private static int at(int p, String name) { return GLES20.glGetUniformLocation(p, name); }     // -1 when unused, which GL ignores

    private static int buffer(float[] v) {
        FloatBuffer b = ByteBuffer.allocateDirect(v.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        b.put(v).position(0);
        int[] id = new int[1];
        GLES20.glGenBuffers(1, id, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, v.length * 4, b, GLES20.GL_STATIC_DRAW);
        return id[0];
    }

    private static int program(String vert, String frag) {
        int p = GLES20.glCreateProgram();
        String[] src = {vert, frag};
        int[] ok = new int[1];
        for (int i = 0; i < 2; i++) {
            int s = GLES20.glCreateShader(i == 0 ? GLES20.GL_VERTEX_SHADER : GLES20.GL_FRAGMENT_SHADER);
            GLES20.glShaderSource(s, src[i]); GLES20.glCompileShader(s);
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
            if (ok[0] == 0) android.util.Log.e("Gust", "Shader: " + GLES20.glGetShaderInfoLog(s));     // plain colour instead of a crash
            GLES20.glAttachShader(p, s);
        }
        GLES20.glLinkProgram(p);
        return p;
    }

    private String read(String name) {
        try {
            InputStream in = getContext().getAssets().open(name);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            in.close();
            return o.toString("UTF-8");
        } catch (IOException e) { throw new IllegalStateException(e); }
    }
}
