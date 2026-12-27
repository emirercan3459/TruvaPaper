package net.truva.truvapaper.collision;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.truva.truvapaper.util.Verify;

/**
 * Air has no effect on entities. When everything an entity passed through this tick is air, the exact search for
 * the blocks it touched can be skipped.
 */
public final class InsideAir {

    /** -Dtruvapaper.insideAir=false turns the fast path off. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.insideAir", "true"));
    /** -Dtruvapaper.insideAir.verify=true always runs the original search and reports any block it finds. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.insideAir.verify") ? new Verify("inside air") : null;

    /** For fast entities the original search is cheaper than looking at the whole volume. */
    private static final int MAX_BLOCKS = 48;

    private InsideAir() {}

    public static boolean onlyAir(final ServerLevel level, final double minX, final double minY, final double minZ,
                                  final double maxX, final double maxY, final double maxZ) {
        final int x0 = Mth.floor(minX);
        final int y0 = Mth.floor(minY);
        final int z0 = Mth.floor(minZ);
        final int x1 = Mth.floor(maxX);
        final int y1 = Mth.floor(maxY);
        final int z1 = Mth.floor(maxZ);
        if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > MAX_BLOCKS) {
            return false;
        }
        LevelChunk chunk = null;
        int chunkX = Integer.MIN_VALUE;
        int chunkZ = Integer.MIN_VALUE;
        for (int x = x0; x <= x1; ++x) {
            for (int z = z0; z <= z1; ++z) {
                if (chunkX != x >> 4 || chunkZ != z >> 4) {
                    chunkX = x >> 4;
                    chunkZ = z >> 4;
                    chunk = level.getChunkAtIfLoadedUnchecked(chunkX, chunkZ);
                }
                if (chunk == null) {
                    return false;
                }
                for (int y = y0; y <= y1; ++y) {
                    if (!chunk.getBlockStateFinal(x, y, z).isAir()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
