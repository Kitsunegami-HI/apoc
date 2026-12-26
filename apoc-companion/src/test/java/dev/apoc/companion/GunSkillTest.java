package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
    /** What the skill data has for the highest level (apoc-skills' own test holds it to these). */
    private static final Map<ResourceLocation, Double> FULL = Map.of(Skills.SPREAD, 0.7 / 1.7, Skills.FIRST_SPREAD, 1.3 / 1.55, Skills.SETTLE_TIME, 0.8 / 1.25,
            Skills.RAISE_TIME, 5 / 8.0, Skills.MOVING_SPREAD, 1.35 / 1.55, Skills.BURST_CLIMB, 0.08 / 0.12, Skills.HEAD_AIM, 3.0, Skills.HEAD_RANGE, 40 / 25.0);

    private static Marksmanship ordinary() throws Exception {
        return Marksmanship.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(
                Path.of(System.getProperty("apoc.resources"), "data/apoc_companion/apoc_mobs/marksmanship/companion.json")))).getOrThrow();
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

    @Test
    void eachKindOfGunIsItsOwn() {
        assertEquals(List.of(Skills.PISTOL, Skills.SMG, Skills.RIFLE, Skills.SNIPER, Skills.SNIPER, Skills.SHOTGUN, Skills.MACHINE_GUN),
                java.util.stream.Stream.of("pistol", "smg", "rifle", "dmr", "sniper", "shotgun", "mg").map(GunSkill::ofType).toList());
        assertNull(GunSkill.ofType("rpg"));
        assertEquals(Skills.RIFLE, GunSkill.ofType("a pack's own"));
    }
}
