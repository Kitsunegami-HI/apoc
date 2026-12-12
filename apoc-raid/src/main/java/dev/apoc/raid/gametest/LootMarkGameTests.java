package dev.apoc.raid.gametest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.JsonOps;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.ContainerLook;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.LargeContainerBlock;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.LootContainerBlock;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.LootMarks;
import dev.apoc.raid.loot.SearchContainerBlock;
import dev.apoc.raid.loot.world.SearchableBlocks;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A container's loot marks ({@link LootMarks}): its budget's base and its lock, as whoever placed it marked them.
 * Unmarked it is as it was; marked, the base scales the budget and the lock stands for the place's, for prizes too. The
 * marks stay with the container: saved and loaded, in structure templates, from its item; and the builders' commands.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class LootMarkGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String ARENA = "gametest/arena";
    private static final ResourceLocation FIXED = ApocRaid.id("gametest/fixed");
    private static final ResourceLocation ARMORY = ResourceLocation.parse("apoc_facility:military_armory");
    private static final ResourceLocation RED = ResourceLocation.parse("apoc_facility:bunker_core");
    private static final ResourceLocation PRIZE_LOCK = ApocRaid.id("gametest/lock");
    private static final double EPS = 1e-6;

    private LootMarkGameTests() {}

    private static LootMarks marks(Integer base, LootMarks.Lock lock) {
        return new LootMarks(Optional.ofNullable(base), Optional.ofNullable(lock));
    }

    private static ContainerType kind(String name) {
        return ContainerTypes.get(ApocRaid.id(name)).orElseThrow();
    }

    /** Unmarked, a container's budget is what it was: the config's base, and the lock the place has. */
    @GameTest(template = EMPTY)
    public static void unmarkedIsAsBefore(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ContainerType safe = kind("safe");
        double open = LootByValue.budget(level, at, safe, 1);
        h.assertTrue(Math.abs(open - RaidConfig.lootBudget() * 0.7 * 2.5) < EPS, "an unmarked safe in the wilds has " + open);
        h.assertTrue(LootByValue.budget(level, at, safe, 1, LootMarks.NONE) == open, "no marks is not unmarked");
        try {
            LootByValue.setTestLocks((in, pos) -> Set.of(ARMORY));
            double locked = LootByValue.budget(level, at, safe, 1);
            h.assertTrue(Math.abs(locked - open * 2) < EPS, "behind the armory's lock an unmarked safe has " + locked);
        } finally {
            LootByValue.setTestLocks(null);
        }
        h.succeed();
    }

    /** A marked base scales the budget: 10 halves it, 50 is two and a half times; a base out of 10-50 is clamped. */
    @GameTest(template = EMPTY)
    public static void theBaseScalesTheBudget(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ContainerType safe = kind("safe");
        double per = LootByValue.budget(level, at, safe, 1) / RaidConfig.lootBudget();
        for (int base : new int[] {10, 20, 35, 50}) {
            double budget = LootByValue.budget(level, at, safe, 1, marks(base, null));
            h.assertTrue(Math.abs(budget - per * base) < EPS, "a safe of base " + base + " has " + budget);
        }
        h.assertTrue(marks(5, null).base().orElseThrow() == 10 && marks(99, null).base().orElseThrow() == 50, "bases out of 10-50 stand");
        LootMarks read = LootMarks.CODEC.parse(JsonOps.INSTANCE, GsonHelper.parse("{\"base\": 3, \"lock\": \"none\"}")).getOrThrow();
        h.assertTrue(read.base().orElseThrow() == 10 && read.lock().orElseThrow().equals(LootMarks.Lock.NONE), "read as " + read);
        read = LootMarks.CODEC.parse(JsonOps.INSTANCE, GsonHelper.parse("{\"base\": 80, \"lock\": \"apoc_facility:bunker_core\"}")).getOrThrow();
        h.assertTrue(read.base().orElseThrow() == 50 && read.lock().orElseThrow().equals(LootMarks.Lock.of(RED)), "read as " + read);
        h.succeed();
    }

    /**
     * A marked lock stands for the place's both ways: marked none behind a lock it is worth as much as in the open,
     * marked with a lock in the open it is worth what that lock makes it. Prizes go by the mark too.
     */
    @GameTest(template = EMPTY)
    public static void aMarkedLockStandsForThePlaces(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        ContainerType safe = kind("safe");
        try {
            LootByValue.setTestLocks((in, pos) -> Set.of());
            double open = LootByValue.budget(level, at, safe, 1);
            double marked = LootByValue.budget(level, at, safe, 1, marks(null, LootMarks.Lock.of(ARMORY)));
            h.assertTrue(Math.abs(marked - open * 2) < EPS, "marked with the armory's lock in the open it has " + marked + ", not " + open * 2);
            LootByValue.setTestLocks((in, pos) -> Set.of(ARMORY));
            double none = LootByValue.budget(level, at, safe, 1, marks(null, LootMarks.Lock.NONE));
            h.assertTrue(Math.abs(none - open) < EPS, "marked none behind a lock it has " + none + ", not " + open);
            double red = LootByValue.budget(level, at, safe, 1, marks(null, LootMarks.Lock.of(RED)));
            h.assertTrue(Math.abs(red - open * 4) < EPS, "marked red behind the armory's lock it has " + red + ", not " + open * 4);

            // The GameTest prize, a sponge in one of two containers of sort gametest behind apoc_raid:gametest/lock.
            ContainerType prized = kind("gametest/prized");
            LootByValue.setTestLocks((in, pos) -> Set.of(PRIZE_LOCK));
            h.assertTrue(sponges(level, at, prized, LootMarks.NONE) > 0, "behind the prize's lock, unmarked, no prize");
            h.assertTrue(sponges(level, at, prized, marks(null, LootMarks.Lock.NONE)) == 0, "behind the prize's lock, marked none, a prize");
            LootByValue.setTestLocks((in, pos) -> Set.of());
            h.assertTrue(sponges(level, at, prized, LootMarks.NONE) == 0, "in the open, unmarked, a prize");
            h.assertTrue(sponges(level, at, prized, marks(null, LootMarks.Lock.of(PRIZE_LOCK))) > 0, "in the open, marked with the prize's lock, no prize");
        } finally {
            LootByValue.setTestLocks(null);
        }
        h.succeed();
    }

    private static int sponges(ServerLevel level, BlockPos at, ContainerType kind, LootMarks marks) {
        RandomSource random = RandomSource.create(1);
        int found = 0;
        for (int i = 0; i < 100; i++) {
            for (ItemStack stack : LootByValue.roll(level, at, kind, 1, marks, random)) if (stack.is(Items.SPONGE)) found++;
        }
        return found;
    }

    /** A loot container and a barrel keep their marks saved and loaded, and a container's roll goes by them. */
    @GameTest(template = EMPTY)
    public static void marksAreSavedAndLoaded(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        LootMarks marks = marks(35, LootMarks.Lock.of(RED));
        BlockPos crate = new BlockPos(1, 1, 1), barrel = new BlockPos(2, 1, 1);
        h.setBlock(crate, Loot.BLOCK.get());
        h.setBlock(barrel, Blocks.BARREL);
        for (BlockPos at : List.of(crate, barrel)) {
            BlockEntity entity = h.getBlockEntity(at);
            LootMarks.set(entity, marks);
            CompoundTag saved = entity.saveWithFullMetadata(level.registryAccess());
            h.assertTrue(saved.getCompound("components").contains("apoc_raid:loot"), "the marks are not where they are written: " + saved);
            BlockEntity loaded = BlockEntity.loadStatic(h.absolutePos(at), h.getBlockState(at), saved, level.registryAccess());
            h.assertTrue(loaded != null && LootMarks.of(loaded).equals(marks), "loaded, it is marked " + LootMarks.of(loaded));
        }
        h.assertTrue(h.<LootContainerBlockEntity>getBlockEntity(crate).marks().equals(marks), "the container goes by other marks");
        LootMarks.set(h.getBlockEntity(crate), LootMarks.NONE);
        h.assertTrue(LootMarks.of(h.getBlockEntity(crate)).isEmpty() && !h.getBlockEntity(crate).components().has(Loot.MARKS.get()), "the marks did not come off");
        h.succeed();
    }

    /**
     * Saved in a structure template and put up turned and mirrored every way, a loot container, a barrel, a double
     * chest and a 2x2 crate keep their marks. The crate marked on its main block alone keeps them when mirroring made
     * another block its main.
     */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void marksGoWithStructures(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        LootMarks a = marks(15, null), b = marks(null, LootMarks.Lock.of(ARMORY)), c = marks(45, LootMarks.Lock.NONE), d = marks(30, LootMarks.Lock.of(RED));
        h.setBlock(new BlockPos(1, 1, 1), Loot.BLOCK.get());
        LootMarks.set(h.getBlockEntity(new BlockPos(1, 1, 1)), a);
        h.setBlock(new BlockPos(2, 1, 1), Blocks.BARREL);
        LootMarks.set(h.getBlockEntity(new BlockPos(2, 1, 1)), b);
        // A crate facing north, main block at (1, 1, 3): the rest west and south of it. Marked on its main block only.
        BlockState crate = Loot.LARGE_BLOCK.get().defaultBlockState().setValue(SearchContainerBlock.FACING, Direction.NORTH);
        BlockPos main = h.absolutePos(new BlockPos(1, 1, 3));
        for (int part = 0; part < 4; part++) level.setBlock(LargeContainerBlock.partPos(main, Direction.NORTH, part), crate.setValue(LargeContainerBlock.PART, part), 3);
        LootMarks.set(level.getBlockEntity(main), c);
        // A double chest (trapped chests are world containers in the GameTest data), its right half marked.
        BlockState chest = Blocks.TRAPPED_CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        h.setBlock(new BlockPos(1, 2, 1), chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        h.setBlock(new BlockPos(2, 2, 1), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        LootMarks.set(h.getBlockEntity(new BlockPos(2, 2, 1)), d);
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, h.absolutePos(new BlockPos(0, 1, 1)), new Vec3i(3, 2, 4), false, null);
        int spot = 0;
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                // Each one turned takes up to three blocks either way: all in the arena.
                BlockPos at = h.absolutePos(new BlockPos(3 + 10 * (spot % 2), 1, 3 + 3 * (spot / 2)));
                spot++;
                StructurePlaceSettings settings = new StructurePlaceSettings().setMirror(mirror).setRotation(rotation);
                template.placeInWorld(level, at, at, settings, RandomSource.create(0), Block.UPDATE_CLIENTS);
                String how = mirror + ", " + rotation;
                BlockPos placedCrate = null, placedChest = null;
                for (BlockPos local : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(template.getSize()).offset(-1, -1, -1))) {
                    BlockPos p = StructureTemplate.calculateRelativePosition(settings, local).offset(at).immutable();
                    BlockState state = level.getBlockState(p);
                    if (state.is(Loot.BLOCK.get())) h.assertTrue(LootMarks.of(level.getBlockEntity(p)).equals(a), "after " + how + " the loot container lost its marks");
                    if (state.is(Blocks.BARREL)) h.assertTrue(LootMarks.of(level.getBlockEntity(p)).equals(b), "after " + how + " the barrel lost its marks");
                    if (state.is(Loot.LARGE_BLOCK.get()) && state.getValue(LargeContainerBlock.PART) == 0) placedCrate = p;
                    if (state.is(Blocks.TRAPPED_CHEST)) placedChest = p;
                }
                h.assertTrue(placedCrate != null && placedChest != null, "after " + how + " no crate or chest");
                LootMarks onCrate = ((LootContainerBlockEntity) level.getBlockEntity(placedCrate)).marks();
                h.assertTrue(onCrate.equals(c), "after " + how + " the crate is marked " + onCrate);
                LootMarks onChest = SearchableBlocks.marksAt(level, placedChest, level.getBlockState(placedChest));
                h.assertTrue(onChest.equals(d), "after " + how + " the double chest is marked " + onChest);
            }
        }
        h.succeed();
    }

    /** Placed from an item marked {@code apoc_raid:loot}, a container is marked so: a loot container, every block of a 2x2 crate, a barrel. */
    @GameTest(template = ARENA)
    public static void anItemsMarksArePlaced(GameTestHelper h) {
        LootMarks marks = marks(40, LootMarks.Lock.of(RED));
        ServerPlayer player = RaidTestPlayers.at(h, 8.5, 1, 14.5);
        try {
            ItemStack crate = Loot.item(Loot.BLOCK.get(), ApocRaid.id("weapon_crate"), ContainerLook.WEAPON_CRATE);
            crate.set(Loot.MARKS.get(), marks);
            place(h, player, crate, new BlockPos(2, 0, 2), Direction.NORTH);
            h.assertBlockPresent(Loot.BLOCK.get(), new BlockPos(2, 1, 2));
            LootContainerBlockEntity placed = h.getBlockEntity(new BlockPos(2, 1, 2));
            h.assertTrue(placed.marks().equals(marks) && placed.type().equals(ApocRaid.id("weapon_crate")), "the container is marked " + placed.marks());

            ItemStack large = Loot.item(Loot.LARGE_BLOCK.get(), FIXED, ContainerLook.LARGE_CRATE);
            large.set(Loot.MARKS.get(), marks);
            place(h, player, large, new BlockPos(6, 0, 6), Direction.SOUTH);
            BlockPos main = h.absolutePos(new BlockPos(6, 1, 6));
            BlockState state = h.getLevel().getBlockState(main);
            h.assertTrue(state.is(Loot.LARGE_BLOCK.get()), "the crate did not go up");
            for (BlockPos part : Loot.LARGE_BLOCK.get().blocksOf(h.getLevel(), main, state)) {
                h.assertTrue(LootMarks.of(h.getLevel().getBlockEntity(part)).equals(marks), "the crate's block at " + part + " is not marked");
            }

            ItemStack barrel = new ItemStack(Items.BARREL);
            barrel.set(Loot.MARKS.get(), marks);
            place(h, player, barrel, new BlockPos(11, 0, 2), Direction.NORTH);
            h.assertTrue(LootMarks.of(h.getBlockEntity(new BlockPos(11, 1, 2))).equals(marks), "the barrel is not marked");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** {@code player}, looking {@code looking}, uses {@code stack} on top of stone put at {@code below}. */
    private static void place(GameTestHelper h, ServerPlayer player, ItemStack stack, BlockPos below, Direction looking) {
        h.setBlock(below, Blocks.STONE);
        player.setYRot(looking.toYRot());
        player.setXRot(0);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = h.absolutePos(below);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false)));
    }

    /** Why the last command run failed. */
    private static String failure = "";

    /** Runs {@code command} as {@code player}, an admin; its result, or -1 if it failed ({@link #failure} says why). */
    private static int run(ServerPlayer player, String command) {
        CommandSourceStack source = player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        try {
            return player.server.getCommands().getDispatcher().execute(command, source);
        } catch (CommandSyntaxException e) {
            failure = command + ": " + e.getMessage();
            return -1;
        }
    }

    private static void look(GameTestHelper h, ServerPlayer player, BlockPos at) {
        player.lookAt(EntityAnchorArgument.Anchor.EYES, h.absoluteVec(Vec3.atCenterOf(at)));
    }

    /**
     * {@code /apoc_raid loot}: marks the container looked at (every block of a 2x2 crate, both halves of a double chest),
     * clamps the base, takes only locks the data knows or none, clears; {@code show} and {@code hand}.
     */
    @GameTest(template = ARENA)
    public static void theCommands(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.setBlock(new BlockPos(4, 1, 4), Loot.BLOCK.get());
        ServerPlayer player = RaidTestPlayers.at(h, 4.5, 1, 6.5);
        try {
            look(h, player, new BlockPos(4, 1, 4));
            BlockEntity single = h.getBlockEntity(new BlockPos(4, 1, 4));
            h.assertTrue(run(player, "apoc_raid loot mark 35 apoc_facility:bunker_core") > 0, "marking failed: " + failure);
            h.assertTrue(LootMarks.of(single).equals(marks(35, LootMarks.Lock.of(RED))), "marked " + LootMarks.of(single));
            h.assertTrue(run(player, "apoc_raid loot mark 99") > 0 && LootMarks.of(single).equals(marks(50, null)), "a base of 99 marked " + LootMarks.of(single));
            h.assertTrue(run(player, "apoc_raid loot mark 30 none") > 0 && LootMarks.of(single).equals(marks(30, LootMarks.Lock.NONE)), "none marked " + LootMarks.of(single));
            h.assertTrue(run(player, "apoc_raid loot mark 30 apoc_raid:no_such_lock") < 0, "an unknown lock was taken");
            h.assertTrue(LootMarks.of(single).equals(marks(30, LootMarks.Lock.NONE)), "a failed mark changed it to " + LootMarks.of(single));
            h.assertTrue(run(player, "apoc_raid loot show") > 0, "show failed: " + failure);
            h.assertTrue(run(player, "apoc_raid loot mark clear") > 0 && LootMarks.of(single).isEmpty(), "clear left " + LootMarks.of(single));

            // A crate looked at on another block than its main: all four.
            BlockState crate = Loot.LARGE_BLOCK.get().defaultBlockState().setValue(SearchContainerBlock.FACING, Direction.NORTH);
            BlockPos main = h.absolutePos(new BlockPos(10, 1, 4));
            for (int part = 0; part < 4; part++) level.setBlock(LargeContainerBlock.partPos(main, Direction.NORTH, part), crate.setValue(LargeContainerBlock.PART, part), 3);
            player.moveTo(h.absoluteVec(new Vec3(9.5, 1, 7.5)));
            // Facing north, part 3 is west of and south of the main block.
            look(h, player, new BlockPos(9, 1, 5));
            h.assertTrue(run(player, "apoc_raid loot mark 25 apoc_facility:military_armory") > 0, "marking the crate failed: " + failure);
            for (BlockPos part : Loot.LARGE_BLOCK.get().blocksOf(level, main, level.getBlockState(main))) {
                h.assertTrue(LootMarks.of(level.getBlockEntity(part)).equals(marks(25, LootMarks.Lock.of(ARMORY))), "the crate's block at " + part + " is not marked");
            }

            // A double chest: both halves.
            BlockState chest = Blocks.TRAPPED_CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
            h.setBlock(new BlockPos(4, 1, 10), chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
            h.setBlock(new BlockPos(5, 1, 10), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
            player.moveTo(h.absoluteVec(new Vec3(5.5, 1, 12.5)));
            look(h, player, new BlockPos(5, 1, 10));
            h.assertTrue(run(player, "apoc_raid loot mark 20") > 0, "marking the double chest failed: " + failure);
            h.assertTrue(LootMarks.of(h.getBlockEntity(new BlockPos(4, 1, 10))).equals(marks(20, null))
                    && LootMarks.of(h.getBlockEntity(new BlockPos(5, 1, 10))).equals(marks(20, null)), "the double chest's halves are not both marked");

            // Not a container.
            h.setBlock(new BlockPos(12, 1, 12), Blocks.STONE);
            player.moveTo(h.absoluteVec(new Vec3(12.5, 1, 14.5)));
            look(h, player, new BlockPos(12, 1, 12));
            h.assertTrue(run(player, "apoc_raid loot mark 20") < 0 && run(player, "apoc_raid loot show") < 0, "stone took marks");

            // The item in hand.
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST));
            h.assertTrue(run(player, "apoc_raid loot hand 12 apoc_facility:military_armory") > 0, "marking the item failed: " + failure);
            h.assertTrue(marks(12, LootMarks.Lock.of(ARMORY)).equals(player.getMainHandItem().get(Loot.MARKS.get())), "the item is marked " + player.getMainHandItem().get(Loot.MARKS.get()));
            h.assertTrue(run(player, "apoc_raid loot hand clear") > 0 && !player.getMainHandItem().has(Loot.MARKS.get()), "the item kept its marks");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The marks go to the client with a loot container, so a creative pick-block with ctrl takes them along. */
    @GameTest(template = EMPTY)
    public static void theClientLearnsAContainersMarks(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), Loot.BLOCK.get().defaultBlockState().setValue(LootContainerBlock.LOOK, ContainerLook.SAFE));
        LootContainerBlockEntity container = h.getBlockEntity(new BlockPos(1, 1, 1));
        LootMarks marks = marks(45, LootMarks.Lock.of(RED));
        LootMarks.set(container, marks);
        CompoundTag update = container.getUpdateTag(h.getLevel().registryAccess());
        LootContainerBlockEntity client = new LootContainerBlockEntity(container.getBlockPos(), container.getBlockState());
        client.handleUpdateTag(update, h.getLevel().registryAccess());
        h.assertTrue(LootMarks.of(client).equals(marks) && client.search().size() == 0, "the client got " + update);
        h.succeed();
    }
}
