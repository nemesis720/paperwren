package io.github.nemesis720.gust;

import android.content.*;
import android.graphics.Bitmap;
import android.media.*;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.*;
import java.util.*;

/** Plays the queue. One per process, used from the main thread. */
final class Player implements AudioManager.OnAudioFocusChangeListener, MediaPlayer.OnPreparedListener,
        MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener {
    interface Listener { void playerChanged(); void playerFailed(String title); }

    private static Player instance;
    static Player get(Context c) {
        if (instance == null) instance = new Player(c.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final AudioManager audio;
    private final SharedPreferences prefs;
    final MediaSession session;
    final Sound sound;
    private final int output;
    Bitmap art;                  // of the current song, for the notification and lock screen
    private String artFor, told;
    final Queue queue = new Queue(new Random());
    private List<Track> list = new ArrayList<Track>();
    private MediaPlayer media;
    private boolean ready, wanted, resumeAfterFocus, focused, noisyOn;
    private int startAt, failures;
    private String held;
    Listener listener;           // the screen
    Runnable service;            // the notification

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }       // headphones unplugged
    };

    private Player(Context c) {
        context = c;
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        prefs = c.getSharedPreferences("gust", 0);
        output = audio.generateAudioSessionId();             // one for all songs, so the equalizer stays
        sound = new Sound(prefs, output);
        queue.shuffle = prefs.getBoolean("shuffle", false);
        queue.repeat = prefs.getInt("repeat", Queue.OFF);
        session = new MediaSession(c, "Gust");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { play(); }
            @Override public void onPause() { pause(); }
            @Override public void onStop() { pause(); }
            @Override public void onSkipToNext() { next(); }
            @Override public void onSkipToPrevious() { previous(); }
            @Override public void onSeekTo(long ms) { seek((int) ms); }
        });
        restore();
    }

    // ---- what is playing
    Track track() { int i = queue.current(); return i < 0 || i >= list.size() ? null : list.get(i); }
    boolean playing() { return wanted; }
    int position() { try { return ready ? media.getCurrentPosition() : startAt; } catch (IllegalStateException e) { return 0; } }
    int duration() {
        try { if (ready && media.getDuration() > 0) return media.getDuration(); } catch (IllegalStateException e) { /* use the tag */ }
        return track() == null ? 0 : track().ms;
    }

    /** The library changed: show the new names of the songs in the queue. */
    void relabel(List<Track> all, Map<String, String> moves) {
        Map<String, Track> now = new HashMap<String, Track>();
        for (Track t : all) now.put(t.id, t);
        boolean any = false;
        for (int i = 0; i < list.size(); i++) { String id = list.get(i).id; Track t = now.get(id); if (t == null) t = now.get(moves.get(id)); if (t != null && t != list.get(i)) { list.set(i, t); any = true; } }
        if (any) changed();
    }

    /** Lets go of a file while it is being changed, then carries on from the same place. */
    void hold(String uri) {
        held = uri;
        if (track() == null || !track().uri.equals(uri) || media == null) return;
        int at = position();
        close();
        startAt = at;
    }
    void unhold() {
        String was = held;
        held = null;
        if (media == null && wanted && track() != null && track().uri.equals(was)) open(true, startAt);
    }

    // ---- controls
    void play(List<Track> tracks, int index) {
        list = new ArrayList<Track>(tracks);
        queue.start(list.size(), index);
        failures = 0;
        open(true, 0);
    }

    void toggle() { if (wanted) pause(); else play(); }

    void play() {
        if (track() == null) return;
        if (media == null) { open(true, startAt); return; }
        wanted = true;
        if (ready) begin();
        changed();
    }

    void pause() {
        resumeAfterFocus = false;
        halt();
        if (focused) { audio.abandonAudioFocus(this); focused = false; }
    }

    private void halt() {
        wanted = false;
        if (ready && media.isPlaying()) media.pause();
        listenForUnplug(false);
        save();
        changed();
    }

    void next() { failures = 0; if (queue.next(true) >= 0) open(wanted, 0); }

    void previous() {
        if (position() > 3000) { seek(0); return; }
        failures = 0;
        if (queue.previous() >= 0) open(wanted, 0);
    }

    void seek(int ms) {
        ms = Math.max(0, ms);
        if (ready) media.seekTo(ms); else startAt = ms;
        changed();
    }

    void setShuffle(boolean on) { queue.setShuffle(on); prefs.edit().putBoolean("shuffle", on).apply(); changed(); }
    void setRepeat(int mode) { queue.repeat = mode; prefs.edit().putInt("repeat", mode).apply(); changed(); }

    // ---- MediaPlayer
    private void open(boolean start, int at) {
        close();
        wanted = start;
        startAt = at;
        Track t = track();
        if (t == null) { wanted = false; changed(); return; }
        if (t.uri.equals(held)) { changed(); return; }       // unhold() opens it
        media = new MediaPlayer();
        if (output > 0) media.setAudioSessionId(output);
        media.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        media.setOnPreparedListener(this);
        media.setOnCompletionListener(this);
        media.setOnErrorListener(this);
        try {
            media.setDataSource(context, Uri.parse(t.uri));
            media.prepareAsync();
        } catch (Exception e) { failed(); return; }
        changed();
    }

    private void close() {
        ready = false;
        if (media != null) { media.setOnCompletionListener(null); media.setOnErrorListener(null); media.setOnPreparedListener(null); media.release(); media = null; }
    }

    @Override public void onPrepared(MediaPlayer p) {
        if (p != media) return;
        ready = true;
        if (startAt > 0) p.seekTo(startAt);
        startAt = 0;
        if (wanted) begin();
        save();
        changed();
    }

    private void begin() {
        PlayerService.start(context);         // before asking for focus: Android 15 wants the service running first
        if (!focused) focused = audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (!focused) { halt(); return; }     // for example during a phone call
        sound.check();
        media.start();
        listenForUnplug(true);
    }

    @Override public void onCompletion(MediaPlayer p) {
        if (p != media) return;
        failures = 0;
        if (queue.next(false) >= 0) open(true, 0);
        else { queue.next(true); open(false, 0); pause(); }       // back to the start of the list, stopped
    }

    @Override public boolean onError(MediaPlayer p, int what, int extra) { if (p == media) failed(); return true; }

    private void failed() {
        Track t = track();
        boolean go = wanted;
        close();
        startAt = 0;
        if (t != null && listener != null) listener.playerFailed(t.title);
        if (go && ++failures < Math.min(5, queue.size()) && queue.next(true) >= 0) { open(true, 0); return; }
        pause();
    }

    // ---- sharing the speaker with other apps
    @Override public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (ready) media.setVolume(1, 1);
            if (resumeAfterFocus) { resumeAfterFocus = false; play(); }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
            focused = false;
            pause();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            boolean was = wanted;
            halt();
            resumeAfterFocus = was;
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && ready) media.setVolume(.25f, .25f);
    }

    private void listenForUnplug(boolean on) {
        if (on == noisyOn) return;
        noisyOn = on;
        if (on) context.registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        else context.unregisterReceiver(noisy);
    }

    // ---- telling everyone
    void changed() {
        Track t = track();
        picture(t);
        String says = t == null ? null : t.uri + "\n" + t.title + "\n" + t.artist + "\n" + t.album + "\n" + duration() + "\n" + (art == null ? "" : artFor);
        if (t != null && !says.equals(told)) session.setMetadata(new MediaMetadata.Builder().putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                .putString(MediaMetadata.METADATA_KEY_TITLE, t.title).putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album).putLong(MediaMetadata.METADATA_KEY_DURATION, duration()).build());
        told = says;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SEEK_TO
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(wanted ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position(), wanted && ready ? 1 : 0).build());
        session.setActive(t != null);
        if (service != null) service.run();
        if (listener != null) listener.playerChanged();
    }

    private void picture(Track t) {
        final String key = t == null ? null : Covers.key(t);
        if (key == null ? artFor == null : key.equals(artFor)) return;
        artFor = key; art = null;
        if (t != null) Covers.get(context).want(t, Covers.LARGE, new Covers.Got() { @Override public void cover(final Bitmap b) {
            if (b == null) return;
            new Handler(Looper.getMainLooper()).post(new Runnable() { @Override public void run() { if (key.equals(artFor)) { art = b; changed(); } } });
        } });
    }

    // ---- remembering where you stopped
    void save() {
        Track t = track();
        if (t != null) prefs.edit().putString("last", t.uri).putInt("at", position()).apply();
    }

    private void restore() {
        String last = prefs.getString("last", null);
        List<Track> all = Library.get(context).tracks;
        for (int i = 0; last != null && i < all.size(); i++) {
            if (!all.get(i).uri.equals(last)) continue;
            list = new ArrayList<Track>(all);
            queue.start(list.size(), i);
            startAt = prefs.getInt("at", 0);
            return;
        }
    }

    /** The folder changed: forget the old songs. */
    void clear() { close(); list = new ArrayList<Track>(); queue.start(0, 0); startAt = 0; pause(); }
}
