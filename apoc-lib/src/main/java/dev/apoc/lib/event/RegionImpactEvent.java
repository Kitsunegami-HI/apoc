package dev.apoc.lib.event;

import dev.apoc.lib.region.RegionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Asks apoc-raid, which owns regions, to add depletion or miasma to one: a companion sent on an errand, a supply drop,
 * an anomaly. Without apoc-raid nothing happens. Server side, on the game bus.
 */
public class RegionImpactEvent extends Event {
    private final ServerLevel level;
    private final RegionPos region;
    private final float depletion;
    private final float miasma;
    private final ResourceLocation cause;

    /**
     * @param depletion how much depletion to add, on the region's 0–100 scale (negative takes away)
     * @param miasma    how much miasma to add, likewise
     */
    public RegionImpactEvent(ServerLevel level, RegionPos region, float depletion, float miasma, ResourceLocation cause) {
        this.level = level;
        this.region = region;
        this.depletion = depletion;
        this.miasma = miasma;
        this.cause = cause;
    }

    public static void post(ServerLevel level, RegionPos region, float depletion, float miasma, ResourceLocation cause) {
        NeoForge.EVENT_BUS.post(new RegionImpactEvent(level, region, depletion, miasma, cause));
    }

    public ServerLevel level() {
        return level;
    }

    public RegionPos region() {
        return region;
    }

    public float depletion() {
        return depletion;
    }

    public float miasma() {
        return miasma;
    }

    public ResourceLocation cause() {
        return cause;
    }
}
