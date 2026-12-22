package dev.apoc.fx.client.veil;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

/**
 * Something thin, or of nothing but light, that one sees through: a soap bubble's skin, the glow round a lamp
 * ({@link Veils}).
 *
 * @param centre  where it is, in the world
 * @param radius  how far from there anything of it may be, in blocks: with all of that out of view it is not painted
 * @param painter puts it down
 */
public record Veil(Vec3 centre, double radius, Painter painter) {
    /** Paints one, on the render thread, once a frame at the most. */
    @FunctionalInterface
    public interface Painter {
        /**
         * Corners are where they are in the world less {@code eye}, where the camera is this frame; each has a place and
         * a colour, whose alpha says how much of it there is. Anything else a corner is given is ignored.
         *
         * @param thin  quads, seen from both sides, laid over what is behind them
         * @param light triangles, seen from both sides, added to what is behind them
         */
        void paint(Vec3 eye, VertexConsumer thin, VertexConsumer light);
    }

    boolean sound() {
        return radius > 0 && Double.isFinite(radius) && Double.isFinite(centre.lengthSqr());
    }
}
