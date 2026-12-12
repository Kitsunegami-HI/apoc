package dev.apoc.ark.landing;

import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.lib.region.RegionPos;
import io.netty.buffer.ByteBuf;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * Where landing pods set people down (#130): the square round the ark's anchor on the surface, {@code radius} blocks
 * from it each way along x and along z, both edges included. The anchor is where the ark last moored after a voyage
 * ({@link ArkVoyage}); until it has sailed, {@code [ark] anchor}, or the world spawn when that is empty, so the ground
 * players first see is in the middle of it. Both kinds of pod land only inside it,
 * and inside the surface's world border. An anchor too near the edge of the world for the radius is moved in
 * ({@link #around}).
 *
 * @param surface the dimension the ark flies over
 * @param centerX the anchor's x
 * @param centerZ the anchor's z
 * @param radius  half the side, in blocks ({@code [ark] landingRadius})
 */
public record LandingArea(ResourceKey<Level> surface, int centerX, int centerZ, int radius) {
    public static final StreamCodec<ByteBuf, LandingArea> STREAM_CODEC = StreamCodec.composite(
            ResourceKey.streamCodec(Registries.DIMENSION), LandingArea::surface,
            ByteBufCodecs.VAR_INT, LandingArea::centerX,
            ByteBufCodecs.VAR_INT, LandingArea::centerZ,
            ByteBufCodecs.VAR_INT, LandingArea::radius,
            LandingArea::new);

    /**
     * The furthest a block can be from 0 along x or z and still be inside the world: the widest world border runs from
     * -29,999,984 to 29,999,984, that last column outside.
     */
    public static final int WORLD_EDGE = 29_999_983;

    /**
     * The landing area of {@code radius} round {@code x, z}, the anchor moved in (along x, along z or both) as far as it
     * takes for the whole area to be inside the world: at most {@link #WORLD_EDGE} less the radius from 0.
     */
    public static LandingArea around(ResourceKey<Level> surface, int x, int z, int radius) {
        int limit = Math.max(0, WORLD_EDGE - radius);
        return new LandingArea(surface, Mth.clamp(x, -limit, limit), Mth.clamp(z, -limit, limit), radius);
    }

    /** The landing area now: empty without an ark (its dimension missing) or without its surface. */
    public static Optional<LandingArea> current(MinecraftServer server) {
        if (ArkDimension.level(server) == null) return Optional.empty();
        return of(server, ArkConfig.ship());
    }

    /**
     * The landing area {@code ship} has on this server: round where the ark last moored ({@link ArkVoyage}), or else its
     * anchor, or the world spawn. Empty without its surface.
     */
    public static Optional<LandingArea> of(MinecraftServer server, ArkConfig.Ship ship) {
        if (server.getLevel(ship.surface()) == null) return Optional.empty();
        ArkVoyage voyage = ArkVoyage.get(server);
        // Under way, still where it set off from (whatever the world spawn does meanwhile); then where it moored.
        ColumnPos anchor = voyage.plan(ship).map(p -> new ColumnPos(p.fromX(), p.fromZ())).or(() -> voyage.moored(ship)).or(ship::anchor).orElseGet(() -> {
            BlockPos spawn = server.overworld().getSharedSpawnPos();
            return new ColumnPos(spawn.getX(), spawn.getZ());
        });
        return Optional.of(around(ship.surface(), anchor.x(), anchor.z(), ship.landingRadius()));
    }

    public int minX() {
        return centerX - radius;
    }

    public int maxX() {
        return centerX + radius;
    }

    public int minZ() {
        return centerZ - radius;
    }

    public int maxZ() {
        return centerZ + radius;
    }

    public boolean contains(int x, int z) {
        return Math.abs((long) x - centerX) <= radius && Math.abs((long) z - centerZ) <= radius;
    }

    /** Whether the column of {@code pos} is in the area (its y does not count). */
    public boolean contains(BlockPos pos) {
        return contains(pos.getX(), pos.getZ());
    }

    /** Whether the whole area is inside a world border of {@code size} blocks a side round {@code x, z}. */
    public boolean within(double x, double z, double size) {
        double half = size / 2;
        return minX() >= x - half && maxX() < x + half && minZ() >= z - half && maxZ() < z + half;
    }

    /** The north-west chunk the area reaches into. */
    public ChunkPos fromChunk() {
        return new ChunkPos(SectionPos.blockToSectionCoord(minX()), SectionPos.blockToSectionCoord(minZ()));
    }

    /** The south-east chunk the area reaches into. */
    public ChunkPos toChunk() {
        return new ChunkPos(SectionPos.blockToSectionCoord(maxX()), SectionPos.blockToSectionCoord(maxZ()));
    }

    /** How many chunks the area reaches into, whole or in part. */
    public int chunkCount() {
        return (toChunk().x - fromChunk().x + 1) * (toChunk().z - fromChunk().z + 1);
    }

    /** The anchor's chunk. */
    public ChunkPos centerChunk() {
        return new ChunkPos(SectionPos.blockToSectionCoord(centerX), SectionPos.blockToSectionCoord(centerZ));
    }

    /** The region the anchor is in: what {@code ArkQuery.arkRegion} reports. */
    public RegionPos region() {
        return RegionPos.ofBlock(centerX, centerZ, RegionPos.sizeChunks());
    }

    /** Every region the area reaches into, whole or in part: what {@code ArkQuery.arkRegions} reports. */
    public Set<RegionPos> regions() {
        int size = RegionPos.sizeChunks();
        RegionPos from = RegionPos.ofBlock(minX(), minZ(), size), to = RegionPos.ofBlock(maxX(), maxZ(), size);
        Set<RegionPos> all = new HashSet<>();
        for (int x = from.x(); x <= to.x(); x++) {
            for (int z = from.z(); z <= to.z(); z++) all.add(new RegionPos(x, z));
        }
        return Set.copyOf(all);
    }

    /** How the world's ark data notes the area: {@code <surface> <x> <z> <radius>}. */
    public String key() {
        return surface.location() + " " + centerX + " " + centerZ + " " + radius;
    }
}
