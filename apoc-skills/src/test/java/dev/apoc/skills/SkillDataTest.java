package dev.apoc.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.service.Skills;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The data that comes with the mod: every skill of the lib's, in the numbers decided (the lead, 2026-12-26). */
class SkillDataTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));
    private static final List<ResourceLocation> GUNS = List.of(Skills.PISTOL, Skills.SMG, Skills.RIFLE, Skills.SNIPER, Skills.SHOTGUN, Skills.MACHINE_GUN);

    private static Skill skill(ResourceLocation id) {
        try {
            return Skill.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(RESOURCES.resolve("data/" + id.getNamespace() + "/apoc_skills/skill/" + id.getPath() + ".json"))))
                    .getOrThrow();
        } catch (IOException e) {
            throw new AssertionError(id + " has no data", e);
        }
    }

    private static void full(ResourceLocation id, boolean player, ResourceLocation what, double times) {
        Skill skill = skill(id);
        assertEquals(times, (player ? skill.player() : skill.companion()).orElseThrow().times(10, what), 1e-3, id + " " + what);
    }

    @Test
    void playersLearnThemAllTenLevels() {
        for (ResourceLocation id : Skills.ALL) {
            Course course = skill(id).player().orElseThrow();
            assertEquals(10, course.practice().size(), id + "");
            for (int i = 1; i < 10; i++) assertTrue(course.practice().get(i) >= course.practice().get(i - 1), id + " gets easier at level " + (i + 1));
            for (ResourceLocation what : course.times().keySet()) assertTrue(Skills.WHAT.contains(what), id + " changes " + what);
        }
        for (ResourceLocation gun : GUNS) {
            full(gun, true, Skills.RELOAD_TIME, 0.8);
            full(gun, true, Skills.RECOIL, 0.85);
        }
        full(Skills.MELEE, true, Skills.CHARGE_TIME, 0.85);
        full(Skills.SEARCHING, true, Skills.SEARCH_TIME, 0.6);
        full(Skills.DRESSING, true, Skills.USE_TIME, 0.75);
        full(Skills.SURGERY, true, Skills.MAX_LOSS, 2 / 3.0);
        full(Skills.REPAIRING, true, Skills.REPAIR_LOSS, 0.15 / 0.25);
        full(Skills.RUNNING, true, Skills.RUN_HUNGER, 0.8);
        full(Skills.SNEAKING, true, Skills.FOOTSTEPS, 0.7);
    }

    /** From the ordinary companion's numbers to the best one's; and with room for the two levels more of her own trade. */
    @Test
    void companionsLearnToShoot() {
        for (ResourceLocation gun : GUNS) {
            assertEquals(12, skill(gun).companion().orElseThrow().practice().size(), gun + "");
            full(gun, false, Skills.SPREAD, 0.7 / 1.7);
            full(gun, false, Skills.FIRST_SPREAD, 1.3 / 1.55);
            full(gun, false, Skills.SETTLE_TIME, 0.8 / 1.25);
            full(gun, false, Skills.RAISE_TIME, 5 / 8.0);
            full(gun, false, Skills.REACTION_TIME, 0.75);
            full(gun, false, Skills.MOVING_SPREAD, 1.35 / 1.55);
            full(gun, false, Skills.BURST_CLIMB, 0.08 / 0.12);
            full(gun, false, Skills.HEAD_AIM, 3);
            full(gun, false, Skills.HEAD_RANGE, 40 / 25.0);
            full(gun, false, Skills.RELOAD_TIME, 0.8);
            assertEquals(0.5, 1.7 * skill(gun).companion().orElseThrow().times(12, Skills.SPREAD), 1e-3);
        }
        full(Skills.DRESSING, false, Skills.USE_TIME, 0.75);
        // As the players do (the lead, 2026-12-27).
        for (ResourceLocation same : List.of(Skills.MELEE, Skills.SEARCHING)) assertEquals(skill(same).player(), skill(same).companion(), same + "");
        for (ResourceLocation none : List.of(Skills.RUNNING, Skills.SNEAKING)) assertTrue(skill(none).companion().isEmpty(), none + "");
    }

    @Test
    void whatIsLeftIsSaidOfEach() throws IOException {
        for (String lang : List.of("en_us", "zh_cn")) {
            JsonObject said = JsonParser.parseString(Files.readString(RESOURCES.resolve("assets/apoc_skills/lang/" + lang + ".json"))).getAsJsonObject();
            for (ResourceLocation id : Skills.ALL) assertTrue(said.has(id.toLanguageKey("apoc_skills.left")), lang + " says nothing of " + id);
        }
    }
}
