package dev.apoc.raid.gametest;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.ContainerLook;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.LargeContainerBlock;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootContainerBlock;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.SearchContainerBlock;
import dev.apoc.raid.loot.WallContainerBlock;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The loot container blocks (#86): kinds and looks apart, each look's shape, water, the wall container's wall, the 2x2
 * crate (whole or not at all, opened from any block, turned and mirrored in structures), and the kinds' grades.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class ContainerBlockGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String ARENA = "gametest/arena";
    private static final ResourceLocation FIXED = ApocRaid.id("gametest/fixed");
    private static final double EPS = 1e-6;

    private ContainerBlockGameTests() {}

    private static RegionQuery.Info region(int tier) {
        return new RegionQuery.Info(0, 0, tier, Optional.empty(), SurgePhase.CALM, false, 0);
    }

    private static void assertBounds(GameTestHelper h, VoxelShape shape, double x1, double y1, double z1, double x2, double y2, double z2, String what) {
        AABB box = shape.bounds();
        boolean same = Math.abs(box.minX - x1 / 16) < EPS && Math.abs(box.minY - y1 / 16) < EPS && Math.abs(box.minZ - z1 / 16) < EPS
                && Math.abs(box.maxX - x2 / 16) < EPS && Math.abs(box.maxY - y2 / 16) < EPS && Math.abs(box.maxZ - z2 / 16) < EPS;
        h.assertTrue(same, what + " is " + box);
    }

    /**
     * Uses {@code stack} on face {@code face} of the block at {@code on} (test coordinates), as {@code player} looking
     * {@code looking}; whether it placed something.
     */
    private static boolean use(GameTestHelper h, ServerPlayer player, ItemStack stack, BlockPos on, Direction face, Direction looking) {
        player.setYRot(looking.toYRot());
        player.setXRot(0);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = h.absolutePos(on);
        Vec3 hit = Vec3.atCenterOf(at).relative(face, 0.5);
        return stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, at, false))).consumesAction();
    }

    /** A 2x2 crate of kind {@code type} put up block by block, main block at {@code main} (test coordinates). */
    private static void putLarge(GameTestHelper h, BlockPos main, Direction facing, ResourceLocation type) {
        BlockState state = Loot.LARGE_BLOCK.get().defaultBlockState().setValue(SearchContainerBlock.FACING, facing);
        BlockPos absolute = h.absolutePos(main);
        for (int part = 0; part < 4; part++) {
            h.getLevel().setBlock(LargeContainerBlock.partPos(absolute, facing, part), state.setValue(LargeContainerBlock.PART, part), 3);
        }
        h.<LootContainerBlockEntity>getBlockEntity(main).setType(type);
        LargeContainerBlock.shareKind(h.getLevel(), absolute, h.getBlockState(main));
    }

    private static boolean anyLarge(GameTestHelper h, BlockPos main, Direction facing) {
        BlockPos absolute = h.absolutePos(main);
        for (int part = 0; part < 4; part++) {
            if (h.getLevel().getBlockState(LargeContainerBlock.partPos(absolute, facing, part)).is(Loot.LARGE_BLOCK.get())) return true;
        }
        return false;
    }

    private static boolean allRevealed(LootContainerBlockEntity container) {
        for (int i = 0; i < container.search().size(); i++) if (!container.search().visibleTo(i, null)) return false;
        return true;
    }

    /** Searches {@code container} to the end, as a test player would. */
    private static void revealAll(GameTestHelper h, LootContainerBlockEntity container) {
        ServerPlayer searcher = RaidTestPlayers.at(h, 0.5, 1, 0.5);
        try {
            for (long now = 1; now < 10_000 && !allRevealed(container); now++) container.search().advance(now, List.of(searcher));
        } finally {
            RaidTestPlayers.leave(searcher);
        }
    }

    /** The shipped kinds load with their loot tables, and each sits on a block that takes its look. */
    @GameTest(template = EMPTY)
    public static void shippedKindsAndLooks(GameTestHelper h) {
        h.assertTrue(Loot.SHIPPED.size() == ContainerTypes.BUILT_IN.size(), "the creative tab lists " + Loot.SHIPPED.size() + " kinds");
        for (int i = 0; i < Loot.SHIPPED.size(); i++) {
            Loot.Shipped shipped = Loot.SHIPPED.get(i);
            h.assertTrue(shipped.type().equals(ContainerTypes.BUILT_IN.get(i)), shipped.type() + " is out of order");
            h.assertTrue(shipped.block().get().looks().contains(shipped.look()),
                    shipped.look() + " is not a look of " + shipped.block().getId());
            ItemStack item = shipped.item();
            h.assertTrue(Loot.look(item) == shipped.look(), "the item for " + shipped.type() + " places " + Loot.look(item));
            ContainerType type = ContainerTypes.get(shipped.type()).orElse(null);
            h.assertTrue(type != null, shipped.type() + " did not load");
        }
        h.assertTrue(ContainerTypes.get(ApocRaid.id("medical_cabinet")).orElseThrow().rows() == 1, "the first-aid box is not one row");
        h.succeed();
    }

    /**
     * Each look has its box, turned with the facing; the small ones are low enough to step onto and let light through,
     * the whole ones hide their neighbours' faces.
     */
    @GameTest(template = EMPTY)
    public static void looksHaveTheirShapes(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(1, 1, 1));
        for (ContainerLook look : ContainerLook.FREE_STANDING) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockState state = Loot.BLOCK.get().defaultBlockState().setValue(LootContainerBlock.LOOK, look).setValue(SearchContainerBlock.FACING, facing);
                VoxelShape shape = state.getShape(level, at);
                AABB box = shape.bounds();
                h.assertTrue(box.minX >= 0 && box.minZ >= 0 && box.maxX <= 1 && box.maxZ <= 1 && box.minY >= 0 && box.maxY <= 1, look + " leaves its block: " + box);
                h.assertTrue(state.getCollisionShape(level, at, CollisionContext.empty()).bounds().equals(box), look + "'s collision is not its outline");
                if (look.full()) {
                    h.assertTrue(state.isSolidRender(level, at), look + " does not hide its neighbours");
                    h.assertTrue(state.getLightBlock(level, at) == 15, look + " lets light through");
                } else {
                    h.assertTrue(box.maxY <= 9 / 16.0 + EPS, look + " is too high to step onto: " + box.maxY);
                    h.assertFalse(state.isSolidRender(level, at), look + " hides its neighbours");
                    h.assertTrue(state.getLightBlock(level, at) == 0 && state.propagatesSkylightDown(level, at), look + " blocks light");
                }
            }
        }
        BlockState suitcase = Loot.BLOCK.get().defaultBlockState().setValue(LootContainerBlock.LOOK, ContainerLook.SUITCASE);
        assertBounds(h, suitcase.getShape(level, at), 1, 0, 4, 15, 6, 12, "the suitcase facing north");
        assertBounds(h, suitcase.setValue(SearchContainerBlock.FACING, Direction.EAST).getShape(level, at), 4, 0, 1, 12, 6, 15, "the suitcase facing east");
        BlockState firstAid = Loot.WALL_BLOCK.get().defaultBlockState();
        assertBounds(h, firstAid.getShape(level, at), 3, 3, 12, 13, 13, 16, "the first-aid box facing north");
        h.assertTrue(firstAid.getCollisionShape(level, at, CollisionContext.empty()).isEmpty(), "the first-aid box can be bumped into");
        h.assertTrue(firstAid.getLightBlock(level, at) == 0, "the first-aid box blocks light");
        assertBounds(h, firstAid.setValue(SearchContainerBlock.FACING, Direction.WEST).getShape(level, at), 12, 3, 3, 16, 13, 13,
                "the first-aid box facing west");
        h.succeed();
    }

    /** Its item places the look it names, facing the player, and in water it stands in the water. */
    @GameTest(template = EMPTY)
    public static void itemsPlaceTheirLookInWater(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 3, 1.5);
        try {
            h.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
            h.setBlock(new BlockPos(1, 1, 1), Blocks.WATER);
            ItemStack sack = Loot.item(Loot.BLOCK.get(), ApocRaid.id("sack"), ContainerLook.SACK);
            h.assertTrue(use(h, player, sack, new BlockPos(1, 0, 1), Direction.UP, Direction.NORTH), "the sack was not placed");
            BlockState state = h.getBlockState(new BlockPos(1, 1, 1));
            h.assertTrue(state.is(Loot.BLOCK.get()) && state.getValue(LootContainerBlock.LOOK) == ContainerLook.SACK, "placed " + state);
            h.assertTrue(state.getValue(SearchContainerBlock.FACING) == Direction.SOUTH, "it does not face the player: " + state);
            h.assertTrue(state.getValue(SearchContainerBlock.WATERLOGGED) && state.getFluidState().isSource(), "it is not in the water: " + state);
            h.assertTrue(h.<LootContainerBlockEntity>getBlockEntity(new BlockPos(1, 1, 1)).type().equals(ApocRaid.id("sack")), "not of kind sack");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The first-aid box goes only against a wall, its back to it; once there it stays when the wall goes. */
    @GameTest(template = EMPTY)
    public static void wallContainerNeedsAWall(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 3, 2.5);
        try {
            ItemStack box = Loot.SHIPPED.stream().filter(s -> s.block() == Loot.WALL_BLOCK).findFirst().orElseThrow().item();
            h.setBlock(new BlockPos(1, 0, 1), Blocks.STONE);
            h.assertFalse(use(h, player, box.copy(), new BlockPos(1, 0, 1), Direction.UP, Direction.NORTH), "it went up with no wall behind it");
            h.assertBlockNotPresent(Loot.WALL_BLOCK.get(), new BlockPos(1, 1, 1));
            h.setBlock(new BlockPos(1, 1, 0), Blocks.STONE);
            h.assertTrue(use(h, player, box.copy(), new BlockPos(1, 1, 0), Direction.SOUTH, Direction.NORTH), "it did not go on the wall");
            BlockState state = h.getBlockState(new BlockPos(1, 1, 1));
            h.assertTrue(state.is(Loot.WALL_BLOCK.get()) && state.getValue(SearchContainerBlock.FACING) == Direction.SOUTH, "placed " + state);
            h.assertTrue(WallContainerBlock.wallBehind(h.getLevel(), h.absolutePos(new BlockPos(1, 1, 1)), Direction.SOUTH), "no wall behind it");
            h.setBlock(new BlockPos(1, 1, 0), Blocks.AIR);
            h.assertBlockPresent(Loot.WALL_BLOCK.get(), new BlockPos(1, 1, 1));
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The 2x2 crate goes up whole from its item, to the player's right and away, each block of its kind; or not at all. */
    @GameTest(template = ARENA)
    public static void largeCrateGoesUpWhole(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 8.5, 1, 12.5);
        try {
            ItemStack crate = Loot.item(Loot.LARGE_BLOCK.get(), FIXED, ContainerLook.LARGE_CRATE);
            // Blocked: part 3 (right and back of the main block, facing south: east and north) is taken.
            h.setBlock(new BlockPos(3, 0, 3), Blocks.STONE);
            h.setBlock(new BlockPos(4, 1, 2), Blocks.STONE);
            h.assertFalse(use(h, player, crate.copy(), new BlockPos(3, 0, 3), Direction.UP, Direction.NORTH), "it went up with no room");
            h.assertFalse(anyLarge(h, new BlockPos(3, 1, 3), Direction.SOUTH), "part of it went up");
            h.setBlock(new BlockPos(4, 1, 2), Blocks.AIR);
            h.assertTrue(use(h, player, crate.copy(), new BlockPos(3, 0, 3), Direction.UP, Direction.NORTH), "it did not go up");
            BlockPos main = new BlockPos(3, 1, 3);
            BlockState state = h.getBlockState(main);
            h.assertTrue(state.is(Loot.LARGE_BLOCK.get()) && state.getValue(LargeContainerBlock.PART) == 0
                    && state.getValue(SearchContainerBlock.FACING) == Direction.SOUTH, "the main block is " + state);
            LargeContainerBlock block = Loot.LARGE_BLOCK.get();
            h.assertTrue(block.whole(h.getLevel(), h.absolutePos(main), state), "it is not whole");
            BlockPos[] expected = {main, new BlockPos(4, 1, 3), new BlockPos(3, 1, 2), new BlockPos(4, 1, 2)};
            for (int part = 0; part < 4; part++) {
                BlockState at = h.getBlockState(expected[part]);
                h.assertTrue(at.is(block) && at.getValue(LargeContainerBlock.PART) == part, "part " + part + " is " + at);
                h.assertTrue(h.<LootContainerBlockEntity>getBlockEntity(expected[part]).type().equals(FIXED), "part " + part + " is not of the kind");
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Any block of the crate opens the main one; only that one feeds a comparator. Each block's outline is the whole
     * crate, its collision its own block.
     */
    @GameTest(template = ARENA)
    public static void largeCrateIsOneContainer(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos main = new BlockPos(5, 1, 5);
        putLarge(h, main, Direction.EAST, FIXED);
        LargeContainerBlock block = Loot.LARGE_BLOCK.get();
        BlockPos absolute = h.absolutePos(main);
        LootContainerBlockEntity container = h.getBlockEntity(main);
        container.prepare(region(1), null);
        for (int part = 0; part < 4; part++) {
            BlockPos at = LargeContainerBlock.partPos(absolute, Direction.EAST, part);
            BlockState state = level.getBlockState(at);
            h.assertTrue(block.container(level, at, state) == container, "part " + part + " opens something else");
            AABB outline = state.getShape(level, at).bounds().move(at);
            h.assertTrue(outline.equals(new AABB(absolute.getX() - 1, absolute.getY(), absolute.getZ() - 1, absolute.getX() + 1, absolute.getY() + 1,
                    absolute.getZ() + 1)), "part " + part + "'s outline is " + outline);
            h.assertTrue(state.getCollisionShape(level, at).bounds().equals(new AABB(0, 0, 0, 1, 1, 1)), "part " + part + " does not collide as its block");
        }
        // Search it all (the loot lies in random slots) so the main block has something to say to a comparator.
        ServerPlayer searcher = RaidTestPlayers.at(h, 5.5, 1, 7.5);
        try {
            for (long now = 1; now < 10_000 && !allRevealed(container); now++) container.search().advance(now, List.of(searcher));
        } finally {
            RaidTestPlayers.leave(searcher);
        }
        h.assertTrue(level.getBlockState(absolute).getAnalogOutputSignal(level, absolute) > 0, "the main block says nothing to a comparator");
        BlockPos side = LargeContainerBlock.partPos(absolute, Direction.EAST, 3);
        h.assertTrue(level.getBlockState(side).getAnalogOutputSignal(level, side) == 0, "another block feeds a comparator");
        h.succeed();
    }

    /** Whatever takes one block takes the crate: an explosion (letting the loot out once), an admin, a /setblock. */
    @GameTest(template = ARENA)
    public static void largeCrateGoesAsOne(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos blown = new BlockPos(4, 1, 4);
        putLarge(h, blown, Direction.NORTH, FIXED);
        // Tier 3: one diamond with the stone. All of it searched, so letting it out twice would show. The floor may
        // break and drop stone too, so for the explosion the test counts the diamond.
        LootContainerBlockEntity blownUp = h.getBlockEntity(blown);
        blownUp.prepare(region(3), null);
        revealAll(h, blownUp);
        double chance = RaidConfig.EXPLOSION_DROP_CHANCE.get();
        try {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(1.0);
            // Facing north, part 3 is west and south of the main block.
            Vec3 at = h.absoluteVec(Vec3.atCenterOf(new BlockPos(3, 1, 5)));
            level.explode(null, at.x, at.y, at.z, 2f, Level.ExplosionInteraction.TNT);
        } finally {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(chance);
        }
        h.assertFalse(anyLarge(h, blown, Direction.NORTH), "some of the blown-up crate is left");
        h.assertItemEntityCountIs(Items.DIAMOND, new BlockPos(4, 1, 5), 3, 1);

        // An admin, or a /setblock: what was searched comes out, once.
        BlockPos broken = new BlockPos(10, 1, 4);
        putLarge(h, broken, Direction.WEST, FIXED);
        LootContainerBlockEntity brokenUp = h.getBlockEntity(broken);
        brokenUp.prepare(region(3), null);
        revealAll(h, brokenUp);
        level.destroyBlock(LargeContainerBlock.partPos(h.absolutePos(broken), Direction.WEST, 3), false);
        h.assertFalse(anyLarge(h, broken, Direction.WEST), "some of the broken crate is left");
        h.assertItemEntityCountIs(Items.STONE, broken, 2, 3);
        h.assertItemEntityCountIs(Items.DIAMOND, broken, 2, 1);

        BlockPos set = new BlockPos(4, 1, 11);
        putLarge(h, set, Direction.SOUTH, FIXED);
        LootContainerBlockEntity cut = h.getBlockEntity(set);
        cut.prepare(region(3), null);
        revealAll(h, cut);
        level.setBlock(LargeContainerBlock.partPos(h.absolutePos(set), Direction.SOUTH, 1), Blocks.AIR.defaultBlockState(), 3);
        h.assertFalse(anyLarge(h, set, Direction.SOUTH), "some of the crate a /setblock cut into is left");
        h.assertItemEntityCountIs(Items.STONE, set, 2, 3);
        h.assertItemEntityCountIs(Items.DIAMOND, set, 2, 1);

        // A block on its own (a structure cut through the crate) goes when used.
        BlockPos alone = new BlockPos(11, 1, 11);
        h.setBlock(alone, Loot.LARGE_BLOCK.get().defaultBlockState().setValue(LargeContainerBlock.PART, 2));
        ServerPlayer player = RaidTestPlayers.at(h, 11.5, 1, 13.5);
        try {
            BlockPos absolute = h.absolutePos(alone);
            h.getBlockState(alone).useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.assertBlockNotPresent(Loot.LARGE_BLOCK.get(), alone);
        h.succeed();
    }

    /** A structure holding a crate, placed turned and mirrored every way, puts it up whole, of its kind. */
    @GameTest(template = ARENA)
    public static void largeCrateTurnsAndMirrorsInStructures(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 15.5);
        StructureTemplate template = new StructureTemplate();
        try {
            h.setBlock(new BlockPos(2, 0, 2), Blocks.STONE);
            h.assertTrue(use(h, player, Loot.item(Loot.LARGE_BLOCK.get(), FIXED, ContainerLook.LARGE_CRATE), new BlockPos(2, 0, 2), Direction.UP,
                    Direction.SOUTH), "the crate did not go up");
        } finally {
            RaidTestPlayers.leave(player);
        }
        // Looking south it faces north: the rest is west of and south of the main block.
        template.fillFromWorld(level, h.absolutePos(new BlockPos(1, 1, 2)), new net.minecraft.core.Vec3i(2, 1, 2), false, null);
        h.setBlock(new BlockPos(2, 0, 2), Blocks.AIR);
        int spot = 0;
        LargeContainerBlock block = Loot.LARGE_BLOCK.get();
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                BlockPos at = h.absolutePos(new BlockPos(3 + 4 * (spot % 4), 1, 6 + 4 * (spot / 4)));
                spot++;
                StructurePlaceSettings settings = new StructurePlaceSettings().setMirror(mirror).setRotation(rotation);
                template.placeInWorld(level, at, at, settings, RandomSource.create(0), 2);
                BlockPos main = null;
                for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 0, 2))) {
                    BlockState state = level.getBlockState(p);
                    if (state.is(block) && state.getValue(LargeContainerBlock.PART) == 0) main = p.immutable();
                }
                String how = mirror + ", " + rotation;
                h.assertTrue(main != null, "no main block after " + how);
                h.assertTrue(block.whole(level, main, level.getBlockState(main)), "not whole after " + how);
                h.assertTrue(level.getBlockEntity(main) instanceof LootContainerBlockEntity c && c.type().equals(FIXED), "the main block lost its kind after " + how);
            }
        }
        h.succeed();
    }

    /**
     * World generation puts a structure up chunk by chunk (a WorldGenRegion, not a level): a crate across a chunk border
     * does not drop its half for a partner not there yet. In a level it does.
     */
    @GameTest(template = ARENA)
    public static void largeCrateWaitsForWorldGeneration(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos main = new BlockPos(5, 1, 5);
        putLarge(h, main, Direction.NORTH, FIXED);
        BlockPos at = h.absolutePos(main);
        BlockPos right = LargeContainerBlock.partPos(at, Direction.NORTH, 1);
        BlockState state = level.getBlockState(at);
        BlockState air = Blocks.AIR.defaultBlockState();
        // Everything a LevelAccessor does, done by the level, but not a Level: as a WorldGenRegion stands to it.
        LevelAccessor region = (LevelAccessor) Proxy.newProxyInstance(LevelAccessor.class.getClassLoader(), new Class<?>[] {LevelAccessor.class},
                (proxy, method, args) -> {
                    try {
                        return method.invoke(level, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        h.assertTrue(state.updateShape(Direction.WEST, air, region, at, right) == state, "world generation dropped half a crate");
        h.assertTrue(state.updateShape(Direction.WEST, air, level, at, right).isAir(), "a level kept half a crate");
        h.succeed();
    }

    /** A mirrored structure makes the old main block part 1: it forgets the loot it had, so nothing can be drawn from it. */
    @GameTest(template = ARENA)
    public static void mirroredCrateKeepsNoLootOutsideItsMain(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        putLarge(h, new BlockPos(2, 1, 2), Direction.NORTH, FIXED);
        LootContainerBlockEntity main = h.getBlockEntity(new BlockPos(2, 1, 2));
        main.prepare(region(1), null);
        h.assertTrue(main.rolled(), "the crate did not roll");
        StructureTemplate template = new StructureTemplate();
        // Facing north, the rest lies west and south of the main block.
        template.fillFromWorld(level, h.absolutePos(new BlockPos(1, 1, 2)), new net.minecraft.core.Vec3i(2, 1, 2), false, null);
        BlockPos to = h.absolutePos(new BlockPos(8, 1, 8));
        template.placeInWorld(level, to, to, new StructurePlaceSettings().setMirror(Mirror.FRONT_BACK), RandomSource.create(0), 2);
        LargeContainerBlock block = Loot.LARGE_BLOCK.get();
        int mains = 0;
        for (BlockPos p : BlockPos.betweenClosed(to.offset(-2, 0, -2), to.offset(2, 0, 2))) {
            BlockState state = level.getBlockState(p);
            if (!state.is(block)) continue;
            LootContainerBlockEntity container = (LootContainerBlockEntity) level.getBlockEntity(p);
            if (state.getValue(LargeContainerBlock.PART) == 0) {
                mains++;
            } else {
                h.assertTrue(!container.rolled() && container.search().size() == 0, "part " + state.getValue(LargeContainerBlock.PART) + " kept loot");
            }
        }
        h.assertTrue(mains == 1, mains + " main blocks after mirroring");
        h.succeed();
    }

    /** An item whose block_state turns the crate or names another part cannot put it where the room was not checked. */
    @GameTest(template = ARENA)
    public static void largeCrateItemChecksTheRoomItGets(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 8.5, 1, 14.5);
        try {
            h.setBlock(new BlockPos(3, 0, 3), Blocks.STONE);
            // Looking north the crate would face south (the rest east and north, all clear); the item says east, so the
            // rest lies north and west, and west of the main block is stone.
            h.setBlock(new BlockPos(2, 1, 3), Blocks.STONE);
            ItemStack turned = Loot.item(Loot.LARGE_BLOCK.get(), FIXED, ContainerLook.LARGE_CRATE);
            turned.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(SearchContainerBlock.FACING, Direction.EAST));
            use(h, player, turned, new BlockPos(3, 0, 3), Direction.UP, Direction.NORTH);
            h.assertBlockPresent(Blocks.STONE, new BlockPos(2, 1, 3));
            h.assertFalse(anyLarge(h, new BlockPos(3, 1, 3), Direction.EAST), "a turned crate went up over stone");

            h.setBlock(new BlockPos(8, 0, 3), Blocks.STONE);
            ItemStack part = Loot.item(Loot.LARGE_BLOCK.get(), FIXED, ContainerLook.LARGE_CRATE);
            part.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(LargeContainerBlock.PART, 2));
            use(h, player, part, new BlockPos(8, 0, 3), Direction.UP, Direction.NORTH);
            h.assertBlockNotPresent(Loot.LARGE_BLOCK.get(), new BlockPos(8, 1, 3));
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Picking a container (creative middle click) gives the same block in the same look, of the same kind. */
    @GameTest(template = EMPTY)
    public static void pickingKeepsTheLook(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 1, 1);
        h.setBlock(at, Loot.BLOCK.get().defaultBlockState().setValue(LootContainerBlock.LOOK, ContainerLook.SACK));
        h.<LootContainerBlockEntity>getBlockEntity(at).setType(ApocRaid.id("sack"));
        BlockState state = h.getBlockState(at);
        ItemStack picked = state.getBlock().getCloneItemStack(h.getLevel(), h.absolutePos(at), state);
        h.assertTrue(picked.is(Loot.ITEM.get()) && Loot.look(picked) == ContainerLook.SACK, "picked " + picked + " in " + Loot.look(picked));
        CustomData data = picked.get(DataComponents.BLOCK_ENTITY_DATA);
        h.assertTrue(data != null && data.copyTag().getString("type").equals("apoc_raid:sack"), "picked the kind " + data);
        h.succeed();
    }

    /** tier_bonus: the kind finds what a higher tier would (fixed_graded: +2), kept within 1-5. */
    @GameTest(template = EMPTY)
    public static void tierBonusLiftsTheRoll(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), Loot.BLOCK.get());
        LootContainerBlockEntity container = h.getBlockEntity(new BlockPos(1, 1, 1));
        container.setType(ApocRaid.id("gametest/fixed_graded"));
        container.prepare(region(1), null);
        boolean diamond = false;
        for (int i = 0; i < container.search().size(); i++) diamond |= container.search().item(i).is(Items.DIAMOND);
        h.assertTrue(diamond, "a tier 1 region with +2 did not roll what tier 3 finds");
        ContainerType graded = ContainerTypes.get(ApocRaid.id("gametest/fixed_graded")).orElseThrow();
        h.assertTrue(graded.rollingIn(region(5)).tier() == 5, "the bonus went past tier 5");
        h.assertTrue(new ContainerType(graded.lootTable(), 1, 1, -4).rollingIn(region(2)).tier() == 1, "a negative bonus went under tier 1");
        h.assertTrue(ContainerTypes.get(ApocRaid.id("locker")).orElseThrow().tierBonus() == 1
                && ContainerTypes.get(ApocRaid.id("supply")).orElseThrow().tierBonus() == 2, "the shipped grades are off");
        h.succeed();
    }
}
