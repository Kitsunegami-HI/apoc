package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.Ferries;
import dev.apoc.ark.ferry.FerryFlight;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.service.PickupQuery;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the ferry coming for a pickup, standing, walked into by the ramp and by a side
 * door, leaving, and turning back
 * ({@code ./gradlew :apoc-ark:runClient -ParkScenes=ferry}), in a superflat world over a 7 by 7 pad. No other mod is
 * needed: the scene posts apoc-raid's events itself. Pictures go to {@code screenshots/apoc-ark-ferry_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class FerryScenes {
    static final String MODE = "ferry";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final int WARM_UP_TICKS = 100, ARRIVES_IN = 300, LEAVES_IN = 500;
    private static final Minecraft MC = Minecraft.getInstance();
    private static volatile BlockPos beacon;

    /**
     * A moment: {@code after} ticks from the one before, something happens on the server, and it is shot. Until then the
     * player looks from {@code eye} at {@code target}, both off the pad's middle; or, with no eye, walks straight on.
     */
    private record Moment(int after, @Nullable String shot, @Nullable Vec3 eye, Vec3 target, @Nullable Consumer<ServerPlayer> act) {}

    private static final Vec3 SIDE = new Vec3(13, 4, 9), FAR = new Vec3(24, 5, 18), BACK = new Vec3(3, 2.5, 13), ON = new Vec3(0, 1.6, 2);
    private static final Vec3 BODY = new Vec3(0, 2, 0);
    private static final List<Moment> MOMENTS = List.of(
            new Moment(20, null, FAR, new Vec3(0, 30, 0), FerryScenes::call),
            new Moment(20, "high", FAR, new Vec3(0, 45, 0), null),
            new Moment(90, "coming", FAR, new Vec3(0, 17, 0), null),
            new Moment(110, "low", SIDE, new Vec3(0, 4, 0), null),
            new Moment(ARRIVES_IN - 220 + 10, "down", SIDE, BODY, null),
            new Moment(50, "standing", SIDE, BODY, null),
            new Moment(10, "behind", BACK, BODY, null),
            new Moment(10, "front", new Vec3(-9, 5, -13), BODY, null),
            new Moment(10, "hull", new Vec3(-5.1, 3.7, -5.3), BODY, null),
            new Moment(10, "port", new Vec3(5.8, 2.6, -2.8), BODY, null),
            new Moment(10, "inside", ON, new Vec3(0, 1.6, -4), null),
            new Moment(5, null, SIDE, BODY, p -> put(p, 0, 6, 180)),
            new Moment(12, "ramp", null, BODY, null),
            new Moment(40, "cabin", null, BODY, p -> LOG.info("walked up the ramp to {}", from(p))),
            new Moment(5, null, SIDE, BODY, p -> put(p, 4.5, -1.3, 90)),
            new Moment(20, "door", null, BODY, p -> LOG.info("walked in by the door to {}", from(p))),
            new Moment(20, null, SIDE, BODY, p -> NeoForge.EVENT_BUS.post(new PickupEvent.Departed(p.serverLevel(), pad(), List.of()))),
            new Moment(FerryFlight.SHUTTING + 30, "lifting", SIDE, new Vec3(0, 4, 0), null),
            new Moment(45, "leaving", FAR, new Vec3(0, 25, 0), null),
            new Moment(100, null, FAR, new Vec3(0, 30, 0), FerryScenes::call),
            new Moment(120, null, FAR, new Vec3(0, 15, 0), p -> NeoForge.EVENT_BUS.post(new PickupEvent.Cancelled(p.serverLevel(), pad()))),
            new Moment(35, "turning", FAR, new Vec3(0, 18, 0), null),
            new Moment(FerryFlight.CLIMBING, "gone", FAR, new Vec3(0, 18, 0), p -> LOG.info("ferry still due: {}", Ferries.visiting(GlobalPos.of(p.serverLevel().dimension(), beacon)))));

    private enum Stage { TITLE, LOADING, WARMING, MOMENTS, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index;

    private FerryScenes() {}

    private static PickupQuery.Pad pad() {
        return new PickupQuery.Pad(beacon, 3);
    }

    private static void call(ServerPlayer player) {
        // It comes the way its caller faces: north, so its ramp is to the south.
        player.setYRot(180);
        NeoForge.EVENT_BUS.post(new PickupEvent.Called(player.serverLevel(), pad(), player, ARRIVES_IN, LEAVES_IN));
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.getWindow().setWindowed(1280, 800);
                    MC.resizeDisplay();
                    PodScenes.createWorld(MC, "apoc-ark-ferry", false);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                onServer(FerryScenes::prepare);
                stage = Stage.WARMING;
            }
            case WARMING -> {
                if (++ticks < WARM_UP_TICKS) return;
                ticks = 0;
                stage = Stage.MOMENTS;
            }
            case MOMENTS -> {
                Moment moment = MOMENTS.get(index);
                look(moment);
                if (++ticks < moment.after()) return;
                ticks = 0;
                if (moment.act() != null) onServer(moment.act());
                if (moment.shot() != null) Screenshot.grab(MC.gameDirectory, "apoc-ark-ferry_" + moment.shot() + ".png", MC.getMainRenderTarget(),
                        m -> LOG.info("apoc-ark ferry scene: {}", m.getString()));
                if (++index < MOMENTS.size()) return;
                stage = Stage.DONE;
                onServer(p -> MC.execute(() -> {
                    LOG.info("apoc-ark ferry scenes done");
                    MC.stop();
                }));
            }
            default -> {}
        }
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** Puts the player on the pad's level, {@code x} east and {@code z} south of its middle. */
    private static void put(ServerPlayer player, double x, double z, float yaw) {
        player.teleportTo(player.serverLevel(), beacon.getX() + 0.5 + x, beacon.getY() + 1, beacon.getZ() + 0.5 + z, Set.of(), yaw, 0);
    }

    /** Where the player is from the pad's middle. */
    private static Vec3 from(ServerPlayer player) {
        return player.position().subtract(Vec3.atBottomCenterOf(beacon.above()));
    }

    /** Holds the player's eyes where {@code moment} has them, flying; or has the player walk. */
    private static void look(Moment moment) {
        if (beacon == null || MC.player == null) return;
        MC.options.keyUp.setDown(moment.eye() == null);
        MC.player.getAbilities().flying = moment.eye() != null;
        if (moment.eye() == null) return;
        Vec3 middle = Vec3.atBottomCenterOf(beacon.above());
        Vec3 eye = middle.add(moment.eye()), to = middle.add(moment.target()).subtract(eye);
        MC.player.setDeltaMovement(Vec3.ZERO);
        MC.player.setPos(eye.x, eye.y - MC.player.getEyeHeight(), eye.z);
        MC.player.setYRot((float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90);
        MC.player.setXRot((float) (-Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    /** A pad in the grass, its edge marked. */
    private static void prepare(ServerPlayer player) {
        ServerLevel level = player.server.overworld();
        level.setDayTime(6000);
        BlockPos at = level.getSharedSpawnPos();
        BlockPos floor = new BlockPos(at.getX() + 40, -61, at.getZ() + 40);
        for (BlockPos p : BlockPos.betweenClosed(floor.offset(-4, 0, -4), floor.offset(4, 0, 4))) {
            int out = Math.max(Math.abs(p.getX() - floor.getX()), Math.abs(p.getZ() - floor.getZ()));
            level.setBlockAndUpdate(p, (out == 4 ? Blocks.YELLOW_CONCRETE : Blocks.GRAY_CONCRETE).defaultBlockState());
        }
        level.setBlockAndUpdate(floor, Blocks.LIME_CONCRETE.defaultBlockState());
        player.teleportTo(level, floor.getX() + 13.5, floor.getY() + 4, floor.getZ() + 9.5, Set.of(), 135, 0);
        beacon = floor;
    }
}
