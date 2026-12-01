<h1 align="center">Super Mario World for Wear OS</h1>

<p align="center">
  A native port of the <a href="https://github.com/snesrev/smw">snesrev/smw</a> C reimplementation of
  <em>Super Mario World</em> (SNES) to <b>Wear OS smartwatches</b>, with a phone companion app
  to send your ROM to the watch.
</p>

<p align="center">
  <a href="https://github.com/gusdslara/smw-wearos/actions/workflows/build.yml"><img alt="Build" src="https://github.com/gusdslara/smw-wearos/actions/workflows/build.yml/badge.svg"></a>
  <a href="https://github.com/gusdslara/smw-wearos/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/gusdslara/smw-wearos?sort=semver"></a>
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-blue"></a>
  <img alt="Platform: Wear OS" src="https://img.shields.io/badge/platform-Wear%20OS-555">
</p>

<p align="center">
  <img src="docs/watch_smw_jump_demo.png" alt="Super Mario World running on a Wear OS watch, with the rim controls and the wrist-flick jump" width="720">
</p>

<p align="center">
  <img src="docs/screenshots/01_title.png" width="160" alt="Title screen on the watch">
  <img src="docs/screenshots/06_world_map.png" width="160" alt="World map on the watch">
  <img src="docs/screenshots/08_running.png" width="160" alt="Running through a level">
  <img src="docs/screenshots/10_jump.png" width="160" alt="Jumping">
</p>

