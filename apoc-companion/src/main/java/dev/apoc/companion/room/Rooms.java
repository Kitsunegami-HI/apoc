package dev.apoc.companion.room;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.squad.Sightings;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The rooms the squads have asked about, on the server (the squad AI plan, 七: 认出房间): found when a door is ordered, a
 * flood fill ({@link RoomFill}) spread over ticks, {@link #BUDGET} cells a tick for all of them together, so no tick is
 * held up; kept until a block in or round one of them changes (placed, broken, blown up, set), then found again when next
 * asked for.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Rooms {
    /** How many cells all fills go through in a tick, at most. */
    public static final int BUDGET = 400;
    /** A room not asked for in this long is forgotten (ticks): every block change in the world is checked against those kept. */
    static final int FORGET = 1200;

    private record Key(ResourceKey<Level> level, long door, Direction out) {}

    private static final class Found {
        final RoomFill fill;
        final BlockPos door;
        @Nullable Room room;
        @Nullable AABB box;
        /** When it was last asked for (the server's tick). */
        long asked;

        Found(RoomFill fill, BlockPos door) {
            this.fill = fill;
            this.door = door;
        }
    }

    private static final Map<Key, Found> FOUND = new HashMap<>();
    /** The server's ticks, counted here. */
    private static long ticks;

    private Rooms() {}

    /**
     * The room behind {@code door} going in against {@code out}, if it has been found; null while it is being found (from
     * this call on, if it was not yet asked for).
     *
     * @param extra cells the fill must not go through besides the door's (a hole's)
     */
    public static @Nullable Room get(ServerLevel level, BlockPos door, Direction out, List<BlockPos> extra) {
        Key key = new Key(level.dimension(), door.asLong(), out);
        Found f = FOUND.get(key);
        if (f == null) {
            f = new Found(new RoomFill(cells(level), door, out, RoomFill.CAP, extra), door.immutable());
            FOUND.put(key, f);
        }
        f.asked = ticks;
        return f.room;
    }

    public static @Nullable Room get(ServerLevel level, BlockPos door, Direction out) {
        return get(level, door, out, List.of());
    }

    /** For tests: whether the room behind {@code door} is cached, found. */
    public static boolean cached(ServerLevel level, BlockPos door, Direction out) {
        Found f = FOUND.get(new Key(level.dimension(), door.asLong(), out));
        return f != null && f.room != null;
    }

    /** What the fill reads of {@code level}: doors, steps, what one stands in, what not. */
    public static Cells cells(ServerLevel level) {
        return new Cells() {
            @Override
            public Kind at(int x, int y, int z) {
                BlockPos pos = new BlockPos(x, y, z);
                BlockState state = level.getBlockState(pos);
                if (Sightings.door(state)) return Kind.DOOR;
                if (!state.getFluidState().isEmpty() && !state.getFluidState().is(FluidTags.WATER)) return Kind.SOLID;
                VoxelShape shape = state.getCollisionShape(level, pos);
                if (shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.2) return Kind.OPEN;
                if (state.getBlock() instanceof StairBlock) return Kind.STEP;
                if (state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM) return Kind.STEP;
                return Kind.SOLID;
            }

            @Override
            public boolean loaded(int x, int y, int z) {
                return level.isLoaded(new BlockPos(x, y, z));
            }
        };
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        ticks++;
        if (FOUND.isEmpty()) return;
        if (ticks % 100 == 0) FOUND.values().removeIf(f -> ticks - f.asked > FORGET);
        int budget = BUDGET;
        for (Found f : FOUND.values()) {
            if (f.room != null) continue;
            int before = f.fill.processed();
            f.fill.step(budget);
            budget -= Math.max(1, f.fill.processed() - before);
            if (f.fill.done()) {
                f.room = f.fill.result();
                AABB box = f.room.box();
                f.box = (box != null ? box : new AABB(f.door)).inflate(2);
            }
            if (budget <= 0) break;
        }
        if (FOUND.size() > 256) FOUND.values().removeIf(f -> f.room != null);
    }

    /** A block changed at {@code pos} in {@code level}: what was found in or round it is found again when next asked for. */
    static void changed(Level level, BlockPos pos) {
        if (level.isClientSide() || FOUND.isEmpty()) return;
        for (Iterator<Map.Entry<Key, Found>> it = FOUND.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Key, Found> e = it.next();
            if (!e.getKey().level().equals(level.dimension())) continue;
            Found f = e.getValue();
            boolean near = f.box != null ? f.box.contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)
                    : f.door.closerThan(pos, RoomFill.CAP / 8.0);
            if (near) it.remove();
        }
    }

    @SubscribeEvent
    static void neighbours(BlockEvent.NeighborNotifyEvent event) {
        if (event.getLevel() instanceof Level level) changed(level, event.getPos());
    }

    @SubscribeEvent
    static void broken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level) changed(level, event.getPos());
    }

    @SubscribeEvent
    static void placed(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof Level level) changed(level, event.getPos());
    }

    @SubscribeEvent
    static void blown(ExplosionEvent.Detonate event) {
        for (BlockPos pos : event.getAffectedBlocks()) changed(event.getLevel(), pos);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        FOUND.clear();
    }
}
