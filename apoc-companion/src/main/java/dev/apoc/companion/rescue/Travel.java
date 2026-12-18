package dev.apoc.companion.rescue;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.service.ArkQuery;
import java.util.Comparator;
import javax.annotation.Nullable;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Taking a companion aboard on her own (design doc: companions, 倒下、待救和复活): to the ark's infirmary when she counts as
 * dead, to its arrivals hall when she gives up keeping watch for her owner. Where: the lib's {@link ArkQuery} (lib 1.26.0,
 * with no player to ask for); without an ark, the world's spawn. How: within a world, a step there; to another, with a
 * permit for the ark's gate (issued as {@link #ISSUER}), rebuilt there from her saved data as any change of world is (her
 * body, her hire, what she has on her all go with her). The far end is loaded first, and kept a while.
 */
public final class Travel {
    /** Who issues her permit: {@code apoc_companion:rescue}. */
    public static final ResourceLocation ISSUER = ApocCompanion.id("rescue");
    /** How long the far end is kept loaded once she is there (ticks): until she has settled in. */
    private static final TicketType<ChunkPos> ARRIVAL = TicketType.create("apoc_companion_arrival", Comparator.comparingLong(ChunkPos::toLong), 100);
    /** How long her permit holds (ticks): the trip is made at once. */
    private static final int PERMIT = 40;

    private Travel() {}

    /** Where one who comes back for {@code reason} is taken aboard: the ark's point for it; without an ark, the world's spawn. */
    public static GlobalPos point(MinecraftServer server, ArkQuery.Return reason) {
        return ArkQuery.get().returnPoint(server, reason).orElseGet(() -> GlobalPos.of(Level.OVERWORLD, server.overworld().getSharedSpawnPos()));
    }

    /**
     * Takes {@code her} to {@code to}, standing on its block, and returns her there: herself within a world, her rebuilt
     * self in another; null if that world is not there or the trip was refused.
     */
    public static @Nullable CompanionEntity to(CompanionEntity her, GlobalPos to) {
        MinecraftServer server = her.getServer();
        ServerLevel level = server == null ? null : server.getLevel(to.dimension());
        if (level == null) return null;
        ChunkPos chunk = new ChunkPos(to.pos());
        level.getChunkSource().addRegionTicket(ARRIVAL, chunk, 1, chunk);
        level.getChunk(chunk.x, chunk.z);
        Vec3 at = Vec3.atBottomCenterOf(to.pos());
        her.getNavigation().stop();
        if (her.level() == level) {
            her.teleportTo(at.x, at.y, at.z);
            return her;
        }
        TravelPermit.grant(her, to.dimension(), PERMIT, ISSUER);
        Entity there = her.changeDimension(new DimensionTransition(level, at, Vec3.ZERO, her.getYRot(), her.getXRot(), DimensionTransition.DO_NOTHING));
        return there instanceof CompanionEntity c ? c : null;
    }
}
