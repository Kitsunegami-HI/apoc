package dev.apoc.raid.director;

import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.surge.Surges;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** A wave of the infected called by something loud: a signal flare, a supply crate coming down. */
public final class Waves {
    /** Director looks a wave is when there is no horde service. */
    private static final int LOOKS = 3;

    private Waves() {}

    /**
     * A horde from apoc-mobs if it takes the request; otherwise a few looks of the director around {@code around}: by its
     * own rules, so nothing while mob spawning is off or the difficulty is peaceful.
     */
    public static void call(ServerLevel level, BlockPos at, List<ServerPlayer> around, int size, ResourceLocation cause) {
        int tier = RegionQuery.get().at(level, at).tier();
        Optional<UUID> horde = Surges.hordes().request(level, new HordeService.Request(at, size, tier, Optional.empty(), cause));
        if (horde.isPresent() || around.isEmpty() || !Director.mobsSpawn(level)) return;
        for (int i = 0; i < LOOKS; i++) Director.evaluate(level, around, RaidConfig.director(), SpawnPools.all(), level.getRandom());
    }
}
