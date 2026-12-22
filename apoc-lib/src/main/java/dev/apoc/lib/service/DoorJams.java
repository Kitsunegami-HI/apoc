package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Doors that will not move: open or shut, a jammed door stays as it is, whoever works it (a player, a mob, a keycard
 * reader, redstone), until what jams it is gone. It does not keep a door from being broken or blown up. Provided by
 * apoc-facility, which knows every kind of door there is; without it no door jams. Lib 1.40.0.
 *
 * <p>A door is every block of it: any of them may be asked about, and jamming one jams the door. Each cause jams a door
 * on its own, and it moves again once all have let go. A cause is named for whoever jams
 * ({@code apoc_raid:nest_veins}); its name, {@code door_jam.<namespace>.<path>} in the language files, is told to a
 * player who tries the door, and {@code textures/door_jam/<path>.png} in its namespace, if there, is drawn over the
 * door.
 */
public interface DoorJams {
    /** The block a door goes by (a tall door's lower half), if {@code pos} is part of one. Either side. */
    Optional<BlockPos> door(Level level, BlockPos pos);

    /** What jams the door at {@code pos}: empty if it moves, or there is none. Either side. */
    Optional<ResourceLocation> by(Level level, BlockPos pos);

    /**
     * Jams the door at {@code pos}, saved with the world, until {@link #free} or for {@code ticks} (0: until freed).
     * Whether there is a door.
     */
    boolean jam(ServerLevel level, BlockPos pos, ResourceLocation cause, int ticks);

    /**
     * {@code cause} lets go of the door at {@code pos}. Whether it held it. A door whose chunk is not loaded is known only by
     * the block it goes by ({@link #door}): keep that. It lets go of it as the chunk is loaded.
     */
    boolean free(ServerLevel level, BlockPos pos, ResourceLocation cause);

    /** Whether the door at {@code pos} is jammed. */
    static boolean jammed(Level level, BlockPos pos) {
        return get().by(level, pos).isPresent();
    }

    DoorJams ABSENT = new DoorJams() {
        @Override
        public Optional<BlockPos> door(Level level, BlockPos pos) {
            return Optional.empty();
        }

        @Override
        public Optional<ResourceLocation> by(Level level, BlockPos pos) {
            return Optional.empty();
        }

        @Override
        public boolean jam(ServerLevel level, BlockPos pos, ResourceLocation cause, int ticks) {
            return false;
        }

        @Override
        public boolean free(ServerLevel level, BlockPos pos, ResourceLocation cause) {
            return false;
        }
    };

    ServiceKey<DoorJams> KEY = new ServiceKey<>(ApocLib.id("door_jams"), DoorJams.class, ABSENT);

    /** Whoever provides it. */
    static DoorJams get() {
        return ApocServices.get(KEY);
    }
}
