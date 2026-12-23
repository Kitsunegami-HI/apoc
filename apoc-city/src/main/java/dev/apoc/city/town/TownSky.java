package dev.apoc.city.town;

import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Towns;
import dev.apoc.fx.Atmosphere;
import dev.apoc.fx.AtmosphereOptions;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import mcjty.lostcities.worldgen.IDimensionInfo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The air over a town: overcast, hazy and drained of colour. It is an atmosphere of apoc-fx ({@code
 * assets/apoc_city/apoc_fx/atmosphere/town.json}), as strong as its player is near a town, and lies under those of the
 * disasters. The client forgets it when its player joins or goes to another dimension, so then it is sent again.
 */
@EventBusSubscriber(modid = ApocCity.MODID)
public final class TownSky {
    public static final ResourceLocation TOWN = ApocCity.id("town");
    /** Within how many chunks of a town all of it is there, and from how many none of it. */
    static final int FULL = 2, NONE = 8;
    /** Ticks between two looks at the players, and those a change takes: some seconds, to walk into it without seeing it come. */
    private static final int EVERY = 20, EASE = 80;
    /** Under the disasters, which are at 0. */
    private static final int UNDER = -1;

    /** Where it goes: apoc-fx, or a GameTest listening in. */
    public interface Screen {
        void show(ServerPlayer player, float strength, int ticks);
    }

    private static final Screen FX = (player, strength, ticks) -> {
        if (strength > 0) Atmosphere.set(player, TOWN, TOWN, strength, ticks, UNDER, AtmosphereOptions.NONE);
        else Atmosphere.clear(player, TOWN, ticks);
    };

    /** What a player was last told, and where. */
    private record Told(ResourceKey<Level> dimension, ChunkPos chunk, float strength) {}

    private static final Map<UUID, Told> TOLD = new HashMap<>();
    private static Screen screen = FX;

    private TownSky() {}

    /** For the GameTests: everything goes to {@code listener} instead; null to go back. */
    public static void setTestScreen(@Nullable Screen listener) {
        screen = listener == null ? FX : listener;
        TOLD.clear();
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY == 0) look(event.getServer());
    }

    /** Looks at every player, and tells those who came to another chunk what changed. */
    public static void look(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) look(player);
    }

    public static void look(ServerPlayer player) {
        ResourceKey<Level> dimension = player.serverLevel().dimension();
        Told was = TOLD.get(player.getUUID());
        boolean known = was != null && was.dimension == dimension;
        if (known && was.chunk.equals(player.chunkPosition())) return;
        IDimensionInfo of = Towns.of(player.serverLevel());
        float strength = of == null ? 0 : strength(of, player.chunkPosition()), before = known ? was.strength : 0;
        TOLD.put(player.getUUID(), new Told(dimension, player.chunkPosition(), strength));
        if (strength != before) screen.show(player, strength, EASE);
    }

    /** How much of a town's air there is over a chunk, 0 to 1. */
    public static float strength(IDimensionInfo of, ChunkPos at) {
        for (int away = 0; away < NONE; away++) for (int i = -away; i < Math.max(away, 1); i++) {
            if (Towns.land(of, at.x + i, at.z - away) || Towns.land(of, at.x + away, at.z + i) || Towns.land(of, at.x - i, at.z + away) || Towns.land(of, at.x - away, at.z - i))
                return Math.min(1, (NONE - away) / (float) (NONE - FULL));
        }
        return 0;
    }

    @SubscribeEvent
    static void onLogIn(PlayerEvent.PlayerLoggedInEvent event) {
        TOLD.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onLogOut(PlayerEvent.PlayerLoggedOutEvent event) {
        TOLD.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        TOLD.clear();
    }
}
