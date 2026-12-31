package io.github.nemesis720.gust;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.IOException;
import java.util.*;

/** Two screens: the library, and the field with the song that is playing. */
public final class MainActivity extends Activity implements Library.Listener, Player.Listener, Decoder.Done {
    private static final int PICK = 1, ALLOW = 2, PICTURE = 3;
    private static final int AUTO = 0, ALWAYS = 1, STILL = 2;          // how the scene moves
    private static final int SONGS = 0, ALBUMS = 1, ARTISTS = 2, PLAYLISTS = 3;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Library library;
    private Player player;
    private SharedPreferences prefs;
    private Theme theme;
    private Context ui;                       // carries the theme's cursors, ripples and scroll bars
    private float dp;
    private boolean visible, open;            // open: the playing screen is showing
    private int tab;
    private String group;                     // the opened album, artist or playlist
    private String adding;                    // the playlist you are choosing songs for
    private final Set<String> chosen = new LinkedHashSet<String>();
    private String[] waiting;                 // a change to a file that needs your permission first
    private ArrayList<String> covering;       // the songs you are choosing a picture for
    private Runnable emptyAction;
    private Decoder decoder;
    private String loudFor;
    private float[] loud, sway;
    private float heard;                      // smooth playing position, in ms
    private long heardAt;

    private FrameLayout root;
    private LinearLayout shelf, bar, empty;
    private TextView done;
    private HorizontalScrollView tabScroll;
    private FrameLayout stage;
    private SceneView scene;
    private ListView listView;
    private final Rows rows = new Rows();
    private TextView heading, status, emptyText, emptyButton, barTitle, barArtist, title, artist, elapsed, total;
    private final TextView[] tabs = new TextView[4];
    private LinearLayout tabRow, statusRow;
    private ImageView refresh, barArt;
    private EditText search;
    private ImageView back, find, plus, barPlay, playButton, shuffle, repeat;
    private WaveBar wave;
    private boolean dragging;

