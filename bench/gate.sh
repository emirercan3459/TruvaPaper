#!/usr/bin/env bash
# WorldGate kilitlenme/esya/TPS testi (~35 sn). KONTROL=1: odunc verme kapatilir, test kilitlenmeyi yakalamali
set -e; cd "$(dirname "$0")/.."; J=/usr/lib/jvm/java-25-openjdk/bin; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
mkdir -p "$T/src" "$T/out"; cp truvapaper-server/src/main/java/net/truva/truvapaper/world/WorldGate.java "$T/src/"
if [ -n "${KONTROL:-}" ]; then python3 - "$T/src/WorldGate.java" <<'P'
import sys; p=sys.argv[1]; s=open(p).read(); a="            this.release();\n            PLUGINS.lock();\n            this.acquire(true);\n"; assert a in s
open(p,"w").write(s.replace(a,"            PLUGINS.lock();\n"))
P
fi
$J/javac -d "$T/out" "$T/src/WorldGate.java" bench/GateTest.java; $J/java -cp "$T/out" GateTest
