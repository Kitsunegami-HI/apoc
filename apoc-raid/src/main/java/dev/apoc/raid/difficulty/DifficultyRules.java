package dev.apoc.raid.difficulty;

import java.util.Collection;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;

/**
 * How difficulty scales the director and the surge (design doc: apoc-raid, player difficulty; decided item 39). Two
 * parts:
 * <ul>
 * <li>each player's own difficulty D (0-100), from days played, extractions and the gear taken out: it decides who the
 *     monsters come for and how many ({@link #countFactor}); a group's D ({@link #group}) holds back how strong they are
 *     around newcomers ({@link #eliteFactor}, {@link #miasmaCap});
 * <li>vanilla's difficulty: the world's setting scales how many ({@link #settingFactor}); the local regional difficulty
 *     ({@link RegionalDifficulty}, 0-1) how strong, here and now ({@link #regionalElite}, the cap's scale).
 * </ul>
 * The running server reads them from the config ({@code RaidConfig.difficulty()}); tests pass their own.
 *
 * @param enabled             whether players' own difficulty counts; off, every player counts as {@link #neutral()}
 * @param daysWeight          D's share from days played...
 * @param extractionsWeight   ...from extractions (folded into days while the extraction layer is off)...
 * @param gearWeight          ...and from the gear taken out
 * @param fullDays            days played (vanilla's play time / 24000) at which that part is full
 * @param fullExtractions     extractions at which that part is full
 * @param fullArmor           armor plus toughness at which the armor half of gear is full (netherite: 32)
 * @param fullWeaponDamage    a weapon's attack damage at which the weapon half is full (bare hands: 1, netherite sword: 8)
 * @param countAtZero         how many come for a player of D 0, as a share of the director's own numbers...
 * @param countAtFull         ...and of D 100, linearly between
 * @param eliteFullAt         a group's D from which elites come at their full share (below it, proportionally fewer)
 * @param miasmaCapBase       pool entries are chosen as if the region's miasma were at most this...
 * @param miasmaCapPerPoint   ...plus this per point of the group's D (times the regional scale)
 * @param regional            how the regional difficulty is worked out
 * @param easyFactor          how many come on easy...
 * @param normalFactor        ...on normal...
 * @param hardFactor          ...and on hard (peaceful: none at all)
 * @param regionalEliteAtZero the elites' share at regional difficulty 0...
 * @param regionalEliteAtFull ...and at 1, linearly between
 * @param regionalCapAtZero   the share of {@code miasmaCapPerPoint} that counts at regional difficulty 0 (all of it at 1)
 */
