"""WorldEdit .schem (v3) -> FarmerTest'in okudugu duz dosya. Kullanim: python3 -I schem.py farm.schem farm.bin"""
import gzip, struct, sys
b = gzip.decompress(open(sys.argv[1], "rb").read()); i = 0
def rd(f):
    global i
    v = struct.unpack_from(">" + f, b, i)[0]; i += struct.calcsize(f); return v
def st():
    global i
    n = rd("H"); s = b[i:i+n].decode(); i += n; return s
def pay(t):
    global i
    if t in range(1, 7): return rd(" bhiqfd"[t])
    if t == 7: n = rd("i"); v = b[i:i+n]; i += n; return v
    if t == 8: return st()
    if t == 9: k = rd("b"); return [pay(k) for _ in range(rd("i"))]
    if t == 10:
        d = {}
        while k := rd("b"): name = st(); d[name] = pay(k)
        return d
    f, s = ("i", 4) if t == 11 else ("q", 8); n = rd("i"); v = struct.unpack_from(f">{n}{f}", b, i); i += n * s; return v
rd("b"); st(); d = pay(10); d = d.get("Schematic", d); B = d["Blocks"]; D = B["Data"]; out = []; j = 0
while j < len(D):
    v = s = 0
    while True:
        x = D[j]; j += 1; v |= (x & 127) << s; s += 7
        if x < 128: break
    out.append(v)
assert len(out) == d["Width"] * d["Height"] * d["Length"]
names = sorted(B["Palette"], key=B["Palette"].get); assert [B["Palette"][n] for n in names] == list(range(len(names)))
def text(s): e = s.encode(); return struct.pack(">H", len(e)) + e
with open(sys.argv[2], "wb") as f:
    f.write(struct.pack(">4i", d["Width"], d["Height"], d["Length"], len(names)) + b"".join(map(text, names)) + b"".join(struct.pack(">H", v) for v in out))
