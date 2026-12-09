package dev.apoc.raid.difficulty;

import dev.apoc.lib.service.DifficultyQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.RaidConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * raid's {@link DifficultyQuery} (lib 1.2.0, #109): the numbers the director itself uses, so apoc-mobs caps its threat
 * tier and thins its elites by the same ones. {@link #of} is {@link PlayerDifficulty}; {@link #near} the group rule of
 * {@link DifficultyRules#group} over the players within {@link #NEAR}; {@link #regional} {@link RegionalDifficulty};
 * {@link #strengthCap} {@link DifficultyRules#miasmaCap} of those two, as the director reads its pools by.
 */
public final class RaidDifficultyQuery implements DifficultyQuery {
    public static final RaidDifficultyQuery INSTANCE = new RaidDifficultyQuery();
    /** Players this close to a place count towards its group difficulty. */
    public static final double NEAR = 64;

    private RaidDifficultyQuery() {}

    @Override
    public double of(ServerPlayer player) {
        return PlayerDifficulty.of(player);
    }

    @Override
    public double near(ServerLevel level, BlockPos pos) {
        DifficultyRules rules = RaidConfig.difficulty();
        List<Double> ds = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.isAlive() && !p.isSpectator() && p.distanceToSqr(pos.getCenter()) <= NEAR * NEAR) {
                ds.add(PlayerDifficulty.breakdown(p, rules).d());
            }
        }
        // Nobody near: nobody to ease things for.
        return ds.isEmpty() ? 100 : rules.group(ds);
    }

    @Override
    public double regional(ServerLevel level, BlockPos pos) {
        // With raid's regional difficulty off, this is vanilla's own, as without raid.
        return RegionalDifficulty.at(level, pos, RaidConfig.difficulty()).getSpecialMultiplier();
    }

    @Override
    public float strengthCap(ServerLevel level, BlockPos pos) {
        DifficultyRules rules = RaidConfig.difficulty();
        float miasma = RegionQuery.get().at(level, pos).miasma();
        return rules.miasmaCap(near(level, pos), RegionalDifficulty.special(level, pos, rules, miasma));
    }
}
