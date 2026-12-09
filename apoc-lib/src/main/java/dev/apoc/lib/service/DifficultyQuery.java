package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * How hard things should be: a player's own difficulty D, the group difficulty near a place, and the place's regional
 * difficulty (decision 39). Provided by apoc-raid, which owns player difficulty and time out. apoc-mobs caps its
 * threat tier and thins elites by it; others may use it too.
 *
 * <p>Call on the server thread only. Nothing here loads chunks. Without apoc-raid ({@link #ABSENT}) nothing is eased:
 * {@link #of}, {@link #near} and {@link #strengthCap} answer 100, and {@link #regional} answers vanilla's special
 * multiplier. Contract request #109, lib 1.2.0.
 */
public interface DifficultyQuery {
    /** This player's difficulty D, 0–100. */
    double of(ServerPlayer player);

    /**
     * The group difficulty of the living, non-spectator players within 64 blocks of {@code pos}, 0–100: the highest
     * less half the gap between the highest and the mean. With nobody near, 100.
     */
    double near(ServerLevel level, BlockPos pos);

    /**
     * The regional difficulty at {@code pos}, 0–1: vanilla's {@code DifficultyInstance} special multiplier as the
     * provider reckons it (apoc-raid counts the region's miasma in place of the chunk's inhabited time, so staying is
     * not counted twice).
     */
    double regional(ServerLevel level, BlockPos pos);

    /**
     * How strong what turns up here may be, 0–100. apoc-raid reads its spawn pool's miasma gates by it and apoc-mobs
     * caps its threat tier by it, so both use one number.
     */
    float strengthCap(ServerLevel level, BlockPos pos);

    DifficultyQuery ABSENT = new DifficultyQuery() {
        @Override
        public double of(ServerPlayer player) {
            return 100;
        }

        @Override
        public double near(ServerLevel level, BlockPos pos) {
            return 100;
        }

        @Override
        public double regional(ServerLevel level, BlockPos pos) {
            return level.getCurrentDifficultyAt(pos).getSpecialMultiplier();
        }

        @Override
        public float strengthCap(ServerLevel level, BlockPos pos) {
            return 100;
        }
    };
    ServiceKey<DifficultyQuery> KEY = new ServiceKey<>(ApocLib.id("difficulty"), DifficultyQuery.class, ABSENT);

    static DifficultyQuery get() {
        return ApocServices.get(KEY);
    }
}
