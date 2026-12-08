package dev.apoc.mobs.threat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.Test;

/** The threat level's local reckoning and the ladder's odds, without a world. */
class ThreatTest {
    private static final float EPS = 1e-3f;
    private static final long DAY = 24000, HOUR = 72000;

    @Test
    void aNewWorldIsZero() {
        assertEquals(0, Threat.Local.DEFAULT.of(0, 0), EPS);
    }

    @Test
    void ageAndTimeLivedEachGiveHalf() {
        Threat.Local l = Threat.Local.DEFAULT;
        assertEquals(25, l.of(50 * DAY, 0), EPS);
        assertEquals(50, l.of(100 * DAY, 0), EPS);
        assertEquals(50, l.of(1000 * DAY, 0), EPS, "age alone stops at half");
        assertEquals(20, l.of(0, 20 * HOUR), EPS);
        assertEquals(100, l.of(100 * DAY, 50 * HOUR), EPS);
        assertEquals(100, l.of(9999 * DAY, 9999 * HOUR), EPS);
    }

    @Test
    void chanceClimbsFromItsFirstLevelToCertain() {
        AbilityLadder.Rung breach = new AbilityLadder.Rung(Ability.BREACH, 20, 0.5F, 40, List.of());
        assertEquals(0, breach.chanceAt(19.9F), EPS);
        assertEquals(0.5F, breach.chanceAt(20), EPS);
        assertEquals(0.75F, breach.chanceAt(30), EPS);
        assertEquals(1, breach.chanceAt(40), EPS);
        assertEquals(1, breach.chanceAt(90), EPS);
        AbilityLadder.Rung flat = new AbilityLadder.Rung(Ability.HEAR, 0, 1, 0, List.of());
        assertEquals(1, flat.chanceAt(0), EPS);
    }

    @Test
    void drawsOnlyWhatTheLevelReaches() {
        List<AbilityLadder.Rung> ladder = List.of(
                new AbilityLadder.Rung(Ability.BREAK_DOORS, 0, 1, 0, List.of()),
                new AbilityLadder.Rung(Ability.BREACH, 20, 0.5F, 40, List.of()),
                new AbilityLadder.Rung(Ability.LEAP, 35, 0.5F, 55, List.of()));
        RandomSource random = RandomSource.create(7);
        Set<Ability> low = AbilityLadder.draw(ladder, EntityType.ZOMBIE, 10, random);
        assertEquals(Set.of(Ability.BREAK_DOORS), low);
        Set<Ability> high = AbilityLadder.draw(ladder, EntityType.ZOMBIE, 60, random);
        assertEquals(Set.of(Ability.BREAK_DOORS, Ability.BREACH, Ability.LEAP), high);
        int breaches = 0;
        for (int i = 0; i < 1000; i++) if (AbilityLadder.draw(ladder, EntityType.ZOMBIE, 30, random).contains(Ability.BREACH)) breaches++;
        assertTrue(breaches > 690 && breaches < 810, "at T 30 about three in four should breach, got " + breaches);
    }

    @Test
    void aRungForOtherEntitiesIsSkipped() {
        List<AbilityLadder.Rung> ladder = List.of(new AbilityLadder.Rung(Ability.LEAP, 0, 1, 0,
                List.of(net.minecraft.resources.ResourceLocation.withDefaultNamespace("husk"))));
        assertFalse(AbilityLadder.draw(ladder, EntityType.ZOMBIE, 50, RandomSource.create(1)).contains(Ability.LEAP));
        assertTrue(AbilityLadder.draw(ladder, EntityType.HUSK, 50, RandomSource.create(1)).contains(Ability.LEAP));
    }
}
