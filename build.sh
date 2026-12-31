#!/usr/bin/env bash
#
# Nava TV build script — Gradle-free (javac + d8 + aapt2 + apksigner)
#
#  ⚠️ SIGNING KEY = UPDATE COMPATIBILITY
#  The keystore now lives in  signing/nava.keystore  (NOT in build/, which is disposable).
#  Keep that file forever: an APK signed with a different key cannot install over
#  an existing install (INSTALL_FAILED_UPDATE_INCOMPATIBLE).
#  Override the location with NAVA_KEYSTORE=/abs/path/nava.keystore
#
set -euo pipefail
cd "$(dirname "$0")"
sdk="${NAVA_BUILD_TOOLS:-$HOME/.local/share/nava-build}"
java_bin=("$sdk"/jdk-*/bin)
platform=("$sdk"/android-*/android.jar)
build_tools=("$sdk"/android-*/aapt2)
jdk="${java_bin[0]}"
export PATH="$jdk:$PATH"
android_jar="${platform[0]}"
tools="$(dirname "${build_tools[0]}")"

# stable signing key — created once, reused for every release
keystore="${NAVA_KEYSTORE:-signing/nava.keystore}"
mkdir -p "$(dirname "$keystore")"
# migrate a legacy key from build/ FIRST, otherwise we would generate a new key and
# break update compatibility for everyone who already installed a build
if [ ! -f "$keystore" ] && [ -f build/nava.keystore ]; then
  cp build/nava.keystore "$keystore"
  printf '%s\n' "Migrated legacy signing key build/nava.keystore -> $keystore" >&2
fi
if [ ! -f "$keystore" ]; then
  "$jdk/keytool" -genkeypair -keystore "$keystore" -storepass android -keypass android \
    -alias nava -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Nava TV'
  printf '%s\n' "WARNING: generated a NEW signing key at $keystore" \
    "This APK CANNOT update an installed Nava TV signed with a different key." \
    "Back this key up now — future updates MUST be signed with this exact key." >&2
fi

# VERSION_NAME is duplicated in MainActivity.java and AndroidManifest.xml; fail
# loudly instead of shipping an APK whose About screen disagrees with its version.
manifest_version="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml | head -n1)"
java_version="$(sed -n 's/.*VERSION_NAME = "\([^"]*\)".*/\1/p' src/tv/nava/home/MainActivity.java | head -n1)"
if [ -z "$manifest_version" ] || [ "$manifest_version" != "$java_version" ]; then
  printf '%s\n' "ERROR: version mismatch: AndroidManifest.xml=$manifest_version MainActivity.java=$java_version" >&2
  exit 1
fi

rm -rf build/classes build/dex
mkdir -p build/classes build/dex
"$jdk/javac" --release 8 -encoding UTF-8 -classpath "$android_jar" -d build/classes src/tv/nava/home/MainActivity.java
"$jdk/jar" cf build/classes.jar -C build/classes .
"$jdk/java" -cp "$sdk/r8.jar" com.android.tools.r8.D8 --lib "$android_jar" --min-api 26 --output build/dex build/classes.jar
"$tools/aapt2" link -o build/unsigned.apk --manifest AndroidManifest.xml -A assets -I "$android_jar"
"$jdk/jar" uf build/unsigned.apk -C build/dex classes.dex
"$tools/zipalign" -f 4 build/unsigned.apk build/aligned.apk
JAVA_HOME="$(dirname "$jdk")" "$tools/apksigner" sign --ks "$keystore" --ks-pass pass:android --out build/nava-tv.apk build/aligned.apk
echo "Signed with: $keystore"
"$tools/apksigner" verify --print-certs build/nava-tv.apk | grep -E "SHA-256|DN:"
