#!/usr/bin/env bash
# Test eklentisini derler: bench/plugin/build.sh <cikti.jar>
set -e; cd "$(dirname "$0")"; R=$(cd ../.. && pwd); T=$R/run/plugin-classes; J=/usr/lib/jvm/java-25-openjdk/bin
mkdir -p "$T"
CP=$(ls "$R"/truvapaper-api/build/libs/truvapaper-api-*.jar | grep -v sources | head -1):$(find -L "$R/run/shared/libraries" -name '*.jar' | tr '\n' ':')
"$J/javac" -nowarn -proc:none -cp "$CP" -d "$T" TruvaBench.java 2>&1 | grep -v '^Note\|warning' || true
"$J/jar" cf "$1" -C "$T" bench -C . plugin.yml
