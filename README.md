# Isai — music player for the songs on your phone

A dark, Spotify-style music player for Android (Pixel) that plays the audio files already on your phone: Music, Downloads, WhatsApp Audio, recordings. No account, no internet, no ads.

## Features
- **Home**: greeting, quick tiles (Liked songs, Recently added, Most played, your biggest folders) and "Made from your songs" mixes (Shuffle all, one mix per top artist)
- **Search**: by song, artist, album or folder
- **Your library**: Songs, Liked, Artists, Albums and Folders, with Shuffle play
- **Now playing**: big album art, seek bar, shuffle, previous / play-pause / next, repeat (all / one), like
- **Mini player** above the bottom bar
- **Background playback** with notification and lock-screen controls, Bluetooth/headphone buttons, auto-pause on calls and when headphones are unplugged
- Real album art from your files when they have it; coloured tiles otherwise

## Build the APK on GitHub
1. Create a new private repository (e.g. `Isai`) and upload everything in this folder.
2. If the `.github` folder doesn't upload, use **Add file → Create new file**, name it `.github/workflows/build-apk.yml` and paste in the contents of that file.
3. **Actions → Build APK** → when it's green, download **Isai-apk** from Artifacts → `app-debug.apk`.
4. Install it on the phone and allow **Music and audio** access when asked.
