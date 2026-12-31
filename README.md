# Material Radio

An English-language Android radio player for direct stream URLs. Save stations, set a sleep timer and see how much time you spend listening to each station. No account required.

**[Download Material Radio 1.2.0](https://github.com/Enoogo/material-radio/releases/download/v1.2.0/Material-Radio-1.2.0.apk)** · [Release notes](https://github.com/Enoogo/material-radio/releases/tag/v1.2.0) · Android 7.0 and up

<p align="center">
  <img src="docs/playing.png" width="31%" alt="BBC World Service playing, with Pause and Stop controls at the bottom">
  <img src="docs/settings.png" width="31%" alt="Playback and appearance settings with History immediately above Data">
  <img src="docs/week.png" width="31%" alt="Sample week with three stations stacked by listening time for each day">
</p>

All screenshots are from the Android 17 emulator. The multi-station charts use sample sessions in a separate test installation. The single-station history below comes from playing the live BBC stream in the signed release. The download starts with an empty history.

## Start listening

1. Tap **BBC World Service** in **Stations**. Allow notifications if you want to resume from the notification shade after pausing.
2. To try another station, paste its direct audio address in **Stream URL** and tap **Play**. Prefer HTTPS. A station's web page may not be an audio stream.
3. Tap **Add station** to save a URL. Both the name and note are optional. Use the three-dot menu on a saved station to edit or delete it.

BBC World Service is added only once. It can be renamed, exported or deleted like any other station. If you delete it, restarting the app leaves it deleted.

## Read your listening history

Open **Settings → History → Listening history**. Choose **Day**, **Week**, **Month** or **Year**. Tap the date to jump to a different date or use the arrows to move by one period. Weeks start on Monday.

| Day · hours | Week · weekdays | Month · dates | Year · months |
| --- | --- | --- | --- |
| ![Day chart](docs/day.png) | ![Week chart](docs/week.png) | ![Month chart](docs/month.png) | ![Year chart](docs/year.png) |

Each bar shows the total for that hour, day or month. The colors divide it by station. The same URL keeps its color across views. **Tap a bar** to see the total and individual durations. In the example below the 08:00–09:00 bar contains 6m 32s, 8m 56s and 10m 32s, for a total of 26 minutes.

<p align="center">
  <img src="docs/detail.png" width="36%" alt="Selected hour with three example stations adding up to 26 minutes">
  <img src="docs/realhistory.png" width="36%" alt="Actual BBC playback on the emulator with three start and end time pairs">
</p>

Tap a station below the chart to expand its sessions. The newest appears first. Times use the local clock. Pausing, switching stations, buffering or losing audio focus ends the current segment. A session that crosses midnight contributes only the portion that falls inside the selected period.

History is stored on your device. A checkpoint is saved every minute during playback, so a forced shutdown can lose the most recent part of a session. Station CSV files and Android backups exclude history.

## Playback and battery

Open **Settings** from the gear at the top right. Tap the circled **i** beside a setting to read its explanation.

| Setting | How it works |
| --- | --- |
| **Auto-stop** | Tap the time to set a duration. Tap the dial for five-minute steps or drag for individual minutes. Pausing freezes the timer. Set 00:00 to turn it off. |
| **Scheduled play** | Choose a local time to start the selected stream every day. Allow **Alarms & reminders** when prompted. |
| **Auto-reconnect** | Off by default. Enable it to retry an interrupted stream. |
| ↳ **Retry interval** | The first retry is **Immediately** by default. Select **5 seconds** to wait. Repeated failures gradually increase the delay up to one minute. |
| **Player at bottom** | Keep the player below the station list or move it above the URL field. |

<p align="center">
  <img src="docs/clock.png" width="31%" alt="Material clock dial for a 30-minute sleep timer">
  <img src="docs/interval.png" width="31%" alt="Retry interval with Immediately selected">
  <img src="docs/themes.png" width="31%" alt="Amber selected in the theme color picker">
</p>

**Pause** closes the stream, releases audio focus and the playback wake lock, and stops the foreground service. Android can display a quiet notification with **Resume** and **Stop**. Resume reconnects to the live stream. Stop also dismisses the notification and clears the current timer. A daily alarm you enabled remains scheduled.

If your audio output disconnects, the app responds to Android’s audio route warning by pausing. For automatic pause when you remove Pixel Buds, check [Google’s in-ear detection settings](https://support.google.com/googlepixelbuds/answer/9642984?hl=en).

## Appearance and shortcuts

**Amber** is the default theme. Red, Blue, Green, Rose and Purple are also available. Light and dark modes follow the phone. The app drawer icon is a black radio on cream.

On Android 8 or later, use **Home screen icon** to create or update a pinned shortcut. Choose a photo or file, or reuse your saved image. Your launcher may ask you to confirm adding the shortcut.

The indented **Image storage** setting is remembered. **Use once** is the default and leaves any earlier copy intact. **Keep a small copy** saves a square 432 × 432 image in app storage for later reuse. Neither choice changes your original image.

<p align="center">
  <img src="docs/shortcut.png" width="31%" alt="Home screen icon menu with choose and reuse options">
  <img src="docs/storage.png" width="31%" alt="Persistent image storage setting with Keep a small copy selected">
  <img src="docs/editor.png" width="31%" alt="Station editor with required URL and optional name and note">
</p>

## Import or export stations

Under **Settings → Data**, tap **Export CSV** and choose a destination. To move your stations from a previous app, export them there first, then use **Import CSV** here. Matching URLs are updated. New URLs are added. The two apps keep separate listening histories.

The file uses UTF-8. Quote fields containing commas, quotation marks or line breaks. The [starter CSV](app/src/main/res/raw/stations.csv) is also a working example.

```csv
name,url,note
BBC World Service,https://stream.live.vc.bbcmedia.co.uk/bbc_world_service,
```

## Build and verify

The application ID is `com.enoogo.materialradio`. Use JDK 17, Android SDK 35 and the included Gradle 8.13 wrapper.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease
```

On Windows, use `gradlew.bat`. Debug builds have a separate `.debug` application ID. Local release builds are unsigned unless `RADIO_KEYSTORE` points to a private keystore with alias `materialradio` and `RADIO_STORE_PASSWORD` supplies its password. Keep these credentials outside version control.

The published APK uses a dedicated release certificate. Verify with `apksigner verify --verbose --print-certs`. The signing certificate’s SHA-256 fingerprint is

```text
5a262ca249a7053c871e99c2d69bf2b889a4933cf61b36d7a766200f5f0e936f
```

The interface uses Material Design 3 and [Material Symbols](https://developers.google.com/fonts/docs/material_symbols). The symbols are distributed under the [Apache License 2.0](LICENSE-Material-Symbols.txt).
