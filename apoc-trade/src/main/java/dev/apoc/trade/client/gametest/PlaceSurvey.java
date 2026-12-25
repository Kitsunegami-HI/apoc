package dev.apoc.trade.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.place.Places;
import dev.apoc.trade.place.Site;
import dev.apoc.trade.trust.Faction;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): which places of the commissions there are under a real ark in an ordinary world
 * ({@code ./gradlew :apoc-trade:runClient -PtradeScenes=survey -PtradeSeed=<seed>
 * -PtradeWith=apoc-ark,apoc-facility,apoc-raid,apoc-city}): over the town nearest the spawn, if there is one. Once the ark has made its landing area and nothing more has
 * turned up for a while, it is logged: each place, how many of it there are and where, whether the spots of the nearest can
 * be stood at as the world made them, and what every faction offers. Then the client quits. No sound.
 */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class PlaceSurvey {
    static final String MODE = "survey";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.trade.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    /** Ticks without another building before the land is taken to be made, and the most to wait at all. */
    private static final int QUIET = 1200, MOST = 7200;

    private static boolean made, done;
    private static int ticks, since, known = -1;

    private PlaceSurvey() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        if (!made) {
            for (SoundSource source : SoundSource.values()) MC.options.getSoundSourceOptionInstance(source).set(0D);
            if (MC.screen instanceof AccessibilityOnboardingScreen) MC.setScreen(new TitleScreen());
            else if (MC.screen instanceof TitleScreen && MC.getOverlay() == null) {
                made = true;
                createWorld();
            }
            return;
        }
        MinecraftServer server = MC.getSingleplayerServer();
        if (MC.player == null || server == null) return;
        MC.options.pauseOnLostFocus = false;
        ticks++;
        if (ticks == 1) server.execute(() -> toTown(server.overworld()));
        if (ticks % 100 != 0) return;
        server.execute(() -> {
            int now = Place.LOADER.entries().values().stream().mapToInt(p -> Places.all(server, p).size()).sum();
            if (now != known) {
                known = now;
                since = ticks;
                LOG.info("apoc-trade survey: {} places under the ark after {} s", now, ticks / 20);
            }
            if (ticks - since < QUIET && ticks < MOST || done) return;
            done = true;
            report(server);
            MC.execute(MC::stop);
        });
    }

    /** The ark goes by the world's spawn until it sails. */
    private static void toTown(ServerLevel level) {
        List<TownQuery.Town> towns = TownQuery.get().towns(level, new ChunkPos(level.getSharedSpawnPos()), 96);
        LOG.info("apoc-trade survey: the nearest towns are {}", towns.stream().limit(3).toList());
        if (!towns.isEmpty()) level.setDefaultSpawnPos(towns.getFirst().middle(100), 0);
    }

    private static void report(MinecraftServer server) {
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        LOG.info("apoc-trade survey: the ark is at {}, its landing area {}", ArkQuery.get().anchorage(server).orElse(null), ArkQuery.get().landingArea(server).orElse(null));
        List<Site> houses = Places.all(server, new Place(Component.empty(), List.of(), List.of(), List.of("*"), BlockPos.ZERO, Map.of(), Map.of()));
        LOG.info("apoc-trade survey: {} of a town's buildings, of these kinds: {}", houses.size(), houses.stream().map(s -> s.what().toString()).collect(Collectors.toCollection(TreeSet::new)));
        for (Map.Entry<ResourceLocation, Place> e : new TreeMap<>(Place.LOADER.entries()).entrySet()) {
            Place place = e.getValue();
            List<Site> all = Places.all(server, place);
            if (e.getKey().getPath().startsWith("gametest/")) continue;
            LOG.info("apoc-trade survey: {}: {} there: {}", e.getKey(), all.size(), all.stream().map(s -> s.what() + " at " + s.middle().toShortString() + " turned " + s.turn()).toList());
            for (Site site : all) {
                ServerLevel level = server.getLevel(site.dimension());
                place.spots().forEach((name, spot) -> {
                    BlockPos at = site.at(place, spot.middle());
                    boolean free = level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty();
                    boolean floor = !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty();
                    LOG.info("apoc-trade survey:   {} at {}: {}", name, at.toShortString(), free && floor ? "can be stood at" : "TAKEN by " + level.getBlockState(at) + " over " + level.getBlockState(at.below()));
                });
            }
        }
        new TreeMap<>(Faction.LOADER.entries()).keySet().stream().filter(f -> !f.getPath().startsWith("gametest/")).forEach(f -> LOG.info("apoc-trade survey: {} offers {}", f,
                Commissions.offered(player, f).stream().filter(c -> !c.getPath().startsWith("gametest/") && Commission.LOADER.get(c).filter(o -> !o.anywhere()).isPresent()).toList()));
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-trade-survey", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(Long.getLong("apoc.trade.seed", 1), true, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new TitleScreen());
    }
}
