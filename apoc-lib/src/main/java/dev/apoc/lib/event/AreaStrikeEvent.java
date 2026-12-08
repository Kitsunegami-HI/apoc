package dev.apoc.lib.event;

import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A blast over an area that should also thin out hordes: the ark's guns, an anomaly, a trap. Real entities take damage
 * the normal way; this is for what is not a real entity, the proxied bodies of a horde, which apoc-mobs removes by
 * density and reports in {@link #removed()}. Server side, on the game bus.
 */
public class AreaStrikeEvent extends Event {
    private final ServerLevel level;
    private final Vec3 center;
    private final float radius;
    private final float power;
    private final ResourceLocation kind;
    private final @Nullable Entity cause;
    private int removed;

    /**
     * @param power how hard, as the damage a real entity at the center would take
     * @param kind  what struck (such as {@code apoc_ark:shell}), for data and logs
     */
    public AreaStrikeEvent(ServerLevel level, Vec3 center, float radius, float power, ResourceLocation kind, @Nullable Entity cause) {
        this.level = level;
        this.center = center;
        this.radius = radius;
        this.power = power;
        this.kind = kind;
        this.cause = cause;
    }

    /** Posts a strike and returns how many proxied bodies it removed. */
    public static int post(ServerLevel level, Vec3 center, float radius, float power, ResourceLocation kind, @Nullable Entity cause) {
        return NeoForge.EVENT_BUS.post(new AreaStrikeEvent(level, center, radius, power, kind, cause)).removed();
    }

    public ServerLevel level() {
        return level;
    }

    public Vec3 center() {
        return center;
    }

    public float radius() {
        return radius;
    }

    public float power() {
        return power;
    }

    public ResourceLocation kind() {
        return kind;
    }

    public @Nullable Entity cause() {
        return cause;
    }

    /** Called by whoever settles the strike. */
    public void addRemoved(int count) {
        removed += count;
    }

    public int removed() {
        return removed;
    }
}
