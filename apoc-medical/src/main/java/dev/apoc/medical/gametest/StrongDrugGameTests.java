package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Preset;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dependence;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.illness.Illnesses;
import dev.apoc.medical.illness.Suffering;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.injury.Bleeding;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Limbs;
import dev.apoc.medical.miasma.Miasma;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.net.TreatPackets;
import dev.apoc.medical.scan.Scan;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/** Move the dose clock by hand, keeping the actual use, damage and aftermath paths. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class StrongDrugGameTests {
    private static final String EMPTY = "gametest/empty";

    private static void use(GameTestHelper h, ServerPlayer player, String name) {
        h.assertTrue(Drugs.administer(player, ApocMedical.id(name)) == Drugs.Result.USED, "could not use " + name);
    }

    private static void age(ServerPlayer player, int age) {
        Body body = Bodies.of(player);
        body.drugs().getFirst().setAge(age);
        Drugs.work(player, body);
    }

    private static void close(GameTestHelper h, double expected, double actual) {
        h.assertTrue(Math.abs(expected - actual) < 0.001, "expected " + expected + ", got " + actual);
    }

    @GameTest(template = EMPTY)
    public static void toleranceAndTheScanner(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Dependence d = body.dependence();
        var source = player.createCommandSourceStack().withPermission(2);
        player.server.getCommands().performPrefixedCommand(source, "apoc_medical addiction @s analgesic 36");
        h.assertTrue(Scan.of(1, body).clear(), "a level below dependence showed");
        use(h, player, "painkiller");
        age(player, 160);
        close(h, 40, d.all().get("analgesic").level());
        close(h, 1.4, Drugs.painRelief(body));
        d.set("analgesic", 80);
        close(h, 1, Drugs.painRelief(body));
        close(h, 1, Drugs.level(body, Drug.EffectTypes.DROWSY, null));
        d.set("analgesic", 20);
        d.set("other", 40);
        body.setDrugLoad(0);
        Scan result = Scan.of(1, body);
        h.assertTrue(!result.clear() && result.addictions().equals(List.of("analgesic", "other")), "scanned as " + result);
        h.assertTrue(Scan.addiction("analgesic").getContents() instanceof TranslatableContents line
                && line.getKey().equals("apoc_medical.scan.addiction"), "missing diagnosis");
        h.assertTrue(Scan.addiction("other").getContents() instanceof TranslatableContents unknown
                && unknown.getArgs()[0] instanceof Component name && name.getString().equals("other"), "unknown class lost its name");
        d.advance(1, kind -> Drugs.working(body, kind));
        close(h, 2, Drugs.painRelief(body));
        h.assertTrue(Scan.of(1, body).addictions().equals(List.of("other")), "not free under 20");
        player.server.getCommands().performPrefixedCommand(source, "apoc_medical cure @s");
        h.assertTrue(d.all().isEmpty(), "cure left dependence");
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void withdrawalAndSedation(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Dependence d = body.dependence();
        d.set("analgesic", 40);
        use(h, player, "painkiller");
        age(player, 160);
        d.advance(6000, kind -> Drugs.working(body, kind));
        h.assertTrue(Illnesses.symptoms(body).isEmpty(), "withdrawal on a working dose");
        age(player, 6760);
        d.advance(5999, kind -> Drugs.working(body, kind));
        h.assertTrue(Illnesses.symptoms(body).isEmpty(), "withdrawal too soon");
        d.advance(1, kind -> Drugs.working(body, kind));
        h.assertTrue(Illnesses.symptoms(body).equals(Map.of(Symptom.ACHES, 1, Symptom.TREMOR, 1)), "mild withdrawal");
        h.assertFalse(Illnesses.catchable().contains(Illnesses.WITHDRAWAL) || !body.illnesses().isEmpty(), "caught withdrawal");
        player.tickCount = 20;
        player.getFoodData().setExhaustion(0);
        Suffering.tick(player, body);
        close(h, 0.02, player.getFoodData().getExhaustionLevel());
        d.set("analgesic", 90);
        h.assertTrue(Illnesses.symptoms(body).equals(Map.of(Symptom.ACHES, 2, Symptom.TREMOR, 2, Symptom.NAUSEA, 1)), "bad withdrawal");
        Suffering.tick(player, body);
        close(h, 0.06, player.getFoodData().getExhaustionLevel());
        double attack = player.getAttributeValue(Attributes.ATTACK_SPEED);
        use(h, player, "sedative");
        Conditions.applyDebuffs(player);
        h.assertTrue(Illnesses.symptoms(body).isEmpty(), "withdrawal still felt");
        close(h, 1, BodySync.state(player, body).feel().symptoms().drowsy());
        close(h, 0.85 * attack, player.getAttributeValue(Attributes.ATTACK_SPEED));
        body.setDrugLoad(75);
        h.assertTrue(Illnesses.level(body, Symptom.TREMOR) == 0, "overdose still shakes the hands");
        body.set(Part.LEFT_ARM, 0);
        h.assertTrue(Limbs.tremor(body) == 0 && Limbs.dropChance(body, Part.LEFT_ARM) == 0, "injured arm still trembles");
        age(player, 6000);
        h.assertTrue(Illnesses.level(body, Symptom.TREMOR) > 0 && Limbs.tremor(body) > 0, "tremor did not return");
        body.setDrugLoad(0);
        h.assertTrue(Illnesses.stage(body, Illnesses.WITHDRAWAL) == 2, "sedative cured withdrawal");
        use(h, player, "painkiller");
        h.assertTrue(Illnesses.stage(body, Illnesses.WITHDRAWAL) == 0, "another dose gave no relief");
        close(h, 94, d.all().get("analgesic").level());
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void dependenceAtDeath(GameTestHelper h) {
        for (Preset preset : Preset.values()) MedicalConfig.with(MedicalConfig.PRESET, preset, () -> {
            ServerPlayer player = survivor(h);
            Dependence d = Bodies.of(player).dependence();
            use(h, player, "painkiller");
            h.assertTrue(d.all().isEmpty() == (preset == Preset.CASUAL), "wrong switch for " + preset);
            if (preset != Preset.CASUAL) {
                d.set("analgesic", 40);
                d.set("analgesic", 25);
            }
            hurt(player, player.damageSources().genericKill(), Float.MAX_VALUE);
            ServerPlayer again = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
            Dependence now = Bodies.of(again).dependence();
            if (preset == Preset.HARDCORE) close(h, 0.7, now.strength(List.of("analgesic")));
            else h.assertTrue(now.all().isEmpty(), "habit survived death on " + preset);
            leave(again);
        });
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void drugsInteractOnlyWhileWorking(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        use(h, player, "painkiller");
        use(h, player, "sedative");
        close(h, 35, body.drugLoad());
        age(player, 160);
        use(h, player, "sedative");
        close(h, 65, body.drugLoad());
        use(h, player, "painkiller");
        close(h, 87.5, body.drugLoad());
        body.drugs().clear();
        body.setDrugLoad(0);
        use(h, player, "stimulant");
        use(h, player, "adrenaline");
        close(h, 75, body.drugLoad());
        close(h, 0.15, Drugs.level(body, Drug.EffectTypes.SPEED, null));
        body.drugs().clear();
        body.setDrugLoad(0);
        use(h, player, "stimulant");
        use(h, player, "sedative");
        close(h, 50, body.drugLoad());
        close(h, 0, Drugs.level(body, Drug.EffectTypes.SPEED, null));
        close(h, 0, Drugs.level(body, Drug.EffectTypes.CALM, null));
        close(h, 1, Drugs.level(body, Drug.EffectTypes.DROWSY, null));
        age(player, 3600);
        close(h, 1, Drugs.level(body, Drug.EffectTypes.CALM, null));
        h.assertTrue(Drugs.exhausted(body), "sedative cancelled an aftermath");
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void refusedCourseStopsOnlyThePredictedHand(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        ChannelAttributes.getOrCreateAdHocChannels(player.connection.getConnection()).add(TreatPackets.StopUse.TYPE.id());
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        ItemStack course = new ItemStack(MedicalItems.DETOX_COURSE.get());
        player.setItemInHand(InteractionHand.OFF_HAND, course);
        course.use(h.getLevel(), player, InteractionHand.OFF_HAND);
        TreatPackets.StopUse stop = null;
        for (Object m; (m = channel.readOutbound()) != null; ) {
            if (m instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof TreatPackets.StopUse p) stop = p;
        }
        h.assertTrue(stop != null && stop.hand() == InteractionHand.OFF_HAND, "no correction for the refused hand");
        // Stand in for the client, which already began the use before the reply arrived.
        player.startUsingItem(InteractionHand.OFF_HAND);
        h.assertTrue(player.isUsingItem(), "no use to stop");
        stop.stop(player);
        h.assertFalse(player.isUsingItem() || course.isEmpty(), "the refused course continued or was spent");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MedicalItems.PAINKILLER.get()));
        player.startUsingItem(InteractionHand.MAIN_HAND);
        stop.stop(player);
        h.assertTrue(player.isUsingItem(), "the other hand was stopped");
        player.stopUsingItem();
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void courseRefusedAtTheEndSaysWhy(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Dependence d = Bodies.of(player).dependence();
        d.set("analgesic", 0.01);
        ItemStack course = new ItemStack(MedicalItems.DETOX_COURSE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, course);
        course.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        h.assertTrue(player.isUsingItem(), "course never started");
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.releaseOutbound();
        d.advance(course.getUseDuration(player), kind -> false);
        course.finishUsingItem(h.getLevel(), player);
        boolean told = false;
        for (Object m; (m = channel.readOutbound()) != null; ) {
            if (m instanceof ClientboundSystemChatPacket chat && chat.overlay() && chat.content().getContents() instanceof TranslatableContents line
                    && line.getKey().equals("apoc_medical.drug.no_course")) told = true;
        }
        h.assertTrue(told && course.getCount() == 1 && d.all().isEmpty(), "refusal at completion lost its reason or spent the course");
        player.stopUsingItem();
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void aCourseLastsADay(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Dependence d = body.dependence();
        ItemStack courses = new ItemStack(MedicalItems.DETOX_COURSE.get(), 2);
        courses.finishUsingItem(h.getLevel(), player);
        h.assertTrue(courses.getCount() == 2, "spent one with no dependence");
        d.set("arcane", 20);
        d.set("analgesic", 85);
        d.advance(6000, kind -> Drugs.working(body, kind));
        courses.finishUsingItem(h.getLevel(), player);
        courses.finishUsingItem(h.getLevel(), player);
        h.assertTrue(courses.getCount() == 1, "repeat course");
        close(h, 57.5, d.all().get("analgesic").level());
        close(h, 17.5, d.all().get("arcane").level());
        Body saved = new Body();
        saved.deserializeNBT(h.getLevel().registryAccess(), body.serializeNBT(h.getLevel().registryAccess()));
        h.assertTrue(saved.dependence().all().equals(d.all()), "course or clock lost");
        saved.dependence().advance(23999, kind -> Drugs.working(saved, kind));
        h.assertTrue(Illnesses.stage(saved, Illnesses.WITHDRAWAL) == 0, "withdrawal during course");
        saved.dependence().advance(1, kind -> Drugs.working(saved, kind));
        h.assertTrue(Illnesses.stage(saved, Illnesses.WITHDRAWAL) == 1, "course never ended");
        use(h, player, "painkiller");
        age(player, 160);
        close(h, 0, Drugs.painRelief(body));
        close(h, 1, Drugs.level(body, Drug.EffectTypes.DROWSY, null));
        close(h, 15, body.drugLoad());
        new ItemStack(Items.MILK_BUCKET).finishUsingItem(h.getLevel(), player);
        use(h, player, "purifying_core");
        close(h, 0, Drugs.painRelief(body));
        close(h, 61.5, d.all().get("analgesic").level());
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void detoxifiesAtACost(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setDrugLoad(65);
        use(h, player, "antidote");
        close(h, 25, body.drugLoad());
        close(h, 9, body.hp(Part.ABDOMEN));
        close(h, 4, player.getFoodData().getFoodLevel());
        use(h, player, "antidote");
        close(h, 0, body.drugLoad());
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void theMixtureAndTheAir(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        for (Part p : Part.ALL) body.set(p, 1);
        Bodies.apply(player, body);
        float total = body.total();
        use(h, player, "healing_mixture");
        Miasma.second(player, body, 0);
        h.assertTrue(Illnesses.level(body, Symptom.DIZZINESS) == 1, "no dizziness");
        Miasma.second(player, body, 80);
        h.assertTrue(Illnesses.level(body, Symptom.DIZZINESS) == 2, "no vertigo in miasma");
        Miasma.second(player, body, 0);
        h.assertTrue(Illnesses.level(body, Symptom.DIZZINESS) == 1, "still in miasma");
        for (int t = 1; t < 20; t++) age(player, t);
        close(h, 2, body.total() - total);
        for (int t = 20; t <= 300; t++) age(player, t);
        for (Part p : Part.ALL) close(h, body.max(p) / 2, body.hp(p));
        close(h, 28.5, body.total() - total);
        h.assertTrue(body.drugs().isEmpty(), "mixture still working");
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void takingAnotherDrugDoesNotTickEarlierDoses(GameTestHelper h) {
        ServerPlayer player = survivor(h), medic = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_ARM, 2);
        Bodies.apply(player, body);
        use(h, player, "healing_mixture");
        float healed = body.total();
        use(h, player, "painkiller");
        close(h, healed, body.total());
        h.assertTrue(Drugs.administer(medic, player, ApocMedical.id("sedative"), Part.CHEST) == Drugs.Result.USED, "second treatment failed");
        close(h, healed, body.total());
        use(h, player, "healing_mixture");
        close(h, healed, body.total());
        age(player, 1);
        close(h, healed + 0.1, body.total());
        body.drugs().clear();
        body.addWound(Part.RIGHT_LEG, Injuries.HEAVY_BLEED, 1);
        use(h, player, "tourniquet");
        float leg = body.hp(Part.RIGHT_LEG);
        use(h, player, "painkiller");
        h.assertTrue(body.hp(Part.RIGHT_LEG) == leg, "a new dose drained the limb again");
        leave(medic);
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void theScreenShowsTheDamageButOnlyThePenaltiesFelt(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.set(Part.LEFT_LEG, 0);
        body.set(Part.LEFT_ARM, 0);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        Bodies.apply(player, body);
        use(h, player, "adrenaline");
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        BodyState.STREAM_CODEC.encode(buf, BodySync.state(player, body));
        BodyState seen = BodyState.STREAM_CODEC.decode(buf);
        buf.release();
        var leg = seen.parts().get(Part.LEFT_LEG.ordinal());
        h.assertTrue(leg.disabled() && leg.has(Injuries.FRACTURE) && !leg.limpOrTremor(), "wrong leg details on adrenaline");
        h.assertTrue(seen.parts().get(Part.LEFT_ARM.ordinal()).limpOrTremor(), "adrenaline hid the tremor");
        age(player, 3600);
        h.assertTrue(BodySync.part(body, Part.LEFT_LEG).limpOrTremor(), "limp did not return");
        use(h, player, "sedative");
        var arm = BodySync.part(body, Part.LEFT_ARM);
        h.assertTrue(arm.disabled() && !arm.limpOrTremor(), "wrong arm details on sedative");
        h.assertTrue(BodySync.part(body, Part.LEFT_LEG).limpOrTremor(), "sedative hid the limp");
        age(player, 6000);
        h.assertTrue(BodySync.part(body, Part.LEFT_ARM).limpOrTremor(), "tremor did not return");
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void adrenalineAlone(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        double walk = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        body.set(Part.LEFT_LEG, 0);
        body.set(Part.RIGHT_LEG, 0);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        Downed.enter(player, body, player.damageSources().generic());
        Bodies.apply(player, body);
        ItemStack shot = new ItemStack(MedicalItems.ADRENALINE.get());
        h.assertTrue(shot.getUseDuration(player) == 30, "wrong time when down");
        shot.finishUsingItem(h.getLevel(), player);
        h.assertTrue(shot.isEmpty() && !body.downed() && body.lethal() && !body.stabilized(), "not a rescue");
        h.assertTrue(TestEvents.seen(player).equals(List.of("down", "revive")) && TestEvents.revivedBy(player) == null, "revival event");
        close(h, body.max(Part.CHEST) * Downed.REVIVED_CHEST, body.hp(Part.CHEST));
        close(h, 45, body.drugLoad());
        Conditions.applyDebuffs(player);
        close(h, 0, Conditions.pain(body));
        close(h, walk, player.getAttributeValue(Attributes.MOVEMENT_SPEED));
        h.assertTrue(Conditions.canSprint(player) && Limbs.limp(body) == 0 && !body.cannotStand(), "bad legs still count");
        float before = body.total();
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.PAIN) == null && body.wound(Part.RIGHT_LEG, Injuries.PAIN) == null, "pain before jumping");
        Limbs.strain(player);
        close(h, before, body.total());
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.PAIN) == null && body.wound(Part.RIGHT_LEG, Injuries.PAIN) == null, "a jump left strain pain");
        age(player, 1200);
        h.assertTrue(Drugs.exhausted(body) && Conditions.pain(body) > 0 && Limbs.cannotStand(body), "no crash");
        body.dependence().set("stimulant", 50);
        MedicalConfig.with(MedicalConfig.WITHDRAWAL_AFTER, 1, () -> {
            body.dependence().advance(20, kind -> Drugs.working(body, kind));
            h.assertTrue(Illnesses.stage(body, Illnesses.WITHDRAWAL) == 1, "aftermath kept withdrawal away");
        });
        age(player, 3599);
        h.assertTrue(Drugs.exhausted(body), "crash ended early");
        age(player, 3600);
        h.assertFalse(Drugs.exhausted(body), "crash lasted too long");
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void anotherMayInjectTheUnconscious(GameTestHelper h) {
        ServerPlayer medic = survivor(h), patient = survivor(h);
        Body body = Bodies.of(patient);
        body.set(Part.HEAD, 0);
        Downed.enter(patient, body, patient.damageSources().generic(), true);
        Bodies.apply(patient, body);
        var id = ApocMedical.id("adrenaline");
        h.assertTrue(Drugs.administer(patient, id) == Drugs.Result.NOTHING && body.unconscious(), "self rescue while unconscious");
        h.assertTrue(Drugs.administer(medic, patient, id, Part.CHEST) == Drugs.Result.USED && body.hp(Part.HEAD) > 0
                && body.lethal() && !body.downed() && TestEvents.revivedBy(patient) == null, "did not get up as after rescue");
        Downed.hold(patient, body);
        h.assertTrue(Drugs.administer(patient, id) == Drugs.Result.NOTHING, "held patient injected themselves");
        Drugs.administer(medic, patient, id, Part.CHEST);
        h.assertTrue(body.held() && body.downed(), "a shot released a held patient");
        leave(patient);
        leave(medic);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void aStrongPainkillerLeavesTheFracture(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        double walk = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        body.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 1);
        body.addWound(Part.LEFT_ARM, Injuries.FRACTURE, 1);
        body.addWound(Part.CHEST, Injuries.BURN, 1);
        use(h, player, "strong_painkiller");
        age(player, 40);
        Conditions.applyDebuffs(player);
        close(h, 0, Conditions.pain(body));
        close(h, 0, Injuries.debuff(body, Part.LEFT_ARM));
        close(h, walk * 0.9, player.getAttributeValue(Attributes.MOVEMENT_SPEED));
        close(h, 0.18, BodySync.state(player, body).feel().symptoms().blur());
        Limbs.strain(player);
        close(h, body.max(Part.RIGHT_LEG), body.hp(Part.RIGHT_LEG));
        age(player, 4839);
        close(h, 0, Conditions.pain(body));
        age(player, 4840);
        h.assertTrue(Conditions.pain(body) > 5 && Injuries.debuff(body, Part.RIGHT_LEG) > 0, "fracture gone");
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void stimulantAndExhaustion(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        double walk = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        double attack = player.getAttributeValue(Attributes.ATTACK_SPEED);
        use(h, player, "adrenaline");
        age(player, 1200);
        use(h, player, "lifeline");
        body.drugs().getLast().setAge(6000);
        Drugs.work(player, body);
        use(h, player, "stimulant");
        h.assertFalse(Drugs.exhausted(body) || Illnesses.level(body, Symptom.WEAKNESS) > 0, "still weak or exhausted");
        Conditions.applyDebuffs(player);
        close(h, walk * 1.15, player.getAttributeValue(Attributes.MOVEMENT_SPEED));
        body.drugs().removeIf(d -> !d.drug().equals(ApocMedical.id("stimulant")));
        age(player, 3600);
        Conditions.applyDebuffs(player);
        close(h, walk * 0.75, player.getAttributeValue(Attributes.MOVEMENT_SPEED));
        close(h, attack * 0.7, player.getAttributeValue(Attributes.ATTACK_SPEED));
        h.assertFalse(Conditions.canSprint(player), "sprinting through exhaustion");
        player.tickCount = 20;
        player.getFoodData().setExhaustion(0);
        body.setDrugLoad(0);
        Suffering.tick(player, body);
        close(h, 0.05, player.getFoodData().getExhaustionLevel());
        age(player, 7199);
        h.assertTrue(Drugs.exhausted(body), "no exhaustion");
        age(player, 7200);
        h.assertFalse(Drugs.exhausted(body), "exhaustion never ended");
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void theLockLeavesOnlyUntreatedBleeds(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        body.sever(Part.RIGHT_LEG);
        body.addWound(Part.RIGHT_LEG, Injuries.HEMORRHAGE, 1);
        use(h, player, "bleeding_lock");
        float before = body.total();
        Conditions.bleed(player);
        close(h, before, body.total());
        h.assertTrue(Bleeding.worst(body) == Bleeding.NONE, "still bleeding openly");
        Drugs.administer(player, player, ApocMedical.id("bandage"), Part.LEFT_LEG);
        for (int t = 0; t < 2400; t++) Injuries.age(body);
        age(player, 2400);
        h.assertTrue(Bleeding.on(body, Part.LEFT_ARM) == Bleeding.HEAVY && body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "light bleed lost");
        h.assertTrue(Bleeding.on(body, Part.RIGHT_ARM) == Bleeding.HEAVY, "heavy bleed gone");
        h.assertTrue(Bleeding.on(body, Part.RIGHT_LEG) == Bleeding.HEMORRHAGE, "stump did not reopen");
        h.assertTrue(Bleeding.on(body, Part.LEFT_LEG) == Bleeding.NONE, "bandaged wound came back");
        close(h, 6, body.hp(Part.RIGHT_ARM));
        close(h, before - 3, body.total());
        age(player, 2401);
        close(h, before - 3, body.total());
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void aLockCannotReopenWoundsWithBleedingOff(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED, 1);
        use(h, player, "bleeding_lock");
        float before = body.total();
        MedicalConfig.without(Subsystem.BLEEDING, () -> age(player, 2400));
        age(player, 2401);
        close(h, before, body.total());
        h.assertTrue(Bleeding.on(body, Part.LEFT_ARM) == Bleeding.LIGHT && Bleeding.on(body, Part.RIGHT_ARM) == Bleeding.HEAVY,
                "the lock worsened a wound while bleeding was off");
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void creativeAtExpiryTakesNoDrugDamage(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Downed.enter(player, body, player.damageSources().generic());
        Downed.revive(player, null);
        use(h, player, "lifeline");
        body.setStabilized(true);
        float chest = body.hp(Part.CHEST);
        player.setGameMode(GameType.CREATIVE);
        age(player, 6000);
        close(h, chest, body.hp(Part.CHEST));
        h.assertFalse(body.dead() || DamagePipeline.killing(player), "creative player waiting for death");
        h.assertTrue(Illnesses.level(body, Symptom.WEAKNESS) == 2, "weakness was skipped too");
        player.setGameMode(GameType.SURVIVAL);
        age(player, 6001);
        close(h, chest, body.hp(Part.CHEST));
        age(player, 18000);
        body.addWound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED, 1);
        use(h, player, "bleeding_lock");
        float arm = body.hp(Part.RIGHT_ARM);
        player.setGameMode(GameType.CREATIVE);
        age(player, 2400);
        close(h, arm, body.hp(Part.RIGHT_ARM));
        leave(player);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void lifelinePausesButDoesNotStabilize(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Downed.enter(player, body, player.damageSources().generic());
        Downed.revive(player, null);
        int left = body.lethalTicks();
        use(h, player, "lifeline");
        age(player, 5999);
        Downed.drain(player, body);
        h.assertTrue(body.lethalTicks() == left && !body.stabilized(), "lethal clock ran or wound stabilized");
        age(player, 6000);
        h.assertTrue(player.isDeadOrDying(), "the lethal wound survived a fresh hit to the chest");
        leave(player);

        ServerPlayer up = survivor(h);
        Body well = Bodies.of(up);
        use(h, up, "lifeline");
        age(up, 6000);
        age(up, 17999);
        close(h, 10, well.hp(Part.CHEST));
        h.assertTrue(Illnesses.level(well, Symptom.WEAKNESS) == 2, "no weakness");
        age(up, 18000);
        h.assertTrue(Illnesses.level(well, Symptom.WEAKNESS) == 0, "still weak");
        leave(up);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void onlyPlayersChooseTheseDrugs(GameTestHelper h) {
        var sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(1, 1, 1));
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(sheep);
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        for (String name : List.of("adrenaline", "strong_painkiller", "stimulant", "sedative", "antidote", "detox_course",
                "healing_mixture", "bleeding_lock", "lifeline")) {
            Drug drug = Drugs.get(ApocMedical.id(name));
            ItemStack item = new ItemStack(drug.item().only().orElseThrow());
            h.assertTrue(Drugs.plan(sheep, item) == null && Drugs.planOn(sheep, player, item) == null, "companion chose " + name);
            h.assertTrue(item.is(ApocTags.Items.USABLE_WHILE_DOWNED) == List.of("adrenaline", "bleeding_lock", "lifeline").contains(name), name);
        }
        Downed.enter(sheep, body, sheep.damageSources().generic());
        Bodies.apply(sheep, body);
        Drugs.administer(player, sheep, ApocMedical.id("adrenaline"), Part.CHEST);
        h.assertTrue(!body.downed() && body.lethal() && Conditions.pain(body) == 0 && body.dependence().all().isEmpty(), "companion injection");
        Drugs.administer(player, sheep, ApocMedical.id("bleeding_lock"), Part.CHEST);
        h.assertTrue(Bleeding.worst(body) == Bleeding.NONE, "companion still bleeding");
        leave(player);
        h.succeed();
    }
}