    @Override protected void onCreate(Bundle state) {
        setTheme(Theme.saved(this).style);
        super.onCreate(state);
        registerReceiver(saver, new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED));
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("gust", 0);
        library = Library.get(this);
        player = Player.get(this);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root = new FrameLayout(this);
        scene = new SceneView(this, Theme.saved(this), new SceneView.Song() { @Override public void ahead(float[] out) { songNow(out); } });
        root.addView(scene, new FrameLayout.LayoutParams(MATCH, MATCH));
        build(Theme.saved(this));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                insets = new int[] {i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom()};
                fit();
                return i;
            }
        });
        setContentView(root);
        library.listener = this;
        player.listener = this;
        if (state != null) { tab = state.getInt("tab"); group = state.getString("group"); covering = state.getStringArrayList("covering"); }
        if (tab == PLAYLISTS && group != null && !library.store.names().contains(group)) group = null;
        showStage((state != null && state.getBoolean("open") || getIntent().getBooleanExtra("playing", false)) && player.track() != null);
        refreshList();
        playerChanged();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (i.getBooleanExtra("playing", false) && player.track() != null) showStage(true); }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putBoolean("open", open); b.putInt("tab", tab); b.putString("group", group); b.putStringArrayList("covering", covering); }
    @Override protected void onStart() { super.onStart(); visible = true; if (scene != null) scene.onResume(); playerChanged(); library.glance(); }
    @Override protected void onStop() {
        visible = false;
        handler.removeCallbacks(clock);
        if (scene != null) { scene.stop(); scene.onPause(); }
        player.save();
        super.onStop();
    }
    @Override protected void onDestroy() {
        unregisterReceiver(saver);
        if (decoder != null) decoder.cancelled = true;
        if (library.listener == this) library.listener = null;
        if (player.listener == this) player.listener = null;
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (open) showStage(false);
        else if (adding != null) stopAdding();
        else if (search.getVisibility() == View.VISIBLE) closeSearch();
        else if (group != null) { group = null; refreshList(); }
        else super.onBackPressed();
    }

    // ---- theme
    private int[] insets = new int[4];
    private void fit() {
        shelf.setPadding(insets[0], insets[1], insets[2], insets[3]);
        stage.setPadding(insets[0], insets[1], insets[2], insets[3]);
    }

    /** Makes both screens in the theme's colours. The scene stays and fades to the new look by itself. */
    private void build(Theme t) {
        theme = t;
        ui = new ContextThemeWrapper(this, t.style);
        if (shelf != null) { shelf.animate().cancel(); stage.animate().cancel(); root.removeView(shelf); root.removeView(stage); }
        buildStage();
        buildShelf();
        fit();
        getWindow().setBackgroundDrawable(new ColorDrawable(t.ink));
        setTaskDescription(new ActivityManager.TaskDescription(null, null, t.ink));
        if (Build.VERSION.SDK_INT >= 31) try {               // the next launch opens in this colour too
            Object splash = Activity.class.getMethod("getSplashScreen").invoke(this);
            Class.forName("android.window.SplashScreen").getMethod("setSplashScreenTheme", int.class).invoke(splash, t.style);
        } catch (ReflectiveOperationException e) { /* only the opening colour */ }
    }

    private void wear(int which) {
        if (Theme.ALL[which] == theme) return;
        prefs.edit().putInt("theme", which).apply();
        boolean searching = search.getVisibility() == View.VISIBLE;
        String words = search.getText().toString();
        int first = listView.getFirstVisiblePosition(), top = listView.getChildCount() == 0 ? 0 : listView.getChildAt(0).getTop();
        build(Theme.ALL[which]);
        if (searching) { search.setVisibility(View.VISIBLE); search.setText(words); }
        wave.setLoudness(loud);
        shelf.setVisibility(open ? View.GONE : View.VISIBLE);
        stage.setVisibility(open ? View.VISIBLE : View.GONE);
        refreshList();
        listView.setSelectionFromTop(first, top);
        player.changed();                                    // also recolours the notification
    }

    // ---- building blocks
    private int px(float d) { return Math.round(d * dp); }

    private TextView text(float sp, int colour, boolean serif) {
        TextView t = new TextView(ui);
        t.setTextSize(sp); t.setTextColor(colour);
        if (serif) t.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private ImageView button(int icon, String name, int size, View.OnClickListener l) {
        ImageView b = new ImageView(ui);
        b.setImageResource(icon); b.setContentDescription(name); b.setColorFilter(theme.text);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = px((size - 26) / 2f);
        b.setPadding(pad, pad, pad, pad);
        b.setLayoutParams(new LinearLayout.LayoutParams(px(size), px(size)));
        b.setBackground(ripple(true));
        b.setClickable(true); b.setFocusable(true);
        b.setOnClickListener(l);
        return b;
    }

    private Drawable ripple(boolean round) {
        android.util.TypedValue v = new android.util.TypedValue();
        ui.getTheme().resolveAttribute(round ? android.R.attr.selectableItemBackgroundBorderless : android.R.attr.selectableItemBackground, v, true);
        return ui.getDrawable(v.resourceId);
    }

    private Drawable pill(int colour, float radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(colour); d.setCornerRadius(px(radius));
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(Theme.fade(colour == theme.accent ? theme.ink : theme.accent, .25f)), d, null);
    }

    /** A square for album art, with a tuft of grass until there is a picture. */
    private ImageView frame(float radius) {
        ImageView v = new ImageView(ui);
        GradientDrawable d = new GradientDrawable(); d.setColor(Theme.fade(theme.panel, .8f)); d.setCornerRadius(px(radius));
        v.setBackground(d);
        v.setClipToOutline(true);
        return v;
    }

    /** onlyWithArt: the square goes away when the song has no picture. */
    private void picture(final ImageView v, Track t, int px, final boolean onlyWithArt) {
        final String key = Covers.key(t);
        if (key.equals(v.getTag())) return;
        v.setTag(key);
        if (!onlyWithArt) noPicture(v);
        Covers.get(this).want(t, px, new Covers.Got() { @Override public void cover(android.graphics.Bitmap b) {
            if (!key.equals(v.getTag())) return;             // the row shows another song by now
            if (onlyWithArt) v.setVisibility(b == null ? View.GONE : View.VISIBLE);
            if (b == null) { noPicture(v); return; }
            v.clearColorFilter(); v.setPadding(0, 0, 0, 0); v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            v.setImageBitmap(b);
        } });
    }

    private void noPicture(ImageView v) {
        int pad = v.getLayoutParams().width / 4;
        v.setPadding(pad, pad, pad, pad); v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageResource(R.drawable.blade); v.setColorFilter(Theme.fade(theme.soft, .55f));
    }

    private LinearLayout box(int direction) { LinearLayout l = new LinearLayout(ui); l.setOrientation(direction); return l; }
    private static LinearLayout.LayoutParams fill(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    // ---- library screen
    private void buildShelf() {
        shelf = box(LinearLayout.VERTICAL);
        if (theme.still) shelf.setBackgroundColor(theme.ink);
        shelf.setClickable(true);

        LinearLayout top = box(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(px(8), px(20), px(8), px(10));
        back = button(R.drawable.back, "Back", 48, new View.OnClickListener() { @Override public void onClick(View v) { onBackPressed(); } });
        heading = text(34, theme.text, true);
        heading.setPadding(px(12), 0, px(8), 0);
        search = new EditText(ui);
        search.setHint("Search songs"); search.setHintTextColor(theme.soft); search.setTextColor(theme.text); search.setTextSize(18);
        search.setSingleLine(true); search.setBackground(null); search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH | 0x01000000 /* no learning */);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setVisibility(View.GONE);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { refreshList(); }
        });
        find = button(R.drawable.search, "Search", 48, new View.OnClickListener() { @Override public void onClick(View v) { openSearch(); } });
        plus = button(R.drawable.add, "Add", 48, new View.OnClickListener() { @Override public void onClick(View v) { if (group == null) newPlaylist(null); else startAdding(group); } });
        ImageView more = button(R.drawable.more, "Menu", 48, new View.OnClickListener() { @Override public void onClick(View v) { menu(); } });
        top.addView(back); top.addView(heading, fill(0, WRAP, 1)); top.addView(search, fill(0, px(52), 1)); top.addView(plus); top.addView(find); top.addView(more);
        shelf.addView(top);

        tabRow = box(LinearLayout.HORIZONTAL);
        tabRow.setPadding(px(8), 0, px(8), px(4));
        String[] names = {"Songs", "Albums", "Artists", "Playlists"};
        for (int i = 0; i < 4; i++) {
            final int me = i;
            TextView t = tabs[i] = text(15, theme.soft, false);
            t.setText(names[i]); t.setGravity(Gravity.CENTER); t.setMinHeight(px(48)); t.setPadding(px(12), 0, px(12), 0);
            t.setPadding(px(16), 0, px(16), 0); t.setMinHeight(px(40));
            t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { tab = me; group = null; refreshList(); listView.setSelection(0); } });
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(WRAP, px(40)); at.leftMargin = px(4); at.topMargin = at.bottomMargin = px(4);
            tabRow.addView(t, at);
        }
        tabScroll = new HorizontalScrollView(ui);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabRow);
        shelf.addView(tabScroll);

        status = text(13, theme.soft, false);
        status.setPadding(px(20), 0, px(8), 0);
        statusRow = box(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(0, 0, px(6), 0);
        statusRow.addView(status, fill(0, WRAP, 1));
        refresh = button(R.drawable.refresh, "Refresh library", 48, new View.OnClickListener() { @Override public void onClick(View v) { library.refresh(); } });
        refresh.setPadding(px(13), px(13), px(13), px(13)); refresh.setColorFilter(theme.soft);
        statusRow.addView(refresh);
        shelf.addView(statusRow, new LinearLayout.LayoutParams(MATCH, px(48)));

        FrameLayout body = new FrameLayout(ui);
        listView = new ListView(ui);
        listView.setDivider(null); listView.setAdapter(rows); listView.setFastScrollEnabled(true); listView.setSelector(ripple(false));
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() { @Override public void onItemClick(AdapterView<?> a, View v, int i, long id) { rows.tapped(i); } });
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() { @Override public boolean onItemLongClick(AdapterView<?> a, View v, int i, long id) { rows.more(i); return true; } });
        body.addView(listView);
        empty = box(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER); empty.setPadding(px(36), 0, px(36), px(40));
        emptyText = text(16, theme.soft, false);
        emptyText.setSingleLine(false); emptyText.setGravity(Gravity.CENTER); emptyText.setLineSpacing(0, 1.25f);
        emptyButton = text(16, theme.ink, false);
        emptyButton.setText("Choose music folder"); emptyButton.setGravity(Gravity.CENTER); emptyButton.setPadding(px(26), px(14), px(26), px(14));
        emptyButton.setBackground(pill(theme.accent, 26));
        emptyButton.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (emptyAction != null) emptyAction.run(); } });
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(WRAP, WRAP); gap.topMargin = px(24);
        empty.addView(emptyText); empty.addView(emptyButton, gap);
        body.addView(empty, new FrameLayout.LayoutParams(MATCH, MATCH));
        shelf.addView(body, fill(MATCH, 0, 1));

        done = text(16, theme.ink, false);
        done.setGravity(Gravity.CENTER); done.setMinHeight(px(52)); done.setBackground(pill(theme.accent, 26));
        done.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            int n = library.store.add(adding, chosen);
            say(n == 1 ? "Added 1 song" : "Added " + n + " songs");
            stopAdding();
        } });
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(MATCH, px(52)); wide.setMargins(px(20), px(6), px(20), px(14));
        shelf.addView(done, wide);

        bar = box(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL); bar.setBackground(pill(Theme.fade(theme.panel, .94f), 20)); bar.setPadding(px(16), px(10), px(8), px(10));
        barArt = frame(10);
        barArt.setVisibility(View.GONE);
        LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(px(44), px(44)); small.rightMargin = px(12);
        bar.addView(barArt, small);
        LinearLayout words = box(LinearLayout.VERTICAL);
        barTitle = text(16, theme.text, false); barArtist = text(13, theme.soft, false);
        words.addView(barTitle); words.addView(barArtist);
        bar.addView(words, fill(0, WRAP, 1));
        barPlay = button(R.drawable.play, "Play", 48, toggle); barPlay.setBackground(pill(theme.accent, 24)); barPlay.setColorFilter(theme.ink); barPlay.setPadding(px(13), px(13), px(13), px(13)); bar.addView(barPlay);
        bar.addView(button(R.drawable.next, "Next song", 48, next));
        bar.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showStage(true); } });
        LinearLayout.LayoutParams card = new LinearLayout.LayoutParams(MATCH, WRAP); card.setMargins(px(10), px(4), px(10), px(10));
        shelf.addView(bar, card);
        root.addView(shelf, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    private final View.OnClickListener toggle = new View.OnClickListener() { @Override public void onClick(View v) { player.toggle(); } };
    private final View.OnClickListener next = new View.OnClickListener() { @Override public void onClick(View v) { player.next(); } };

    private void say(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    /** A panel at the bottom of the screen. */
    private Dialog sheet() {
        Dialog d = new Dialog(this, R.style.Sheet);
        Window w = d.getWindow();
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(MATCH, WRAP);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        return d;
    }

    private LinearLayout page(Dialog d, String name, String note) {
        LinearLayout l = box(LinearLayout.VERTICAL);
        GradientDrawable back = new GradientDrawable(); back.setColor(theme.panel); back.setCornerRadius(px(26));
        l.setPadding(px(20), px(22), px(20), px(14));
        TextView head = text(20, theme.text, true);
        head.setText(name); head.setPadding(px(4), 0, px(4), px(note == null ? 12 : 4));
        l.addView(head);
        if (note != null) l.addView(note(note));
        ScrollView scroll = new ScrollView(ui);
        scroll.setBackground(back);
        scroll.addView(l);
        FrameLayout edge = new FrameLayout(ui);
        edge.setPadding(px(10), px(10), px(10), px(10));
        edge.addView(scroll);
        d.setContentView(edge);
        return l;
    }

    private TextView note(String s) {
        TextView t = text(14, theme.soft, false);
        t.setSingleLine(false); t.setText(s); t.setLineSpacing(0, 1.15f); t.setPadding(px(4), 0, px(4), px(12));
        return t;
    }

    private EditText field(LinearLayout l, String label, String value) {
        TextView t = text(13, theme.soft, false);
        t.setText(label); t.setPadding(px(4), px(6), 0, 0);
        l.addView(t);
        EditText e = new EditText(ui);
        e.setText(value); e.setTextColor(theme.text); e.setTextSize(17); e.setSingleLine(true); e.setContentDescription(label);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(0x01000000 /* no learning */);
        l.addView(e, new LinearLayout.LayoutParams(MATCH, WRAP));
        return e;
    }

    private void bigButton(LinearLayout l, String name, View.OnClickListener go) {
        TextView t = text(16, theme.ink, false);
        t.setText(name); t.setGravity(Gravity.CENTER); t.setBackground(pill(theme.accent, 24)); t.setOnClickListener(go);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(MATCH, px(50)); at.topMargin = px(14); at.bottomMargin = px(6);
        l.addView(t, at);
    }

    private interface Named { String take(String name); }       // null when it worked, or what was wrong

    private void askName(String head, String value, String action, final Named use) {
        final Dialog d = sheet();
        LinearLayout l = page(d, head, null);
        final EditText e = field(l, "Name", value);
        e.setSelection(e.length());
        final TextView wrong = note("");
        wrong.setTextColor(theme.accent); wrong.setVisibility(View.GONE); wrong.setPadding(px(4), px(8), px(4), 0);
        l.addView(wrong);
        bigButton(l, action, new View.OnClickListener() { @Override public void onClick(View v) {
            String s = Library.cut(e.getText().toString().trim());
            String problem = s.isEmpty() ? "Type a name first." : use.take(s);
            if (problem == null) d.dismiss();
            else { wrong.setText(problem); wrong.setVisibility(View.VISIBLE); }
        } });
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        e.requestFocus();
        d.show();
    }

    // ---- playlists
    private static final String TAKEN = "You already have a playlist with that name.";

    private static List<String> ids(List<Track> songs) { List<String> l = new ArrayList<String>(); for (Track t : songs) l.add(t.id); return l; }

    /** songs: what goes into it at once, or null for an empty one. */
    private void newPlaylist(final List<Track> songs) {
        askName("New playlist", "", "Create", new Named() { @Override public String take(String name) {
            if (!library.store.create(name)) return TAKEN;
            if (songs != null) { library.store.add(name, ids(songs)); say("Added to " + name); refreshList(); }
            else { tab = PLAYLISTS; group = name; startAdding(name); }
            return null;
        } });
    }

    private void addTo(final List<Track> songs) {
        if (library.store.names().isEmpty()) { newPlaylist(songs); return; }
        final Dialog d = sheet();
        LinearLayout l = page(d, "Add to playlist", null);
        sheetRow(l, "New playlist…", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); newPlaylist(songs); } });
        for (final String name : library.store.names())
            sheetRow(l, name, new View.OnClickListener() { @Override public void onClick(View v) {
                d.dismiss();
                int n = library.store.add(name, ids(songs));
                say(n > 0 ? "Added to " + name : "Already in " + name);
                refreshList();
            } });
        d.show();
    }

    private void startAdding(String name) {
        adding = name;
        chosen.clear();
        search.setVisibility(View.VISIBLE);
        search.setText("");
        refreshList();
        playerChanged();
        listView.setSelection(0);
    }
    private void stopAdding() { adding = null; chosen.clear(); closeSearch(); playerChanged(); }

    // ---- what you can do with a song, album, artist or playlist
    private void songSheet(final Track t, final String list) {
        final Dialog d = sheet();
        fillSong(d, t, list);
        d.show();
    }

    private void fillSong(final Dialog d, final Track t, final String list) {
        LinearLayout l = page(d, t.title, t.artist.isEmpty() ? "Unknown artist" : t.artist);
        final List<Track> one = new ArrayList<Track>(); one.add(t);
        sheetRow(l, "Edit song details", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); editSong(t); } });
        sheetRow(l, "Album art", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); artSheet(t); } });
        sheetRow(l, "Add to playlist", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); addTo(one); } });
        if (list == null) return;
        final List<Track> now = rows.inPlaylist(list);
        int at = -1;
        for (int i = 0; i < now.size(); i++) if (now.get(i).id.equals(t.id)) at = i;
        if (at > 0) moveRow(l, "Move up", d, t, list, now.get(at - 1).id);
        if (at >= 0 && at + 1 < now.size()) moveRow(l, "Move down", d, t, list, now.get(at + 1).id);
        sheetRow(l, "Remove from " + list, new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); library.store.remove(list, t.id); refreshList(); } });
    }

    /** Stays open, so a song can be moved several places. */
    private void moveRow(LinearLayout l, String name, final Dialog d, final Track t, final String list, final String other) {
        sheetRow(l, name, new View.OnClickListener() { @Override public void onClick(View v) { library.store.swap(list, t.id, other); refreshList(); fillSong(d, t, list); } });
    }

    private void groupSheet(final String name, final int kind) {
        final Dialog d = sheet();
        final List<Track> songs = rows.inside(name, kind);
        LinearLayout l = page(d, name, songs.size() + (songs.size() == 1 ? " song" : " songs"));
        if (!songs.isEmpty()) sheetRow(l, "Play", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); player.play(songs, 0); showStage(true); } });
        if (kind == PLAYLISTS) {
            sheetRow(l, "Add songs", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); group = name; startAdding(name); } });
            sheetRow(l, "Rename", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); askName("Rename playlist", name, "Rename", new Named() { @Override public String take(String to) {
                if (!library.store.rename(name, to)) return TAKEN;
                if (name.equals(group)) group = to;
                refreshList();
                return null;
            } }); } });
            sheetRow(l, "Delete playlist", new View.OnClickListener() { @Override public void onClick(View v) {
                LinearLayout sure = page(d, "Delete " + name + "?", "The songs stay in your library.");
                bigButton(sure, "Delete playlist", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); library.store.delete(name); group = null; refreshList(); } });
                sheetRow(sure, "Keep it", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); } });
            } });
        } else {
            final boolean album = kind == ALBUMS;
            if (album) sheetRow(l, "Album art", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); artSheet(name, songs, null); } });
            sheetRow(l, "Add to playlist", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); addTo(songs); } });
            sheetRow(l, album ? "Rename album" : "Rename artist", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); askName(album ? "Rename album in PaperWren" : "Rename artist in PaperWren", name, "Rename", new Named() { @Override public String take(String to) {
                Map<String, Store.Edit> all = new HashMap<String, Store.Edit>();
                for (Track t : songs) all.put(t.id, editOf(t, t.title, album ? t.artist : to, album ? to : t.album));
                if (name.equals(group)) group = to;
                library.edit(all);
                return null;
            } }); } });
        }
        d.show();
    }

    // ---- song details
    /** Null when it is just what the file says. */
    private static Store.Edit editOf(Track t, String title, String artist, String album) {
        return title.equals(t.fileTitle) && artist.equals(t.fileArtist) && album.equals(t.fileAlbum) ? null : new Store.Edit(title, artist, album);
    }

    private void editSong(final Track t) {
        final Dialog d = sheet();
        LinearLayout l = page(d, "Song details", null);
        final EditText name = field(l, "Song name", t.title), by = field(l, "Artist", t.artist), on = field(l, "Album", t.album);
        final CheckBox file = new CheckBox(ui);
        file.setText("Also change the music file"); file.setTextColor(theme.text); file.setTextSize(16); file.setMinHeight(px(48));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(MATCH, WRAP); at.topMargin = px(10);
        l.addView(file, at);
        final TextView what = note("");
        what.setPadding(px(4), 0, px(4), 0);
        l.addView(what);
        CompoundButton.OnCheckedChangeListener explain = new CompoundButton.OnCheckedChangeListener() { @Override public void onCheckedChanged(CompoundButton b, boolean on) {
            what.setText(on ? "Other music apps will show these names too. Works with MP3 and FLAC files." : "Only PaperWren will show these names. The file stays as it is.");
        } };
        file.setOnCheckedChangeListener(explain);
        explain.onCheckedChanged(file, false);
        bigButton(l, "Save", new View.OnClickListener() { @Override public void onClick(View v) {
            String a = Library.cut(name.getText().toString().trim()), b = Library.cut(by.getText().toString().trim()), c = Library.cut(on.getText().toString().trim());
            if (a.isEmpty()) a = t.fileTitle;
            d.dismiss();
            Map<String, Store.Edit> one = new HashMap<String, Store.Edit>();
            one.put(t.id, editOf(t, a, b, c));
            library.edit(one);
            if (file.isChecked()) changeFile(new String[] {t.uri, t.id, a, b, c});
        } });
        if (library.store.edits.containsKey(t.id)) sheetRow(l, "Go back to the file's own details", new View.OnClickListener() { @Override public void onClick(View v) {
            d.dismiss();
            Map<String, Store.Edit> none = new HashMap<String, Store.Edit>();
            none.put(t.id, null);
            library.edit(none);
        } });
        d.show();
    }

    private void changeFile(final String[] to) {
        if (library.canWrite()) { writeFile(to); return; }
        waiting = to;
        final Dialog d = sheet();
        LinearLayout l = page(d, "Let PaperWren change files?", "So far PaperWren can only read your music folder. To let it change files there, choose the same folder once more. Your new names are already saved in PaperWren.");
        bigButton(l, "Choose folder", new View.OnClickListener() { @Override public void onClick(View v) {
            d.dismiss();
            android.net.Uri tree = library.folder();
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            i.putExtra("android.provider.extra.INITIAL_URI", android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree)));
            try { startActivityForResult(i, ALLOW); } catch (ActivityNotFoundException e) { say("This phone has no folder picker"); }
        } });
        sheetRow(l, "Keep the names in PaperWren only", new View.OnClickListener() { @Override public void onClick(View v) { waiting = null; d.dismiss(); } });
        d.show();
    }

    private void writeFile(final String[] to) {
        say("Saving to the file…");
        player.hold(to[0]);
        final Context app = getApplicationContext();
        final Player p = player;
        final Library lib = library;
        new Thread("edit") { @Override public void run() {
            String problem = null;
            try { FileEditor.apply(app, to[0], to[2], to[3], to[4]); }
            catch (TagWriter.Unsupported e) { problem = "This kind of file can't be changed. The new names are saved in PaperWren."; }
            catch (IOException | RuntimeException | OutOfMemoryError e) { android.util.Log.w("Gust", "File not changed", e); problem = "The file couldn't be changed. The new names are saved in PaperWren."; }
            final String said = problem;
            new Handler(Looper.getMainLooper()).post(new Runnable() { @Override public void run() {
                p.unhold();
                if (said == null) lib.fileSays(to[1], to[2], to[3], to[4]);
                Toast.makeText(app, said == null ? "Saved to the file" : said, Toast.LENGTH_LONG).show();
            } });
        } }.start();
    }

    // ---- album art
    private void artSheet(Track t) {
        List<Track> one = new ArrayList<Track>(), album = new ArrayList<Track>();
        one.add(t);
        for (Track k : library.tracks) if (!t.album.isEmpty() && k.album.equals(t.album)) album.add(k);
        artSheet(t.title, one, album.size() > 1 ? album : null);
    }

    /** album: the other songs that could take the same picture, or null. */
    private void artSheet(String name, final List<Track> songs, final List<Track> album) {
        final Dialog d = sheet();
        LinearLayout l = page(d, "Album art", name);
        ImageView now = frame(18);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(px(168), px(168)); at.gravity = Gravity.CENTER_HORIZONTAL; at.topMargin = px(4); at.bottomMargin = px(8);
        l.addView(now, at);
        Track face = face(songs);
        now.setContentDescription("The picture now");
        picture(now, face, Covers.LARGE, false);
        final CheckBox all = new CheckBox(ui);
        if (album != null) {
            all.setText("Use it for all " + album.size() + " songs on " + songs.get(0).album);
            all.setChecked(true); all.setTextColor(theme.text); all.setTextSize(16); all.setMinHeight(px(48));
            l.addView(all, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        bigButton(l, "Choose a picture", new View.OnClickListener() { @Override public void onClick(View v) {
            d.dismiss();
            covering = new ArrayList<String>(ids(album != null && all.isChecked() ? album : songs));
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
            try { startActivityForResult(i, PICTURE); }
            catch (ActivityNotFoundException e) { covering = null; say("This phone has no picture chooser"); }
        } });
        boolean mine = false;
        for (Track t : album != null ? album : songs) mine |= t.cover != null;
        if (mine) sheetRow(l, "Go back to the file's own picture", new View.OnClickListener() { @Override public void onClick(View v) {
            d.dismiss();
            library.cover(ids(album != null && all.isChecked() ? album : songs), null);
        } });
        l.addView(note("Only PaperWren shows the picture you choose. Your music files stay as they are."));
        d.show();
    }

    /** The song whose picture stands for them all. */
    private static Track face(List<Track> songs) { for (Track t : songs) if (t.cover != null) return t; return songs.get(0); }

    private void takePicture(final android.net.Uri from) {
        final List<String> songs = covering;
        covering = null;
        if (songs == null) return;
        final Context app = getApplicationContext();
        final Library lib = library;
        new Thread("picture") { @Override public void run() {
            String name = null;
            try { name = Covers.keep(app, from); }
            catch (IOException | RuntimeException | OutOfMemoryError e) { android.util.Log.w("Gust", "Picture not used", e); }
            final String kept = name;
            new Handler(Looper.getMainLooper()).post(new Runnable() { @Override public void run() {
                if (kept != null) lib.cover(songs, kept);
                else Toast.makeText(app, "That picture couldn't be opened", Toast.LENGTH_LONG).show();
            } });
        } }.start();
    }

    // ---- equalizer
    private void equalizer() {
        Dialog d = sheet();
        fillSound(d);
        d.show();
    }

    private void fillSound(final Dialog d) {
        final Sound s = player.sound;
        if (!s.open()) { page(d, "Equalizer", "This phone has no equalizer that apps can use."); return; }
        LinearLayout l = page(d, "Equalizer", null);
        final Switch on = new Switch(ui);
        on.setText("Use the equalizer"); on.setTextColor(theme.text); on.setTextSize(16); on.setMinHeight(px(48)); on.setPadding(px(4), 0, px(4), 0);
        l.addView(on, new LinearLayout.LayoutParams(MATCH, WRAP));

        final TextView[] chips = new TextView[Sound.NAMES.length];
        final SeekBar[] bars = new SeekBar[s.centres.length];
        final TextView[] says = new TextView[bars.length];
        final boolean[] filling = {false};
        final Runnable show = new Runnable() { @Override public void run() {
            filling[0] = true;
            on.setChecked(s.on);
            for (int i = 0; i < chips.length; i++) {
                boolean it = i == s.preset;
                chips[i].setTextColor(it ? theme.ink : theme.text); chips[i].setSelected(it);
                chips[i].setBackground(pill(it ? theme.accent : Theme.fade(theme.text, .10f), 20));
            }
            for (int i = 0; i < bars.length; i++) {
                bars[i].setProgress((s.levels[i] - s.low) / 100);
                bars[i].setAlpha(s.on ? 1 : .45f);
                says[i].setText(Sound.db(s.levels[i])); says[i].setAlpha(s.on ? 1 : .45f);
            }
            filling[0] = false;
        } };
        on.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { @Override public void onCheckedChanged(CompoundButton b, boolean is) { if (!filling[0]) { s.turn(is); show.run(); } } });

        LinearLayout row = box(LinearLayout.HORIZONTAL);
        for (int i = 0; i < chips.length; i++) {
            final int me = i;
            TextView t = chips[i] = text(15, theme.text, false);
            t.setText(Sound.NAMES[i]); t.setGravity(Gravity.CENTER); t.setPadding(px(16), 0, px(16), 0);
            t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { s.choose(me); show.run(); } });
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(WRAP, px(40)); at.rightMargin = px(8);
            row.addView(t, at);
        }
        HorizontalScrollView side = new HorizontalScrollView(ui);
        side.setHorizontalScrollBarEnabled(false);
        side.addView(row);
        side.setPadding(0, px(8), 0, px(12));
        l.addView(side);

        for (int i = 0; i < bars.length; i++) {
            final int me = i;
            LinearLayout line = box(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = text(14, theme.soft, false);
            name.setText(Sound.hz(s.centres[i])); name.setPadding(px(4), 0, 0, 0);
            SeekBar b = bars[i] = new SeekBar(ui);
            b.setMax((s.high - s.low) / 100); b.setContentDescription(Sound.hz(s.centres[i]));
            b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar k, int at, boolean user) { if (user && !filling[0]) { s.band(me, s.low + at * 100); show.run(); } }
                @Override public void onStartTrackingTouch(SeekBar k) { }
                @Override public void onStopTrackingTouch(SeekBar k) { s.save(); }
            });
            says[i] = text(14, theme.text, false);
            says[i].setGravity(Gravity.END); says[i].setFontFeatureSettings("tnum"); says[i].setPadding(0, 0, px(4), 0);
            line.addView(name, new LinearLayout.LayoutParams(px(72), WRAP));
            line.addView(b, fill(0, px(48), 1));
            line.addView(says[i], new LinearLayout.LayoutParams(px(60), WRAP));
            l.addView(line);
        }
        show.run();
    }

    // ---- how the scene moves
    private final BroadcastReceiver saver = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { if (visible) playerChanged(); } };

    private int motion() { return prefs.getInt("motion", AUTO); }
    private boolean noAnimations() { return android.provider.Settings.Global.getFloat(getContentResolver(), "animator_duration_scale", 1) == 0; }
    private boolean saving() { return ((PowerManager) getSystemService(POWER_SERVICE)).isPowerSaveMode(); }

    private void motionSheet() {
        final Dialog d = sheet();
        int m = motion();
        String now = m == STILL ? "The field is a still picture." : m == AUTO && noAnimations() ? "The field is still, because animations are turned off in this phone's settings."
                : m == AUTO && saving() ? "The field moves more simply, because battery saver is on." : "The field moves while music plays.";
        LinearLayout l = page(d, "Moving scene", now);
        String[] names = {"Automatic", "Always move", "Still picture"};
        String[] notes = {"Simpler in battery saver, and still when the phone's animations are off", "Full quality, whatever the phone's settings", "Uses the least battery"};
        for (int i = 0; i < 3; i++) {
            final int me = i;
            LinearLayout one = box(LinearLayout.VERTICAL);
            one.setPadding(px(4), px(10), px(4), px(10)); one.setBackground(ripple(false));
            TextView a = text(16, i == m ? theme.accent : theme.text, false), b = text(13, theme.soft, false);
            a.setText(names[i]); b.setText(notes[i]); b.setSingleLine(false);
            one.addView(a); one.addView(b);
            one.setSelected(i == m);
            one.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { prefs.edit().putInt("motion", me).apply(); d.dismiss(); playerChanged(); } });
            l.addView(one, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        String bad = scene.trouble();
        l.addView(note("Graphics: " + scene.chip() + (bad.isEmpty() ? "" : "\nThis phone can't draw: " + bad)));
        d.show();
    }

    /** Themes and folder actions. It stays open while you try themes on. */
    private void menu() {
        Dialog d = sheet();
        fillSheet(d);
        d.show();
    }

    private void fillSheet(final Dialog d) {
        LinearLayout l = page(d, "Theme", null);
        LinearLayout row = box(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Theme.ALL.length; i++) {
            final int me = i;
            final Theme t = Theme.ALL[i];
            LinearLayout one = box(LinearLayout.VERTICAL);
            one.setGravity(Gravity.CENTER_HORIZONTAL);
            GradientDrawable look = t.still ? new GradientDrawable() : new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {rgb(t.c[0]), rgb(t.c[1]), rgb(t.c[2]), rgb(t.c[4]), rgb(t.c[3])});
            if (t.still) look.setColor(t.ink);
            look.setCornerRadius(px(16));
            look.setStroke(px(t == theme ? 3 : 1), t == theme ? theme.accent : Theme.fade(theme.text, .25f));
            View swatch = new View(ui);
            swatch.setBackground(look);
            TextView name = text(13, t == theme ? theme.accent : theme.soft, false);
            name.setText(t.name); name.setPadding(0, px(8), 0, px(10));
            one.addView(swatch, new LinearLayout.LayoutParams(MATCH, px(92)));
            one.addView(name);
            one.setContentDescription(t.name + " theme" + (t == theme ? ", selected" : ""));
            one.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { wear(me); fillSheet(d); } });
            LinearLayout.LayoutParams at = fill(0, WRAP, 1); at.leftMargin = at.rightMargin = px(4);
            row.addView(one, at);
        }
        l.addView(row);
        sheetRow(l, "Equalizer", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); equalizer(); } });
        if (!theme.still) sheetRow(l, "Moving scene", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); motionSheet(); } });
        final Track now = player.track();
        if (open && now != null) {
            final List<Track> one = new ArrayList<Track>(); one.add(now);
            sheetRow(l, "Edit song details", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); editSong(now); } });
            sheetRow(l, "Album art", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); artSheet(now); } });
            sheetRow(l, "Add this song to a playlist", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); addTo(one); } });
        }
        if (library.folder() != null) {
            sheetRow(l, "Refresh library", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); library.refresh(); } });
            sheetRow(l, "Change music folder", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); pick(); } });
        }
    }

    private void sheetRow(LinearLayout l, String name, View.OnClickListener go) {
        TextView t = text(16, theme.text, false);
        t.setText(name); t.setGravity(Gravity.CENTER_VERTICAL); t.setMinHeight(px(52)); t.setPadding(px(4), 0, px(4), 0);
        t.setBackground(ripple(false)); t.setOnClickListener(go);
        l.addView(t, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private static int rgb(float[] c) { return 0xFF000000 | Math.round(c[0] * 255) << 16 | Math.round(c[1] * 255) << 8 | Math.round(c[2] * 255); }

    private void pick() {
        try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), PICK); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, "This phone has no folder picker", Toast.LENGTH_LONG).show(); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (request == ALLOW) {
            String[] to = waiting;
            waiting = null;
            if (to == null || result != RESULT_OK || data == null || data.getData() == null) return;
            if (!data.getData().equals(library.folder())) { say("That is a different folder, so the file wasn't changed."); return; }
            try { library.allowWrite(); } catch (SecurityException e) { say("Android didn't allow changes in that folder."); return; }
            writeFile(to);
            return;
        }
        if (request == PICTURE) {
            if (result == RESULT_OK && data != null && data.getData() != null) takePicture(data.getData()); else covering = null;
            return;
        }
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        if (!data.getData().equals(library.folder())) player.clear();
        group = null;
        library.choose(data.getData());
    }

    private void openSearch() {
        search.setVisibility(View.VISIBLE); search.setText(""); refreshList(); search.requestFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(search, 0);
    }
    private void closeSearch() {
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.setVisibility(View.GONE); refreshList();
    }

    @Override public void libraryChanged() { player.relabel(library.tracks, library.moves); refreshList(); }

    @Override public void refreshed(String result) { if (visible) say(result != null ? result : "PaperWren can't open your music folder"); }

    private void refreshList() {
        boolean searching = search.getVisibility() == View.VISIBLE;
        List<Track> all = library.tracks;
        rows.show(all, searching ? search.getText().toString().trim() : null, searching ? SONGS : tab, searching ? null : group);
        boolean lists = tab == PLAYLISTS && !searching;
        heading.setText(group != null ? group : "PaperWren");
        heading.setVisibility(searching ? View.GONE : View.VISIBLE);
        search.setHint(adding != null ? "Choose songs" : "Search songs");
        back.setVisibility(searching || group != null ? View.VISIBLE : View.GONE);
        find.setVisibility(searching || all.isEmpty() ? View.GONE : View.VISIBLE);
        plus.setVisibility(lists && !all.isEmpty() ? View.VISIBLE : View.GONE);
        plus.setContentDescription(group == null ? "New playlist" : "Add songs");
        tabScroll.setVisibility(searching || group != null || all.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < 4; i++) { tabs[i].setTextColor(i == tab ? theme.ink : theme.text); tabs[i].setSelected(i == tab); tabs[i].setBackground(pill(i == tab ? theme.accent : Theme.fade(theme.ink, .35f), 20)); }
        int n = rows.getCount();
        String what = rows.groups == null ? " song" : tab == ALBUMS ? " album" : tab == ARTISTS ? " artist" : " playlist";
        done.setVisibility(adding != null && !chosen.isEmpty() ? View.VISIBLE : View.GONE);
        done.setText(chosen.size() == 1 ? "Add 1 song" : "Add " + chosen.size() + " songs");
        status.setText(library.scanning ? "Reading your folder…  " + all.size() + " songs" : adding != null ? "Tap songs to add them to " + adding : n + what + (n == 1 ? "" : "s"));
        statusRow.setVisibility(library.folder() == null ? View.GONE : View.VISIBLE);
        status.setVisibility(all.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        refresh.setVisibility(searching ? View.GONE : View.VISIBLE);
        refresh.setEnabled(!library.scanning);
        refresh.setAlpha(library.scanning ? .35f : 1);
        empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        String offer = null;
        if (all.isEmpty()) {
            if (!library.scanning) offer = "Choose music folder";
            emptyAction = new Runnable() { @Override public void run() { pick(); } };
        } else if (lists) {
            offer = group == null ? "New playlist" : "Add songs";
            emptyAction = new Runnable() { @Override public void run() { if (group == null) newPlaylist(null); else startAdding(group); } };
        }
        emptyButton.setVisibility(offer != null ? View.VISIBLE : View.GONE);
        if (offer != null) emptyButton.setText(offer);
        emptyText.setText(library.folder() == null ? "Choose the folder your music is in.\nPaperWren can read that folder and nothing else on your phone."
                : all.isEmpty() && library.scanning ? "Reading your folder…"
                : all.isEmpty() && library.folderLost ? "PaperWren can't open your music folder any more. It may have been moved or deleted."
                : all.isEmpty() ? "There are no songs in this folder."
                : lists ? (group == null ? "You have no playlists yet." : "This playlist is empty.")
                : adding != null && search.length() == 0 ? "All your songs are already in this playlist." : "No songs match.");
    }

    /** Songs, or the names of albums and artists. */
    private final class Rows extends BaseAdapter {
        private List<Track> songs = new ArrayList<Track>();
        List<String> groups;
        private Map<String, Integer> sizes = new HashMap<String, Integer>();
        private final Map<String, Track> faces = new HashMap<String, Track>();        // whose picture stands for the album

        private String key(Track t, int by) { String s = by == ALBUMS ? t.album : t.artist; return s.isEmpty() ? (by == ALBUMS ? "Unknown album" : "Unknown artist") : s; }

        void show(List<Track> all, String query, int by, String only) {
            groups = null; songs = new ArrayList<Track>(); sizes.clear(); faces.clear();
            if (by == PLAYLISTS && only == null) {
                groups = library.store.names();
                for (String name : groups) sizes.put(name, inPlaylist(name).size());
            } else if (by == PLAYLISTS) {
                songs = inPlaylist(only);
            } else if (by != SONGS && only == null) {
                Set<String> names = new TreeSet<String>(new Comparator<String>() {
                    final java.text.Collator c = java.text.Collator.getInstance();
                    @Override public int compare(String a, String b) { int k = c.compare(a, b); return k != 0 ? k : a.compareTo(b); }
                });
                for (Track t : all) { String k = key(t, by); names.add(k); Integer n = sizes.get(k); sizes.put(k, n == null ? 1 : n + 1); if (by == ALBUMS && (n == null || faces.get(k).cover == null && t.cover != null)) faces.put(k, t); }
                groups = new ArrayList<String>(names);
            } else {
                Set<String> already = adding == null ? null : new HashSet<String>(library.store.songs(adding));
                String q = query == null ? "" : query.toLowerCase(Locale.getDefault());
                for (Track t : all) {
                    if (already != null && already.contains(t.id)) continue;
                    if (only != null && by != SONGS && !key(t, by).equals(only)) continue;
                    if (!q.isEmpty() && !(t.title + "\n" + t.artist + "\n" + t.album).toLowerCase(Locale.getDefault()).contains(q)) continue;
                    songs.add(t);
                }
                if (only != null && by == ALBUMS) byNumber(songs);
            }
            notifyDataSetChanged();
        }

        /** The playlist's songs that are in the folder now, in your order. */
        List<Track> inPlaylist(String name) {
            Map<String, Track> now = new HashMap<String, Track>();
            for (Track t : library.tracks) now.put(t.id, t);
            List<Track> l = new ArrayList<Track>();
            for (String id : library.store.songs(name)) if (now.containsKey(id)) l.add(now.get(id));
            return l;
        }

        List<Track> inside(String name, int by) {
            if (by == PLAYLISTS) return inPlaylist(name);
            List<Track> l = new ArrayList<Track>();
            for (Track t : library.tracks) if (key(t, by).equals(name)) l.add(t);
            if (by == ALBUMS) byNumber(l);
            return l;
        }

        private void byNumber(List<Track> l) { Collections.sort(l, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return Integer.compare(a.number, b.number); } }); }

        void more(int i) {
            if (i >= getCount()) return;
            if (adding != null) { tapped(i); return; }
            if (groups != null) groupSheet(groups.get(i), tab);
            else songSheet(songs.get(i), tab == PLAYLISTS && search.getVisibility() != View.VISIBLE ? group : null);
        }

        void tapped(int i) {
            if (adding != null) {
                String id = songs.get(i).id;
                if (!chosen.remove(id)) chosen.add(id);
                done.setVisibility(chosen.isEmpty() ? View.GONE : View.VISIBLE);
                done.setText(chosen.size() == 1 ? "Add 1 song" : "Add " + chosen.size() + " songs");
                notifyDataSetChanged();
                return;
            }
            if (groups != null) { group = groups.get(i); refreshList(); listView.setSelection(0); return; }
            if (search.getVisibility() == View.VISIBLE) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
            player.play(songs, i);
            showStage(true);
        }

        @Override public int getCount() { return groups != null ? groups.size() : songs.size(); }
        @Override public Object getItem(int i) { return groups != null ? groups.get(i) : songs.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(final int i, View v, ViewGroup parent) {
            LinearLayout l = (LinearLayout) v;
            if (l == null) {
                l = box(LinearLayout.HORIZONTAL);
                l.setPadding(px(20), px(6), px(6), px(6)); l.setMinimumHeight(px(64)); l.setGravity(Gravity.CENTER_VERTICAL);
                l.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);         // or the row itself could not be tapped
                LinearLayout.LayoutParams square = new LinearLayout.LayoutParams(px(48), px(48)); square.rightMargin = px(14);
                l.addView(frame(10), square);
                LinearLayout words = box(LinearLayout.VERTICAL);
                words.addView(text(17, theme.text, false)); words.addView(text(13, theme.soft, false));
                l.addView(words, fill(0, WRAP, 1));
                ImageView more = button(R.drawable.more, "More", 48, null);
                more.setFocusable(false);
                l.addView(more);
            }
            LinearLayout words = (LinearLayout) l.getChildAt(1);
            ImageView cover = (ImageView) l.getChildAt(0);
            Track face = groups == null ? songs.get(i) : faces.get(groups.get(i));       // artists and playlists have no picture
            cover.setVisibility(face == null ? View.GONE : View.VISIBLE);
            if (face != null) picture(cover, face, Covers.SMALL, false);
            TextView a = (TextView) words.getChildAt(0), b = (TextView) words.getChildAt(1);
            ImageView more = (ImageView) l.getChildAt(2);
            more.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { more(i); } });
            more.setImageResource(R.drawable.more);
            more.setColorFilter(theme.soft);
            if (groups != null) {
                Integer n = sizes.get(groups.get(i));
                a.setText(groups.get(i)); b.setText(n + (n == 1 ? " song" : " songs")); a.setTextColor(theme.text);
                more.setContentDescription("More for " + groups.get(i));
            } else {
                Track t = songs.get(i), now = player.track();
                a.setText(t.title);
                b.setText((t.artist.isEmpty() ? "Unknown artist" : t.artist) + (t.ms > 0 ? "  ·  " + time(t.ms) : ""));
                a.setTextColor(now != null && now.uri.equals(t.uri) ? theme.accent : theme.text);
                more.setContentDescription("More for " + t.title);
                if (adding != null) {
                    boolean in = chosen.contains(t.id);
                    more.setImageResource(in ? R.drawable.check : R.drawable.add);
                    more.setColorFilter(in ? theme.accent : theme.soft);
                    more.setContentDescription(in ? t.title + ", chosen" : "Choose " + t.title);
                    a.setTextColor(in ? theme.accent : theme.text);
                }
            }
            return l;
        }
    }

    // ---- playing screen
    private void buildStage() {
        stage = new FrameLayout(ui);
        if (theme.still) stage.setBackgroundColor(theme.ink);
        stage.setClickable(true);
        LinearLayout l = box(LinearLayout.VERTICAL);
        LinearLayout top = box(LinearLayout.HORIZONTAL);
        top.setPadding(px(8), px(8), px(8), 0);
        top.addView(button(R.drawable.down, "Back to library", 48, new View.OnClickListener() { @Override public void onClick(View v) { showStage(false); } }));
        top.addView(new View(this), fill(0, 1, 1));
        top.addView(button(R.drawable.tune, "Equalizer", 48, new View.OnClickListener() { @Override public void onClick(View v) { equalizer(); } }));
        top.addView(button(R.drawable.more, "Menu", 48, new View.OnClickListener() { @Override public void onClick(View v) { menu(); } }));
        l.addView(top);
        l.addView(new View(this), fill(MATCH, 0, 1));

        LinearLayout low = box(LinearLayout.VERTICAL);
        low.setPadding(px(28), 0, px(28), px(28));
        title = text(30, theme.text, true);
        title.setSingleLine(false); title.setMaxLines(2);
        artist = text(16, theme.soft, false);
        artist.setPadding(0, px(6), 0, px(18));
        low.addView(title); low.addView(artist);
        wave = new WaveBar(ui);
        wave.setContentDescription("Position in song");
        wave.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int ms, boolean user) { if (user) { elapsed.setText(time(ms)); if (!dragging) player.seek(ms); } }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; player.seek(s.getProgress()); }
        });
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(MATCH, px(56));
        wide.leftMargin = wide.rightMargin = -px(4);
        low.addView(wave, wide);
        LinearLayout times = box(LinearLayout.HORIZONTAL);
        elapsed = text(13, theme.soft, false); total = text(13, theme.soft, false);
        elapsed.setFontFeatureSettings("tnum"); total.setFontFeatureSettings("tnum");
        times.addView(elapsed); times.addView(new View(this), fill(0, 1, 1)); times.addView(total);
        low.addView(times);

        LinearLayout controls = box(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(0, px(18), 0, 0);
        shuffle = button(R.drawable.shuffle, "Shuffle", 48, new View.OnClickListener() { @Override public void onClick(View v) { player.setShuffle(!player.queue.shuffle); } });
        repeat = button(R.drawable.repeat, "Repeat", 48, new View.OnClickListener() { @Override public void onClick(View v) { player.setRepeat((player.queue.repeat + 1) % 3); } });
        playButton = button(R.drawable.play, "Play", 72, toggle);
        playButton.setBackground(pill(theme.accent, 36)); playButton.setColorFilter(theme.ink); playButton.setPadding(px(20), px(20), px(20), px(20));
        View[] order = {shuffle, button(R.drawable.prev, "Previous song", 56, new View.OnClickListener() { @Override public void onClick(View v) { player.previous(); } }),
                playButton, button(R.drawable.next, "Next song", 56, next), repeat};
        for (int i = 0; i < order.length; i++) { if (i > 0) controls.addView(new View(this), fill(0, 1, 1)); controls.addView(order[i]); }
        low.addView(controls);
        l.addView(low);
        stage.addView(l, new FrameLayout.LayoutParams(MATCH, MATCH));
        root.addView(stage, 1, new FrameLayout.LayoutParams(MATCH, MATCH));
    }

    /** The two screens share one field: the horizon rises for the library and sinks again for the song. */
    private void showStage(boolean on) {
        boolean moved = on != open;
        open = on;
        if (on && adding != null) stopAdding();
        if (on && search.getVisibility() == View.VISIBLE) closeSearch();
        final View in = on ? stage : shelf, out = on ? shelf : stage;
        in.animate().cancel(); out.animate().cancel();
        in.setVisibility(View.VISIBLE);
        if (moved && visible) {
            in.setAlpha(0); in.animate().alpha(1).setStartDelay(120).setDuration(260);
            out.animate().alpha(0).setStartDelay(0).setDuration(160).withEndAction(new Runnable() { @Override public void run() { out.setVisibility(View.GONE); } });
        } else { in.setAlpha(1); out.setVisibility(View.GONE); }
        playerChanged();
    }

    /** The song from 2 seconds ago to 2 seconds ahead, for the waves in the grass. */
    private void songNow(float[] out) {
        Track t = player.track();
        boolean known = sway != null && t != null && t.uri.equals(loudFor);
        long now = SystemClock.uptimeMillis();
        float told = player.position();                      // arrives in jumps, so follow it smoothly
        heard += player.playing() ? Math.min(100, now - heardAt) : 0;
        heardAt = now;
        heard = Math.abs(told - heard) > 400 ? told : heard + (told - heard) * .05f;
        for (int i = 0; i < out.length; i++) {
            float ms = heard + (i - 8.5f) * 238;
            out[i] = known ? Loudness.at(sway, ms) : .38f + .22f * (float) Math.sin(ms / 900);
        }
    }

    @Override public void playerFailed(String name) { if (visible) Toast.makeText(this, "Can't play " + name, Toast.LENGTH_SHORT).show(); }

    @Override public void playerChanged() {
        Track t = player.track();
        if (t == null && open) { showStage(false); return; }
        boolean on = player.playing();
        bar.setVisibility(t == null || adding != null ? View.GONE : View.VISIBLE);
        rows.notifyDataSetChanged();
        if (t != null) {
            String by = t.artist.isEmpty() ? "Unknown artist" : t.artist;
            same(barTitle, t.title); same(barArtist, by); same(title, t.title);
            same(artist, t.album.isEmpty() ? by : by + "  ·  " + t.album);
            picture(barArt, t, Covers.SMALL, true);
        }
        for (ImageView b : new ImageView[] {barPlay, playButton}) { b.setImageResource(on ? R.drawable.pause : R.drawable.play); b.setContentDescription(on ? "Pause" : "Play"); }
        shuffle.setColorFilter(player.queue.shuffle ? theme.accent : Theme.fade(theme.text, .55f));
        shuffle.setContentDescription(player.queue.shuffle ? "Shuffle is on" : "Shuffle is off");
        int r = player.queue.repeat;
        repeat.setImageResource(r == Queue.ONE ? R.drawable.repeat_one : R.drawable.repeat);
        repeat.setColorFilter(r == Queue.OFF ? Theme.fade(theme.text, .55f) : theme.accent);
        repeat.setContentDescription(r == Queue.OFF ? "Repeat is off" : r == Queue.ALL ? "Repeating all songs" : "Repeating this song");
        wave.accent = theme.accent; wave.rest = Theme.fade(theme.text, .32f);
        wave.invalidate();
        if (scene != null) {
            int m = motion();
            boolean calm = m == STILL || m == AUTO && noAnimations();
            scene.set(theme, visible && on, open, calm, m == AUTO && saving());
            if (calm && m == AUTO && on && visible && !theme.still && !prefs.getBoolean("toldStill", false)) {
                prefs.edit().putBoolean("toldStill", true).apply();
                say("The field is still because this phone's animations are off. To change it: Menu, Moving scene.");
            }
        }
        if (visible && t != null && (open || on)) listen(t);
        handler.removeCallbacks(clock);
        clock.run();
    }

    private static void same(TextView v, String s) { if (!s.contentEquals(v.getText())) v.setText(s); }

    /** Moves the position twice a second, only while the playing screen is in view. */
    private final Runnable clock = new Runnable() {
        @Override public void run() {
            int max = player.duration(), at = Math.min(player.position(), Math.max(max, 0));
            if (wave.getMax() != max) wave.setMax(max);
            same(total, time(max));
            if (!dragging) { wave.setProgress(at); same(elapsed, time(at)); }
            if (visible && open && player.playing()) handler.postDelayed(this, 500);
        }
    };

    // ---- loudness of the current song
    private void listen(Track t) {
        if (t.uri.equals(loudFor)) return;
        if (decoder != null) decoder.cancelled = true;
        loudFor = t.uri; loud = sway = null;
        wave.setLoudness(null);
        decoder = new Decoder(getApplicationContext(), t, this);
        decoder.start();
    }

    @Override public void loudness(final String uri, final float[] steps) {
        final float[] waves = Loudness.sway(steps);
        handler.post(new Runnable() { @Override public void run() { if (uri.equals(loudFor)) { loud = steps; sway = waves; wave.setLoudness(steps); } } });
    }

    static String time(int ms) {
        int s = ms / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
