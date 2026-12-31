package dev.apoc.land.look;

import dev.apoc.fx.Atmosphere;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.land.ApocLand;
import dev.apoc.land.LandConfig;
import dev.apoc.land.place.Place;
import dev.apoc.land.place.PlaceStructure;
import dev.apoc.land.place.Plan;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The air over the land: the mist, haze or ash of each look ({@link Look#air()}, an atmosphere of apoc-fx), as strong as
 * there is of that look round a player. It lies under a town's air, and that under a disaster's. And the light of a place's
 * rooms ({@link Place.Room}), for who stands in one.
 */
@EventBusSubscriber(modid = ApocLand.MODID)
public final class LandAir {
    /** Ticks between two looks at the players, and those a change takes. */
    private static final int EVERY = 20, EASE = 60;
    /** Under a town's, which is at -1. */
    private static final int UNDER = -2;
    /** Places asked about each way, and how far apart, in blocks; and how far somebody goes before it is looked at anew. */
    private static final int WIDE = 2, APART = 24, STEP = 6;
    /** How far apart those are that are asked for a look within another: one is in a grove a few steps after its edge, or a small one had no air of its own. */
    private static final int CLOSE = 8;

    /** Where it goes: apoc-fx, or a GameTest listening in. */
    public interface Screen {
        void show(ServerPlayer player, ResourceLocation air, float strength, int ticks);
    }

    private static final Screen FX = (player, air, strength, ticks) -> {
        if (strength > 0) Atmosphere.set(player, air, air, strength, ticks, UNDER, AtmosphereOptions.NONE);
        else Atmosphere.clear(player, air, ticks);
    };

    /** What a player was last told, and where. */
    private record Told(ResourceKey<Level> dimension, BlockPos at, Map<ResourceLocation, Float> airs) {}

    private static final Map<UUID, Told> TOLD = new HashMap<>();
    /** The atmosphere of the room a player was last seen in. */
    private static final Map<UUID, ResourceLocation> ROOMS = new HashMap<>();
    private static Screen screen = FX;

    private LandAir() {}

    /** For the GameTests: everything goes to {@code listener} instead; null to go back. */
    public static void setTestScreen(@Nullable Screen listener) {
        screen = listener == null ? FX : listener;
        TOLD.clear();
        ROOMS.clear();
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY == 0) look(event.getServer());
    }

    /** Looks at every player, and tells those who have gone on what changed. */
    public static void look(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) look(player);
    }

    public static void look(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos at = player.blockPosition();
        ResourceLocation room = LandConfig.LAND.get() ? room(level, at) : null, left = room == null ? ROOMS.remove(player.getUUID()) : ROOMS.put(player.getUUID(), room);
        if (left != null && !left.equals(room)) screen.show(player, left, 0, EASE);
        if (room != null && !room.equals(left)) screen.show(player, room, 1, EASE);
        Told was = TOLD.get(player.getUUID());
        if (was != null && was.dimension != level.dimension()) was = null;
        if (was != null && was.at.closerThan(at, STEP)) return;
        Map<ResourceLocation, Float> airs = LandConfig.LAND.get() ? airs(level, at) : Map.of(), before = was == null ? Map.of() : was.airs;
        TOLD.put(player.getUUID(), new Told(level.dimension(), at, airs));
        airs.forEach((air, strength) -> {
            if (!strength.equals(before.get(air))) screen.show(player, air, strength, EASE);
        });
        before.keySet().forEach(air -> {
            if (!airs.containsKey(air)) screen.show(player, air, 0, EASE);
        });
    }

    /** The atmosphere of the room of a place that is there, or null. */
    @Nullable
    public static ResourceLocation room(ServerLevel level, BlockPos at) {
        if (level.structureManager().getAllStructuresAt(at).keySet().stream().noneMatch(PlaceStructure.class::isInstance)) return null;
        for (Plan.Placed placed : Plan.of(level).near(new BoundingBox(at), 0)) {
            for (Place.Room room : placed.place().rooms()) if (room.box(placed.site().frame(), placed.site().y()).isInside(at)) return room.atmosphere();
        }
        return null;
    }

    /** What air there is at a place, and how much of each, 0 to 1. */
    public static Map<ResourceLocation, Float> airs(ServerLevel level, BlockPos at) {
        Registry<Look> looks = level.registryAccess().registryOrThrow(Look.KEY);
        Map<ResourceLocation, Float> airs = new HashMap<>();
        float each = 1f / ((2 * WIDE + 1) * (2 * WIDE + 1));
        for (int i = -WIDE; i <= WIDE; i++) for (int k = -WIDE; k <= WIDE; k++) {
            Holder<Biome> biome = level.getNoiseBiome(QuartPos.fromBlock(at.getX() + i * APART), QuartPos.fromBlock(at.getY()), QuartPos.fromBlock(at.getZ() + k * APART));
            for (Look look : looks) if (look.air().isPresent() && look.biomes().contains(biome)) airs.merge(look.air().get(), each, Float::sum);
        }
        for (Look look : looks) if (!look.within().isEmpty() && look.air().map(airs::containsKey).orElse(false)) within(looks, look, level, at, airs);
        return airs;
    }

    /** Of the air of {@code look} what those looks have that lie within it, each as much as there is of it close by. */
    private static void within(Registry<Look> looks, Look look, ServerLevel level, BlockPos at, Map<ResourceLocation, Float> airs) {
        ResourceLocation its = look.air().orElseThrow();
        float all = airs.get(its), each = all / ((2 * WIDE + 1) * (2 * WIDE + 1));
        for (int i = -WIDE; i <= WIDE; i++) for (int k = -WIDE; k <= WIDE; k++) {
            int x = at.getX() + i * CLOSE, z = at.getZ() + k * CLOSE;
            Look there = look.in(looks, level.getSeed(), x, z);
            if (there == look || there.air().isEmpty() || !look.biomes().contains(level.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(at.getY()), QuartPos.fromBlock(z)))) continue;
            airs.merge(there.air().get(), each, Float::sum);
            all -= each;
        }
        if (all > each / 2) airs.put(its, all);
        else airs.remove(its);
    }

    @SubscribeEvent
    static void onLogIn(PlayerEvent.PlayerLoggedInEvent event) {
        TOLD.remove(event.getEntity().getUUID());
        ROOMS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onLogOut(PlayerEvent.PlayerLoggedOutEvent event) {
        TOLD.remove(event.getEntity().getUUID());
        ROOMS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        TOLD.clear();
        ROOMS.clear();
    }
}
