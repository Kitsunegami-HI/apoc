package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.world.SearchableBlocks;
import dev.apoc.raid.loot.world.WorldContainers;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The world's own containers made searchable (#86, way C). The GameTest data maps trapped chests (and, to no effect,
 * ender chests) in the overworld, barrels and bookshelves (through a tag) in the risk zone, and droppers in the nether
 * only, all
 * to {@code apoc_raid:gametest/fixed}: three stone, and a diamond from tier 3 on. The rolls here are against the real
 * region, whose depletion may leave a stone out, so the tests count what was rolled rather than expect three.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SearchableBlockGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private SearchableBlockGameTests() {}

    /** Right-clicks the block at {@code pos} (test coordinates) with an empty hand, as the server takes a click. */
    private static void click(GameTestHelper h, ServerPlayer player, BlockPos pos) {
        BlockPos at = h.absolutePos(pos);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.gameMode.useItemOn(player, h.getLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    }

    private static WorldContainers.Pile pile(GameTestHelper h, BlockPos pos) {
        BlockPos at = h.absolutePos(pos);
        return h.getLevel().getChunkAt(at).getData(SearchableBlocks.DATA).pile(at, h.getLevel().getBlockState(at));
    }

    private static int count(SearchState search, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < search.size(); i++) if (search.item(i).is(item)) n += search.item(i).getCount();
        return n;
    }

    /**
     * A trapped chest the world put there opens a search of its kind: the loot is in the search, not the chest, and
     * opening it took away the chest's own loot table.
     */
    @GameTest(template = EMPTY)
    public static void worldChestOpensASearch(GameTestHelper h) {
        h.setBlock(AT, Blocks.TRAPPED_CHEST);
        ChestBlockEntity chest = h.getBlockEntity(AT);
        chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            click(h, player, AT);
            h.assertTrue(player.containerMenu instanceof SearchMenu, "a world chest opened " + player.containerMenu);
            WorldContainers.Pile pile = pile(h, AT);
            h.assertTrue(pile != null && pile.rolled(), "nothing was rolled");
            h.assertTrue(pile.search().size() == 9, "the search holds " + pile.search().size() + " slots");
            h.assertTrue(chest.getLootTable() == null, "the chest kept its own loot table");
            h.assertTrue(chest.isEmpty(), "the loot went into the chest itself");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A barrel (mapped through a tag, in the risk dimensions by default) opens while searched, and shuts after. */
    @GameTest(template = EMPTY)
    public static void barrelOpensAndShuts(GameTestHelper h) {
        h.setBlock(AT, Blocks.BARREL);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            click(h, player, AT);
            h.assertTrue(player.containerMenu instanceof SearchMenu, "a world barrel opened " + player.containerMenu);
            h.assertTrue(h.getBlockState(AT).getValue(BlockStateProperties.OPEN), "the barrel did not open");
            player.closeContainer();
            h.assertFalse(h.getBlockState(AT).getValue(BlockStateProperties.OPEN), "the barrel stayed open");
            h.assertTrue(h.<BarrelBlockEntity>getBlockEntity(AT).isEmpty(), "the loot went into the barrel itself");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A block may be mapped in some of its states only. */
    @GameTest(template = EMPTY)
    public static void onlyInTheStatesNamed(GameTestHelper h) {
        BlockState open = Blocks.HOPPER.defaultBlockState(), shut = open.setValue(BlockStateProperties.ENABLED, false);
        h.assertTrue(SearchableBlocks.kindAt(h.getLevel(), h.absolutePos(AT), shut).isPresent(), "a shut hopper is not searchable");
        h.assertTrue(SearchableBlocks.kindAt(h.getLevel(), h.absolutePos(AT), open).isEmpty(), "an open hopper is searchable");
        h.assertTrue(SearchableBlocks.kindAt(h.getLevel(), h.absolutePos(AT), shut.setValue(BlockStateProperties.FACING_HOPPER, Direction.EAST)).isEmpty(),
                "a hopper to the east is searchable");
        h.succeed();
    }

    /** A chest a player placed stays theirs: it opens as a chest. */
    @GameTest(template = EMPTY)
    public static void playersOwnStayTheirs(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            h.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
            ItemStack chest = new ItemStack(Items.TRAPPED_CHEST);
            player.setItemInHand(InteractionHand.MAIN_HAND, chest);
            BlockPos below = h.absolutePos(new BlockPos(1, 0, 1));
            chest.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(below).add(0, 0.5, 0), Direction.UP, below, false)));
            h.assertBlockPresent(Blocks.TRAPPED_CHEST, AT);
            h.assertTrue(SearchableBlocks.kindAt(h.getLevel(), h.absolutePos(AT), h.getBlockState(AT)).isEmpty(), "a player's chest counts as the world's");
            click(h, player, AT);
            h.assertFalse(player.containerMenu instanceof SearchMenu, "a player's chest opened a search");
            h.assertTrue(player.containerMenu != player.inventoryMenu, "a player's chest did not open");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Loading its chunk takes away a world chest's own loot table (not an unmapped chest's), so a hopper put underneath
     * before anyone opened it draws nothing out; nor once it has been searched.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void hoppersGetNothing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos unmapped = new BlockPos(0, 1, 1);
        h.setBlock(AT, Blocks.TRAPPED_CHEST);
        h.setBlock(unmapped, Blocks.CHEST);
        h.<ChestBlockEntity>getBlockEntity(AT).setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
        h.<ChestBlockEntity>getBlockEntity(unmapped).setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
        // What loading their chunks does.
        SearchableBlocks.clearLootTables(level, level.getChunkAt(h.absolutePos(AT)));
        SearchableBlocks.clearLootTables(level, level.getChunkAt(h.absolutePos(unmapped)));
        h.assertTrue(h.<ChestBlockEntity>getBlockEntity(AT).getLootTable() == null, "the world chest kept its loot table");
        h.assertTrue(h.<ChestBlockEntity>getBlockEntity(unmapped).getLootTable() != null, "an unmapped chest lost its loot table");
        h.setBlock(unmapped, Blocks.AIR);
        BlockPos below = new BlockPos(1, 0, 1);
        h.setBlock(below, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.NORTH));
        int[] stone = new int[1];
        h.startSequence()
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(h.<HopperBlockEntity>getBlockEntity(below).isEmpty(), "the hopper drew the vanilla loot out before anyone opened it");
                    h.assertTrue(pile(h, AT) == null, "something opened it");
                    ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
                    click(h, player, AT);
                    RaidTestPlayers.leave(player);
                    stone[0] = count(pile(h, AT).search(), Items.STONE);
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    h.assertTrue(h.<HopperBlockEntity>getBlockEntity(below).isEmpty(), "the hopper drew something out of the searched chest");
                    h.assertTrue(count(pile(h, AT).search(), Items.STONE) == stone[0], "the search lost its loot");
                })
                .thenSucceed();
    }

    /** A chunk saved before it was finished keeps its block entities as data until it runs: their loot tables go too. */
    @GameTest(template = EMPTY)
    public static void unmadeBlockEntitiesLoseTheirLootTables(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.setBlock(AT, Blocks.TRAPPED_CHEST);
        BlockPos at = h.absolutePos(AT);
        LevelChunk chunk = level.getChunkAt(at);
        ChestBlockEntity chest = h.getBlockEntity(AT);
        chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON, 42L);
        CompoundTag saved = chest.saveWithFullMetadata(level.registryAccess());
        chunk.removeBlockEntity(at);
        chunk.setBlockEntityNbt(saved);
        h.assertTrue(chunk.getBlockEntityNbt(at) != null && chunk.getBlockEntityNbt(at).contains("LootTable"), "the test could not set it up");
        SearchableBlocks.clearLootTables(level, chunk);
        CompoundTag after = chunk.getBlockEntityNbt(at);
        h.assertTrue(after != null && !after.contains("LootTable") && !after.contains("LootTableSeed"), "the saved loot table is still there: " + after);
        // Made now, from what was saved.
        h.assertTrue(level.getBlockEntity(at) instanceof ChestBlockEntity made && made.getLootTable() == null, "the chest came back with a loot table");
        h.succeed();
    }

    /**
     * An explosion that keeps blocks (a creeper with mobGriefing off) or only sets them off (a wind charge) leaves a
     * world chest's loot as it was: nothing comes out, nothing rolls again.
     */
    @GameTest(template = EMPTY)
    public static void gentleExplosionsChangeNothing(GameTestHelper h) {
        h.setBlock(AT, Blocks.TRAPPED_CHEST);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        click(h, player, AT);
        RaidTestPlayers.leave(player);
        WorldContainers.Pile pile = pile(h, AT);
        List<ItemStack> before = new java.util.ArrayList<>();
        for (int i = 0; i < pile.search().size(); i++) before.add(pile.search().item(i).copy());
        double chance = RaidConfig.EXPLOSION_DROP_CHANCE.get();
        try {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(1.0);
            Vec3 at = h.absoluteVec(Vec3.atCenterOf(AT));
            h.getLevel().explode(null, at.x, at.y, at.z, 2f, Level.ExplosionInteraction.NONE);
            h.getLevel().explode(null, at.x, at.y, at.z, 2f, Level.ExplosionInteraction.TRIGGER);
        } finally {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(chance);
        }
        h.assertBlockPresent(Blocks.TRAPPED_CHEST, AT);
        h.assertItemEntityNotPresent(Items.STONE, AT, 3);
        ServerPlayer again = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            click(h, again, AT);
        } finally {
            RaidTestPlayers.leave(again);
        }
        WorldContainers.Pile after = pile(h, AT);
        h.assertTrue(after == pile, "the explosions made a new pile");
        for (int i = 0; i < before.size(); i++) {
            h.assertTrue(ItemStack.matches(before.get(i), after.search().item(i)), "slot " + i + " changed: rolled again or emptied");
        }
        h.succeed();
    }

    /** Blows up exactly {@code blown} (test coordinates), as an explosion that breaks blocks. */
    private static void blowUp(GameTestHelper h, BlockPos blown) {
        ServerLevel level = h.getLevel();
        Vec3 at = h.absoluteVec(Vec3.atCenterOf(blown));
        Explosion explosion = new Explosion(level, null, at.x, at.y, at.z, 2f, false, Explosion.BlockInteraction.DESTROY);
        explosion.getToBlow().add(h.absolutePos(blown));
        NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level, explosion, new java.util.ArrayList<>()));
        explosion.finalizeExplosion(false);
    }

    /**
     * Half a double chest blown up: its loot comes out once, and the half left has nothing new to roll until the region
     * resets (decided item 29), whichever half kept it.
     */
    @GameTest(template = EMPTY)
    public static void halfADoubleChestBlownUp(GameTestHelper h) {
        BlockState chest = Blocks.TRAPPED_CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        double chance = RaidConfig.EXPLOSION_DROP_CHANCE.get();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(1.0);
            // Row z=0: the left half (which keeps the loot) goes; row z=2: the right half goes.
            for (int z : new int[] {0, 2}) {
                BlockPos left = new BlockPos(0, 1, z);
                BlockPos right = new BlockPos(1, 1, z);
                h.setBlock(left, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
                h.setBlock(right, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
                click(h, player, left);
                player.closeContainer();
                int stone = count(pile(h, left).search(), Items.STONE);
                BlockPos gone = z == 0 ? left : right;
                BlockPos left_ = z == 0 ? right : left;
                blowUp(h, gone);
                h.assertBlockNotPresent(Blocks.TRAPPED_CHEST, gone);
                h.assertTrue(h.getBlockState(left_).getValue(ChestBlock.TYPE) == ChestType.SINGLE, "the half left is not single");
                h.assertTrue(stone > 0, "nothing to blow out: no stone was rolled");
                h.assertItemEntityCountIs(Items.STONE, gone, 1.5, stone);
                click(h, player, left_);
                h.assertTrue(player.containerMenu instanceof SearchMenu, "the half left does not open a search");
                player.closeContainer();
                WorldContainers.Pile kept = pile(h, left_);
                h.assertTrue(kept != null && kept.rolled() && kept.search().isEmpty(), "the half left rolled again: " + (kept == null ? "no pile" : kept.search().size() + " slots"));
                h.killAllEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class);
            }
        } finally {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(chance);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A player's chest set beside a world chest does not join it: both stay single, and the world's stays a fixture. */
    @GameTest(template = EMPTY)
    public static void playersChestDoesNotJoinAWorldChest(GameTestHelper h) {
        BlockPos world = new BlockPos(0, 1, 1);
        h.setBlock(world, Blocks.TRAPPED_CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
        h.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            player.setYRot(Direction.NORTH.toYRot());
            ItemStack stack = new ItemStack(Items.TRAPPED_CHEST);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            BlockPos below = h.absolutePos(new BlockPos(1, 0, 1));
            stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(below).add(0, 0.5, 0), Direction.UP, below, false)));
            h.assertBlockPresent(Blocks.TRAPPED_CHEST, AT);
            h.assertTrue(h.getBlockState(AT).getValue(ChestBlock.TYPE) == ChestType.SINGLE, "the player's chest joined: " + h.getBlockState(AT));
            h.assertTrue(h.getBlockState(world).getValue(ChestBlock.TYPE) == ChestType.SINGLE, "the world chest joined: " + h.getBlockState(world));
            h.assertTrue(SearchableBlocks.kindAt(h.getLevel(), h.absolutePos(world), h.getBlockState(world)).isPresent(), "the world chest no longer searches");
            player.setGameMode(GameType.SURVIVAL);
            h.assertFalse(player.gameMode.destroyBlock(h.absolutePos(world)), "survival broke the world chest");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A piston does not move a block data maps (a bookshelf here); it moves stone as ever. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void pistonsLeaveThemBe(GameTestHelper h) {
        for (int z : new int[] {0, 2}) {
            h.setBlock(new BlockPos(0, 1, z), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
            h.setBlock(new BlockPos(1, 1, z), z == 0 ? Blocks.STONE : Blocks.BOOKSHELF);
        }
        h.assertTrue(SearchableBlocks.kindAt(h.getLevel(), h.absolutePos(new BlockPos(1, 1, 2)), h.getBlockState(new BlockPos(1, 1, 2))).isPresent(),
                "the bookshelf is not mapped here");
        h.setBlock(new BlockPos(0, 2, 0), Blocks.REDSTONE_BLOCK);
        h.setBlock(new BlockPos(0, 2, 2), Blocks.REDSTONE_BLOCK);
        h.runAfterDelay(10, () -> {
            h.assertBlockPresent(Blocks.STONE, new BlockPos(2, 1, 0));
            h.assertBlockPresent(Blocks.BOOKSHELF, new BlockPos(1, 1, 2));
            h.succeed();
        });
    }

    /** What players placed is saved with the chunk, and forgotten once the block goes. */
    @GameTest(template = EMPTY)
    public static void placedRecordsAreSavedAndForgotten(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            ItemStack stack = new ItemStack(Items.TRAPPED_CHEST);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            BlockPos below = h.absolutePos(new BlockPos(1, 0, 1));
            stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(below).add(0, 0.5, 0), Direction.UP, below, false)));
        } finally {
            RaidTestPlayers.leave(player);
        }
        BlockPos at = h.absolutePos(AT);
        BlockState state = h.getBlockState(AT);
        LevelChunk chunk = level.getChunkAt(at);
        CompoundTag saved = WorldContainers.SERIALIZER.write(chunk.getData(SearchableBlocks.DATA), level.registryAccess());
        h.assertTrue(saved != null, "nothing was saved");
        WorldContainers read = WorldContainers.SERIALIZER.read(chunk, saved, level.registryAccess());
        h.assertTrue(read.placedByPlayer(at, state), "the player's chest was lost in saving");
        h.setBlock(AT, Blocks.AIR);
        h.setBlock(AT, Blocks.TRAPPED_CHEST);
        h.assertFalse(chunk.getData(SearchableBlocks.DATA).placedByPlayer(at, h.getBlockState(AT)), "the record outlived the player's chest");
        h.assertTrue(SearchableBlocks.kindAt(level, at, h.getBlockState(AT)).isPresent(), "a world chest in its place does not search");
        h.succeed();
    }

    /** Survival cannot break it; creative can. */
    @GameTest(template = EMPTY)
    public static void noBreakingInSurvival(GameTestHelper h) {
        h.setBlock(AT, Blocks.TRAPPED_CHEST);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            player.setGameMode(GameType.SURVIVAL);
            h.assertFalse(player.gameMode.destroyBlock(h.absolutePos(AT)), "survival broke it");
            h.assertBlockPresent(Blocks.TRAPPED_CHEST, AT);
            player.setGameMode(GameType.CREATIVE);
            h.assertTrue(player.gameMode.destroyBlock(h.absolutePos(AT)), "creative could not break it");
            h.assertBlockNotPresent(Blocks.TRAPPED_CHEST, AT);
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A double chest is one container, twice the rows, kept on its left half, whichever half is opened. */
    @GameTest(template = EMPTY)
    public static void doubleChestIsOne(GameTestHelper h) {
        BlockState chest = Blocks.TRAPPED_CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        // Facing north, the left half's partner is east of it.
        BlockPos left = new BlockPos(1, 1, 1);
        BlockPos right = new BlockPos(2, 1, 1);
        h.setBlock(left, chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        h.setBlock(right, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        ServerPlayer first = RaidTestPlayers.at(h, 2.5, 1, 2.5);
        ServerPlayer second = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            click(h, first, right);
            click(h, second, left);
            WorldContainers.Pile pile = pile(h, left);
            h.assertTrue(pile != null && pile.search().size() == 18, "the double chest holds " + (pile == null ? 0 : pile.search().size()) + " slots");
            h.assertTrue(pile.search().searchers().containsAll(List.of(first, second)), "the halves opened two searches");
            h.assertTrue(pile(h, right) == null, "the right half keeps loot of its own");
        } finally {
            RaidTestPlayers.leave(first);
            RaidTestPlayers.leave(second);
        }
        h.succeed();
    }

    /** Blown up, its loot comes out by explosionDropChance (here all of it), searched or not. */
    @GameTest(template = EMPTY)
    public static void explosionLetsItOut(GameTestHelper h) {
        h.setBlock(AT, Blocks.TRAPPED_CHEST);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        click(h, player, AT);
        RaidTestPlayers.leave(player);
        int stone = count(pile(h, AT).search(), Items.STONE);
        double chance = RaidConfig.EXPLOSION_DROP_CHANCE.get();
        try {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(1.0);
            Vec3 at = h.absoluteVec(Vec3.atCenterOf(AT));
            h.getLevel().explode(null, at.x, at.y, at.z, 2f, Level.ExplosionInteraction.TNT);
        } finally {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(chance);
        }
        h.assertBlockNotPresent(Blocks.TRAPPED_CHEST, AT);
        h.assertTrue(stone > 0, "nothing to blow out: no stone was rolled");
        h.assertItemEntityCountIs(Items.STONE, AT, 3, stone);
        h.succeed();
    }

    /** Not where the data does not reach: a dropper mapped for the nether, and an ender chest even when named. */
    @GameTest(template = EMPTY)
    public static void onlyWhereTheDataSays(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.setBlock(AT, Blocks.DROPPER);
        h.setBlock(new BlockPos(0, 1, 1), Blocks.ENDER_CHEST);
        h.setBlock(new BlockPos(2, 1, 1), Blocks.BARREL);
        h.assertTrue(SearchableBlocks.kindAt(level, h.absolutePos(AT), h.getBlockState(AT)).isEmpty(), "a nether-only dropper searches in the overworld");
        h.assertTrue(SearchableBlocks.kindAt(level, h.absolutePos(new BlockPos(0, 1, 1)), h.getBlockState(new BlockPos(0, 1, 1))).isEmpty(),
                "an ender chest searches");
        ResourceLocation barrel = SearchableBlocks.kindAt(level, h.absolutePos(new BlockPos(2, 1, 1)), h.getBlockState(new BlockPos(2, 1, 1))).orElse(null);
        h.assertTrue(ApocRaid.id("gametest/fixed").equals(barrel), "a barrel in a risk dimension searches as " + barrel);
        if (RaidConfig.riskMinDistance() > 0) {
            BlockPos spawn = level.getSharedSpawnPos();
            h.assertTrue(SearchableBlocks.kindAt(level, spawn, Blocks.BARREL.defaultBlockState()).isEmpty(), "a barrel at spawn, inside riskMinDistance, searches");
        }
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            click(h, player, AT);
            h.assertFalse(player.containerMenu instanceof SearchMenu, "the dropper opened a search");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
