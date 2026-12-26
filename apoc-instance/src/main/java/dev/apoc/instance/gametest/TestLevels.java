package dev.apoc.instance.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.world.Setting;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.concurrent.Executor;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * The GameTest server makes vanilla's dimensions only. This makes the instances' two for it, from their data files, as
 * {@code MinecraftServer.createLevels} makes the levels of any other world: with their generator, their chunks' threads
 * and their files on disk, so that the tests put instances up and strike them out for real.
 */
@EventBusSubscriber(modid = ApocInstance.MODID)
final class TestLevels {
    private TestLevels() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onStarted(ServerStartedEvent event) {
        if (!(event.getServer() instanceof GameTestServer server)) return;
        for (Setting setting : Setting.values()) if (server.getLevel(setting.dimension()) == null) add(server, setting);
    }

    @SuppressWarnings("deprecation") // the map of levels: what Neo calls its own
    private static void add(MinecraftServer server, Setting setting) {
        ServerLevel overworld = server.overworld();
        Executor executor = ObfuscationReflectionHelper.getPrivateValue(MinecraftServer.class, server, "executor");
        LevelStorageSource.LevelStorageAccess storage = ObfuscationReflectionHelper.getPrivateValue(MinecraftServer.class, server, "storageSource");
        LevelStem stem = LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, server.registryAccess()), json(server, setting)).getOrThrow();
        ServerLevel level = new ServerLevel(server, executor, storage, new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()), setting.dimension(),
                stem, LoggerChunkProgressListener.createCompleted(), false, BiomeManager.obfuscateSeed(overworld.getSeed()), List.of(), false, overworld.getRandomSequences());
        server.forgeGetWorldMap().put(setting.dimension(), level);
        server.markWorldsDirty();
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(level));
    }

    private static JsonElement json(MinecraftServer server, Setting setting) {
        ResourceLocation id = setting.dimension().location();
        ResourceLocation file = id.withPath("dimension/" + id.getPath() + ".json");
        try (Reader reader = server.getResourceManager().openAsReader(file)) {
            return JsonParser.parseReader(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
