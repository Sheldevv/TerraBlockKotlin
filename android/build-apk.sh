#!/usr/bin/env bash
# Build the Android APK from the finished web build.
#
#   bash web/build.sh          # 1. the game itself
#   bash android/build-apk.sh  # 2. this wrapper around it
#
# The APK carries the same files as the site, so the game on a phone is the game
# in the browser. It is signed with a local debug key: good for testing on your
# own device, not for the Play Store.
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/.." && pwd)"

SDK="$here/sdk"
BUILD_TOOLS="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-34/android.jar"
VERSION="0.4.1"

web="$root/build/web"
if [ ! -f "$web/index.html" ]; then
    echo "build/web is missing: run 'bash web/build.sh' first." >&2
    exit 1
fi
for tool in aapt2 d8 zipalign apksigner; do
    if [ ! -x "$BUILD_TOOLS/$tool" ]; then
        echo "Android build-tools are missing ($BUILD_TOOLS/$tool)." >&2
        exit 1
    fi
done

out="$here/build"
rm -rf "$out"
mkdir -p "$out/assets" "$out/classes" "$out/dex" "$out/gen" "$out/res"

echo ">> packaging the web build"
cp -R "$web/." "$out/assets/"

echo ">> compiling resources"
"$BUILD_TOOLS/aapt2" compile --dir "$here/app/res" -o "$out/res.zip"
"$BUILD_TOOLS/aapt2" link \
    -o "$out/base.apk" \
    -I "$PLATFORM" \
    --manifest "$here/app/AndroidManifest.xml" \
    -A "$out/assets" \
    --java "$out/gen" \
    --min-sdk-version 24 \
    --target-sdk-version 34 \
    "$out/res.zip"

echo ">> compiling Java"
javac -source 11 -target 11 -nowarn \
    -classpath "$PLATFORM" \
    -d "$out/classes" \
    $(find "$here/app/src" "$out/gen" -name '*.java')

echo ">> dexing"
"$BUILD_TOOLS/d8" --lib "$PLATFORM" --min-api 24 --output "$out/dex" \
    $(find "$out/classes" -name '*.class')

(cd "$out/dex" && zip -q "$out/base.apk" classes.dex)
"$BUILD_TOOLS/zipalign" -f 4 "$out/base.apk" "$out/unsigned.apk"

key="$here/debug.keystore"
if [ ! -f "$key" ]; then
    echo ">> creating a local debug key"
    keytool -genkeypair -v -keystore "$key" -alias terrablock \
        -keyalg RSA -keysize 2048 -validity 10000 \
        -storepass android -keypass android \
        -dname "CN=TerraBlock debug, O=TerraBlock, C=US" >/dev/null 2>&1
fi

mkdir -p "$root/dist"
apk="$root/dist/TerraBlock-$VERSION-android.apk"
"$BUILD_TOOLS/apksigner" sign \
    --ks "$key" --ks-pass pass:android --key-pass pass:android \
    --out "$apk" "$out/unsigned.apk"
"$BUILD_TOOLS/apksigner" verify "$apk"

echo ">> $apk ($(du -h "$apk" | cut -f1))"
