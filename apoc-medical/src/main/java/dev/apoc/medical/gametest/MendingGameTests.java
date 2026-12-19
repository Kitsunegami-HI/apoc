package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.illness.Catching;
import dev.apoc.medical.illness.Illnesses;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.miasma.Miasma;
import dev.apoc.medical.radiation.Radiation;
import dev.apoc.medical.temperature.Temperature;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A paid treatment (lib 1.30.0 {@code MedicalApi.treatment} and {@code treat}; design doc: trade, 治疗): what it mends,
 * all at once (the parts' health, a part at zero, every injury, the lethal wound), and what it leaves (illnesses seen or
 * not, the infection, radiation and miasma, drugs and their load, the cold); nothing for one who is down, well, or has no
 * body. Sheep stand in for companions (the GameTests' own {@code #apoc_medical:gametest/has_body}).
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class MendingGameTests {
    private static final String EMPTY = "gametest/empty";

    private MendingGameTests() {}

    private static void withPlayer(GameTestHelper h, Consumer<ServerPlayer> test) {
        ServerPlayer player = survivor(h);
        try {
            test.accept(player);
        } finally {
            leave(player);
        }
        h.succeed();
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    /** Whether {@code text}, or anything it is made of, is the translation {@code key}. */
    private static boolean mentions(Component text, String key) {
        if (text.getContents() instanceof TranslatableContents t) {
            if (t.getKey().equals(key)) return true;
            for (Object arg : t.getArgs()) if (arg instanceof Component c && mentions(c, key)) return true;
        }
        for (Component sibling : text.getSiblings()) if (mentions(sibling, key)) return true;
        return false;
    }

    /** The line for {@code part}, which names it. */
    private static Optional<Component> lineFor(MedicalApi.Treatment t, Part part) {
        return t.lines().stream().filter(l -> mentions(l, "apoc_medical.part." + part.id())).findFirst();
    }

    /**
     * Hurt all over and ill besides: a part at zero, a lethal wound, five injuries on four parts; a cold that shows, typhoid
     * that does not yet, the infection, radiation, miasma, a painkiller at work and the drug load, the cold of a chill.
     * The treatment lists the wounds and mends them, every part full and nothing on any; the rest is as it was.
     */
    @GameTest(template = EMPTY)
    public static void woundsAreMendedAndTheRestStays(GameTestHelper h) {
        withPlayer(h, player -> {
            Body body = Bodies.of(player);
            body.set(Part.LEFT_LEG, 0);
            body.set(Part.RIGHT_ARM, 4);
            body.set(Part.CHEST, 5);
            body.setLethal(true);
            body.setLethalTicks(1200);
            body.setStabilized(true);
            body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
            body.addWound(Part.RIGHT_ARM, Injuries.HEAVY_BLEED, 1);
            body.addWound(Part.RIGHT_ARM, Injuries.LIGHT_BLEED, 0.5f);
            body.addWound(Part.HEAD, Injuries.BURN, 1);
            body.addWound(Part.CHEST, Injuries.PAIN, 1);
            Bodies.apply(player, body);

            body.setIllness(Catching.COLD, 20 * 300);
            body.setIllness(Catching.TYPHOID, 20);
            body.setIllness(Catching.WOUND_INFECTION, 20 * 400);
            body.setInfection(20 * 60);
            body.addDose(Radiation.RADIATION, 120);
            body.addDose(Miasma.MIASMA, 80);
            body.drugs().add(new Dose(ApocMedical.id("painkiller"), null));
            body.setDrugLoad(35);
            body.setCore(35.2f);
            Map<ResourceLocation, Integer> illnesses = new LinkedHashMap<>(body.illnesses());
            Map<ResourceLocation, Float> doses = new LinkedHashMap<>(body.doses());

            MedicalApi.Treatment t = MedicalApi.get().treatment(player).orElse(null);
            h.assertTrue(t != null, "nothing to mend on " + body);
            float missing = body.max(Part.LEFT_LEG) + body.max(Part.RIGHT_ARM) - 4 + body.max(Part.CHEST) - 5;
            h.assertTrue(near(t.missing(), missing), "short of " + t.missing() + ", not " + missing);
            h.assertTrue(t.wounds() == 5 && t.disabled() == 1 && t.lethal(), "listed " + t);
            h.assertTrue(t.lines().size() == 4, "a line for each of four hurt parts: " + t.lines());
            Component leg = lineFor(t, Part.LEFT_LEG).orElse(Component.empty());
            h.assertTrue(mentions(leg, "apoc_medical.screen.condition.disabled") && mentions(leg, "apoc_medical.injury.fracture"), "the left leg: " + leg);
            Component chest = lineFor(t, Part.CHEST).orElse(Component.empty());
            h.assertTrue(mentions(chest, "apoc_medical.screen.condition.lethal") && mentions(chest, "apoc_medical.injury.pain"), "the chest: " + chest);
            Component arm = lineFor(t, Part.RIGHT_ARM).orElse(Component.empty());
            h.assertTrue(mentions(arm, "apoc_medical.injury.heavy_bleed") && mentions(arm, "apoc_medical.injury.light_bleed"), "the right arm: " + arm);
            h.assertTrue(lineFor(t, Part.HEAD).map(l -> mentions(l, "apoc_medical.injury.burn")).orElse(false), "the head: " + t.lines());
            for (Component line : t.lines()) {
                for (String inside : new String[] {"cold", "typhoid", "wound_infection", "infection", "radiation", "miasma", "painkiller"}) {
                    h.assertFalse(mentions(line, Illnesses.nameKey(ApocMedical.id(inside))) || mentions(line, "apoc_medical.drug." + inside),
                            "a line tells of " + inside + ": " + line);
                }
            }

            h.assertTrue(MedicalApi.get().treat(player), "nothing was mended");
            for (Part part : Part.ALL) {
                h.assertTrue(body.hp(part) == body.max(part) && !body.heavy(part) && !body.disabled(part), part.id() + " is at " + body.hp(part));
            }
            h.assertFalse(body.wounded(), "wounds are left: " + body);
            h.assertFalse(body.lethal() || body.stabilized(), "the lethal wound is left");
            h.assertTrue(player.getHealth() == player.getMaxHealth(), "health is " + player.getHealth());
            h.assertTrue(body.illnesses().equals(illnesses), "the illnesses were touched: " + body.illnesses());
            h.assertTrue(body.infected() && body.infection() == 20 * 60, "the infection was touched: " + body.infection());
            h.assertTrue(body.doses().equals(doses) && Radiation.dose(body) == 120 && Miasma.dose(body) == 80, "the doses were touched: " + body.doses());
            h.assertTrue(body.drugs().size() == 1 && body.drugLoad() == 35, "the drugs were touched: " + body.drugs() + ", load " + body.drugLoad());
            h.assertTrue(body.core() == 35.2f && !body.illnesses().containsKey(Temperature.HYPOTHERMIA), "the cold was touched: " + body.core());

            h.assertTrue(MedicalApi.get().treatment(player).isEmpty(), "more to mend: " + MedicalApi.get().treatment(player));
            h.assertFalse(MedicalApi.get().treat(player), "mended twice");
        });
    }

    /** Only part health missing: listed by part, no injuries, nothing at zero; a part barely short is not hurt. */
    @GameTest(template = EMPTY)
    public static void partHealthAlone(GameTestHelper h) {
        withPlayer(h, player -> {
            Body body = Bodies.of(player);
            body.set(Part.ABDOMEN, body.max(Part.ABDOMEN) - 3);
            body.set(Part.LEFT_ARM, body.max(Part.LEFT_ARM) - 0.01f);
            Bodies.apply(player, body);
            MedicalApi.Treatment t = MedicalApi.get().treatment(player).orElse(null);
            h.assertTrue(t != null && near(t.missing(), 3) && t.wounds() == 0 && t.disabled() == 0 && !t.lethal(), "listed " + t);
            h.assertTrue(t.lines().size() == 1 && lineFor(t, Part.ABDOMEN).isPresent(), "lines: " + t.lines());
            h.assertTrue(MedicalApi.get().treat(player) && body.hp(Part.ABDOMEN) == body.max(Part.ABDOMEN), "the abdomen is at " + body.hp(Part.ABDOMEN));

            body.set(Part.LEFT_ARM, body.max(Part.LEFT_ARM) - 0.01f);
            h.assertTrue(MedicalApi.get().treatment(player).isEmpty(), "a hundredth short is something to mend");
        });
    }

    /** One who is down has nothing mended until got up, the lethal wound and all; one well has nothing to mend. */
    @GameTest(template = EMPTY)
    public static void notForTheDownOrTheWell(GameTestHelper h) {
        withPlayer(h, player -> {
            h.assertTrue(MedicalApi.get().treatment(player).isEmpty() && !MedicalApi.get().treat(player), "mended one who was well");
            Body body = Bodies.of(player);
            body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
            Downed.enter(player, body, player.damageSources().generic());
            Bodies.apply(player, body);
            h.assertTrue(body.downed(), "not down");
            h.assertTrue(MedicalApi.get().treatment(player).isEmpty(), "something to mend on one down");
            h.assertFalse(MedicalApi.get().treat(player), "mended one down");
            h.assertTrue(body.downed() && body.lethal() && body.wound(Part.LEFT_LEG, Injuries.FRACTURE) != null, "one down was touched: " + body);
            Downed.revive(player, null);
            h.assertTrue(MedicalApi.get().treatment(player).map(MedicalApi.Treatment::lethal).orElse(false), "got up, the lethal wound is not listed");
            h.assertTrue(MedicalApi.get().treat(player) && !body.lethal() && !body.wounded(), "got up, not mended: " + body);
        });
    }

    /** A non-player with a body (a companion; a sheep here) is mended alike; one with none has nothing to mend. */
    @GameTest(template = EMPTY)
    public static void companionsToo(GameTestHelper h) {
        Sheep sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(1.5, 1, 1.5));
        Cow cow = h.spawnWithNoFreeWill(EntityType.COW, new Vec3(3.5, 1, 1.5));
        Body body = Bodies.of(sheep);
        body.set(Part.RIGHT_LEG, 0);
        body.addWound(Part.RIGHT_LEG, Injuries.LIGHT_BLEED, 1);
        body.setIllness(Catching.COLD, 20 * 300);
        Bodies.apply(sheep, body);
        MedicalApi.Treatment t = MedicalApi.get().treatment(sheep).orElse(null);
        h.assertTrue(t != null && t.disabled() == 1 && t.wounds() == 1 && near(t.missing(), body.max(Part.RIGHT_LEG)), "listed " + t);
        h.assertTrue(MedicalApi.get().treat(sheep), "the sheep was not mended");
        h.assertTrue(body.hp(Part.RIGHT_LEG) == body.max(Part.RIGHT_LEG) && !body.wounded() && body.illnesses().containsKey(Catching.COLD), "the sheep: " + body);
        h.assertTrue(sheep.getHealth() == sheep.getMaxHealth(), "the sheep's health is " + sheep.getHealth());
        cow.setHealth(3);
        h.assertTrue(MedicalApi.get().treatment(cow).isEmpty() && !MedicalApi.get().treat(cow) && cow.getHealth() == 3, "a cow has a body to mend");
        h.assertTrue(List.of(sheep, cow).stream().allMatch(LivingEntity::isAlive), "something died");
        h.succeed();
    }
}
