package io.github.nemesis720.gust;

import android.app.*;
import android.content.*;
import android.graphics.drawable.Icon;
import android.os.*;

/** Keeps the music going after the app is closed, and shows the player notification. */
public final class PlayerService extends Service implements Runnable {
    private static final int ID = 1, MEDIA_PLAYBACK = 2;
    private static final long LINGER = 10 * 60 * 1000;       // stay ready this long after a pause
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Player player;
    private boolean leaving;
    private final Runnable leave = new Runnable() {
        @Override public void run() { player.save(); stopForeground(true); stopSelf(); }
    };

    static void start(Context c) {
        Intent i = new Intent(c, PlayerService.class);
        try { Context.class.getMethod("startForegroundService", Intent.class).invoke(c, i); }
        catch (ReflectiveOperationException refused) { android.util.Log.w("Gust", "Service could not start", refused); }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        player = Player.get(this);
        NotificationChannel ch = new NotificationChannel("player", "Now playing", 2 /* low: no sound */);
        ch.setShowBadge(false);
        try {
            NotificationManager.class.getMethod("createNotificationChannel", NotificationChannel.class).invoke(getSystemService(NOTIFICATION_SERVICE), ch);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        player.service = this;
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        show();                                              // always, or Android stops the app
        String a = i == null ? null : i.getAction();
        if ("toggle".equals(a)) player.toggle();
        else if ("next".equals(a)) player.next();
        else if ("previous".equals(a)) player.previous();
        run();
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() { handler.removeCallbacks(leave); if (player.service == this) player.service = null; }

    @Override public void onTaskRemoved(Intent i) { if (!player.playing()) leave.run(); }

    /** The player changed. */
    @Override public void run() {
        boolean now = player.playing();
        if (now) handler.removeCallbacks(leave);
        else if (!leaving) handler.postDelayed(leave, LINGER);
        leaving = !now;
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(ID, build());
    }

    private void show() {
        Notification n = build();
        try {
            if (Build.VERSION.SDK_INT >= 29) Service.class.getMethod("startForeground", int.class, Notification.class, int.class).invoke(this, ID, n, MEDIA_PLAYBACK);
            else startForeground(ID, n);
        } catch (ReflectiveOperationException e) { android.util.Log.w("Gust", "Not in the foreground", e); }
    }

    private Notification build() {
        Track t = player.track();
        Notification.Builder b;
        try { b = Notification.Builder.class.getConstructor(Context.class, String.class).newInstance(this, "player"); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).putExtra("playing", true),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return b.setSmallIcon(R.drawable.blade).setLargeIcon(player.art).setContentTitle(t == null ? "PaperWren" : t.title).setContentText(t == null ? "" : t.artist)
                .setContentIntent(open).setVisibility(Notification.VISIBILITY_PUBLIC).setShowWhen(false).setOngoing(player.playing()).setColor(Theme.saved(this).panel)
                .addAction(action(R.drawable.prev, "Previous", "previous"))
                .addAction(player.playing() ? action(R.drawable.pause, "Pause", "toggle") : action(R.drawable.play, "Play", "toggle"))
                .addAction(action(R.drawable.next, "Next", "next"))
                .setStyle(new Notification.MediaStyle().setMediaSession(player.session.getSessionToken()).setShowActionsInCompactView(0, 1, 2))
                .build();
    }

    private Notification.Action action(int icon, String name, String what) {
        PendingIntent p = PendingIntent.getService(this, 0, new Intent(this, PlayerService.class).setAction(what), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), name, p).build();
    }
}
