package dev.apoc.raid.renewal;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.event.BuildingRenewedEvent;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.PlacedBlocks;
import dev.apoc.raid.loot.world.SearchableBlocks;
import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * Puts the fixed buildings ({@link BuildingQuery.Building#renewed}) back as they were built with each refresh of the map:
 * doors shut, glass whole, holes in walls filled, containers and spawn markers back in their places; and what was built
 * in them, or left there in a block, is gone. The ruin they were built as they stay. So is the ground right under them.
 *
 * <p>The first time a block of one changes, whoever does it, what was there is noted in its chunk ({@link Wear}, told by
 * a mixin in {@link LevelChunk}), with the epoch the building is in ({@link RegionQuery#epochAt}). Once that is another,
 * all that is noted is put back, a chunk of it at a time: as the chunk loads, before anybody has seen it, or else once
 * nobody is within {@value #NEAR} blocks of it. What a block held is as it was at the first change, but for things in it,
 * which are not brought back: a container was filled in an epoch gone by, so it rolls anew.
 *
 * <p>What is done while a building waits for people to leave is of the epoch it is done in, and goes with the next refresh.
 *
 * <p>Not noted are blocks somebody else sees to ({@link #NOT_RENEWED}: a nest's veins, the light of lamps and relics, the
 * gates with a lock, which close by themselves), what is changed for good ({@link BuildingQuery#lasting(Runnable)}: the
 * last of making a chunk, a camp put down by the ark), and all this does itself, with whatever that sets off.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Renewals {
    private static final Logger LOG = LogUtils.getLogger();

    /** Blocks that come and go by their own rules: to a building they are air. */
    public static final TagKey<Block> NOT_RENEWED = TagKey.create(Registries.BLOCK, ApocRaid.id("not_renewed"));
    /** How near someone keeps a building as it is; as far as a nest's. */
    public static final double NEAR = 64;
    /** Blocks looked at in a tick, or little more: a chunk's part of a building is put back at once. */
    private static final int BLOCKS = 1000;
    private static final int EVERY = 20;
    /** As they were, water and sand staying put and nothing round them told. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    /** How deep the ground under a building is put back with it: over a crater its yard, of sand or gravel, would fall in again. */
    private static final int GROUND = 5;
    /** How far one stuck in a block put back is moved at most. */
    private static final int FREE = 6;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);
    /** On chunks: what has changed there. */
    public static final Supplier<AttachmentType<Wear>> WEAR = ATTACHMENTS.register("wear", () -> AttachmentType.builder(Wear::new).serialize(Wear.SERIALIZER).build());

    /** The chunks loaded that have any wear; those of them nobody can have seen yet; and those to be looked at this second. */
    private static final Set<LevelChunk> WORN = new ReferenceLinkedOpenHashSet<>(), UNSEEN = new ReferenceLinkedOpenHashSet<>();
    private static final Deque<LevelChunk> NEXT = new ArrayDeque<>();
    /** While something is put back. */
    private static boolean restoring;

    private Renewals() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    // ---- What changes.

    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk chunk)) return;
        look(level, chunk);
        if (!chunk.hasData(WEAR)) return;
        WORN.add(chunk);
        UNSEEN.add(chunk);
    }

    /** Looks whether {@code chunk} holds any of a renewed building, so that changes in it are noted. Done as it loads. */
    public static void look(ServerLevel level, LevelChunk chunk) {
        ((RenewedChunk) chunk).apoc_raid$setRenewed(BuildingQuery.get().renewedIn(level, chunk));
    }

    @SubscribeEvent
    static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getChunk() instanceof LevelChunk chunk)) return;
        WORN.remove(chunk);
        UNSEEN.remove(chunk);
    }

    /** The block at {@code pos} in {@code chunk}, which holds some of a renewed building, is about to be {@code state}. */
    public static void changing(LevelChunk chunk, BlockPos pos, BlockState state) {
        // Neither noted nor forgotten: a lamp back in its place may light a hole that is still to be filled.
        if (restoring) return;
        Wear wear = chunk.getExistingDataOrNull(WEAR.get());
        if (BuildingQuery.lasting()) {
            if (wear == null) return;
            wear.forget(pos);
            if (wear.isEmpty()) whole(chunk);
            return;
        }
        BlockState was = built(chunk.getBlockState(pos));
        if (was == built(state)) return;
        ServerLevel level = (ServerLevel) chunk.getLevel();
        Wear.Part noted = wear == null ? null : wear.of(pos);
        if (noted != null) {
            long epoch = epoch(level, noted.home);
            if (noted.epoch == epoch) return;
            wear.move(pos, noted, epoch);
            chunk.setUnsaved(true);
            return;
        }
        BuildingQuery.Building building = building(level, pos);
        if (building == null) return;
        if (wear == null) {
            wear = chunk.getData(WEAR);
            WORN.add(chunk);
        }
        BlockEntity entity = was.hasBlockEntity() ? chunk.getBlockEntity(pos) : null;
        wear.part(building.key(), building.home(), epoch(level, building.home()))
                .note(pos, new Wear.Was(was, entity == null ? null : entity.saveWithoutMetadata(level.registryAccess())));
        chunk.setUnsaved(true);
    }

    private static long epoch(ServerLevel level, BlockPos home) {
        return RegionQuery.get().at(level, home).epoch();
    }

    /** The renewed building {@code pos} is in, or in the ground right under; null if in none. */
    private static @Nullable BuildingQuery.Building building(ServerLevel level, BlockPos pos) {
        for (int up = 0; up <= GROUND; up++) {
            Optional<BuildingQuery.Building> building = BuildingQuery.get().at(level, pos.above(up));
            if (building.isPresent()) return building.filter(BuildingQuery.Building::renewed).orElse(null);
        }
        return null;
    }

    /** {@code state} as the building has it: without what is not of the building. */
    private static BlockState built(BlockState state) {
        return state.is(NOT_RENEWED) ? state.getFluidState().createLegacyBlock() : state;
    }

    private static void whole(LevelChunk chunk) {
        chunk.removeData(WEAR);
        chunk.setUnsaved(true);
        WORN.remove(chunk);
        UNSEEN.remove(chunk);
    }

    // ---- Putting it back.

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (WORN.isEmpty()) return;
        int left = BLOCKS;
        for (LevelChunk chunk : List.copyOf(UNSEEN)) {
            if (left <= 0) return;
            if (!reachable(chunk)) continue;
            UNSEEN.remove(chunk);
            left -= renew(chunk, true);
        }
        if (NEXT.isEmpty() && event.getServer().getTickCount() % EVERY == 0) NEXT.addAll(WORN);
        while (left > 0 && !NEXT.isEmpty()) {
            LevelChunk chunk = NEXT.poll();
            if (WORN.contains(chunk) && !UNSEEN.contains(chunk) && reachable(chunk)) left -= renew(chunk, false);
        }
    }

    /** Whether blocks can be set in {@code chunk}: the chunks round it are there, whose blocks those may look at, and so is whoever stands in it. */
    private static boolean reachable(LevelChunk chunk) {
        ServerLevel level = (ServerLevel) chunk.getLevel();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) if (level.getChunkSource().getChunkNow(chunk.getPos().x + x, chunk.getPos().z + z) == null) return false;
        }
        return level.areEntitiesLoaded(chunk.getPos().toLong());
    }

    /** Puts back what is due in {@code chunk}, whoever is near if nobody has seen it: how many blocks that was. */
    private static int renew(LevelChunk chunk, boolean unseen) {
        ServerLevel level = (ServerLevel) chunk.getLevel();
        Wear wear = chunk.getData(WEAR);
        int blocks = 0;
        for (Wear.Part part : wear.parts()) {
            if (epoch(level, part.home) == part.epoch) continue;
            if (!unseen && Director.activePlayers(level).stream().anyMatch(p -> part.box().distanceToSqr(p.position()) < NEAR * NEAR)) continue;
            wear.remove(part);
            restoring = true;
            try {
                BuildingQuery.lasting(() -> putBack(level, part));
            } finally {
                restoring = false;
            }
            blocks += part.size();
        }
        if (wear.isEmpty()) whole(chunk);
        else if (blocks > 0) chunk.setUnsaved(true);
        return blocks;
    }

    private static void putBack(ServerLevel level, Wear.Part part) {
        List<BlockPos> places = new ArrayList<>();
        part.forEach((pos, was) -> {
            if (putBack(level, pos, was)) places.add(pos);
            PlacedBlocks.mark(level, pos, false);
            SearchableBlocks.backInPlace(level, pos);
        });
        for (BlockPos pos : places) drain(level, pos);
        NeoForge.EVENT_BUS.post(new BuildingRenewedEvent(level, part.home, places));
        for (Entity e : level.getEntities((Entity) null, part.box(), e -> !e.isSpectator() && !e.isPassenger() && !e.noPhysics && !(e instanceof BlockAttachedEntity))) free(level, e);
        LOG.debug("Put back {} blocks of the building at {} in {}, about {}", places.size(), part.home.toShortString(), level.dimension().location(), part.box().getCenter());
    }

    /** Has {@code pos} be as it was, unless it is; what is in it goes. */
    private static boolean putBack(ServerLevel level, BlockPos pos, Wear.Was was) {
        BlockState now = level.getBlockState(pos);
        Clearable.tryClear(level.getBlockEntity(pos));
        if (built(now) == was.state()) return false;
        // One of the same block keeps what else it knows: a lamp where its light is, a container the epoch it is of.
        boolean another = !now.is(was.state().getBlock());
        level.setBlock(pos, was.state(), FLAGS);
        BlockEntity entity = another && was.entity() != null ? level.getBlockEntity(pos) : null;
        if (entity != null) {
            entity.loadWithComponents(was.entity(), level.registryAccess());
            // The things in it have been taken, or dropped as it broke.
            Clearable.tryClear(entity);
            entity.setChanged();
        }
        return true;
    }

    /** What ran from {@code pos}, or through it, looks again whether anything feeds it. */
    private static void drain(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            FluidState fluid = level.getFluidState(pos.relative(side));
            if (!fluid.isEmpty() && !fluid.isSource()) level.scheduleTick(pos.relative(side), fluid.getType(), fluid.getType().getTickDelay(level));
        }
    }

    /** One stuck in what was put back (a monster, a corpse, things dropped) comes out of it, to the nearest place with room. */
    private static void free(ServerLevel level, Entity stuck) {
        AABB box = stuck.getBoundingBox().deflate(1.0e-3);
        if (level.noBlockCollision(stuck, box)) return;
        Optional<BlockPos> free = BlockPos.findClosestMatch(stuck.blockPosition(), FREE, FREE,
                pos -> level.noBlockCollision(stuck, box.move(Vec3.atBottomCenterOf(pos).subtract(stuck.position()))));
        free.ifPresent(pos -> stuck.teleportTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        WORN.clear();
        UNSEEN.clear();
        NEXT.clear();
    }
}
