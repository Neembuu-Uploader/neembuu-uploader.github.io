#!/bin/sh
# Retakes the screenshots of the guide (src/guide/*.png).
#
# Usage: tools/screenshots/take.sh [--plugins DIR] [--link URL] APP_DIR
#
#   APP_DIR        the folder with NeembuuUploader.jar, from the release's
#                  "Any system with Java" download.
#   --plugins DIR  a local copy of the plugin folder (updates/v3.1, with
#                  index.json, update.zip and sm/). Without it they are
#                  downloaded from the main repository's GitHub Pages site.
#   --link URL     the download link shown for the finished upload. Nothing is
#                  uploaded: give the link that the host returned when
#                  neembuu-uploader-test.txt was uploaded to GoFile.io.
#
# The app's windows open on screen for about a minute: leave them alone.
# Needs a JDK (javac and java), curl and python3.
set -eu

PLUGINS_URL=https://neembuu-uploader.github.io/neembuu-uploader/updates/v3.1
link=https://gofile.io/d/2ZKJSdvO
plugins=

while [ $# -gt 0 ]; do
  case $1 in
    --plugins) plugins=$2; shift 2 ;;
    --link) link=$2; shift 2 ;;
    -h|--help) sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    -*) echo "Unknown option: $1" >&2; exit 2 ;;
    *) break ;;
  esac
done
if [ $# -ne 1 ]; then
  echo "Usage: $0 [--plugins DIR] [--link URL] APP_DIR" >&2
  exit 2
fi

here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../.." && pwd)
app=$(cd "$1" && pwd)
[ -f "$app/NeembuuUploader.jar" ] || { echo "No NeembuuUploader.jar in $app" >&2; exit 1; }
for tool in javac java curl python3; do
  command -v $tool >/dev/null || { echo "$tool is needed" >&2; exit 1; }
done

work=$(mktemp -d "${TMPDIR:-/tmp}/nu-shots.XXXXXX")
trap 'rm -rf "$work"' EXIT
external=$work/home/.neembuuuploader/external
mkdir -p "$external" "$work/classes" "$work/files" "$work/out"

# The plugins, where the app keeps them, so it loads them even when it cannot
# download them itself (3.5.0 still looks for them on neembuu.com).
if [ -n "$plugins" ]; then
  cp -R "$plugins/index.json" "$plugins/update.zip" "$plugins/sm" "$external/"
else
  echo "Downloading the plugins from $PLUGINS_URL"
  curl -fsS -o "$external/index.json" "$PLUGINS_URL/index.json"
  curl -fsS -o "$external/update.zip" "$PLUGINS_URL/update.zip"
  python3 -I -c 'import json, sys
for m in json.load(open(sys.argv[1]))["smallmodules"]: print(m["relpth"])' "$external/index.json" |
  while read -r rel; do
    mkdir -p "$external/$(dirname "$rel")"
    curl -fsS -o "$external/$rel" "$PLUGINS_URL/$rel"
  done
fi
python3 -I - "$external" <<'EOF'
import hashlib, json, sys
from pathlib import Path
ext = Path(sys.argv[1])
mods = json.loads((ext / "index.json").read_text())["smallmodules"]
bad = [m["name"] for m in mods
       if hashlib.md5((ext / m["relpth"]).read_bytes()).hexdigest() != m["hash"]]
if bad:
    sys.exit("These plugins do not match index.json: " + ", ".join(bad))
print(f"{len(mods)} plugins ready")
EOF

# The files shown in the guide. Only their names and sizes appear.
head -c 3400000 /dev/zero > "$work/files/holiday-video.mp4"
head -c 1250000 /dev/zero > "$work/files/report.pdf"
echo "Test file uploaded by Neembuu Uploader to take screenshots for its user guide." \
  > "$work/files/neembuu-uploader-test.txt"

javac -nowarn -cp "$app/NeembuuUploader.jar" -d "$work/classes" "$here/Shots.java"
echo "Starting Neembuu Uploader"
(cd "$app" && java -Duser.home="$work/home" -Dshots.link="$link" \
  -cp "NeembuuUploader.jar:$work/classes" Shots "$work/out" "$work/files") \
  > "$work/run.log" 2>&1 || {
  echo "The run failed. Its last lines:" >&2
  tail -40 "$work/run.log" >&2
  exit 1
}
grep '^\[shots\]' "$work/run.log"
# A request to a file host would mean that something was uploaded after all.
if grep -i 'executing request' "$work/run.log" >&2; then
  echo "The app contacted a host during the run: check the lines above before using these pictures." >&2
  exit 1
fi

cp "$work/out/"*.png "$repo/src/guide/"
echo "Saved to src/guide/"

# The page gives each picture half its pixel size: say which ones changed size.
python3 -I - "$repo/src" <<'EOF'
import re, struct, sys
from pathlib import Path
src = Path(sys.argv[1])
html = (src / "guide.html").read_text()
ok = True
for m in re.finditer(r'<img src="(guide/[^"]+\.png)" width="(\d+)" height="(\d+)"', html):
    with open(src / m[1], "rb") as f:
        w, h = struct.unpack(">II", f.read(24)[16:24])
    if (w // 2, h // 2) != (int(m[2]), int(m[3])):
        ok = False
        print(f'Update guide.html: {m[1]} is now width="{w // 2}" height="{h // 2}"')
print("Sizes in guide.html match." if ok else "")
EOF
