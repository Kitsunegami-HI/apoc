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
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/**
 * Using a drug from an inventory slot on a chosen part, on oneself or anyone near (#135, {@link Treatments}): the checks
 * and their reasons, the use running on the server's clock, what stops it, what the patient is told, and the drug going
 * on and the item being spent only at the end. Requests are made as the packet handler makes them.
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
        refused(h, Treatments.request(player, player.getId(), 3, Part.RIGHT_LEG), "apoc_medical.drug.nothing_here", "a bandage on an unhurt leg");
        h.assertFalse(Treatments.underWay(player), "a refused use started");
        starts(h, Treatments.request(player, player.getId(), 3, Part.LEFT_ARM), "a bandage on the bleeding arm");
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
     * far, a user who is dead or a spectator, and a downed one acting at all (the downed whitelist, through the lib's
     * action event). A body drug (herbal tea) goes on the person whichever part it is put on.
     */
    @GameTest(template = EMPTY)
    public static void refusals(GameTestHelper h) {
        ServerPlayer player = survivor(h), ghost = survivor(h), dead = survivor(h);
        ServerPlayer far = survivor(h);
        far.moveTo(h.absoluteVec(new Vec3(1.5, 1, 7.5)));
        for (ServerPlayer p : List.of(player, far)) Bodies.of(p).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        player.getInventory().setItem(0, new ItemStack(Items.DIRT));
        player.getInventory().setItem(1, new ItemStack(MedicalItems.TOURNIQUET.get()));
        player.getInventory().setItem(2, new ItemStack(MedicalItems.HERBAL_TEA.get()));
        for (ServerPlayer p : List.of(player, ghost)) p.getInventory().setItem(4, new ItemStack(MedicalItems.BANDAGE.get()));
        refused(h, Treatments.request(player, player.getId(), 0, Part.CHEST), "apoc_medical.treat.not_a_drug", "dirt");
        refused(h, Treatments.request(player, player.getId(), 99, Part.CHEST), "apoc_medical.treat.not_a_drug", "slot 99");
        refused(h, Treatments.request(player, player.getId(), 1, Part.CHEST), "apoc_medical.drug.wrong_part", "a tourniquet on the chest");
        refused(h, Treatments.request(player, far.getId(), 4, Part.LEFT_LEG), "apoc_medical.treat.out_of_reach", "a bandage on someone six blocks off");
        ghost.setGameMode(GameType.SPECTATOR);
        refused(h, Treatments.request(ghost, player.getId(), 4, Part.LEFT_LEG), "apoc_medical.treat.out_of_reach", "a spectator's bandage");
        dead.kill();
        // As with keepInventory on.
        dead.getInventory().setItem(4, new ItemStack(MedicalItems.BANDAGE.get()));
        refused(h, Treatments.request(dead, player.getId(), 4, Part.LEFT_LEG), "apoc_medical.treat.out_of_reach", "a dead player's bandage");
        starts(h, Treatments.request(player, player.getId(), 2, Part.HEAD), "herbal tea put on the head");
        Treatments.cancel(player);
        h.assertFalse(Treatments.underWay(player), "cancelling did not stop the use");
        Downed.enter(player, Bodies.of(player), player.damageSources().generic());
        refused(h, Treatments.request(player, player.getId(), 4, Part.LEFT_LEG), "apoc_medical.downed.refused", "a downed player using the screen");
        for (ServerPlayer p : List.of(player, ghost, dead, far)) leave(p);
        h.succeed();
    }

    /**
     * Anyone near is treated, up or downed, without being asked, squad mate or not (the rescue's squad rule is the
     * rescue's alone): their bleeds stop, and the bandages come out of the users' slots.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void anyoneNear(GameTestHelper h) {
        ServerPlayer one = survivor(h), two = survivor(h);
        ServerPlayer up = near(h), downed = near(h);
        for (ServerPlayer p : List.of(up, downed)) Bodies.of(p).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        for (ServerPlayer p : List.of(one, two)) p.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
        MedicalConfig.with(MedicalConfig.RESCUE_SQUAD_ONLY, true, () -> {
            starts(h, Treatments.request(one, up.getId(), 0, Part.LEFT_LEG), "a bandage on someone up");
            starts(h, Treatments.request(two, downed.getId(), 0, Part.LEFT_LEG), "a bandage on someone down");
        });
        h.runAtTickTime(DONE, () -> {
            for (ServerPlayer p : List.of(up, downed)) {
                h.assertTrue(Bodies.of(p).wound(Part.LEFT_LEG, Injuries.LIGHT_BLEED) == null, "a patient's bleed was not stopped");
            }
            for (ServerPlayer p : List.of(one, two)) h.assertTrue(p.getInventory().getItem(0).getCount() == 1, "a bandage was not spent");
            for (ServerPlayer p : List.of(one, two, up, downed)) leave(p);
            h.succeed();
        });
    }

    /**
     * A use stops, spending nothing, when the patient goes out of reach, when the drug leaves its slot, and when the user
     * goes down. Being hurt does not stop it, the user or the patient (the lead, 2026-12-19).
     */
    @GameTest(template = EMPTY)
    public static void stops(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        ServerPlayer patient = near(h);
        Bodies.of(patient).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get(), 2));
        starts(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_LEG), "the first use");
        patient.moveTo(h.absoluteVec(new Vec3(1.5, 1, 7.5)));
        h.runAtTickTime(2, () -> {
            h.assertFalse(Treatments.underWay(medic), "the use went on with the patient six blocks off");
            patient.moveTo(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
            starts(h, Treatments.request(medic, patient.getId(), 0, Part.LEFT_LEG), "the second use");
            medic.getInventory().setItem(5, medic.getInventory().removeItemNoUpdate(0));
        });
        h.runAtTickTime(4, () -> {
            h.assertFalse(Treatments.underWay(medic), "the use went on with the bandage moved out of its slot");
            starts(h, Treatments.request(medic, patient.getId(), 5, Part.LEFT_LEG), "the third use");
            hurt(medic, medic.damageSources().generic(), 1);
            hurt(patient, patient.damageSources().generic(), 1);
            h.assertTrue(Treatments.underWay(medic), "being hurt, the medic or the patient, stopped the use");
            Downed.enter(medic, Bodies.of(medic), medic.damageSources().generic());
            h.assertFalse(Treatments.underWay(medic), "going down did not stop the use");
            h.assertTrue(medic.getInventory().getItem(5).getCount() == 2, "a stopped use spent a bandage");
            h.assertTrue(Bodies.of(patient).wound(Part.LEFT_LEG, Injuries.LIGHT_BLEED) != null, "a stopped use treated the bleed");
            leave(medic);
            leave(patient);
            h.succeed();
        });
    }

    /**
     * Doing anything else stops a use, whether or not it comes to anything: striking, hitting and using a block, using
     * an item in the air and on an entity, and (the next tick) sprinting.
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
        acts.forEach((what, act) -> {
            starts(h, Treatments.request(player, player.getId(), 5, Part.LEFT_ARM), "before " + what);
            act.run();
            h.assertFalse(Treatments.underWay(player), what + " did not stop the use");
        });
        starts(h, Treatments.request(player, player.getId(), 5, Part.LEFT_ARM), "before sprinting");
        player.setSprinting(true);
        h.runAtTickTime(3, () -> {
            h.assertFalse(Treatments.underWay(player), "sprinting did not stop the use");
            leave(player);
            leave(other);
            h.succeed();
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
        starts(h, Treatments.request(owner, owner.getId(), 0, Part.LEFT_ARM), "the owner's bandage");
        machine.attack(other);
        machine.interactOn(other, InteractionHand.MAIN_HAND);
        machine.gameMode.useItem(machine, h.getLevel(), machine.getMainHandItem(), InteractionHand.MAIN_HAND);
        h.assertTrue(Treatments.underWay(owner), "a machine stopped its owner's bandaging");
        owner.attack(other);
        h.assertFalse(Treatments.underWay(owner), "the owner's own blow did not");
        leave(owner);
        leave(other);
        h.succeed();
    }

    /**
     * Two treating the same player: the patient is told of each by who it is, so one ending is not taken for the other;
     * one who leaves the server is told of as ended too.
     */
    @GameTest(template = EMPTY)
    public static void patientIsToldOfEach(GameTestHelper h) {
        ServerPlayer one = survivor(h), two = survivor(h);
        ServerPlayer patient = near(h);
        Bodies.of(patient).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        for (ServerPlayer p : List.of(one, two)) p.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get()));
        ChannelAttributes.getOrCreateAdHocChannels(patient.connection.getConnection()).add(TreatPackets.Under.TYPE.id());
        told(patient);
        Treatments.request(one, patient.getId(), 0, Part.LEFT_LEG);
        Treatments.request(two, patient.getId(), 0, Part.LEFT_LEG);
        expectTold(h, patient, List.of(one.getId(), two.getId()), BANDAGE, "both starting");
        Treatments.cancel(one);
        expectTold(h, patient, List.of(one.getId()), 0, "the first stopping");
        leave(two);
        h.runAtTickTime(3, () -> {
            expectTold(h, patient, List.of(two.getId()), 0, "the second leaving the server");
            leave(one);
            leave(patient);
            h.succeed();
        });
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
        starts(h, Treatments.request(player, player.getId(), 12, Part.LEFT_ARM), "a field kit on the hurt arm");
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

    /** Death handlers must see the remaining stack before anyone takes it for drops or a corpse. */
    @GameTest(template = EMPTY, timeoutTicks = 80)
    public static void fatalAntidoteAlreadySpent(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.ABDOMEN, 0);
        Downed.enter(player, body, player.damageSources().generic());
        Downed.revive(player, null);
        body.setStabilized(true);
        player.getInventory().setItem(3, new ItemStack(MedicalItems.ANTIDOTE.get(), 2));
        starts(h, Treatments.request(player, player.getId(), 3, Part.ABDOMEN), "antidote on oneself");
        h.assertTrue(player.getInventory().getItem(3).getCount() == 2, "spent the drug before finishing");
        int[] atDeath = {-1};
        Consumer<LivingDeathEvent> listener = event -> {
            if (event.getEntity() == player) atDeath[0] = player.getInventory().getItem(3).getCount();
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingDeathEvent.class, listener);
        h.runAtTickTime(Drugs.get(ApocMedical.id("antidote")).useTicks() + 3, () -> {
            NeoForge.EVENT_BUS.unregister(listener);
            h.assertTrue(player.isDeadOrDying() && atDeath[0] == 1, "antidotes at death: " + atDeath[0]);
            leave(player);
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
        starts(h, Treatments.request(player, player.getId(), 7, Part.LEFT_LEG), "a tourniquet on its own limb");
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

    /** The uses {@code player}'s client was told of since the last call; other packets are lost. */
    private static List<TreatPackets.Under> told(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<TreatPackets.Under> out = new ArrayList<>();
        for (Object m; (m = channel.readOutbound()) != null; ) {
            if (m instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof TreatPackets.Under under) out.add(under);
        }
        return out;
    }

    private static void expectTold(GameTestHelper h, ServerPlayer patient, List<Integer> users, int length, String what) {
        List<TreatPackets.Under> told = told(patient);
        h.assertTrue(told.stream().map(TreatPackets.Under::user).toList().equals(users) && told.stream().allMatch(u -> u.length() == length),
                what + ": the patient should be told " + length + " ticks by " + users + ", was told " + told);
    }

    private static void starts(GameTestHelper h, @Nullable Component refusal, String what) {
        h.assertTrue(refusal == null, what + " should start, was refused: " + refusal);
    }

    private static void refused(GameTestHelper h, @Nullable Component refusal, String key, String what) {
        h.assertTrue(refusal != null && refusal.getContents() instanceof TranslatableContents t && t.getKey().equals(key),
                what + " should be refused with " + key + ", got " + refusal);
    }
}
