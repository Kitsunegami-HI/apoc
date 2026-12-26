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
import dev.apoc.medical.drug.Lying;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.SurgeryBedBlock;
import dev.apoc.medical.drug.Surgery;
import dev.apoc.medical.drug.SurgeryBedSeat;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.injury.Injuries;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Surgery (#135; decision 69; the lead, 2026-12-19): the kit anywhere, a kit on someone lying on a bed (a part at zero
 * brought back, the lethal wound ended, a part's lost maximum given back, a charge each), off a bed (a limb or the abdomen
 * at zero brought back short of the kit's share of its maximum), the surgery button (a kit from the presser's inventory),
 * lying on a bed, and the folding bed.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class SurgeryGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation KIT = ApocMedical.id("surgery_kit");

    /** A kit takes a part's fracture and heavy bleeding off at once, splinted or not, and leaves what it is not for. */
    @GameTest(template = EMPTY)
    public static void kitOnAPart(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(kit.getDamageValue() == 0, "a kit with nothing to operate on was spent");
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        body.wound(Part.LEFT_LEG, Injuries.FRACTURE).setTreated(true);
        body.addWound(Part.LEFT_LEG, Injuries.BURN, 1);
        body.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 0.5f);
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wounds(Part.LEFT_LEG).keySet().equals(java.util.Set.of(Injuries.BURN)), "the left leg should be left with a burn: " + body);
        h.assertTrue(body.wound(Part.RIGHT_LEG, Injuries.FRACTURE) != null && kit.getDamageValue() == 1, "one kit did two parts: " + body);
        kit.setDamageValue(kit.getMaxDamage() - 1);
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wounds(Part.RIGHT_LEG).isEmpty() && kit.isEmpty(), "a second use did not do the right leg or spend the kit: " + body);
        leave(player);
        h.succeed();
    }

    /** A kit stops a lethal wound's drain, on the chest, which comes first; on another part it does that part's wounds. */
    @GameTest(template = EMPTY)
    public static void kitOnALethalWound(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = lethal(player);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        Drugs.administer(player, player, KIT, Part.LEFT_LEG);
        h.assertTrue(body.wounds(Part.LEFT_LEG).isEmpty() && !body.stabilized(), "on the leg: " + body);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.stabilized() && !body.wounds(Part.LEFT_LEG).isEmpty(), "in hand, the lethal wound should come first: " + body);
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(body.wounds(Part.LEFT_LEG).isEmpty() && kit.getDamageValue() == 2, "in hand, the leg should come second: " + body);
        kit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(kit.getDamageValue() == 2, "a kit on a stopped lethal wound was spent");
        leave(player);
        h.succeed();
    }

    /**
     * Off a bed (the lead, 2026-12-19) a kit brings back a leg at zero as a bed would, to a tenth, but the leg loses the
     * kit's share of its maximum: a surgery kit 35%, and a second surgery on it multiplies (65% of 65%). It goes to a bleed
     * first; it does not end a lethal wound (only a bed does, and says so), nor bring back a part that has health in it.
     * The shares are each kit's data: a simple suture kit 50%, a trauma kit 20%. Through the medical screen the same.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void kitOffABedBringsBackAPartShortOfItsMax(GameTestHelper h) {
        h.assertTrue(Drugs.get(ApocMedical.id("suture_kit")).maxLoss() == 0.5f && Drugs.get(KIT).maxLoss() == 0.35f
                && Drugs.get(ApocMedical.id("trauma_kit")).maxLoss() == 0.2f, "the kits' shares are not 50%, 35% and 20%");
        ServerPlayer player = survivor(h);
        Body body = lethal(player);
        body.setStabilized(true);
        body.set(Part.LEFT_LEG, 0);
        body.addWound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED, 1);
        float full = body.fullMax(Part.LEFT_LEG);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        inHand(h, player, kit);
        h.assertTrue(body.wound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED) == null && body.disabled(Part.LEFT_LEG) && kit.getDamageValue() == 1,
                "in hand, the bleed should come before the leg: " + body);
        inHand(h, player, kit);
        h.assertTrue(near(body.max(Part.LEFT_LEG), full * 0.65f) && near(body.hp(Part.LEFT_LEG), full * 0.065f) && body.heavy(Part.LEFT_LEG),
                "the leg should be back to a tenth of 65% of its maximum: " + body);
        h.assertTrue(body.lethal() && body.reduced(Part.LEFT_LEG) && !body.reduced(Part.CHEST) && kit.getDamageValue() == 2, "a charge each, the lethal wound left: " + body);
        is(h, Drugs.chooseOn(body, KIT, Drugs.get(KIT), Part.CHEST, Surgery.Site.FIELD), "apoc_medical.drug.needs_bed", "the lethal chest, off a bed");
        is(h, Drugs.chooseOn(body, KIT, Drugs.get(KIT), Part.LEFT_LEG, Surgery.Site.FIELD), "apoc_medical.drug.needs_bed", "the leg short of its max, off a bed");
        is(h, Drugs.chooseOn(body, KIT, Drugs.get(KIT), Part.HEAD, Surgery.Site.FIELD), "apoc_medical.drug.nothing_here", "the head, off a bed");
        body.set(Part.LEFT_LEG, 0);
        inHand(h, player, kit);
        h.assertTrue(near(body.max(Part.LEFT_LEG), full * 0.65f * 0.65f) && kit.getDamageValue() == 3, "a second surgery off a bed should multiply: " + body);
        ItemStack trauma = new ItemStack(MedicalItems.TRAUMA_KIT.get());
        player.getInventory().setItem(3, trauma);
        body.set(Part.ABDOMEN, 0);
        is(h, Treatments.request(player, player.getId(), 3, Part.ABDOMEN), null, "a trauma kit dragged onto the abdomen at zero, off a bed");
        h.runAtTickTime(Drugs.get(ApocMedical.id("trauma_kit")).useTicks() + 5, () -> {
            h.assertTrue(near(body.max(Part.ABDOMEN), body.fullMax(Part.ABDOMEN) * 0.8f) && !body.disabled(Part.ABDOMEN) && trauma.getDamageValue() == 1,
                    "a trauma kit should bring the abdomen back short of a fifth: " + body);
            leave(player);
            h.succeed();
        });
    }

    /** On a bed a kit in hand brings back a part at zero and ends a lethal wound, the lethal wound first, a charge each. */
    @GameTest(template = EMPTY)
    public static void kitOnABed(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = lethal(player);
        bed(h);
        lie(h, player, FOOT);
        body.set(Part.LEFT_LEG, 0);
        body.set(Part.ABDOMEN, 1);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        inHand(h, player, kit);
        h.assertTrue(!body.lethal() && body.fraction(Part.CHEST) >= 0.1f && kit.getDamageValue() == 1, "the lethal wound should be over, a charge spent: " + body);
        h.assertTrue(body.disabled(Part.LEFT_LEG), "one use did the leg too: " + body);
        inHand(h, player, kit);
        h.assertTrue(Math.abs(body.fraction(Part.LEFT_LEG) - 0.1f) < 0.02f && body.heavy(Part.LEFT_LEG) && kit.getDamageValue() == 2,
                "the leg should be back to a tenth, a second charge spent: " + body);
        inHand(h, player, kit);
        h.assertTrue(kit.getDamageValue() == 2 && Math.abs(body.hp(Part.ABDOMEN) - 1) < 1e-3f, "a kit with nothing to operate on was spent, or did a part that works: " + body);
        leave(player);
        h.succeed();
    }

    /**
     * A use in hand that began as surgery on a bed stays surgery: got off the bed before it is done, it does nothing and
     * spends nothing, not even on another wound a kit could see to; the next use, off the bed, is a plain one.
     */
    @GameTest(template = EMPTY)
    public static void handSurgeryOffTheBedMidway(GameTestHelper h) {
        ServerPlayer player = lying(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        body.addWound(Part.RIGHT_ARM, Injuries.FRACTURE, 1);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        kit.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        player.stopRiding();
        kit.finishUsingItem(h.getLevel(), player);
        player.stopUsingItem();
        h.assertTrue(kit.getDamageValue() == 0 && body.disabled(Part.LEFT_LEG) && body.wound(Part.RIGHT_ARM, Injuries.FRACTURE) != null,
                "off the bed midway, the surgery turned into something else or spent the kit: " + body);
        inHand(h, player, kit);
        h.assertTrue(kit.getDamageValue() == 1 && body.disabled(Part.LEFT_LEG) && body.wound(Part.RIGHT_ARM, Injuries.FRACTURE) == null,
                "a plain use off the bed should set the arm and leave the leg: " + body);
        leave(player);
        h.succeed();
    }

    /** A kit begun on someone off a bed, stopping a lethal wound's drain, only stops it, though they lie down before it is done. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void lyingDownKeepsAStabilisation(GameTestHelper h) {
        ServerPlayer patient = survivor(h), medic = survivor(h);
        Body body = lethal(patient);
        body.setLethalTicks(4000);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        medic.getInventory().setItem(0, kit);
        is(h, Treatments.request(medic, patient.getId(), 0, Part.CHEST), null, "a kit on the chest of a lethal wound, off a bed");
        bed(h);
        lie(h, patient, FOOT);
        h.assertTrue(Lying.is(patient) && Treatments.underWay(medic), "the patient did not lie down, or that stopped the medic");
        h.runAtTickTime(215, () -> {
            h.assertTrue(body.lethal() && body.stabilized() && kit.getDamageValue() == 1, "the drain should be stopped, the wound not ended, a charge spent: " + body);
            leave(patient);
            leave(medic);
            h.succeed();
        });
    }

    /**
     * Two medics on one part at zero: the first brings it back; the second's surgery finds nothing to operate on and spends
     * nothing, not even on a wound the leg took in between that a kit could see to.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void twoMedicsOneCharge(GameTestHelper h) {
        ServerPlayer patient = lying(h), one = survivor(h), two = survivor(h);
        Body body = Bodies.of(patient);
        body.set(Part.LEFT_LEG, 0);
        ItemStack first = new ItemStack(MedicalItems.SURGERY_KIT.get()), second = new ItemStack(MedicalItems.SURGERY_KIT.get());
        one.getInventory().setItem(0, first);
        two.getInventory().setItem(0, second);
        is(h, operate(one, patient, Part.LEFT_LEG), null, "the leg, by one");
        h.runAtTickTime(10, () -> is(h, operate(two, patient, Part.LEFT_LEG), null, "the leg, by two"));
        h.runAtTickTime(105, () -> {
            h.assertTrue(Math.abs(body.fraction(Part.LEFT_LEG) - 0.1f) < 0.02f && first.getDamageValue() == 1 && Treatments.underWay(two),
                    "the first should be done, the second not yet: " + body);
            body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        });
        h.runAtTickTime(130, () -> {
            h.assertTrue(!Treatments.underWay(two) && second.getDamageValue() == 0 && body.wound(Part.LEFT_LEG, Injuries.HEAVY_BLEED) != null,
                    "the second surgery spent a charge or turned into a plain treatment: " + second.getDamageValue() + ", " + body);
            for (ServerPlayer p : List.of(patient, one, two)) leave(p);
            h.succeed();
        });
    }

    /**
     * The surgery button: a charge of a kit from the presser's inventory, refused without one; a part at zero brought back
     * to a tenth after half the kit's time, as on any bed, and no other.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void buttonSpendsAKit(GameTestHelper h) {
        ServerPlayer player = lying(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        body.set(Part.RIGHT_ARM, 0);
        body.set(Part.ABDOMEN, 1);
        is(h, operate(player, player, Part.LEFT_LEG), "apoc_medical.surgery.no_kit", "without a kit");
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        player.getInventory().setItem(20, new ItemStack(Items.BREAD));
        player.getInventory().setItem(21, kit);
        is(h, operate(player, player, Part.ABDOMEN), "apoc_medical.surgery.nothing_here", "an abdomen that still works");
        is(h, operate(player, player, Part.HEAD), "apoc_medical.surgery.nothing_here", "the head");
        is(h, operate(player, player, null), "apoc_medical.surgery.nothing_here", "no part");
        is(h, operate(player, player, Part.LEFT_LEG), null, "the disabled leg");
        h.runAtTickTime(80, () -> h.assertTrue(body.disabled(Part.LEFT_LEG) && Treatments.underWay(player) && kit.getDamageValue() == 0,
                "the surgery was over before its time"));
        h.runAtTickTime(215, () -> {
            h.assertTrue(Math.abs(body.fraction(Part.LEFT_LEG) - 0.1f) < 0.02f && body.heavy(Part.LEFT_LEG), "the leg should be back to a tenth: " + body);
            h.assertTrue(body.disabled(Part.RIGHT_ARM), "the arm was operated on too: " + body);
            h.assertTrue(player.getInventory().getItem(21) == kit && kit.getDamageValue() == 1, "not one charge of the kit spent: " + kit.getDamageValue());
            leave(player);
            h.succeed();
        });
    }

    /** On a bed a kit dragged onto the chest ends the lethal wound, leaving the chest at least a tenth. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void kitEndsTheLethalWound(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = lethal(player);
        bed(h);
        lie(h, player, FOOT);
        body.setLethalTicks(2000);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        player.getInventory().setItem(3, kit);
        is(h, Treatments.request(player, player.getId(), 3, Part.CHEST), null, "a kit dragged onto the chest of a lethal wound");
        h.runAtTickTime(215, () -> {
            h.assertTrue(!body.lethal() && body.fraction(Part.CHEST) >= 0.1f && kit.getDamageValue() == 1,
                    "the lethal wound should be over, with a tenth of the chest, a charge spent: " + body);
            is(h, operate(player, player, Part.CHEST), "apoc_medical.surgery.nothing_here", "the chest again");
            leave(player);
            h.succeed();
        });
    }

    /**
     * Surgery begun on a bed (the button, or a kit dragged there) stops if the patient gets up, and nothing is spent then;
     * the button is for someone lying on a bed. Being hurt stops nothing (the lead, 2026-12-19): the one operating, or the
     * one lying there, hit again and again, the surgery goes on and is done in the kit's time.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void bedSurgeryStopsOffTheBedNotWhenHurt(GameTestHelper h) {
        ServerPlayer player = survivor(h), medic = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get()), other = new ItemStack(MedicalItems.SURGERY_KIT.get());
        player.getInventory().setItem(3, kit);
        medic.getInventory().setItem(0, other);
        bed(h);
        is(h, operate(player, player, Part.LEFT_LEG), "apoc_medical.surgery.no_bed", "someone beside a bed");
        lie(h, player, FOOT);
        is(h, Treatments.request(player, player.getId(), 3, Part.LEFT_LEG), null, "someone on it, the kit dragged");
        player.stopRiding();
        h.runAtTickTime(3, () -> {
            h.assertFalse(Treatments.underWay(player), "getting up did not stop it");
            h.assertTrue(body.disabled(Part.LEFT_LEG) && kit.getDamageValue() == 0, "the leg is back, or the kit spent: " + body);
            lie(h, player, FOOT);
            is(h, operate(medic, player, Part.LEFT_LEG), null, "someone on it, by another");
        });
        h.onEachTick(() -> {
            if (h.getTick() > 3 && h.getTick() < 90 && h.getTick() % 10 == 0) {
                hurt(medic, medic.damageSources().cactus(), 0.5f);
                hurt(player, player.damageSources().cactus(), 0.5f);
                h.assertTrue(Treatments.underWay(medic), "being hurt stopped the surgery at tick " + h.getTick());
            }
        });
        h.runAtTickTime(Drugs.get(KIT).useTicks() + 10, () -> {
            h.assertFalse(Treatments.underWay(medic), "the surgery did not end");
            h.assertTrue(!body.disabled(Part.LEFT_LEG) && !body.reduced(Part.LEFT_LEG) && other.getDamageValue() == 1,
                    "hurt all along, the surgery should still have brought the leg back, whole: " + body);
            leave(player);
            leave(medic);
            h.succeed();
        });
    }

    /**
     * On a bed a part that lost some of its maximum to surgery off one is something to operate on: a kit, by the button or
     * in hand, gives it all of it back (its health as it was, filling up from there); a sound part is nothing to operate
     * on. Off the bed the same part is not.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void bedSurgeryGivesTheMaxBack(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.reduce(Part.LEFT_LEG, 0.5f);
        body.reduce(Part.RIGHT_ARM, 0.35f);
        float leg = body.hp(Part.LEFT_LEG);
        h.assertTrue(near(body.max(Part.LEFT_LEG), body.fullMax(Part.LEFT_LEG) / 2) && near(leg, body.max(Part.LEFT_LEG)), "the leg was not cut to half: " + body);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        player.getInventory().setItem(3, kit);
        is(h, Treatments.request(player, player.getId(), 3, Part.LEFT_LEG), "apoc_medical.drug.needs_bed", "a leg short of its max, off a bed");
        bed(h);
        lie(h, player, FOOT);
        is(h, operate(player, player, Part.ABDOMEN), "apoc_medical.surgery.nothing_here", "a sound abdomen, on the bed");
        is(h, operate(player, player, Part.LEFT_LEG), null, "a leg short of its max, on the bed");
        h.runAtTickTime(Drugs.get(KIT).useTicks() + 5, () -> {
            h.assertTrue(!body.reduced(Part.LEFT_LEG) && near(body.hp(Part.LEFT_LEG), leg) && kit.getDamageValue() == 1,
                    "the leg should have all its max back, its health as it was, a charge spent: " + body);
            h.assertTrue(body.reduced(Part.RIGHT_ARM), "the arm was given its max back too: " + body);
            inHand(h, player, kit);
            h.assertTrue(!body.reduced(Part.RIGHT_ARM) && kit.getDamageValue() == 2, "in hand on the bed, the arm should have its max back: " + body);
            leave(player);
            h.succeed();
        });
    }

    /**
     * What surgery off a bed took is the body's: saved and read back, sent to the client (the part's whole maximum beside
     * the one now), kept through extraction, and gone with the body at death (a new one on respawn).
     */
    @GameTest(template = EMPTY)
    public static void lostMaxStaysUntilDeath(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.reduce(Part.LEFT_LEG, 0.35f);
        body.reduce(Part.LEFT_LEG, 0.35f);
        float kept = body.kept(Part.LEFT_LEG);
        h.assertTrue(near(kept, 0.4225f), "two cuts of 35% should leave 42.25%, left " + kept);
        Body copy = new Body();
        copy.deserializeNBT(h.getLevel().registryAccess(), body.serializeNBT(h.getLevel().registryAccess()));
        h.assertTrue(near(copy.kept(Part.LEFT_LEG), kept) && !copy.reduced(Part.RIGHT_LEG), "saved and read back, the cut was not kept: " + copy);
        dev.apoc.medical.net.BodyState.PartState state = dev.apoc.medical.net.BodySync.part(body, Part.LEFT_LEG);
        h.assertTrue(state.reduced() && near(state.full(), 10) && near(state.max(), body.max(Part.LEFT_LEG)) && near(dev.apoc.medical.client.HudMath.lostShare(state), 0.5775f),
                "the client is not told of the cut: " + state);
        h.assertFalse(dev.apoc.medical.net.BodySync.part(body, Part.RIGHT_LEG).reduced(), "an untouched leg shows a cut");
        dev.apoc.lib.service.MedicalApi.get().extracted(player);
        h.assertTrue(near(Bodies.of(player).kept(Part.LEFT_LEG), kept), "extracting gave the max back: " + Bodies.of(player));
        hurt(player, player.damageSources().genericKill(), Float.MAX_VALUE);
        h.assertTrue(player.isDeadOrDying(), "the player did not die");
        ServerPlayer back = player.server.getPlayerList().respawn(player, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
        h.assertFalse(Bodies.of(back).reduced(Part.LEFT_LEG), "the cut outlived death: " + Bodies.of(back));
        leave(back);
        h.succeed();
    }

    /** Anyone near operates on whoever lies there, with a kit of their own, and no longer once either is gone. */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void othersOperate(GameTestHelper h) {
        ServerPlayer patient = lying(h), medic = survivor(h);
        Body body = Bodies.of(patient);
        body.set(Part.LEFT_LEG, 0);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        medic.getInventory().setItem(0, kit);
        is(h, operate(patient, patient, Part.LEFT_LEG), "apoc_medical.surgery.no_kit", "the patient, with a kit only on the medic");
        Vec3 near = medic.position();
        is(h, operate(medic, patient, Part.LEFT_LEG), null, "someone else");
        medic.moveTo(near.add(8, 0, 0));
        h.runAtTickTime(3, () -> {
            h.assertFalse(Treatments.underWay(medic), "walking off did not stop it");
            is(h, operate(medic, patient, Part.LEFT_LEG), "apoc_medical.treat.out_of_reach", "someone eight blocks off");
            medic.moveTo(near);
            is(h, operate(medic, patient, Part.LEFT_LEG), null, "someone else, back again");
        });
        h.runAtTickTime(220, () -> {
            h.assertTrue(body.fraction(Part.LEFT_LEG) > 0.05f, "the leg was not operated on: " + body);
            h.assertTrue(kit.getDamageValue() == 1, "the medic's kit should have one charge spent, not " + kit.getDamageValue());
            leave(patient);
            leave(medic);
            h.succeed();
        });
    }

    /** One at a time lies on a bed, on either half of it, at its head, in the pose for it; getting up puts it off again. */
    @GameTest(template = EMPTY)
    public static void lyingDown(GameTestHelper h) {
        ServerPlayer one = survivor(h), two = survivor(h);
        bed(h);
        lie(h, one, HEAD);
        tick(one);
        h.assertTrue(Lying.is(one) && one.getPose() == Pose.SLEEPING && !one.isSleeping(), "not lying: " + one.getPose());
        Vec3 at = h.absoluteVec(new Vec3(HEAD.getX() + 0.5, HEAD.getY() + 0.6875, HEAD.getZ() + 0.5));
        h.assertTrue(one.position().distanceTo(at) < 0.01, "lying at " + one.position() + ", not " + at);
        h.assertTrue(one.getBedOrientation() == Direction.SOUTH, "lying the wrong way: " + one.getBedOrientation());
        lie(h, two, FOOT);
        h.assertFalse(Lying.is(two), "two on one bed");
        one.stopRiding();
        tick(one);
        h.assertTrue(one.getPose() == Pose.STANDING && one.getForcedPose() == null, "up, and still lying: " + one.getPose());
        lie(h, two, FOOT);
        h.assertTrue(Lying.is(two), "the bed was not free again");
        leave(one);
        leave(two);
        h.succeed();
    }

    /** Going down, being moved, sneaking, dying and the bed's going all end it, and nothing is left behind. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void gettingUp(GameTestHelper h) {
        ServerPlayer downed = survivor(h), moved = survivor(h), sent = survivor(h), sneaking = survivor(h), dying = survivor(h), bedless = survivor(h);
        bed(h);
        lie(h, downed, FOOT);
        Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
        h.assertFalse(Lying.is(downed), "down, and still lying");
        lie(h, downed, FOOT);
        h.assertFalse(Lying.is(downed), "a downed player lay down");
        lie(h, moved, FOOT);
        h.assertTrue(Lying.is(moved), "the bed was not free");
        moved.teleportTo(h.getLevel(), moved.getX() + 2, moved.getY(), moved.getZ(), 0, 0);
        h.assertFalse(Lying.is(moved), "moved, and still lying");
        lie(h, sneaking, FOOT);
        sneaking.setShiftKeyDown(true);
        h.runAtTickTime(4, () -> {
            h.assertFalse(Lying.is(sneaking), "sneaking, and still lying");
            lie(h, sent, FOOT);
            // As some mods do, leaving them on what they ride.
            sent.teleportTo(sent.getX() + 2, sent.getY(), sent.getZ());
        });
        Vec3 bedside = h.absoluteVec(new Vec3(HEAD.getX() + 2.5, HEAD.getY() + 0.6875, HEAD.getZ() + 0.5));
        h.runAtTickTime(8, () -> {
            h.assertTrue(!Lying.is(sent) && sent.position().distanceTo(bedside) < 0.1, "sent off, and still lying, or brought back: " + sent.position());
            lie(h, dying, FOOT);
            hurt(dying, dying.damageSources().genericKill(), Float.MAX_VALUE);
        });
        h.runAtTickTime(12, () -> {
            h.assertFalse(Lying.is(dying), "dead, and still lying");
            lie(h, bedless, FOOT);
            h.assertTrue(Lying.is(bedless), "the bed was not free");
            h.setBlock(FOOT, Blocks.AIR);
        });
        h.runAtTickTime(16, () -> {
            h.assertBlockPresent(Blocks.AIR, HEAD);
            h.assertFalse(Lying.is(bedless), "the bed gone, and still lying");
            h.assertTrue(h.getLevel().getEntitiesOfClass(SurgeryBedSeat.class, h.getBounds()).isEmpty(), "a seat was left behind");
            for (ServerPlayer p : List.of(downed, moved, sent, sneaking, dying, bedless)) leave(p);
            h.succeed();
        });
    }

    /** The bed is placed as two blocks, goes as two, and drops itself once, whichever is broken; one block of old still works. */
    @GameTest(template = EMPTY)
    public static void twoBlocks(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        BlockPos foot = new BlockPos(1, 1, 0), head = new BlockPos(1, 1, 1);
        h.setBlock(new BlockPos(1, 0, 0), Blocks.STONE);
        for (BlockPos broken : List.of(foot, head)) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MedicalItems.SURGERY_BED_ITEM.get()));
            click(h, player, new BlockPos(1, 0, 0));
            h.assertBlockProperty(foot, SurgeryBedBlock.PART, BedPart.FOOT);
            h.assertBlockProperty(head, SurgeryBedBlock.PART, BedPart.HEAD);
            h.assertBlockProperty(head, SurgeryBedBlock.FACING, Direction.SOUTH);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
            player.gameMode.destroyBlock(h.absolutePos(broken));
            h.assertBlockPresent(Blocks.AIR, foot);
            h.assertBlockPresent(Blocks.AIR, head);
            List<ItemEntity> drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds());
            h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(MedicalItems.SURGERY_BED_ITEM), "broken at " + broken + ", it dropped " + drops);
            drops.forEach(ItemEntity::discard);
        }
        h.setBlock(HEAD, MedicalItems.SURGERY_BED.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        lie(h, player, HEAD);
        h.assertTrue(Lying.is(player), "a bed of one block could not be lain on");
        leave(player);
        h.succeed();
    }

    /**
     * The folding bed: one to a slot, placed as two blocks from the hand, lain on and operated on as the bed is, and taken up
     * by hand again, dropping itself once.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void foldingBed(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        BlockPos foot = new BlockPos(1, 1, 0), head = new BlockPos(1, 1, 1);
        h.setBlock(new BlockPos(1, 0, 0), Blocks.STONE);
        ItemStack folded = new ItemStack(MedicalItems.FOLDING_SURGERY_BED_ITEM.get());
        h.assertTrue(folded.getMaxStackSize() == 1, "folding beds stack to " + folded.getMaxStackSize());
        player.setItemInHand(InteractionHand.MAIN_HAND, folded);
        click(h, player, new BlockPos(1, 0, 0));
        h.assertBlockPresent(MedicalItems.FOLDING_SURGERY_BED.get(), foot);
        h.assertBlockProperty(foot, SurgeryBedBlock.PART, BedPart.FOOT);
        h.assertBlockProperty(head, SurgeryBedBlock.PART, BedPart.HEAD);
        h.assertTrue(player.getMainHandItem().isEmpty(), "placing it did not use it up");
        lie(h, player, foot);
        h.assertTrue(Lying.is(player), "nobody could lie on it");
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        player.getInventory().setItem(3, kit);
        is(h, operate(player, player, Part.LEFT_LEG), null, "on a folding bed");
        h.runAtTickTime(215, () -> {
            h.assertTrue(Math.abs(body.fraction(Part.LEFT_LEG) - 0.1f) < 0.02f && kit.getDamageValue() == 1, "no surgery on the folding bed: " + body);
            player.stopRiding();
            player.gameMode.destroyBlock(h.absolutePos(head));
            h.assertBlockPresent(Blocks.AIR, foot);
            h.assertBlockPresent(Blocks.AIR, head);
            List<ItemEntity> drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds());
            h.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(MedicalItems.FOLDING_SURGERY_BED_ITEM) && drops.getFirst().getItem().getCount() == 1,
                    "taken up by hand, it dropped " + drops);
            leave(player);
            h.succeed();
        });
    }

    /** Lying on a bed, parts recover three times as fast, for the same food; heavily hurt ones still only to half. */
    @GameTest(template = EMPTY, timeoutTicks = 150)
    public static void recoveringOnABed(GameTestHelper h) {
        ServerPlayer lying = lying(h), standing = survivor(h);
        for (ServerPlayer p : List.of(lying, standing)) {
            Body body = Bodies.of(p);
            for (Part part : Part.ALL) body.set(part, body.max(part) * (part == Part.LEFT_LEG ? 0.49f : 0.6f));
            Bodies.apply(p, body);
            p.getFoodData().setFoodLevel(20);
            p.getFoodData().setSaturation(0);
        }
        float before = Bodies.of(standing).total();
        h.runAtTickTime(85, () -> {
            float stood = Bodies.of(standing).total() - before, lay = Bodies.of(lying).total() - before;
            h.assertTrue(stood > 0 && Math.abs(lay / stood - 3) < 0.1f, "recovered " + lay + " lying and " + stood + " standing");
            h.assertTrue(lying.getFoodData().getExhaustionLevel() == standing.getFoodData().getExhaustionLevel(), "at a different cost");
            h.assertTrue(Math.abs(Bodies.of(lying).fraction(Part.LEFT_LEG) - 0.5f) < 1e-3f, "a heavily hurt leg should recover to half: " + Bodies.of(lying));
            leave(lying);
            leave(standing);
            h.succeed();
        });
    }

    /**
     * On whoever lies on a surgery bed medical items take half the time, on a folding one two thirds, whoever uses them; the
     * bed of the one who treats does nothing.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void itemsAreQuickerOnABed(GameTestHelper h) {
        ServerPlayer patient = lying(h), medic = survivor(h);
        medic.moveTo(patient.position().add(1, 0, 0));
        ItemStack bandage = new ItemStack(MedicalItems.BANDAGE.get());
        int usual = bandage.getUseDuration(medic);
        h.assertTrue(usual == 60, "a bandage takes " + usual + " off a bed");
        h.assertTrue(bandage.getUseDuration(patient) == 30, "on a bed it takes " + bandage.getUseDuration(patient));
        h.assertTrue(Drugs.useTicks(60, medic, patient) == 30 && Drugs.useTicks(60, patient, medic) == 60, "it goes by the bed of the one who treats");
        Bodies.of(patient).addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
        medic.getInventory().setItem(3, new ItemStack(MedicalItems.HEMOSTATIC_DRESSING.get()));
        is(h, Treatments.request(medic, patient.getId(), 3, Part.LEFT_ARM), null, "a dressing on one who lies there");
        int all = Drugs.get(ApocMedical.id("hemostatic_dressing")).useTicks();
        h.runAtTickTime(all / 2 - 4, () -> h.assertTrue(Treatments.underWay(medic), "it was over too soon"));
        h.runAtTickTime(all / 2 + 5, () -> {
            h.assertTrue(!Treatments.underWay(medic) && Bodies.of(patient).wound(Part.LEFT_ARM, Injuries.HEAVY_BLEED) == null, "it took more than half as long");
            patient.stopRiding();
            for (BlockPos pos : new BlockPos[] {FOOT, HEAD}) h.setBlock(pos, Blocks.AIR);
            bed(h, MedicalItems.FOLDING_SURGERY_BED.get());
            lie(h, patient, FOOT);
            h.assertTrue(Lying.is(patient) && bandage.getUseDuration(patient) == 40, "on a folding bed it takes " + bandage.getUseDuration(patient));
            leave(patient);
            leave(medic);
            h.succeed();
        });
    }

    private static final BlockPos FOOT = new BlockPos(0, 1, 0), HEAD = new BlockPos(0, 1, 1);

    /** A bed in the corner, its head to the south. */
    static void bed(GameTestHelper h) {
        bed(h, MedicalItems.SURGERY_BED.get());
    }

    private static void bed(GameTestHelper h, Block block) {
        BlockState bed = block.defaultBlockState().setValue(SurgeryBedBlock.FACING, Direction.SOUTH);
        h.setBlock(FOOT, bed.setValue(SurgeryBedBlock.PART, BedPart.FOOT));
        h.setBlock(HEAD, bed.setValue(SurgeryBedBlock.PART, BedPart.HEAD));
    }

    /** Uses the block at {@code pos}, as a player does who lies down on it. */
    private static void lie(GameTestHelper h, ServerPlayer player, BlockPos pos) {
        click(h, player, pos);
    }

    private static void click(GameTestHelper h, ServerPlayer player, BlockPos pos) {
        BlockPos at = h.absolutePos(pos);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false);
        if (!NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, at, hit)).isCanceled()) {
            player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        }
    }

    /** A player on a bed. */
    static ServerPlayer lying(GameTestHelper h) {
        bed(h);
        ServerPlayer player = survivor(h);
        lie(h, player, FOOT);
        return player;
    }

    private static void tick(ServerPlayer player) {
        player.tickCount++;
        player.doTick();
    }

    /** Got up from being downed, with the lethal wound. */
    private static Body lethal(ServerPlayer player) {
        Body body = Bodies.of(player);
        Downed.enter(player, body, player.damageSources().generic());
        Downed.revive(player, null);
        return body;
    }

    /** A whole use of {@code kit} in {@code player}'s hand: begun (where it goes is decided then) and done at once. */
    private static void inHand(GameTestHelper h, ServerPlayer player, ItemStack kit) {
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        kit.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        kit.finishUsingItem(h.getLevel(), player);
        player.stopUsingItem();
    }

    /** The surgery button, pressed by {@code user} on {@code patient}'s {@code part}. */
    static @Nullable Component operate(ServerPlayer user, ServerPlayer patient, @Nullable Part part) {
        return Treatments.operate(user, patient.getId(), part);
    }

    private static void is(GameTestHelper h, @Nullable Component refusal, @Nullable String key, String what) {
        String found = refusal == null ? null : key(refusal);
        h.assertTrue(java.util.Objects.equals(found, key), "operating on " + what + ": expected " + key + ", got " + found);
    }

    private static String key(Component text) {
        return text.getContents() instanceof TranslatableContents t ? t.getKey() : text.getString();
    }

    /**
     * One not a player who is up (a sheep stands in for a companion) lies down on a surgery bed by herself (lib 1.32.0
     * {@code MedicalApi#lieOnSurgeryBed}), awake, and stays; the bed reads as hers ({@code surgeryBed}: its head, its way,
     * taken), and no second lies on it (nor is moved onto it), nor one out of reach. A player uses a kit on her there (the surgery button, as on
     * the medical screen): her leg at zero comes back, a charge spent, and she still lies there, up.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void oneAwakeOnTheBedIsOperatedOn(GameTestHelper h) {
        bed(h);
        net.minecraft.world.entity.animal.Sheep sheep = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.SHEEP, new Vec3(1.5, 1, 1.5));
        net.minecraft.world.entity.animal.Sheep second = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.SHEEP, new Vec3(1.5, 1, 2.5));
        net.minecraft.world.entity.animal.Sheep far = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.SHEEP, new Vec3(7.5, 1, 7.5));
        ServerPlayer medic = survivor(h);
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        medic.getInventory().setItem(0, kit);
        BlockPos foot = h.absolutePos(FOOT), head = h.absolutePos(HEAD);
        dev.apoc.lib.service.MedicalApi api = dev.apoc.lib.service.MedicalApi.get();
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    Body body = Bodies.of(sheep);
                    body.set(Part.LEFT_LEG, 0);
                    Bodies.apply(sheep, body);
                    h.assertFalse(Downed.is(sheep), "the sheep is down");
                    dev.apoc.lib.service.MedicalApi.SurgeryBed free = api.surgeryBed(h.getLevel(), foot);
                    h.assertTrue(free != null && free.head().equals(head) && free.facing() == Direction.SOUTH && !free.taken(), "the bed read as " + free);
                    h.assertTrue(api.surgeryBed(h.getLevel(), foot.east(3)) == null, "a surgery bed where there is none");
                    h.assertFalse(api.lieOnSurgeryBed(far, foot), "one out of reach lay down on it");
                    h.assertTrue(api.lieOnSurgeryBed(sheep, foot) && api.onSurgeryBed(sheep) && Lying.is(sheep), "she did not lie down on it");
                    h.assertTrue(api.surgeryBed(h.getLevel(), head).taken(), "with her on it, the bed is not taken");
                    Vec3 stood = second.position();
                    h.assertFalse(api.lieOnSurgeryBed(second, foot), "a second lay down on a bed taken");
                    h.assertTrue(second.position().equals(stood) && !second.isPassenger(), "refused a bed taken, the second was moved onto it");
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    h.assertTrue(api.onSurgeryBed(sheep) && !Downed.is(sheep), "lying down up, she got off by herself");
                    is(h, Treatments.operate(medic, sheep.getId(), Part.LEFT_LEG), null, "one lying awake on the bed");
                })
                .thenIdle(Drugs.get(KIT).useTicks() + 10)
                .thenExecute(() -> {
                    Body body = Bodies.of(sheep);
                    h.assertTrue(!body.disabled(Part.LEFT_LEG) && body.fraction(Part.LEFT_LEG) > 0.05f, "her leg was not brought back: " + body);
                    h.assertTrue(kit.getDamageValue() == 1, "the kit's charges spent: " + kit.getDamageValue());
                    h.assertTrue(api.onSurgeryBed(sheep), "operated on, she was put off the bed");
                    sheep.stopRiding();
                    sheep.discard();
                    second.discard();
                    far.discard();
                    leave(medic);
                })
                .thenSucceed();
    }

    /**
     * One not a player (a companion; a sheep stands in) with a surgery kit operates on another (lib 1.26.0 {@code MedicalApi#plan}
     * and {@code use}, with the bed: 1.32.0): off the bed a leg at zero is brought back short of 35% of its maximum (the
     * lead, 2026-12-19); on the bed, the maximum given back.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void oneNotAPlayerOperatesOnAndOffTheBed(GameTestHelper h) {
        bed(h);
        net.minecraft.world.entity.animal.Sheep patient = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.SHEEP, new Vec3(1.5, 1, 1.5));
        net.minecraft.world.entity.animal.Sheep medic = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.SHEEP, new Vec3(1.5, 1, 0.5));
        ItemStack kit = new ItemStack(MedicalItems.SURGERY_KIT.get());
        dev.apoc.lib.service.MedicalApi api = dev.apoc.lib.service.MedicalApi.get();
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    Body body = Bodies.of(patient);
                    body.set(Part.LEFT_LEG, 0);
                    Bodies.apply(patient, body);
                    h.assertTrue(api.plan(medic, patient, kit) != null, "off the bed, a kit has nothing for a leg at zero");
                    h.assertTrue(api.use(medic, patient, kit), "the kit was not used on her off the bed");
                    Body after = Bodies.of(patient);
                    h.assertTrue(!after.disabled(Part.LEFT_LEG) && near(after.kept(Part.LEFT_LEG), 0.65f), "off the bed, her leg is not back short of 35%: " + after);
                    h.assertTrue(api.plan(medic, patient, kit) == null, "off the bed, a kit has something for a leg short of its max");
                    h.assertTrue(api.lieOnSurgeryBed(patient, h.absolutePos(FOOT)), "she did not lie down on the bed");
                    h.assertTrue(api.plan(medic, patient, kit) != null, "on the bed, a kit has nothing for her leg short of its max");
                    h.assertTrue(api.use(medic, patient, kit), "the kit was not used on her on the bed");
                    h.assertFalse(Bodies.of(patient).reduced(Part.LEFT_LEG), "on the bed, her leg did not get its max back: " + Bodies.of(patient));
                    patient.stopRiding();
                    patient.discard();
                    medic.discard();
                })
                .thenSucceed();
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    private static void is(GameTestHelper h, Drugs.Choice choice, String key, String what) {
        h.assertTrue(choice instanceof Drugs.Nothing n && key(n.reason()).equals(key), what + ": expected " + key + ", got " + choice);
    }
}
