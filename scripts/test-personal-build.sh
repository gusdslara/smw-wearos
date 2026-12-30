#!/usr/bin/env bash
# Tests build-with-rom.sh and check-no-game-data.sh with a synthetic ROM (nothing from the game).
# Usage: scripts/test-personal-build.sh          # ROM search, refusals and the no-game-data check
#        scripts/test-personal-build.sh --apk    # also builds a personal phone APK and checks it
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}"
fails=0
ok() { echo "ok   $1"; }
bad() { echo "FAIL $1"; fails=$((fails + 1)); }
# expect NAME TEXT COMMAND...: the command must fail and say TEXT
expect() {
    local name="$1" text="$2" out; shift 2
    if out="$("$@" 2>&1)"; then bad "$name (accepted)"; elif grep -qF -- "$text" <<<"$out"; then ok "$name"; else bad "$name: $out"; fi
}

mkdir -p "$TMP/classes" "$TMP/syn"
"${JAVA_BIN}javac" -d "$TMP/classes" "$ROOT"/shared/java/net/freyta/smw/rom/*.java \
    "$ROOT/shared/test/net/freyta/smw/rom/SyntheticRom.java" || exit 1
crc="$("${JAVA_BIN}java" -cp "$TMP/classes" net.freyta.smw.rom.SyntheticRom "$TMP/syn")" || exit 1

# A copy of what the script needs before Gradle, so the real repository root is never touched.
repo="$TMP/repo"
mkdir -p "$repo/app" "$repo/shared"
cp "$ROOT/build-with-rom.sh" "$repo/"
cp "$ROOT/app/build.gradle" "$repo/app/"
cp -r "$ROOT/shared/." "$repo/shared/"
expect "no ROM" "no ROM found" "$repo/build-with-rom.sh"
head -c 524288 /dev/zero >"$repo/other game.sfc"
expect "ROM of another game" "ROM of another game" "$repo/build-with-rom.sh"
cp "$TMP/syn/rom.sfc" "$repo/smw.SMC"
expect "two ROMs" "more than one ROM" "$repo/build-with-rom.sh"
rm "$repo/other game.sfc"
expect "right title, wrong contents" "another version of Super Mario World" "$repo/build-with-rom.sh"
echo hello >"$TMP/x.sfc"
expect "not a ROM" "not a SNES ROM" "$repo/build-with-rom.sh" --rom "$TMP/x.sfc"
expect "missing file" "ROM not found" "$repo/build-with-rom.sh" --rom "$TMP/none.sfc"
expect "bad ABI" "--abi must be" "$repo/build-with-rom.sh" --abi mips
expect "no JDK" "JDK 17" env JAVA_HOME=/nonexistent "$repo/build-with-rom.sh"
expect "no NDK" "NDK " env ANDROID_HOME="$TMP/syn" "$repo/build-with-rom.sh"
expect "device not connected" "not connected" "$repo/build-with-rom.sh" --install no-such-device

check="$ROOT/scripts/check-no-game-data.sh"
python3 -I - "$TMP" <<'PY'
import sys, zipfile, io
t = sys.argv[1]
def apk(name, files):
    with zipfile.ZipFile(f"{t}/{name}.apk", "w") as z:
        for n, d in files.items(): z.writestr(n, d)
apk("clean", {"classes.dex": b"x", "assets/smw_assets.bps": b"BPS1"})
apk("marker", {"assets/PERSONAL_BUILD_DO_NOT_SHARE.txt": b"x"})
apk("named", {"assets/smw_assets.dat": b"x"})
apk("renamed", {"assets/blob.bin": open(f"{t}/syn/rom.sfc", "rb").read()})
apk("assets", {"assets/blob.bin": b"Smw_v0        \n\0" + b"x" * 99})
inner = io.BytesIO()
with zipfile.ZipFile(inner, "w") as z: z.writestr("a.sfc", b"x")
apk("nested", {"assets/a.zip": inner.getvalue()})
PY
"$check" "$TMP/clean.apk" >/dev/null 2>&1 && ok "check accepts a clean APK" || bad "check refuses a clean APK"
for f in marker named renamed assets nested; do expect "check refuses: $f" "::error::" "$check" "$TMP/$f.apk"; done

if [[ "${1:-}" == --apk ]]; then
    SMW_TEST_PATCH="$TMP/syn/patch.bps" SMW_TEST_CRC="$crc" "$ROOT/build-with-rom.sh" \
        --rom "$TMP/syn/rom.sfc" --target phone --abi arm64-v8a || bad "personal build"
    apk="$(ls "$ROOT"/personal/smw-*-phone-arm64-v8a-personal.apk)"
    expect "check refuses the personal APK" "personal build, never publish" "$check" "$apk"
    listing="$(unzip -l "$apk")"
    grep -q 'assets/smw_assets.dat' <<<"$listing" && ok "assets inside" || bad "assets missing"
    ! grep -q 'armeabi-v7a' <<<"$listing" && ok "only the ABI asked for" || bad "extra ABI"
    if [[ -z "${KEEP:-}" ]]; then rm -f "$apk"; fi
fi
[[ $fails -eq 0 ]] && echo "all passed" || { echo "$fails failed"; exit 1; }
