package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.downed.Carry;
import dev.apoc.medical.downed.Downed;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Carrying one down on the shoulder ({@link Carry}; design doc: companions, 背人): picked up with the use key sneaking,
 * by those who may get them up; put down beside the carrier; laid on a surgery bed; the carrier slowed, no sprint, jump
 * or ladder, one hand; dropped when he goes down or leaves; put down once up again; a downed player carried, his clock
 * running. Sheep stand in for companions ({@code #apoc_medical:gametest/has_body}).
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class CarryGameTests {
    private static final String EMPTY = "gametest/empty";

    private CarryGameTests() {}

    /** A sheep down (held too if {@code held}), at {@code x, z} of the test, facing south. */
    private static Sheep down(GameTestHelper h, double x, double z, boolean held) {
        Sheep sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(x, 1, z));
        if (held) sheep.addTag(TestEvents.HELD);
        hurt(sheep, sheep.damageSources().magic(), 30);
        if (held) Bodies.of(sheep).setDownedTicks(1);
        return sheep;
    }

    /** {@code player} sneaks and holds the use key on {@code target} once, as a client sends it. */
    private static void sneakUse(ServerPlayer player, net.minecraft.world.entity.Entity target) {
        player.setShiftKeyDown(true);
        player.interactOn(target, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
    }

    private static void tick(ServerPlayer player) {
        player.tickCount++;
        player.doTick();
    }

    /**
     * Sneaking with the use key on one held picks it up: it rides him, small, on his left shoulder (its feet at seven tenths
     * of his height, to his left); a second sneaking use on it does not put it down. Put down, it lies beside him on the
     * ground at its own size, still held. Picked up again and laid on a surgery bed, it lies there, still held (the bed alone
     * brings no one round), and he carries nobody.
     */
    @GameTest(template = EMPTY)
    public static void pickedUpPutDownAndLaidOnABed(GameTestHelper h) {
        SurgeryGameTests.bed(h);
        Sheep sheep = down(h, 2.5, 2.5, true);
        ServerPlayer player = survivor(h);
        h.runAtTickTime(4, () -> {
            h.assertTrue(MedicalApi.get().isHeld(sheep), "not held");
            sneakUse(player, sheep);
            h.assertTrue(sheep.getVehicle() == player && Carry.carried(player) == sheep && Carry.carrier(sheep) == player, "not picked up");
            sneakUse(player, sheep);
            h.assertTrue(sheep.getVehicle() == player, "a second sneaking use put it down");
        });
        h.runAtTickTime(6, () -> {
            h.assertTrue(sheep.getBbHeight() == Carry.CARRIED.height() && sheep.getBbWidth() == Carry.CARRIED.width(), "not small on him: " + sheep.getBbWidth() + " x " + sheep.getBbHeight());
            Vec3 left = new Vec3(1, 0, 0);
            Vec3 expected = player.position().add(left.scale(Carry.SIDE)).add(0, player.getBbHeight() * Carry.SHOULDER, 0);
            h.assertTrue(sheep.position().distanceTo(expected) < 0.05, "not on his left shoulder: " + sheep.position() + ", " + expected);
            h.assertTrue(Carry.putDown(player), "could not put it down");
            h.assertTrue(!sheep.isPassenger() && Carry.carried(player) == null, "still carried");
            h.assertTrue(Math.abs(sheep.getY() - player.getY()) < 0.01 && sheep.distanceTo(player) < 1.3, "not put down beside him: " + sheep.position() + ", he " + player.position());
            h.assertTrue(MedicalApi.get().isHeld(sheep), "put down, it is not held");
        });
        h.runAtTickTime(8, () -> {
            h.assertTrue(sheep.getBbHeight() > Carry.CARRIED.height(), "put down, it is still small");
            sneakUse(player, sheep);
            h.assertTrue(sheep.getVehicle() == player, "not picked up again");
            h.assertTrue(Carry.lay(player, h.absolutePos(new BlockPos(0, 1, 0))), "could not lay it on the bed");
            h.assertTrue(MedicalApi.get().onSurgeryBed(sheep) && Carry.carried(player) == null, "not on the bed");
        });
        h.runAtTickTime(30, () -> {
            h.assertTrue(MedicalApi.get().isHeld(sheep) && MedicalApi.get().onSurgeryBed(sheep), "on the bed a while, it is no longer held there");
            sheep.stopRiding();
            sheep.discard();
            leave(player);
            h.succeed();
        });
    }

    /**
     * Crouched under fire, something in hand (a stick stands in for a gun), the use key held on one down helps them up as
     * ever, in the rescue time: never picked up. Sneaking empty-handed, the use key on one down picks them up.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void crouchedWithSomethingInHandHelpsUpEmptyHandedPicksUp(GameTestHelper h) {
        Sheep down = down(h, 2.5, 2.5, false), other = down(h, 0.5, 2.5, false);
        ServerPlayer player = survivor(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        boolean[] carried = {false};
        long[] upAt = {-1};
        h.onEachTick(() -> {
            if (down.isPassenger()) carried[0] = true;
            if (upAt[0] < 0 && Downed.is(down)) {
                if (h.getTick() % 4 == 0) {
                    player.setShiftKeyDown(true);
                    player.interactOn(down, InteractionHand.MAIN_HAND);
                }
            } else if (upAt[0] < 0) {
                upAt[0] = h.getTick();
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(upAt[0] >= 0, "crouched with a stick in hand, he has not got it up yet");
            h.assertFalse(carried[0], "crouched with a stick in hand, he picked it up");
            h.assertTrue(upAt[0] <= MedicalConfig.rescueTicks() + 20, "crouched, getting it up took " + upAt[0] + " ticks");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            sneakUse(player, other);
            h.assertTrue(other.getVehicle() == player, "sneaking empty-handed, he did not pick it up");
            Carry.putDown(player);
            down.discard();
            other.discard();
            leave(player);
        });
    }

    /**
     * One held laid on a surgery bed is saved with the bed's seat (vanilla saves riders with their mount): the seat's save
     * holds her, and read back she rides it, still held. A seat read back with nobody on it goes on its first tick.
     */
    @GameTest(template = EMPTY)
    public static void oneOnABedIsSavedWithTheBed(GameTestHelper h) {
        SurgeryGameTests.bed(h);
        Sheep sheep = down(h, 2.5, 2.5, true);
        ServerPlayer player = survivor(h);
        h.runAtTickTime(4, () -> {
            sneakUse(player, sheep);
            h.assertTrue(Carry.lay(player, h.absolutePos(new BlockPos(0, 1, 0))), "could not lay it on the bed");
            net.minecraft.world.entity.Entity seat = sheep.getVehicle();
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            h.assertTrue(seat != null && seat.save(tag), "the bed's seat is not saved");
            net.minecraft.world.entity.Entity loaded = EntityType.loadEntityRecursive(tag, h.getLevel(), e -> e);
            h.assertTrue(loaded instanceof dev.apoc.medical.drug.SurgeryBedSeat && loaded.getFirstPassenger() instanceof Sheep read
                    && Bodies.peek(read) != null && Bodies.peek(read).held(), "read back, she is not on the bed held: " + loaded + " " + (loaded == null ? null : loaded.getPassengers()));
            dev.apoc.medical.drug.SurgeryBedSeat empty = new dev.apoc.medical.drug.SurgeryBedSeat(dev.apoc.medical.drug.MedicalItems.SURGERY_BED_SEAT.get(), h.getLevel());
            BlockPos head = h.absolutePos(new BlockPos(0, 1, 1));
            empty.moveTo(head.getX() + 0.5, head.getY() + 0.6875, head.getZ() + 0.5);
            empty.tick();
            h.assertTrue(empty.isRemoved(), "an empty seat read back stays");
            sheep.stopRiding();
            sheep.discard();
            leave(player);
            h.succeed();
        });
    }

    /**
     * Sitting down in what carries the downed (the ferry's seat; a minecart in these tests), he keeps whom he carries on his
     * shoulder (and so extracts with them); getting into a boat, he drops them.
     */
    @GameTest(template = EMPTY)
    public static void sittingInWhatCarriesTheDownedKeepsWhomHeCarries(GameTestHelper h) {
        Sheep sheep = down(h, 2.5, 2.5, true);
        ServerPlayer player = survivor(h);
        net.minecraft.world.entity.vehicle.AbstractMinecart cart = h.spawn(EntityType.MINECART, new Vec3(1.5, 1, 1.5));
        net.minecraft.world.entity.vehicle.Boat boat = h.spawn(EntityType.BOAT, new Vec3(0.5, 1, 0.5));
        h.runAtTickTime(4, () -> {
            sneakUse(player, sheep);
            h.assertTrue(player.startRiding(cart, true), "he could not sit in the cart");
            h.assertTrue(sheep.getVehicle() == player, "sitting in what carries the downed, he dropped it");
            player.stopRiding();
            h.assertTrue(player.startRiding(boat, true), "he could not get into the boat");
            h.assertFalse(sheep.isPassenger(), "getting into a boat, he still carries it");
            player.stopRiding();
            cart.discard();
            boat.discard();
            sheep.discard();
            leave(player);
            h.succeed();
        });
    }

    /**
     * One carried who gets off by himself (a downed player sneaking off): the carrier's own client is told he carries nobody
     * now (vanilla tells only those who watch him).
     */
    @GameTest(template = EMPTY)
    public static void theCarrierIsToldWhenOneGetsOffByHimself(GameTestHelper h) {
        ServerPlayer carrier = survivor(h), downed = survivor(h);
        io.netty.channel.embedded.EmbeddedChannel channel = (io.netty.channel.embedded.EmbeddedChannel) carrier.connection.getConnection().channel();
        h.runAtTickTime(3, () -> {
            downed.moveTo(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
            Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
            sneakUse(carrier, downed);
            h.assertTrue(downed.getVehicle() == carrier, "not carried");
        });
        h.runAtTickTime(6, () -> {
            while (channel.readOutbound() != null) {}
            downed.stopRiding();
        });
        h.runAtTickTime(9, () -> {
            boolean told = false;
            for (Object m; (m = channel.readOutbound()) != null;) {
                if (m instanceof net.minecraft.network.protocol.game.ClientboundSetPassengersPacket p && p.getVehicle() == carrier.getId() && p.getPassengers().length == 0) told = true;
            }
            h.assertTrue(told, "the carrier was not told he carries nobody");
            leave(carrier);
            leave(downed);
            h.succeed();
        });
    }

    /** Carried, one takes no harm from the wall at the carrier's shoulder nor from the carrier himself; put down, it does. */
    @GameTest(template = EMPTY)
    public static void carriedTakesNoWallNorCarrierHarm(GameTestHelper h) {
        Sheep sheep = down(h, 2.5, 2.5, false);
        ServerPlayer player = survivor(h);
        h.runAtTickTime(3, () -> {
            sneakUse(player, sheep);
            h.assertFalse(hurt(sheep, sheep.damageSources().inWall(), 1), "carried, the wall hurt it");
            h.assertFalse(hurt(sheep, sheep.damageSources().playerAttack(player), 1), "carried, its carrier hurt it");
            Carry.putDown(player);
            h.assertTrue(hurt(sheep, sheep.damageSources().inWall(), 1), "put down, a wall does not hurt it");
            sheep.discard();
            leave(player);
            h.succeed();
        });
    }

    /**
     * A downed player is laid on a surgery bed: he lies on it (rides its seat, not crawling), and stays there as he ticks.
     */
    @GameTest(template = EMPTY)
    public static void aDownedPlayerIsLaidOnABed(GameTestHelper h) {
        SurgeryGameTests.bed(h);
        ServerPlayer carrier = survivor(h), downed = survivor(h);
        h.runAtTickTime(3, () -> {
            downed.moveTo(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
            Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
            sneakUse(carrier, downed);
            h.assertTrue(downed.getVehicle() == carrier, "not carried");
            h.assertTrue(Carry.lay(carrier, h.absolutePos(new BlockPos(0, 1, 0))), "could not lay him on the bed");
            h.assertTrue(dev.apoc.medical.drug.Lying.is(downed) && Downed.is(downed), "not lying on the bed, down: " + downed.getVehicle());
        });
        h.runAtTickTime(8, () -> {
            for (int i = 0; i < 3; i++) {
                tick(downed);
                tick(carrier);
            }
            h.assertTrue(dev.apoc.medical.drug.Lying.is(downed) && !Downed.crawls(downed), "he was put off the bed, or crawls on it: " + downed.getVehicle());
            downed.stopRiding();
            leave(carrier);
            leave(downed);
            h.succeed();
        });
    }

    /**
     * Carrying, he walks at {@code carrySpeed} of his pace, cannot jump, stops sprinting, and does not climb the ladder he
     * stands in; put down, all as it was.
     */
    @GameTest(template = EMPTY)
    public static void carryingSlowsAndKeepsFromSprintJumpAndLadders(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 0), Blocks.STONE);
        h.setBlock(new BlockPos(1, 1, 1), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
        Sheep sheep = down(h, 2.5, 2.5, false);
        ServerPlayer player = survivor(h);
        double[] pace = new double[2];
        h.runAtTickTime(3, () -> {
            pace[0] = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
            pace[1] = player.getAttributeValue(Attributes.JUMP_STRENGTH);
            h.assertTrue(player.onClimbable(), "not on the ladder before");
            sneakUse(player, sheep);
            h.assertTrue(Carry.carried(player) == sheep, "not picked up");
        });
        h.runAtTickTime(5, () -> {
            double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED), share = MedicalConfig.value(MedicalConfig.CARRY_SPEED);
            h.assertTrue(Math.abs(speed - pace[0] * share) < 1e-6 && share < 1, "carrying, his pace is " + speed + " of " + pace[0]);
            h.assertTrue(player.getAttributeValue(Attributes.JUMP_STRENGTH) == 0, "carrying, he can jump");
            h.assertFalse(player.onClimbable(), "carrying, he climbs the ladder");
            player.setSprinting(true);
            tick(player);
            h.assertFalse(player.isSprinting(), "carrying, he sprints");
            h.assertTrue(Carry.putDown(player), "could not put it down");
        });
        h.runAtTickTime(7, () -> {
            h.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == pace[0] && player.getAttributeValue(Attributes.JUMP_STRENGTH) == pace[1],
                    "put down, he is still slowed");
            h.assertTrue(player.onClimbable(), "put down, he does not climb");
            player.setSprinting(true);
            tick(player);
            h.assertTrue(player.isSprinting(), "put down, he cannot sprint");
            sheep.discard();
            leave(player);
            h.succeed();
        });
    }

    /**
     * Carrying, he has one hand: a bow is not drawn, nothing in his off hand is used; a pistol-like one-handed thing (a
     * stick) is his to use. Put down, the bow draws.
     */
    @GameTest(template = EMPTY)
    public static void carryingHeHasOneHand(GameTestHelper h) {
        Sheep sheep = down(h, 2.5, 2.5, false);
        ServerPlayer player = survivor(h);
        h.runAtTickTime(3, () -> {
            sneakUse(player, sheep);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
            player.getInventory().add(new ItemStack(Items.ARROW, 8));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SNOWBALL));
            player.startUsingItem(InteractionHand.MAIN_HAND);
            h.assertFalse(player.isUsingItem(), "carrying, he draws a bow");
            h.assertTrue(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, InteractionHand.OFF_HAND)).isCanceled(), "carrying, he uses his off hand");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            h.assertFalse(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND)).isCanceled(), "carrying, his main hand is refused");
            Carry.putDown(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
            player.startUsingItem(InteractionHand.MAIN_HAND);
            h.assertTrue(player.isUsingItem(), "put down, he cannot draw a bow");
            player.stopUsingItem();
            sheep.discard();
            leave(player);
            h.succeed();
        });
    }

    /** The carrier going down drops whom he carries where he is; so does his leaving. */
    @GameTest(template = EMPTY)
    public static void aCarrierDownOrGoneDropsWhomHeCarries(GameTestHelper h) {
        Sheep sheep = down(h, 2.5, 2.5, true), other = down(h, 0.5, 2.5, true);
        ServerPlayer player = survivor(h), second = survivor(h);
        h.runAtTickTime(4, () -> {
            sneakUse(player, sheep);
            sneakUse(second, other);
            h.assertTrue(sheep.getVehicle() == player && other.getVehicle() == second, "not picked up");
            Downed.enter(player, Bodies.of(player), player.damageSources().generic());
            h.assertTrue(Downed.is(player), "he did not go down");
            h.assertTrue(!sheep.isPassenger() && sheep.distanceTo(player) < 1.5, "down, he still carries it: " + sheep.position());
            leave(second);
            h.assertTrue(!other.isPassenger(), "gone, he still carries it");
            h.assertTrue(MedicalApi.get().isHeld(sheep) && MedicalApi.get().isHeld(other), "dropped, they are not held");
            sheep.discard();
            other.discard();
            leave(player);
            h.succeed();
        });
    }

    /** One carried who is got up again (here by the command's revive) is put down at once, standing. */
    @GameTest(template = EMPTY)
    public static void oneUpAgainIsPutDown(GameTestHelper h) {
        Sheep sheep = down(h, 2.5, 2.5, false);
        ServerPlayer player = survivor(h);
        h.runAtTickTime(3, () -> {
            sneakUse(player, sheep);
            h.assertTrue(sheep.getVehicle() == player, "not picked up");
            Downed.revive(sheep, null);
        });
        h.runAtTickTime(5, () -> {
            h.assertTrue(!sheep.isPassenger() && Carry.carried(player) == null, "up again, it is still carried");
            sheep.discard();
            leave(player);
            h.succeed();
        });
    }

    /**
     * Who may pick up is who may get up: under the squad rule a stranger may not pick up a companion of another's squad, and
     * her owner may; nobody picks up one who is not down; one down himself picks up nobody.
     */
    @GameTest(template = EMPTY)
    public static void onlyThoseWhoMayGetThemUpPickThemUp(GameTestHelper h) {
        Sheep sheep = down(h, 2.5, 2.5, true);
        Sheep up = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(0.5, 1, 2.5));
        ServerPlayer owner = survivor(h), stranger = survivor(h), downed = survivor(h);
        h.runAtTickTime(4, () -> {
            Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
            try {
                TestCompanions.own(sheep, owner.getUUID());
                MedicalConfig.with(MedicalConfig.RESCUE_SQUAD_ONLY, true, () -> {
                    sneakUse(stranger, sheep);
                    h.assertFalse(sheep.isPassenger(), "a stranger picked up another's companion under the squad rule");
                    sneakUse(owner, sheep);
                    h.assertTrue(sheep.getVehicle() == owner, "her owner could not pick her up under the squad rule");
                    Carry.putDown(owner);
                });
            } finally {
                TestCompanions.own(sheep, null);
            }
            sneakUse(owner, up);
            h.assertFalse(up.isPassenger(), "one not down was picked up");
            h.assertFalse(Carry.pickUp(downed, sheep), "one down picked someone up");
            sheep.discard();
            up.discard();
            leave(owner);
            leave(stranger);
            leave(downed);
            h.succeed();
        });
    }

    /**
     * A downed player carried: he rides on the carrier's shoulder and does not crawl; his downed clock keeps running.
     * Put down, he crawls again.
     */
    @GameTest(template = EMPTY)
    public static void aDownedPlayerIsCarriedAndHisClockRuns(GameTestHelper h) {
        ServerPlayer carrier = survivor(h), downed = survivor(h);
        int[] clock = {0};
        h.runAtTickTime(3, () -> {
            downed.moveTo(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
            Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
            h.assertTrue(Downed.crawls(downed), "down, he does not crawl");
            sneakUse(carrier, downed);
            h.assertTrue(downed.getVehicle() == carrier && Downed.carried(downed) && !Downed.crawls(downed), "not carried: " + downed.getVehicle());
            clock[0] = Bodies.of(downed).downedTicks();
        });
        h.runAtTickTime(23, () -> {
            int now = Bodies.of(downed).downedTicks();
            h.assertTrue(now <= clock[0] - 18, "carried, his clock stood still: " + clock[0] + " then " + now);
            h.assertTrue(Carry.putDown(carrier) && !downed.isPassenger() && Downed.crawls(downed), "put down, he does not crawl");
            leave(carrier);
            leave(downed);
            h.succeed();
        });
    }
}
