package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.protect.ArkBuilders;
import dev.apoc.ark.protect.BlockProtection;
import dev.apoc.ark.protect.FreeBuildZone;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.PistonType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ark block protection, one kind of change at a time: a player placing, breaking and using blocks, an explosion, and
 * things that are not players changing blocks. There is no ark dimension yet, so batch {@value #ARK} makes the
 * overworld (where GameTests run) the ark. Each refusal is paired with the same change by a builder, or outside the
 * ark, going through, so that a refusal cannot pass by the action never happening. Batch {@value #ZONES} checks the
 * free-build zones: everything goes inside, the hull stays protected right up to the zone's edge.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class BlockProtectionTests {
    private static final String ROOM = "gametest/room";
    static final String ARK = "apoc_ark.protection.ark";
    /** The overworld is the ark again, and each test puts a free-build zone of radius 2 round the middle of its room. */
    static final String ZONES = "apoc_ark.protection.zones";
    private static final int ZONE_RADIUS = 2;
    /** On the zone's edge: 2 east of the centre column, 2² <= 2². */
    private static final BlockPos INSIDE_EDGE = new BlockPos(5, 1, 3);
    /** Just past it: 2 east and 1 south, 2² + 1² > 2². */
    private static final BlockPos OUTSIDE_EDGE = new BlockPos(5, 1, 4);
    private static final BlockPos FLOOR = new BlockPos(3, 1, 3);
    private static final BlockPos ABOVE = FLOOR.above();

    private BlockProtectionTests() {}

    @BeforeBatch(batch = ARK)
    public static void overworldIsTheArk(ServerLevel level) {
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.OVERWORLD), true, List.of()));
    }

    @AfterBatch(batch = ARK)
    public static void afterArk(ServerLevel level) {
        ArkConfig.override(null);
    }

    @BeforeBatch(batch = ZONES)
    public static void overworldIsTheArkWithZones(ServerLevel level) {
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.OVERWORLD), true, List.of()));
    }

    @AfterBatch(batch = ZONES)
    public static void afterZones(ServerLevel level) {
        ArkConfig.override(null);
    }

    // ---- Players breaking.

    @GameTest(template = ROOM, batch = ARK)
    public static void nonBuilderCannotBreak(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.STONE);
        ServerPlayer player = player(h, false);
        BlockPos at = h.absolutePos(FLOOR);
        // Creative, so that an allowed punch breaks the block at once.
        player.gameMode.handleBlockBreakAction(at, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, Direction.UP, h.getLevel().getMaxBuildHeight(), 0);
        h.assertBlockPresent(Blocks.STONE, FLOOR);
        h.assertFalse(player.gameMode.destroyBlock(at), "a non-builder broke a block on the ark");
        h.assertBlockPresent(Blocks.STONE, FLOOR);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = ARK)
    public static void builderBreaks(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.STONE);
        ServerPlayer player = player(h, true);
        player.gameMode.handleBlockBreakAction(h.absolutePos(FLOOR), ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, Direction.UP, h.getLevel().getMaxBuildHeight(), 0);
        h.assertBlockNotPresent(Blocks.STONE, FLOOR);
        unbuild(h, player);
        h.succeed();
    }

    // ---- Players placing.

    @GameTest(template = ROOM, batch = ARK)
    public static void nonBuilderCannotPlace(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.STONE);
        ServerPlayer player = player(h, false);
        ItemStack dirt = new ItemStack(Items.DIRT, 4);
        player.setItemInHand(InteractionHand.MAIN_HAND, dirt);
        // The click as the server handles it, then the item's own placing, which posts the place event.
        player.gameMode.useItemOn(player, h.getLevel(), dirt, InteractionHand.MAIN_HAND, onTop(h, FLOOR));
        h.assertBlockNotPresent(Blocks.DIRT, ABOVE);
        dirt.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, onTop(h, FLOOR)));
        h.assertBlockNotPresent(Blocks.DIRT, ABOVE);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = ARK)
    public static void builderPlaces(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.STONE);
        ServerPlayer player = player(h, true);
        ItemStack dirt = new ItemStack(Items.DIRT, 4);
        player.setItemInHand(InteractionHand.MAIN_HAND, dirt);
        player.gameMode.useItemOn(player, h.getLevel(), dirt, InteractionHand.MAIN_HAND, onTop(h, FLOOR));
        h.assertBlockPresent(Blocks.DIRT, ABOVE);
        unbuild(h, player);
        h.succeed();
    }

    /** A bucket asks {@code mayInteract}, not a block event. */
    @GameTest(template = ROOM, batch = ARK)
    public static void bucketNeedsBuilder(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.STONE);
        h.setBlock(FLOOR.east(2), Blocks.STONE);
        ServerPlayer stranger = player(h, false);
        lookDownAt(h, stranger, FLOOR);
        ItemStack water = new ItemStack(Items.WATER_BUCKET);
        stranger.setItemInHand(InteractionHand.MAIN_HAND, water);
        stranger.gameMode.useItem(stranger, h.getLevel(), water, InteractionHand.MAIN_HAND);
        h.assertBlockNotPresent(Blocks.WATER, ABOVE);

        ServerPlayer builder = player(h, true);
        lookDownAt(h, builder, FLOOR.east(2));
        ItemStack water2 = new ItemStack(Items.WATER_BUCKET);
        builder.setItemInHand(InteractionHand.MAIN_HAND, water2);
        builder.gameMode.useItem(builder, h.getLevel(), water2, InteractionHand.MAIN_HAND);
        h.assertBlockPresent(Blocks.WATER, FLOOR.east(2).above());
        unbuild(h, builder);
        h.succeed();
    }

    // ---- Players using blocks, through the click packet as a client sends it.

    @GameTest(template = ROOM, batch = ARK)
    public static void nonBuilderOpensDoorsAndChests(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.STONE);
        BlockPos door = ABOVE;
        h.setBlock(door, Blocks.OAK_DOOR.defaultBlockState());
        h.setBlock(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        BlockPos chest = new BlockPos(1, 2, 3);
        h.setBlock(chest.below(), Blocks.STONE);
        h.setBlock(chest, Blocks.CHEST);
        ServerPlayer player = player(h, false);
        // A block in hand: the door still opens, and nothing gets placed against it.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT, 4));
        click(h, player, door, Direction.NORTH);
        h.assertTrue(h.getBlockState(door).getValue(DoorBlock.OPEN), "a non-builder could not open a door on the ark");
        h.assertBlockNotPresent(Blocks.DIRT, door.north());
        click(h, player, chest, Direction.UP);
        h.assertTrue(player.containerMenu != player.inventoryMenu, "a non-builder could not open a chest on the ark");
        player.closeContainer();
        h.succeed();
    }

    /** What the tag does not list stays as the builders set it: a repeater's delay, say. */
    @GameTest(template = ROOM, batch = ARK)
    public static void nonBuilderCannotSetRepeater(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.STONE);
        h.setBlock(FLOOR.east(2), Blocks.STONE);
        h.setBlock(ABOVE, Blocks.REPEATER);
        h.setBlock(FLOOR.east(2).above(), Blocks.REPEATER);
        ServerPlayer stranger = player(h, false);
        click(h, stranger, ABOVE, Direction.UP);
        h.assertTrue(h.getBlockState(ABOVE).getValue(RepeaterBlock.DELAY) == 1, "a non-builder set a repeater on the ark");
        ServerPlayer builder = player(h, true);
        click(h, builder, FLOOR.east(2).above(), Direction.UP);
        h.assertTrue(h.getBlockState(FLOOR.east(2).above()).getValue(RepeaterBlock.DELAY) == 2, "a builder could not set a repeater");
        unbuild(h, builder);
        h.succeed();
    }

    /** What Logos asks before a player's spell edits a block, and the one caller that is let through. */
    @GameTest(template = ROOM, batch = ARK)
    public static void mayInteractOnlyForBuilders(GameTestHelper h) {
        BlockPos at = h.absolutePos(FLOOR);
        ServerPlayer stranger = player(h, false);
        ServerPlayer builder = player(h, true);
        h.assertFalse(h.getLevel().mayInteract(stranger, at), "mayInteract let a non-builder edit the ark");
        h.assertTrue(h.getLevel().mayInteract(builder, at), "mayInteract refused a builder");
        h.assertTrue(BlockProtection.asUsePacket(() -> h.getLevel().mayInteract(stranger, at)), "the click packet's mayInteract was refused");
        unbuild(h, builder);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = ARK)
    public static void onlyBuildersTrampleFarmland(GameTestHelper h) {
        BlockPos other = FLOOR.east(2);
        h.setBlock(FLOOR, Blocks.FARMLAND);
        h.setBlock(other, Blocks.FARMLAND);
        ServerPlayer stranger = player(h, false);
        ServerPlayer builder = player(h, true);
        Blocks.FARMLAND.fallOn(h.getLevel(), h.getBlockState(FLOOR), h.absolutePos(FLOOR), stranger, 3.0F);
        h.assertBlockPresent(Blocks.FARMLAND, FLOOR);
        Blocks.FARMLAND.fallOn(h.getLevel(), h.getBlockState(other), h.absolutePos(other), builder, 3.0F);
        h.assertBlockPresent(Blocks.DIRT, other);
        unbuild(h, builder);
        h.succeed();
    }

    // ---- Explosions.

    @GameTest(template = ROOM, batch = ARK)
    public static void explosionBreaksNothing(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.DIRT);
        Vec3 at = h.absoluteVec(Vec3.atCenterOf(ABOVE));
        h.getLevel().explode(null, at.x, at.y, at.z, 2.0F, Level.ExplosionInteraction.TNT);
        h.assertBlockPresent(Blocks.DIRT, FLOOR);
        h.succeed();
    }

    // ---- What is not a player.

    @GameTest(template = ROOM, batch = ARK)
    public static void mobsDoNotGrief(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.STONE);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, ABOVE);
        BlockPos at = h.absolutePos(FLOOR);
        h.assertFalse(EventHooks.canEntityGrief(h.getLevel(), zombie), "a zombie may grief on the ark");
        h.assertFalse(EventHooks.onEntityDestroyBlock(zombie, at, h.getBlockState(FLOOR)), "a zombie may destroy a block on the ark");
        h.assertTrue(EventHooks.onBlockPlace(zombie, BlockSnapshot.create(h.getLevel().dimension(), h.getLevel(), at.above()), Direction.UP),
                "a zombie may place a block on the ark");
        h.succeed();
    }

    /** Breaking with an entity named as the breaker, as Logos does for a maid's spell: no event, the mixin decides. */
    @GameTest(template = ROOM, batch = ARK)
    public static void entityBreakingNeedsBuilder(GameTestHelper h) {
        BlockPos byZombie = new BlockPos(1, 1, 1);
        BlockPos byStrangersArrow = new BlockPos(3, 1, 1);
        BlockPos byBuildersArrow = new BlockPos(5, 1, 1);
        BlockPos byItself = new BlockPos(1, 1, 5);
        BlockPos fire = new BlockPos(3, 2, 5);
        for (BlockPos pos : new BlockPos[] {byZombie, byStrangersArrow, byBuildersArrow, byItself}) h.setBlock(pos, Blocks.STONE);
        h.setBlock(fire.below(), Blocks.NETHERRACK);
        h.setBlock(fire, Blocks.FIRE);
        Level level = h.getLevel();
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 5, 2, 5);
        ServerPlayer stranger = player(h, false);
        ServerPlayer builder = player(h, true);
        Arrow strangersArrow = new Arrow(level, stranger, new ItemStack(Items.ARROW), null);
        Arrow buildersArrow = new Arrow(level, builder, new ItemStack(Items.ARROW), null);

        h.assertFalse(level.destroyBlock(h.absolutePos(byZombie), true, zombie), "a zombie broke a block on the ark");
        h.assertBlockPresent(Blocks.STONE, byZombie);
        h.assertFalse(level.destroyBlock(h.absolutePos(byStrangersArrow), true, strangersArrow), "a non-builder's arrow broke a block on the ark");
        h.assertBlockPresent(Blocks.STONE, byStrangersArrow);
        h.assertTrue(level.destroyBlock(h.absolutePos(byBuildersArrow), true, buildersArrow), "a builder's arrow could not break a block");
        h.assertTrue(level.destroyBlock(h.absolutePos(byItself), false, null), "a block could not break by itself on the ark");
        h.assertTrue(level.destroyBlock(h.absolutePos(fire), false, zombie), "fire on the ark could not be put out");
        unbuild(h, builder);
        h.succeed();
    }

    // ---- Free-build zones: nothing is protected inside, the hull is right outside the edge.

    @GameTest(template = ROOM, batch = ZONES)
    public static void zonePlayersBuildFreely(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        h.setBlock(INSIDE_EDGE, Blocks.STONE);
        h.setBlock(OUTSIDE_EDGE, Blocks.STONE);
        BlockPos west = new BlockPos(1, 1, 3);
        h.setBlock(west, Blocks.STONE);
        ServerPlayer player = player(h, false);
        h.assertTrue(h.getLevel().mayInteract(player, h.absolutePos(INSIDE_EDGE)), "mayInteract refused a non-builder on the zone's edge");
        h.assertFalse(h.getLevel().mayInteract(player, h.absolutePos(OUTSIDE_EDGE)), "mayInteract let a non-builder edit the hull past the zone's edge");
        // Placing inside, and placing against the edge into the hull beyond it.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT, 4));
        click(h, player, west, Direction.UP);
        h.assertBlockPresent(Blocks.DIRT, west.above());
        click(h, player, INSIDE_EDGE, Direction.EAST);
        h.assertBlockNotPresent(Blocks.DIRT, INSIDE_EDGE.east());
        // Breaking (creative: an allowed punch breaks at once).
        punch(h, player, INSIDE_EDGE);
        h.assertBlockNotPresent(Blocks.STONE, INSIDE_EDGE);
        punch(h, player, OUTSIDE_EDGE);
        h.assertBlockPresent(Blocks.STONE, OUTSIDE_EDGE);
        drop(zone);
        h.succeed();
    }

    /** Inside, a non-builder uses any block, not only what the tag lists. */
    @GameTest(template = ROOM, batch = ZONES)
    public static void zoneBlocksAreAllUsable(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        BlockPos inside = INSIDE_EDGE.above();
        BlockPos outside = OUTSIDE_EDGE.above();
        h.setBlock(INSIDE_EDGE, Blocks.STONE);
        h.setBlock(OUTSIDE_EDGE, Blocks.STONE);
        h.setBlock(inside, Blocks.REPEATER);
        h.setBlock(outside, Blocks.REPEATER);
        ServerPlayer player = player(h, false);
        click(h, player, inside, Direction.UP);
        h.assertTrue(h.getBlockState(inside).getValue(RepeaterBlock.DELAY) == 2, "a non-builder could not set a repeater in the free-build zone");
        click(h, player, outside, Direction.UP);
        h.assertTrue(h.getBlockState(outside).getValue(RepeaterBlock.DELAY) == 1, "a non-builder set a repeater on the hull");
        drop(zone);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = ZONES)
    public static void zoneExplosionsBreakOnlyInside(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        // A real explosion in the middle of the zone breaks the floor under it.
        h.setBlock(FLOOR, Blocks.DIRT);
        Vec3 at = h.absoluteVec(Vec3.atCenterOf(ABOVE));
        h.getLevel().explode(null, at.x, at.y, at.z, 2.0F, Level.ExplosionInteraction.TNT);
        h.assertBlockNotPresent(Blocks.DIRT, FLOOR);
        // One that reaches across the edge loses only the hull's blocks.
        BlockPos inside = h.absolutePos(INSIDE_EDGE);
        BlockPos outside = h.absolutePos(OUTSIDE_EDGE);
        Explosion explosion = new Explosion(h.getLevel(), null, inside.getX(), inside.getY(), inside.getZ(), 2.0F, false,
                Explosion.BlockInteraction.DESTROY, List.of(inside, outside));
        NeoForge.EVENT_BUS.post(new ExplosionEvent.Detonate(h.getLevel(), explosion, new ArrayList<>()));
        h.assertTrue(explosion.getToBlow().equals(List.of(inside)), "an explosion across the edge would break " + explosion.getToBlow());
        drop(zone);
        h.succeed();
    }

    @GameTest(template = ROOM, batch = ZONES)
    public static void zoneMobsGriefOnlyInside(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        h.setBlock(INSIDE_EDGE, Blocks.STONE);
        h.setBlock(OUTSIDE_EDGE, Blocks.STONE);
        Zombie inZone = h.spawn(EntityType.ZOMBIE, 3, 2, 3);
        Zombie onHull = h.spawn(EntityType.ZOMBIE, 0, 2, 0);
        h.assertTrue(EventHooks.canEntityGrief(h.getLevel(), inZone), "a zombie may not grief in the free-build zone");
        h.assertFalse(EventHooks.canEntityGrief(h.getLevel(), onHull), "a zombie may grief on the hull");
        // What it breaks is judged by the block, wherever the zombie stands.
        h.assertTrue(h.getLevel().destroyBlock(h.absolutePos(INSIDE_EDGE), true, inZone), "a zombie could not break a block in the zone");
        h.assertFalse(h.getLevel().destroyBlock(h.absolutePos(OUTSIDE_EDGE), true, inZone), "a zombie in the zone broke a hull block");
        h.assertBlockPresent(Blocks.STONE, OUTSIDE_EDGE);
        drop(zone);
        h.succeed();
    }

    // ---- Free-build zones: what a non-builder sets going inside must not reach across the edge.

    /** A sticky piston in the zone may not pull a hull block in; inside, it pulls as usual. */
    @GameTest(template = ROOM, batch = ZONES)
    public static void zoneStickyPistonCannotPullTheHull(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        // Extended and unpowered: each retracts as soon as it is placed.
        extendedStickyPiston(h, new BlockPos(4, 2, 3), Direction.EAST);
        h.setBlock(new BlockPos(6, 2, 3), Blocks.STONE);
        extendedStickyPiston(h, new BlockPos(3, 4, 1), Direction.SOUTH);
        h.setBlock(new BlockPos(3, 4, 3), Blocks.STONE);
        h.runAfterDelay(10, () -> {
            h.assertBlockPresent(Blocks.STONE, new BlockPos(6, 2, 3));
            h.assertBlockNotPresent(Blocks.STONE, new BlockPos(5, 2, 3));
            h.assertBlockPresent(Blocks.STONE, new BlockPos(3, 4, 2));
            h.assertBlockNotPresent(Blocks.STONE, new BlockPos(3, 4, 3));
            drop(zone);
            h.succeed();
        });
    }

    /** A piston in the zone may not push a block onto the hull, nor its own head; inside, it pushes as usual. */
    @GameTest(template = ROOM, batch = ZONES)
    public static void zonePistonCannotPushOntoTheHull(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        h.setBlock(new BlockPos(4, 2, 3), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
        h.setBlock(INSIDE_EDGE.above(), Blocks.STONE);
        h.setBlock(new BlockPos(3, 2, 5), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.SOUTH));
        h.setBlock(new BlockPos(1, 4, 3), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
        h.setBlock(new BlockPos(2, 4, 3), Blocks.STONE);
        h.setBlock(new BlockPos(4, 3, 3), Blocks.REDSTONE_BLOCK);
        h.setBlock(new BlockPos(3, 3, 5), Blocks.REDSTONE_BLOCK);
        h.setBlock(new BlockPos(1, 5, 3), Blocks.REDSTONE_BLOCK);
        h.runAfterDelay(10, () -> {
            h.assertBlockPresent(Blocks.STONE, INSIDE_EDGE.above());
            h.assertBlockNotPresent(Blocks.STONE, new BlockPos(6, 2, 3));
            h.assertBlockNotPresent(Blocks.PISTON_HEAD, new BlockPos(3, 2, 6));
            h.assertBlockPresent(Blocks.STONE, new BlockPos(3, 4, 3));
            h.assertBlockPresent(Blocks.PISTON_HEAD, new BlockPos(2, 4, 3));
            drop(zone);
            h.succeed();
        });
    }

    /**
     * Water on the zone's edge, in a closed channel with one arm into the zone (west) and one onto the hull (south).
     * Neither arm has a drop in reach, so vanilla would spread both ways; only the hull arm stays dry.
     */
    @GameTest(template = ROOM, batch = ZONES)
    public static void zoneFluidsStopAtTheEdge(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        BlockPos source = INSIDE_EDGE.above();
        BlockPos intoZone = source.west();
        BlockPos ontoHull = source.south();
        for (BlockPos floor : new BlockPos[] {source, intoZone, ontoHull}) h.setBlock(floor.below(), Blocks.STONE);
        for (BlockPos wall : new BlockPos[] {source.north(), source.east(), intoZone.west(), intoZone.north(), intoZone.south(),
                ontoHull.south(), ontoHull.east()}) {
            h.setBlock(wall, Blocks.STONE);
        }
        h.setBlock(source, Blocks.WATER);
        h.runAfterDelay(20, () -> {
            h.assertTrue(h.getBlockState(intoZone).getFluidState().is(FluidTags.WATER), "water did not flow inside the zone");
            h.assertTrue(h.getBlockState(ontoHull).getFluidState().isEmpty(), "water flowed out of the zone onto the hull");
            drop(zone);
            h.succeed();
        });
    }

    @GameTest(template = ROOM, batch = ZONES)
    public static void zoneDispensersStopAtTheEdge(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        BlockPos atEdge = INSIDE_EDGE.above();
        BlockPos inside = new BlockPos(1, 2, 3);
        loadedDispenser(h, atEdge, Direction.EAST, new ItemStack(Items.SHULKER_BOX));
        loadedDispenser(h, inside, Direction.EAST, new ItemStack(Items.SHULKER_BOX));
        h.setBlock(atEdge.above(), Blocks.REDSTONE_BLOCK);
        h.setBlock(inside.above(), Blocks.REDSTONE_BLOCK);
        h.runAfterDelay(10, () -> {
            h.assertBlockNotPresent(Blocks.SHULKER_BOX, atEdge.east());
            h.assertBlockPresent(Blocks.SHULKER_BOX, inside.east());
            drop(zone);
            h.succeed();
        });
    }

    /** Poured against the outer face of an edge block, a bucket would fill the hull block beyond it. */
    @GameTest(template = ROOM, batch = ZONES)
    public static void zoneBucketCannotPourOverTheEdge(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        BlockPos edge = INSIDE_EDGE.above();
        BlockPos inner = new BlockPos(2, 2, 3);
        h.setBlock(edge, Blocks.STONE);
        h.setBlock(inner, Blocks.STONE);
        ServerPlayer player = player(h, false);
        h.assertFalse(player.mayUseItemAt(h.absolutePos(edge.east()), Direction.EAST, ItemStack.EMPTY), "mayUseItemAt let a non-builder use an item on the hull");
        h.assertTrue(player.mayUseItemAt(h.absolutePos(inner.east()), Direction.EAST, ItemStack.EMPTY), "mayUseItemAt refused a non-builder in the zone");
        // Standing east of each block, looking west and down at its east face.
        pour(h, player, edge.east());
        h.assertTrue(h.getBlockState(edge.east()).getFluidState().isEmpty(), "a bucket poured onto the hull over the zone's edge");
        pour(h, player, inner.east());
        h.assertTrue(h.getBlockState(inner.east()).getFluidState().is(Fluids.WATER), "a bucket could not be poured in the zone");
        drop(zone);
        h.succeed();
    }

    /** A bed with its foot on the zone's edge and its head on the hull is refused whole. */
    @GameTest(template = ROOM, batch = ZONES)
    public static void zoneBedCannotReachOverTheEdge(GameTestHelper h) {
        FreeBuildZone zone = zoneAround(h);
        BlockPos west = new BlockPos(1, 1, 3);
        h.setBlock(INSIDE_EDGE, Blocks.STONE);
        h.setBlock(west, Blocks.STONE);
        ServerPlayer player = player(h, false);
        Vec3 at = player.position();
        player.moveTo(at.x, at.y, at.z, -90, 0); // facing east: the head goes east of the foot
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RED_BED));
        click(h, player, INSIDE_EDGE, Direction.UP);
        h.assertBlockNotPresent(Blocks.RED_BED, INSIDE_EDGE.above());
        h.assertBlockNotPresent(Blocks.RED_BED, INSIDE_EDGE.above().east());
        click(h, player, west, Direction.UP);
        h.assertBlockPresent(Blocks.RED_BED, west.above());
        h.assertBlockPresent(Blocks.RED_BED, west.above().east());
        drop(zone);
        h.succeed();
    }

    // ---- Outside the ark nothing changes.

    @GameTest(template = ROOM)
    public static void nothingProtectedOutsideTheArk(GameTestHelper h) {
        h.setBlock(FLOOR, Blocks.DIRT);
        h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        ServerPlayer player = player(h, false);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 5, 2, 5);
        h.assertTrue(h.getLevel().mayInteract(player, h.absolutePos(FLOOR)), "mayInteract refused a player outside the ark");
        h.assertTrue(EventHooks.canEntityGrief(h.getLevel(), zombie), "a zombie may not grief outside the ark");
        h.assertTrue(h.getLevel().destroyBlock(h.absolutePos(new BlockPos(1, 1, 1)), true, zombie), "a zombie could not break a block outside the ark");
        Vec3 at = h.absoluteVec(Vec3.atCenterOf(ABOVE));
        h.getLevel().explode(null, at.x, at.y, at.z, 2.0F, Level.ExplosionInteraction.TNT);
        h.assertBlockNotPresent(Blocks.DIRT, FLOOR);
        h.succeed();
    }

    // ---- The builder list.

    @GameTest(template = ROOM)
    public static void builderCommandAddsAndRemoves(GameTestHelper h) {
        ServerPlayer player = player(h, false);
        command(h, "execute as " + player.getStringUUID() + " at @s run apoc_ark builder add @p");
        h.assertTrue(ArkBuilders.isBuilder(player), "/apoc_ark builder add did not add the player");
        CompoundTag saved = ArkBuilders.get(h.getLevel().getServer()).save(new CompoundTag(), h.getLevel().registryAccess());
        h.assertTrue(ArkBuilders.load(saved, h.getLevel().registryAccess()).contains(player.getUUID()), "the builder list did not survive a save");
        command(h, "execute as " + player.getStringUUID() + " at @s run apoc_ark builder remove @p");
        h.assertFalse(ArkBuilders.isBuilder(player), "/apoc_ark builder remove did not remove the player");
        h.succeed();
    }

    /** An extended sticky piston with its head, unpowered, so that it retracts. */
    private static void extendedStickyPiston(GameTestHelper h, BlockPos base, Direction facing) {
        h.setBlock(base.relative(facing), Blocks.PISTON_HEAD.defaultBlockState()
                .setValue(PistonHeadBlock.FACING, facing).setValue(PistonHeadBlock.TYPE, PistonType.STICKY));
        h.setBlock(base, Blocks.STICKY_PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, facing).setValue(PistonBaseBlock.EXTENDED, true));
    }

    private static void loadedDispenser(GameTestHelper h, BlockPos pos, Direction facing, ItemStack load) {
        h.setBlock(pos, Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, facing));
        ((DispenserBlockEntity) h.getBlockEntity(pos)).setItem(0, load);
    }

    /**
     * Has {@code player} pour a water bucket from inside block {@code standing}, looking west and steeply down, so that
     * it strikes the east face of the block west of it and the water goes where the player stands.
     */
    private static void pour(GameTestHelper h, ServerPlayer player, BlockPos standing) {
        Vec3 at = h.absoluteVec(Vec3.atBottomCenterOf(standing));
        player.moveTo(at.x, at.y, at.z, 90, 60);
        ItemStack water = new ItemStack(Items.WATER_BUCKET);
        player.setItemInHand(InteractionHand.MAIN_HAND, water);
        player.gameMode.useItem(player, h.getLevel(), water, InteractionHand.MAIN_HAND);
    }

    /** A free-build zone of radius 2 round the middle of the room, added to what the batch goes by. */
    private static FreeBuildZone zoneAround(GameTestHelper h) {
        BlockPos centre = h.absolutePos(new BlockPos(3, 0, 3));
        FreeBuildZone zone = new FreeBuildZone(h.getLevel().dimension(), centre.getX(), centre.getZ(), ZONE_RADIUS);
        ArkConfig.Rules rules = ArkConfig.rules();
        List<FreeBuildZone> zones = new ArrayList<>(rules.freeBuildZones());
        zones.add(zone);
        ArkConfig.override(new ArkConfig.Rules(rules.arkDimensions(), rules.protectBlocks(), List.copyOf(zones)));
        return zone;
    }

    private static void drop(FreeBuildZone zone) {
        ArkConfig.Rules rules = ArkConfig.rules();
        List<FreeBuildZone> zones = new ArrayList<>(rules.freeBuildZones());
        zones.remove(zone);
        ArkConfig.override(new ArkConfig.Rules(rules.arkDimensions(), rules.protectBlocks(), List.copyOf(zones)));
    }

    /** A left click on {@code pos}, as the server handles the start of breaking. */
    private static void punch(GameTestHelper h, ServerPlayer player, BlockPos pos) {
        player.gameMode.handleBlockBreakAction(h.absolutePos(pos), ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, Direction.UP,
                h.getLevel().getMaxBuildHeight(), 0);
    }

    /** A creative mock player standing in the room, its join teleport confirmed so that its clicks are handled. */
    private static ServerPlayer player(GameTestHelper h, boolean builder) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        for (int id = 1; id <= 3; id++) player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(id));
        player.setGameMode(GameType.CREATIVE);
        Vec3 at = h.absoluteVec(new Vec3(3.5, 2, 1.5));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        if (builder) ArkBuilders.get(h.getLevel().getServer()).add(player.getGameProfile());
        return player;
    }

    private static void unbuild(GameTestHelper h, ServerPlayer player) {
        ArkBuilders.get(h.getLevel().getServer()).remove(player.getUUID());
    }

    private static void lookDownAt(GameTestHelper h, ServerPlayer player, BlockPos floor) {
        Vec3 at = h.absoluteVec(Vec3.atBottomCenterOf(floor.above()));
        player.moveTo(at.x, at.y, at.z, 0, 90);
    }

    private static BlockHitResult onTop(GameTestHelper h, BlockPos pos) {
        BlockPos at = h.absolutePos(pos);
        return new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false);
    }

    /** A right click on {@code pos}'s {@code face}, sent as the client's packet. */
    private static void click(GameTestHelper h, ServerPlayer player, BlockPos pos, Direction face) {
        BlockPos at = h.absolutePos(pos);
        Vec3 hit = Vec3.atCenterOf(at).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5));
        player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, at, false), 0));
    }

    private static void command(GameTestHelper h, String command) {
        MinecraftServer server = h.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
    }
}
