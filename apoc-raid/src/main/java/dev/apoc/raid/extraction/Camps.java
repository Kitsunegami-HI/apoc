package dev.apoc.raid.extraction;

import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.RaidConfig;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * The camp on the ground under the ark (decided item 28): where apoc-ark says the ark is anchored
 * ({@link ArkQuery#anchorage}), an extraction point that is always open and never spent. Without apoc-ark there is no
 * camp. Whether the camp is a safe zone (no director spawns; {@link RegionQuery} reports it as one) is still the owner's
 * to decide: for now it is, within {@code campSafeRadius}, unless {@code campSafeZone} is off.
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

    /** Whether {@code pos} lies in the camp's safe zone. */
    public static boolean safeAt(ServerLevel level, BlockPos pos) {
        if (!RaidConfig.campSafeZone()) return false;
        Optional<GlobalPos> camp = anchorage(level.getServer());
        if (camp.isEmpty() || !camp.get().dimension().equals(level.dimension())) return false;
        double dx = pos.getX() - camp.get().pos().getX();
        double dz = pos.getZ() - camp.get().pos().getZ();
        double r = RaidConfig.campSafeRadius();
        return dx * dx + dz * dz <= r * r;
    }

    /** The region answer, with the camp's safe zone laid over it. */
    public static RegionQuery.Info withCamp(RegionQuery.Info info, ServerLevel level, BlockPos pos) {
        if (info.safeZone() || !safeAt(level, pos)) return info;
        return new RegionQuery.Info(info.miasma(), info.depletion(), info.tier(), info.regionType(), info.surge(), true, info.epoch());
    }
}
