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
 * Held instead of dead (lib 1.26.0; design doc: companions, 倒下、待救和复活): one whose death someone calls off
 * ({@code DownedEvent.Dying} cancelled, as apoc-companion does for a hired companion) lies where it is, down, out of every
 * clock and past harm; a hand does not get it up, a surgery kit does (in the kit's time, a charge spent), and so does a
 * surgery bed; released, it is up, heavily hurt, with no lethal wound. Sheep stand in for companions (the GameTests' own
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
        h.runAtTickTime(5, () -> {
            h.assertTrue(plain.isDeadOrDying() && TestEvents.seen(plain).equals(List.of("down", "die")), "the sheep not to be held did not bleed out");
            isHeld(h, held, "its clock run out");
            h.assertTrue(TestEvents.dying(held) == 1 && TestEvents.seen(held).equals(List.of("down")), "dying " + TestEvents.dying(held) + ", " + TestEvents.seen(held));
        });
        h.runAtTickTime(45, () -> {
            isHeld(h, held, "40 ticks on");
            h.assertTrue(TestEvents.dying(held) == 1, "its death was tried again: " + TestEvents.dying(held));
            held.discard();
            h.succeed();
        });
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
     * A hand does not get one held up, however long it is held on it (twice the rescue time, and more); a surgery kit in
     * hand does, in the kit's own use time: up with a lethal wound (the chest at a tenth), the revival credited to the
     * rescuer, a charge of the kit spent.
     */
    @GameTest(template = EMPTY, timeoutTicks = 700)
    public static void aSurgeryKitBringsTheHeldRound(GameTestHelper h) {
        Sheep sheep = sheep(h, 2.5, 1.5, true);
        downAndRunOut(sheep);
        ServerPlayer rescuer = survivor(h);
        int handFor = 2 * MedicalConfig.rescueTicks() + 20;
        int kitTicks = Drugs.get(ApocMedical.id("surgery_kit")).useTicks();
        long[] kitFrom = {-1};
        h.onEachTick(() -> {
            if (h.getTick() > 3 && h.getTick() % 4 == 0 && Downed.is(sheep)) rescuer.interactOn(sheep, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(4 + handFor, () -> {
            isHeld(h, sheep, "a hand held on it " + handFor + " ticks");
            rescuer.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(MedicalItems.SURGERY_KIT.get()));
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
            sheep.discard();
        });
    }

    /**
     * Laid on a surgery bed (as carrying will lay one held, when it comes), one held is brought round as by a kit: up
     * with a lethal wound, nobody credited.
     */
    @GameTest(template = EMPTY)
    public static void aSurgeryBedBringsTheHeldRound(GameTestHelper h) {
        SurgeryGameTests.bed(h);
        Sheep sheep = sheep(h, 2.5, 2.5, true);
        downAndRunOut(sheep);
        h.runAtTickTime(4, () -> {
            isHeld(h, sheep, "before the bed");
            BlockPos head = h.absolutePos(new BlockPos(0, 1, 1));
            SurgeryBedSeat seat = new SurgeryBedSeat(MedicalItems.SURGERY_BED_SEAT.get(), h.getLevel());
            seat.moveTo(head.getX() + 0.5, head.getY() + 0.6875, head.getZ() + 0.5, 0, 0);
            h.getLevel().addFreshEntity(seat);
            sheep.moveTo(seat.getX(), seat.getY(), seat.getZ());
            h.assertTrue(sheep.startRiding(seat, true), "the sheep could not be laid on the bed");
        });
        h.runAtTickTime(7, () -> {
            Body body = Bodies.of(sheep);
            h.assertTrue(!body.held() && !body.downed() && body.lethal(), "the bed did not bring it round: " + body);
            h.assertTrue(TestEvents.seen(sheep).getLast().equals("revive") && TestEvents.revivedBy(sheep) == null, "seen " + TestEvents.seen(sheep));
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
