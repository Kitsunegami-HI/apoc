package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.downed.Downed;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The downed whitelist, hook by hook (design doc, core guardrails: downed actions): each kind of action is refused while
 * downed and let through when whitelisted. The whitelist entries come from GameTest-only data:
 * {@code #apoc_medical:gametest/*} tags (spyglass, oak trapdoor, cow), which the {@code #apoc:*} whitelist tags take in
 * as optional entries, and {@code data/apoc_medical/apoc_medical/downed_actions/gametest/}.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class DownedGameTests {
    private static final String EMPTY = "gametest/empty";

    /** A downed survivor. */
    private static ServerPlayer downed(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Downed.enter(player, body, player.damageSources().generic());
        Bodies.apply(player, body);
        return player;
    }

    /** Right-clicking a block: only whitelisted blocks; a player who is up is not held back. */
    @GameTest(template = EMPTY)
    public static void rightClickBlock(GameTestHelper h) {
        BlockPos trapdoor = new BlockPos(0, 1, 0), gate = new BlockPos(2, 1, 0), gateForUp = new BlockPos(2, 1, 2);
        h.setBlock(trapdoor, Blocks.OAK_TRAPDOOR);
        h.setBlock(gate, Blocks.OAK_FENCE_GATE);
        h.setBlock(gateForUp, Blocks.OAK_FENCE_GATE);
        ServerPlayer player = downed(h);
        use(h, player, trapdoor);
        use(h, player, gate);
        h.assertBlockProperty(trapdoor, BlockStateProperties.OPEN, true);
        h.assertBlockProperty(gate, BlockStateProperties.OPEN, false);
        ServerPlayer up = survivor(h);
        use(h, up, gateForUp);
        h.assertBlockProperty(gateForUp, BlockStateProperties.OPEN, true);
        leave(player);
        leave(up);
        h.succeed();
    }

    /**
     * A whitelisted block still works on what is in the hand, so it is refused unless the hand is empty or holds a
     * whitelisted item: no bucket into a whitelisted cauldron, no opening a whitelisted trapdoor with bread in hand.
     */
    @GameTest(template = EMPTY)
    public static void whitelistedBlockWithItemInHand(GameTestHelper h) {
        BlockPos cauldron = new BlockPos(0, 1, 0), trapdoor = new BlockPos(2, 1, 0);
        h.setBlock(cauldron, Blocks.CAULDRON);
        h.setBlock(trapdoor, Blocks.OAK_TRAPDOOR);
        ServerPlayer player = downed(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        use(h, player, cauldron);
        h.assertBlockPresent(Blocks.CAULDRON, cauldron);
        h.assertTrue(player.getMainHandItem().is(Items.WATER_BUCKET), "a downed player emptied a bucket into a whitelisted cauldron");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        use(h, player, trapdoor);
        h.assertBlockProperty(trapdoor, BlockStateProperties.OPEN, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        use(h, player, trapdoor);
        h.assertBlockProperty(trapdoor, BlockStateProperties.OPEN, true);
        leave(player);
        h.succeed();
    }

    /**
     * Crawling: the forced crawling pose (a one-block-tall body), no jumping, any sprint stopped; the walking speed is left
     * to the pose (the client slows a crawling player itself). All of it is let go on getting up, and on dying.
     */
    @GameTest(template = EMPTY)
    public static void downedCrawl(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        double walking = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        Downed.enter(player, Bodies.of(player), player.damageSources().generic());
        h.assertTrue(player.getPose() == Pose.SWIMMING && player.getForcedPose() == Pose.SWIMMING, "a downed player is not lying down: " + player.getPose());
        h.assertTrue(player.getBbHeight() < 1, "a crawling player is " + player.getBbHeight() + " tall");
        h.assertTrue(player.getAttributeValue(Attributes.JUMP_STRENGTH) == 0, "a downed player can still jump: " + player.getAttributeValue(Attributes.JUMP_STRENGTH));
        h.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == walking, "the walking speed was changed on top of the crawl");
        player.setSprinting(true);
        ServerPlayer dying = survivor(h);
        Downed.enter(dying, Bodies.of(dying), dying.damageSources().generic());
        h.runAfterDelay(1, () -> {
            h.assertFalse(player.isSprinting(), "a downed player kept sprinting");
            h.assertTrue(player.getPose() == Pose.SWIMMING, "the crawl did not last the tick: " + player.getPose());
            Downed.revive(player, null);
            h.assertTrue(player.getForcedPose() == null && player.getPose() == Pose.STANDING, "a revived player is still lying down: " + player.getPose());
            h.assertTrue(player.getAttributeValue(Attributes.JUMP_STRENGTH) > 0, "a revived player still cannot jump");
            dying.kill();
            h.assertTrue(dying.getForcedPose() == null, "a dead player is still held lying down");
            leave(player);
            leave(dying);
            h.succeed();
        });
    }

    /** Using an item in the air: only whitelisted items. */
    @GameTest(template = EMPTY)
    public static void rightClickItem(GameTestHelper h) {
        ServerPlayer player = downed(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        player.gameMode.useItem(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
        h.assertFalse(player.isUsingItem(), "a downed player started eating");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SPYGLASS));
        player.gameMode.useItem(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
        h.assertTrue(player.isUsingItem(), "a downed player could not use a whitelisted spyglass");
        leave(player);
        h.succeed();
    }

    /** Starting to use an item, however it was started: only whitelisted items. */
    @GameTest(template = EMPTY)
    public static void startUsingItem(GameTestHelper h) {
        ServerPlayer player = downed(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        player.startUsingItem(InteractionHand.MAIN_HAND);
        h.assertFalse(player.isUsingItem(), "a downed player started eating");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SPYGLASS));
        player.startUsingItem(InteractionHand.MAIN_HAND);
        h.assertTrue(player.isUsingItem(), "a downed player could not raise a whitelisted spyglass");
        leave(player);
        h.succeed();
    }

    /** Going down drops what the player was using. */
    @GameTest(template = EMPTY)
    public static void goingDownStopsUsing(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
        player.startUsingItem(InteractionHand.MAIN_HAND);
        h.assertTrue(player.isUsingItem(), "the player could not start eating");
        Downed.enter(player, Bodies.of(player), player.damageSources().generic());
        h.assertFalse(player.isUsingItem(), "going down did not stop the eating");
        leave(player);
        h.succeed();
    }

    /** Right-clicking an entity: only whitelisted entity types, both kinds of entity interaction. */
    @GameTest(template = EMPTY)
    public static void interactEntity(GameTestHelper h) {
        Cow cow = h.spawn(EntityType.COW, 0, 1, 2);
        MushroomCow mooshroom = h.spawn(EntityType.MOOSHROOM, 2, 1, 2);
        ArmorStand stand = h.spawn(EntityType.ARMOR_STAND, 1, 1, 0);
        ServerPlayer player = downed(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
        player.interactOn(mooshroom, InteractionHand.MAIN_HAND);
        h.assertTrue(player.getMainHandItem().is(Items.BUCKET), "a downed player milked a mooshroom");
        player.interactOn(cow, InteractionHand.MAIN_HAND);
        h.assertTrue(player.getMainHandItem().is(Items.MILK_BUCKET), "a downed player could not milk a whitelisted cow");
        h.assertTrue(CommonHooks.onInteractEntityAt(player, stand, stand.position(), InteractionHand.MAIN_HAND) != null,
                "a downed player's click at an armor stand went through");
        h.assertTrue(CommonHooks.onInteractEntityAt(player, cow, cow.position(), InteractionHand.MAIN_HAND) == null,
                "a downed player's click at a whitelisted cow was refused");
        leave(player);
        h.succeed();
    }

    /** Attacking: never while downed. */
    @GameTest(template = EMPTY)
    public static void attackRefused(GameTestHelper h) {
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 1, 1, 2);
        ServerPlayer player = downed(h);
        player.attack(zombie);
        h.assertTrue(zombie.getHealth() == zombie.getMaxHealth(), "a downed player hurt a zombie");
        ServerPlayer up = survivor(h);
        up.attack(zombie);
        h.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "a player who is up could not hurt the zombie");
        leave(player);
        leave(up);
        h.succeed();
    }

    /** Hitting and breaking blocks: never while downed (hit in creative, where a hit breaks the block at once). */
    @GameTest(template = EMPTY)
    public static void hitAndBreakRefused(GameTestHelper h) {
        BlockPos hit = new BlockPos(0, 1, 0), broken = new BlockPos(2, 1, 0), hitWhileUp = new BlockPos(2, 1, 2);
        h.setBlock(hit, Blocks.STONE);
        h.setBlock(broken, Blocks.STONE);
        h.setBlock(hitWhileUp, Blocks.STONE);
        ServerPlayer player = downed(h);
        player.setGameMode(GameType.CREATIVE);
        player.gameMode.handleBlockBreakAction(h.absolutePos(hit), ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                Direction.UP, h.getLevel().getMaxBuildHeight(), 0);
        h.assertBlockPresent(Blocks.STONE, hit);
        player.setGameMode(GameType.SURVIVAL);
        player.gameMode.destroyBlock(h.absolutePos(broken));
        h.assertBlockPresent(Blocks.STONE, broken);
        ServerPlayer up = survivor(h);
        up.setGameMode(GameType.CREATIVE);
        up.gameMode.handleBlockBreakAction(h.absolutePos(hitWhileUp), ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                Direction.UP, h.getLevel().getMaxBuildHeight(), 0);
        h.assertBlockNotPresent(Blocks.STONE, hitWhileUp);
        leave(player);
        leave(up);
        h.succeed();
    }

    /** Placing blocks: never while downed. */
    @GameTest(template = EMPTY)
    public static void placeRefused(GameTestHelper h) {
        BlockPos floor = new BlockPos(0, 0, 0), above = floor.above();
        h.setBlock(floor, Blocks.STONE);
        ServerPlayer player = downed(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_PLANKS));
        BlockHitResult top = new BlockHitResult(Vec3.atCenterOf(h.absolutePos(floor)).add(0, 0.5, 0), Direction.UP, h.absolutePos(floor), false);
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, top));
        h.assertBlockNotPresent(Blocks.OAK_PLANKS, above);
        h.assertTrue(player.getMainHandItem().getCount() == 1, "the refused placement used up the planks");
        leave(player);
        h.succeed();
    }

    /** Swapping hands: never while downed, through the same packet handler a client's F key reaches. */
    @GameTest(template = EMPTY)
    public static void swapHandsRefused(GameTestHelper h) {
        ServerPlayer player = downed(h);
        ServerPlayer up = survivor(h);
        for (ServerPlayer p : new ServerPlayer[] {player, up}) {
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SPYGLASS));
            p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                    BlockPos.ZERO, Direction.DOWN));
        }
        h.assertTrue(player.getMainHandItem().is(Items.BREAD), "a downed player swapped hands");
        h.assertTrue(up.getMainHandItem().is(Items.SPYGLASS), "a player who is up could not swap hands");
        leave(player);
        leave(up);
        h.succeed();
    }

    /** Dropping items: allowed while downed. */
    @GameTest(template = EMPTY)
    public static void dropAllowed(GameTestHelper h) {
        ServerPlayer player = downed(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 2));
        player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ITEM,
                BlockPos.ZERO, Direction.DOWN));
        h.assertTrue(player.getMainHandItem().getCount() == 1, "a downed player could not drop an item");
        leave(player);
        h.succeed();
    }

    /** Containers: an open one shuts as the player goes down, and one opened while downed shuts at once. */
    @GameTest(template = EMPTY)
    public static void containersShut(GameTestHelper h) {
        MenuProvider chest = new SimpleMenuProvider((id, inventory, p) -> ChestMenu.threeRows(id, inventory), Component.literal("chest"));
        ServerPlayer player = survivor(h);
        player.openMenu(chest);
        h.assertTrue(player.containerMenu != player.inventoryMenu, "the chest did not open");
        Downed.enter(player, Bodies.of(player), player.damageSources().generic());
        h.assertTrue(player.containerMenu == player.inventoryMenu, "going down did not shut the chest");
        player.openMenu(chest);
        h.assertTrue(player.containerMenu == player.inventoryMenu, "a downed player kept a chest open");
        leave(player);
        h.succeed();
    }

    /**
     * A mod's own action: refused with a reason unless its id is in the downed_actions data; out cold (head at zero),
     * refused even then.
     */
    @GameTest(template = EMPTY)
    public static void modActions(GameTestHelper h) {
        ResourceLocation listed = ApocMedical.id("gametest/allowed"), unlisted = ApocMedical.id("gametest/unlisted");
        // Listed in a file whose condition needs apoc-raid, which this test server does not load.
        ResourceLocation raidOnly = ResourceLocation.fromNamespaceAndPath("apoc_raid", "fire_signal");
        ServerPlayer player = downed(h);
        h.assertTrue(PlayerActionEvent.allowed(player, listed), "a whitelisted action was refused");
        PlayerActionEvent refused = PlayerActionEvent.check(player, unlisted);
        h.assertTrue(refused.isCanceled(), "an action off the whitelist went through");
        h.assertTrue(refused.reason() != null, "the refusal came without a reason");
        h.assertFalse(PlayerActionEvent.allowed(player, raidOnly), "an action whitelisted for a missing mod went through");
        ServerPlayer out = survivor(h);
        Body body = Bodies.of(out);
        Downed.enter(out, body, out.damageSources().generic(), true);
        Bodies.apply(out, body);
        h.assertTrue(Downed.out(out), "the player was not knocked out");
        h.assertFalse(PlayerActionEvent.allowed(out, listed), "a player out cold was allowed a whitelisted action");
        ServerPlayer up = survivor(h);
        h.assertTrue(PlayerActionEvent.allowed(up, unlisted), "a player who is up was refused an action");
        leave(player);
        leave(out);
        leave(up);
        h.succeed();
    }

    /**
     * The lib's word on who is down and who is out cold (1.25.0): one up is neither; one down on the chest is down, not out
     * cold; one knocked out (the head at zero) is both; one blacked out a while is out cold, not down.
     */
    @GameTest(template = EMPTY)
    public static void theLibTellsDownFromOutCold(GameTestHelper h) {
        MedicalApi api = MedicalApi.get();
        ServerPlayer up = survivor(h), down = downed(h), out = survivor(h), fainted = survivor(h);
        Body knocked = Bodies.of(out);
        Downed.enter(out, knocked, out.damageSources().generic(), true);
        Bodies.apply(out, knocked);
        Downed.faint(fainted, Bodies.of(fainted), 200);
        try {
            h.assertFalse(api.isDowned(up) || api.isOut(up), "one who is up is down or out cold");
            h.assertTrue(api.isDowned(down) && !api.isOut(down), "one down on the chest: down " + api.isDowned(down) + ", out cold " + api.isOut(down));
            h.assertTrue(api.isDowned(out) && api.isOut(out), "one knocked out: down " + api.isDowned(out) + ", out cold " + api.isOut(out));
            h.assertTrue(!api.isDowned(fainted) && api.isOut(fainted), "one blacked out: down " + api.isDowned(fainted) + ", out cold " + api.isOut(fainted));
        } finally {
            for (ServerPlayer p : new ServerPlayer[] {up, down, out, fainted}) leave(p);
        }
        h.succeed();
    }

    private static void use(GameTestHelper h, ServerPlayer player, BlockPos pos) {
        BlockPos at = h.absolutePos(pos);
        player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    }
}
