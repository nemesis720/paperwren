package io.github.nemesis720.gust;

import java.util.*;

/** What is different in the folder since the last look. */
final class Changes {
    int added, removed, updated;
    /** Old place to new place, for files that were only moved or renamed. */
    final Map<String, String> moved = new HashMap<String, String>();

    Changes(Collection<Track> before, Collection<Track> now) {
        Map<String, Track> old = new HashMap<String, Track>();
        for (Track t : before) old.put(t.id, t);
        List<Track> fresh = new ArrayList<Track>();
        for (Track t : now) {
            Track k = old.remove(t.id);
            if (k == null) fresh.add(t);
            else if (k.size != -1 && (k.size != t.size || k.modified != t.modified)) updated++;      // -1: PaperWren changed it itself
        }
        // Same size and same time of change: the same file in another place, if only one fits on each side.
        Map<String, List<Track>> gone = byStamp(old.values()), come = byStamp(fresh);
        for (Map.Entry<String, List<Track>> e : gone.entrySet()) {
            List<Track> to = come.get(e.getKey());
            if (to != null && to.size() == 1 && e.getValue().size() == 1) moved.put(e.getValue().get(0).id, to.get(0).id);
        }
        added = fresh.size() - moved.size();
        removed = old.size() - moved.size();
    }

    private static Map<String, List<Track>> byStamp(Collection<Track> l) {
        Map<String, List<Track>> m = new HashMap<String, List<Track>>();
        for (Track t : l) {
            if (t.size <= 0 || t.modified <= 0) continue;
            String k = t.size + "/" + t.modified;
            if (!m.containsKey(k)) m.put(k, new ArrayList<Track>());
            m.get(k).add(t);
        }
        return m;
    }

    boolean none() { return added == 0 && removed == 0 && updated == 0 && moved.isEmpty(); }

    @Override public String toString() {
        if (none()) return "Your library is up to date";
        List<String> l = new ArrayList<String>();
        part(l, added, "added"); part(l, removed, "removed"); part(l, moved.size(), "moved"); part(l, updated, "updated");
        StringBuilder s = new StringBuilder();
        for (String p : l) s.append(s.length() == 0 ? "" : ", ").append(p);
        return s.toString();
    }

    /** "2 songs added", then just "1 removed". */
    private static void part(List<String> l, int n, String what) { if (n > 0) l.add(n + (l.isEmpty() ? n == 1 ? " song " : " songs " : " ") + what); }
}
