package dev.apoc.lib.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Something drives the infected off: whoever posts it says from where, how far it reaches and how long they keep away;
 * apoc-mobs has its infected do so (not the elites, the bosses or those asleep). Server side, on
 * {@link NeoForge#EVENT_BUS}; not cancellable. Lib 1.43.0.
 */
public class RepelEvent extends Event {
    private final ServerLevel level;
    private final Vec3 from;
    private final double radius;
    private final int ticks;

    /**
     * @param radius how far it reaches, in blocks
     * @param ticks  how long they run from it
     */
    public RepelEvent(ServerLevel level, Vec3 from, double radius, int ticks) {
        this.level = level;
        this.from = from;
        this.radius = radius;
        this.ticks = ticks;
    }

    public static void post(ServerLevel level, Vec3 from, double radius, int ticks) {
        NeoForge.EVENT_BUS.post(new RepelEvent(level, from, radius, ticks));
    }

    public ServerLevel level() {
        return level;
    }

    public Vec3 from() {
        return from;
    }

    public double radius() {
        return radius;
    }

    public int ticks() {
        return ticks;
    }
}
