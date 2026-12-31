### Gust

A small, offline music player for Android. It plays the songs in one folder you choose, over a field of grass that moves with the music.

92 KB · Android 8.0 or later · no internet · no ads or tracking · no third-party libraries

**Download:** [Gust 0.4 APK](https://github.com/nemesis720/Gust/raw/main/releases/Gust-0.4.apk) · [0.3](https://github.com/nemesis720/Gust/raw/main/releases/Gust-0.3.apk) · [0.2](https://github.com/nemesis720/Gust/raw/main/releases/Gust-0.2.apk) · [0.1](https://github.com/nemesis720/Gust/raw/main/releases/Gust-0.1.apk)

#### Screenshots

<table>
  <tr>
    <th>Storm</th>
    <th>Evening</th>
    <th>Night</th>
    <th>Music library</th>
  </tr>
  <tr>
    <td><img src="docs/screenshots/storm.png" alt="Gust player in the Storm theme" width="190"></td>
    <td><img src="docs/screenshots/evening.png" alt="Gust player in the Evening theme" width="190"></td>
    <td><img src="docs/screenshots/night.png" alt="Gust player in the Night theme" width="190"></td>
    <td><img src="docs/screenshots/library.png" alt="Gust music library in the Night theme" width="190"></td>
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
- Change a song's name, artist and album, only in Gust or in the file too (MP3 and FLAC)

**Live scene**

- Grass, wind, clouds and volumetric fog, drawn live with OpenGL
- Louder moments cross the field as waves of wind
- A seek bar shaped by the song's loudness
- Four themes that restyle the whole app: Storm, Evening, Night and Plain
- Drawing stops soon after you pause; battery saver shows a still picture

#### Privacy

Gust can read only the folder you pick. It changes a file there only when you ask it to, after you choose the folder again to allow it.

It has two permissions, both granted automatically: `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK`. They keep music playing when the app is closed and give no access to your data. The build fails if this list changes.

Playlists, and names saved only in Gust, are deleted if you uninstall the app.

#### Changes

**0.4**

- Added a refresh button that says what was added, removed, moved or updated
- Gust checks the folder by itself when you come back to the app
- Songs you move or rename keep their playlists and edited names

**0.3**

- Added playlists
- Added editing of song details, in Gust or in MP3 and FLAC files
- Added renaming of a whole artist or album inside Gust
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

This runs the tests and makes `gust.apk`, signed with a throwaway test key. Set `KEYSTORE` and `KEYSTORE_PASSWORD` to use your own.

#### Licence

[GPL-3.0](LICENSE)
