package dev.apoc.raid.director;

import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.difficulty.DifficultyRules;
import dev.apoc.raid.difficulty.PlayerDifficulty;
import dev.apoc.raid.difficulty.RegionalDifficulty;
import dev.apoc.raid.difficulty.StayRules;
import dev.apoc.raid.sortie.Sorties;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * What a cluster of players draws (decided item 39, #87). How many come is each player's own, summed: their
 * difficulty's {@link DifficultyRules#countFactor}, how long they have stayed out ({@link StayRules#factor}) and the
 * world's setting ({@link DifficultyRules#settingFactor}), times 0.3 for an idle player. How strong is the cluster's: its
 * group difficulty ({@link DifficultyRules#group}) and the regional difficulty where it stands ({@link RegionalDifficulty}).
 *
 * @param weights    each player's share, in the cluster's order: spawns are placed around them by it
 * @param count      players the budget counts (each weighted)
 * @param capacity   players the cap per player counts (each weighted, idle or not)
 * @param groupD     the cluster's group difficulty
 * @param special    the regional difficulty at the cluster's centre (0-1)
 * @param miasmaCap  pool entries are chosen as if the region's miasma were at most this (at the centre; each spot is
 *                   checked again by {@link #strengthAt})
 * @param eliteScale the elites' share is multiplied by this (likewise)
 */
public record Pressure(List<Double> weights, double count, double capacity, double groupD, double special, float miasmaCap,
                       double eliteScale) {
    /** An idle player counts as this much of a player. */
    static final double IDLE_WEIGHT = 0.3;

    public Pressure {
        weights = List.copyOf(weights);
    }

    /** The cluster around {@code centre}, by the running config. */
    public static Pressure of(ServerLevel level, List<? extends Player> cluster, BlockPos centre, RegionQuery.Info region,
                              DirectorSettings settings) {
        return of(level, cluster, centre, region, settings, RaidConfig.difficulty(), RaidConfig.stay());
    }

    public static Pressure of(ServerLevel level, List<? extends Player> cluster, BlockPos centre, RegionQuery.Info region,
                              DirectorSettings settings, DifficultyRules rules, StayRules stay) {
        long now = Util.getMillis();
        List<Double> weights = new ArrayList<>(cluster.size());
        List<Double> ds = new ArrayList<>(cluster.size());
        double count = 0;
        double capacity = 0;
        double setting = rules.settingFactor(level.getDifficulty());
        for (Player p : cluster) {
            ServerPlayer sp = p instanceof ServerPlayer s ? s : null;
            double d = sp != null ? PlayerDifficulty.breakdown(sp, rules).d() : rules.neutral();
            double factor = rules.countFactor(d) * (sp != null ? stay.factor(Sorties.current(sp).online()) : 1) * setting;
            boolean idle = sp != null && now - sp.getLastActionTime() > settings.idleMillis();
            double weight = factor * (idle ? IDLE_WEIGHT : 1);
            weights.add(weight);
            count += weight;
            capacity += factor;
            ds.add(d);
        }
        double groupD = rules.group(ds);
        double special = RegionalDifficulty.special(level, centre, rules, region.miasma());
        return new Pressure(weights, count, capacity, groupD, special, rules.miasmaCap(groupD, special),
                RaidConfig.farOut().elites(rules.eliteFactor(groupD) * rules.regionalElite(special), region.tier()));
    }

    /**
     * How many come for one player, as a share of the director's own numbers: their difficulty, how long they have
     * stayed out and the world's setting.
     */
    public static double factor(ServerPlayer player, DifficultyRules rules, StayRules stay) {
        return rules.countFactor(PlayerDifficulty.breakdown(player, rules).d()) * stay.factor(Sorties.current(player).online())
                * rules.settingFactor(player.serverLevel().getDifficulty());
    }

    /**
     * How strong things may be at one spot (decided item 39: the local regional difficulty where they spawn).
     *
     * @param region     the spot's region
     * @param miasma     the region's miasma as the pools are read there, capped for the group, but no less than how far
     *                   out it is makes it ({@link FarOut})
     * @param eliteScale the elites' share is multiplied by this there
     */
    public record Strength(RegionQuery.Info region, float miasma, double eliteScale) {}

    /** {@link Strength} at {@code spot} for a group of difficulty {@code groupD}. */
    public static Strength strengthAt(ServerLevel level, BlockPos spot, double groupD, DifficultyRules rules) {
        RegionQuery.Info info = RegionQuery.get().at(level, spot);
        double special = RegionalDifficulty.special(level, spot, rules, info.miasma());
        FarOut far = RaidConfig.farOut();
        return new Strength(info, far.miasma(Math.min(info.miasma(), rules.miasmaCap(groupD, special)), info.tier()),
                far.elites(rules.eliteFactor(groupD) * rules.regionalElite(special), info.tier()));
    }

    /** {@link #factor} by the running config. */
    public static double factor(ServerPlayer player) {
        return factor(player, RaidConfig.difficulty(), RaidConfig.stay());
    }
}
