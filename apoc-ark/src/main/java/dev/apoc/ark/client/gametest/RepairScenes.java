package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.client.RepairScreen;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.ship.HullRepairs;
import java.lang.reflect.Field;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the repair station and its screen ({@code ./gradlew :apoc-ark:runClient
 * -ParkScenes=repair}), in a default world (seed 1), in Chinese. The engine is out of action and the pod bay damaged. The station on
 * the placeholder hull's bridge, close up; its screen; the chat once the player has repaired the engine back into
 * action (with iron: there is no apoc-trade); the screen after. Pictures go to
 * {@code screenshots/apoc-ark-repair_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class RepairScenes {
    static final String MODE = "repair";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();

    private enum Stage { TITLE, LANGUAGE, LOADING, STATION, CLOSE, OPEN, REPAIRED, AFTER, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks;
    private static volatile @Nullable BlockPos station;

    private RepairScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        if (MC.screen != null && stage.ordinal() > Stage.CLOSE.ordinal()) cursorAside();
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    // In Chinese, as players read it.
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
                PodScenes.createWorld(MC, "apoc-ark-repair", true);
                next(Stage.LOADING);
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                onServer(RepairScenes::board);
                next(Stage.STATION);
            }
            case STATION -> {
                if (station == null || ticks < 100) return;
                if (ticks == 100) {
                    MC.options.hideGui = true;
                    onServer(p -> look(p, 2.4, 1.7));
                }
                if (ticks < 160) return;
                grab("station");
                // Eyes no lower than a player's, or their feet would be in the deck.
                onServer(p -> look(p, 1.3, 1.7));
                next(Stage.CLOSE);
            }
            case CLOSE -> {
                if (ticks < 40) return;
                grab("close");
                MC.options.hideGui = false;
                onServer(p -> {
                    look(p, 1.6, 1.7);
                    HullRepairs.open(p, station);
                });
                next(Stage.OPEN);
            }
            case OPEN -> {
                if (ticks < 40 || !(MC.screen instanceof RepairScreen)) return;
                grab("screen");
                onServer(p -> {
                    // Twice: from 30 to 40, back into action.
                    HullRepairs.act(p, station, HullModule.ENGINE.serializedName());
                    HullRepairs.act(p, station, HullModule.ENGINE.serializedName());
                });
                next(Stage.REPAIRED);
            }
            case REPAIRED -> {
                if (ticks == 20) MC.setScreen(null);
                if (ticks < 40) return;
                grab("chat");
                onServer(p -> HullRepairs.open(p, station));
                next(Stage.AFTER);
            }
            case AFTER -> {
                if (ticks < 40 || !(MC.screen instanceof RepairScreen)) return;
                grab("after");
                next(Stage.DONE);
                onServer(p -> MC.execute(() -> {
                    LOG.info("apoc-ark repair scenes done: pictures in {}", MC.gameDirectory.toPath().resolve("screenshots"));
                    MC.stop();
                }));
            }
            default -> {}
        }
    }

    private static void next(Stage to) {
        stage = to;
        ticks = 0;
        LOG.info("apoc-ark repair scenes: {}", to);
    }

    /** Has the game take the cursor to be in the window's corner, where no tooltip comes up. */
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
        String name = "apoc-ark-repair_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> LOG.info("apoc-ark repair scene {}: {}", name, m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** Noon; aboard, in the arrivals hall; the station found; the engine out of action, the pod bay damaged; iron in hand. */
    private static void board(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel ark = ArkDimension.level(server);
        ark.setDayTime(6000);
        server.overworld().setDayTime(6000);
        ArkState state = ArkState.get(server);
        ArkState.Spot arrivals = state.spot(ArkPoint.ARRIVALS).orElseThrow(() -> new IllegalStateException("no arrivals hall: is the hull placed?"));
        ArkTravel.bringAboard(player, arrivals, ApocArk.id("scenes"));
        BoundingBox box = state.box().orElseThrow();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (ark.getBlockState(p).is(ArkBlocks.REPAIR_STATION.get())) station = p.immutable();
        }
        if (station == null) throw new IllegalStateException("no repair station on the hull");
        HullModules.set(server, HullModule.ENGINE, 30);
        HullModules.set(server, HullModule.POD_BAY, 62);
        player.getInventory().setItem(0, new ItemStack(Items.IRON_INGOT, 24));
    }

    /** Stands {@code far} blocks in front of the station, a little to its side, eyes {@code high} over its foot, looking at it. */
    private static void look(ServerPlayer player, double far, double high) {
        Direction front = ark(player).getBlockState(station).getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
        Vec3 eye = Vec3.atBottomCenterOf(station).add(front.getStepX() * far + front.getClockWise().getStepX() * 0.6, high,
                front.getStepZ() * far + front.getClockWise().getStepZ() * 0.6);
        Vec3 at = Vec3.atBottomCenterOf(station).add(0, 0.7, 0);
        Vec3 d = at.subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f, pitch = (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG);
        player.teleportTo(player.serverLevel(), eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
    }

    private static ServerLevel ark(ServerPlayer player) {
        return ArkDimension.level(player.server);
    }
}
