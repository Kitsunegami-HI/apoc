package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.illness.Suffering;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.infection.Biting;
import dev.apoc.medical.infection.Infection;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Scent;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.scan.Scan;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The infection and the scent of blood (#187, #126). The infected here are husks and their bite a damage type of the
 * tests' own, both by tag; clocks are run by hand.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class InfectionGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceKey<DamageType> BITE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("gametest/bite"));

    /** The chances: a bite, a claw by how the part it lands on bleeds, and nothing from anyone or anything else. */
    @GameTest(template = EMPTY)
    public static void whatInfects(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Husk husk = new Husk(EntityType.HUSK, h.getLevel());
        LivingEntity spider = EntityType.SPIDER.create(h.getLevel());
        DamageSource bite = bite(h, husk), claw = player.damageSources().mobAttack(husk);
        is(h, 0.3f, Infection.chance(body, bite, Part.LEFT_LEG, 1), "a bite");
        is(h, 0.15f, Infection.chance(body, bite, Part.LEFT_LEG, 0.5f), "a bite half stopped by armour");
        is(h, 0, Infection.chance(body, claw, Part.LEFT_LEG, 1), "a claw on sound skin");
        is(h, 0, Infection.chance(body, bite(h, spider), Part.LEFT_LEG, 1), "a bite from something not infected");

        body.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        is(h, 0.45f, Infection.chance(body, bite, Part.LEFT_LEG, 1), "a bite on a light bleed");
        is(h, 0.3f, Infection.chance(body, bite, Part.RIGHT_LEG, 1), "a bite on a part that does not bleed");
        is(h, 0.05f, Infection.chance(body, claw, Part.LEFT_LEG, 1), "a claw on a light bleed");
        is(h, 0, Infection.chance(body, claw, Part.RIGHT_LEG, 1), "a claw on a part that does not bleed");
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        is(h, 0.12f, Infection.chance(body, claw, Part.LEFT_LEG, 1), "a claw on a heavy bleed");
        is(h, 0.06f, Infection.chance(body, claw, Part.LEFT_LEG, 0.5f), "a claw half stopped by armour");
        is(h, 0, Infection.chance(body, player.damageSources().mobAttack(spider), Part.LEFT_LEG, 1), "a claw of something not infected");
        is(h, 0, Infection.chance(body, arrowAt(player, 0.3, 0, husk), Part.LEFT_LEG, 1), "an arrow of the infected's");
        body.drugs().add(new Dose(ApocMedical.id("tourniquet"), Part.LEFT_LEG));
        is(h, 0, Infection.chance(body, claw, Part.LEFT_LEG, 1), "a claw above which a tourniquet holds the bleeding");
        leave(player);
        h.succeed();
    }

    /** Hits roll it as they land: always at 1, never at 0, and less often the more armour stops of them. */
    @GameTest(template = EMPTY)
    public static void bitesInfect(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        DamageSource bite = bite(h, new Husk(EntityType.HUSK, h.getLevel()));
        int[] infected = new int[3];
        for (int i = 0; i < 3; i++) {
            int round = i;
            if (round == 2) wear(player, Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS);
            MedicalConfig.with(MedicalConfig.BITE_CHANCE, round == 0 ? 0.0 : 1.0, () -> {
                for (int n = 0; n < 200; n++) {
                    Body body = heal(player);
                    h.assertTrue(hurt(player, bite, 2), "the bite did not land");
                    if (body.infected()) infected[round]++;
                }
            });
        }
        h.assertTrue(infected[0] == 0, infected[0] + " of 200 bites infected at a chance of 0");
        h.assertTrue(infected[1] == 200, infected[1] + " of 200 bites infected at a chance of 1");
        // A diamond set lets 22% of a hit this size through.
        h.assertTrue(infected[2] > 15 && infected[2] < 90, infected[2] + " of 200 bites infected through a diamond set; about 44 expected");
        leave(player);
        h.succeed();
    }

    /** A second infection does not set the clock back, and one that does not show yet is not sent to the client. */
    @GameTest(template = EMPTY)
    public static void infectedOnceOnly(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        h.assertTrue(Infection.infect(player, body) && body.infection() == 0, "a first infection should start its clock");
        body.setInfection(500);
        h.assertFalse(Infection.infect(player, body), "infected twice");
        h.assertTrue(body.infection() == 500, "a second infection moved the clock: " + body.infection());
        h.assertTrue(BodySync.state(player, body).feel().symptoms().felt().isEmpty(), "an infection that does not show was sent to the client");
        leave(player);
        h.succeed();
    }

    /** Within the window a disinfectant or an antibiotic ends it; after, neither does. Spent either way. */
    @GameTest(template = EMPTY)
    public static void cleanedInTheWindow(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        for (Item drug : List.of(MedicalItems.DISINFECTANT.get(), MedicalItems.ANTIBIOTICS.get())) {
            body.setInfection(20 * 60 - 1);
            use(h, player, drug);
            h.assertFalse(body.infected(), drug + " did not end the infection in the window");
            body.setInfection(20 * 60);
            use(h, player, drug);
            h.assertTrue(body.infection() == 20 * 60, drug + " ended the infection after the window");
            Infection.cure(body);
        }
        leave(player);
        h.succeed();
    }

    /** An inhibitor leaves a carrier, whom the next infection takes at once; only a purifying core ends that. */
    @GameTest(template = EMPTY)
    public static void carriers(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        use(h, player, MedicalItems.INHIBITOR.get());
        h.assertFalse(body.carrier(), "an inhibitor made a carrier of someone who was not infected");
        body.setInfection(Infection.onset() + 2 * Infection.stage());
        use(h, player, MedicalItems.INHIBITOR.get());
        h.assertTrue(!body.infected() && body.carrier(), "an inhibitor should stop the infection and leave a carrier");
        Infection.infect(player, body);
        h.assertTrue(body.infection() == Infection.onset(), "a carrier's next infection should start at the first stage, was " + body.infection());
        use(h, player, MedicalItems.DISINFECTANT.get());
        h.assertTrue(body.infected(), "a disinfectant ended a carrier's infection");
        use(h, player, MedicalItems.PURIFYING_CORE.get());
        h.assertTrue(!body.infected() && !body.carrier(), "a purifying core should end both");
        Infection.infect(player, body);
        h.assertTrue(body.infection() == 0, "once purified, an infection should start from the beginning");
        leave(player);
        h.succeed();
    }

    /** A charm takes one infection on itself, however long after it was put on. */
    @GameTest(template = EMPTY)
    public static void charmTakesOne(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        use(h, player, MedicalItems.WARDING_CHARM.get());
        h.assertTrue(body.drugs().size() == 1, "the charm is not in effect");
        body.drugs().getFirst().setAge(1_000_000);
        h.assertFalse(Infection.infect(player, body), "infected through a charm");
        h.assertTrue(body.drugs().isEmpty(), "the charm was not used up");
        h.assertTrue(Infection.infect(player, body), "a used charm stopped a second infection");
        leave(player);
        h.succeed();
    }

    /** The stages, by the clock: nothing up to 7 minutes in, then slower, then losing health, then weak and unable to sprint, then no colour. */
    @GameTest(template = EMPTY)
    public static void stages(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        double walk = player.getAttributeValue(Attributes.MOVEMENT_SPEED), strike = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        int[] seconds = {0, 60, 300, 419, 420, 539, 540, 659, 660, 719, 720, 779};
        int[] symptoms = {0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4};
        List<Map<Symptom, Integer>> expected = List.of(Map.of(), Map.of(Symptom.FEVER, 1, Symptom.WEAKNESS, 1),
                Map.of(Symptom.FEVER, 1, Symptom.WEAKNESS, 1, Symptom.GRAY_SKIN, 1),
                Map.of(Symptom.FEVER, 1, Symptom.WEAKNESS, 2, Symptom.GRAY_SKIN, 1, Symptom.FAINTNESS, 1),
                Map.of(Symptom.FEVER, 2, Symptom.WEAKNESS, 1, Symptom.GRAY_SKIN, 1, Symptom.COLORLESS, 1));
        for (int i = 0; i < seconds.length; i++) {
            heal(player);
            body.setInfection(20 * seconds[i]);
            float before = body.total();
            // Nineteen ticks on to keep within the second, and one back to take the twentieth, which is when health goes.
            for (int t = 0; t < 20 && body.infection() < 20 * seconds[i] + 19; t++) Infection.tick(player, body);
            Suffering.tick(player, body);
            String when = seconds[i] + " s in";
            Map<Symptom, Integer> felt = BodySync.state(player, body).feel().symptoms().felt();
            h.assertTrue(felt.equals(expected.get(symptoms[i])), when + ": symptoms " + felt + ", expected " + expected.get(symptoms[i]));
            is(h, symptoms[i] == 0 ? 1 : symptoms[i] == 3 ? 0.7 : 0.85, player.getAttributeValue(Attributes.MOVEMENT_SPEED) / walk, when + ": walking speed");
            is(h, symptoms[i] == 3 ? 0.7 : 1, player.getAttributeValue(Attributes.ATTACK_DAMAGE) / strike, when + ": attack damage");
            h.assertTrue(Conditions.canSprint(player) == (symptoms[i] != 3), when + ": can sprint " + Conditions.canSprint(player));
            is(h, 0, before - body.total(), when + ": health lost before the second is up");
            if (seconds[i] == 779) break;
            Infection.tick(player, body);
            // The twentieth tick may be the first of the next stage.
            int stage = Infection.stageOf(body);
            is(h, stage == 3 || stage == 4 ? 0.25 : 0, before - body.total(), when + ": health lost in a second");
        }
        Infection.cure(body);
        Suffering.tick(player, body);
        is(h, 1, player.getAttributeValue(Attributes.MOVEMENT_SPEED) / walk, "cured: walking speed");
        leave(player);
        h.succeed();
    }

    /** At the end it kills. */
    @GameTest(template = EMPTY)
    public static void kills(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setInfection(Infection.end() - 1);
        Infection.tick(player, body);
        h.assertTrue(player.isDeadOrDying(), "the infection ran out and did not kill");
        TestEvents.Death death = TestEvents.death(player);
        h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.infection"), "died of " + death);
        leave(player);
        h.succeed();
    }

    /** In the last minute, an empty hand bites: whoever is bitten is infected, and each bite is 20 seconds more, up to two minutes. */
    @GameTest(template = EMPTY)
    public static void biting(GameTestHelper h) {
        h.getLevel().getServer().setPvpAllowed(true);
        ServerPlayer player = survivor(h), other = survivor(h);
        Body body = Bodies.of(player), bitten = Bodies.of(other);
        // Not before the last minute, and not with something in hand.
        body.setInfection(Infection.end() - 20 * 60 - 1);
        strike(player, other);
        body.setInfection(Infection.end() - 20 * 60);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
        strike(player, other);
        h.assertTrue(!bitten.infected() && body.respite() == 0, "bitten too early, or with a stick");
        player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        strike(player, other);
        h.assertTrue(bitten.infected() && body.respite() == 400, "a bite: infected " + bitten.infected() + ", " + body.respite() + " ticks more");
        Cow cow = h.spawn(EntityType.COW, new Vec3(1.5, 1, 1.5));
        strike(player, cow);
        h.assertTrue(cow.hasData(Biting.DIES_AT) && body.respite() == 800, "a cow: " + body.respite() + " ticks more");
        Husk husk = h.spawn(EntityType.HUSK, new Vec3(1.5, 1, 1.5));
        strike(player, husk);
        h.assertTrue(body.respite() == 800, "biting one of the infected helped");
        for (int i = 0; i < 5; i++) {
            cow.setHealth(cow.getMaxHealth());
            strike(player, cow);
        }
        h.assertTrue(body.respite() == 2400, "seven bites: " + body.respite() + " ticks more");
        // So much later it kills.
        body.setInfection(Infection.end() + 2398);
        Infection.tick(player, body);
        h.assertFalse(player.isDeadOrDying(), "it killed early");
        Infection.tick(player, body);
        h.assertTrue(player.isDeadOrDying(), "it did not kill in the end");
        // The cow has its ten minutes.
        cow.setHealth(cow.getMaxHealth());
        cow.setData(Biting.DIES_AT, h.getLevel().getGameTime() + 30);
        husk.discard();
        leave(player);
        leave(other);
        h.runAfterDelay(8, () -> h.assertTrue(cow.isAlive(), "the cow died early"));
        h.runAfterDelay(60, () -> {
            h.assertTrue(cow.isDeadOrDying() && cow.getLastDamageSource().is(Infection.INFECTION), "the cow lives");
            h.succeed();
        });
    }

    /** Cured in the last minute, there is nothing left of it, the time gained included. */
    @GameTest(template = EMPTY)
    public static void curedInTheLastMinute(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setInfection(Infection.end() - 100);
        Infection.prolong(body);
        Body loaded = new Body();
        loaded.deserializeNBT(h.getLevel().registryAccess(), body.serializeNBT(h.getLevel().registryAccess()));
        h.assertTrue(loaded.respite() == 400 && Infection.stageOf(loaded) == Infection.LAST, "saved as " + loaded.respite() + " ticks more");
        h.assertTrue(Scan.of(7, body).stage() == 5 && Scan.of(7, body).seconds() == 25, "scanned as " + Scan.of(7, body));
        use(h, player, MedicalItems.INHIBITOR.get());
        Infection.infect(player, body);
        h.assertTrue(body.respite() == 0, "the next infection has the last one's time");
        leave(player);
        h.succeed();
    }

    /** Blood is smelt every five seconds, as far as the worst bleed, and for half a minute after it stops. */
    @GameTest(template = EMPTY)
    public static void bloodIsSmelt(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        List<Float> smelt = new ArrayList<>();
        Consumer<NoiseEvent> listener = e -> {
            if (e.source() == player && e.kind().equals(Scent.BLOOD)) smelt.add(e.loudness());
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, NoiseEvent.class, listener);
        try {
            int now = 1;
            now = smell(player, body, now, 200);
            h.assertTrue(smelt.isEmpty(), "a player who does not bleed was smelt");
            body.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
            now = smell(player, body, now, 200);
            h.assertTrue(smelt.equals(List.of(16f, 16f)), "a light bleed, over ten seconds: " + smelt);
            smelt.clear();
            body.addWound(Part.CHEST, Injuries.HEAVY_BLEED, 1);
            now = smell(player, body, now, 100);
            h.assertTrue(smelt.equals(List.of(32f)), "a heavy bleed too, over five seconds: " + smelt);
            smelt.clear();
            body.removeWoundsIf((id, wound) -> true);
            now = smell(player, body, now, 1200);
            h.assertTrue(smelt.equals(List.of(32f, 32f, 32f, 32f, 32f, 32f)), "the minute after the bleeding stopped: " + smelt);
            smelt.clear();
            body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
            body.drugs().add(new Dose(ApocMedical.id("tourniquet"), Part.LEFT_LEG));
            smell(player, body, now, 200);
            h.assertTrue(smelt.isEmpty(), "a bleed held by a tourniquet was smelt: " + smelt);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        leave(player);
        h.succeed();
    }

    private static int smell(ServerPlayer player, Body body, int now, int ticks) {
        for (int i = 0; i < ticks; i++) Scent.tick(player, body, now++);
        return now;
    }

    private static DamageSource bite(GameTestHelper h, Entity attacker) {
        return new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BITE), attacker);
    }

    private static void use(GameTestHelper h, ServerPlayer player, Item drug) {
        ItemStack stack = new ItemStack(drug);
        stack.finishUsingItem(h.getLevel(), player);
        h.assertTrue(stack.isEmpty(), drug + " was not spent");
    }

    /** The player's body, whole again and uninfected. */
    private static Body heal(ServerPlayer player) {
        Body body = Bodies.of(player);
        body.removeWoundsIf((id, wound) -> true);
        for (Part p : Part.ALL) body.set(p, body.max(p));
        Infection.cure(body);
        Bodies.apply(player, body);
        return body;
    }

    private static void wear(ServerPlayer player, Item... pieces) {
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < slots.length; i++) player.setItemSlot(slots[i], new ItemStack(pieces[i]));
    }

    /** As a player strikes what is in front of them, past the half-second after the last hit. */
    private static void strike(ServerPlayer player, LivingEntity victim) {
        victim.invulnerableTime = 0;
        player.attack(victim);
    }

    private static void is(GameTestHelper h, double expected, double actual, String what) {
        h.assertTrue(Math.abs(expected - actual) < 1e-3, what + ": " + actual + ", expected " + expected);
    }
}