> **No game data is included.** Every build needs your own legally obtained copy of
> *Super Mario World (USA)*. See [Legal](#legal).

## Downloads

Grab the files from the [latest release](https://github.com/gusdslara/smw-wearos/releases/latest).
Each release has a `SHA256SUMS.txt`.

| Device | File | Notes |
|---|---|---|
| Wear OS watch (Wear OS 3+, API 30) | `smw-watch-<version>.apk` | The game |
| Android phone (optional) | `smw-phone-companion-<version>.apk` | Sends your ROM to the watch over Wi-Fi or Bluetooth |

This fork publishes only what it adds: the Wear OS app and its companion. For the phone/tablet
game use [freyta/smw-android](https://github.com/freyta/smw-android); for PC use
[snesrev/smw](https://github.com/snesrev/smw). Both can also be built from this repository
(see [Building from source](#building-from-source)).

## Wear OS

Tested on Galaxy Watch and Pixel Watch class devices (round screens).

Two control modes. Swipe up from the bottom edge (or hold the top centre) to open the menu:
switch the mode, change the zoom, turn the wrist jump on or off, or press `SELECT`. The game pauses while the menu is open,
and the watch reopens in the last mode you used.

- **Gestures** (default): drag anywhere to walk; the anchor follows your thumb. Push all the way to
  run (`Y`). Tap the right half for `B` (jump) and the left half for `A` (spin jump), even with a
  second finger while you walk and run. `L` / `SELECT` / `R` sit on the top edge, `START` at the bottom.
- **Joystick**: the stick appears wherever your thumb lands on the left side. `A` and `B` sit on
  the right rim like a SNES pad, with a gap between them so a thumb does not hit both. `L` / `START` /
  `R` on the top edge and `SELECT` on the bottom edge; their labels show when touched. Every finger
  works on its own, so you can steer, run and jump at once.
- **Wrist-flick jump**: flick your arm upward for a full jump, also while walking. It is ignored
  for a moment after you press a button, and it can be turned off in the menu.
- **Rotating crown / bezel** for the world map and menus, and light haptic feedback.

### Install

1. Enable *Developer options → ADB debugging* and *Wireless debugging* on the watch.
2. Install the watch APK:
   ```bash
   adb connect <watch-ip>:<port>
   adb install smw-watch-v1.0.1.apk
   ```
   [Wear Installer 2](https://play.google.com/store/apps/details?id=org.freepoc.wearinstaller2) or
   [Bugjaeger](https://play.google.com/store/apps/details?id=eu.sisik.hackendebug) work too if you
   prefer to install from a phone.
3. Optional: install `smw-phone-companion-v1.0.1.apk` on the paired phone (`adb install` or open the
   file on the phone).

### Send your ROM to the watch

On first launch the watch shows a transfer screen. Send your own *Super Mario World (USA)* ROM
(`.sfc`/`.smc`, a 512-byte copier header is fine) or an `smw_assets.dat`, by any of:

1. **Wi-Fi**: scan the QR code with a phone or computer on the same network and upload the file in the
   browser. No app needed.
2. **No Wi-Fi at all**: when the watch finds no Wi-Fi for 10 s it opens its own network (you can also
   hold the QR to start it). Scan the first QR with the phone camera to join it, tap the watch, then
   scan the second QR to open the upload page. No app and no internet needed.
3. **Companion app**: pick the file on the phone; it uses Wi-Fi when it can reach the watch and Bluetooth otherwise.

The transfer keeps going with the watch or phone screen off or locked, and a dropped connection resumes
where it stopped. The watch rebuilds `smw_assets.dat` from the ROM: it decompresses the game graphics from *your* ROM,
then applies the bundled `smw_assets.bps`, which holds only the asset file's index and layout tables
(no graphics, levels, music or code from the game; `tools/check_bps.py` enforces this in CI). It checks
the CRC32s, then deletes the ROM and keeps only `smw_assets.dat`. If the ROM arrived with the
screen off, the game starts the next time you open the app.

## Building from source

Requirements: JDK 17, Android SDK 34, NDK `25.2.9519653`, CMake ≥ 3.16.
The desktop and iOS targets and the phone game are kept building in CI but are not released.

```bash
# Android: watch, companion and phone game
./gradlew :wear:assembleRelease :companion:assembleRelease :app:assembleRelease

# Desktop (Linux: install libsdl2-dev; Windows/macOS use the vendored SDL2)
cmake -S desktop -B build-desktop -DCMAKE_BUILD_TYPE=Release -DSMW_SYSTEM_SDL2=ON
cmake --build build-desktop --parallel

# iOS (on macOS, unsigned)
cmake -S desktop -B build-ios -G Xcode -DCMAKE_SYSTEM_NAME=iOS -DCMAKE_OSX_ARCHITECTURES=arm64
cmake --build build-ios --config Release -- -sdk iphoneos CODE_SIGNING_ALLOWED=NO
```

**Signing.** Release APKs are signed when a key is available, either through a properties file
(`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) pointed to by `SMW_SIGNING_PROPERTIES`,
or through the `SMW_STORE_FILE` / `SMW_STORE_PASSWORD` / `SMW_KEY_ALIAS` / `SMW_KEY_PASSWORD`
environment variables. Without one they are built unsigned. The watch app and the companion share the
`net.freyta.smw.wear` package and **must be signed with the same key**, or the Wear OS Data Layer
will not connect them.

**Automatic updates.** The watch app and the companion update themselves (module `gl-updater`). Publish with
`../apps-hub/publish.py android smw-wearos-wear <watch apk> --channel wearos` and
`../apps-hub/publish.py android smw-wearos <companion apk> --channel android`.

**No ROM data in builds.** A Gradle check (`checkNoRomAssets`) fails the build if a `.sfc`, `.smc` or
`.dat` file ends up in an `assets/` folder, and CI checks every APK and `.ipa` again before upload.
Keep a local `smw_assets.dat` for testing in `wear/dev-local/` (git-ignored).

### Repository layout

| Path | What it is |
|---|---|
| `wear/` | Wear OS app: touch overlay, wrist-flick jump, ROM inbox (Wi-Fi/QR, watch hotspot, Bluetooth) |
| `companion/` | Phone app that sends the ROM to the watch |
| `app/` | Standalone Android phone game, and the shared native code in `app/jni/` |
| `app/jni/SMW_SRC/` | snesrev/smw sources with small Android/iOS platform hooks |
| `app/jni/SDL2/` | SDL 2.28.1 |
| `desktop/` | CMake build for Linux, Windows, macOS and iOS |

## Credits

- [snesrev/smw](https://github.com/snesrev/smw): the C reimplementation of Super Mario World this port runs (MIT).
- [freyta/smw-android](https://github.com/freyta/smw-android): the original Android port this repository is forked from
  (credited to Waterdish and yeticarus).
- [SDL](https://www.libsdl.org/) (zlib license), [ZXing](https://github.com/zxing/zxing) (Apache-2.0) and the
  other components listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Legal

This project is not affiliated with, endorsed by or sponsored by Nintendo. *Super Mario World*, *Mario*
and related names are trademarks of Nintendo. The watch app contains re-implemented game code but **no ROM,
graphics, music or other game data**; you need your own legally obtained copy of the game to play.
Do not open issues asking for ROMs.

The source code is released under the [MIT license](LICENSE).
