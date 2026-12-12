package dev.apoc.ark.ship;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.voyage.VoyagePlan;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Where the ark hangs over the surface, as far as anyone can see: the hull's middle, aboard and over the ground. The
 * ark is never really there (it is a dimension of its own); clients draw the ground far below it, and its silhouette
 * far above the ground, by this.
 *
 * @param dimension the ark's dimension
 * @param surface   the dimension it flies over
 * @param hull      the hull's bottom middle, aboard ({@code [ark] hullCenter} when it was placed)
 * @param over      where that is over the surface: the landing area's anchor, {@code [ark] hoverHeight} up; under way,
 *                  where it set off from until it moors (clients follow the voyage's plan meanwhile)
 * @param corner    the hull's north-west bottom corner, aboard: where its silhouette starts
 */
public record ArkPlace(ResourceKey<Level> dimension, ResourceKey<Level> surface, BlockPos hull, BlockPos over, BlockPos corner) {
    public static final StreamCodec<ByteBuf, ArkPlace> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), ArkPlace::dimension,
            ResourceKey.streamCodec(Registries.DIMENSION), ArkPlace::surface,
            BlockPos.STREAM_CODEC, ArkPlace::hull,
            BlockPos.STREAM_CODEC, ArkPlace::over,
            BlockPos.STREAM_CODEC, ArkPlace::corner,
            ArkPlace::new);

    /** Where the ark is now; empty with no hull placed, or nothing under it. */
    public static Optional<ArkPlace> current(MinecraftServer server) {
        ArkConfig.Ship ship = ArkConfig.ship();
        if (ship.dimension().equals(ship.surface())) return Optional.empty();
        return LandingArea.current(server).flatMap(area -> ArkHull.box(server).map(box -> new ArkPlace(ship.dimension(), ship.surface(),
                new BlockPos(box.minX() + box.getXSpan() / 2, box.minY(), box.minZ() + box.getZSpan() / 2),
                new BlockPos(area.centerX(), ship.hoverHeight(), area.centerZ()),
                new BlockPos(box.minX(), box.minY(), box.minZ()))));
    }

    /** Added to a place on the surface, where it shows aboard. */
    public Vec3 surfaceToAboard() {
        return surfaceToAboard(Vec3.atLowerCornerOf(over));
    }

    /** Where the hull's corner shows over the surface. */
    public Vec3 cornerOverSurface() {
        return cornerOverSurface(Vec3.atLowerCornerOf(over));
    }

    /** As {@link #surfaceToAboard()}, with the hull's middle seeming to hang over {@code overAt} instead (under way). */
    public Vec3 surfaceToAboard(Vec3 overAt) {
        return Vec3.atLowerCornerOf(hull).subtract(overAt);
    }

    /** As {@link #cornerOverSurface()}, with the hull's middle seeming to hang over {@code overAt} instead (under way). */
    public Vec3 cornerOverSurface(Vec3 overAt) {
        return Vec3.atLowerCornerOf(corner).subtract(surfaceToAboard(overAt));
    }

    /**
     * Where the hull's middle seems to hang over the surface at {@code time} (game ticks, with a fraction for the frame):
     * where {@code voyage} has got to, or {@link #over} with none (moored) or one over another surface. Clients draw the
     * ground below by this; someone who jumps off comes down by it.
     */
    public Vec3 overAt(@Nullable VoyagePlan voyage, double time) {
        if (voyage == null || !voyage.surface().equals(surface)) return Vec3.atLowerCornerOf(over);
        VoyagePlan.Point at = voyage.at(time);
        return new Vec3(at.x(), over.getY(), at.z());
    }
}
