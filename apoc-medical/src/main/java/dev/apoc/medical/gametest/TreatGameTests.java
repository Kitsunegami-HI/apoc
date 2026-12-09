package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.injury.Injuries;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Using a drug from an inventory slot on a chosen part, on oneself or someone near (#135, {@link Treatments}): the
 * checks and their reasons, someone who is up agreeing first, the use running on the server's clock, what stops it, and
 * the drug going on and the item being spent only at the end. Requests are made as the packet handler makes them.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class TreatGameTests {
    private static final String EMPTY = "gametest/empty";
    /** A bandage's use time, and a little more for the last tick to land. */
    private static final int BANDAGE = 60, DONE = BANDAGE + 3;

    private TreatGameTests() {}

    /**
     * A bandage from the fourth slot, put on the bleeding left arm, goes on after its whole use time, spending one; put on
     * a leg with nothing to treat it is refused at once, saying why, and nothing starts.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void onOwnPart(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        player.getInventory().setItem(3, new ItemStack(MedicalItems.BANDAGE.get(), 4));
        Treatments.Outcome leg = Treatments.request(player, player.getId(), 3, Part.RIGHT_LEG);
        expect(h, leg, Treatments.Kind.REFUSED, "apoc_medical.drug.nothing_here", "a bandage on an unhurt leg");
        h.assertFalse(Treatments.underWay(player), "a refused use started");
        expect(h, Treatments.request(player, player.getId(), 3, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "a bandage on the bleeding arm");
        h.runAtTickTime(BANDAGE - 5, () -> {
            h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) != null, "the bandage went on before its use time was up");
            h.assertTrue(player.getInventory().getItem(3).getCount() == 4, "the bandage was spent before the use was done");
        });
        h.runAtTickTime(DONE, () -> {
            h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "the bandage did not stop the arm's bleed");
            h.assertTrue(player.getInventory().getItem(3).getCount() == 3, "the bandage was not spent from its slot");
            h.assertFalse(Treatments.underWay(player), "the use did not end");
            leave(player);
            h.succeed();
        });
    }

    /**
     * Each check refuses with its reason: a slot with no drug (or no slot), a part the drug does not go on, someone too
     * far, and a downed player acting at all (the downed whitelist, through the lib's action event). A body drug (herbal
     * tea) goes on the person whichever part it is put on.
     */
    @GameTest(template = EMPTY)
    public static void refusals(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        ServerPlayer far = survivor(h);
        far.moveTo(h.absoluteVec(new Vec3(1.5, 1, 7.5)));
        Bodies.of(far).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        Downed.enter(far, Bodies.of(far), far.damageSources().generic());
        player.getInventory().setItem(0, new ItemStack(Items.DIRT));
        player.getInventory().setItem(1, new ItemStack(MedicalItems.TOURNIQUET.get()));
        player.getInventory().setItem(2, new ItemStack(MedicalItems.HERBAL_TEA.get()));
        player.getInventory().setItem(4, new ItemStack(MedicalItems.BANDAGE.get()));
        Bodies.of(player).addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
        expect(h, Treatments.request(player, player.getId(), 0, Part.CHEST), Treatments.Kind.REFUSED, "apoc_medical.treat.not_a_drug", "dirt");
        expect(h, Treatments.request(player, player.getId(), 99, Part.CHEST), Treatments.Kind.REFUSED, "apoc_medical.treat.not_a_drug", "slot 99");
        expect(h, Treatments.request(player, player.getId(), 1, Part.CHEST), Treatments.Kind.REFUSED, "apoc_medical.drug.wrong_part",
                "a tourniquet on the chest");
        expect(h, Treatments.request(player, far.getId(), 4, Part.LEFT_LEG), Treatments.Kind.REFUSED, "apoc_medical.treat.out_of_reach",
                "a bandage on someone six blocks off");
        expect(h, Treatments.request(player, player.getId(), 2, Part.HEAD), Treatments.Kind.STARTED, null, "herbal tea put on the head");
        Treatments.cancel(player);
        h.assertFalse(Treatments.underWay(player), "cancelling did not stop the use");
        Downed.enter(player, Bodies.of(player), player.damageSources().generic());
        expect(h, Treatments.request(player, player.getId(), 4, Part.CHEST), Treatments.Kind.REFUSED, "apoc_medical.downed.refused",
                "a downed player using the screen");
        leave(player);
        leave(far);
        h.succeed();
    }

    /** A downed player near is treated without being asked: their bleed stops, the user's bandage is spent. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void downedWithoutAsking(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer downed = near(h);
        Body body = Bodies.of(downed);
        body.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        Downed.enter(downed, body, downed.damageSources().generic());
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        expect(h, Treatments.request(medic, downed.getId(), 0, Part.LEFT_LEG), Treatments.Kind.STARTED, null, "a bandage on a downed player");
        h.runAtTickTime(DONE, () -> {
            h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.LIGHT_BLEED) == null, "the downed player's bleed was not stopped");
            h.assertTrue(medic.getInventory().getItem(0).getCount() == 1, "the medic's bandage was not spent");
            leave(medic);
            leave(downed);
            h.succeed();
        });
    }

    /**
     * Someone who is up is asked first: nothing starts until they agree; once they have, the same medic starts again
     * without asking. Saying no starts nothing.
     */
    @GameTest(template = EMPTY)
    public static void upAsksFirst(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer patient = near(h);
        ServerPlayer other = survivor(h);
        other.moveTo(h.absoluteVec(new Vec3(0.5, 1, 2.5)));
        Bodies.of(patient).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        other.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.ASKED, "apoc_medical.treat.asking", "asking");
        h.assertFalse(Treatments.underWay(medic), "the use started before they agreed");
        Treatments.answer(patient, medic.getId(), true);
        h.assertTrue(Treatments.underWay(medic), "agreeing did not start the use");
        Treatments.cancel(medic);
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "again, having agreed");
        Treatments.cancel(medic);
        expect(h, Treatments.request(other, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.ASKED, null, "someone else asking");
        Treatments.answer(patient, other.getId(), false);
        h.assertFalse(Treatments.underWay(other), "saying no started the use");
        Treatments.answer(patient, other.getId(), true);
        h.assertFalse(Treatments.underWay(other), "an answer to a request already answered started the use");
        leave(medic);
        leave(patient);
        leave(other);
        h.succeed();
    }

    /**
     * A use stops, spending nothing, when the patient goes out of reach, when the drug leaves its slot, and when the user
     * is hurt (a bandage can be interrupted).
     */
    @GameTest(template = EMPTY)
    public static void stops(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer downed = near(h);
        Bodies.of(downed).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        expect(h, Treatments.request(medic, downed.getId(), 0, Part.LEFT_LEG), Treatments.Kind.STARTED, null, "the first use");
        downed.moveTo(h.absoluteVec(new Vec3(1.5, 1, 7.5)));
        h.runAtTickTime(2, () -> {
            h.assertFalse(Treatments.underWay(medic), "the use went on with the patient six blocks off");
            downed.moveTo(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
            expect(h, Treatments.request(medic, downed.getId(), 0, Part.LEFT_LEG), Treatments.Kind.STARTED, null, "the second use");
            medic.getInventory().setItem(5, medic.getInventory().removeItemNoUpdate(0));
        });
        h.runAtTickTime(4, () -> {
            h.assertFalse(Treatments.underWay(medic), "the use went on with the bandage moved out of its slot");
            expect(h, Treatments.request(medic, downed.getId(), 5, Part.LEFT_LEG), Treatments.Kind.STARTED, null, "the third use");
            hurt(medic, medic.damageSources().generic(), 1);
            h.assertFalse(Treatments.underWay(medic), "being hurt did not stop the use");
            h.assertTrue(medic.getInventory().getItem(5).getCount() == 2, "a stopped use spent a bandage");
            h.assertTrue(Bodies.of(downed).wound(Part.LEFT_LEG, Injuries.LIGHT_BLEED) != null, "a stopped use treated the bleed");
            leave(medic);
            leave(downed);
            h.succeed();
        });
    }

    /** A tourniquet put on the limb it is on comes off, back to the user; the one in the slot is not spent. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void tourniquetOffItsLimb(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        new ItemStack(MedicalItems.TOURNIQUET.get()).finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.drugs().size() == 1, "the tourniquet did not go on");
        player.getInventory().setItem(7, new ItemStack(MedicalItems.TOURNIQUET.get()));
        expect(h, Treatments.request(player, player.getId(), 7, Part.LEFT_LEG), Treatments.Kind.STARTED, null, "a tourniquet on its own limb");
        int ticks = Drugs.get(ApocMedical.id("tourniquet")).useTicks();
        h.runAtTickTime(ticks + 3, () -> {
            h.assertTrue(body.drugs().isEmpty(), "the tourniquet did not come off: " + body.drugs());
            h.assertTrue(player.getInventory().countItem(MedicalItems.TOURNIQUET.get()) == 2,
                    "the tourniquet was not given back, or the one in the slot was spent");
            leave(player);
            h.succeed();
        });
    }

    /**
     * A second player a block and a half off the first, inside the test's three-block structure (outside it, the barrier
     * the test framework walls it in with blocks the sight between them).
     */
    private static ServerPlayer near(GameTestHelper h) {
        ServerPlayer p = survivor(h);
        p.moveTo(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
        return p;
    }

    private static void expect(GameTestHelper h, Treatments.Outcome outcome, Treatments.Kind kind, @Nullable String key, String what) {
        h.assertTrue(outcome.kind() == kind, what + ": expected " + kind + ", got " + outcome);
        if (key != null) h.assertTrue(key.equals(key(outcome.reason())), what + ": expected " + key + ", got " + key(outcome.reason()));
    }

    private static @Nullable String key(@Nullable Component c) {
        return c != null && c.getContents() instanceof TranslatableContents t ? t.getKey() : null;
    }
}
