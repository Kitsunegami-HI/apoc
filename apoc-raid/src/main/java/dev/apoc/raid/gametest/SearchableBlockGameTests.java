package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.world.SearchableBlocks;
import dev.apoc.raid.loot.world.WorldContainers;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import java.util.List;
import net.minecraft.core.BlockPos;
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
 * ender chests) in the overworld, barrels (through a tag) in the risk dimensions, and droppers in the nether only, all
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
     * Loading its chunk takes away a world chest's own loot table (not an unmapped chest's), so a hopper underneath
     * draws nothing out; nor does it once the chest has been searched.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void hoppersGetNothing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.setBlock(AT, Blocks.TRAPPED_CHEST);
        h.setBlock(new BlockPos(0, 1, 1), Blocks.CHEST);
        h.<ChestBlockEntity>getBlockEntity(AT).setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
        h.<ChestBlockEntity>getBlockEntity(new BlockPos(0, 1, 1)).setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
        SearchableBlocks.clearLootTables(level, level.getChunkAt(h.absolutePos(AT)));
        SearchableBlocks.clearLootTables(level, level.getChunkAt(h.absolutePos(new BlockPos(0, 1, 1))));
        h.assertTrue(h.<ChestBlockEntity>getBlockEntity(AT).getLootTable() == null, "the world chest kept its loot table");
        h.assertTrue(h.<ChestBlockEntity>getBlockEntity(new BlockPos(0, 1, 1)).getLootTable() != null, "an unmapped chest lost its loot table");
        h.setBlock(new BlockPos(0, 1, 1), Blocks.AIR);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        click(h, player, AT);
        RaidTestPlayers.leave(player);
        int stone = count(pile(h, AT).search(), Items.STONE);
        h.setBlock(new BlockPos(1, 0, 1), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.NORTH));
        h.runAfterDelay(40, () -> {
            HopperBlockEntity hopper = h.getBlockEntity(new BlockPos(1, 0, 1));
            h.assertTrue(hopper.isEmpty(), "the hopper drew something out of the world chest");
            WorldContainers.Pile pile = pile(h, AT);
            h.assertTrue(pile != null && count(pile.search(), Items.STONE) == stone, "the search lost its loot");
            h.succeed();
        });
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
