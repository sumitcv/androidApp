#!/bin/sh
# Builds, updates the app on the connected phone and opens it. Usage: Tools/Try.sh
A=$(command -v adb || ls "$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe")
./gradlew --console=plain -q :App:assembleRelease 2>&1 | grep -E '^e:|FAILED' && exit 1
cp App/build/outputs/apk/release/App-release.apk CardLauncher.apk
timeout 60 "$A" install --user 0 -r CardLauncher.apk | tail -1
"$A" logcat -b crash -c
"$A" shell am start -W -n com.local.cardlauncher/.HomeActivity | grep -E 'LaunchState|TotalTime'
