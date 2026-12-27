import java.io.*;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.*;

/**
 * Test oyunculari: yalnizca 127.0.0.1'deki test sunucusuna gercek ag baglantisiyla girer. Kullanim: java Bots.java sayi [port]
 * Sunucuda online-mode=false olmali, sikistirma acik olabilir. Paket numaralari 26.3 (protokol 777) icindir.
 */
public class Bots {
    static final LongAdder BYTES = new LongAdder(), PACKETS = new LongAdder(), ITEM_BYTES = new LongAdder(), ITEMS = new LongAdder();
    static final LongAdder[] TYPES = java.util.stream.Stream.generate(LongAdder::new).limit(256).toArray(LongAdder[]::new); // MB, paket turune gore
    static final AtomicInteger PLAYING = new AtomicInteger();

    public static void main(String[] a) throws Exception {
        int n = Integer.parseInt(a[0]), port = a.length > 1 ? Integer.parseInt(a[1]) : 25599;
        Thread[] threads = new Thread[n];
        for (int i = 0; i < n; i++) {
            int id = i;
            threads[i] = new Thread(() -> {
                try { new Bot(id, port).run(); } catch (Exception e) { if (id < 3 && !String.valueOf(e.getMessage()).contains("Server closed")) System.out.println("Bot" + id + ": " + e); }
            });
            threads[i].start();
            Thread.sleep(50);
        }
        for (Thread t : threads) t.join();
        System.out.printf("botlar: %d/%d girdi, %.1f MB, %d paket%n", PLAYING.get(), n, BYTES.sum() / 1e6, PACKETS.sum());
        System.out.println("en buyuk paketler (MB): " + java.util.stream.IntStream.range(0, 256).boxed().sorted((x, y) -> Long.compare(TYPES[y].sum(), TYPES[x].sum())).limit(8).map(i -> String.format("0x%02X=%.1f", i, TYPES[i].sum() / 1e6)).toList());
        if (ITEMS.sum() > 0) System.out.printf("baskalarinin esyasi: %.1f MB, %d paket%n", ITEM_BYTES.sum() / 1e6, ITEMS.sum());
        System.exit(0);
    }

    static class Bot {
        final int id; final DataInputStream in; DataInputStream cur; boolean compressed; final java.util.zip.Inflater inflater = new java.util.zip.Inflater(); final OutputStream out;
        volatile double[] pos; int length, left;

        Bot(int id, int port) throws IOException {
            this.id = id;
            Socket s = new Socket("127.0.0.1", port); s.setTcpNoDelay(true);
            in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 1 << 18)); cur = in; out = s.getOutputStream();
        }
        static void var(ByteBuffer b, int v) { while ((v & ~127) != 0) { b.put((byte) (v & 127 | 128)); v >>>= 7; } b.put((byte) v); }
        static void text(ByteBuffer b, String s) { byte[] d = s.getBytes(StandardCharsets.UTF_8); var(b, d.length); b.put(d); }
        static ByteBuffer buf() { return ByteBuffer.allocate(256); }
        synchronized void send(int packet, ByteBuffer body) throws IOException {
            ByteBuffer d = buf(); if (compressed) d.put((byte) 0); var(d, packet); if (body != null) d.put(body.flip()); d.flip();
            ByteBuffer f = buf(); var(f, d.remaining()); f.put(d); out.write(f.array(), 0, f.position());
        }
        int var(boolean count) throws IOException {
            int v = 0, s = 0;
            while (true) { int b = (count ? cur : in).readUnsignedByte(); if (count) left--; v |= (b & 127) << s; s += 7; if (b < 128) return v; }
        }
        int next() throws IOException {
            cur.skipNBytes(left); cur = in; left = length = var(false); BYTES.add(length); PACKETS.increment(); int whole = length;
            if (compressed) {
                int size = var(true);
                if (size > 0) {
                    byte[] packed = new byte[left], data = new byte[size]; in.readFully(packed); inflater.reset(); inflater.setInput(packed);
                    try { if (inflater.inflate(data) != size || !inflater.finished()) throw new IOException("bozuk sikistirma"); } catch (java.util.zip.DataFormatException e) { throw new IOException(e); }
                    cur = new DataInputStream(new ByteArrayInputStream(data)); left = size;
                }
            }
            int packet = var(true); if (packet < 256) TYPES[packet].add(whole);
            return packet;
        }
        byte[] rest() throws IOException { byte[] d = new byte[left]; cur.readFully(d); left = 0; return d; }
        IOException kicked(String at) throws IOException { return new IOException(at + ": " + new String(rest(), StandardCharsets.UTF_8).replaceAll("[^ -~]", "")); }

        void run() throws Exception {
            ByteBuffer b = buf(); var(b, 777); text(b, "127.0.0.1"); b.putShort((short) 25599); var(b, 2); send(0, b);
            b = buf(); text(b, "Bot" + id); UUID u = UUID.nameUUIDFromBytes(("Bot" + id).getBytes()); b.putLong(u.getMostSignificantBits()).putLong(u.getLeastSignificantBits()); send(0, b);
            for (int p; (p = next()) != 2; ) if (p == 0) throw kicked("giris"); else if (p == 3) { rest(); compressed = true; }
            send(3, null);
            b = buf(); text(b, "en_us"); b.put((byte) 8); var(b, 0); b.put((byte) 1).put((byte) 127); var(b, 1); b.put((byte) 0).put((byte) 1); var(b, 0); send(0, b);
            for (int p; (p = next()) != 3; ) {
                if (p == 0xF) { b = buf(); var(b, 0); send(7, b); }
                else if (p == 4) send(4, ByteBuffer.wrap(rest()).position(8));
                else if (p == 2) throw kicked("ayar");
            }
            send(3, null); PLAYING.incrementAndGet();
            Thread mover = new Thread(this::move); mover.setDaemon(true); mover.start();
            while (true) switch (next()) {
                case 0x2D -> send(0x1C, ByteBuffer.wrap(rest()).position(8));
                case 0xB -> send(0xB, buf().putFloat(25));
                case 0x20 -> throw kicked("atildi");
                case 0x49 -> {
                    int teleport = var(true); ByteBuffer d = ByteBuffer.wrap(rest()); boolean first = pos == null;
                    double x = d.getDouble(), y = d.getDouble(), z = d.getDouble(); d.position(48);
                    b = buf(); var(b, teleport); b.putDouble(x).putDouble(y).putDouble(z).putFloat(d.getFloat()).putFloat(d.getFloat());
                    pos = new double[]{x, y, z}; send(0, b);
                    if (first) send(0x2C, null);
                }
                case 0x68 -> { ITEM_BYTES.add(length); ITEMS.increment(); }
                default -> { }
            }
        }
        void move() {
            try {
                for (int t = id; ; t++) {
                    Thread.sleep(50); double[] p = pos; if (p == null) continue;
                    double a = t * 0.05;
                    send(0x1F, buf().putDouble(p[0] + Math.cos(a) * 0.8).putDouble(p[1]).putDouble(p[2] + Math.sin(a) * 0.8).putFloat(t * 3 % 360).putFloat(0).put((byte) 1));
                    send(0xD, null);
                }
            } catch (Exception e) { /* sunucu kapandi */ }
        }
    }
}
