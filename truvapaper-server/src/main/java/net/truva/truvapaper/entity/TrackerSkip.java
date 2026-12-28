package net.truva.truvapaper.entity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.truva.truvapaper.util.Verify;

/**
 * Who can see an entity is decided by distance. After a full check we know how many blocks are missing until the first
 * player crosses the border of the tracking range. Until players and entity together moved that far, the answer is the same.
 */
public final class TrackerSkip {

    /** -Dtruvapaper.trackerSkip=false turns the fast path off. Leaf's async tracker does not use it. */
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("truvapaper.trackerSkip", "true"));
    /** -Dtruvapaper.trackerSkip.verify=true always runs the full check and reports any change it makes. */
    public static final Verify VERIFY = Boolean.getBoolean("truvapaper.trackerSkip.verify") ? new Verify("tracker skip") : null;
    /** -Dtruvapaper.trackerMovers=false: if one player moved too far, all players are checked again instead of only this one. */
    public static final boolean MOVERS = ENABLED && Boolean.parseBoolean(System.getProperty("truvapaper.trackerMovers", "true"));
    /** -Dtruvapaper.trackerMovers.verify=true runs the full check after every check of single players. */
    public static final Verify MOVERS_VERIFY = Boolean.getBoolean("truvapaper.trackerMovers.verify") ? new Verify("tracker movers") : null;
    /** -Dtruvapaper.trackerPlayers=false: who can see a player is checked every tick for everybody around, and everything is checked again whenever any player enters another chunk. */
    public static final boolean PLAYERS = ENABLED && Boolean.parseBoolean(System.getProperty("truvapaper.trackerPlayers", "true"));
    /** A full check still runs this often, for example to notice reloaded settings. */
    public static final int FULL_CHECK_INTERVAL = 100;
    /** Room for rounding errors, in blocks. */
    public static final double MARGIN = 1.0E-4;

    private static final ClassValue<Boolean> CUSTOM_VISIBILITY = new ClassValue<>() {
        @Override
        protected Boolean computeValue(final Class<?> type) {
            try {
                return type.getMethod("broadcastToPlayer", ServerPlayer.class).getDeclaringClass() != Entity.class;
            } catch (final NoSuchMethodException ex) {
                return Boolean.TRUE;
            }
        }
    };

    private TrackerSkip() {}

    /** Everything {@link ServerPlayer#broadcastToPlayer} depends on. */
    public static int visibilityState(final ServerPlayer player) {
        return (player.isSpectator() ? 1 : 0) | (player.getCamera() == player ? 2 : 0);
    }

    /**
     * Players, and entities of plugins, decide on their own who can see them. For players of this level the reasons are known:
     * ChunkMap compares their {@link #visibilityState} every tick. Subclasses of plugins stay with the full check.
     */
    public static boolean hasCustomVisibility(final Entity entity) {
        if (PLAYERS && entity.getClass() == ServerPlayer.class) {
            return ((ServerPlayer) entity).truvapaper$trackerLevel != entity.level();
        }
        return CUSTOM_VISIBILITY.get(entity.getClass());
    }
}
