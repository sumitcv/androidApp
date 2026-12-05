#!/usr/bin/env bash
# Builds SysMonitor.apk without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# The same steps as Build.ps1, for Linux, macOS and Git Bash (this is what GitHub Actions runs).
# Needs JDK 17 (javac, jar, keytool) and the Android SDK with platform 34 and build-tools 34.0.0.
# Usage:  bash Build.sh
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
BUILD_TOOLS="$SDK_DIR/build-tools/${BUILD_TOOLS_VERSION:-34.0.0}"
ANDROID_JAR="$SDK_DIR/platforms/android-34/android.jar"

# On Windows (Git Bash) the Android tools carry .exe and .bat endings.
EXE=""
BAT=""
if [ -f "$BUILD_TOOLS/aapt2.exe" ]; then
  EXE=".exe"
  BAT=".bat"
fi

# Git Bash lists files with Unix-style paths, which the Windows tools cannot read; this turns them into C:/... paths.
native_path() {
  if command -v cygpath > /dev/null 2>&1; then cygpath -m "$1"; else echo "$1"; fi
}

for needed in "$BUILD_TOOLS/aapt2$EXE" "$ANDROID_JAR"; do
  if [ ! -e "$needed" ]; then
    echo "Missing $needed. Install platform 34 and build-tools 34.0.0 with sdkmanager." >&2
    exit 1
  fi
done

OUT="$PROJECT_DIR/Out"
rm -rf "$OUT"
mkdir -p "$OUT/Gen" "$OUT/Classes" "$OUT/Dex"

echo "==> aapt2 compile"
"$BUILD_TOOLS/aapt2$EXE" compile --dir "$PROJECT_DIR/res" -o "$OUT/res.zip"

echo "==> aapt2 link"
"$BUILD_TOOLS/aapt2$EXE" link "$OUT/res.zip" -I "$ANDROID_JAR" \
  --manifest "$PROJECT_DIR/AndroidManifest.xml" --java "$OUT/Gen" \
  --min-sdk-version 26 --target-sdk-version 34 -o "$OUT/base.apk"

echo "==> javac"
: > "$OUT/sources.txt"
while IFS= read -r file; do native_path "$file" >> "$OUT/sources.txt"; done < <(find "$PROJECT_DIR/src" "$OUT/Gen" -name '*.java')
javac -encoding UTF-8 -source 11 -target 11 -nowarn -Xlint:-options -classpath "$ANDROID_JAR" -d "$OUT/Classes" @"$OUT/sources.txt"

echo "==> d8"
CLASSES=()
while IFS= read -r file; do CLASSES+=("$(native_path "$file")"); done < <(find "$OUT/Classes" -name '*.class')
"$BUILD_TOOLS/d8$BAT" --release --min-api 26 --lib "$ANDROID_JAR" --output "$OUT/Dex" "${CLASSES[@]}"

echo "==> add classes.dex"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
jar ufM "$OUT/unsigned.apk" -C "$OUT/Dex" classes.dex

echo "==> zipalign"
"$BUILD_TOOLS/zipalign$EXE" -p -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KEYSTORE="$PROJECT_DIR/SysMonitorDebug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  echo "==> keytool (a local debug key, test signing only)"
  keytool -genkeypair -keystore "$KEYSTORE" -alias sysmonitor -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android -dname "CN=SysMonitor Local, O=Local, C=IN" 2>/dev/null
fi

echo "==> apksigner"
"$BUILD_TOOLS/apksigner$BAT" sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$PROJECT_DIR/SysMonitor.apk" "$OUT/aligned.apk"

echo "Built: $PROJECT_DIR/SysMonitor.apk"
