#!/usr/bin/env bash
# Builds a personal APK with your own Super Mario World ROM already prepared inside.
# See "Build with your own ROM on a computer" in README.md.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT="$ROOT/personal"
WORK="$OUT/.work"
NDK_VERSION="$(sed -n "s/^ *ndkVersion *'\(.*\)'.*/\1/p" "$ROOT/app/build.gradle")"
MARKER=PERSONAL_BUILD_DO_NOT_SHARE.txt

usage() {
    cat <<'EOF'
usage: ./build-with-rom.sh [--target phone|watch|all] [--abi arm64-v8a|armeabi-v7a|all]
                           [--rom FILE] [--install SERIAL]

Put your own Super Mario World (USA) ROM (.sfc or .smc) in this folder first.

  --target   which app to build (default: all)
  --abi      which processor to build for (default: all)
  --rom      use this ROM instead of looking for one here
  --install  install on this device (serial from: adb devices)

Result: personal/*-personal.apk, for your own use only. Do not publish it.
Signed with the debug key; set SMW_SIGNING_PROPERTIES to use your release key.
EOF
}

die() { echo "ERROR: $*" >&2; exit 1; }
say() { echo "== $*"; }

TARGET=all; ABI=all; ROM=""; SERIAL=""
while [[ $# -gt 0 ]]; do
    case "$1" in
        --target|--abi|--rom|--install)
            [[ $# -ge 2 && -n "$2" ]] || die "$1 needs a value"
            case "$1" in
                --target) TARGET="$2" ;;
                --abi) ABI="$2" ;;
                --rom) ROM="$2" ;;
                --install) SERIAL="$2" ;;
            esac
            shift 2 ;;
        -h|--help) usage; exit 0 ;;
        *) usage >&2; die "unknown option: $1" ;;
    esac
done
case "$TARGET" in phone|watch|all) ;; *) die "--target must be phone, watch or all" ;; esac
case "$ABI" in arm64-v8a|armeabi-v7a|all) ;; *) die "--abi must be arm64-v8a, armeabi-v7a or all" ;; esac

# --- 1. The ROM ---------------------------------------------------------------------------------

if [[ -z "$ROM" ]]; then
    roms=()
    while IFS= read -r -d '' f; do roms+=("$f"); done < <(find "$ROOT" -maxdepth 1 \( -type f -o -type l \) \
        \( -iname '*.sfc' -o -iname '*.smc' \) -print0 | sort -z)
    if [[ ${#roms[@]} -eq 0 ]]; then
        die "no ROM found. Put your own Super Mario World (USA) .sfc or .smc in
  $ROOT
and run ./build-with-rom.sh again (or pass --rom FILE)."
    fi
    if [[ ${#roms[@]} -gt 1 ]]; then
        printf '  %s\n' "${roms[@]##*/}" >&2
        die "more than one ROM here (listed above). Keep only one, or choose with --rom FILE."
    fi
    ROM="${roms[0]}"
fi
[[ -f "$ROM" ]] || die "ROM not found: $ROM"
ROM="$(cd "$(dirname "$ROM")" && pwd)/$(basename "$ROM")"

# --- 2. What this computer needs ----------------------------------------------------------------

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$SDK" && -f "$ROOT/local.properties" ]]; then SDK="$(sed -n 's/^sdk\.dir=//p' "$ROOT/local.properties")"; fi
if [[ -z "$SDK" ]]; then
    for d in "$HOME/Android/Sdk" "$HOME/Library/Android/sdk"; do [[ -d "$d" ]] && SDK="$d" && break; done
fi
if [[ -n "${JAVA_HOME:-}" ]]; then JAVAC="$JAVA_HOME/bin/javac"; else JAVAC="$(command -v javac || true)"; fi

missing=()
java_major=""
if [[ -n "$JAVAC" && -x "$JAVAC" ]]; then java_major="$("$JAVAC" -version 2>&1 | sed -n 's/^javac \([0-9]*\).*/\1/p')"; fi
[[ "$java_major" == 17 || "$java_major" == 21 ]] || missing+=("JDK 17 or 21 (found: ${java_major:-none}); set JAVA_HOME")
if [[ -z "$SDK" || ! -d "$SDK" ]]; then
    missing+=("the Android SDK; set ANDROID_HOME")
else
    [[ -d "$SDK/platforms/android-34" ]] || missing+=("Android platform 34 (sdkmanager \"platforms;android-34\")")
    [[ -d "$SDK/ndk/$NDK_VERSION" ]] || missing+=("NDK $NDK_VERSION (sdkmanager \"ndk;$NDK_VERSION\")")
fi
ADB=""
if [[ -n "$SERIAL" ]]; then
    ADB="$(command -v adb || true)"
    if [[ -z "$ADB" && -x "$SDK/platform-tools/adb" ]]; then ADB="$SDK/platform-tools/adb"; fi
    [[ -n "$ADB" ]] || missing+=("adb (sdkmanager \"platform-tools\")")
