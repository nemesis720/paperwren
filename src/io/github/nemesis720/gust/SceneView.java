package io.github.nemesis720.gust;

import android.content.Context;
import android.opengl.*;
import android.os.*;
import android.view.Choreographer;
import java.io.*;
import java.nio.*;
import javax.microedition.khronos.egl.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.opengles.GL10;

/** The living field behind both screens. It draws while music plays and stops once the wind has settled. */
final class SceneView extends GLSurfaceView implements GLSurfaceView.Renderer, Choreographer.FrameCallback {
    interface Song { void ahead(float[] out); }

    private static final int WIDTH = 810, SONG = 18;
    private static final String[] COLOURS = {"dark", "mid", "pale", "low", "high", "fog", "ink"}, WEATHER = {"rain", "motes", "sun", "moon"};
    private static final String[] AIR = {"d0", "d1", "d2", "o0", "o1", "o2", "sd"};
    private static final float FOCAL = 1.1f, PLAY_HORIZON = .5f, LIST_HORIZON = .8f;

    /** Everything one frame needs. Made on the main thread, then only read by the drawing thread. */
    private static final class Frame {
        float[][] c = new float[7][];
        float[] weather, song, air;
        float time, wind, flash, strike, page;
        boolean blank;
    }

    private final Song source;
    private final Air air;
    private volatile Frame shown;
    private Theme theme;
    private final float[][] c = new float[7][];
    private final float[] weather = new float[5], song = new float[SONG], want = new float[SONG];
    private float time, wind, flash, strike, page, nextStrike;
    private boolean running, moving, playPage;
    private long last, busyUntil;
    // drawing thread
    private volatile boolean slow;
    private long drawnAt;
    private float average = 16;
    private int w = 1, h = 1, sky, copy, grass, fog, layer, rain, quad, blades;
    private int[] first;
    private final int[] skyTo = new int[4], fogTo = new int[4];        // framebuffer, texture, width, height

    SceneView(Context context, Theme theme, Song source) {
        super(context);
        this.theme = theme; this.source = source;
        time = 40 + (float) Math.random() * 300;
        air = new Air(time);
        nextStrike = time + 14;
        snap();
        shown = frame();
        setEGLContextClientVersion(2);
        setEGLConfigChooser(new Smooth());
        setPreserveEGLContextOnPause(true);
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** calm: battery saver is on, or the person turned animations off. Then the field is a still picture. */
    void set(Theme t, boolean moving, boolean playPage, boolean calm) {
        long now = SystemClock.uptimeMillis();
        if (t != theme || playPage != this.playPage) busyUntil = Math.max(busyUntil, now + 1800);
        if (this.moving && !moving) busyUntil = Math.max(busyUntil, now + 6000);
        if (theme.still != t.still) { theme = t; snapColours(); }
        theme = t; this.moving = moving; this.playPage = playPage;
        if (calm || t.still) {
            stop();
            snap();
            wind = .35f; java.util.Arrays.fill(song, .3f);
            shown = frame();
            requestRender();
        } else if (!running && (moving || now < busyUntil)) {
            running = true;
            last = now;
            Choreographer.getInstance().postFrameCallback(this);
        } else if (!running) { shown = frame(); requestRender(); }
    }

    void stop() { running = false; Choreographer.getInstance().removeFrameCallback(this); }

    private void snapColours() { for (int i = 0; i < 7; i++) c[i] = theme.c[i].clone(); for (int i = 0; i < 5; i++) weather[i] = theme.still ? 0 : theme.weather[i]; }
    private void snap() { snapColours(); page = playPage ? 0 : 1; flash = strike = 0; }

    @Override public void doFrame(long nanos) {
        if (!running) return;
        long now = SystemClock.uptimeMillis();
        if (moving || now < busyUntil) Choreographer.getInstance().postFrameCallback(this); else running = false;
        // 60 frames a second at most; 30 in the library, or when this phone finds 60 too hard
        int gap = slow || page > .99f ? 30 : 14;
        if (running && now - last < gap) return;
        float dt = Math.min(.1f, (now - last) / 1000f);
        last = now;
        wind += ((moving ? .85f : 0) - wind) * ease(dt, moving ? 1.2f : .7f);
        source.ahead(want);
        for (int i = 0; i < SONG; i++) song[i] += (want[i] - song[i]) * ease(dt, 14);
        time += dt;
        air.step(dt, wind);
        page += ((playPage ? 0 : 1) - page) * ease(dt, 6);
        for (int i = 0; i < 7; i++) for (int k = 0; k < 3; k++) c[i][k] += (theme.c[i][k] - c[i][k]) * ease(dt, 4);
        for (int i = 0; i < 5; i++) weather[i] += (theme.weather[i] - weather[i]) * ease(dt, 4);
        // One soft strike every half minute or so. It never follows the beat, so it cannot strobe.
        if (theme.weather[4] > 0 && moving && time > nextStrike) { flash = .9f; strike = 1; nextStrike = time + 24 + (float) Math.random() * 22; }
        flash *= (float) Math.exp(-dt * 2.6f);
        strike *= (float) Math.exp(-dt * 5);
        shown = frame();
        requestRender();
    }

    private static float ease(float dt, float rate) { return 1 - (float) Math.exp(-dt * rate); }

    private Frame frame() {
        Frame f = new Frame();
        for (int i = 0; i < 7; i++) f.c[i] = c[i].clone();
        f.weather = weather.clone(); f.song = song.clone(); f.air = air.v.clone();
        f.time = time; f.wind = wind; f.flash = flash; f.strike = strike; f.page = page; f.blank = theme.still;
        return f;
    }

    @Override protected void onSizeChanged(int vw, int vh, int ow, int oh) {
        super.onSizeChanged(vw, vh, ow, oh);
        if (vw > WIDTH) getHolder().setFixedSize(WIDTH, Math.round((float) WIDTH * vh / vw));     // the screen scales it up for free
    }

    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }

