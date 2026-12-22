package dev.apoc.lib.event;

import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Fire burns on the ground: a burning bottle's pool, thermite. Posted by whoever's fire it is, again and again as long as
 * it burns (about twice a second), for what burns in it that is no entity: the entities it hurts itself. Such a fire puts
 * no fire blocks down. Server side, on {@link NeoForge#EVENT_BUS}; not cancellable. Lib 1.41.0.
 */
public class FireEvent extends Event {
    private final ServerLevel level;
    private final Vec3 center;
    private final double radius, height;
    private final @Nullable Entity owner;

    /**
     * @param center the middle of it, on the ground
     * @param radius how far out it burns, in blocks
     * @param height how high
     * @param owner  whose it is, if anyone's
     */
    public FireEvent(ServerLevel level, Vec3 center, double radius, double height, @Nullable Entity owner) {
        this.level = level;
        this.center = center;
        this.radius = radius;
        this.height = height;
        this.owner = owner;
    }

    public static void post(ServerLevel level, Vec3 center, double radius, double height, @Nullable Entity owner) {
        NeoForge.EVENT_BUS.post(new FireEvent(level, center, radius, height, owner));
    }

    public ServerLevel level() {
        return level;
    }

    public Vec3 center() {
        return center;
    }

    public double radius() {
        return radius;
    }

    public double height() {
        return height;
    }

    public @Nullable Entity owner() {
        return owner;
    }

    /** The blocks it burns at: those whose middle is within its radius, from one below its ground to its height. The same position is given again, moved: copy one to keep it. */
    public Stream<BlockPos> blocks() {
        BlockPos from = BlockPos.containing(center.x - radius, center.y - 1, center.z - radius), to = BlockPos.containing(center.x + radius, center.y + height, center.z + radius);
        return BlockPos.betweenClosedStream(from, to).filter(p -> {
            double dx = p.getX() + 0.5 - center.x, dz = p.getZ() + 0.5 - center.z;
            return dx * dx + dz * dz <= radius * radius;
        });
    }
}
