"""JFR ozeti: python3 -I bench/prof.py <rec.jfr> [satir] [thread adi parcasi]. Varsayilan "Server thread"; thread'in kendi/toplam suresi ve cop ureten yerler."""
import collections, re, subprocess, sys
f, n = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 30
T = sys.argv[3] if len(sys.argv) > 3 else "Server thread"
JFR = "/usr/lib/jvm/java-25-openjdk/bin/jfr"
def events(kind, depth):
    p = subprocess.Popen([JFR, "print", "--stack-depth", str(depth), "--events", kind, f], stdout=subprocess.PIPE, text=True)
    cur = []
    for line in p.stdout:
        if line.startswith(kind):
            if cur: yield cur
            cur = []
        else: cur.append(line)
    if cur: yield cur
FR = re.compile(r"^\s+(?:stackTrace = \[\s*)?(?:[\w$]+\.)*([\w$]+(?:\$[\w$]+)*\.[\w$<>]+)\(.*line:")
def frames(e): return [m.group(1) for m in map(FR.match, e) if m]
self_, incl, total = collections.Counter(), collections.Counter(), 0
for e in events("jdk.ExecutionSample", 64):
    if not any('sampledThread = "' in l and T in l for l in e): continue
    fr = frames(e)
    if not fr: continue
    total += 1; self_[fr[0]] += 1; incl.update(set(fr))
print(f"{T} ornek: {total}")
print("--- kendi suresi"); [print(f"{100*v/total:5.1f}% {k}") for k, v in self_.most_common(n)]
print("--- toplam sure"); [print(f"{100*v/total:5.1f}% {k}") for k, v in incl.most_common(n * 3) if v / total < .97]
U = {"bytes": 1, "kB": 1e3, "MB": 1e6, "GB": 1e9}
al, t = collections.Counter(), 0
for e in events("jdk.ObjectAllocationSample", 6):
    w = next((l for l in e if "weight =" in l), None)
    c = next((l for l in e if "objectClass =" in l), "?")
    fr = frames(e)
    if not w or not fr: continue
    a, b = w.split("=")[1].split()[:2]; w = float(a) * U[b]; t += w
    al[c.split("=")[1].split("(")[0].strip().split(".")[-1] + "  " + " < ".join(fr[:4])] += w
print("--- cop (ornekleme, kaba)"); [print(f"{100*v/t:5.1f}% {k}") for k, v in al.most_common(n // 2)]
