#!/bin/sh
set -e
cd "$(dirname "$0")"
./gradlew assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk TVHome.apk
echo "Done: $(pwd)/TVHome.apk"