    /** Asks for smoothed edges, which thin blades need badly, and settles for less where there is none. */
    private static final class Smooth implements EGLConfigChooser {
        @Override public EGLConfig chooseConfig(EGL10 egl, EGLDisplay d) {
            for (int samples : new int[] {4, 2, 0}) {
                int[] want = {EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                        EGL10.EGL_SAMPLE_BUFFERS, samples > 0 ? 1 : 0, EGL10.EGL_SAMPLES, samples, EGL10.EGL_NONE};
                EGLConfig[] got = new EGLConfig[1];
                int[] n = new int[1];
                if (egl.eglChooseConfig(d, want, got, 1, n) && n[0] > 0) return got[0];
            }
            throw new IllegalArgumentException("No OpenGL ES 2 here");
        }
    }

    // ---- drawing thread
    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        String noise = read("noise.glsl"), flat = read("quad.vert");
        sky = program(flat, noise + read("sky.frag"));
        copy = program(flat, read("copy.frag"));
        fog = program(flat, noise + read("fog.frag"));
        layer = program(flat, read("layer.frag"));
        rain = program(flat, noise + read("weather.frag"));
        grass = program(noise + read("grass.vert"), read("grass.frag"));
        quad = buffer(new float[] {-1, -1, 3, -1, -1, 3});
        Field f = new Field(FOCAL);
        blades = buffer(f.data);
        first = f.first;
        skyTo[0] = fogTo[0] = 0;
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
    }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) {
        this.w = w; this.h = h;
        target(skyTo, w / 2, h / 2);
        target(fogTo, w / 4, h / 4);
    }

    @Override public void onDrawFrame(GL10 gl) {
        Frame f = shown;
        long now = System.nanoTime();
        float ms = (now - drawnAt) / 1e6f;
        drawnAt = now;
        if (!slow && f.page < .5f && ms < 120) { average += (ms - average) * .02f; if (average > 23) slow = true; }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, w, h);
        GLES20.glClearColor(f.c[6][0], f.c[6][1], f.c[6][2], 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        if (f.blank) return;
        GLES20.glDisable(GLES20.GL_BLEND);
        into(skyTo); full(sky, f, skyTo[2], skyTo[3]);
        into(fogTo); full(fog, f, fogTo[2], fogTo[3]);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, w, h);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, skyTo[1]);
        full(copy, f, w, h);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fogTo[1]);
        for (int part = 0; part < 4; part++) {                   // far grass, fog, nearer grass, fog...
            GLES20.glDisable(GLES20.GL_BLEND);
            use(grass, f, w, h);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, blades);
            int a = GLES20.glGetAttribLocation(grass, "a"), b = GLES20.glGetAttribLocation(grass, "b");
            GLES20.glEnableVertexAttribArray(a); GLES20.glEnableVertexAttribArray(b);
            GLES20.glVertexAttribPointer(a, 4, GLES20.GL_FLOAT, false, 24, 0);
            GLES20.glVertexAttribPointer(b, 2, GLES20.GL_FLOAT, false, 24, 16);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, first[part], first[part + 1] - first[part]);
            GLES20.glDisableVertexAttribArray(a); GLES20.glDisableVertexAttribArray(b);
            GLES20.glEnable(GLES20.GL_BLEND);
            if (part == 3) break;
            GLES20.glUseProgram(layer);
            GLES20.glUniform3f(at(layer, "pick"), part == 0 ? 1 : 0, part == 1 ? 1 : 0, part == 2 ? 1 : 0);
            full(layer, f, w, h);
        }
        full(rain, f, w, h);
    }

    private void full(int p, Frame f, int w, int h) {
        use(p, f, w, h);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quad);
        int l = GLES20.glGetAttribLocation(p, "p");
        GLES20.glEnableVertexAttribArray(l);
        GLES20.glVertexAttribPointer(l, 2, GLES20.GL_FLOAT, false, 0, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 3);
        GLES20.glDisableVertexAttribArray(l);
    }

    private void use(int p, Frame f, int w, int h) {
        GLES20.glUseProgram(p);
        GLES20.glUniform2f(at(p, "res"), w, h);
        GLES20.glUniform1f(at(p, "hor"), PLAY_HORIZON + (LIST_HORIZON - PLAY_HORIZON) * f.page);
        GLES20.glUniform1f(at(p, "foc"), FOCAL);
        GLES20.glUniform1f(at(p, "time"), f.time); GLES20.glUniform1f(at(p, "wind"), f.wind);
        GLES20.glUniform1f(at(p, "flash"), f.flash); GLES20.glUniform1f(at(p, "strike"), f.strike);
        GLES20.glUniform1f(at(p, "page"), f.page);
        for (int i = 0; i < WEATHER.length; i++) GLES20.glUniform1f(at(p, WEATHER[i]), f.weather[i]);
        for (int i = 0; i < COLOURS.length; i++) GLES20.glUniform3fv(at(p, COLOURS[i]), 1, f.c[i], 0);
        for (int i = 0; i < AIR.length; i++) GLES20.glUniform2f(at(p, AIR[i]), f.air[2 * i], f.air[2 * i + 1]);
        GLES20.glUniform1fv(at(p, "song"), SONG, f.song, 0);
    }

    private static int at(int p, String name) { return GLES20.glGetUniformLocation(p, name); }     // -1 when unused, which GL ignores

    private static void into(int[] t) { GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t[0]); GLES20.glViewport(0, 0, t[2], t[3]); }

    private static void target(int[] t, int w, int h) {
        if (t[0] != 0) { GLES20.glDeleteFramebuffers(1, t, 0); GLES20.glDeleteTextures(1, t, 1); }
        t[2] = Math.max(1, w); t[3] = Math.max(1, h);
        GLES20.glGenFramebuffers(1, t, 0); GLES20.glGenTextures(1, t, 1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[1]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, t[2], t[3], 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t[1], 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
    }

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
