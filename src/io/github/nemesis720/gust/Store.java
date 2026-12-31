package io.github.nemesis720.gust;

import java.io.*;
import java.util.*;

/** What you made in the app: playlists, names you changed and pictures you chose. Songs are known by their place in the folder. */
final class Store {
    static final class Edit {
        final String title, artist, album;
        Edit(String title, String artist, String album) { this.title = title; this.artist = artist; this.album = album; }
    }

    private static final int VERSION = 1;
    private final File file;
    /** Replaced on every change and never edited, so other threads can read it. */
    volatile Map<String, Edit> edits = new HashMap<String, Edit>();
    /** Song to the name of its picture. Replaced and never edited, like the names. */
    volatile Map<String, String> covers = new HashMap<String, String>();
    private final LinkedHashMap<String, List<String>> lists = new LinkedHashMap<String, List<String>>();

    Store(File file) { this.file = file; load(); }

    // ---- names
    /** All changes at once. A null edit goes back to what the file says. */
    void edit(Map<String, Edit> changes) {
        Map<String, Edit> next = new HashMap<String, Edit>(edits);
        for (Map.Entry<String, Edit> e : changes.entrySet()) if (e.getValue() == null) next.remove(e.getKey()); else next.put(e.getKey(), e.getValue());
        edits = next;
        save();
    }

    /** Null goes back to the picture in the file. */
    void cover(Collection<String> ids, String name) {
        Map<String, String> next = new HashMap<String, String>(covers);
        for (String id : ids) if (name == null) next.remove(id); else next.put(id, name);
        covers = next;
        save();
    }

    // ---- playlists
    List<String> names() { return new ArrayList<String>(lists.keySet()); }
    List<String> songs(String name) { List<String> l = lists.get(name); return l == null ? new ArrayList<String>() : new ArrayList<String>(l); }
    boolean has(String name) { for (String n : lists.keySet()) if (n.equalsIgnoreCase(name)) return true; return false; }

    boolean create(String name) {
        if (name.isEmpty() || has(name)) return false;
        lists.put(name, new ArrayList<String>());
        save();
        return true;
    }

    boolean rename(String from, String to) {
        if (to.isEmpty() || !lists.containsKey(from) || !from.equalsIgnoreCase(to) && has(to)) return false;
        LinkedHashMap<String, List<String>> next = new LinkedHashMap<String, List<String>>();
        for (Map.Entry<String, List<String>> e : lists.entrySet()) next.put(e.getKey().equals(from) ? to : e.getKey(), e.getValue());
        lists.clear();
        lists.putAll(next);
        save();
        return true;
    }

    void delete(String name) { lists.remove(name); save(); }

    /** Adds the songs that are not in the list yet, and says how many that was. */
    int add(String name, Collection<String> ids) {
        List<String> l = lists.get(name);
        if (l == null) return 0;
        Set<String> in = new HashSet<String>(l);
        int n = 0;
        for (String id : ids) if (in.add(id)) { l.add(id); n++; }
        save();
        return n;
    }

    void remove(String name, String id) { List<String> l = lists.get(name); if (l != null && l.remove(id)) save(); }

    /** Swaps two songs of a list. */
    void swap(String name, String a, String b) {
        List<String> l = lists.get(name);
        int i = l == null ? -1 : l.indexOf(a), j = l == null ? -1 : l.indexOf(b);
        if (i < 0 || j < 0) return;
        Collections.swap(l, i, j);
        save();
    }

    /** Files were moved or renamed: their playlists, names and pictures follow them. */
    void move(Map<String, String> places) {
        Map<String, String> art = new HashMap<String, String>(covers);
        Map<String, Edit> next = new HashMap<String, Edit>(edits);
        for (Map.Entry<String, String> e : places.entrySet()) {
            Edit was = next.remove(e.getKey());
            if (was != null) next.put(e.getValue(), was);
            String picture = art.remove(e.getKey());
            if (picture != null) art.put(e.getValue(), picture);
            for (List<String> l : lists.values()) {
                int i = l.indexOf(e.getKey());
                if (i >= 0 && !l.contains(e.getValue())) l.set(i, e.getValue());
            }
        }
        edits = next; covers = art;
        save();
    }

    // ---- file
    private void save() {
        File tmp = new File(file.getPath() + ".new");
        try {
            FileOutputStream raw = new FileOutputStream(tmp);
            DataOutputStream o = new DataOutputStream(new BufferedOutputStream(raw));
            try {
                o.writeInt(VERSION);
                o.writeInt(edits.size());
                for (Map.Entry<String, Edit> e : edits.entrySet()) {
                    o.writeUTF(e.getKey()); o.writeUTF(e.getValue().title); o.writeUTF(e.getValue().artist); o.writeUTF(e.getValue().album);
                }
                o.writeInt(lists.size());
                for (Map.Entry<String, List<String>> e : lists.entrySet()) {
                    o.writeUTF(e.getKey()); o.writeInt(e.getValue().size());
                    for (String id : e.getValue()) o.writeUTF(id);
                }
                o.writeInt(covers.size());               // from 0.5 on; older versions stop reading before it
                for (Map.Entry<String, String> e : covers.entrySet()) { o.writeUTF(e.getKey()); o.writeUTF(e.getValue()); }
                o.flush();
                raw.getFD().sync();
            } finally { o.close(); }
            if (!tmp.renameTo(file)) throw new IOException("rename");
        } catch (IOException e) { tmp.delete(); }
    }

    private void load() {
        if (!file.exists()) return;
        try {
            DataInputStream i = new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
            try {
                if (i.readInt() != VERSION) return;
                Map<String, Edit> e = new HashMap<String, Edit>();
                for (int n = i.readInt(); n > 0; n--) e.put(i.readUTF(), new Edit(i.readUTF(), i.readUTF(), i.readUTF()));
                edits = e;
                for (int n = i.readInt(); n > 0; n--) {
                    List<String> l = new ArrayList<String>();
                    String name = i.readUTF();
                    for (int k = i.readInt(); k > 0; k--) l.add(i.readUTF());
                    lists.put(name, l);
                }
                Map<String, String> c = new HashMap<String, String>();
                for (int n = i.readInt(); n > 0; n--) c.put(i.readUTF(), i.readUTF());
                covers = c;
            } finally { i.close(); }
        } catch (IOException e) { /* keep what could be read */ }
    }
}
