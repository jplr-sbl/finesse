# Player

An Android music player built for local collections on an SD card or internal storage. Player runs on Android 9 and newer, targets Android 15, and uses Kotlin, Jetpack Compose and Media3.

**[Download Player.apk](https://github.com/jplr-sbl/finesse/raw/refs/heads/main/downloads/Player.apk)** · [Source ZIP](https://github.com/jplr-sbl/finesse/archive/refs/heads/main.zip)

## First use

1. Download the APK on your phone. Open the download and allow that app to install it if Android prompts you.
2. Open **Player → Add folder**. In the Android picker, choose your SD card, open its Music folder, and tap **Use this folder → Allow**. Add more folders in Settings. Songs begin appearing during the scan.
3. Tap a song to play the visible list from that point. Use the three-dot menu for **Play next** or **Add to queue**. Hold a song to start a multi-selection.
4. Tap the mini-player for Now Playing. **Tools** opens speed, A–B loop, sleep and equalizer controls. Synced lyrics accept a same-name .lrc next to the audio file. ID3v2.3/2.4 unsynchronized lyrics are supported for MP3.
5. Open Settings with the sliders icon. Choose Sleeve, OLED or Studio, preview with your covers, change the accent, control the layout and save named presets.

## Search and online music

Local search works in airplane mode. Embedded art takes priority over folder images. Search online is opt-in. MusicBrainz supplies catalog entries; the Cover Art Archive supplies optional release artwork. Recording metadata is cached. View a result's details to confirm a local file, review individual corrections or preview an alternate cover. Saved matches and corrections live in Player. Player never writes tags into your audio files.

Jamendo streaming needs a registered API client ID. Add yours under **Settings → Online music → Jamendo streaming**. MusicBrainz and local playback need no credentials. Full-track streaming is limited to audio supplied by the provider. MusicBrainz-only results show recording details, album track lists and official listening links when present. Enable Wi-Fi-only streaming in Settings if desired.

## Files, playback and backups

Player stores its index in SQLite and retains read access to the music folders you select. An unavailable folder can be relinked by tapping it in Settings. For a moved collection, select the corresponding folder with the same relative track paths. Library state includes playlists, favorites, history, pins, custom art and saved matches. An exported backup omits audio files, the Jamendo client ID and Android permission grants. Export and import M3U playlists from Playlists. Player reports ambiguous filenames and missing paths during import.

Playback uses a MediaSessionService for media controls, audio focus and background playback. EQ bands and presets depend on the audio output. Decoding support depends on the Android media codecs. Remove or add a home-screen widget using your launcher's usual widget picker.

## Build and verification

Use JDK 17 and an Android SDK with platform 35. Open the root project in Android Studio or run the wrapper.

```sh
./gradlew testDebugUnitTest assembleDebug
./gradlew connectedDebugAndroidTest
./gradlew assembleStandalone
```

The standalone variant shrinks code/resources and uses the local Android development signing key for sideloading. Debug APKs are under `app/build/outputs/apk/debug/`. Independent builds use the builder's signing identity; updates require the same signer. The repository download is the signed build produced for this project.

The JVM suite exercises search and playlist matching with 1,200 synthetic entries, recording-version distinctions and synced-lyrics parsing. The device suite inserts an original generated MP3 into a temporary music folder and checks scanning, embedded cover extraction, tags, Media3 playback, playlist backup restoration and unavailable-file handling. The fixture is a synthesized tone with generated artwork. Workflow results are available under Actions.

## Player 1.1 discovery

Daily Mix, Song Radio, Rediscover, Never Played and monthly listening recaps work offline. Tap a song’s menu to start radio. Adjust Familiar / Surprise me, tune individual picks, or save a mix as a playlist. Smart shuffle and autoplay defaults are in Settings. Queue also has a session-only autoplay switch. Recap time and skip tracking start with this version.

The 1.1 download installs alongside 1.0 because it uses a new signing identity. Export your backup from the old app, restore it in 1.1 and reselect your music folder to carry your library preferences over.

## Player 1.2 appearance

Home has swipeable cover cards for Daily Mix, Song Radio, artist mixes ranked using listening history and collection size, Rediscover and Never Played. In Settings → Appearance, choose Aurora, Midnight, Ember, Album glow, Photo or Solid. Use the intensity slider to preview your choice. Background choices and custom photos are included in presets and backups. This build installs alongside 1.1. Export your old backup and import it into the new app, then reselect your music folder.

## Player 1.3 mobile layout

Home starts with two-column shortcuts, followed by mixes and listening history. Search includes shortcuts into albums, artists, genres and folders. The mini-player shows track progress and uses a color sampled from its cover. The Now Playing screen uses a cover-tinted backdrop with track information and playback controls below the artwork. The appearance presets and photo backgrounds are still in Settings.

The published APK installs alongside 1.2. Export a backup from your installed version before importing it into 1.3 and reselecting the music folder.

## Player 1.4 listening tools

- Create a smart playlist from Playlists, then set a search filter, a recent-play exclusion and a track limit. The selection refreshes daily.
- Use Home → Modes to save and recall your current background and EQ with a playlist or library filter.
- Open an artist to browse their albums and editions. Open a playlist’s menu for the cover designer.
- Settings → Listening contains library cleanup, local crossfade, adaptive PCM volume leveling and Now Playing options. The optional waveform uses decoded audio without microphone access.
- Swipe Now Playing between Artwork, Lyrics and Queue. Change the placement of the playback controls in Settings.

The 1.4 APK installs alongside earlier builds. Export and restore a Player backup to move settings and playlists, then reselect your music folder.

## Player 1.5 offline tools

Analyze local audio from Settings → Listening to populate High Energy, Late Night and Deep Cuts. The analysis estimates tempo and energy from a short sample and runs on the phone. Playlists support folders and Home pinning. Customize song swipes under Listening. The SD-card scan report suggests likely moves for review. The recap can be shared as a PNG. Android media controls offer Song Radio where the system displays the custom action.

Install 1.5 alongside earlier versions and migrate via a Player backup. Keep the release application ID and private signing identity for future updates. CI builds and tests the unsigned standalone APK. Sign it privately before replacing the public download.

## Player 1.6

Music Map and Listen Again are on Home. Long-press to select exactly three songs, then tap Mix. Search offers filters and saved searches. The Playlists tab has an overlap view, and the playlist and album screens have bulk editing and artwork tools.

Settings includes Home editing, theme colors, mini-player options, Bluetooth profiles, waveform and jump controls, and missing-folder recovery. Bluetooth profiles apply when Android reports one connected Bluetooth media output. Audio analysis can be paused between tracks. Now Playing has a two-pane landscape layout. Daily Mix and individual playlists can be pinned to compatible launchers as shortcuts or widgets. Backup preview supports selective merges and full restore.

Install the signed Player 1.6 APK over 1.5. Both use the same release application ID and signing certificate.
