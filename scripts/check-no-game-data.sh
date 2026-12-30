#!/usr/bin/env bash
# Fails if an APK, .ipa, archive or folder carries a ROM, smw_assets.dat (made from a ROM) or is a
# personal build (build-with-rom.sh). Run it on every file before publishing.
# Usage: scripts/check-no-game-data.sh FILE...
set -euo pipefail
[[ $# -gt 0 ]] || { echo "usage: $0 FILE..." >&2; exit 2; }
exec python3 -I - "$@" <<'PY'
import io, os, sys, tarfile, zipfile

MARKER = "personal_build_do_not_share.txt"
problems, files = [], 0


def check(where, data, depth=0):
    global files
    files += 1
    name = where.replace("!", "/").rsplit("/", 1)[-1].lower()
    if name == MARKER:
        problems.append(f"{where}: personal build, never publish")
    if name.endswith((".sfc", ".smc", ".dat", ".srm")):
        problems.append(f"{where}: ROM, save or assets file name")
    if data[:16] == b"Smw_v0        \n\0":
        problems.append(f"{where}: smw_assets.dat content")
    # Internal title of the cartridge, without and with a 512-byte copier header.
    if any(data[at:at + 16] == b"SUPER MARIOWORLD" for at in (0x7FC0, 0x81C0)):
        problems.append(f"{where}: Super Mario World ROM content")
    if depth > 6:
        return
    if data[:2] == b"PK" and zipfile.is_zipfile(io.BytesIO(data)):
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            for i in z.infolist():
                if not i.is_dir():
                    check(f"{where}!{i.filename}", z.read(i), depth + 1)
    elif name.endswith((".tar.gz", ".tgz", ".tar")):
        with tarfile.open(fileobj=io.BytesIO(data)) as t:
            for m in t.getmembers():
                if m.isfile():
                    check(f"{where}!{m.name}", t.extractfile(m).read(), depth + 1)


for path in sys.argv[1:]:
    if os.path.isdir(path):
        todo = [os.path.join(b, f) for b, _, fs in os.walk(path) for f in fs]
    elif os.path.isfile(path):
        todo = [path]
    else:
        sys.exit(f"error: {path}: no such file")
    for f in todo:
        with open(f, "rb") as h:
            check(f, h.read())
for p in problems:
    print(f"::error::{p}")
print(f"checked {files} files: {'REFUSED' if problems else 'no game data'}", file=sys.stderr)
sys.exit(1 if problems else 0)
PY
