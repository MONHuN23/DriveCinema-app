# DriveCinema

**Your own Netflix-style player for the films and series in your Google Drive.** Android phone, Android TV and
desktop (Linux and Windows).

You put your videos in a Google Drive folder; DriveCinema turns them into a library with posters, descriptions,
seasons and episodes, and plays them. There is no server and no account other than your own Google account: the
apps talk directly to Google Drive (read-only) and to TMDB for artwork.

![DriveCinema on the desktop: Home with Continue Watching](screenshots/pc-home.jpg)

> **Status: beta.** Built and used by one person so far. Expect rough edges, and please report them.

## Screenshots

### Android TV

![TV Home: Continue Watching and Top Rated](screenshots/tv-home.jpg)

| Films, with collections as one card | A series and its episodes |
| :---: | :---: |
| ![TV Films page](screenshots/tv-films.jpg) | ![TV series page](screenshots/tv-series.jpg) |

### Android phone

| Home | Series | Library |
| :---: | :---: | :---: |
| ![Phone Home](screenshots/phone-home.jpg) | ![Phone series page](screenshots/phone-series.jpg) | ![Phone Library](screenshots/phone-library.jpg) |

### Desktop

![Desktop series page](screenshots/pc-series.jpg)

<sub>Posters and backdrops come from TMDB and belong to their owners. DriveCinema comes with no films or series: it
shows what is in your own Drive and folders.</sub>

## Features

### Browse
- Library with posters, backdrops, ratings and descriptions (from TMDB), films and series with seasons.
- **Filter and sort** films and series: anime, animated or live action, and watched or not; by genre on the desktop.
- **Film collections**: films that belong together are one card in Films, with a page of their own in release order.
- **Watchlist and your own lists** of films and series, on the phone, TV and desktop.
- **Previews** (desktop and TV): rest on a film's card and it starts to play in it, muted, with sound or not at all.
  Off by default on the TV.
- **Android TV**: remote-friendly 10-foot UI. Sign in on the TV by **pairing with your phone** (PIN, local network
  only), no typing.

