package dev.apoc.raid.extraction;

import dev.apoc.lib.service.ArkQuery;
import dev.apoc.raid.RaidConfig;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * The camp on the ground under the ark (decided item 28): where apoc-ark says the ark is anchored
 * ({@link ArkQuery#anchorage}), a pad people call a pickup to ({@link Pickups}). Without apoc-ark there is no camp. It is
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

    /**
     * Sees that the camp has a pickup beacon: if none stands within {@link ExtractionPoint#SETTLE} blocks of the anchorage
     * (the camp's buildings bring their own), one takes the place of a block of the ground there, once it is loaded, though
     * not of one that holds something (a barrel).
     */
    public static void keepABeacon(MinecraftServer server) {
        Optional<GlobalPos> camp = anchorage(server);
        ServerLevel level = camp.map(c -> server.getLevel(c.dimension())).orElse(null);
        if (level == null) return;
        BlockPos at = camp.get().pos();
        int reach = ExtractionPoint.SETTLE;
        if (PickupBeacons.of(level).anyNear(at, reach) || !level.hasChunksAt(at.offset(-reach, 0, -reach), at.offset(reach, 0, reach))) return;
        Vec3 stand = ExtractionPoint.settle(level, at, ground -> !ground.hasBlockEntity());
        if (stand != null) level.setBlockAndUpdate(BlockPos.containing(stand).below(), Extractions.PICKUP_BEACON.get().defaultBlockState());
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
