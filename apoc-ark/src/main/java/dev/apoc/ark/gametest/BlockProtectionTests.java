package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.protect.ArkBuilders;
import dev.apoc.ark.protect.BlockProtection;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ark block protection, one kind of change at a time: a player placing, breaking and using blocks, an explosion, and
 * things that are not players changing blocks. There is no ark dimension yet, so batch {@value #ARK} makes the
 * overworld (where GameTests run) the ark. Each refusal is paired with the same change by a builder, or outside the
 * ark, going through, so that a refusal cannot pass by the action never happening.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class BlockProtectionTests {
    private static final String ROOM = "gametest/room";
    static final String ARK = "apoc_ark.protection.ark";
    private static final BlockPos FLOOR = new BlockPos(3, 1, 3);
    private static final BlockPos ABOVE = FLOOR.above();

    private BlockProtectionTests() {}

    @BeforeBatch(batch = ARK)
    public static void overworldIsTheArk(ServerLevel level) {
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.OVERWORLD), true));
    }

    @AfterBatch(batch = ARK)
    public static void afterArk(ServerLevel level) {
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
