package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.raid.ArkRaids;
import dev.apoc.ark.raid.Raider;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): an air raid ({@code ./gradlew :apoc-ark:runClient -ParkScenes=raid}), in a default
 * world (seed 1), in Chinese. Standing on the deck: the warning (its bar and the chat), the raiders over the deck, the
 * first hit on a module, and a raider held still in front of the camera. Pictures go to
 * {@code screenshots/apoc-ark-raid_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class RaidScenes {
    static final String MODE = "raid";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();

    private enum Stage { TITLE, LANGUAGE, LOADING, WARNING, RAID, HIT, CLOSE, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks;
    private static volatile boolean hit;

    private RaidScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        if (MC.screen != null && stage.ordinal() > Stage.LOADING.ordinal()) cursorAside();
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.getLanguageManager().setSelected("zh_cn");
                    MC.reloadResourcePacks();
                    next(Stage.LANGUAGE);
                }
            }
            case LANGUAGE -> {
                if (ticks < 5 || MC.getOverlay() != null || !(MC.screen instanceof TitleScreen)) return;
                MC.getWindow().setWindowed(1280, 800);
                MC.options.guiScale().set(2);
                MC.resizeDisplay();
                PodScenes.createWorld(MC, "apoc-ark-raid", true);
                next(Stage.LOADING);
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                onServer(RaidScenes::board);
                next(Stage.WARNING);
            }
            case WARNING -> {
                if (ticks == 60) onServer(RaidScenes::onTheDeck);
                if (ticks == 120) onServer(p -> ArkRaids.get(p.server).warn(p.server, 60 * 20));
                if (ticks < 180) return;
                grab("warning");
                onServer(p -> ArkRaids.get(p.server).start(p.server));
                next(Stage.RAID);
            }
            case RAID -> {
                if (ticks < 120) return;
                grab("raid");
                next(Stage.HIT);
            }
            case HIT -> {
                onServer(p -> {
                    HullModules modules = HullModules.get(p.server);
                    for (HullModule m : HullModule.values()) if (modules.condition(m) < HullModules.FULL) hit = true;
                });
                if (!hit && ticks < 1200) return;
                if (ticks % 20 != 0 && hit) return;
                grab("hit");
                onServer(RaidScenes::holdOne);
                next(Stage.CLOSE);
            }
            case CLOSE -> {
                if (ticks < 30) return;
                MC.options.hideGui = true;
                if (ticks < 40) return;
                grab("close");
                next(Stage.DONE);
                onServer(p -> MC.execute(() -> {
                    LOG.info("apoc-ark raid scenes done: pictures in {}", MC.gameDirectory.toPath().resolve("screenshots"));
                    MC.stop();
                }));
            }
            default -> {}
        }
    }

    private static void next(Stage to) {
        stage = to;
        ticks = 0;
        LOG.info("apoc-ark raid scenes: {}", to);
    }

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

    private static void grab(String shot) {
        String name = "apoc-ark-raid_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> LOG.info("apoc-ark raid scene {}: {}", name, m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** Noon; aboard, in the arrivals hall, in creative (raiders leave the camera alone). */
    private static void board(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel ark = ArkDimension.level(server);
        ark.setDayTime(6000);
        server.overworld().setDayTime(6000);
        ArkState state = ArkState.get(server);
        ArkState.Spot arrivals = state.spot(ArkPoint.ARRIVALS).orElseThrow(() -> new IllegalStateException("no arrivals hall: is the hull placed?"));
        ArkTravel.bringAboard(player, arrivals, ApocArk.id("scenes"));
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        // A new world here is peaceful, where no raiders come.
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
    }

    /** Out on the deck, south of the middle, looking north over it and up: the rooms stand on the deck, so their floor is its. */
    private static void onTheDeck(ServerPlayer player) {
        ArkState state = ArkState.get(player.server);
        BlockPos middle = state.box().orElseThrow().getCenter();
        int floor = state.spot(ArkPoint.ARRIVALS).orElseThrow().pos().getY();
        player.teleportTo(ArkDimension.level(player.server), middle.getX() + 0.5, floor, middle.getZ() + 12.5, 180, -25);
    }

    /** One raider held still, side on, in front of the camera. */
    private static void holdOne(ServerPlayer player) {
        ServerLevel ark = ArkDimension.level(player.server);
        List<Raider> raiders = ArkRaids.get(player.server).alive(ark);
        if (raiders.isEmpty()) return;
        Raider raider = raiders.getFirst();
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        Vec3 at = eye.add(look.scale(4));
        raider.setNoAi(true);
        raider.setDeltaMovement(Vec3.ZERO);
        raider.moveTo(at.x, at.y - 0.3, at.z, player.getYRot() + 90, 0);
        player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
        float yaw = player.getYRot();
        raider.setYRot(Mth.wrapDegrees(yaw + 70));
        raider.yBodyRot = raider.getYRot();
        raider.yHeadRot = raider.getYRot();
    }
}