public record DifficultyRules(boolean enabled, double daysWeight, double extractionsWeight, double gearWeight, double fullDays,
                              int fullExtractions, double fullArmor, double fullWeaponDamage, double countAtZero, double countAtFull,
                              double eliteFullAt, double miasmaCapBase, double miasmaCapPerPoint, Regional regional, double easyFactor,
                              double normalFactor, double hardFactor, double regionalEliteAtZero, double regionalEliteAtFull,
                              double regionalCapAtZero) {
    /**
     * The numbers decided in #87 (decided item 39). The pools' miasma cap starts at 10 (review of #108), so a group below
     * D 11 never reads 20, where runners start; 0.9 a point keeps D 100 at 100.
     */
    public static final DifficultyRules DEFAULT = new DifficultyRules(true, 0.4, 0.3, 0.3, 60, 25, 32, 8, 0.5, 1.25, 40, 10, 0.9,
            Regional.MIASMA, 0.75, 1, 1.25, 0.5, 1.5, 0.5);

    /**
     * How the regional difficulty is worked out from vanilla's ({@code DifficultyInstance}: the world's setting, its age,
     * the moon and how long the chunk has been lived in). Chunks lived in and miasma both grow with players staying, so
     * only one of them may count.
     */
    public enum Regional {
        /** The region's miasma stands in for the chunk's inhabited time (miasma 100 = vanilla's full 50 hours). */
        MIASMA,
        /** The setting, the world's age and the moon only; how long players stayed counts through miasma alone. */
        WORLD,
        /** Not used: strength follows players' own difficulty alone, and monsters finalize as vanilla would. */
        OFF
    }

    /** The D at which a player counts as one plain player: {@link #countFactor} 1. */
    public double neutral() {
        double span = countAtFull - countAtZero;
        return span <= 0 ? 100 : Mth.clamp(100 * (1 - countAtZero) / span, 0, 100);
    }

    /**
     * D from its parts, each 0-1.
     *
     * @param sortiesCount whether extractions count; without the extraction layer their weight goes to days
     */
    public double difficulty(double days, double extractions, double gear, boolean sortiesCount) {
        double fromDays = sortiesCount ? daysWeight : daysWeight + extractionsWeight;
        double fromExtractions = sortiesCount ? extractionsWeight : 0;
        double total = fromDays + fromExtractions + gearWeight;
        if (total <= 0) return 0;
        return Mth.clamp(100 * (fromDays * days + fromExtractions * extractions + gearWeight * gear) / total, 0, 100);
    }

    /** The days part, 0-1. */
    public double daysPart(double days) {
        return fullDays <= 0 ? 1 : Mth.clamp(days / fullDays, 0, 1);
    }

    /** The extractions part, 0-1. */
    public double extractionsPart(int extractions) {
        return fullExtractions <= 0 ? 1 : Mth.clamp(extractions / (double) fullExtractions, 0, 1);
    }

    /** The gear part, 0-1: half armor, half the best weapon's part ({@link #weaponPart}). */
    public double gearPart(double armorAndToughness, double weapon) {
        double armor = fullArmor <= 0 ? 1 : Mth.clamp(armorAndToughness / fullArmor, 0, 1);
        return (armor + Mth.clamp(weapon, 0, 1)) / 2;
    }

    /** A weapon's part, 0-1, from its attack damage: bare hands (1) are 0. */
    public double weaponPart(double attackDamage) {
        double span = fullWeaponDamage - 1;
        return span <= 0 ? 1 : Mth.clamp((attackDamage - 1) / span, 0, 1);
    }

    /** How many come for a player of difficulty {@code d}, as a share of the director's own numbers. */
    public double countFactor(double d) {
        if (!enabled) return 1;
        return countAtZero + (countAtFull - countAtZero) * Mth.clamp(d, 0, 100) / 100;
    }

    /**
     * A group's D: the strongest player's, less half the gap to the average (owner, #87). A veteran of 80 with a newcomer
     * of 10 makes 62.5; two newcomers of 10 make 10. Empty: {@link #neutral()}.
     */
    public double group(Collection<Double> ds) {
        if (ds.isEmpty()) return neutral();
        double max = 0;
        double sum = 0;
        for (double d : ds) {
            max = Math.max(max, d);
            sum += d;
        }
        return max - (max - sum / ds.size()) / 2;
    }

    /** The elites' share around a group of D {@code groupD}: none at 0, full from {@code eliteFullAt}. */
    public double eliteFactor(double groupD) {
        if (!enabled || eliteFullAt <= 0) return 1;
        return Mth.clamp(groupD / eliteFullAt, 0, 1);
    }

    /** How many come on the world's setting; none on peaceful. */
    public double settingFactor(Difficulty setting) {
        return switch (setting) {
            case PEACEFUL -> 0;
            case EASY -> easyFactor;
            case NORMAL -> normalFactor;
            case HARD -> hardFactor;
        };
    }

    /** The elites' share at regional difficulty {@code special} (0-1); 1 with the regional difficulty off. */
    public double regionalElite(double special) {
        if (regional == Regional.OFF) return 1;
        return regionalEliteAtZero + (regionalEliteAtFull - regionalEliteAtZero) * Mth.clamp(special, 0, 1);
    }

    /**
     * The highest miasma pool entries are chosen by, around a group of D {@code groupD} at regional difficulty
     * {@code special}: {@code miasmaCapBase + miasmaCapPerPoint * groupD}, the second part scaled from
     * {@code regionalCapAtZero} (at 0) to all of it (at 1). 100 (no cap) with players' own difficulty off.
     */
    public float miasmaCap(double groupD, double special) {
        if (!enabled) return 100;
        double scale = regional == Regional.OFF ? 1 : regionalCapAtZero + (1 - regionalCapAtZero) * Mth.clamp(special, 0, 1);
        return (float) Mth.clamp(miasmaCapBase + miasmaCapPerPoint * Mth.clamp(groupD, 0, 100) * scale, 0, 100);
    }
}