fi
if [[ ${#missing[@]} -gt 0 ]]; then
    printf '  - %s\n' "${missing[@]}" >&2
    die "this computer is missing what is listed above."
fi

kind=""
if [[ -n "$SERIAL" ]]; then
    [[ "$("$ADB" -s "$SERIAL" get-state 2>/dev/null || true)" == device ]] || die "device $SERIAL is not connected (see: adb devices)"
    kind=phone
    if "$ADB" -s "$SERIAL" shell getprop ro.build.characteristics | grep -qw watch; then kind=watch; fi
    [[ "$TARGET" == all || "$TARGET" == "$kind" ]] || die "$SERIAL is a $kind, but --target is $TARGET"
fi

# --- 3. Check the ROM and prepare the assets ------------------------------------------------------

rm -rf "$WORK"
mkdir -p "$WORK/classes"
trap 'rm -rf "$WORK/assets" "$WORK/classes"' EXIT
"$JAVAC" -d "$WORK/classes" "$ROOT"/shared/java/net/freyta/smw/rom/*.java "$ROOT"/shared/tool/net/freyta/smw/rom/*.java
say "ROM: $(basename "$ROM")"
# SMW_TEST_PATCH and SMW_TEST_CRC: synthetic ROM of scripts/test-personal-build.sh.
"${JAVAC%javac}java" -cp "$WORK/classes" net.freyta.smw.rom.BuildAssets "$ROM" \
    "${SMW_TEST_PATCH:-$ROOT/shared/assets/smw_assets.bps}" "$WORK/assets" ${SMW_TEST_CRC:+"$SMW_TEST_CRC"} >/dev/null ||
    die "the ROM was refused (reason above)."
echo "Personal build with data from the owner's own ROM. Do not share or publish this APK." >"$WORK/assets/$MARKER"

# --- 4. The APKs ----------------------------------------------------------------------------------

VERSION="$(sed -n 's/^ *versionName "\(.*\)".*/\1/p' "$ROOT/app/build.gradle")"
suffix=""; abis=arm64-v8a,armeabi-v7a
if [[ "$ABI" != all ]]; then suffix="-$ABI"; abis="$ABI"; fi
apk_path() { echo "$OUT/smw-$VERSION-$1$suffix-personal.apk"; }

tasks=(); kinds=()
if [[ "$TARGET" != watch ]]; then tasks+=(:app:assembleRelease); kinds+=(phone); fi
if [[ "$TARGET" != phone ]]; then tasks+=(:wear:assembleRelease); kinds+=(watch); fi
say "Building: ${kinds[*]} ($abis). The first build takes several minutes."
clean_outputs() { rm -rf "$ROOT"/{app,wear}/build/outputs/apk/release "$ROOT"/{app,wear}/build/intermediates/{assets,compressed_assets}; }
clean_outputs
(cd "$ROOT" && ANDROID_HOME="$SDK" ./gradlew --no-daemon --console=plain --max-workers="${SMW_JOBS:-4}" "${tasks[@]}" \
    "-PpersonalAssets=$WORK/assets" "-Pabis=$abis") >"$WORK/gradle.log" 2>&1 ||
    { grep -E 'error:|FAILURE|What went wrong|^> ' "$WORK/gradle.log" | tail -20 >&2; die "the build failed (log: $WORK/gradle.log)"; }
for k in "${kinds[@]}"; do
    module=app; if [[ "$k" == watch ]]; then module=wear; fi
    built="$ROOT/$module/build/outputs/apk/release/$module-release.apk"
    [[ -f "$built" ]] || die "Gradle did not write $built"
    mv "$built" "$(apk_path "$k")"
    say "Built: personal/$(basename "$(apk_path "$k")")"
done
# Nothing with game data stays where a public build could pick it up.
clean_outputs

# --- 5. Install -----------------------------------------------------------------------------------

if [[ -z "$SERIAL" ]]; then
    say "Done. For your own use only: do not publish these files."
    exit 0
fi
say "Installing on $SERIAL ($kind)"
if ! result="$("$ADB" -s "$SERIAL" install -r "$(apk_path "$kind")" 2>&1)"; then
    echo "$result" >&2
    case "$result" in
        *UPDATE_INCOMPATIBLE*|*signatures*)
            die "the installed game was signed with another key. Either set SMW_SIGNING_PROPERTIES to that key, or
uninstall it yourself first (this deletes its saves)." ;;
        *NO_MATCHING_ABIS*) die "this device cannot run --abi $ABI" ;;
        *) die "adb install failed" ;;
    esac
fi
say "Installed. Open Super Mario World: it starts straight in the game."
