<h1 align="center">Super Mario World for Wear OS</h1>

<p align="center">
  <em>Super Mario World</em> (SNES) as native code on <b>Wear OS smartwatches</b> and <b>Android phones</b>,
  running the <a href="https://github.com/snesrev/smw">snesrev/smw</a> C reimplementation.
</p>

<p align="center">
  <a href="https://github.com/gusdslara/smw-wearos/actions/workflows/build.yml"><img alt="Build" src="https://github.com/gusdslara/smw-wearos/actions/workflows/build.yml/badge.svg"></a>
  <a href="https://github.com/gusdslara/smw-wearos/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/gusdslara/smw-wearos?sort=semver"></a>
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-blue"></a>
  <img alt="Platforms: Wear OS and Android" src="https://img.shields.io/badge/platform-Wear%20OS%20%7C%20Android-555">
</p>

**This is a fork of [smw-android](https://github.com/freyta/smw-android) by freyta**, an Android port of
[smw](https://github.com/snesrev/smw) by snesrev. The reimplementation of the game is snesrev's: for that, and for
PC, go to the original. Our version adds:

- a **Wear OS front end**: two touch layouts for round screens, crown support and a jump by flicking your wrist;
- **32-bit and 64-bit** apps for watch and phone, with a new touch pad and menu on the phone;
- **ROM import on the device**: pick your ROM and play, with no tools on a computer;
- **ROM transfer to the watch** by QR code, by the watch's own network, or from a phone companion app.

> **Bring your own ROM.** We do not host, include, send or link to ROMs. You need your own legally obtained copy of
> *Super Mario World (USA)*; its graphics, levels and music are read from your file. See [Legal](#legal).

**How the game runs:** native code, not an emulator. The game's logic was rewritten in C and is compiled into the app;
the SNES picture and sound chips are reproduced by snesrev/smw's own code.

<p align="center">
  <img src="docs/watch_smw_jump_demo.png" alt="Super Mario World running on a Wear OS watch, with the rim controls and the wrist-flick jump" width="720">
</p>

<p align="center">
  <img src="docs/screenshots/01_title.png" width="160" alt="Title screen on the watch">
  <img src="docs/screenshots/06_world_map.png" width="160" alt="World map on the watch">
  <img src="docs/screenshots/08_running.png" width="160" alt="Running through a level">
  <img src="docs/screenshots/10_jump.png" width="160" alt="Jumping">
</p>

## Downloads

Grab the files from the [latest release](https://github.com/gusdslara/smw-wearos/releases/latest).
Each release has a `SHA256SUMS.txt`.

| Device | File | Notes |
|---|---|---|
| Wear OS watch (Wear OS 3+, API 30) | `smw-watch-<version>.apk` | The game |
| Android phone or tablet (Android 5+, API 21) | `smw-phone-<version>.apk` | The game, played on the phone |
| Android phone (optional) | `smw-phone-companion-<version>.apk` | Sends your ROM to the watch over Wi-Fi or Bluetooth |

The watch and phone games run on 32-bit (`armeabi-v7a`) and 64-bit (`arm64-v8a`) devices. The phone game
and the companion are separate apps and can be installed side by side.

For PC use [snesrev/smw](https://github.com/snesrev/smw); it can also be built from this repository
(see [Building from source](#building-from-source)).

## Phone and tablet

Install `smw-phone-<version>.apk`, open it and tap **Choose ROM file**. Pick your own *Super Mario World
(USA)* ROM (`.sfc`/`.smc`, a 512-byte copier header is fine) or an `smw_assets.dat`. The app checks the file,
builds the assets on the phone in a moment and opens the game; the ROM file is not copied or changed.
From then on it opens straight into the game.

- **Touch controls**: a full SNES pad. In portrait the picture is on top and the pad below; in landscape
  the pad sits over the sides of the picture. Slide between `B`/`Y` and `A`/`X` to hold run while you jump.
- **Menu** (top button or the back key): save and load a state, fast forward, vibration, button opacity, quit.
- **Gamepads** work and hide the touch controls.

## Build with your own ROM on a computer

Use this if you would rather not import the ROM on the device: the computer checks it, builds the assets and
puts them inside an APK of your own, which opens straight into the game. On a watch it also saves the ROM transfer.

1. Clone this repository and put your own *Super Mario World (USA)* ROM (`.sfc` or `.smc`) in its root folder.
2. Run `./build-with-rom.sh` (`--target phone|watch`, `--abi arm64-v8a|armeabi-v7a` and `--rom FILE` narrow it down).
3. Install the APK from `personal/`, or let the script do it: `./build-with-rom.sh --target watch --install SERIAL`
   (serials: `adb devices`).

Requirements: Linux or macOS, JDK 17 or 21, Android SDK 34 and NDK `25.2.9519653`; the script says what is missing.
The personal APK contains data from your ROM: it is **for your own use, never publish it**
(`scripts/check-no-game-data.sh` refuses it). It uses the same package name as the public one, does not update itself,
and is signed with your debug key unless `SMW_SIGNING_PROPERTIES` names another. Android will not install it over a
public APK signed with a different key.

## Wear OS

Made for round screens. Tested on a Galaxy Watch (SM-L300, 32-bit Wear OS 6, in versions 1.0.1 and 1.0.4) and on the
Wear OS emulator. Not tested on a Pixel Watch or on a physical 64-bit watch.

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
   adb install smw-watch-<version>.apk
   ```
   [Wear Installer 2](https://play.google.com/store/apps/details?id=org.freepoc.wearinstaller2) or
   [Bugjaeger](https://play.google.com/store/apps/details?id=eu.sisik.hackendebug) work too if you
   prefer to install from a phone.
3. Optional: install `smw-phone-companion-<version>.apk` on the paired phone (`adb install` or open the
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
The desktop and iOS targets are kept building in CI but are not released.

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
will not connect them. The phone game is `com.gusdslara.smw`.

**Automatic updates.** The three Android apps update themselves (module `gl-updater`). Publish with
`../apps-hub/publish.py android smw-wearos-wear <watch apk> --channel wearos`,
`../apps-hub/publish.py android smw-wearos <companion apk> --channel android` and
`../apps-hub/publish.py android smw-phone <phone apk> --channel android`.

**No ROM data in builds.** A Gradle check (`checkNoRomAssets`) fails the build if a `.sfc`, `.smc` or
`.dat` file ends up in an `assets/` folder, and CI runs `scripts/check-no-game-data.sh` on every APK and `.ipa` before upload.
Keep a local `smw_assets.dat` for testing in `wear/dev-local/` (git-ignored).

**No SNES CPU emulation on Android.** snesrev/smw also contains 65816 and SPC700 interpreters, used on a PC to
compare the C code with the original. The Android builds define `SMW_NO_CPU_INTERPRETER`, which leaves them out.

**Tests.** `./gradlew :app:testReleaseUnitTest` (ROM importer) and `scripts/test-personal-build.sh [--apk]`
(personal builds). Both use a synthetic ROM.

### Repository layout

| Path | What it is |
|---|---|
| `wear/` | Wear OS app: touch overlay, wrist-flick jump, ROM inbox (Wi-Fi/QR, watch hotspot, Bluetooth) |
| `companion/` | Phone app that sends the ROM to the watch |
| `app/` | Android phone and tablet game, and the shared native code in `app/jni/` |
| `shared/` | ROM importer (watch, phone and computer), its tests, and the assets every app ships |
| `app/jni/SMW_SRC/` | snesrev/smw sources with small Android/iOS platform hooks |
| `app/jni/SDL2/` | SDL 2.28.1 |
| `desktop/` | CMake build for Linux, Windows, macOS and iOS |

## Credits

- [snesrev/smw](https://github.com/snesrev/smw): the C reimplementation of Super Mario World this port runs (MIT).
- [freyta/smw-android](https://github.com/freyta/smw-android): the original Android port this repository is forked from.
  It credits [Waterdish's zelda3-android](https://github.com/Waterdish/zelda3-android) for the base and
  [yeticarus](https://github.com/yeticarus) for the touch screen code.
- [SDL](https://www.libsdl.org/) (zlib license), [ZXing](https://github.com/zxing/zxing) (Apache-2.0) and the
  other components listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Legal

This project is not affiliated with, endorsed by or sponsored by Nintendo. *Super Mario World*, *Mario*
and related names are trademarks of Nintendo. The apps contain re-implemented game code but **no ROM,
graphics, music or other game data**; you need your own legally obtained copy of the game to play.
Do not open issues asking for ROMs.

The code of snesrev/smw and our additions are released under the [MIT license](LICENSE). The original Android wrapper by
freyta has no licence file, so the MIT license here does not speak for it. Third-party components keep their own licenses
([THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)).
