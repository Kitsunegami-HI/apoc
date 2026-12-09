package dev.apoc.raid.extraction;

import dev.apoc.lib.service.ArkQuery;
import dev.apoc.raid.RaidConfig;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * The camp on the ground under the ark (decided item 28): where apoc-ark says the ark is anchored
 * ({@link ArkQuery#anchorage}), an extraction point that is always open. Without apoc-ark there is no camp. The camp is
 * a no-spawn zone, not a safe zone (owner, 2026-12-09): within {@code campNoSpawnRadius} the director spawns nothing
 * (the same veto as the no-spawn zones, unless {@code campNoSpawn} is off), but region queries report the region as it
 * is, so fights, casting and mobs breaking in go on, and what walks in from outside can overrun it.
 */
public final class Camps {
    /** Where the GameTests put a camp (there is no apoc-ark there); null for the ark's own. */
    private static @Nullable GlobalPos testAnchorage;

    private Camps() {}

    /** For the GameTests: a camp at {@code at}, as if apoc-ark anchored there; null to take it away. */
    public static void setTestAnchorage(@Nullable GlobalPos at) {
        testAnchorage = at;
    }

    public static Optional<GlobalPos> anchorage(MinecraftServer server) {
        return testAnchorage != null ? Optional.of(testAnchorage) : ArkQuery.get().anchorage(server);
    }

    /** The camp's extraction point, if there is an ark. */
    public static Optional<ExtractionPoint> point(MinecraftServer server) {
        return anchorage(server).map(a -> new ExtractionPoint(GlobalPos.of(a.dimension(), new BlockPos(a.pos().getX(), 0, a.pos().getZ())),
                ExtractionPoint.Kind.CAMP, RaidConfig.campRadius(), Requirement.NONE));
    }

    /** Whether {@code pos} lies in the camp's no-spawn zone: a column of {@code campNoSpawnRadius} round the anchorage. */
    public static boolean noSpawnAt(ServerLevel level, BlockPos pos) {
        if (!RaidConfig.campNoSpawn()) return false;
        Optional<GlobalPos> camp = anchorage(level.getServer());
        if (camp.isEmpty() || !camp.get().dimension().equals(level.dimension())) return false;
        double dx = pos.getX() - camp.get().pos().getX();
        double dz = pos.getZ() - camp.get().pos().getZ();
        double r = RaidConfig.campNoSpawnRadius();
        return dx * dx + dz * dz <= r * r;
    }
}
