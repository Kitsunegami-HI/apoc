package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Overdose;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.TreatPackets;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * Using a drug from an inventory slot on a chosen part, on oneself or someone near (#135, {@link Treatments}): the
 * checks and their reasons, someone who is up agreeing first (to that drug and no other), the use running on the
 * server's clock, what stops it, what the patient is told, and the drug going on and the item being spent only at the end. Requests are made as the packet handler makes them.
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
     * Someone who is up is asked first: nothing starts until they agree; once they have, the same medic goes on with that
     * drug without asking, but not with another. While a request is open, asking again sends them nothing. Saying no
     * starts nothing, and the one who asked cannot ask again at once.
     */
    @GameTest(template = EMPTY)
    public static void upAsksFirst(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer patient = near(h);
        ServerPlayer other = survivor(h);
        other.moveTo(h.absoluteVec(new Vec3(0.5, 1, 2.5)));
        Bodies.of(patient).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        medic.getInventory().setItem(1, new ItemStack(MedicalItems.HERBAL_DRESSING.get(), 2));
        other.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        listen(patient);
        for (int i = 0; i < 3; i++) {
            expect(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.ASKED, "apoc_medical.treat.asking", "asking");
        }
        List<TreatPackets.Asked> asked = sent(patient, TreatPackets.Asked.class);
        h.assertTrue(asked.size() == 1 && asked.getFirst().user() == medic.getId() && asked.getFirst().item() == MedicalItems.BANDAGE.get(),
                "asked three times over, the patient should see one request, for the bandage; saw " + asked);
        h.assertFalse(Treatments.underWay(medic), "the use started before they agreed");
        Treatments.answer(patient, medic.getId(), true);
        h.assertTrue(Treatments.underWay(medic), "agreeing did not start the use");
        Treatments.cancel(medic);
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "the bandage again, having agreed");
        Treatments.cancel(medic);
        expect(h, Treatments.request(medic, patient.getId(), 1, Part.LEFT_ARM), Treatments.Kind.ASKED, null, "another drug, having agreed to the bandage");
        expect(h, Treatments.request(other, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.ASKED, null, "someone else asking");
        Treatments.answer(patient, other.getId(), false);
        h.assertFalse(Treatments.underWay(other), "saying no started the use");
        Treatments.answer(patient, other.getId(), true);
        h.assertFalse(Treatments.underWay(other), "an answer to a request already answered started the use");
        expect(h, Treatments.request(other, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.REFUSED, "apoc_medical.treat.wait", "asking again after a no");
        leave(medic);
        leave(patient);
        leave(other);
        h.succeed();
    }

    /**
     * Agreeing is to the drug one was shown: swapped for another in its slot meanwhile, it is refused, and the yes is
     * worth nothing for either drug.
     */
    @GameTest(template = EMPTY)
    public static void agreesToWhatWasShown(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer patient = near(h);
        Bodies.of(patient).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get()));
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.ASKED, null, "asking with a bandage");
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.PAINKILLER.get()));
        Treatments.answer(patient, medic.getId(), true);
        h.assertFalse(Treatments.underWay(medic), "the patient agreed to a bandage and is given a painkiller");
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.ASKED, null, "the painkiller, never agreed to");
        Treatments.answer(patient, medic.getId(), false);
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get()));
        Treatments.Outcome again = Treatments.request(medic, patient.getId(), 0, Part.LEFT_ARM);
        h.assertTrue(again.kind() != Treatments.Kind.STARTED, "a yes to a drug that was swapped out let it through later");
        leave(medic);
        leave(patient);
        h.succeed();
    }

    /**
     * Nobody is overdosed by someone else without a say (#152). Up: a dose that brings the load to severe (100) is asked
     * about every time, a yes to the same drug a moment ago or not, the patient told which stage it brings; below it, one
     * yes goes on counting. A yes is to the stage shown: the load gone up since, they are asked again. A drug that adds
     * no load is not asked about for the load already there, and what one takes oneself is one's own affair.
     */
    @GameTest(template = EMPTY)
    public static void severeLoadAsksEveryTime(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer patient = near(h);
        Body body = Bodies.of(patient);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        for (ServerPlayer p : List.of(medic, patient)) p.getInventory().setItem(0, new ItemStack(MedicalItems.PAINKILLER.get(), 8));
        medic.getInventory().setItem(1, new ItemStack(MedicalItems.BANDAGE.get(), 8));
        listen(patient);
        // A painkiller is 15.
        body.setDrugLoad(80);
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.HEAD), Treatments.Kind.ASKED, null, "the first painkiller, to 95");
        Treatments.answer(patient, medic.getId(), true);
        Treatments.cancel(medic);
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.HEAD), Treatments.Kind.STARTED, null, "the second, to 95, having agreed");
        Treatments.cancel(medic);
        sent(patient, TreatPackets.Asked.class);
        body.setDrugLoad(90);
        for (int i = 0; i < 2; i++) {
            expect(h, Treatments.request(medic, patient.getId(), 0, Part.HEAD), Treatments.Kind.ASKED, null, "a painkiller to 105");
            expectStages(h, patient, Overdose.SEVERE);
            h.assertFalse(Treatments.underWay(medic), "a painkiller to 105 started unasked");
            Treatments.answer(patient, medic.getId(), true);
            h.assertTrue(Treatments.underWay(medic), "agreeing to a painkiller to 105 did not start it");
            Treatments.cancel(medic);
        }
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.HEAD), Treatments.Kind.ASKED, null, "a painkiller to 105 again");
        expectStages(h, patient, Overdose.SEVERE);
        body.setDrugLoad(120);
        Treatments.answer(patient, medic.getId(), true);
        h.assertFalse(Treatments.underWay(medic), "a yes to 105 was taken for a yes to 135");
        expectStages(h, patient, Overdose.LETHAL);
        Treatments.answer(patient, medic.getId(), true);
        h.assertTrue(Treatments.underWay(medic), "agreeing to 135 did not start it");
        Treatments.cancel(medic);
        expect(h, Treatments.request(medic, patient.getId(), 1, Part.LEFT_ARM), Treatments.Kind.ASKED, null, "a bandage");
        Treatments.answer(patient, medic.getId(), true);
        Treatments.cancel(medic);
        expect(h, Treatments.request(medic, patient.getId(), 1, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "another bandage at a load of 120");
        Treatments.cancel(medic);
        expect(h, Treatments.request(patient, patient.getId(), 0, Part.HEAD), Treatments.Kind.STARTED, null, "one's own painkiller to 135");
        leave(medic);
        leave(patient);
        h.succeed();
    }

    /**
     * A downed player, who is not asked, is not given a dose that would kill them, not even having agreed while up; unless
     * overdoses do not kill, and up to there they are treated all the same.
     */
    @GameTest(template = EMPTY)
    public static void downedAreNotFedToDeath(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer downed = near(h);
        Body body = Bodies.of(downed);
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.PAINKILLER.get(), 8));
        // Agreed to while up, a lethal dose and all.
        body.setDrugLoad(120);
        expect(h, Treatments.request(medic, downed.getId(), 0, Part.HEAD), Treatments.Kind.ASKED, null, "a lethal painkiller to someone up");
        Downed.enter(downed, body, downed.damageSources().generic());
        Treatments.answer(downed, medic.getId(), true);
        h.assertFalse(Treatments.underWay(medic), "a yes from when they were up let a lethal dose through once they were down");
        expect(h, Treatments.request(medic, downed.getId(), 0, Part.HEAD), Treatments.Kind.REFUSED, "apoc_medical.treat.would_kill", "a lethal painkiller");
        MedicalConfig.with(MedicalConfig.OVERDOSE_KILLS, false, () ->
                expect(h, Treatments.request(medic, downed.getId(), 0, Part.HEAD), Treatments.Kind.STARTED, null, "a painkiller while overdoses do not kill"));
        Treatments.cancel(medic);
        body.setDrugLoad(110);
        expect(h, Treatments.request(medic, downed.getId(), 0, Part.HEAD), Treatments.Kind.STARTED, null, "a painkiller to 125");
        leave(medic);
        leave(downed);
        h.succeed();
    }

    /**
     * The load counts at the end too. Two medics give a downed player each a dose that would not kill alone: the first
     * goes in, the second is kept.
     */
    @GameTest(template = EMPTY, timeoutTicks = 80)
    public static void twoAtOnceDoNotKill(GameTestHelper h) {
        ServerPlayer one = survivor(h), two = survivor(h);
        ServerPlayer downed = near(h);
        Body body = Bodies.of(downed);
        Downed.enter(downed, body, downed.damageSources().generic());
        for (ServerPlayer p : List.of(one, two)) {
            p.getInventory().setItem(0, new ItemStack(MedicalItems.PAINKILLER.get()));
            expect(h, Treatments.request(p, downed.getId(), 0, Part.HEAD), Treatments.Kind.STARTED, null, "a painkiller");
        }
        // To 120, then 135: set for the last tick alone, as a severe load has symptoms of its own meanwhile.
        onLastTick(h, one, () -> load(downed, 105));
        whenDone(h, one, () -> {
            int left = count(one, MedicalItems.PAINKILLER.get()) + count(two, MedicalItems.PAINKILLER.get());
            h.assertTrue(left == 1, "of two painkillers that kill together one should be kept, " + left + " were");
            h.assertTrue(downed.isAlive() && Math.abs(body.drugLoad() - 120) < 1, "the load should be 120, is " + body.drugLoad());
            for (ServerPlayer p : List.of(one, two, downed)) leave(p);
        });
    }

    /** The same for someone up: a yes while the dose was harmless does not cover it once the load has gone up. */
    @GameTest(template = EMPTY, timeoutTicks = 80)
    public static void loadGoneUpMeanwhile(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer patient = near(h);
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.PAINKILLER.get()));
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.HEAD), Treatments.Kind.ASKED, null, "a painkiller");
        Treatments.answer(patient, medic.getId(), true);
        onLastTick(h, medic, () -> load(patient, 90));
        whenDone(h, medic, () -> {
            h.assertTrue(count(medic, MedicalItems.PAINKILLER.get()) == 1, "agreed to at a load of 0, the painkiller went in at 90");
            h.assertTrue(Math.abs(Bodies.of(patient).drugLoad() - 90) < 1, "the load should be 90, is " + Bodies.of(patient).drugLoad());
            leave(medic);
            leave(patient);
        });
    }

    /** A machine acting in its owner's name (a fake player with their id, as Create's deployer is) does not stop the owner's use. */
    @GameTest(template = EMPTY)
    public static void machinesDoNotStopTheirOwner(GameTestHelper h) {
        ServerPlayer owner = survivor(h);
        ServerPlayer other = near(h);
        Bodies.of(owner).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        owner.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get()));
        FakePlayer machine = FakePlayerFactory.get(h.getLevel(), owner.getGameProfile());
        h.assertTrue(machine.getUUID().equals(owner.getUUID()), "the test's machine does not have its owner's id");
        machine.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        expect(h, Treatments.request(owner, owner.getId(), 0, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "the owner's bandage");
        machine.attack(other);
        machine.interactOn(other, InteractionHand.MAIN_HAND);
        machine.gameMode.useItem(machine, h.getLevel(), machine.getMainHandItem(), InteractionHand.MAIN_HAND);
        shot(h, machine);
        machine.hurt(machine.damageSources().generic(), 1);
        h.assertTrue(Treatments.underWay(owner), "a machine stopped its owner's bandaging");
        owner.attack(other);
        h.assertFalse(Treatments.underWay(owner), "the owner's own blow did not");
        leave(owner);
        leave(other);
        h.succeed();
    }

    /**
     * A yes that comes when the medic has begun something else (a bandage in hand, a use from the screen) leaves them to
     * it: nothing starts, and the yes counts when they ask again.
     */
    @GameTest(template = EMPTY)
    public static void lateYesLeavesTheMedicToIt(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer patient = near(h);
        for (ServerPlayer p : List.of(medic, patient)) Bodies.of(p).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        medic.getInventory().setItem(1, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        medic.getInventory().setItem(2, new ItemStack(MedicalItems.HERBAL_DRESSING.get(), 2));
        ItemStack inHand = new ItemStack(MedicalItems.BANDAGE.get());
        medic.setItemInHand(InteractionHand.OFF_HAND, inHand);

        expect(h, Treatments.request(medic, patient.getId(), 1, Part.LEFT_ARM), Treatments.Kind.ASKED, null, "a bandage");
        inHand.use(h.getLevel(), medic, InteractionHand.OFF_HAND);
        h.assertTrue(medic.isUsingItem(), "the medic's own bandage did not start");
        Treatments.answer(patient, medic.getId(), true);
        h.assertTrue(medic.isUsingItem() && !Treatments.underWay(medic), "a late yes broke off the bandage in the medic's hand");
        medic.stopUsingItem();
        expect(h, Treatments.request(medic, patient.getId(), 1, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "the bandage, agreed to meanwhile");
        Treatments.cancel(medic);

        expect(h, Treatments.request(medic, patient.getId(), 2, Part.LEFT_ARM), Treatments.Kind.ASKED, null, "a dressing");
        expect(h, Treatments.request(medic, medic.getId(), 1, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "the medic's own bandage from the screen");
        listen(patient);
        Treatments.answer(patient, medic.getId(), true);
        h.assertTrue(Treatments.underWay(medic) && sent(patient, TreatPackets.Under.class).isEmpty(), "a late yes broke off the use from the screen");
        leave(medic);
        leave(patient);
        h.succeed();
    }

    /**
     * Cancelling takes back what one has asked as well: the patient no longer sees it, and their yes starts nothing. It
     * cannot be asked again at once, or that would be a way to ask over and over.
     */
    @GameTest(template = EMPTY)
    public static void cancellingTakesTheRequestBack(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer patient = near(h);
        Bodies.of(patient).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get()));
        listen(patient);
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.ASKED, null, "a bandage");
        Treatments.cancel(medic);
        List<TreatPackets.Asked> seen = sent(patient, TreatPackets.Asked.class);
        h.assertTrue(seen.size() == 2 && seen.get(0).seconds() > 0 && seen.get(1).seconds() == 0 && seen.get(1).user() == medic.getId(),
                "the patient should see a request and its being taken back, saw " + seen);
        Treatments.answer(patient, medic.getId(), true);
        h.assertFalse(Treatments.underWay(medic), "a yes to a request taken back started the use");
        expect(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.REFUSED, "apoc_medical.treat.wait", "asking again at once");
        leave(medic);
        leave(patient);
        h.succeed();
    }

    /** The dead and spectators treat nobody, and do not get as far as asking. */
    @GameTest(template = EMPTY)
    public static void deadAndSpectatorsDoNot(GameTestHelper h) {
        ServerPlayer ghost = survivor(h), dead = survivor(h);
        ServerPlayer patient = near(h);
        Bodies.of(patient).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        ghost.setGameMode(GameType.SPECTATOR);
        dead.kill();
        for (ServerPlayer p : List.of(ghost, dead)) p.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get()));
        h.assertFalse(dead.isAlive(), "the test's dead player is alive");
        expect(h, Treatments.request(ghost, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.REFUSED, "apoc_medical.treat.refused", "a spectator");
        expect(h, Treatments.request(dead, patient.getId(), 0, Part.LEFT_ARM), Treatments.Kind.REFUSED, "apoc_medical.treat.refused", "a dead player");
        leave(ghost);
        leave(dead);
        leave(patient);
        h.succeed();
    }

    /**
     * Doing anything else stops a use, whether or not it comes to anything: striking, hitting and using a block, using
     * an item in the air and on an entity, a shot of theirs in the air however it was fired (a gun's included), and (the
     * next tick) sprinting. Someone else's shot does not.
     */
    @GameTest(template = EMPTY)
    public static void actingStops(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        ServerPlayer other = near(h);
        Bodies.of(player).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        player.getInventory().setItem(5, new ItemStack(MedicalItems.BANDAGE.get()));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        BlockPos floor = h.absolutePos(new BlockPos(1, 0, 1));
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false);
        ItemStack stick = player.getMainHandItem();
        Map<String, Runnable> acts = new LinkedHashMap<>();
        acts.put("striking", () -> player.attack(other));
        acts.put("hitting a block", () -> player.gameMode.handleBlockBreakAction(floor, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                Direction.UP, h.getLevel().getMaxBuildHeight(), 0));
        acts.put("using a block", () -> player.gameMode.useItemOn(player, h.getLevel(), stick, InteractionHand.MAIN_HAND, hit));
        acts.put("using an item", () -> player.gameMode.useItem(player, h.getLevel(), stick, InteractionHand.MAIN_HAND));
        acts.put("using an entity", () -> player.interactOn(other, InteractionHand.MAIN_HAND));
        acts.put("shooting", () -> shot(h, player));
        acts.forEach((what, act) -> {
            expect(h, Treatments.request(player, player.getId(), 5, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "before " + what);
            act.run();
            h.assertFalse(Treatments.underWay(player), what + " did not stop the use");
        });
        expect(h, Treatments.request(player, player.getId(), 5, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "before sprinting");
        shot(h, other);
        h.assertTrue(Treatments.underWay(player), "someone else's shot stopped the use");
        player.setSprinting(true);
        h.runAtTickTime(3, () -> {
            h.assertFalse(Treatments.underWay(player), "sprinting did not stop the use");
            leave(player);
            leave(other);
            h.succeed();
        });
    }

    /** An arrow of {@code owner}'s put straight into the level, with no bow used: as a gun's mod puts its bullets. */
    private static void shot(GameTestHelper h, ServerPlayer owner) {
        Arrow arrow = new Arrow(EntityType.ARROW, h.getLevel());
        arrow.setOwner(owner);
        arrow.setPos(h.absoluteVec(new Vec3(1.5, 2.8, 1.5)));
        arrow.setNoGravity(true);
        h.getLevel().addFreshEntity(arrow);
        arrow.discard();
    }

    /**
     * Two treating the same downed player: the patient is told of each by who it is, so one ending is not taken for the
     * other; one who leaves the server is told of as ended too.
     */
    @GameTest(template = EMPTY)
    public static void patientIsToldOfEach(GameTestHelper h) {
        ServerPlayer one = survivor(h), two = survivor(h);
        ServerPlayer downed = near(h);
        Bodies.of(downed).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
        for (ServerPlayer p : List.of(one, two)) p.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get()));
        listen(downed);
        Treatments.request(one, downed.getId(), 0, Part.LEFT_LEG);
        Treatments.request(two, downed.getId(), 0, Part.LEFT_LEG);
        expectTold(h, downed, List.of(one.getId(), two.getId()), BANDAGE, "both starting");
        Treatments.cancel(one);
        expectTold(h, downed, List.of(one.getId()), 0, "the first stopping");
        leave(two);
        expectTold(h, downed, List.of(two.getId()), 0, "the second leaving the server");
        leave(one);
        leave(downed);
        h.succeed();
    }

    /** The last use of a field kit, not in hand: it goes, with the sound and the crumbs of a thing worn out. */
    @GameTest(template = EMPTY, timeoutTicks = 120)
    public static void kitBreaks(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_ARM, body.max(Part.LEFT_ARM) / 2);
        ItemStack kit = new ItemStack(MedicalItems.FIELD_KIT.get());
        kit.setDamageValue(kit.getMaxDamage() - 1);
        player.getInventory().setItem(12, kit);
        List<SoundEvent> heard = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> listener = e -> {
            if (e.getLevel() == h.getLevel() && e.getSound() != null && e.getPosition().distanceToSqr(player.position()) < 1) heard.add(e.getSound().value());
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayLevelSoundEvent.AtPosition.class, listener);
        expect(h, Treatments.request(player, player.getId(), 12, Part.LEFT_ARM), Treatments.Kind.STARTED, null, "a field kit on the hurt arm");
        ((EmbeddedChannel) player.connection.getConnection().channel()).releaseOutbound();
        h.runAtTickTime(Drugs.get(ApocMedical.id("field_kit")).useTicks() + 3, () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            h.assertTrue(player.getInventory().getItem(12).isEmpty(), "the kit's last use did not use it up");
            h.assertTrue(heard.contains(SoundEvents.ITEM_BREAK), "the kit broke without a sound: " + heard);
            boolean crumbs = false;
            EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
            for (Object m; (m = channel.readOutbound()) != null; ) {
                crumbs |= m instanceof ClientboundLevelParticlesPacket p && p.getParticle() instanceof ItemParticleOption o
                        && o.getItem().is(MedicalItems.FIELD_KIT.get());
            }
            h.assertTrue(crumbs, "the kit broke without its crumbs");
            leave(player);
            h.succeed();
        });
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

    /** Runs {@code what} on the server tick {@code user}'s use is about to be done in. */
    private static void onLastTick(GameTestHelper h, ServerPlayer user, Runnable what) {
        h.onEachTick(() -> {
            int[] done = Treatments.progress(user);
            if (done != null && done[0] == done[1] - 1) what.run();
        });
    }

    /** Runs {@code check} once {@code user}'s use is done, and passes if it does. */
    private static void whenDone(GameTestHelper h, ServerPlayer user, Runnable check) {
        boolean[] over = {false};
        h.onEachTick(() -> {
            if (over[0] || Treatments.underWay(user)) return;
            over[0] = true;
            check.run();
            h.succeed();
        });
    }

    /** Gives a player a drug load, its symptoms' dice set so that none strikes on the tick it is there. */
    private static void load(ServerPlayer player, float load) {
        player.getRandom().setSeed(1);
        Bodies.of(player).setDrugLoad(load);
    }

    private static int count(ServerPlayer player, Item item) {
        return player.getInventory().countItem(item);
    }

    /** The one request the patient has had since they were last looked at is to bring them to overdose {@code stage}. */
    private static void expectStages(GameTestHelper h, ServerPlayer patient, int stage) {
        List<TreatPackets.Asked> asked = sent(patient, TreatPackets.Asked.class);
        h.assertTrue(asked.size() == 1 && asked.getFirst().stage() == stage, "the patient should see one request, to stage " + stage + "; saw " + asked);
    }

    /** From here on the test player's connection takes the packets to the client, as a real one would, for {@link #sent}. */
    private static void listen(ServerPlayer player) {
        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection())
                .addAll(List.of(TreatPackets.Asked.TYPE.id(), TreatPackets.Under.TYPE.id()));
        sent(player, TreatPackets.Asked.class);
    }

    /** The packets of a kind sent to {@code player} since the last call; those of other kinds are lost. */
    private static <T> List<T> sent(ServerPlayer player, Class<T> kind) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<T> out = new ArrayList<>();
        for (Object m; (m = channel.readOutbound()) != null; ) {
            if (m instanceof ClientboundCustomPayloadPacket packet && kind.isInstance(packet.payload())) out.add(kind.cast(packet.payload()));
        }
        return out;
    }

    private static void expectTold(GameTestHelper h, ServerPlayer patient, List<Integer> users, int length, String what) {
        List<TreatPackets.Under> told = sent(patient, TreatPackets.Under.class);
        h.assertTrue(told.stream().map(TreatPackets.Under::user).toList().equals(users) && told.stream().allMatch(u -> u.length() == length),
                what + ": the patient should be told " + length + " ticks by " + users + ", was told " + told);
    }

    private static void expect(GameTestHelper h, Treatments.Outcome outcome, Treatments.Kind kind, @Nullable String key, String what) {
        h.assertTrue(outcome.kind() == kind, what + ": expected " + kind + ", got " + outcome);
        if (key != null) h.assertTrue(key.equals(key(outcome.reason())), what + ": expected " + key + ", got " + key(outcome.reason()));
    }

    private static @Nullable String key(@Nullable Component c) {
        return c != null && c.getContents() instanceof TranslatableContents t ? t.getKey() : null;
    }
}
