#!/usr/bin/env bash
# Kaynak degisikliklerini yamaya cevirir ve jar'i run/jars/<ad>.jar olarak kopyalar
set -e; cd "$(dirname "$0")/.."; L=run/build-$1.log
export BUILD_NUMBER="${BUILD_NUMBER:-$(sed -n "s/^buildNumber=//p" gradle.properties)}"
if [ -n "$(git -C truvapaper-server/src/minecraft/java status --porcelain)" ]; then
  git -C truvapaper-server/src/minecraft/java add -A
  ./gradlew fixupMinecraftSourcePatches --console=plain > "$L" 2>&1 && ./gradlew rebuildMinecraftSourcePatches --console=plain >> "$L" 2>&1 || { tail -30 "$L"; exit 1; }
fi
if [ -n "$(git -C paper-server status --porcelain)" ]; then
  git -C paper-server add -A
  ./gradlew :truvapaper-server:fixupPaperServerFilePatches --console=plain >> "$L" 2>&1 && ./gradlew :truvapaper-server:rebuildPaperServerFilePatches --console=plain >> "$L" 2>&1 || { tail -30 "$L"; exit 1; }
fi
./gradlew createLeafclipJar --console=plain >> "$L" 2>&1 || { grep -E 'error:|warning: \[|FAILED' -A3 "$L" | head -40; tail -15 "$L"; exit 1; }
cp "$(ls -t truvapaper-server/build/libs/truvapaper-leafclip-*.jar | head -1)" "run/jars/$1.jar"; echo "OK run/jars/$1.jar"
