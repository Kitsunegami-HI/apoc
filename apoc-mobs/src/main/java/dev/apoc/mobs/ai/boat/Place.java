package dev.apoc.mobs.ai.boat;

import dev.apoc.lib.service.WalkableBoats;
import dev.apoc.mobs.entity.Boats;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Somewhere to go: in the world, or on a boat one walks about on ({@link WalkableBoats}), and then it goes where she goes. What
 * was heard aboard is still to be found there when she has sailed on.
 *
 * @param on the boat; null if it is on none
 * @param at where that is, from her middle and by which way she heads; in the world without her
 */
public record Place(@Nullable Entity on, Vec3 at) {
    /** So near her hull it is on her, in blocks. */
    private static final double ON = 0.05;

    /** What is at {@code at} now. */
    public static Place of(Level level, Vec3 at) {
        return on(level instanceof ServerLevel server ? Boats.near(server, at, ON) : null, at);
    }

    /** What of {@code boat} is at {@code at} now. */
    public static Place on(@Nullable Entity boat, Vec3 at) {
        return new Place(boat, boat == null ? at : at.subtract(boat.position()).yRot(boat.getYRot() * Mth.DEG_TO_RAD));
    }

    /** Where that is by now. */
    public Vec3 now() {
        return on == null ? at : on.position().add(at.yRot(-on.getYRot() * Mth.DEG_TO_RAD));
    }
}
