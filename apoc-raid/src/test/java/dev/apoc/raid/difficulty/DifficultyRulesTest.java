package dev.apoc.raid.difficulty;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.world.Difficulty;
import org.junit.jupiter.api.Test;

class DifficultyRulesTest {
    private static final DifficultyRules R = DifficultyRules.DEFAULT;
    private static final double E = 1e-9;

    /** D for {@code days} played, {@code extractions} and gear of armor plus toughness {@code armor} and a weapon of {@code damage}. */
    private static double d(double days, int extractions, double armor, double damage) {
        return R.difficulty(R.daysPart(days), R.extractionsPart(extractions), R.gearPart(armor, R.weaponPart(damage)), true);
    }

    /** The examples in #87: a first-day newcomer about 10, a veteran about 96, the same veteran going out bare about 70. */
    @Test
    void theProposalsExamples() {
        assertEquals(10, d(1, 0, 7, 4), 1, "a newcomer in leather with a wooden sword");
        assertEquals(96, d(60, 25, 28, 7), 1, "a veteran in diamond");
        assertEquals(70, d(60, 25, 0, 1), E, "the veteran going out bare");
    }

    /** Without the extraction layer, the extractions' weight goes to days. */
    @Test
    void withoutSortiesDaysWeighMore() {
        assertEquals(70, R.difficulty(1, 0, 0, false), E);
        assertEquals(40, R.difficulty(1, 0, 0, true), E);
    }

    /** The parts are full where the rules say, and no more. */
    @Test
    void partsAreFullAtTheirMark() {
        assertEquals(1, R.daysPart(60), E);
        assertEquals(1, R.daysPart(600), E);
        assertEquals(0.5, R.extractionsPart(12), 0.03);
        assertEquals(1, R.gearPart(32, R.weaponPart(8)), E, "full netherite");
        assertEquals(0, R.gearPart(0, R.weaponPart(1)), E, "bare");
        assertEquals(0, R.weaponPart(0.5), E, "weaker than bare hands");
    }

    /** D 0 brings half as many, 50 seven eighths, 100 a quarter more; D 66.7 counts as one plain player. */
    @Test
    void countsFollowD() {
        assertEquals(0.5, R.countFactor(0), E);
        assertEquals(0.875, R.countFactor(50), E);
        assertEquals(1.25, R.countFactor(100), E);
        assertEquals(1, R.countFactor(R.neutral()), E);
        assertEquals(1, R.eliteFactor(R.neutral()), E, "a plain player does not hold elites back");
    }

    /** The owner's rule for squads: the strongest, less half the gap to the average. */
    @Test
    void aSquadLeansToItsStrongest() {
        assertEquals(62.5, R.group(List.of(80.0, 10.0)), E);
        assertEquals(53.75, R.group(List.of(80.0, 10.0, 10.0, 10.0)), E);
        assertEquals(10, R.group(List.of(10.0, 10.0)), E);
        assertEquals(R.neutral(), R.group(List.of()), E);
    }

    /**
     * No elites around newcomers, full from 40; the pools read up to 10 + 0.9 D, the D part halved at regional 0, so a
     * group below D 11 never reads 20 (where runners start), and D 100 reads all of it.
     */
    @Test
    void newcomersMeetWeakerThings() {
        assertEquals(0, R.eliteFactor(0), E);
        assertEquals(0.5, R.eliteFactor(20), E);
        assertEquals(1, R.eliteFactor(40), E);
        assertEquals(10, R.miasmaCap(0, 1), 1e-5);
        assertTrue(R.miasmaCap(11, 1) < 20, "a group of D 11 reads " + R.miasmaCap(11, 1));
        assertEquals(100, R.miasmaCap(100, 1), 1e-5);
        assertEquals(55, R.miasmaCap(100, 0), 1e-5);
        assertEquals(0.5, R.regionalElite(0), E);
        assertEquals(1.5, R.regionalElite(1), E);
    }

    /** The world's setting scales how many; peaceful brings none. */
    @Test
    void theSettingScalesHowMany() {
        assertEquals(0, R.settingFactor(Difficulty.PEACEFUL), E);
        assertEquals(0.75, R.settingFactor(Difficulty.EASY), E);
        assertEquals(1, R.settingFactor(Difficulty.NORMAL), E);
        assertEquals(1.25, R.settingFactor(Difficulty.HARD), E);
    }

    /** Off, players' own difficulty changes nothing; the regional difficulty off, strength ignores it. */
    @Test
    void switchedOffItChangesNothing() {
        DifficultyRules off = new DifficultyRules(false, 0.4, 0.3, 0.3, 60, 25, 32, 8, 0.5, 1.25, 40, 10, 0.9,
                DifficultyRules.Regional.OFF, 0.75, 1, 1.25, 0.5, 1.5, 0.5);
        assertEquals(1, off.countFactor(0), E);
        assertEquals(1, off.eliteFactor(0), E);
        assertEquals(100, off.miasmaCap(0, 0), 1e-5);
        assertEquals(1, off.regionalElite(0), E);
    }

    /** Miasma stands in for the chunk's inhabited time: none at 0, vanilla's full 50 hours at 100. */
    @Test
    void miasmaStandsForTimeLivedIn() {
        assertEquals(0, RegionalDifficulty.inhabited(0));
        assertEquals(RegionalDifficulty.FULL_INHABITED, RegionalDifficulty.inhabited(100));
        assertEquals(RegionalDifficulty.FULL_INHABITED, RegionalDifficulty.inhabited(250));
        assertTrue(RegionalDifficulty.inhabited(50) > 0 && RegionalDifficulty.inhabited(50) < RegionalDifficulty.FULL_INHABITED);
    }
}
