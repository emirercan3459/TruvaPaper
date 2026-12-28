package net.truva.truvapaper.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.truva.truvapaper.util.Verify;

/**
 * Finds the chunks in which mobs may spawn. The question for every chunk is whether a player is near enough; instead of following
 * the references from the chunk to its players, neighbouring chunks look at the same few numbers.
 */
public final class SpawnChunks {

    /** -Dtruvapaper.spawnChunks=false for the original behaviour. */
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("truvapaper.spawnChunks"));
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.spawnChunks.verify") ? new Verify("spawn chunks") : null;
    /** Players further away than this are not known to a chunk, whatever radius a plugin sets. */
    private static final int MAX_CHUNKS = ca.spottedleaf.moonrise.patches.chunk_tick_iteration.ChunkTickConstants.PLAYER_SPAWN_TRACK_RANGE;
    private static final int SHIFT = 3;

    /** The players who can reach one of 8 x 8 chunks. */
    private static final class Cell {
        double[] x = new double[4], z = new double[4], range = new double[4];
        int[] chunkX = new int[4], chunkZ = new int[4];
        int size;

        int add() {
            if (this.size == this.x.length) {
                final int length = this.size * 2;
                this.x = Arrays.copyOf(this.x, length);
                this.z = Arrays.copyOf(this.z, length);
                this.range = Arrays.copyOf(this.range, length);
                this.chunkX = Arrays.copyOf(this.chunkX, length);
                this.chunkZ = Arrays.copyOf(this.chunkZ, length);
            }
            return this.size++;
        }
    }

    private static final Cell EMPTY = new Cell();

    private final Long2ObjectOpenHashMap<Cell> cells = new Long2ObjectOpenHashMap<>();
    /** Used again in the next tick. */
    private final List<Cell> pool = new ArrayList<>();
    private int used;
    private List<ServerPlayer> players = List.of();
    private Cell last;
    private long lastKey;

    /** Players do not move until all chunks have been asked. */
    public void begin(final List<ServerPlayer> players) {
        this.cells.clear();
        this.last = null;
        this.used = 0;
        this.players = players;
    }

    public boolean isNearPlayer(final long chunk) {
        final int x = ChunkPos.getX(chunk), z = ChunkPos.getZ(chunk);
        final long key = ChunkPos.pack(x >> SHIFT, z >> SHIFT);
        Cell cell = this.last;
        if (cell == null || key != this.lastKey) {
            cell = this.cells.get(key);
            if (cell == null) {
                this.cells.put(key, cell = this.find(x >> SHIFT << SHIFT, z >> SHIFT << SHIFT));
            }
            this.last = cell;
            this.lastKey = key;
        }
        final double centerX = (x << 4) + 8, centerZ = (z << 4) + 8;
        for (int i = 0; i < cell.size; i++) {
            final double dx = centerX - cell.x[i], dz = centerZ - cell.z[i];
            if (dx * dx + dz * dz < cell.range[i] && Math.abs(cell.chunkX[i] - x) <= MAX_CHUNKS && Math.abs(cell.chunkZ[i] - z) <= MAX_CHUNKS) {
                return true;
            }
        }
        return false;
    }

    private Cell find(final int minX, final int minZ) {
        final int maxX = minX + (1 << SHIFT) - 1, maxZ = minZ + (1 << SHIFT) - 1;
        Cell cell = EMPTY;
        for (final ServerPlayer player : this.players) {
            final ChunkPos at = player.chunkPosition();
            if (at.x() < minX - MAX_CHUNKS || at.x() > maxX + MAX_CHUNKS || at.z() < minZ - MAX_CHUNKS || at.z() > maxZ + MAX_CHUNKS || player.isSpectator()) {
                continue;
            }
            final var event = player.playerNaturallySpawnedEvent;
            if (event == null || event.isCancelled()) {
                continue;
            }
            if (cell == EMPTY) {
                if (this.used == this.pool.size()) {
                    this.pool.add(new Cell());
                }
                cell = this.pool.get(this.used++);
                cell.size = 0;
            }
            final int i = cell.add();
            cell.x[i] = player.getX();
            cell.z[i] = player.getZ();
            cell.range[i] = (double) ((event.getSpawnRadius() << 4) * (event.getSpawnRadius() << 4));
            cell.chunkX[i] = at.x();
            cell.chunkZ[i] = at.z();
        }
        return cell;
    }
}
