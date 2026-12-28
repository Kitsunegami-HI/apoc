package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.camp.CampGround;
import dev.apoc.ark.moving.Before;
import dev.apoc.ark.moving.MovingJobs;
import dev.apoc.ark.moving.MovingKind;
import dev.apoc.ark.moving.MovingKind.Footing;
import dev.apoc.ark.moving.MovingKind.MovesWith;
import dev.apoc.ark.moving.MovingKinds;
import dev.apoc.ark.moving.MovingSites;
import dev.apoc.ark.moving.MovingState;
import dev.apoc.ark.moving.Trees;
import dev.apoc.ark.moving.MovingState.Standing;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.lib.event.MovingStructureEvent;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.TownQuery;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The structures that change place ({@link MovingJobs}) that other mods bring by data: dug into the ground and in the
 * air, more than one of a kind, what was there put back as it was, and a server stopping part-way. On the flat
 * overworld, whose grass is at y {@value #GRASS}. The shop and the sniper nest have tests of their own.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class MovingTests {
    private static final String ROOM = "gametest/room";
    static final String BATCH = "apoc_ark.moving";
    private static final int GRASS = -61;
    private static final int TIMEOUT = 12000;
    private static final int RADIUS = 256;
    /** A pit, its two lowest layers in the ground, wider than a chunk; and a rock in the air with one who came with it. */
    private static final ResourceLocation PIT = ApocArk.id("gametest/pit"), ROCK = ApocArk.id("gametest/rock");
    private static final int PIT_WIDE = 20, PIT_HIGH = 4, DEPTH = 2, BEDS = 8, ROCK_WIDE = 6, LOW = 10, HIGH = 20;
    private static final AtomicLong EPOCH = new AtomicLong();

    private MovingTests() {}

    private static ServerLevel surface(GameTestHelper h) {
        return h.getLevel().getServer().getLevel(Level.OVERWORLD);
    }

    /** A template of {@code size}, each block as {@code block} says: null leaves what is there. */
    private static void template(ServerLevel level, ResourceLocation id, BlockPos size, Function<BlockPos, BlockState> block, @Nullable EntityType<?> with) {
        CompoundTag nbt = new CompoundTag();
        nbt.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        nbt.put("size", ints(size));
        ListTag palette = new ListTag(), blocks = new ListTag();
        List<BlockState> states = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.ZERO, size.offset(-1, -1, -1))) {
            BlockState state = block.apply(p);
            if (state == null) continue;
            if (!states.contains(state)) {
                states.add(state);
                palette.add(NbtUtils.writeBlockState(state));
            }
            CompoundTag b = new CompoundTag();
            b.put("pos", ints(p));
            b.putInt("state", states.indexOf(state));
            blocks.add(b);
        }
        nbt.put("palette", palette);
        nbt.put("blocks", blocks);
        ListTag entities = new ListTag();
        if (with != null) {
            CompoundTag e = new CompoundTag(), its = new CompoundTag();
            BlockPos at = new BlockPos(size.getX() / 2, size.getY() - 1, size.getZ() / 2);
            ListTag pos = new ListTag();
            for (double d : new double[] {at.getX() + 0.5, at.getY(), at.getZ() + 0.5}) pos.add(DoubleTag.valueOf(d));
            e.put("pos", pos);
            e.put("blockPos", ints(at));
            its.putString("id", EntityType.getKey(with).toString());
            its.putBoolean("Invulnerable", true);
            its.putBoolean("NoGravity", true);
            e.put("nbt", its);
            entities.add(e);
        }
        nbt.put("entities", entities);
        level.getStructureManager().getOrCreate(id).load(level.registryAccess().lookupOrThrow(Registries.BLOCK), nbt);
    }

    private static ListTag ints(BlockPos p) {
        ListTag list = new ListTag();
        for (int i : new int[] {p.getX(), p.getY(), p.getZ()}) list.add(IntTag.valueOf(i));
        return list;
    }

    private static final Function<BlockPos, BlockState> PIT_BLOCKS = p -> {
        boolean rim = p.getX() == 0 || p.getZ() == 0 || p.getX() == PIT_WIDE - 1 || p.getZ() == PIT_WIDE - 1;
        if (p.getY() == 0) return Blocks.OBSIDIAN.defaultBlockState();
        // The rim keeps the ground as it is; fences over the middle, saved unjoined, over the edges of chunks.
        if (rim) return null;
        // Beds the length of it, in two rows half a bed apart: wherever a chunk ends, one lies over the edge.
        if (p.getY() == 1 && (p.getZ() == 5 || p.getZ() == 7)) {
            int along = p.getX() - (p.getZ() == 5 ? 1 : 2);
            if (along >= 0 && along < BEDS * 2) {
                return Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST).setValue(BedBlock.PART, along % 2 == 0 ? BedPart.FOOT : BedPart.HEAD);
            }
        }
        return p.getY() == DEPTH && p.getZ() == PIT_WIDE / 2 ? Blocks.OAK_FENCE.defaultBlockState() : Blocks.AIR.defaultBlockState();
    };
    /** Bedrock, a lone torch hanging on nothing on top. */
    private static final Function<BlockPos, BlockState> ROCK_BLOCKS = p -> p.getY() < 2 ? Blocks.CRYING_OBSIDIAN.defaultBlockState()
            : p.equals(new BlockPos(1, 3, 1)) ? Blocks.TORCH.defaultBlockState() : Blocks.AIR.defaultBlockState();

    private static MovingKind kind(ResourceLocation template, Footing footing, int count, int depth, boolean asSaved) {
        return new MovingKind(List.of(template), footing, MovesWith.MAP, count, 0, 64, 48, 32, 2, 4, depth, UniformInt.of(LOW, HIGH), Optional.empty(),
                Optional.empty(), Optional.empty(), asSaved, Optional.empty());
    }

    // ---- What is kept.

    /** All that is noted of one, the ground it stood on with it, and what each kind was done for, survives being saved. */
    @GameTest(template = ROOM)
    public static void whatStandsIsKept(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MovingState state = new MovingState();
        Standing one = new Standing(PIT, "minecraft:overworld 100 200 256 @2", Level.OVERWORLD, PIT, new BlockPos(330, 64, 210), Rotation.CLOCKWISE_90,
                new BoundingBox(330, 64, 210, 336, 68, 213), List.of(UUID.randomUUID(), UUID.randomUUID()), Optional.of("keeps"), new Before(), true);
        UUID gone = UUID.randomUUID();
        state.add(one);
        state.noteGone(List.of(gone));
        CompoundTag saved = state.save(new CompoundTag(), level.registryAccess());
        MovingState again = MovingState.load(saved, level.registryAccess());
        h.assertTrue(again.save(new CompoundTag(), level.registryAccess()).equals(saved), "not read back as it was saved");
        Standing read = again.standing(PIT).getFirst();
        h.assertTrue(read.cycle().equals(one.cycle()) && read.origin().equals(one.origin()) && read.rotation() == one.rotation() && read.box().equals(one.box())
                && read.occupants().equals(one.occupants()) && read.staysWithout().equals(one.staysWithout()) && read.whole() && read.template().equals(PIT), "read back: " + read);
        h.assertTrue(again.isGone(gone) && !again.isGone(one.occupants().getFirst()), "who went is not read back as it was");
        h.succeed();
    }

    /** One who went with the structure it came with is not let in as its chunk loads, and the boat it was in is empty. */
    @GameTest(template = ROOM, batch = BATCH + "_gone")
    public static void whoWentLeavesTheBoatTheyWereIn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Entity boat = h.spawn(EntityType.BOAT, new BlockPos(1, 1, 1)), one = h.spawn(EntityType.ARMOR_STAND, new BlockPos(1, 1, 1));
        CompoundTag unloaded = new CompoundTag();
        h.assertTrue(one.startRiding(boat, true) && boat.save(unloaded), "it is not in the boat");
        one.discard();
        boat.discard();
        MovingState.get(level.getServer()).noteGone(List.of(one.getUUID()));
        List<Entity> loaded = EntityType.loadEntitiesRecursive(List.of(unloaded), level).toList();
        level.addLegacyChunkEntities(loaded.stream());
        boolean afloat = level.getEntity(boat.getUUID()) != null, back = level.getEntity(one.getUUID()) != null, empty = loaded.getFirst().getPassengers().isEmpty();
        loaded.forEach(Entity::discard);
        h.assertTrue(loaded.size() == 2 && afloat && !back && empty, "of the two loaded " + loaded + ", the boat is " + (afloat ? "there" : "gone") + ", who went is "
                + (back ? "back" : "not") + ", and the boat is " + (empty ? "empty" : "not empty"));
        h.succeed();
    }

    /**
     * A tree with a trunk where one is to stand is felled whole, its bough and leaves outside too. The tree beside it, whose
     * trunk is not there, stays, and so do leaves someone put there and a wall of logs that runs on outside.
     */
    @GameTest(template = ROOM, batch = BATCH + "_trees", skyAccess = true)
    public static void theirTreesAreFelledWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockState log = Blocks.OAK_LOG.defaultBlockState(), leaf = Blocks.OAK_LEAVES.defaultBlockState();
        BlockPos in = h.absolutePos(new BlockPos(2, 1, 2));
        level.setBlockAndUpdate(in.below(), Blocks.STONE.defaultBlockState());
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        // Its trunk, a bough askew, and leaves one and two steps off; all but the trunk outside the one column.
        for (int y = 0; y < 3; y++) all.put(in.above(y), log);
        List<BlockPos> goes = new ArrayList<>(List.of(in, in.above(), in.above(2), in.offset(1, 3, 1), in.offset(2, 3, 1), in.offset(3, 3, 1)));
        all.put(goes.get(3), log);
        all.put(goes.get(4), leaf.setValue(LeavesBlock.DISTANCE, 1));
        all.put(goes.get(5), leaf.setValue(LeavesBlock.DISTANCE, 2));
        // Next to it, another's: nearer that one's trunk than this one's. And one put there by hand.
        BlockPos other = in.offset(4, 3, 1), byHand = in.offset(-1, 2, 0);
        all.put(other, leaf.setValue(LeavesBlock.DISTANCE, 1));
        all.put(other.above(), log);
        all.put(byHand, leaf.setValue(LeavesBlock.DISTANCE, 1).setValue(LeavesBlock.PERSISTENT, true));
        all.forEach((p, s) -> level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        List<BlockPos> felled = new ArrayList<>();
        Trees.fell(level, new BoundingBox(in), (l, p, s) -> {
            h.assertTrue(s.isAir(), "puts in " + s);
            felled.add(p.immutable());
        });
        h.assertTrue(Set.copyOf(felled).equals(Set.copyOf(goes)) && felled.size() == goes.size(), "felled " + felled + ", not " + goes);
        // Without a leaf of its own it is something built: only what is in the way goes.
        level.setBlock(goes.get(4), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        felled.clear();
        Trees.fell(level, new BoundingBox(in), (l, p, s) -> felled.add(p.immutable()));
        h.assertTrue(Set.copyOf(felled).equals(Set.of(in, in.above(), in.above(2))), "of a wall it took " + felled);
        all.keySet().forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        h.succeed();
    }

    /** So is one as high as the cedars of apoc-land: a bare trunk of 24 with stubs of dead branches, and all of the crown on the upper part of it. */
    @GameTest(template = ROOM, batch = BATCH + "_trees", skyAccess = true)
    public static void aTallTreeIsFelledToItsTop(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos in = h.absolutePos(new BlockPos(3, 1, 3));
        level.setBlockAndUpdate(in.below(), Blocks.STONE.defaultBlockState());
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        for (int y = 0; y < 24; y++) all.put(in.above(y), Blocks.SPRUCE_LOG.defaultBlockState());
        for (int y = 4; y < 12; y += 2) all.put(in.above(y).relative(Direction.from2DDataValue(y / 2)), Blocks.OAK_FENCE.defaultBlockState());
        for (int y = 13; y <= 24; y++) for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            // Each as many steps from the trunk as it is along the two sides of a square, and over its top one more.
            int far = Math.abs(x) + Math.abs(z) + (y == 24 ? 1 : 0);
            if (far > 0 && x * x + z * z <= 9 - (y - 13) / 2) all.put(in.offset(x, y, z), Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, far));
        }
        all.forEach((p, s) -> level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        Trees.setTestBranch(Blocks.OAK_FENCE);
        Set<BlockPos> felled = new HashSet<>();
        try {
            Trees.fell(level, new BoundingBox(in), (l, p, s) -> felled.add(p.immutable()));
        } finally {
            Trees.setTestBranch(null);
            all.keySet().forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        }
        h.assertTrue(all.size() > 200 && felled.equals(all.keySet()), "of " + all.size() + " blocks it felled " + felled.size());
        h.succeed();
    }

    /** One whose limbs are blocks of their own goes with those and with what leaves they hold; the next tree's, a corner off, stay; and a bare one is a tree too. */
    @GameTest(template = ROOM, batch = BATCH + "_trees", skyAccess = true)
    public static void aTreeWithBranchesIsFelledWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockState log = Blocks.OAK_LOG.defaultBlockState(), limb = Blocks.OAK_FENCE.defaultBlockState(), leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1);
        BlockPos in = h.absolutePos(new BlockPos(2, 1, 2)), out = in.offset(2, 3, 0), next = out.offset(1, 1, 0);
        level.setBlockAndUpdate(in.below(), Blocks.STONE.defaultBlockState());
        List<BlockPos> goes = new ArrayList<>(List.of(in, in.above(), in.above(2), in.offset(1, 2, 0), in.offset(2, 2, 0), out, out.above()));
        for (BlockPos p : goes) level.setBlock(p, p.getX() == in.getX() ? log : p.equals(out.above()) ? leaf : limb, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlock(next, limb, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        Trees.setTestBranch(Blocks.OAK_FENCE);
        try {
            Set<BlockPos> felled = new HashSet<>();
            Trees.fell(level, new BoundingBox(in), (l, p, s) -> felled.add(p.immutable()));
            h.assertTrue(felled.equals(Set.copyOf(goes)), "felled " + felled + ", not " + goes);
            level.setBlock(goes.removeLast(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            felled.clear();
            Trees.fell(level, new BoundingBox(in), (l, p, s) -> felled.add(p.immutable()));
            h.assertTrue(felled.equals(Set.copyOf(goes)), "of a bare one it felled " + felled + ", not " + goes);
        } finally {
            Trees.setTestBranch(null);
        }
        goes.add(next);
        goes.forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        h.succeed();
    }

    /** What grew on a tree goes with it, to the end of what hung from that; what something else holds stays. */
    @GameTest(template = ROOM, batch = BATCH + "_trees", skyAccess = true)
    public static void whatGrewOnATreeGoesWithIt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos in = h.absolutePos(new BlockPos(2, 1, 2)), leaf = in.above(4).east(), vine = leaf.east(), stone = vine.below(2).east();
        BlockState vines = Blocks.VINE.defaultBlockState().setValue(VineBlock.WEST, true);
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        all.put(in.below(), Blocks.STONE.defaultBlockState());
        for (int y = 0; y < 5; y++) all.put(in.above(y), Blocks.JUNGLE_LOG.defaultBlockState());
        all.put(leaf, Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        all.put(leaf.above(), Blocks.SNOW.defaultBlockState());
        all.put(in.above().north(), Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.FACING, Direction.SOUTH));
        // Three long: under the leaf's own, two that hang from it, the last held by a stone beside it as well.
        all.put(vine, vines);
        all.put(vine.below(), vines);
        all.put(stone, Blocks.STONE.defaultBlockState());
        all.put(vine.below(2), vines.setValue(VineBlock.EAST, true));
        all.forEach((p, s) -> level.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        Trees.fell(level, new BoundingBox(in), (l, p, s) -> l.setBlock(p, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        BlockState last = level.getBlockState(vine.below(2));
        List<BlockPos> left = all.keySet().stream().filter(p -> !level.getBlockState(p).isAir()).toList();
        all.keySet().forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        h.assertTrue(Set.copyOf(left).equals(Set.of(in.below(), stone, vine.below(2))), "left: " + left.stream().map(p -> p.subtract(in).toShortString()).toList());
        h.assertTrue(last.getValue(VineBlock.EAST) && !last.getValue(VineBlock.WEST), "the vine the stone holds is " + last);
        h.succeed();
    }

    /** On levelled ground, one that brings its own ground leaves the rest of it as it was; one that stands on it treads it bare. */
    @GameTest(template = ROOM, batch = BATCH + "_trees", skyAccess = true)
    public static void groundStaysAsItWas(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos in = h.absolutePos(new BlockPos(2, 0, 2));
        level.setBlockAndUpdate(in, Blocks.GRASS_BLOCK.defaultBlockState());
        for (boolean bare : new boolean[] {true, false}) {
            List<BlockState> put = new ArrayList<>();
            CampGround.level(level, in.getX(), in.getZ(), 1, 1, 0, bare, (l, p, s) -> {
                if (p.equals(in)) put.add(s);
            });
            h.assertTrue(put.equals(List.of((bare ? Blocks.COARSE_DIRT : Blocks.GRASS_BLOCK).defaultBlockState())), "bare " + bare + ": " + put);
        }
        h.succeed();
    }

    /** A place somebody has built in (a chest in what would be dug out, or where the ground would be levelled) will not do. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notWhereSomebodyBuilt(GameTestHelper h) {
        ServerLevel level = surface(h);
        template(level, PIT, new BlockPos(PIT_WIDE, PIT_HIGH, PIT_WIDE), PIT_BLOCKS, null);
        StructureTemplate pit = level.getStructureManager().get(PIT).orElseThrow();
        MovingKind dug = kind(PIT, Footing.DUG, 1, DEPTH, false);
        RandomSource random = h.getLevel().getRandom();
        MovingSites.Site site = null;
        for (int tries = 0; tries < 9 && (site == null || MovingSites.ground(level, dug, site, false).reason().isPresent()); tries++) {
            site = MovingSites.site(pit, Footing.DUG, 6_000_000 + random.nextInt(2_000_000), 0, 6_000_000 + random.nextInt(2_000_000), Rotation.NONE);
            site.chunks().forEach(c -> level.getChunk(c.x, c.z));
        }
        MovingSites.Look look = MovingSites.ground(level, dug, site, false);
        h.assertTrue(look.reason().isEmpty() && look.floor() == GRASS, "level ground will not do: " + look);
        BlockPos in = new BlockPos(site.centerX(), GRASS - 1, site.centerZ()), under = in.below();
        level.setBlock(in, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        look = MovingSites.ground(level, dug, site, true);
        h.assertTrue(look.reason().equals(Optional.of("built")), "a chest in what would be dug out: " + look);
        level.setBlock(in, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(under, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        look = MovingSites.ground(level, dug, site, true);
        h.assertTrue(look.reason().isEmpty(), "a chest under what would be dug out: " + look);
        level.setBlock(under, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
        // Ground only a block thick, hollow under it: a chest far down in the hollow is where it would be filled up.
        MovingKind flat = kind(PIT, Footing.FLAT, 1, 0, false);
        BoundingBox pad = site.pad().inflatedBy(3);
        int roof = GRASS + 12;
        List<BlockPos> sheet = new ArrayList<>();
        for (int x = pad.minX(); x <= pad.maxX(); x++) for (int z = pad.minZ(); z <= pad.maxZ(); z++) sheet.add(new BlockPos(x, roof, z));
        sheet.forEach(p -> level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS));
        look = MovingSites.ground(level, flat, site, true);
        h.assertTrue(look.reason().isEmpty() && look.floor() == roof, "ground hollow under it will not do: " + look);
        BlockPos deep = new BlockPos(site.centerX(), GRASS + 1, site.centerZ());
        level.setBlock(deep, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
        look = MovingSites.ground(level, flat, site, true);
        h.assertTrue(look.reason().equals(Optional.of("built")), "a chest in the hollow under it: " + look);
        level.setBlock(deep, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        // A house that is no structure of the world's, though only its yard is where the ground would be sloped.
        ChunkPos last = new ChunkPos(new BlockPos(pad.maxX(), 0, pad.maxZ()));
        house = new BoundingBox(last.getMinBlockX(), roof, last.getMinBlockZ(), last.getMaxBlockX(), roof + 6, last.getMaxBlockZ());
        try {
            look = MovingSites.ground(level, flat, site, true);
        } finally {
            house = null;
        }
        h.assertTrue(look.reason().equals(Optional.of("structure")), "in the yard of a lone house: " + look);
        sheet.forEach(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
        h.succeed();
    }

    /** A house that comes with the ground, as those between the towns do; none while it is null. */
    private static BoundingBox house;

    static {
        BuildingQuery.add((level, pos) -> Optional.ofNullable(house).filter(b -> b.isInside(pos)).map(b -> new BuildingQuery.Building(ApocArk.id("gametest/house"), b.getCenter(), 0, true)));
    }

    /** None goes where any of its ground, or what is sloped round it, is town land or has a highway: beside them it may. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notInATownNorOnAHighway(GameTestHelper h) {
        ServerLevel level = surface(h);
        template(level, ROCK, new BlockPos(ROCK_WIDE, 5, ROCK_WIDE), ROCK_BLOCKS, null);
        for (Footing footing : Footing.values()) {
            MovingKind rock = kind(ROCK, footing, 1, 0, true);
            int x = 9_000_000 + h.getLevel().getRandom().nextInt(1_000_000), z = x;
            LandingArea area = new LandingArea(Level.OVERWORLD, x, z, RADIUS);
            MovingSites.Site site = MovingSites.site(level.getStructureManager().get(ROCK).orElseThrow(), footing, x + 100, 0, z, Rotation.NONE);
            ChunkPos last = new ChunkPos(new BlockPos(site.pad().maxX() + MovingSites.SLOPE, 0, site.centerZ()));
            StandInTowns.with(List.of(new TownQuery.Town(last, 0, Component.literal("one chunk"))), () ->
                    h.assertTrue(MovingSites.far(level, area, rock, site, List.of(), true).equals(Optional.of("town")), footing + ": with its last chunk in a town it will do"));
            StandInTowns.with(List.of(new TownQuery.Town(new ChunkPos(last.x + 1, last.z), 0, Component.literal("one chunk"))), () ->
                    h.assertTrue(MovingSites.far(level, area, rock, site, List.of(), true).isEmpty(), footing + ": beside a town it will not do"));
            StandInTowns.withRoad(last, () ->
                    h.assertTrue(MovingSites.far(level, area, rock, site, List.of(), true).equals(Optional.of("road")), footing + ": with a highway through its last chunk it will do"));
            StandInTowns.withRoad(new ChunkPos(last.x + 1, last.z), () ->
                    h.assertTrue(MovingSites.far(level, area, rock, site, List.of(), true).isEmpty(), footing + ": beside a highway it will not do"));
        }
        h.succeed();
    }

    /** Nobody may be within its {@code quiet} where one would come, but spectators; asked for, it does not mind. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notWhereSomebodyIs(GameTestHelper h) {
        ServerLevel level = surface(h);
        template(level, ROCK, new BlockPos(ROCK_WIDE, 5, ROCK_WIDE), ROCK_BLOCKS, null);
        MovingKind rock = kind(ROCK, Footing.FLOATING, 1, 0, true);
        int x = 9_000_000 + h.getLevel().getRandom().nextInt(1_000_000), z = x;
        LandingArea area = new LandingArea(Level.OVERWORLD, x, z, RADIUS);
        MovingSites.Site site = MovingSites.site(level.getStructureManager().get(ROCK).orElseThrow(), Footing.FLOATING, x + 100, 0, z, Rotation.NONE);
        ServerPlayer player = TestPlayers.join(level, p -> {});
        try {
            player.moveTo(site.box().maxX() + 31 + 0.5, 200, z);
            h.assertTrue(MovingSites.far(level, area, rock, site, List.of(), false).equals(Optional.of("watched")), "with a player 31 blocks off it will do");
            h.assertTrue(MovingSites.far(level, area, rock, site, List.of(), true).isEmpty(), "asked for, it minds a player 31 blocks off");
            player.setGameMode(GameType.SPECTATOR);
            h.assertTrue(MovingSites.far(level, area, rock, site, List.of(), false).isEmpty(), "it minds a spectator");
            player.setGameMode(GameType.SURVIVAL);
            player.moveTo(site.box().maxX() + 32 + 0.5, 200, z);
            h.assertTrue(MovingSites.far(level, area, rock, site, List.of(), false).isEmpty(), "with a player 32 blocks off it will not do");
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    // ---- By themselves, once.

    private static final List<MovingStructureEvent> TOLD = new ArrayList<>();
    /** Whether, told of each, what was changed was for good: no damage to a building there. */
    private static final List<Boolean> LASTING = new ArrayList<>();
    private static final Consumer<MovingStructureEvent.Placed> PLACED = MovingTests::told;
    private static final Consumer<MovingStructureEvent.Leaving> LEAVING = MovingTests::told;

    private static void told(MovingStructureEvent event) {
        TOLD.add(event);
        LASTING.add(BuildingQuery.lasting());
    }

    @BeforeBatch(batch = BATCH)
    public static void before(ServerLevel level) {
        RandomSource random = level.getRandom();
        template(level, PIT, new BlockPos(PIT_WIDE, PIT_HIGH, PIT_WIDE), PIT_BLOCKS, null);
        template(level, ROCK, new BlockPos(ROCK_WIDE, 5, ROCK_WIDE), ROCK_BLOCKS, EntityType.ARMOR_STAND);
        EPOCH.set(0);
        MovingJobs.setTestEpoch(EPOCH::get);
        MovingJobs.forgetAll(level.getServer());
        TOLD.clear();
        LASTING.clear();
        NeoForge.EVENT_BUS.addListener(MovingStructureEvent.Placed.class, PLACED);
        NeoForge.EVENT_BUS.addListener(MovingStructureEvent.Leaving.class, LEAVING);
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER)
                .over(Level.OVERWORLD, -7_000_000 - random.nextInt(2_000_000), 7_000_000 + random.nextInt(2_000_000), RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        MovingKinds.override(Map.of(PIT, kind(PIT, Footing.DUG, 2, DEPTH, false), ROCK, kind(ROCK, Footing.FLOATING, 1, 0, true)));
    }

    @AfterBatch(batch = BATCH)
    public static void after(ServerLevel level) {
        NeoForge.EVENT_BUS.unregister(PLACED);
        NeoForge.EVENT_BUS.unregister(LEAVING);
        TOLD.clear();
        MovingJobs.setTestEpoch(null);
        MovingKinds.override(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    private static boolean done(MinecraftServer server, String cycle) {
        MovingState state = MovingState.get(server);
        return !MovingJobs.busy() && state.done(PIT).equals(Optional.of(cycle)) && state.done(ROCK).equals(Optional.of(cycle));
    }

    /** Two pits and a rock stand, each as its template has it, apart from each other; and the other mods are told of them. */
    private static void stand(GameTestHelper h, List<Standing> all, String cycle) {
        ServerLevel level = surface(h);
        h.assertTrue(all.size() == 3 && all.stream().allMatch(Standing::whole) && all.stream().filter(s -> s.kind().equals(PIT)).count() == 2, "stand: " + all);
        for (Standing s : all) {
            BoundingBox b = s.box();
            h.assertTrue(s.cycle().equals(cycle), "of another cycle: " + s.cycle());
            for (Standing o : all) {
                if (o == s) continue;
                // As the crow flies: two that lie aslant of each other may be nearer along either axis.
                int dx = Math.max(0, Math.max(o.box().minX() - b.maxX(), b.minX() - o.box().maxX())), dz = Math.max(0, Math.max(o.box().minZ() - b.maxZ(), b.minZ() - o.box().maxZ()));
                h.assertTrue(dx * dx + dz * dz >= 47 * 47, "too near: " + b + " " + o.box());
            }
            boolean pit = s.kind().equals(PIT);
            h.assertTrue(pit ? b.minY() == GRASS + 1 - DEPTH : b.minY() >= GRASS + 1 + LOW && b.minY() <= GRASS + 1 + HIGH, "at a wrong height: " + b);
            int solid = 0, joined = 0, torches = 0, beds = 0;
            for (BlockPos p : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
                BlockState state = level.getBlockState(p);
                if (state.is(pit ? Blocks.OBSIDIAN : Blocks.CRYING_OBSIDIAN)) solid++;
                if (state.is(Blocks.OAK_FENCE) && state.getValues().values().stream().filter(Boolean.TRUE::equals).count() == 2) joined++;
                if (state.is(Blocks.TORCH)) torches++;
                if (state.is(Blocks.RED_BED)) beds++;
            }
            if (pit) h.assertTrue(solid == PIT_WIDE * PIT_WIDE && joined == PIT_WIDE - 4, "the pit has " + solid + " of its floor and " + joined + " fences joined up both ways");
            if (pit) h.assertTrue(beds == 4 * BEDS, "the pit has " + beds + " halves of beds: some lay over the edge of a chunk");
            if (!pit) h.assertTrue(solid == 2 * ROCK_WIDE * ROCK_WIDE && torches == 1 && s.occupants().size() == 1, "the rock has " + solid + " blocks, " + torches + " torches and brought " + s.occupants());
            // The rim of a pit is the ground as it was.
            if (pit) h.assertTrue(level.getBlockState(new BlockPos(b.minX(), GRASS, b.minZ())).is(Blocks.GRASS_BLOCK), "the rim is " + level.getBlockState(new BlockPos(b.minX(), GRASS, b.minZ())));
            h.assertTrue(MovingStructures.get().at(level, b.getCenter()).filter(t -> t.kind().equals(s.kind()) && t.box().equals(b) && t.cycle().equals(cycle)).isPresent(), "the service does not know of " + s);
        }
        h.assertTrue(MovingStructures.get().standing(level).size() == 3, "the service has " + MovingStructures.get().standing(level));
    }

    /** The flat world's ground as it is generated, all round where {@code s} stood. */
    private static void pristine(GameTestHelper h, Standing s) {
        ServerLevel level = surface(h);
        BoundingBox b = s.box();
        for (int x = b.minX() - 4; x <= b.maxX() + 4; x++) {
            for (int z = b.minZ() - 4; z <= b.maxZ() + 4; z++) {
                for (int y = GRASS - 3; y <= Math.max(b.maxY(), GRASS + 1) + 1; y++) {
                    BlockState state = level.getBlockState(new BlockPos(x, y, z));
                    Block should = y == GRASS - 3 ? Blocks.BEDROCK : y < GRASS ? Blocks.DIRT : y == GRASS ? Blocks.GRASS_BLOCK : Blocks.AIR;
                    // What grows on the grass was put back with it, and is not looked at.
                    h.assertTrue(state.is(should) || y == GRASS + 1 && state.canBeReplaced(), s.kind() + " left " + state + " at " + x + " " + y + " " + z + ", not " + should);
                }
            }
        }
    }

    /** Those standing by what is on the disk. */
    private static List<Standing> written(MinecraftServer server) {
        try {
            CompoundTag file = NbtIo.readCompressed(server.getWorldPath(LevelResource.ROOT).resolve("data/apoc_ark_moving.dat"), NbtAccounter.unlimitedHeap());
            return MovingState.load(file.getCompound("data"), server.registryAccess()).standing();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static void force(ServerLevel level, BoundingBox box, boolean on) {
        ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX() - 8, 0, box.minZ() - 8)), new ChunkPos(new BlockPos(box.maxX() + 8, 0, box.maxZ() + 8)))
                .forEach(c -> level.setChunkForced(c.x, c.z, on));
    }

    /**
     * Two pits and a rock come. With the map made anew the rock goes and another comes, while the pits wait for one who is
     * near one of them; once he has left they go, the ground under them as if they had never stood, one who
     * stood in a pit set on top of it and the rock's own gone, and two more come. The server stopping while one is half
     * built (its ground dug, its blocks partly there), the half goes and a whole one stands; and with their kinds gone,
     * so do they, and leave nothing.
     */
    @GameTest(template = ROOM, batch = BATCH, timeoutTicks = TIMEOUT)
    public static void theyComeAndGoAndLeaveNoTrace(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel level = surface(h);
        LandingArea area = LandingArea.current(server).orElseThrow();
        MovingState state = MovingState.get(server);
        List<Standing> first = new ArrayList<>(), second = new ArrayList<>(), half = new ArrayList<>();
        ArmorStand[] fallen = new ArmorStand[1];
        ServerPlayer[] near = new ServerPlayer[1];
        h.startSequence()
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(done(server, area.key()), "they have not all come")))
                .thenExecute(() -> {
                    first.addAll(state.standing());
                    first.forEach(s -> force(level, s.box(), true));
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(first.stream().allMatch(s -> level.areEntitiesLoaded(ChunkPos.asLong(s.box().getCenter()))), "not loaded")))
                .thenExecute(() -> {
                    stand(h, first, area.key());
                    h.assertTrue(TOLD.size() == 3 && TOLD.stream().allMatch(e -> e instanceof MovingStructureEvent.Placed), "told of " + TOLD);
                    // One who stands on the floor of a pit, in ground that will be put back.
                    BoundingBox pit = first.stream().filter(s -> s.kind().equals(PIT)).findFirst().orElseThrow().box();
                    fallen[0] = EntityType.ARMOR_STAND.create(level);
                    fallen[0].moveTo(pit.getCenter().getX() + 2.5, pit.minY() + 1, pit.minZ() + 3.5);
                    level.addFreshEntity(fallen[0]);
                    near[0] = TestPlayers.join(level, p -> {});
                    near[0].setGameMode(GameType.CREATIVE);
                    near[0].moveTo(pit.maxX() + 20, GRASS + 1, pit.minZ());
                    TOLD.clear();
                    EPOCH.set(1);
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(state.done(ROCK).equals(Optional.of(area.key() + " @1")) && !MovingJobs.busy(), "the rock waits, too")))
                .thenExecuteAfter(30, () -> {
                    h.assertTrue(!MovingJobs.busy() && state.standing(PIT).equals(first.stream().filter(s -> s.kind().equals(PIT)).toList()), "the pits did not wait for him to leave");
                    TestPlayers.leave(near[0]);
                })
                // Stopped as the next first pit is being built: noted, not whole.
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(state.standing(PIT).stream().anyMatch(s -> !s.whole() && s.cycle().endsWith("@1")
                        && level.getBlockState(new BlockPos(s.box().minX(), s.box().minY(), s.box().minZ())).is(Blocks.OBSIDIAN)), "none is half built")))
                .thenExecute(() -> {
                    half.addAll(state.standing(PIT).stream().filter(s -> !s.whole()).toList());
                    force(level, half.getFirst().box(), true);
                    MovingJobs.interrupt();
                    h.assertTrue(MovingStructures.get().standing(level).stream().noneMatch(s -> s.box().equals(half.getFirst().box())), "one half built is told of");
                })
                // A server killed now would know of it: it is written, the next autosave being far off.
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(written(server).stream().anyMatch(s -> !s.whole() && s.cycle().endsWith("@1")), "one half built is not written")))
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(done(server, area.key() + " @1"), "they have not all come again")))
                .thenExecute(() -> {
                    second.addAll(state.standing());
                    second.forEach(s -> force(level, s.box(), true));
                    for (Standing s : first) if (second.stream().noneMatch(o -> o.box().inflatedBy(8).intersects(s.box()))) pristine(h, s);
                    // Unless what came next came to where they are.
                    boolean again = second.stream().anyMatch(o -> o.box().inflatedBy(8).isInside(fallen[0].blockPosition()));
                    h.assertTrue(fallen[0].isAlive() && (again || Math.abs(fallen[0].getY() - (GRASS + 1)) < 0.1), "the one in the pit is at y " + fallen[0].getY());
                    UUID brought = first.stream().filter(s -> s.kind().equals(ROCK)).findFirst().orElseThrow().occupants().getFirst();
                    h.assertTrue(level.getEntity(brought) == null, "the one the rock brought stayed");
                    h.assertTrue(TOLD.stream().filter(e -> e instanceof MovingStructureEvent.Leaving).count() == 3, "told of " + TOLD);
                    h.assertTrue(!LASTING.contains(false), "a building there would take them for damage: " + LASTING);
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(second.stream().allMatch(s -> level.areEntitiesLoaded(ChunkPos.asLong(s.box().getCenter()))), "not loaded")))
                .thenExecute(() -> {
                    stand(h, second, area.key() + " @1");
                    MovingKinds.override(Map.of());
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(state.standing().isEmpty() && !MovingJobs.busy(), "those of a kind there is no more of stayed")))
                .thenExecute(() -> {
                    second.forEach(s -> pristine(h, s));
                    half.forEach(s -> pristine(h, s));
                    first.forEach(s -> force(level, s.box(), false));
                    second.forEach(s -> force(level, s.box(), false));
                    half.forEach(s -> force(level, s.box(), false));
                    fallen[0].discard();
                })
                .thenSucceed();
    }

    // ---- One of several.

    private static final String ONE_OF = BATCH + "_one_of";

    @BeforeBatch(batch = ONE_OF)
    public static void beforeOneOf(ServerLevel level) {
        before(level);
        MovingKind rock = kind(ROCK, Footing.FLOATING, 1, 0, true);
        Map<ResourceLocation, MovingKind> kinds = new HashMap<>();
        // Nothing is as far from the camp as "nowhere" would have to be; "none" has none come.
        kinds.put(ApocArk.id("nowhere"), shared(rock, 1, 10 * RADIUS));
        kinds.put(ApocArk.id("none"), shared(rock, 0, rock.distance()));
        for (String name : List.of("one", "another")) kinds.put(ApocArk.id(name), shared(rock, 1, rock.distance()));
        MovingKinds.override(kinds);
    }

    private static MovingKind shared(MovingKind k, int count, int distance) {
        return new MovingKind(k.templates(), k.footing(), k.movesWith(), count, k.order(), distance, k.gap(), k.quiet(), k.step(), k.easedStep(), k.depth(),
                k.height(), k.highGround(), k.staysWithout(), k.processors(), k.asSaved(), Optional.of(ApocArk.id("shared")));
    }

    @AfterBatch(batch = ONE_OF)
    public static void afterOneOf(ServerLevel level) {
        MovingJobs.forgetAll(level.getServer());
        after(level);
    }

    /** Of kinds only one of which comes at a time one stands, on each map the first tried that finds a place, and the last map's is gone. */
    @GameTest(template = ROOM, batch = ONE_OF, timeoutTicks = TIMEOUT)
    public static void onlyOneOfThemComes(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        LandingArea area = LandingArea.current(server).orElseThrow();
        MovingState state = MovingState.get(server);
        GameTestSequence then = h.startSequence();
        for (int epoch = 0; epoch < 5; epoch++) {
            int e = epoch;
            String cycle = area.key() + (e == 0 ? "" : " @" + e);
            then.thenExecute(() -> EPOCH.set(e))
                    .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(!MovingJobs.busy() && MovingKinds.all(server).stream()
                            .allMatch(n -> state.done(n.id()).equals(Optional.of(cycle))), "not all are done with " + cycle)))
                    .thenExecute(() -> {
                        List<MovingKinds.Named> all = MovingKinds.all(server);
                        ResourceLocation first = MovingKinds.tried(all, all.getFirst(), surface(h).getSeed(), cycle).stream().map(MovingKinds.Named::id)
                                .filter(id -> !id.getPath().equals("nowhere")).findFirst().orElseThrow();
                        List<Standing> standing = state.standing();
                        h.assertTrue(standing.size() == 1 && standing.getFirst().whole() && standing.getFirst().cycle().equals(cycle)
                                && standing.getFirst().kind().equals(first), "for " + cycle + " there stand " + standing + ", not one " + first);
                    });
        }
        then.thenSucceed();
    }
}
