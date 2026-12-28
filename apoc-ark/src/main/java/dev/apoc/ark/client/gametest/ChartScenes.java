package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.chart.ChartTables;
import dev.apoc.ark.client.ArkSights;
import dev.apoc.ark.client.ChartScreen;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.VoyageVote;
import dev.apoc.ark.voyage.Votes;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.map.client.TerrainClient;
import dev.apoc.map.client.TerrainMapWidget;
import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the chart table and its screen ({@code ./gradlew :apoc-ark:runClient
 * -ParkScenes=chart}), in a default world (seed 1, so runs compare) once the landing area has been prepared. The table
 * on the placeholder hull's bridge; the chart as it opens, with a region picked, with someone else's vote running (a
 * stand-in proposer who is not online, so it runs until its time is up), the chat once the player has proposed a voyage
 * and, alone online, passed it, and the chart counting down. Two stand-in corpses lie on the surface (there is no
 * apoc-raid). Pictures go to {@code screenshots/apoc-ark-chart_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class ChartScenes {
    static final String MODE = "chart";
    private static final Logger LOG = LogUtils.getLogger();
    static final String BRIDGE = "bridge";
    private static final boolean ROOM = BRIDGE.equals(System.getProperty("apoc.ark.scenes"));
    private static final boolean ENABLED = ROOM || MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    /** Ticks for a screen's map to fetch its tiles before the picture. */
    private static final int MAP_TICKS = 120, SETTLE = 20;

    private enum Stage { TITLE, LOADING, PREPARING, BRIDGE, TABLE, OPEN, PICKED, VOTE, CHAT, UNDER_WAY, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks;
    private static volatile @Nullable BlockPos table;
    private static volatile boolean ready;
    private static int index;
    private record View(String name, double x, double y, double z, double atX, double atY, double atZ, int time) {}

    private static final View[] VIEWS = {
            new View("entry", 0, 2.85, 7.75, 0, 1.8, -.5, 6000),
            new View("bridge", 3.8, 3.1, 5.45, -.4, 1.28, -.6, 6000),
            new View("relief", -2.3, 3.95, 3.35, 0, 1.1, 0, 6000),
            new View("watch", -4, 3.5, -3.45, 1.1, 1.85, -6.35, 6000),
            new View("service", -3.3, 2.8, 3.6, -7, 1.7, 1.8, 6000),
            new View("exterior", -13, 8, 13, 0, 2.6, 0, 6000),
            new View("sunset", -3.65, 2.78, 5.6, .4, 1.65, -.1, 11800),
            new View("night", 3.95, 3.25, 5.55, 0, 1.55, -.25, 18000)
    };

    private ChartScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        if (MC.screen != null && stage.ordinal() > Stage.TABLE.ordinal()) cursorAside();
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    if (ROOM) ArkConfig.overridePregen(new ArkConfig.Pregen(12, 0));
                    MC.getWindow().setWindowed(ROOM ? 1600 : 1280, ROOM ? 960 : 800);
                    MC.options.guiScale().set(2);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-chart", true);
                    next(Stage.LOADING);
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                onServer(ChartScenes::board);
                next(Stage.PREPARING);
            }
            case PREPARING -> {
                onServer(p -> ready = LandingArea.current(p.server).map(a -> LandingPregen.ready(p.server, a)).orElse(false));
                if (ticks % 200 == 0) LOG.info("apoc-ark chart scenes: waiting for the landing area to be ready");
                if (!ready || table == null || ticks < 100) return;
                MC.options.hideGui = true;
                if (ROOM) {
                    ArkSights.place().ifPresent(p -> TerrainClient.refresh(p.surface()));
                    onServer(p -> look(p, VIEWS[0]));
                    next(Stage.BRIDGE);
                } else {
                    onServer(ChartScenes::lookAtTable);
                    next(Stage.TABLE);
                }
            }
            case BRIDGE -> {
                if (ticks < (index == 0 ? 280 : 55)) return;
                grab(VIEWS[index].name);
                if (++index < VIEWS.length) {
                    onServer(p -> look(p, VIEWS[index]));
                    ticks = 0;
                } else {
                    onServer(p -> look(p, new View("table", .4, 2.35, 3.9, 0, 1.0, 0, 6000)));
                    next(Stage.TABLE);
                }
            }
            case TABLE -> {
                if (ticks < 60) return;
                grab("table");
                MC.options.hideGui = false;
                onServer(p -> ChartTables.open(p, table));
                next(Stage.OPEN);
            }
            case OPEN -> {
                // The estimated ground is worked out on the server's background thread: wait for every tile asked for.
                if (ticks < MAP_TICKS || !(MC.screen instanceof ChartScreen) || TerrainClient.asking() > 0 && ticks < MAP_TICKS * 5) return;
                LOG.info("apoc-ark chart scenes: the map's tiles took {} ticks; {} still asked for", ticks, TerrainClient.asking());
                grab("open");
                if (ROOM) {
                    next(Stage.DONE);
                    MC.stop();
                    return;
                }
                // The region east of the ark, as a player's click picks it.
                TerrainMapWidget map = map();
                double x = map.getX() + map.getWidth() * (0.5 + 1.0 / 7), y = map.getY() + map.getHeight() * 0.5;
                MC.screen.mouseClicked(x, y, 0);
                MC.screen.mouseReleased(x, y, 0);
                next(Stage.PICKED);
            }
            case PICKED -> {
                if (ticks < SETTLE) return;
                grab("picked");
                onServer(ChartScenes::someoneElsesVote);
                next(Stage.VOTE);
            }
            case VOTE -> {
                if (ticks < 40) return;
                grab("vote");
                onServer(p -> {
                    ArkVoyage.get(p.server).voteForTests(null);
                    // The player proposes the region north-east of the ark: alone online, their own ballot passes it.
                    RegionPos there = LandingArea.current(p.server).orElseThrow().region().offset(1, -1);
                    ChartTables.propose(p, table, there.x(), there.z());
                });
                next(Stage.CHAT);
            }
            case CHAT -> {
                if (ticks == 10) MC.setScreen(null);
                if (ticks < 30) return;
                grab("chat");
                onServer(p -> ChartTables.open(p, table));
                next(Stage.UNDER_WAY);
            }
            case UNDER_WAY -> {
                if (ticks < MAP_TICKS / 2 || !(MC.screen instanceof ChartScreen)) return;
                grab("under_way");
                next(Stage.DONE);
                onServer(p -> MC.execute(() -> {
                    LOG.info("apoc-ark chart scenes done: pictures in {}", MC.gameDirectory.toPath().resolve("screenshots"));
                    MC.stop();
                }));
            }
            default -> {}
        }
    }

    private static void next(Stage to) {
        stage = to;
        ticks = 0;

        LOG.info("apoc-ark chart scenes: {}", to);
    }

    /**
     * Has the game take the cursor to be in the window's corner, where no tooltip comes up: a screen opening puts it in
     * the middle, over the map, and the window may not have the focus for the system to move it.
     */
    private static void cursorAside() {
        try {
            for (String name : new String[] {"xpos", "ypos"}) {
                Field f = MouseHandler.class.getDeclaredField(name);
                f.setAccessible(true);
                f.setDouble(MC.mouseHandler, 2);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not move the cursor aside", e);
        }
    }

    private static TerrainMapWidget map() {
        return MC.screen.children().stream().filter(TerrainMapWidget.class::isInstance).map(TerrainMapWidget.class::cast).findFirst().orElseThrow();
    }

    private static void grab(String shot) {
        String name = "apoc-ark-chart_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> LOG.info("apoc-ark chart scene {}: {}", name, m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /**
     * Noon, clear sky; aboard, in the arrivals hall; the chart table found; fuel in the tank and in hand; two stand-in
     * corpses on the ground north-west and south-east of the anchor.
     */
    private static void board(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel ark = ArkDimension.level(server);
        ark.setDayTime(6000);
        server.overworld().setDayTime(6000);
        server.overworld().setWeatherParameters(6000, 0, false, false);
        ArkState.Spot arrivals = ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow(() -> new IllegalStateException("no arrivals hall: is the hull placed?"));
        ArkTravel.bringAboard(player, arrivals, ApocArk.id("scenes"));
        BlockPos center = ArkConfig.ship().hullCenter();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-30, 0, -30), center.offset(30, 3, 30))) {
            if (ark.getBlockState(p).is(ArkBlocks.CHART_TABLE.get())) table = p.immutable();
        }
        if (table == null) throw new IllegalStateException("no chart table on the hull");
        ArkVoyage.get(server).setFuel(20);
        player.getInventory().setItem(0, new ItemStack(ArkItems.FUEL_CANISTER.get(), 9));
        player.getInventory().setItem(1, new ItemStack(ArkItems.CHART_TABLE.get()));
        BlockPos spawn = server.overworld().getSharedSpawnPos();
        ChartTables.corpsesForTests(s -> List.of(
                new CorpseQuery.Corpse(UUID.randomUUID(), UUID.randomUUID(), "Alice", GlobalPos.of(Level.OVERWORLD, spawn.offset(-180, 0, -120))),
                new CorpseQuery.Corpse(UUID.randomUUID(), UUID.randomUUID(), "Bob", GlobalPos.of(Level.OVERWORLD, spawn.offset(420, 0, 260)))));
    }

    private static void look(ServerPlayer player, View view) {
        ServerLevel level = player.serverLevel();
        level.setDayTime(view.time);
        player.server.overworld().setDayTime(view.time);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        Vec3 eye = Vec3.atBottomCenterOf(table).add(view.x, view.y, view.z);
        Vec3 d = Vec3.atBottomCenterOf(table).add(view.atX, view.atY, view.atZ).subtract(eye);
        player.teleportTo(level, eye.x, eye.y - player.getEyeHeight(), eye.z,
                (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90, (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    /** Stands in the bridge's doorway, looking at the table. */
    private static void lookAtTable(ServerPlayer player) {
        Vec3 eye = Vec3.atBottomCenterOf(table).add(0.9, 1.75, 3.6), at = Vec3.atCenterOf(table).add(0, 0.1, 0);
        Vec3 d = at.subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f, pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
        player.teleportTo(player.serverLevel(), eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
    }

    /** A vote proposed by someone not online, on the region south-west of the ark, that nobody online has voted on. */
    private static void someoneElsesVote(ServerPlayer player) {
        MinecraftServer server = player.server;
        LandingArea here = LandingArea.current(server).orElseThrow();
        RegionPos region = here.region().offset(-1, 1);
        ColumnPos to = Votes.destination(region);
        ArkVoyage.get(server).voteForTests(VoyageVote.propose(1000, UUID.randomUUID(), "Alice", region.x(), region.z(), to.x(), to.z(), Votes.cost(here, to),
                server.overworld().getGameTime(), ArkConfig.chart().voteTicks()));
    }
}
