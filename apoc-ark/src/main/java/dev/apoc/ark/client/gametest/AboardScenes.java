package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.FerryBerth;
import dev.apoc.ark.ferry.FerryHull;
import dev.apoc.ark.gametest.StandInDestinations;
import dev.apoc.ark.gametest.TestPlayers;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.PodLaunches;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.service.FerryDestinations;
import dev.apoc.lib.service.PickupQuery;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiSkin;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): aboard the ferry at its berth. The panel at the helm and its screen, a bench, the
 * player sat on it; with apoc-companion there, companions of his coming in and sitting down, one more player among them,
 * and the take-off with all of them. {@code ./gradlew :apoc-ark:runClient -ParkScenes=aboard}, or with companions
 * {@code ./gradlew :apoc-companion:runClient -PcompanionWith=apoc-ark,apoc-map -ParkScenes=aboard}. Pictures go to
 * {@code screenshots/aboard_<what>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class AboardScenes {
    private static final Logger LOG = LogUtils.getLogger();
    static final String MODE = "aboard";
    private static final boolean ENABLED = System.getProperty("apoc.ark.scenes", "").equals(MODE);
    /** Ticks to settle aboard, and to film after landing. */
    private static final int SETTLE = 120, AFTER = 60;
    private static final Minecraft MC = Minecraft.getInstance();

    private static int stage, ticks, frame, landed;

    private AboardScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        switch (stage) {
            case 0 -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.getWindow().setWindowed(1280, 720);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-aboard", false);
                    next();
                }
            }
            case 1 -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                onServer(AboardScenes::prepare);
                next();
            }
            // At the helm, looking down at the panel; then its screen.
            case 2 -> after(SETTLE, () -> onServer(p -> {
                crew(p);
                stand(p, 0, -1.6, 0, 38);
            }));
            case 3 -> after(20, () -> {
                shoot("panel");
                use();
            });
            case 4 -> after(15, () -> {
                shoot("screen");
                pickLast();
            });
            // Somewhere another mod has it go, picked.
            case 5 -> after(5, () -> {
                shoot("screen_elsewhere");
                MC.setScreen(null);
                onServer(p -> stand(p, 0, 0.8, 90, 40));
            });
            // A bench to the right, and on it.
            case 6 -> after(20, () -> {
                shoot("bench");
                use();
            });
            case 7 -> after(20, () -> {
                MC.player.setYRot(MC.player.getVehicle() == null ? 0 : MC.player.getVehicle().getYRot());
                MC.player.setXRot(5);
            });
            case 8 -> after(100, () -> {
                LOG.info("apoc-ark aboard: he rides {}", MC.player.getVehicle());
                shoot("seated");
                MC.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            });
            case 9 -> after(10, () -> {
                shoot("seated_front");
                MC.options.setCameraType(CameraType.FIRST_PERSON);
                MC.player.setYRot(MC.player.getYRot() - 55);
            });
            case 10 -> after(10, () -> {
                shoot("seated_left");
                MC.player.setYRot(MC.player.getYRot() + 110);
            });
            case 11 -> after(10, () -> {
                shoot("seated_right");
                onServer(p -> LOG.info("apoc-ark aboard: {}", FerryBerth.depart(p, 0, PodLaunches.CAMP, BlockPos.ZERO)));
            });
            case 12 -> {
                if (ticks < FerryBerth.COUNTDOWN - 10) return;
                if (ticks % 4 == 0) shoot(String.format("off_%03d", frame++));
                if (MC.level != null && MC.level.dimension() == Level.OVERWORLD && ++landed > AFTER) {
                    next();
                    MC.stop();
                }
            }
            default -> {}
        }
    }

    private static void next() {
        stage++;
        ticks = 0;
    }

    private static void after(int wait, Runnable then) {
        if (ticks < wait) return;
        then.run();
        next();
    }

    private static void shoot(String what) {
        Screenshot.grab(MC.gameDirectory, "aboard_" + what + ".png", MC.getMainRenderTarget(), m -> {});
    }

    /** Uses what the crosshair is on, if it is of the ferry. */
    private static void use() {
        if (MC.hitResult instanceof EntityHitResult on && on.getEntity() instanceof FerryHull piece) MC.gameMode.interact(MC.player, piece, InteractionHand.MAIN_HAND);
        else LOG.warn("apoc-ark aboard: nothing to use there, but {}", MC.hitResult == null ? null : MC.hitResult.getType());
    }

    /** Picks the last place on the ferry's screen. */
    private static void pickLast() {
        ScrollList<?> list = MC.screen.children().stream().filter(ScrollList.class::isInstance).map(c -> (ScrollList<?>) c).findFirst().orElseThrow();
        MC.screen.mouseClicked(list.getX() + 4, list.getY() + UiSkin.get().rowHeight() * 1.5, 0);
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** Puts {@code player} on the floor of the ferry at berth 1, so far to the right of its middle and to its stern, looking {@code turn} from the way it faces. */
    private static void stand(ServerPlayer player, double right, double stern, float turn, float pitch) {
        ArkState.Spot berth = FerryBerth.berths(player.server).getFirst();
        Vec3 ahead = Vec3.directionFromRotation(0, berth.yaw());
        Vec3 at = Vec3.atBottomCenterOf(berth.pos().above()).add(ahead.scale(-stern)).add(ahead.yRot((float) (-Math.PI / 2)).scale(right));
        player.teleportTo(player.serverLevel(), at.x, at.y, at.z, Set.of(), berth.yaw() + turn, pitch);
    }

    /** Aboard, another player with him; companions of his beside the ferry; a pad to land on. */
    private static void prepare(ServerPlayer player) {
        MinecraftServer server = player.server;
        ServerLevel surface = server.overworld();
        surface.setDayTime(2000);
        LandingArea area = LandingArea.current(server).orElseThrow();
        BlockPos beacon = new BlockPos(area.centerX(), -61, area.centerZ());
        for (BlockPos p : BlockPos.betweenClosed(beacon.offset(-3, 0, -3), beacon.offset(3, 0, 3))) surface.setBlockAndUpdate(p, Blocks.GRAY_CONCRETE.defaultBlockState());
        FerryBerth.setTestPads(in -> in == surface ? List.of(new PickupQuery.Pad(beacon, 3)) : List.of());
        StandInDestinations.LISTED.add(new FerryDestinations.Destination(ApocArk.id("scenes"), Component.literal("货运港"), Component.literal("里面 2 人")));
        var berth = FerryBerth.berths(server).getFirst();
        ServerPlayer other = TestPlayers.join(surface, p -> {});
        for (ServerPlayer one : List.of(player, other)) {
            one.setGameMode(GameType.SURVIVAL);
            ArkTravel.bringAboard(one, berth, ApocArk.id("scenes"));
        }
        TakeOffScenes.dress(other, 1);
        BlockPos at = berth.pos();
        other.teleportTo(other.serverLevel(), at.getX() + 0.5, at.getY() + 1, at.getZ() + 1.5, Set.of(), 180, 0);
        player.teleportTo(player.serverLevel(), at.getX() - 3, at.getY(), at.getZ() + 0.5, Set.of(), 0, 0);
    }

    /** As an operator has it: those of apoc-companion's who may be taken on stand about {@code player}, and he has taken on three. */
    private static void crew(ServerPlayer player) {
        MinecraftServer server = player.server;
        var source = player.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        server.getCommands().performPrefixedCommand(source, "apoc_companion candidates");
        var there = player.serverLevel().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(24),
                e -> e.getType().builtInRegistryHolder().key().location().getNamespace().equals("apoc_companion")).stream()
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(player))).limit(3).toList();
        there.forEach(e -> server.getCommands().performPrefixedCommand(source, "apoc_companion recruit " + e.getStringUUID() + " " + player.getScoreboardName()));
        LOG.info("apoc-ark aboard: {} companions", there.size());
    }
}