### Watch
- **Continue Watching**: one card per series, with **Up next** after you finish an episode.
- **Watched** marks on episodes; resume where you stopped.
- **Next Episode** button (and the remote's Next key), also offered over the end credits; it never moves on by itself.
- **Skip Intro** button on episodes whose intro times are known (from SkipDB / IntroDB, like the credits times); can be
  turned off.
- Audio track choice; Dolby (AC-3, E-AC-3), DTS and TrueHD sound on phones and TVs without their own decoder (e.g.
  Pixel), through a built-in software decoder; a clear warning when a device can't decode a video or audio format.
- **Subtitles inside the video** (e.g. the tracks of an MKV file): pick one or turn them off in the player, on the
  phone, TV and desktop.

### Your devices together
- **Sync with my devices** (optional): watch progress, watched marks and your lists follow you between your phone,
  TV and desktop, through a private app folder in your own Drive.
- **Play on TV:** pick a film or episode on the phone and it starts on the paired TV.
- **Stream from your PC:** phones, TVs and other computers at home play the videos in a desktop's local folders over
  the home network, without uploading them to Drive (pair each device once with a code; away from home only through
  a VPN such as Tailscale).

### Local folders and uploads
- Local folders as an extra source, merged with the Drive library: on desktop, and on the phone. TVs only if their
  firmware has Android's system folder picker.
- **One Folders page (desktop):** add a folder once, then switch on **Stream**, **Upload to Drive** or both for it.
  Downloads show under their real film and series names, while the files themselves stay untouched.
- **Upload to Drive (desktop, optional):** new videos go to the right Drive folder (Films / Series / Season) under the
  right name, once they have finished downloading or copying. When the app isn't sure what a file is, it asks. Uploads
  can be paused and slowed down, and wait when Drive is full.

### Names in order
- **Naming helper and Naming check:** shows how to name a film or series folder so it gets the right poster, and
  lists the folders in your library that won't match. The desktop app can create the folders on Drive for you; from the
  phone or TV you can ask it to (with **Sync with my devices** on).
- **Rename a whole series (desktop):** drop its folder or episodes on the Naming helper, or choose **Fix on Drive**,
  check the new names, and confirm. It renames on your computer or on Drive, or uploads under the right name, and the
  last batch can be undone. Files with meaningless names are recognised from what is inside them and, with your own free
  OpenSubtitles key, from their fingerprint.

DriveCinema never deletes your files, and only the desktop app renames, moves or uploads them, when you turn it on or
confirm it.

**Not yet:** subtitles in separate files (`.srt` / `.vtt` next to the video).

## 1. Prepare your Google Drive

Create a folder called **`Streaming`** with a **`Films`** and a **`Series`** folder inside:

```
Streaming/
├── Films/
│   ├── Dune Part Two (2024).mkv
│   └── Inception (2010)/
│       └── Inception.2010.1080p.mkv
└── Series/
    └── Breaking Bad/
        ├── Season 01/
        │   ├── Breaking Bad - S01E01.mkv
        │   └── Breaking Bad - S01E02.mkv
        └── Season 02/
            └── Breaking Bad - S02E01.mkv
```

- Films: `Title (Year).mkv`, or any file name in a folder named `Title (Year)`. The year is what makes the poster match.
- Episodes: `S01E02` in the name is the safest; in a series folder `02`, `E02`, `1x02` and most other ways work too.
- The apps contain the full guide as a **Help Center** (folder layout, naming, formats, sharing a library with someone). More
  detail: [`DOWNLOAD_GUIDE.md`](DOWNLOAD_GUIDE.md).

## 2. Google sign-in

DriveCinema reads Drive with Google's `drive.readonly` permission. Google treats that as a **restricted** scope, so
the app isn't verified by Google, and you'll see a **"Google hasn't verified this app"** screen when you sign in:
choose **Advanced → Go to DriveCinema** to continue. The phone and TV can't change your files on Drive.

**Sync with my devices** asks for one small extra permission when you turn it on (`drive.appdata`): a hidden folder in
your Drive that only DriveCinema can use, for your watch progress and lists.

The desktop's optional **Upload to Drive** (uploads new videos from local folders) asks for one more permission, the
full `drive` scope, and only when you turn it on or first let the Naming helper change something on Drive. It is used
to create film/show/season folders, upload new files, and rename or move episodes when you confirm their new names; it
never deletes anything on Drive or on your computer. **Remove write access** in
Library & playback takes it back (you then sign in again).

- **Ready-made downloads** (APK, `.deb`, `.rpm`, `.msi`) use the developer's Google project. It is unverified, so Google allows
  **at most 100 users in total** on it. If sign-in says the limit is reached, build DriveCinema with your own keys
  (below): it takes about 15 minutes and then nothing depends on anyone else's project.

## 3. Install

Pre-releases are on the same [Releases](../../releases) page, marked **Pre-release**.

### Android phone (Android 8 or newer)
1. Download `DriveCinema-<version>.apk` from the [Releases](../../releases) page.
2. Open it and allow installing from this source when Android asks.
3. Open DriveCinema → **Sign in with Google** → it finds your `Streaming` folder.

### Android TV / Google TV
> **On the TV you sign in with Pair with Phone.** Google's own sign-in isn't available on TVs (Google refuses it
> for this app), so sign in on the phone first, then pair the TV with it.

- Install the same APK, e.g. with the *Downloader* app, or from a computer:
  `adb connect <tv-ip>:<port>` then `adb install DriveCinema-<version>.apk`.
- On the TV choose **Pair with Phone** and enter the PIN shown on the TV in the phone app (the **cast** button at the
  top of Home). Both must be on the same Wi-Fi.

### Linux desktop (Debian/Ubuntu)
```bash
sudo apt install vlc
```
```bash
sudo apt install ./drivecinema_<version>_amd64.deb
```
VLC is required for playback. If it's missing, the app offers to install it.

### Linux desktop (Fedora)
Fedora's own VLC can't play HEVC, E-AC-3 or DTS, which most films use. Install VLC and RPM Fusion's full
codecs (the app also offers an **Install codecs** button that does this):
```bash
sudo dnf install vlc https://mirrors.rpmfusion.org/free/fedora/rpmfusion-free-release-$(rpm -E %fedora).noarch.rpm
```
```bash
sudo dnf swap ffmpeg-free ffmpeg --allowerasing
```
```bash
sudo dnf install ./DriveCinema-<version>-x86_64.rpm
```
Uninstall with `sudo dnf remove drivecinema`.

### Windows 10 / 11 (64-bit)
1. Download `DriveCinema-<version>.msi` from the [Releases](../../releases) page.
2. Double-click it. It installs for your user only, so no admin rights are needed, and adds a Start-menu entry and a
   desktop shortcut. The installer isn't code-signed, so Windows shows **"Windows protected your PC"**:
   **More info → Run anyway**.
3. Start DriveCinema → **Sign in with Google**. Your sign-in is kept in Windows Credential Manager.

A newer `.msi` updates the installed app. Uninstalling (Settings → Apps) keeps your watch history and sign-in, so a
reinstall picks them up.

VLC (64-bit) is required for playback. If it's missing, the app offers to install it with `winget`, or you can get
it from [videolan.org](https://www.videolan.org/vlc/).

## Build with your own keys

Building it yourself means using your own Google project and TMDB key, with no shared user limit. All keys go in
`local.properties` in the project root. It is git-ignored: **never commit it**.

### 1. Google Cloud project (once, about 15 minutes)

1. Open [Google Cloud Console](https://console.cloud.google.com/) → **New project** (e.g. `DriveCinema`).
2. **APIs & Services → Library** → search **Google Drive API** → **Enable**.
3. **Google Auth Platform** (older consoles: *OAuth consent screen*):
   - **Branding:** app name `DriveCinema`, your email as support and developer contact.
   - **Audience:** user type **External**, then **Publish app** (status **In production**). In *Testing* mode you
     have to sign in again every 7 days.
   - **Data access → Add or remove scopes:** add `https://www.googleapis.com/auth/drive.readonly`. For the desktop's
     optional **Upload to Drive**, also add `https://www.googleapis.com/auth/drive`, and for **Sync with my devices**
     `https://www.googleapis.com/auth/drive.appdata`. Leave the justification fields
     empty; they are only for Google's verification.
   - You don't need Google's verification for yourself: you'll see "Google hasn't verified this app" once →
     **Advanced → Go to DriveCinema**.
4. **Clients → Create client**, twice:
   - **Android** (for phone and TV):
     - package name `com.drivecinema.app`;
     - **SHA-1** of the key that signs your build:
       - **Debug builds:** run `./gradlew :app:signingReport` and copy the `SHA1` of the `debug` variant.
       - **Release builds:** run `keytool -list -v -keystore <your.jks> -alias <alias>`.
       - Create one Android client per key if you use both.
     - If sign-in on the phone fails with a "custom URI scheme" error, open the client → **Advanced settings** →
       enable **Custom URI scheme**.
   - **Desktop app** (for the desktop app): copy its **Client ID** and **Client secret**.

### 2. TMDB key (posters and descriptions)

Create a free account on [themoviedb.org](https://www.themoviedb.org/) → **Settings → API** → request a key
(personal/non-commercial use). Either the *API Key* or the *API Read Access Token* works.

### 3. `local.properties`

```properties
GOOGLE_ANDROID_CLIENT_ID=1234567890-android.apps.googleusercontent.com
GOOGLE_DESKTOP_CLIENT_ID=1234567890-desktop.apps.googleusercontent.com
GOOGLE_DESKTOP_CLIENT_SECRET=GOCSPX-...
TMDB_API_KEY=your-tmdb-key
```

The same names also work as environment variables.

### 4. Build

Requirements: JDK 17 and the Android SDK (API 36); Android Studio brings both.

- **Phone / TV (debug build, installs over USB or wireless adb):**
  ```bash
  ./gradlew :app:installDebug
  ```
- **Release APK** (signed with your own key; set `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and
  `KEY_PASSWORD` first; without them you get an unsigned APK that won't install):
  ```bash
  ./gradlew :app:assembleRelease
  ```
- **Desktop** (needs VLC: `sudo apt install vlc`): run it from source, or build and install the Linux package:
  ```bash
  ./gradlew :desktop:run
  ```
  ```bash
  ./gradlew :desktop:packageDeb
  ```
  ```bash
  sudo apt install ./desktop/build/compose/binaries/main/deb/*.deb
  ```
  For Fedora: `./gradlew :desktop:packageRpm` (needs `rpm-build`).
  On Windows: `.\gradlew.bat :desktop:packageMsi`, then run the `.msi` from `desktop\build\compose\binaries\main\msi\`.
  The Desktop client ID and secret from `local.properties` are built into the package.
- **Unit tests:**
  ```bash
  ./gradlew testDebugUnitTest :shared:test :desktop:test
  ```

The TV can also sign in without its own Google sign-in: choose **Pair with Phone** on the TV.

## Privacy

- No DriveCinema server, no analytics, no ads.
- Your Google sign-in token stays on your devices (Android Keystore; desktop: system keyring). Pairing a TV sends it
  to the TV over your local network, encrypted.
- Requests go to Google (sign-in, Drive), TMDB (titles and years of your files, to find artwork), and, while **Skip
  Intro** is on, SkipDB and IntroDB (which episode is playing). With your own OpenSubtitles key, the desktop app also
  sends OpenSubtitles the fingerprint of files it can't recognise, never their names.
- Full privacy policy: [`PRIVACY.md`](PRIVACY.md).

## Licence and credits

DriveCinema is free software under the **GNU GPL v3.0** ([`LICENSE`](LICENSE)). Libraries and their licences:
[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

This product uses the TMDB API but is not endorsed or certified by TMDB. DriveCinema is not affiliated with Google.
