package io.github.nemesis720.gust;

final class Track {
    String uri, id;                                   // id: its place in the folder, the same however the folder was opened
    String name = "";                                // the file's name, only while scanning
    String title, artist = "", album = "";            // what the app shows
    String fileTitle, fileArtist = "", fileAlbum = "";// what the file says
    int ms, number;
    long size, modified;
    boolean tagged;

    void says(String title, String artist, String album) { this.title = fileTitle = title; this.artist = fileArtist = artist; this.album = fileAlbum = album; }

    Track copy() {
        Track t = new Track();
        t.uri = uri; t.id = id; t.says(fileTitle, fileArtist, fileAlbum);
        t.ms = ms; t.number = number; t.size = size; t.modified = modified; t.tagged = tagged;
        return t;
    }

    /** The same song with the names you gave it. */
    Track shown(Store.Edit e) {
        Track t = copy();
        if (e != null) { t.title = e.title; t.artist = e.artist; t.album = e.album; }
        return t;
    }
}
