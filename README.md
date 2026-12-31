### PaperWren

A small, offline music player for Android. It plays the songs in one folder you choose, over a field of grass that moves with the music.

109 KB · Android 8.0 or later · no internet · no ads or tracking · no third-party libraries

**Download:** [PaperWren 0.6 APK](https://github.com/nemesis720/paperwren/releases/download/v0.6/PaperWren-0.6.apk) · [Release notes](https://github.com/nemesis720/paperwren/releases/tag/v0.6)

**Previous versions:** [0.5.1 APK](https://github.com/nemesis720/Gust/raw/610210144c768c0786a441290f262ebe4ea67b01/releases/Gust-0.5.1.apk) · [0.5](https://github.com/nemesis720/Gust/raw/610210144c768c0786a441290f262ebe4ea67b01/releases/Gust-0.5.apk) · [0.4](https://github.com/nemesis720/Gust/raw/610210144c768c0786a441290f262ebe4ea67b01/releases/Gust-0.4.apk) · [0.3](https://github.com/nemesis720/Gust/raw/610210144c768c0786a441290f262ebe4ea67b01/releases/Gust-0.3.apk) · [0.2](https://github.com/nemesis720/Gust/raw/610210144c768c0786a441290f262ebe4ea67b01/releases/Gust-0.2.apk) · [0.1](https://github.com/nemesis720/Gust/raw/610210144c768c0786a441290f262ebe4ea67b01/releases/Gust-0.1.apk)

#### Screenshots

<table>
  <tr>
    <th>Storm</th>
    <th>Evening</th>
    <th>Night</th>
    <th>Themes and menu</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/storm.png" alt="PaperWren player in the Storm theme" width="190"></td>
    <td><img src="docs/screenshots/evening.png" alt="PaperWren player in the Evening theme" width="190"></td>
    <td><img src="docs/screenshots/night.png" alt="PaperWren player in the Night theme" width="190"></td>
    <td><img src="docs/screenshots/menu.png" alt="PaperWren menu in the Night theme, with the four themes, equalizer and album art" width="190"></td>
  </tr>
</table>

<details>
<summary>Additional app-rendered preview</summary>

![The song screen in Storm, Evening and Night, and the library in Storm](docs/preview.webp)

*Previews drawn from the app's own layout and scene, with made-up songs.*

</details>

#### Features

**Music**

- Browse by song, album, artist or playlist, and search
- Refresh to match changes in your folder
- Shuffle, repeat, and carry on from where you stopped
- Controls in the notification, on the lock screen and on headphones
- Create, rename, reorder and delete playlists
- Equalizer with presets, using the phone's own sound effects
- Album art from your files, or a picture you choose for a song or album
- Change a song's name, artist and album, only in PaperWren or in the file too (MP3 and FLAC)

**Live scene**

- Grass, wind, clouds and volumetric fog, drawn live with OpenGL
- Louder moments cross the field as waves of wind
- A seek bar shaped by the song's loudness
- Four themes that restyle the whole app: Storm, Evening, Night and Plain
- Drawing stops soon after you pause, and is simpler in battery saver
- Can be kept still, or kept moving when the phone's animations are off

#### Privacy

PaperWren can read only the folder you pick, and any picture you choose as album art. It changes a file there only when you ask it to, after you choose the folder again to allow it.

It has two permissions, both granted automatically: `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK`. They keep music playing when the app is closed and give no access to your data. The build fails if this list changes.

Playlists, album art you chose, and names saved only in PaperWren, are deleted if you uninstall the app.

#### Changes

**0.6**

- New name and icon: Gust is now PaperWren. It installs over Gust and keeps your playlists and settings

**0.5.1**

- Fixed clouds that broke into sharp triangles on some phones

**0.5**

- Added an equalizer with six presets and a slider for each band your phone offers
- Added album art: PaperWren shows the picture inside a song, and you can choose your own for a song or a whole album
- The scene keeps moving in battery saver, with fewer frames, instead of freezing
- Added Moving scene to the menu, to keep the field moving when the phone's animations are off, or to keep it still
- Fixed parts of the scene that some graphics chips could draw wrongly or not at all
- Phones that find the scene too heavy now draw it smaller instead of stuttering

**0.4**

- Added a refresh button that says what was added, removed, moved or updated
- PaperWren checks the folder by itself when you come back to the app
- Songs you move or rename keep their playlists and edited names

**0.3**

- Added playlists
- Added editing of song details, in PaperWren or in MP3 and FLAC files
- Added renaming of a whole artist or album inside PaperWren
- Fixed songs that could leave the seek bar as a flat line, such as high-resolution files
- The seek bar now fills in while a song is being read, and appears at once next time

**0.2**

- Redrew the scene with denser, uneven grass, winds from several directions and volumetric fog
- The song now moves across the field as waves
- Themes now change the whole app, and each scene has its own weather
- Added the scene to the library, and a theme picker with previews
- Raised the frame rate from 30 to up to 60 a second

**0.1**

- First version: folder library, search, background playback, shuffle and repeat, live grass scene and four themes

#### Build

On Ubuntu 24.04:

```sh
sudo apt install aapt apksigner zipalign android-framework-res dalvik-exchange libandroid-23-java default-jdk
./build.sh
```

This runs the tests and makes `gust.apk`, signed with a test key and named "PaperWren test", so it installs beside PaperWren. The test key is kept in `~/.gust-signing`, so each test build updates the last.

Releases use one key, and the build stops if a different one is given. The "Release PaperWren" workflow can make them once the key is in the repository's Actions secrets.

#### Acknowledgement

The developer acknowledges the usage of Claude code for coding assistance.

#### Licence

[GPL-3.0](LICENSE)
