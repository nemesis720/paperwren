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
import java.util.*;

/** Two screens: the library, and the field with the song that is playing. */
public final class MainActivity extends Activity implements Library.Listener, Player.Listener, Decoder.Done {
    private static final int PICK = 1;
    private static final int SONGS = 0, ALBUMS = 1, ARTISTS = 2;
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
    private String group;                     // the opened album or artist
    private Decoder decoder;
    private String loudFor;
    private float[] loud, sway;
    private float heard;                      // smooth playing position, in ms
    private long heardAt;

    private FrameLayout root;
    private LinearLayout shelf, bar, empty;
    private FrameLayout stage;
    private SceneView scene;
    private ListView listView;
    private final Rows rows = new Rows();
    private TextView heading, status, emptyText, emptyButton, barTitle, barArtist, title, artist, elapsed, total;
    private final TextView[] tabs = new TextView[3];
    private LinearLayout tabRow;
    private EditText search;
    private ImageView back, find, barPlay, playButton, shuffle, repeat;
    private WaveBar wave;
    private boolean dragging;

    @Override protected void onCreate(Bundle state) {
        setTheme(Theme.saved(this).style);
        super.onCreate(state);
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
        if (state != null) { tab = state.getInt("tab"); group = state.getString("group"); }
        showStage((state != null && state.getBoolean("open") || getIntent().getBooleanExtra("playing", false)) && player.track() != null);
        refreshList();
        playerChanged();
        if (library.folder() != null) library.scan();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); if (i.getBooleanExtra("playing", false) && player.track() != null) showStage(true); }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putBoolean("open", open); b.putInt("tab", tab); b.putString("group", group); }
    @Override protected void onStart() { super.onStart(); visible = true; if (scene != null) scene.onResume(); playerChanged(); }
    @Override protected void onStop() {
        visible = false;
        handler.removeCallbacks(clock);
        if (scene != null) { scene.stop(); scene.onPause(); }
        player.save();
        super.onStop();
    }
    @Override protected void onDestroy() {
        if (decoder != null) decoder.cancelled = true;
        if (library.listener == this) library.listener = null;
        if (player.listener == this) player.listener = null;
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (open) showStage(false);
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
        ImageView more = button(R.drawable.more, "Menu", 48, new View.OnClickListener() { @Override public void onClick(View v) { menu(); } });
        top.addView(back); top.addView(heading, fill(0, WRAP, 1)); top.addView(search, fill(0, px(52), 1)); top.addView(find); top.addView(more);
        shelf.addView(top);

        tabRow = box(LinearLayout.HORIZONTAL);
        tabRow.setPadding(px(8), 0, px(8), px(4));
        String[] names = {"Songs", "Albums", "Artists"};
        for (int i = 0; i < 3; i++) {
            final int me = i;
            TextView t = tabs[i] = text(15, theme.soft, false);
            t.setText(names[i]); t.setGravity(Gravity.CENTER); t.setMinHeight(px(48)); t.setPadding(px(12), 0, px(12), 0);
            t.setPadding(px(18), 0, px(18), 0); t.setMinHeight(px(40));
            t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { tab = me; group = null; refreshList(); listView.setSelection(0); } });
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(WRAP, px(40)); at.leftMargin = px(4); at.topMargin = at.bottomMargin = px(4);
            tabRow.addView(t, at);
        }
        shelf.addView(tabRow);

        status = text(13, theme.soft, false);
        status.setPadding(px(20), px(2), px(20), px(8));
        shelf.addView(status);

        FrameLayout body = new FrameLayout(ui);
        listView = new ListView(ui);
        listView.setDivider(null); listView.setAdapter(rows); listView.setFastScrollEnabled(true); listView.setSelector(ripple(false));
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() { @Override public void onItemClick(AdapterView<?> a, View v, int i, long id) { rows.tapped(i); } });
        body.addView(listView);
        empty = box(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER); empty.setPadding(px(36), 0, px(36), px(40));
        emptyText = text(16, theme.soft, false);
        emptyText.setSingleLine(false); emptyText.setGravity(Gravity.CENTER); emptyText.setLineSpacing(0, 1.25f);
        emptyButton = text(16, theme.ink, false);
        emptyButton.setText("Choose music folder"); emptyButton.setGravity(Gravity.CENTER); emptyButton.setPadding(px(26), px(14), px(26), px(14));
        emptyButton.setBackground(pill(theme.accent, 26));
        emptyButton.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pick(); } });
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(WRAP, WRAP); gap.topMargin = px(24);
        empty.addView(emptyText); empty.addView(emptyButton, gap);
        body.addView(empty, new FrameLayout.LayoutParams(MATCH, MATCH));
        shelf.addView(body, fill(MATCH, 0, 1));

        bar = box(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL); bar.setBackground(pill(Theme.fade(theme.panel, .94f), 20)); bar.setPadding(px(20), px(10), px(8), px(10));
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

    /** Themes and folder actions. It stays open while you try themes on. */
    private void menu() {
        Dialog d = new Dialog(this, R.style.Sheet);
        fillSheet(d);
        Window w = d.getWindow();
        w.setGravity(Gravity.BOTTOM);
        w.setLayout(MATCH, WRAP);
        d.show();
    }

    private void fillSheet(final Dialog d) {
        LinearLayout l = box(LinearLayout.VERTICAL);
        GradientDrawable back = new GradientDrawable(); back.setColor(theme.panel); back.setCornerRadius(px(26));
        l.setBackground(back);
        l.setPadding(px(20), px(22), px(20), px(14));
        TextView head = text(20, theme.text, true);
        head.setText("Theme"); head.setPadding(px(4), 0, 0, px(14));
        l.addView(head);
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
        if (library.folder() != null) {
            sheetRow(l, "Look for new songs", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); library.scan(); } });
            sheetRow(l, "Change music folder", new View.OnClickListener() { @Override public void onClick(View v) { d.dismiss(); pick(); } });
        }
        FrameLayout edge = new FrameLayout(ui);
        edge.setPadding(px(10), 0, px(10), px(10));
        edge.addView(l);
        d.setContentView(edge);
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

    @Override public void libraryChanged() { refreshList(); }

    private void refreshList() {
        boolean searching = search.getVisibility() == View.VISIBLE;
        List<Track> all = library.tracks;
        rows.show(all, searching ? search.getText().toString().trim() : null, searching ? SONGS : tab, searching ? null : group);
        heading.setText(group != null ? group : "Gust");
        heading.setVisibility(searching ? View.GONE : View.VISIBLE);
        back.setVisibility(searching || group != null ? View.VISIBLE : View.GONE);
        find.setVisibility(searching || all.isEmpty() ? View.GONE : View.VISIBLE);
        tabRow.setVisibility(searching || group != null || all.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < 3; i++) { tabs[i].setTextColor(i == tab ? theme.ink : theme.text); tabs[i].setSelected(i == tab); tabs[i].setBackground(pill(i == tab ? theme.accent : Theme.fade(theme.ink, .35f), 20)); }
        int n = rows.getCount();
        String what = rows.groups != null ? (tab == ALBUMS ? (n == 1 ? " album" : " albums") : (n == 1 ? " artist" : " artists")) : n == 1 ? " song" : " songs";
        status.setText(library.scanning ? "Reading your folder…  " + all.size() + " songs" : n + what);
        status.setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);
        empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        emptyButton.setVisibility(all.isEmpty() && !library.scanning ? View.VISIBLE : View.GONE);
        emptyText.setText(library.folder() == null ? "Choose the folder your music is in.\nGust can read that folder and nothing else on your phone."
                : all.isEmpty() && library.scanning ? "Reading your folder…"
                : all.isEmpty() && library.folderLost ? "Gust can't open your music folder any more. It may have been moved or deleted."
                : all.isEmpty() ? "There are no songs in this folder." : "No songs match.");
    }

    /** Songs, or the names of albums and artists. */
    private final class Rows extends BaseAdapter {
        private List<Track> songs = new ArrayList<Track>();
        List<String> groups;
        private Map<String, Integer> sizes = new HashMap<String, Integer>();

        private String key(Track t, int by) { String s = by == ALBUMS ? t.album : t.artist; return s.isEmpty() ? (by == ALBUMS ? "Unknown album" : "Unknown artist") : s; }

        void show(List<Track> all, String query, int by, String only) {
            groups = null; songs = new ArrayList<Track>(); sizes.clear();
            if (by != SONGS && only == null) {
                Set<String> names = new TreeSet<String>(new Comparator<String>() {
                    final java.text.Collator c = java.text.Collator.getInstance();
                    @Override public int compare(String a, String b) { int k = c.compare(a, b); return k != 0 ? k : a.compareTo(b); }
                });
                for (Track t : all) { String k = key(t, by); names.add(k); Integer n = sizes.get(k); sizes.put(k, n == null ? 1 : n + 1); }
                groups = new ArrayList<String>(names);
            } else {
                String q = query == null ? "" : query.toLowerCase(Locale.getDefault());
                for (Track t : all) {
                    if (only != null && by != SONGS && !key(t, by).equals(only)) continue;
                    if (!q.isEmpty() && !(t.title + "\n" + t.artist + "\n" + t.album).toLowerCase(Locale.getDefault()).contains(q)) continue;
                    songs.add(t);
                }
                if (only != null && by == ALBUMS) Collections.sort(songs, new Comparator<Track>() { @Override public int compare(Track a, Track b) { return Integer.compare(a.number, b.number); } });
            }
            notifyDataSetChanged();
        }

        void tapped(int i) {
            if (groups != null) { group = groups.get(i); refreshList(); listView.setSelection(0); return; }
            if (search.getVisibility() == View.VISIBLE) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
            player.play(songs, i);
            showStage(true);
        }

        @Override public int getCount() { return groups != null ? groups.size() : songs.size(); }
        @Override public Object getItem(int i) { return groups != null ? groups.get(i) : songs.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup parent) {
            LinearLayout l = (LinearLayout) v;
            if (l == null) {
                l = box(LinearLayout.VERTICAL);
                l.setPadding(px(20), px(10), px(28), px(10)); l.setMinimumHeight(px(60)); l.setGravity(Gravity.CENTER_VERTICAL);
                l.addView(text(17, theme.text, false)); l.addView(text(13, theme.soft, false));
            }
            TextView a = (TextView) l.getChildAt(0), b = (TextView) l.getChildAt(1);
            if (groups != null) {
                int n = sizes.get(groups.get(i));
                a.setText(groups.get(i)); b.setText(n + (n == 1 ? " song" : " songs")); a.setTextColor(theme.text);
            } else {
                Track t = songs.get(i), now = player.track();
                a.setText(t.title);
                b.setText((t.artist.isEmpty() ? "Unknown artist" : t.artist) + (t.ms > 0 ? "  ·  " + time(t.ms) : ""));
                a.setTextColor(now != null && now.uri.equals(t.uri) ? theme.accent : theme.text);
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
        bar.setVisibility(t == null ? View.GONE : View.VISIBLE);
        rows.notifyDataSetChanged();
        if (t != null) {
            String by = t.artist.isEmpty() ? "Unknown artist" : t.artist;
            same(barTitle, t.title); same(barArtist, by); same(title, t.title);
            same(artist, t.album.isEmpty() ? by : by + "  ·  " + t.album);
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
            boolean calm = android.provider.Settings.Global.getFloat(getContentResolver(), "animator_duration_scale", 1) == 0
                    || ((PowerManager) getSystemService(POWER_SERVICE)).isPowerSaveMode();
scene.set(theme, visible && on, open, calm);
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
        decoder = new Decoder(getApplicationContext(), t.uri, this);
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
