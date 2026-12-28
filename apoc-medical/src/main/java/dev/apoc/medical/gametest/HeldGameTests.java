package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.SurgeryBedSeat;
import dev.apoc.medical.drug.Treatments;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Held instead of dead (lib 1.27.0; design doc: companions, 倒下、待救和复活): one whose death someone calls off
 * ({@code DownedEvent.Dying} cancelled, as apoc-companion does for a hired companion) lies where it is, down, out of every
 * clock and past harm; a hand does not get it up, a surgery kit does (in the kit's time, a charge spent), held on it by a
 * player or by one who is not (lib 1.29.0), but only while it lies on a surgery bed (lib 1.31.0: off a bed the kit does
 * nothing, and the bed alone does nothing either); released, it is up, heavily hurt, with no lethal wound. Sheep stand in for companions (the GameTests' own
 * {@code #apoc_medical:gametest/has_body}); {@link TestEvents#HELD} marks the ones to hold, all deaths but {@code /kill}.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class HeldGameTests {
    private static final String EMPTY = "gametest/empty";

    private HeldGameTests() {}

    /** A sheep with no free will, facing south, at {@code x, z} of the test; to be held if {@code held}. */
    private static Sheep sheep(GameTestHelper h, double x, double z, boolean held) {
        Sheep sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(x, 1, z));
        sheep.setYRot(0);
        sheep.yBodyRot = 0;
        sheep.yHeadRot = 0;
        if (held) sheep.addTag(TestEvents.HELD);
        return sheep;
    }

    /** Downs {@code sheep} with a blow to the body and lets its clock run out next tick. */
    private static void downAndRunOut(Sheep sheep) {
        hurt(sheep, sheep.damageSources().magic(), 30);
        Bodies.of(sheep).setDownedTicks(1);
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    /** Lays {@code sheep} on the test's surgery bed ({@link SurgeryGameTests#bed}), as one who carries it does. */
    static void onBed(GameTestHelper h, Sheep sheep) {
        BlockPos head = h.absolutePos(new BlockPos(0, 1, 1));
        sheep.moveTo(head.getX() + 0.5, head.getY() + 0.6875, head.getZ() + 0.5);
        h.assertTrue(SurgeryBedSeat.lie(sheep, head, net.minecraft.core.Direction.SOUTH) && MedicalApi.get().onSurgeryBed(sheep), "the sheep could not be laid on the bed");
    }

    /** {@code sheep} is held: alive, down, out of the clock, at the downed health, and not dead in medical's eyes. */
    private static void isHeld(GameTestHelper h, Sheep sheep, String what) {
        Body body = Bodies.of(sheep);
        h.assertTrue(sheep.isAlive() && !sheep.isDeadOrDying(), what + ": it died");
        h.assertTrue(body.held() && Downed.held(sheep) && MedicalApi.get().isHeld(sheep) && MedicalApi.get().isDowned(sheep), what + ": not held: " + body);
        h.assertTrue(!body.dead() && sheep.getHealth() == Body.DOWNED_HEALTH, what + ": health " + sheep.getHealth() + ", " + body);
        h.assertTrue(Downed.holdsStill(sheep) && sheep.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0, what + ": it can move");
        h.assertFalse(TestEvents.seen(sheep).contains("die"), what + ": the final death was posted");
    }

    /**
     * The downed clock runs out: the sheep to be held is held, the death called off once (no final death, no corpse
     * event); a sheep not to be held bleeds out beside it as ever. Held, its clock does not run again: half a minute
     * later it is as it was, and its death was not tried again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void aClockRunOutIsHeld(GameTestHelper h) {
        Sheep held = sheep(h, 1.5, 1.5, true), plain = sheep(h, 3.5, 1.5, false);
        downAndRunOut(held);
        downAndRunOut(plain);
        // Both clocks run out on their next tick, which is not always the test's next: once the one had not ticked in five.
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(plain.isDeadOrDying() && TestEvents.dying(held) > 0,
                        "their clocks have not run out: " + plain.tickCount + " and " + held.tickCount + " ticks old"))
                .thenExecute(() -> {
                    h.assertTrue(TestEvents.seen(plain).equals(List.of("down", "die")), "the sheep not to be held did not bleed out: " + TestEvents.seen(plain));
                    isHeld(h, held, "its clock run out");
                    h.assertTrue(TestEvents.dying(held) == 1 && TestEvents.seen(held).equals(List.of("down")), "dying " + TestEvents.dying(held) + ", " + TestEvents.seen(held));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    isHeld(h, held, "40 ticks on");
                    h.assertTrue(TestEvents.dying(held) == 1, "its death was tried again: " + TestEvents.dying(held));
                    held.discard();
                })
                .thenSucceed();
    }

    /**
     * A killing blow while down (the head given out) and a lethal wound hit again once up both have the one to be held
     * held, not dead.
     */
    @GameTest(template = EMPTY)
    public static void aKillingBlowIsHeld(GameTestHelper h) {
        Sheep down = sheep(h, 1.5, 1.5, true), up = sheep(h, 3.5, 1.5, true);
        float top = down.getBbHeight() * 0.9f;
        hurt(down, down.damageSources().magic(), 30);
        h.assertTrue(Downed.is(down), "the sheep did not go down");
        hurt(down, arrowAt(down, top, 0, null), 100);
        isHeld(h, down, "shot in the head while down");

        hurt(up, up.damageSources().magic(), 30);
        Downed.revive(up, null);
        h.assertTrue(Bodies.of(up).lethal() && !Downed.is(up), "the sheep is not up with a lethal wound: " + Bodies.of(up));
        hurt(up, arrowAt(up, up.getBbHeight() * 0.65f, 0, null), 1);
        isHeld(h, up, "its lethal wound hit again");
        down.discard();
        up.discard();
        h.succeed();
    }

    /**
     * Held, nothing harms it: an arrow, poison's magic, fire. Its body and health are as they were. {@code /kill} (which
     * the test's listener lets through, as apoc-companion does) kills it.
     */
    @GameTest(template = EMPTY)
    public static void heldTakesNoHarm(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5, true);
        downAndRunOut(sheep);
        h.runAtTickTime(4, () -> {
            isHeld(h, sheep, "held");
            Body body = Bodies.of(sheep);
            float total = body.total(), head = body.hp(Part.HEAD);
            h.assertFalse(hurt(sheep, arrowAt(sheep, sheep.getBbHeight() * 0.9f, 0, null), 10), "an arrow landed");
            h.assertFalse(hurt(sheep, sheep.damageSources().magic(), 50), "magic landed");
            h.assertFalse(hurt(sheep, sheep.damageSources().onFire(), 50), "fire landed");
            h.assertTrue(near(body.total(), total) && near(body.hp(Part.HEAD), head), "it was hurt: " + body);
            isHeld(h, sheep, "hit");
            sheep.kill();
            h.assertTrue(sheep.isDeadOrDying(), "/kill did not kill the sheep held");
            h.succeed();
        });
    }

    /**
     * A hand does not get one held up, however long it is held on it (twice the rescue time, and more), on a surgery bed or
     * not; a surgery kit in hand does nothing off a bed either (twice the kit's time), and no charge goes; on a bed it
     * brings it round in half the kit's own use time, as a bed does: up with a lethal wound (the chest at a tenth), the revival credited to the
     * rescuer, a charge of the kit spent.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1000)
    public static void aSurgeryKitBringsTheHeldRoundOnlyOnABed(GameTestHelper h) {
        SurgeryGameTests.bed(h);
        Sheep sheep = sheep(h, 2.5, 1.5, true);
        downAndRunOut(sheep);
        ServerPlayer rescuer = survivor(h);
        int handFor = 2 * MedicalConfig.rescueTicks() + 20;
        int kitTicks = Drugs.get(ApocMedical.id("surgery_kit")).useTicks() / 2; // on the bed
        long[] kitFrom = {-1};
        h.onEachTick(() -> {
            if (h.getTick() > 3 && h.getTick() % 4 == 0 && Downed.is(sheep)) rescuer.interactOn(sheep, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(4 + handFor / 2, () -> onBed(h, sheep));
        h.runAtTickTime(4 + handFor, () -> {
            isHeld(h, sheep, "a hand held on it " + handFor + " ticks, half of them on a bed");
            sheep.stopRiding();
            sheep.moveTo(h.absoluteVec(new Vec3(2.5, 1, 1.5)));
            h.assertFalse(MedicalApi.get().onSurgeryBed(sheep), "taken off the bed, it still lies on it");
            rescuer.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(MedicalItems.SURGERY_KIT.get()));
        });
        h.runAtTickTime(4 + handFor + 4 * kitTicks, () -> {
            isHeld(h, sheep, "a kit held on it off a bed " + 4 * kitTicks + " ticks");
            h.assertTrue(rescuer.getMainHandItem().getDamageValue() == 0, "a charge went off a bed");
            onBed(h, sheep);
            kitFrom[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(kitFrom[0] >= 0, "no kit yet");
            Body body = Bodies.of(sheep);
            h.assertFalse(body.downed(), "not up yet");
            long took = h.getTick() - kitFrom[0];
            h.assertTrue(took >= kitTicks - 4 && took <= kitTicks + 12, "the kit took " + took + " ticks, its use time is " + kitTicks);
            h.assertTrue(!body.held() && !MedicalApi.get().isHeld(sheep) && body.lethal() && !body.stabilized(), "not up with a lethal wound: " + body);
            h.assertTrue(near(body.hp(Part.CHEST), body.max(Part.CHEST) * Downed.REVIVED_CHEST), "the chest should be at a tenth: " + body);
            h.assertTrue(TestEvents.revivedBy(sheep) == rescuer, "the revival was credited to " + TestEvents.revivedBy(sheep));
            h.assertTrue(rescuer.getMainHandItem().getDamageValue() == 1, "the kit's charges spent: " + rescuer.getMainHandItem().getDamageValue());
            h.assertTrue(!Downed.holdsStill(sheep) && sheep.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0, "up, it is still held still");
            leave(rescuer);
            sheep.stopRiding();
            sheep.discard();
        });
    }

    /**
     * One not a player (a companion; a sheep stands in) brings one held round with a surgery kit she carries, wherever (lib
     * 1.29.0 {@code MedicalApi#planRescue}, {@code rescue}), by a player's rules: the kit's use time and its motion; not with
     * what is no kit, not one only down, not as a player, not from beyond reach, not one of another's squad under the squad
     * rule. Up with a lethal wound, credited to her, a charge of the kit she handed in spent.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void oneNotAPlayerBringsTheHeldRoundWithHerKit(GameTestHelper h) {
        SurgeryGameTests.bed(h);
        Sheep held = sheep(h, 2.5, 1.5, true), rescuer = sheep(h, 1.5, 2.5, false), down = sheep(h, 1.5, 0.5, false);
        downAndRunOut(held);
        hurt(down, down.damageSources().magic(), 30);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        int kitTicks = Drugs.get(ApocMedical.id("surgery_kit")).useTicks() / 2; // on the bed
        MedicalApi api = MedicalApi.get();
        long[] from = {-1}, upAt = {-1};
        h.runAtTickTime(4, () -> {
            isHeld(h, held, "before the kit");
            h.assertTrue(api.planRescue(rescuer, held, kit) == null && !api.rescue(rescuer, held, kit), "a kit would bring it round off a bed");
            onBed(h, held);
            MedicalApi.Use use = api.planRescue(rescuer, held, kit);
            h.assertTrue(use != null && use.ticks() == kitTicks && use.motion().equals("kit"), "not the kit's time and motion: " + use);
            h.assertTrue(api.planRescue(rescuer, held, new ItemStack(MedicalItems.BANDAGE.get())) == null, "a bandage would bring it round");
            h.assertTrue(Downed.is(down) && api.planRescue(rescuer, down, kit) == null && !api.rescue(rescuer, down, kit), "a kit would bring one only down round");
            ServerPlayer player = survivor(h);
            try {
                h.assertTrue(api.planRescue(player, held, kit) == null && !api.rescue(player, held, kit), "a player brought it round through the call");
                TestCompanions.own(held, player.getUUID());
                MedicalConfig.with(MedicalConfig.RESCUE_SQUAD_ONLY, true, () -> {
                    h.assertTrue(api.planRescue(rescuer, held, kit) == null, "by the squad rule one of no squad would bring his companion round");
                    TestCompanions.own(rescuer, player.getUUID());
                    h.assertTrue(api.planRescue(rescuer, held, kit) != null, "by the squad rule one of his squad could not bring her round");
                });
            } finally {
                TestCompanions.own(held, null);
                TestCompanions.own(rescuer, null);
                leave(player);
            }
            Vec3 was = rescuer.position();
            rescuer.teleportTo(was.x + 8, was.y, was.z);
            h.assertFalse(api.rescue(rescuer, held, kit), "it counted from 8 blocks off");
            rescuer.teleportTo(was.x, was.y, was.z);
            from[0] = h.getTick();
        });
        h.onEachTick(() -> {
            if (from[0] < 0) return;
            if (Downed.held(held)) h.assertTrue(api.rescue(rescuer, held, kit), "within reach and in sight, it does not count");
            else if (upAt[0] < 0) upAt[0] = h.getTick();
        });
        h.succeedWhen(() -> {
            h.assertTrue(upAt[0] >= 0, "not up yet");
            Body body = Bodies.of(held);
            h.assertFalse(body.held() || body.downed(), "not up: " + body);
            long took = upAt[0] - from[0];
            h.assertTrue(took >= kitTicks - 4 && took <= kitTicks + 12, "the kit took " + took + " ticks, its use time is " + kitTicks);
            h.assertTrue(body.lethal() && !body.stabilized(), "not up with a lethal wound: " + body);
            h.assertTrue(TestEvents.revivedBy(held) == rescuer, "the revival was credited to " + TestEvents.revivedBy(held));
            h.assertTrue(kit.getDamageValue() == 1, "her kit's charges spent: " + kit.getDamageValue());
            held.stopRiding();
            held.discard();
            rescuer.discard();
            down.discard();
        });
    }

    /**
     * A player and one not a player, each with a kit, add up: twice as fast; the first of them at it is credited, and a
     * charge of her kit is spent, not of his.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void rescuersWithKitsAddUpAndTheFirstsKitIsSpent(GameTestHelper h) {
        SurgeryGameTests.bed(h);
        Sheep held = sheep(h, 2.5, 1.5, true), rescuer = sheep(h, 1.5, 2.5, false);
        downAndRunOut(held);
        ServerPlayer player = survivor(h);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(MedicalItems.SURGERY_KIT.get()));
        ItemStack hers = new ItemStack(MedicalItems.SURGERY_KIT.get());
        int kitTicks = Drugs.get(ApocMedical.id("surgery_kit")).useTicks() / 2; // on the bed
        long[] from = {-1}, upAt = {-1};
        h.runAtTickTime(4, () -> {
            isHeld(h, held, "before the kits");
            onBed(h, held);
            from[0] = h.getTick();
        });
        h.onEachTick(() -> {
            if (from[0] < 0) return;
            if (!Downed.held(held)) {
                if (upAt[0] < 0) upAt[0] = h.getTick();
                return;
            }
            // She is at it first; his use key, every four ticks as a client sends it, comes after.
            MedicalApi.get().rescue(rescuer, held, hers);
            if ((h.getTick() - from[0]) % 4 == 0) player.interactOn(held, InteractionHand.MAIN_HAND);
        });
        h.succeedWhen(() -> {
            h.assertTrue(upAt[0] >= 0, "not up yet");
            long took = upAt[0] - from[0];
            h.assertTrue(took >= kitTicks / 2 - 4 && took <= kitTicks / 2 + 12, "two kits took " + took + " ticks, one takes " + kitTicks);
            h.assertTrue(TestEvents.revivedBy(held) == rescuer, "the revival was credited to " + TestEvents.revivedBy(held));
            h.assertTrue(hers.getDamageValue() == 1 && player.getMainHandItem().getDamageValue() == 0,
                    "not a charge of the first's kit spent: hers " + hers.getDamageValue() + ", his " + player.getMainHandItem().getDamageValue());
            leave(player);
            held.stopRiding();
            held.discard();
            rescuer.discard();
        });
    }

    /**
     * Laid on a surgery bed (as one who carries it lays it there), one held is not brought round by the bed alone (lib
     * 1.31.0): two seconds on, it still lies there held, nothing posted; it stays on the bed.
     */
    @GameTest(template = EMPTY)
    public static void aSurgeryBedAloneDoesNotBringTheHeldRound(GameTestHelper h) {
        SurgeryGameTests.bed(h);
        Sheep sheep = sheep(h, 2.5, 2.5, true);
        downAndRunOut(sheep);
        h.runAtTickTime(4, () -> {
            isHeld(h, sheep, "before the bed");
            onBed(h, sheep);
        });
        h.runAtTickTime(44, () -> {
            isHeld(h, sheep, "two seconds on the bed");
            h.assertTrue(MedicalApi.get().onSurgeryBed(sheep), "it was put off the bed");
            h.assertTrue(TestEvents.seen(sheep).equals(List.of("down")), "seen " + TestEvents.seen(sheep));
            sheep.stopRiding();
            sheep.discard();
            h.succeed();
        });
    }

    /**
     * Released (a companion revived aboard): up, every part heavily hurt at the released share, no lethal wound, free to
     * move; the revival posted with nobody credited. One not held is not released.
     */
    @GameTest(template = EMPTY)
    public static void releasedIsUpHeavilyHurt(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5, true), down = sheep(h, 3.5, 1.5, false);
        downAndRunOut(sheep);
        hurt(down, down.damageSources().magic(), 30);
        h.runAtTickTime(4, () -> {
            isHeld(h, sheep, "held");
            MedicalApi.get().release(sheep);
            MedicalApi.get().release(down);
            Body body = Bodies.of(sheep);
            h.assertTrue(!body.held() && !body.downed() && !body.lethal() && !MedicalApi.get().isDowned(sheep), "released, it is not up: " + body);
            for (Part p : Part.ALL) {
                h.assertTrue(near(body.hp(p), body.max(p) * Downed.RELEASED) && body.heavy(p), p.id() + " is not heavily hurt: " + body);
            }
            h.assertTrue(sheep.getHealth() > Body.DOWNED_HEALTH && !Downed.holdsStill(sheep), "released, its health is " + sheep.getHealth());
            h.assertTrue(TestEvents.seen(sheep).getLast().equals("revive") && TestEvents.revivedBy(sheep) == null, "seen " + TestEvents.seen(sheep));
            h.assertTrue(Downed.is(down) && !Bodies.of(down).held(), "one only down was released");
            sheep.discard();
            down.discard();
            h.succeed();
        });
    }

    /**
     * Surgery from the medical screen on one held as it lies on a surgery bed (a player drags a kit onto its chest): it is
     * up, and no longer held. Before, getting up that way left the held mark on: up and about, yet past all harm and, for a
     * companion, looking out cold.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void surgeryOnTheChestOfOneHeldBringsItRound(GameTestHelper h) {
        SurgeryGameTests.bed(h);
        Sheep sheep = sheep(h, 2.5, 1.5, true);
        downAndRunOut(sheep);
        ServerPlayer medic = survivor(h);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        medic.getInventory().setItem(0, kit);
        int kitTicks = Drugs.get(ApocMedical.id("surgery_kit")).useTicks() / 2; // on the bed
        h.runAtTickTime(4, () -> {
            isHeld(h, sheep, "before the surgery");
            onBed(h, sheep);
            h.assertTrue(Treatments.operate(medic, sheep.getId(), Part.CHEST) == null && Treatments.underWay(medic), "the surgery did not begin");
        });
        h.runAtTickTime(4 + kitTicks + 12, () -> {
            Body body = Bodies.of(sheep);
            h.assertTrue(kit.getDamageValue() == 1, "the kit's charges spent: " + kit.getDamageValue());
            h.assertTrue(!body.downed() && !body.held() && !MedicalApi.get().isHeld(sheep), "operated on, it is still held: " + body);
            float total = body.total();
            h.assertTrue(hurt(sheep, arrowAt(sheep, sheep.getBbHeight() * 0.5f, 0, null), 1) && body.total() < total, "up, an arrow does not land: " + body);
            leave(medic);
            sheep.stopRiding();
            sheep.discard();
            h.succeed();
        });
    }

    /** Held is saved with it: read back, it is held still, down, out of the clock. */
    @GameTest(template = EMPTY)
    public static void heldIsSavedWithIt(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5, true);
        downAndRunOut(sheep);
        h.runAtTickTime(4, () -> {
            isHeld(h, sheep, "held");
            Sheep copy = EntityType.SHEEP.create(h.getLevel());
            copy.load(sheep.saveWithoutId(new CompoundTag()));
            Body loaded = Bodies.peek(copy);
            h.assertTrue(loaded != null && loaded.held() && loaded.downed() && !loaded.dead(), "not saved held: " + loaded);
            h.assertTrue(copy.getHealth() == Body.DOWNED_HEALTH, "the loaded sheep's health is " + copy.getHealth());
            sheep.discard();
            h.succeed();
        });
    }
}
