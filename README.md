# Gust

A small music player for Android. It plays the songs in one folder you choose, over a field of grass that moves with the loudness of the music.

- **No internet permission**, so Android blocks it from opening network connections.
- **No access to your files** beyond the folder you pick.
- **No third-party code**, ads or analytics.
- **Two permissions**, `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK`. They let music continue when the app is closed and give no access to data. `build.sh` fails if this list ever changes.

The background is noise drawn live with OpenGL: dense grass, crossing winds and ray-marched fog. It runs at up to 60 frames a second and stops a few seconds after you pause. It is a still picture when battery saver is on or animations are turned off.

## Build

`./build.sh` on Ubuntu 24.04; the packages it needs are listed at the top of the file. `tools/scene.py` renders the background in Chrome without a phone.

Requires Android 8.0 or later. Licensed under GPL-3.0.

## Downloads

- [Gust 0.2 APK](releases/Gust-0.2.apk)
- [Gust 0.1 APK](releases/Gust-0.1.apk)

Project by [Md Sakir Ahmed (nemesis720)](https://github.com/nemesis720).
