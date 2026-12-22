# Music Player

A **local** music player for Android, audiophile-oriented, with a modern and customizable interface.<br>
Personal project: no streaming, only the music files stored on the device.<br>
Only in French for now

## Goals

- Play local music (MP3, FLAC, OGG, WAV, ALAC...) reliably
- A simple, modern interface that adapts to the cover art (animated background, glass, blur)
- Audiophile features: gapless playback, ReplayGain, bit-perfect USB, equalizer, convolution
- Library tools: smart playlists, local statistics, sync through Syncthing

## Tech stack

| Area | Choice |
|---|---|
| Language / UI | Kotlin, Jetpack Compose (Material 3) |
| Playback | Media3 (ExoPlayer + MediaSession) |
| Database | Room (KSP) |
| Music scan | MediaStore |
| Advanced audio processing (later) | Rust (convolution, equalizer) through JNI / UniFFI |
| Target | Android 15 and above (`minSdk 35`) |

## Progress

Legend: ✅ works on a phone · 🧪 written, needs testing · ⬜ to do

### Phase 1: working player (MVP)

| Status | Feature |
|---|---|
| ✅ | Music scan (MediaStore) and storage in Room |
| ✅ | Track playback, in the background, notification, lock screen controls |
| ✅ | Library tabs: Tracks, Albums, Artists |
| ✅ | Album view with tracks in the right order (disc, then track number) |
| ✅ | Artist view |
| ✅ | Full-screen player (seek bar, previous, next, pause) |
| ✅ | Search (case and accent insensitive, tracks ranked by relevance) |
| ✅ | Play queue (play next, add to queue, reorder, remove) |
| ✅ | Playback resume (queue, track and position restored at launch) |
| ✅ | Playlists (create, rename, delete, add and remove tracks) |
| ⬜ | Favorites |
| 🧪 | Database cleanup when files are deleted |

### Phase 2: visual identity

- 🧪 Cover art and colors extracted from the image
- ⬜ Animated background (AGSL mesh gradient) that follows the cover
- ⬜ Selectable styles: glass, blur, solid color, AMOLED

### Phase 3: audiophile basics

- ⬜ Gapless playback and ReplayGain
- ⬜ Technical signal info (format, bitrate, sample rate)
- ⬜ Bit-perfect output to a USB DAC and an audio chain indicator
- ⬜ Parametric equalizer, AutoEq presets

### Phase 4: data

- ⬜ Local listening statistics
- ⬜ Smart playlists (never played, recently added, genre...)
- ⬜ `.lrc` lyrics, sleep timer, widget

### Phase 5: advanced

- ⬜ Syncthing sync (first a synced folder, then full integration)
- ⬜ Convolution in Rust
- ⬜ `.cue` files, per-output profiles, fake Hi-Res detection, BPM

## Code structure

```
app/src/main/java/com/local/musique/
├── MainActivity.kt          Navigation, permissions, main screen
├── data/                    Room: entities, DAOs, database
├── player/                  PlaybackService (ExoPlayer) and PlayerConnection (bridge to the UI)
├── scanner/                 MediaStoreScanner: reads the music files
└── ui/                      Compose screens (lists, details, player, queue)
```

The playback service owns the player; the UI connects to it through a `MediaController`.
The queue, current track and position are saved in the `playback_state` table.

## Build and run

1. Open the folder in **Android Studio** and wait for the Gradle sync
2. Connect an Android 15+ phone with **USB debugging** enabled
3. Select the device, then click ▶ **Run**
4. Grant access to the music on first launch

## Known limitations

- Two albums with the same name and no "album artist" tag are merged
- Artist names are not merged by letter case: inconsistent tags should be fixed in the files
- Deleted files stay in the database until the cleanup is implemented
- Cover art is not displayed yet (a placeholder is reserved in the player)
