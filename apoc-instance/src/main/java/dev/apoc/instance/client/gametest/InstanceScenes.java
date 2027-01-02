package dev.apoc.instance.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instance.Phase;
import dev.apoc.instance.InstanceKind;
import dev.apoc.instance.InstanceKinds;
import dev.apoc.instance.Instances;
import dev.apoc.instance.Visits;
import dev.apoc.instance.blueprint.Blueprint;
import dev.apoc.instance.blueprint.Marker;
import dev.apoc.instance.world.SavedChunks;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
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
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Development only ({@code -PinstanceScenes}): in a flat world of its own, puts an instance up, goes in, photographs it from
 * each marker and from above, closes it and looks through the save for what is left; so many times over. How long each took,
 * and the longest tick meanwhile, go to the log.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class InstanceScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ON = System.getProperty("apoc.instance.scenes", "").equals("show");
    private static final ResourceLocation KIND = ResourceLocation.parse(System.getProperty("apoc.instance.kind", "apoc_instance:gametest/house"));
    private static final int TIMES = Integer.getInteger("apoc.instance.times", 3);

    private enum Stage { TITLE, LOADING, BUILDING, GOING, LOOKING, CLOSING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, round, shot;
    private static long since;
    private static volatile long tickBegan, slowest;
    private static volatile Instance instance;
    private static volatile boolean closing;
    private static final AtomicReference<String> NEWS = new AtomicReference<>();

    private InstanceScenes() {}

    @SubscribeEvent
    static void before(ServerTickEvent.Pre event) {
        tickBegan = System.nanoTime();
    }

    @SubscribeEvent
    static void after(ServerTickEvent.Post event) {
        slowest = Math.max(slowest, System.nanoTime() - tickBegan);
        if (closing) gone(event.getServer());
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        switch (stage) {
            case TITLE -> title(mc);
            case LOADING -> {
                if (mc.player == null || server == null || ++ticks < 100) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                // But for one with a story, which puts things on the screen.
                mc.options.hideGui = InstanceKinds.of(KIND).flatMap(InstanceKind::story).isEmpty();
                begin(server);
            }
            case BUILDING -> {
                Instance now = instance;
                if (now == null || now.phase() != Phase.OPEN) return;
                LOG.info("SCENE {} stands after {} ms; longest tick {} ms", now, ms(since), slowest / 1_000_000);
                server.execute(() -> {
                    ServerPlayer player = player(server);
                    player.setGameMode(GameType.CREATIVE);
                    Visits.enter(player, now, now.kind().map(InstanceKind::gate).orElseThrow());
                });
                since = System.nanoTime();
                shot = 0;
                stage = Stage.GOING;
            }
            case GOING -> {
                if (mc.level == null || mc.level.dimension() != instance.setting().dimension() || mc.screen != null || !mc.levelRenderer.hasRenderedAllSections()) return;
                LOG.info("SCENE {}: the player has it all drawn after {} ms", instance, ms(since));
                ticks = 0;
                stage = Stage.LOOKING;
            }
            case LOOKING -> look(mc, server);
            case CLOSING -> {
                String news = NEWS.getAndSet(null);
                if (news == null) return;
                LOG.info("SCENE {}", news);
                if (++round < TIMES) begin(server);
                else {
                    stage = Stage.DONE;
                    LOG.info("SCENE all done");
                    mc.stop();
                }
            }
            default -> {}
        }
    }

    private static void title(Minecraft mc) {
        if (mc.screen instanceof AccessibilityOnboardingScreen) {
            mc.options.onboardAccessibility = false;
            mc.options.save();
            mc.setScreen(new TitleScreen());
        } else if (mc.screen instanceof TitleScreen) {
            createWorld(mc);
            stage = Stage.LOADING;
        }
    }

    /** As it is photographed, without a sound. */
    static void quiet(Minecraft mc) {
        mc.getWindow().setWindowed(1280, 720);
        mc.options.renderDistance().set(12);
        mc.options.pauseOnLostFocus = false;
        mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
        mc.resizeDisplay();
    }

    /** A flat world of its own, without a sound. */
    static void createWorld(Minecraft mc) {
        quiet(mc);
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings("instances", GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel("instances-" + System.currentTimeMillis(), settings, new WorldOptions(1, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
    }

    private static void begin(MinecraftServer server) {
        instance = null;
        slowest = 0;
        since = System.nanoTime();
        stage = Stage.BUILDING;
        server.execute(() -> {
            Instances.Opened opened = Instances.of(server).open(KIND, null);
            if (opened.instance() == null) throw new IllegalStateException(opened.why().getString());
            instance = opened.instance();
        });
    }

    /** From each marker, then from high over the middle; a second and a half for each. */
    private static void look(Minecraft mc, MinecraftServer server) {
        Blueprint building = instance.blueprint().orElseThrow();
        List<Marker> markers = building.markers();
        if (ticks++ == 0) {
            int from = shot;
            server.execute(() -> {
                ServerPlayer player = player(server);
                if (from < markers.size()) Visits.enter(player, instance, markers.get(from).name());
                else {
                    BlockPos middle = instance.corner().getWorldPosition().offset(building.wide() / 2, 0, building.deep() / 2);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    player.teleportTo(player.serverLevel(), middle.getX(), 64 + building.high() + building.deep() / 2.0, middle.getZ() + building.deep(), 180, 45);
                }
            });
        }
        if (ticks < 30) return;
        if (round == 0) Screenshot.grab(mc.gameDirectory, "instance-" + KIND.getPath().replace('/', '_') + "-" + (shot < markers.size() ? markers.get(shot).name() : "above") + ".png",
                mc.getMainRenderTarget(), said -> {});
        ticks = 0;
        if (++shot <= markers.size()) return;
        stage = Stage.CLOSING;
        since = System.nanoTime();
        slowest = 0;
        server.execute(() -> {
            Instances.of(server).close(instance);
            closing = true;
        });
    }

    /** On the server's thread, tick after tick, till it is gone. */
    private static void gone(MinecraftServer server) {
        if (Instances.of(server).get(instance.id()).isPresent()) return;
        closing = false;
        long took = ms(since), longest = slowest / 1_000_000;
        ServerLevel level = instance.setting().level(server);
        SavedChunks saved = new SavedChunks(level);
        ChunkPos corner = instance.corner();
        Blueprint building = instance.blueprint().orElseThrow();
        long left = ChunkPos.rangeClosed(new ChunkPos(corner.x - 24, corner.z - 24), new ChunkPos(corner.x + building.chunksWide() + 23, corner.z + building.chunksDeep() + 23))
                .filter(pos -> saved.saved(pos).join()).count();
        NEWS.set(instance + " gone after " + took + " ms; longest tick " + longest + " ms; " + left + " chunks left in the save");
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static long ms(long since) {
        return (System.nanoTime() - since) / 1_000_000;
    }
}
