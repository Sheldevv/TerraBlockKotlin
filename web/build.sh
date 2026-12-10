#!/usr/bin/env bash
# Build the Kotlin client for the browser.
#
#   web/build.sh          -> build/web
#   web/build.sh serve    -> build, then http://127.0.0.1:8081
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"

echo ">> TeaVM: compiling :web to JavaScript"
./gradlew :web:generateJavaScript

out="build/web"
rm -rf "$out"
mkdir -p "$out/assets"

cp web/build/generated/teavm/js/terrablock-web.js "$out/"
cp web/tb.js web/index.html "$out/"
cp -r client/src/main/resources/assets/. "$out/assets/"

# The page and the in-memory file system both read this manifest.
(cd "$out/assets" && find . -type f ! -name index.txt | sed 's|^\./||' | sort) > "$out/assets/index.txt"

echo ">> $out: $(du -sh "$out" | cut -f1), $(wc -l < "$out/assets/index.txt") assets"

if [ "${1:-}" = "serve" ]; then
    exec python3 ../tools/serve-web.py "$out" 8081
fi
