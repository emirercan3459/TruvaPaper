import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.truva.truvapaper.world.WorldGate;

/** WorldGate testi, Minecraft gerekmez. Kullanim: bench/gate.sh
 *  1) zorla: butun thread'ler durmadan olay cagirir ve birbirinin dunyasina girer. Kilitlenme, ayni anda iki sahip veya kaybolan/cogalan esya hatadir.
 *  2) tps: bir dunya tick basina 150 ms harcar, digerleri 20 TPS'te kalmali. */
public class GateTest {
    static final class World {
        final WorldGate gate; int items = 1000; int inUse; long ticks; volatile long progress;
        World(int i) { gate = new WorldGate("dunya" + i); }
        /** Bilerek korumasiz: iki sahip olursa burada yakalanir */
        void touch(Runnable r) { if (!gate.isOwner() || inUse++ != 0) ERRORS.incrementAndGet(); r.run(); inUse--; }
    }
    static final AtomicLong ERRORS = new AtomicLong(), EVENTS = new AtomicLong(), CROSS = new AtomicLong();
    static volatile boolean stop;

    static void plugin(World[] w, SplittableRandom r, int depth) {
        EVENTS.incrementAndGet();
        World a = w[r.nextInt(w.length)], b = w[r.nextInt(w.length)];
        a.gate.enter(); b.gate.enter(); CROSS.incrementAndGet();
        // Envanter aktarimi: oku, dusun, yaz
        if (a != b) { int[] n = new int[2]; a.touch(() -> n[0] = a.items); b.touch(() -> n[1] = b.items); if (r.nextInt(4) == 0) Thread.onSpinWait();
            if (n[0] > 0) { a.touch(() -> a.items = n[0] - 1); b.touch(() -> b.items = n[1] + 1); } }
        if (depth < 3 && r.nextInt(3) == 0) a.gate.callPlugins(() -> plugin(w, r, depth + 1));
    }

    static void await(World[] w, List<Thread> threads, int seconds) throws Exception {
        long[] last = new long[w.length];
        for (int s = 0; s < seconds; s++) {
            Thread.sleep(1000);
            for (int i = 0; i < w.length; i++) {
                if (w[i].progress == last[i]) { System.out.println("KILITLENDI: dunya" + i); for (Thread t : threads) System.out.println(t.getName() + " " + t.getState() + " " + Arrays.toString(Arrays.copyOf(t.getStackTrace(), 6))); System.exit(1); }
                last[i] = w[i].progress;
            }
        }
        stop = true; for (Thread t : threads) { t.join(5000); if (t.isAlive()) { System.out.println("DURMADI: " + t.getName()); System.exit(1); } }
    }

    static Thread start(String name, List<Thread> all, Runnable r) {
        Thread t = new Thread(() -> { try { r.run(); } catch (Throwable e) { ERRORS.incrementAndGet(); e.printStackTrace(System.out); } }, name); t.setDaemon(true); all.add(t); t.start(); return t;
    }

    public static void main(String[] a) throws Exception {
        World[] w = new World[8]; for (int i = 0; i < w.length; i++) w[i] = new World(i);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < w.length; i++) { World me = w[i]; SplittableRandom r = new SplittableRandom(i);
            start("dunya" + i, threads, () -> { while (!stop) { me.gate.beginTick();
                for (int e = 0; e < 5; e++) { me.touch(() -> me.ticks++); me.gate.callPlugins(() -> plugin(w, r, 0)); me.touch(() -> me.ticks++); }
                me.gate.endTick(); me.progress++; } }); }
        SplittableRandom mr = new SplittableRandom(99);
        start("ana", threads, () -> { while (!stop) { WorldGate.runPlugins(() -> plugin(w, mr, 0)); if (mr.nextInt(8) == 0) LockSupportPark(); } });
        await(w, threads, 20);
        int sum = 0; for (World x : w) sum += x.items;
        System.out.println("zorla: olay=" + EVENTS + " capraz=" + CROSS + " hata=" + ERRORS + " esya=" + sum + "/" + w.length * 1000 + (ERRORS.get() == 0 && sum == w.length * 1000 ? " TAMAM" : " BASARISIZ"));
        if (ERRORS.get() != 0 || sum != w.length * 1000) System.exit(1);

        stop = false; threads.clear(); World[] v = new World[4]; for (int i = 0; i < v.length; i++) v[i] = new World(i);
        for (int i = 0; i < v.length; i++) { World me = v[i]; int cost = i == 0 ? 150 : 10;
            start("dunya" + i, threads, () -> { long next = System.nanoTime(); while (!stop) { me.gate.beginTick(); busy(cost / 2); me.gate.callPlugins(() -> busy(1)); busy(cost / 2); me.gate.endTick(); me.progress++;
                next = Math.max(next + 50_000_000L, System.nanoTime() - 50_000_000L); long d = next - System.nanoTime(); if (d > 0) try { Thread.sleep(d / 1_000_000, (int) (d % 1_000_000)); } catch (InterruptedException e) { return; } } }); }
        // Ana thread: her tick 2 ms eklenti isi, 10 tick'te bir yavas dunyaya da dokunur
        long[] worst = new long[1]; AtomicLong n = new AtomicLong();
        start("ana", threads, () -> { while (!stop) { long t = System.nanoTime(); WorldGate.runPlugins(() -> { busy(2); v[1].gate.enter(); if (n.incrementAndGet() % 10 == 0) v[0].gate.enter(); }); worst[0] = Math.max(worst[0], System.nanoTime() - t); try { Thread.sleep(48); } catch (InterruptedException e) { return; } } });
        await(v, threads, 15);
        for (int i = 0; i < v.length; i++) System.out.printf(Locale.ROOT, "tps: dunya%d %.1f%n", i, v[i].progress / 15.0);
        System.out.printf(Locale.ROOT, "tps: ana thread en uzun bekleme %.0f ms, hata=%d%n", worst[0] / 1e6, ERRORS.get());
        System.exit(ERRORS.get() == 0 ? 0 : 1);
    }
    static void LockSupportPark() { java.util.concurrent.locks.LockSupport.parkNanos(200_000); }
    static void busy(int ms) { long e = System.nanoTime() + ms * 1_000_000L; while (System.nanoTime() < e) Thread.onSpinWait(); }
}
