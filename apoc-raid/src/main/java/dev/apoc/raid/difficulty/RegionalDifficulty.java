package dev.apoc.raid.difficulty;

import dev.apoc.lib.service.RegionQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;

/**
 * Vanilla's regional difficulty, as raid uses it (decided item 39): what {@code Level.getCurrentDifficultyAt} works out
 * from the world's setting, the time of day counter (the world's age), the moon and how long the chunk has been lived
 * in, except that how long players stayed counts once only. By default ({@link DifficultyRules.Regional#MIASMA}) the
 * region's miasma stands in for the chunk's inhabited time, miasma 100 for vanilla's full 50 hours: both grow while
 * players stay, and miasma is already what the director and the pools read. Its special multiplier (0-1) is how strong
 * things are here and now: the elites' share and the pools' miasma cap ({@link DifficultyRules}). The director's monsters
 * finalize with it too, so vanilla's equipment and enchantment chances follow the same number.
 */
public final class RegionalDifficulty {
    /** Vanilla's inhabited time at which that part of the regional difficulty is full (50 hours). */
    static final long FULL_INHABITED = 3_600_000L;

    private RegionalDifficulty() {}

    /** The regional difficulty at {@code pos}, worked out by {@code rules.regional()}. */
    public static DifficultyInstance at(ServerLevel level, BlockPos pos, DifficultyRules rules) {
        return at(level, pos, rules, RegionQuery.get().at(level, pos).miasma());
    }

    /** The same, with the region's miasma already known. */
    public static DifficultyInstance at(ServerLevel level, BlockPos pos, DifficultyRules rules, float miasma) {
        if (rules.regional() == DifficultyRules.Regional.OFF) return level.getCurrentDifficultyAt(pos);
        // As vanilla: the moon counts only where the chunk is loaded.
        float moon = level.hasChunkAt(pos) ? level.getMoonBrightness() : 0;
        long inhabited = rules.regional() == DifficultyRules.Regional.MIASMA ? inhabited(miasma) : 0;
        return new DifficultyInstance(level.getDifficulty(), level.getDayTime(), inhabited, moon);
    }

    /** The special multiplier (0-1) at {@code pos}: 0 with the regional difficulty off, so it scales nothing. */
    public static double special(ServerLevel level, BlockPos pos, DifficultyRules rules, float miasma) {
        if (rules.regional() == DifficultyRules.Regional.OFF) return 0;
        return at(level, pos, rules, miasma).getSpecialMultiplier();
    }

    /** The inhabited time miasma stands for. */
    static long inhabited(float miasma) {
        return Math.round(Mth.clamp(miasma, 0, 100) / 100.0 * FULL_INHABITED);
    }
}
