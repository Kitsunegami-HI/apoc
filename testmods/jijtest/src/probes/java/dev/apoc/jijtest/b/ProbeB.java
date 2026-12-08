package dev.apoc.jijtest.b;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.RegionQuery;
import java.util.Optional;
import net.neoforged.fml.common.Mod;

/** Embeds apoc-lib 0.1.1 and provides a region query that answers miasma 42 everywhere. */
@Mod("apoc_probe_b")
public final class ProbeB {
    public static final RegionQuery.Info ANSWER = new RegionQuery.Info(42, 0, 1, Optional.empty(), SurgePhase.CALM, false, 0);

    public ProbeB() {
        ApocServices.provide(RegionQuery.KEY, (level, pos) -> ANSWER, "apoc_probe_b");
    }
}
