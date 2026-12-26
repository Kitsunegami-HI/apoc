package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.service.Skills;
import dev.apoc.mobs.npc.Marksmanship;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** How well an ordinary companion shoots, and how well she comes to (the lead, 2026-12-26: 1.7° to 0.7°, and the rest of that table). */
class GunSkillTest {
    private static final Path HERS = Path.of(System.getProperty("apoc.resources"));
    /** What the skill data has for the highest level (apoc-skills' own test holds it to these). */
    private static final Map<ResourceLocation, Double> FULL = Map.of(Skills.SPREAD, 0.7 / 1.7, Skills.FIRST_SPREAD, 1.3 / 1.55, Skills.SETTLE_TIME, 0.8 / 1.25,
            Skills.RAISE_TIME, 5 / 8.0, Skills.MOVING_SPREAD, 1.35 / 1.55, Skills.BURST_CLIMB, 0.08 / 0.12, Skills.HEAD_AIM, 3.0, Skills.HEAD_RANGE, 40 / 25.0);

    private static JsonObject json(Path path) throws Exception {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }

    private static Marksmanship shooting(String who) throws Exception {
        return Marksmanship.CODEC.parse(JsonOps.INSTANCE, json(HERS.resolve("data/apoc_companion/apoc_mobs/marksmanship/" + who + ".json"))).getOrThrow();
    }

    private static Marksmanship ordinary() throws Exception {
        return shooting("companion");
    }

    /** The marksman at {@code level} with {@code skill}, by apoc-skills' data. */
    private static Marksmanship marksman(ResourceLocation skill, int level) throws Exception {
        JsonObject full = json(HERS.resolve("../../../../apoc-skills/src/main/resources/data/apoc/apoc_skills/skill/" + skill.getPath() + ".json").normalize())
                .getAsJsonObject("companion").getAsJsonObject("times");
        return GunSkill.with(shooting("companion_marksman"), what -> 1 + (full.get(what.toString()).getAsDouble() - 1) * level / 10);
    }

    private static double heads(Marksmanship m) {
        return m.aim().get(Marksmanship.Part.HEAD) / (double) m.aim().values().stream().mapToInt(Integer::intValue).sum();
    }

    /** {@code is} is no worse than {@code was} at anything of the hand (what counts in a companion's fire); a hundredth is rounding. */
    private static void noWorse(Marksmanship was, Marksmanship is, String who) {
        double[][] both = {{was.spread(), is.spread()}, {was.first(), is.first()}, {was.settle(), is.settle()}, {was.burstClimb(), is.burstClimb()},
                {was.targetMoving().walking(), is.targetMoving().walking()}, {was.targetMoving().running(), is.targetMoving().running()},
                {was.selfMoving(), is.selfMoving()}, {was.suppressed(), is.suppressed()}, {was.wounded(), is.wounded()}, {was.obscured(), is.obscured()},
                {was.raise(), is.raise()}, {1 / heads(was), 1 / heads(is)}, {1 / was.headWithin(), 1 / is.headWithin()}};
        for (int i = 0; i < both.length; i++) assertTrue(both[i][1] <= both[i][0] * 1.01, who + ", number " + i + ": " + both[i][1] + " for " + both[i][0]);
    }

    @Test
    void withoutPractiseNothingChanges() throws Exception {
        assertEquals(ordinary(), GunSkill.with(ordinary(), what -> 1));
    }

    @Test
    void atTheHighestSheShootsAsDecided() throws Exception {
        Marksmanship was = ordinary(), is = GunSkill.with(was, FULL::get);
        assertEquals(1.7, was.spread(), 1e-4);
        assertEquals(0.7, is.spread(), 1e-4);
        assertEquals(1.3, is.first(), 1e-4);
        assertEquals(0.8, is.settle(), 1e-4);
        assertEquals(5, is.raise());
        assertEquals(1.35, is.selfMoving(), 1e-4);
        assertEquals(0.08, is.burstClimb(), 1e-4);
        assertEquals(40, is.headWithin(), 1e-4);
        double all = is.aim().values().stream().mapToInt(Integer::intValue).sum();
        assertEquals(0.25, is.aim().get(Marksmanship.Part.HEAD) / all, 1e-4, "how often she aims at the head");
        // How she fights is not her hand's: as it was.
        assertEquals(List.of(was.targetMoving(), was.suppressed(), was.wounded(), was.obscured(), was.burst(), was.pause(), was.range(), was.blindFire()),
                List.of(is.targetMoving(), is.suppressed(), is.wounded(), is.obscured(), is.burst(), is.pause(), is.range(), is.blindFire()));
    }

    /**
     * The skills make no marksman weaker, and the best of them is better (the lead, 2026-12-26): she comes as good at everything,
     * with either of her guns, as she was before her trade was one ({@code was}: the numbers she had), and at her highest she is
     * better than that and than the best of the others.
     */
    @Test
    void theMarksmanIsNoWorseThanSheWasAndComesToMore() throws Exception {
        Marksmanship was = Marksmanship.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"spread": 1.1, "first": 1.4, "settle": 1.0, "burst_climb": 0.12, "target_moving": [1.2, 1.45], "self_moving": 1.6, "suppressed": 2.0,
                 "wounded": 1.4, "obscured": 1.3, "aim": {"head": 25, "chest": 65, "abdomen": 7, "legs": 3}, "head_within": 60, "raise": 10}""")).getOrThrow();
        JsonObject trade = json(HERS.resolve("data/apoc_companion/apoc_companion/specialties/marksman.json"));
        for (ResourceLocation skill : List.of(Skills.SNIPER, Skills.RIFLE)) {
            JsonArray grade = trade.getAsJsonArray(skill.toString());
            noWorse(was, marksman(skill, grade.get(0).getAsInt()), "as she comes, with " + skill);
            Marksmanship best = marksman(skill, grade.get(1).getAsInt()), others = GunSkill.with(ordinary(), FULL::get);
            noWorse(was, best, "at her best, with " + skill);
            noWorse(others, best, "at her best, beside the others', with " + skill);
            assertTrue(best.spread() < 0.52 && heads(best) > 0.33 && best.headWithin() > 75, "at her best with " + skill + ": " + best);
        }
    }

    @Test
    void eachKindOfGunIsItsOwn() {
        assertEquals(List.of(Skills.PISTOL, Skills.SMG, Skills.RIFLE, Skills.SNIPER, Skills.SNIPER, Skills.SHOTGUN, Skills.MACHINE_GUN),
                java.util.stream.Stream.of("pistol", "smg", "rifle", "dmr", "sniper", "shotgun", "mg").map(GunSkill::ofType).toList());
        assertNull(GunSkill.ofType("rpg"));
        assertEquals(Skills.RIFLE, GunSkill.ofType("a pack's own"));
    }
}
