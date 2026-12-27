"""Test oyunculari: yalnizca 127.0.0.1'deki test sunucusuna gercek ag baglantisiyla girer. Kullanim: bots.py <sayi> [port]
Sunucuda online-mode=false ve network-compression-threshold=-1 olmali. Paket numaralari 26.3 (protokol 777) icindir."""
import asyncio, math, struct, sys, uuid
N, PORT = int(sys.argv[1]), int(sys.argv[2]) if len(sys.argv) > 2 else 25599

def var(n):
    out = b""; n &= 0xFFFFFFFF
    while True:
        b = n & 127; n >>= 7
        if not n: return out + bytes([b])
        out += bytes([b | 128])
def text(s): return var(len(s.encode())) + s.encode()
def read_var(d, i):
    v = s = 0
    while True:
        b = d[i]; i += 1; v |= (b & 127) << s; s += 7
        if b < 128: return v, i

class Bot:
    def __init__(self, i): self.name, self.i, self.pos, self.play, self.bytes, self.packets = f"Bot{i}", i, None, False, 0, 0
    def send(self, pid, body=b""):
        d = var(pid) + body; self.w.write(var(len(d)) + d)
    async def packet(self):
        n = s = 0
        while True:
            b = (await self.r.readexactly(1))[0]; n |= (b & 127) << s; s += 7
            if b < 128: break
        d = await self.r.readexactly(n); self.bytes += n; self.packets += 1
        return read_var(d, 0) + (d,)
    async def run(self):
        self.r, self.w = await asyncio.open_connection("127.0.0.1", PORT, limit=1 << 22)
        self.send(0, var(777) + text("127.0.0.1") + struct.pack(">H", PORT) + var(2))
        self.send(0, text(self.name) + uuid.uuid5(uuid.NAMESPACE_DNS, self.name).bytes)
        while True:
            pid, i, d = await self.packet()
            if pid == 0: raise SystemExit(f"{self.name} giris reddedildi: {d[:200]}")
            if pid == 3: raise SystemExit("sikistirma kapali olmali")
            if pid == 2: break
        self.send(3)
        info = text("en_us") + bytes([8]) + var(0) + b"\1\x7f" + var(1) + b"\0\1" + var(0)
        self.send(0, info)
        while True:
            pid, i, d = await self.packet()
            if pid == 0xF: self.send(7, var(0))
            elif pid == 4: self.send(4, d[i:])
            elif pid == 2: raise SystemExit(f"{self.name} ayarda atildi: {d[:200]}")
            elif pid == 3: self.send(3); break
        self.play = True
        asyncio.create_task(self.move())
        while True:
            pid, i, d = await self.packet()
            if pid == 0x2D: self.send(0x1C, d[i:])
            elif pid == 0xB: self.send(0xB, struct.pack(">f", 25.0))
            elif pid == 0x20: raise SystemExit(f"{self.name} atildi: {d[:200]}")
            elif pid == 0x49:
                tid, i = read_var(d, i); first = self.pos is None
                self.pos = struct.unpack_from(">ddd", d, i); self.send(0, var(tid))
                if first: self.send(0x2C)
    async def move(self):
        t = self.i
        while True:
            await asyncio.sleep(0.05); t += 1
            if self.pos is None: continue
            x, y, z = self.pos; a = t * 0.05
            self.send(0x1F, struct.pack(">dddffB", x + math.cos(a) * 0.8, y, z + math.sin(a) * 0.8, t * 3 % 360, 0.0, 1)); self.send(0xD)
            await self.w.drain()

async def main():
    bots = [Bot(i) for i in range(N)]; tasks = []
    for b in bots: tasks.append(asyncio.create_task(b.run())); await asyncio.sleep(0.05)
    try: await asyncio.gather(*tasks)
    except (asyncio.IncompleteReadError, ConnectionError): pass
    finally:
        print(f"botlar: {sum(b.play for b in bots)}/{N} girdi, {sum(b.bytes for b in bots)/1e6:.1f} MB, {sum(b.packets for b in bots)} paket", flush=True)
        for t in tasks: t.cancel()
asyncio.run(main())
