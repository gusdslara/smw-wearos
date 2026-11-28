# SMW desktop build (Linux / Windows / macOS)

This is the plain SDL2 build of the Super Mario World C reimplementation
([snesrev/smw](https://github.com/snesrev/smw)) that the Wear OS app runs. It contains
**no game data**: you need your own legally obtained copy of the game.

## First run

1. Dump your own **Super Mario World (USA)** cartridge to a ROM file.
2. Name it `smw.sfc` and put it in this folder, next to `smw` / `smw.exe`,
   `smw.ini` and `smw_assets.bps`. The ROM must be the 512 KiB unheadered dump
   (if yours is 524 800 bytes, strip the 512-byte copier header first).
3. Run `smw` (Linux/macOS) or `smw.exe` (Windows). The game builds its assets from
   your ROM with `smw_assets.bps` on every start; nothing is written back into the ROM.

Alternatively, generate `smw_assets.dat` once with `python3 assets/restool.py` from the
[source tree](https://github.com/gusdslara/smw-wearos/tree/master/app/jni/SMW_SRC)
and place it here instead of `smw.sfc`.

### Platform notes

- **Linux**: needs the SDL2 runtime (`libsdl2-2.0-0` on Debian/Ubuntu, `sdl2` on Arch/Fedora).
  `chmod +x smw` if your archive tool dropped the executable bit.
- **macOS**: universal binary (Apple silicon + Intel), SDL2 statically linked. It is not
  notarised: right-click → *Open* the first time, or run
  `xattr -d com.apple.quarantine smw`.
- **Windows**: SDL2 is statically linked; just run `smw.exe`. SmartScreen may warn
  because the binary is not code-signed.

## Controls (keyboard defaults, editable in `smw.ini`)

| SNES | Key |
|---|---|
| D-pad | Arrow keys |
| B / A | `Z` / `X` |
| Y / X | `A` / `S` |
| L / R | `C` / `V` |
| Start / Select | `Enter` / `Right Shift` |
| Save / load state | `Shift+F1…F10` / `F1…F10` |
| Fullscreen | `Alt+Enter` |

Game controllers are supported through SDL's controller database.

## Legal

Not affiliated with or endorsed by Nintendo. *Super Mario World* and all related
names are trademarks of Nintendo. This program is distributed under the MIT
license (see `LICENSE`); third-party components are listed in `THIRD_PARTY_NOTICES.md`.
