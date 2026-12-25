package dev.apoc.lib.service;

import com.mojang.serialization.Codec;
import dev.apoc.lib.ApocLib;
import dev.apoc.lib.region.RegionPos;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Where the ark is and where people come back to. Provided by apoc-ark. Without it there is no ark: no landing pods,
 * and players who extract go back to their bed or the world spawn, which the caller arranges itself.
 */
public interface ArkQuery {
    /** The surface region the ark hovers over, if there is an ark. */
    Optional<RegionPos> arkRegion(MinecraftServer server);

    /**
     * Every surface region under the ark: the ones its landing area reaches into, which may be more than
     * {@link #arkRegion}'s one (an area round the world spawn at 0 0 reaches into four). Empty if there is no ark. Lib
     * 1.3.0 (contract request #147).
     *
     * <p>By default {@link #arkRegion} alone, so an implementation from before 1.3.0, and {@link #ABSENT}, answer as
     * they did.
     */
    default Set<RegionPos> arkRegions(MinecraftServer server) {
        return arkRegion(server).map(Set::of).orElse(Set.of());
    }

    /**
     * The ark's landing area, where its pods set people down: a box on the surface, in {@link #anchorage}'s dimension, from
     * the bottom of the world to its top. What people aboard are sent to do on the ground goes by it. Empty if there is no
     * ark. Lib 1.53.0.
     *
     * <p>By default all of the regions it reaches into ({@link #arkRegions}), so an implementation from before 1.53.0
     * answers with ground up to a region's side beyond it.
     */
    default Optional<BoundingBox> landingArea(MinecraftServer server) {
        int side = RegionPos.sizeBlocks();
        return BoundingBox.encapsulatingBoxes(arkRegions(server).stream().map(r -> new BoundingBox(r.minBlockX(), DimensionType.MIN_Y, r.minBlockZ(),
                r.minBlockX() + side - 1, DimensionType.MAX_Y, r.minBlockZ() + side - 1)).toList());
    }

    /** Where on the surface the ark is anchored: drops near it land around this point. */
    Optional<GlobalPos> anchorage(MinecraftServer server);

    /** Where a player who comes back for {@code reason} lands aboard. */
    Optional<GlobalPos> returnPoint(ServerPlayer player, Return reason);

    /**
     * Where one who comes back for {@code reason} lands aboard, whoever it is (lib 1.27.0): as
     * {@link #returnPoint(ServerPlayer, Return)}, for one brought aboard with no player to ask for (a companion taken to
     * the infirmary, or coming back to the arrivals hall on her own). Empty by default, as without an ark.
     */
    default Optional<GlobalPos> returnPoint(MinecraftServer server, Return reason) {
        return Optional.empty();
    }

    /** Whether an ark module (a key apoc-ark knows, such as its pod bay) is built and working. */
    boolean moduleAvailable(MinecraftServer server, ResourceLocation module);

    /**
     * Whether {@code level} is aboard the ark (lib 1.30.0): one of the dimensions it is made of (apoc-ark's
     * {@code arkDimensions}, the hull's and the cabins' with them). The nun aboard is the infirmary's, and treats only
     * while it works; one on the surface treats whatever state it is in. False by default, as without an ark.
     */
    default boolean aboard(Level level) {
        return false;
    }

    enum Return implements StringRepresentable {
        /** A normal extraction: the arrivals hall. */
        EXTRACTED("extracted"),
        /** Carrying an infection: the quarantine deck. */
        INFECTED("infected"),
        /** Evacuated as a casualty: the infirmary. */
        CASUALTY("casualty");

        public static final Codec<Return> CODEC = StringRepresentable.fromEnum(Return::values);
        private final String name;

        Return(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    ArkQuery ABSENT = new ArkQuery() {
        @Override
        public Optional<RegionPos> arkRegion(MinecraftServer server) {
            return Optional.empty();
        }

        @Override
        public Optional<GlobalPos> anchorage(MinecraftServer server) {
            return Optional.empty();
        }

        @Override
        public Optional<GlobalPos> returnPoint(ServerPlayer player, Return reason) {
            return Optional.empty();
        }

        @Override
        public boolean moduleAvailable(MinecraftServer server, ResourceLocation module) {
            return false;
        }
    };
    ServiceKey<ArkQuery> KEY = new ServiceKey<>(ApocLib.id("ark"), ArkQuery.class, ABSENT);

    static ArkQuery get() {
        return ApocServices.get(KEY);
    }
}
