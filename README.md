<h1 align="center">Super Mario World for Wear OS</h1>

<p align="center">
  A native port of the <a href="https://github.com/snesrev/smw">snesrev/smw</a> C reimplementation of
  <em>Super Mario World</em> (SNES) to <b>Wear OS smartwatches</b>, with a phone companion app,
  a standalone Android build and plain SDL2 builds for Linux, Windows, macOS and iOS.
</p>

<p align="center">
  <a href="https://github.com/gusdslara/smw-wearos/actions/workflows/build.yml"><img alt="Build" src="https://github.com/gusdslara/smw-wearos/actions/workflows/build.yml/badge.svg"></a>
  <a href="https://github.com/gusdslara/smw-wearos/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/gusdslara/smw-wearos?sort=semver"></a>
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-blue"></a>
  <img alt="Platforms" src="https://img.shields.io/badge/platforms-Wear%20OS%20%7C%20Android%20%7C%20Linux%20%7C%20Windows%20%7C%20macOS%20%7C%20iOS-555">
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

| Platform | File | Notes |
|---|---|---|
| Wear OS watch (Wear OS 3+, API 30) | `smw-watch-<version>.apk` | The main app |
| Android phone, companion | `smw-phone-companion-<version>.apk` | Optional: sends your ROM to the watch over Wi-Fi or Bluetooth |
| Android phone / tablet, game | `smw-phone-game-<version>.apk` | Standalone game with on-screen buttons |
| Linux x86_64 | `smw-<version>-linux-x86_64.tar.gz` | Needs the SDL2 runtime |
| Windows x64 | `smw-<version>-windows-x64.zip` | SDL2 statically linked |
| macOS (Apple silicon + Intel) | `smw-<version>-macos-universal.tar.gz` | Not notarised |
| iOS / iPadOS 13+ | `smw-<version>-ios-unsigned.ipa` | Unsigned, for sideloading; needs a game controller |

## Wear OS

Tested on Galaxy Watch and Pixel Watch class devices (round screens).

- **Wrist-flick jump**: flick your arm upward for a full jump. A 600 ms touch guard keeps finger
  movement from triggering it.
- **One-finger d-pad**: the anchor follows your thumb, so it never covers the action.
- **Two-finger run**: slide with two fingers to steer while `Y` is held (run, carry shells).
- **Rim buttons**: `B` (left half, jump), `A` (right half, spin jump), `L`/`R` (top, camera),
  `SELECT` (top centre, reserve item), `START` (bottom centre, pause).
- **Rotating crown / bezel** for the world map and menus, and light haptic feedback.

### Install

1. Enable *Developer options → ADB debugging* and *Wireless debugging* on the watch.
2. Install the watch APK:
   ```bash
   adb connect <watch-ip>:<port>
   adb install smw-watch-v1.0.0.apk
   ```
   [Wear Installer 2](https://play.google.com/store/apps/details?id=org.freepoc.wearinstaller2) or
   [Bugjaeger](https://play.google.com/store/apps/details?id=eu.sisik.hackendebug) work too if you
   prefer to install from a phone.
3. Optional: install `smw-phone-companion-v1.0.0.apk` on the paired phone (`adb install` or open the
   file on the phone).

### Send your ROM to the watch

On first launch the watch shows a transfer screen. Send your own *Super Mario World (USA)* ROM
(`.sfc`/`.smc`, a 512-byte copier header is fine) or an `smw_assets.dat`, by any of:

1. **Wi-Fi**: scan the QR code with a phone or computer on the same network and upload the file in the browser.
2. **Watch network**: long-press the QR (or tap it when there is no Wi-Fi) to start the watch's own
   network, join it with the first QR code, then open the page from the second one.
3. **Companion app**: pick the file on the phone; it uses Wi-Fi when it can reach the watch and Bluetooth otherwise.

The watch rebuilds `smw_assets.dat` from the ROM with the bundled `smw_assets.bps` patch (which holds no
ROM data), checks the CRC32s, then deletes the ROM.

## Android phone game

Copy `smw_assets.dat` (made with `assets/restool.py`), or `smw.sfc` (unheadered) together with
[`smw_assets.bps`](wear/src/main/assets/smw_assets.bps), to
`Android/data/net.freyta.smw/files/` on the phone (USB file transfer or a file manager that can open
that folder), then start the app. Open the app once first so the folder exists.

## Desktop (Linux, Windows, macOS)

Unpack the archive, put your unheadered ROM next to the binary as `smw.sfc`, and run `smw`.
Controls, platform notes and options are in [docs/DESKTOP.md](docs/DESKTOP.md); settings live in `smw.ini`.

## iOS / iPadOS (unsigned, sideload)

The `.ipa` is built on GitHub Actions without a signature. Sign and install it yourself with
[AltStore](https://altstore.io/), [Sideloadly](https://sideloadly.io/), TrollStore or on a
jailbroken device.

1. Install the `.ipa` and open the app once (it will stop with an error, which is expected).
2. In the **Files** app go to *On My iPhone → SMW* and copy your unheadered ROM there as `smw.sfc`
   (or an `smw_assets.dat`).
3. Connect an MFi, Xbox or PlayStation controller and start the app again.

There are no touch controls on iOS yet, so a game controller (or a Bluetooth keyboard) is required.

## Building from source

Requirements: JDK 17, Android SDK 34, NDK `25.2.9519653`, CMake ≥ 3.16.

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
and related names are trademarks of Nintendo. The binaries contain re-implemented game code but **no ROM,
graphics, music or other game data**; you need your own legally obtained copy of the game to play.
Do not open issues asking for ROMs.

The source code is released under the [MIT license](LICENSE).
