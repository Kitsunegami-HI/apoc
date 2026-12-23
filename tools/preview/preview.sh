#!/usr/bin/env bash
# Draws a job file with Preview.java (see README.md): tools/preview/preview.sh <job.json>
# The models, textures and templates come from the checkout this script is in, unless the job names other "roots".
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
cache="${GRADLE_USER_HOME:-$HOME/.gradle}/caches"
gson="$(ls "$cache"/modules-2/files-2.1/com.google.code.gson/gson/2.1*/*/gson-2.1*.jar | grep -v sources | tail -1)"
game="$cache/neoformruntime/artifacts/minecraft_1.21.1_client.jar"
win() { command -v cygpath >/dev/null && cygpath -m "$1" || echo "$1"; }
out="${TMPDIR:-/tmp}/apoc-preview"
stamp="$(cat "$here"/*.java | cksum | cut -d' ' -f1)"
if [ ! -f "$out/$stamp/Preview.class" ]; then
  mkdir -p "$out/$stamp"
  javac -encoding UTF-8 -cp "$(win "$gson")" -d "$(win "$out/$stamp")" "$(win "$here/Preview.java")" "$(win "$here/Openings.java")"
fi
sep=':'; command -v cygpath >/dev/null && sep=';'
exec java -Xmx${PREVIEW_MEM:-3g} -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dpreview.root="$(win "$root")" -Dpreview.game="$(win "$game")" \
  -cp "$(win "$out/$stamp")$sep$(win "$gson")" Preview "$(win "$1")"
