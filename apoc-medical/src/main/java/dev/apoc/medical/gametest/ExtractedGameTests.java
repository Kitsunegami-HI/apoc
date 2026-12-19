package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.injury.Injuries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Extracting while hurt (lib 1.31.0 {@code MedicalApi#extracted}; the lead, 2026-12-19): the lethal wound and every
 * bleeding go, all else stays; one down or held at extraction is brought round as one released is (up, every part heavily
 * hurt, no lethal wound, no bleeding), nobody credited.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class ExtractedGameTests {
    private static final String EMPTY = "gametest/empty";

    private ExtractedGameTests() {}

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    /**
     * A player up with a lethal wound, heavy bleeding on an arm and light on a leg, a fracture, a burn and a hurt arm
     * extracts: no lethal wound, no bleeding anywhere; the fracture, the burn and every part's health as they were (the
     * chest at the lethal wound's tenth, now an ordinary heavily hurt part, its clock gone).
     */
    @GameTest(template = EMPTY)
    public static void extractingTakesTheLethalWoundAndBleedingAndLeavesTheRest(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Downed.enter(player, body, player.damageSources().generic());
        Downed.revive(player, null);
        body.addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.RIGHT_LEG, Injuries.LIGHT_BLEED, 0.5f);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.BURN, 0.5f);
        body.set(Part.RIGHT_ARM, body.max(Part.RIGHT_ARM) * 0.4f);
        h.assertTrue(body.lethal() && body.wound(Part.LEFT_ARM, Injuries.HEAVY_BLEED) != null, "not set up: " + body);
        float[] before = new float[Part.COUNT];
        for (Part p : Part.ALL) before[p.ordinal()] = body.hp(p);

        MedicalApi.get().extracted(player);
        h.assertFalse(body.lethal(), "extracted, the lethal wound is still there: " + body);
        for (Part p : Part.ALL) {
            h.assertTrue(body.wound(p, Injuries.HEAVY_BLEED) == null && body.wound(p, Injuries.LIGHT_BLEED) == null, "extracted, " + p.id() + " still bleeds: " + body);
            h.assertTrue(near(body.hp(p), before[p.ordinal()]), "extracted, " + p.id() + " went from " + before[p.ordinal()] + " to " + body.hp(p));
        }
        h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.FRACTURE) != null && body.wound(Part.RIGHT_ARM, Injuries.BURN) != null, "extracted, the fracture or burn went: " + body);
        h.assertFalse(Downed.is(player), "extracted, he is down");
        leave(player);
        h.succeed();
    }

    /**
     * A player down at extraction (carried out, or lying in the circle) is brought round: up, every part heavily hurt, no
     * lethal wound, no bleeding, the revival posted with nobody credited; his fracture stays. One held (a companion carried
     * aboard; a sheep stands in) likewise.
     */
    @GameTest(template = EMPTY)
    public static void oneDownOrHeldAtExtractionIsBroughtRound(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Sheep sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(2.5, 1, 2.5));
        sheep.addTag(TestEvents.HELD);
        hurt(sheep, sheep.damageSources().magic(), 30);
        Bodies.of(sheep).setDownedTicks(1);
        h.runAtTickTime(4, () -> {
            Downed.enter(player, body, player.damageSources().generic());
            body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
            body.addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
            h.assertTrue(Downed.is(player) && MedicalApi.get().isHeld(sheep), "not down and held");
            MedicalApi.get().extracted(player);
            MedicalApi.get().extracted(sheep);
            for (var who : java.util.List.of(player, sheep)) {
                Body b = Bodies.of(who);
                h.assertTrue(!b.downed() && !b.held() && !b.lethal(), "extracted, " + who + " is not up without a lethal wound: " + b);
                for (Part p : Part.ALL) {
                    h.assertTrue(near(b.hp(p), b.max(p) * Downed.RELEASED), "extracted, " + p.id() + " of " + who + " is not heavily hurt: " + b);
                    h.assertTrue(b.wound(p, Injuries.HEAVY_BLEED) == null, "extracted, " + who + " still bleeds: " + b);
                }
                h.assertTrue(TestEvents.seen(who).getLast().equals("revive") && TestEvents.revivedBy(who) == null, "seen " + TestEvents.seen(who));
            }
            h.assertTrue(body.wound(Part.LEFT_LEG, Injuries.FRACTURE) != null, "extracted, his fracture went");
            sheep.discard();
            leave(player);
            h.succeed();
        });
    }
}
