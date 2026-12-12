package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.loot.ContainerLook;
import dev.apoc.raid.loot.LargeContainerBlock;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.world.SearchableBlocks;
import dev.apoc.raid.loot.world.WorldContainers;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Containers more than one block big open the same search from each of their blocks (the owner's play test: some opened
 * from one block only), also when the structure holding them was turned or mirrored: raid's 2x2 crate, a world double
 * chest, and the pairs data makes with {@code parts} (apoc-facility's tall lockers and long cases; here a smoker with a
 * blast furnace on it, and a loom with a stonecutter to its right, both {@code apoc_raid:gametest/fixed} in the overworld).
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class ContainerPartsGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String ARENA = "gametest/arena";
    private static final ResourceLocation FIXED = ApocRaid.id("gametest/fixed");

    private ContainerPartsGameTests() {}

    /** Right-clicks the block at {@code at} (absolute) with an empty hand, as the server takes a click; what opened, or null. */
    static @Nullable SearchMenu click(ServerPlayer player, ServerLevel level, BlockPos at) {
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        return player.containerMenu instanceof SearchMenu menu ? menu : null;
    }

    /** What each of {@code blocks} opens: the search each one's click opened, or null. */
    private static List<SearchState> opened(GameTestHelper h, List<BlockPos> blocks) {
        List<SearchState> searches = new ArrayList<>();
        ServerPlayer player = RaidTestPlayers.at(h, 0.5, 1, 0.5);
        try {
            for (BlockPos at : blocks) {
                player.moveTo(Vec3.atCenterOf(at).add(0, 1, 0));
                SearchMenu menu = click(player, h.getLevel(), at);
                searches.add(menu == null || menu.target() == null ? null : menu.target().search());
                player.closeContainer();
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        return searches;
    }

    /** A template of what is at {@code from} (test coordinates), {@code size} big. */
    private static StructureTemplate template(GameTestHelper h, BlockPos from, Vec3i size) {
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(h.getLevel(), h.absolutePos(from), size, false, null);
        return template;
    }

    /** Places {@code template} at {@code at}, turned and mirrored so; returns where each of its blocks of {@code blocks} went, in that order. */
    private static List<List<BlockPos>> place(GameTestHelper h, StructureTemplate template, BlockPos at, Mirror mirror, Rotation rotation, Block... blocks) {
        StructurePlaceSettings settings = new StructurePlaceSettings().setMirror(mirror).setRotation(rotation);
        template.placeInWorld(h.getLevel(), at, at, settings, RandomSource.create(0), Block.UPDATE_CLIENTS);
        List<List<BlockPos>> found = new ArrayList<>();
        for (Block block : blocks) {
            List<BlockPos> of = new ArrayList<>();
            for (BlockPos local : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(template.getSize()).offset(-1, -1, -1))) {
                BlockPos p = StructureTemplate.calculateRelativePosition(settings, local).offset(at);
                if (h.getLevel().getBlockState(p).is(block)) of.add(p.immutable());
            }
            found.add(of);
        }
        return found;
    }

    /** The 2x2 crate opens its main block from each of its four blocks, put up as a structure every way it can be turned and mirrored. */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void largeCrateOpensFromEveryBlock(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer builder = RaidTestPlayers.at(h, 1.5, 1, 15.5);
        try {
            h.setBlock(new BlockPos(2, 0, 2), Blocks.STONE);
            builder.setYRot(Direction.SOUTH.toYRot());
            ItemStack crate = Loot.item(Loot.LARGE_BLOCK.get(), FIXED, ContainerLook.LARGE_CRATE);
            builder.setItemInHand(InteractionHand.MAIN_HAND, crate);
            BlockPos below = h.absolutePos(new BlockPos(2, 0, 2));
            crate.useOn(new UseOnContext(builder, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(below).add(0, 0.5, 0), Direction.UP, below, false)));
        } finally {
            RaidTestPlayers.leave(builder);
        }
        // Looking south it faces north: the rest is west of and south of the main block.
        StructureTemplate template = template(h, new BlockPos(1, 1, 2), new Vec3i(2, 1, 2));
        h.setBlock(new BlockPos(2, 0, 2), Blocks.AIR);
        int spot = 0;
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                BlockPos at = h.absolutePos(new BlockPos(3 + 4 * (spot % 4), 1, 6 + 4 * (spot / 4)));
                spot++;
                List<BlockPos> blocks = place(h, template, at, mirror, rotation, Loot.LARGE_BLOCK.get()).getFirst();
                String how = mirror + ", " + rotation;
                h.assertTrue(blocks.size() == 4, blocks.size() + " blocks after " + how);
                BlockPos main = blocks.stream().filter(p -> level.getBlockState(p).getValue(LargeContainerBlock.PART) == 0).findFirst().orElseThrow();
                SearchState mains = ((LootContainerBlockEntity) level.getBlockEntity(main)).search();
                List<SearchState> opened = opened(h, blocks);
                for (int i = 0; i < blocks.size(); i++) {
                    h.assertTrue(opened.get(i) == mains, "after " + how + ", the block at " + blocks.get(i) + " opened " + opened.get(i) + ", not the main block's");
                }
            }
        }
        h.succeed();
    }

    /** A world double chest is one search whichever half is used, turned and mirrored too. */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void doubleChestOpensFromEitherHalf(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockState chest = Blocks.TRAPPED_CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        // Facing north, the left half's partner is east of it.
        h.setBlock(new BlockPos(1, 1, 1), chest.setValue(ChestBlock.TYPE, ChestType.LEFT));
        h.setBlock(new BlockPos(2, 1, 1), chest.setValue(ChestBlock.TYPE, ChestType.RIGHT));
        StructureTemplate template = template(h, new BlockPos(1, 1, 1), new Vec3i(2, 1, 1));
        int spot = 0;
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                BlockPos at = h.absolutePos(new BlockPos(3 + 4 * (spot % 4), 1, 6 + 4 * (spot / 4)));
                spot++;
                List<BlockPos> halves = place(h, template, at, mirror, rotation, Blocks.TRAPPED_CHEST).getFirst();
                String how = mirror + ", " + rotation;
                h.assertTrue(halves.size() == 2, halves.size() + " halves after " + how);
                List<SearchState> opened = opened(h, halves);
                BlockPos left = halves.stream().filter(p -> level.getBlockState(p).getValue(ChestBlock.TYPE) == ChestType.LEFT).findFirst().orElseThrow();
                WorldContainers.Pile pile = level.getChunkAt(left).getData(SearchableBlocks.DATA).pile(left, level.getBlockState(left));
                h.assertTrue(pile != null && opened.get(0) == pile.search() && opened.get(1) == pile.search(), "after " + how + " the halves opened " + opened);
            }
        }
        h.succeed();
    }

    /**
     * A pair data makes one container opens from either block, turned and mirrored (a mirrored long pair has its part on
     * the other side); a part with no main block beside it, or one facing another way, is nothing.
     */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void pairsOpenFromEitherBlock(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        // A smoker with a blast furnace on it, and beside it a loom with a stonecutter to its right: facing north, west.
        BlockState smoker = Blocks.SMOKER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        BlockState furnace = Blocks.BLAST_FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        BlockState loom = Blocks.LOOM.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        BlockState cutter = Blocks.STONECUTTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        h.setBlock(new BlockPos(2, 1, 1), smoker);
        h.setBlock(new BlockPos(2, 2, 1), furnace);
        h.setBlock(new BlockPos(1, 1, 2), loom);
        h.setBlock(new BlockPos(0, 1, 2), cutter);
        StructureTemplate template = template(h, new BlockPos(0, 1, 1), new Vec3i(3, 2, 2));
        int spot = 0;
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                // Each one turned takes up to two blocks either way: all in the arena.
                BlockPos at = h.absolutePos(new BlockPos(2 + 4 * (spot % 4), 1, 6 + 4 * (spot / 4)));
                spot++;
                String how = mirror + ", " + rotation;
                List<List<BlockPos>> placed = place(h, template, at, mirror, rotation, Blocks.SMOKER, Blocks.BLAST_FURNACE, Blocks.LOOM, Blocks.STONECUTTER);
                for (int pair = 0; pair < 2; pair++) {
                    List<BlockPos> mains = placed.get(2 * pair), parts = placed.get(2 * pair + 1);
                    h.assertTrue(mains.size() == 1 && parts.size() == 1, "after " + how + " there are " + mains + " and " + parts);
                    List<SearchState> opened = opened(h, List.of(mains.getFirst(), parts.getFirst()));
                    WorldContainers.Pile pile = level.getChunkAt(mains.getFirst()).getData(SearchableBlocks.DATA).pile(mains.getFirst(), level.getBlockState(mains.getFirst()));
                    h.assertTrue(pile != null && opened.get(0) == pile.search() && opened.get(1) == pile.search(),
                            "after " + how + " the pair at " + mains + " opened " + opened);
                }
            }
        }
        // Alone, or facing another way, a part is nothing.
        BlockPos alone = h.absolutePos(new BlockPos(1, 1, 14));
        level.setBlock(alone, furnace, Block.UPDATE_ALL);
        h.assertTrue(SearchableBlocks.kindAt(level, alone, furnace).isEmpty(), "a blast furnace on nothing searches");
        level.setBlock(alone.below(), smoker.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST), Block.UPDATE_ALL);
        h.assertTrue(SearchableBlocks.kindAt(level, alone, furnace).isEmpty(), "a blast furnace on a smoker facing another way searches");
        level.setBlock(alone.below(), smoker, Block.UPDATE_ALL);
        h.assertTrue(FIXED.equals(SearchableBlocks.kindAt(level, alone, furnace).orElse(null)), "a blast furnace on its smoker does not search");
        h.succeed();
    }

    /**
     * A part is of its main block's kind, whatever rule named the part: a lectern on a furnace, which one GameTest rule
     * makes {@code gametest/fixed} and another names the lectern of as junk. Used by turns, the two halves open the one
     * search, never cleared and rolled again.
     */
    @GameTest(template = EMPTY)
    public static void aPartIsOfItsMainBlocksKind(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos furnace = new BlockPos(1, 1, 1), lectern = new BlockPos(1, 2, 1);
        h.setBlock(furnace, Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        h.setBlock(lectern, Blocks.LECTERN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        h.assertTrue(FIXED.equals(SearchableBlocks.kindAt(level, h.absolutePos(lectern), h.getBlockState(lectern)).orElse(null)),
                "the lectern searches as " + SearchableBlocks.kindAt(level, h.absolutePos(lectern), h.getBlockState(lectern)));
        SearchState search = opened(h, List.of(h.absolutePos(furnace))).getFirst();
        h.assertTrue(search != null && search.size() > 0, "the furnace opened " + search);
        // A mark a new roll would wipe out.
        search.setItem(0, new ItemStack(Items.SPONGE));
        List<SearchState> opened = opened(h, List.of(h.absolutePos(lectern), h.absolutePos(furnace), h.absolutePos(lectern)));
        h.assertTrue(opened.stream().allMatch(o -> o == search), "the halves opened " + opened);
        h.assertTrue(search.item(0).is(Items.SPONGE), "using the halves by turns rolled it again");
        h.succeed();
    }

    /** A part goes only with the main block its data names: a stonecutter beside a smoker (another container) is nothing. */
    @GameTest(template = EMPTY)
    public static void aLoneHalfGoesWithNothing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        // Facing north, a stonecutter's main block is east of it.
        BlockPos cutter = new BlockPos(1, 1, 1);
        h.setBlock(cutter, Blocks.STONECUTTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        h.setBlock(new BlockPos(2, 1, 1), Blocks.SMOKER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        h.setBlock(new BlockPos(0, 1, 1), Blocks.SMOKER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        h.assertTrue(SearchableBlocks.kindAt(level, h.absolutePos(cutter), h.getBlockState(cutter)).isEmpty(), "a stonecutter between smokers searches");
        h.assertTrue(opened(h, List.of(h.absolutePos(cutter))).getFirst() == null, "a stonecutter between smokers opened a search");
        h.succeed();
    }

    /**
     * Two pairs side by side in a row (stonecutter, loom, stonecutter, loom) pair as built, also put up as a structure
     * turned and mirrored every way, which puts each loom on the other side of its stonecutter.
     */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void aRowOfPairsPairsAsBuilt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockState cutter = Blocks.STONECUTTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        BlockState loom = Blocks.LOOM.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        // Facing north, each stonecutter's loom is east of it.
        for (int x = 0; x < 4; x++) h.setBlock(new BlockPos(x, 1, 1), x % 2 == 0 ? cutter : loom);
        StructureTemplate template = template(h, new BlockPos(0, 1, 1), new Vec3i(4, 1, 1));
        BlockPos at = h.absolutePos(new BlockPos(8, 1, 8));
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                // Each in the middle of a cleared arena, so no other row runs on into it.
                for (BlockPos p : BlockPos.betweenClosed(h.absolutePos(new BlockPos(0, 1, 0)), h.absolutePos(new BlockPos(16, 1, 16)))) {
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                StructurePlaceSettings settings = new StructurePlaceSettings().setMirror(mirror).setRotation(rotation);
                template.placeInWorld(level, at, at, settings, RandomSource.create(0), Block.UPDATE_CLIENTS);
                String how = mirror + ", " + rotation;
                for (int pair = 0; pair < 2; pair++) {
                    BlockPos part = StructureTemplate.calculateRelativePosition(settings, new BlockPos(2 * pair, 0, 0)).offset(at);
                    BlockPos main = StructureTemplate.calculateRelativePosition(settings, new BlockPos(2 * pair + 1, 0, 0)).offset(at);
                    SearchState opened = opened(h, List.of(part)).getFirst();
                    WorldContainers.Pile pile = level.getChunkAt(main).getData(SearchableBlocks.DATA).pile(main, level.getBlockState(main));
                    h.assertTrue(pile != null && opened == pile.search(), "after " + how + " stonecutter " + pair + " opened " + opened + ", not its loom's");
                }
            }
        }
        h.succeed();
    }

    /**
     * A part opens its main block's search only where the player may use the main block too: not past the world border.
     * Raid's 2x2 crate likewise. In a batch of its own, as it moves the world border.
     */
    @GameTest(template = ARENA, batch = "apoc_raid_world_border")
    public static void partsOpenOnlyWhereTheMainBlockMayBeUsed(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        // Facing north: a stonecutter's loom is east of it; a crate's part 1 is west of its main block.
        BlockPos loom = new BlockPos(8, 1, 4), cutter = new BlockPos(7, 1, 4), crate = new BlockPos(8, 1, 10);
        h.setBlock(loom, Blocks.LOOM.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        h.setBlock(cutter, Blocks.STONECUTTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        BlockState large = Loot.LARGE_BLOCK.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        BlockPos main = h.absolutePos(crate);
        for (int part = 0; part < 4; part++) level.setBlock(LargeContainerBlock.partPos(main, Direction.NORTH, part), large.setValue(LargeContainerBlock.PART, part), Block.UPDATE_ALL);
        WorldBorder border = level.getWorldBorder();
        double x = border.getCenterX(), z = border.getCenterZ(), size = border.getSize();
        ServerPlayer player = RaidTestPlayers.at(h, 7.5, 1, 7.5);
        try {
            player.setGameMode(GameType.SURVIVAL);
            h.assertTrue(click(player, level, h.absolutePos(cutter)) != null, "inside the border the stonecutter did not open");
            player.closeContainer();
            // The border runs between the stonecutter and the loom, and between the crate's part 1 and main block.
            BlockPos edge = h.absolutePos(loom);
            border.setCenter(edge.getX() - 32, edge.getZ() + 0.5);
            border.setSize(64);
            h.assertFalse(border.isWithinBounds(edge) || !border.isWithinBounds(h.absolutePos(cutter)), "the border is not between them");
            h.assertTrue(click(player, level, h.absolutePos(cutter)) == null, "the stonecutter opened its loom's search past the border");
            h.assertFalse(SearchableBlocks.mayOpen(player, level, h.absolutePos(cutter), h.getBlockState(cutter)), "past the border it may be opened");
            BlockPos side = LargeContainerBlock.partPos(main, Direction.NORTH, 1);
            h.assertTrue(click(player, level, side) == null, "the crate opened past the border");
        } finally {
            border.setCenter(x, z);
            border.setSize(size);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A part is a fixture as its main block is: survival cannot break it. */
    @GameTest(template = EMPTY)
    public static void partsAreFixtures(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), Blocks.SMOKER);
        h.setBlock(new BlockPos(1, 2, 1), Blocks.BLAST_FURNACE);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.gameMode.destroyBlock(h.absolutePos(new BlockPos(1, 2, 1)));
            h.assertBlockPresent(Blocks.BLAST_FURNACE, new BlockPos(1, 2, 1));
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
