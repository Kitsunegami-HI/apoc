package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.battery.Machinery;
import dev.apoc.ark.battery.MachineEntity;
import dev.apoc.ark.battery.WatchSeat;
import dev.apoc.ark.client.GunSight;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.voyage.ArkVoyage;
import dev.apoc.ark.voyage.Voyages;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.server.level.TicketType;
import java.util.Comparator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/** Developer tour: use the real seats, server snapshots and fire packet. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class BatteryScenes {
    static final String MODE = "battery";
    private static final boolean ON = MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final Logger LOG = LogUtils.getLogger();
    private static final Minecraft MC = Minecraft.getInstance();
    private static volatile BlockPos gun;
    private static volatile boolean ready;
    private static int stage = -2, ticks;
    private static final String[] SHOTS = {"bow", "door", "cabin", "engine", "jets", "console", "seated", "chart", "sight", "impact", "ready",
            "eject", "load", "cruise", "thrust"};

    private BatteryScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        ticks++;
        if (stage == -2) {
            if (MC.screen instanceof AccessibilityOnboardingScreen) {
                MC.options.onboardAccessibility = false;
                MC.setScreen(new TitleScreen());
            } else if (MC.screen instanceof TitleScreen) {
                MC.getWindow().setWindowed(1600, 960);
                MC.options.guiScale().set(2);
                MC.resizeDisplay();
                ArkConfig.overridePregen(new ArkConfig.Pregen(12, 0));
                PodScenes.createWorld(MC, "apoc-battery", true);
                stage++;
            }
            return;
        }
        MinecraftServer server = MC.getSingleplayerServer();
        if (server == null || MC.player == null || MC.level == null || stage >= SHOTS.length) return;
        if (stage < 0) {
            MC.options.pauseOnLostFocus = false;
            MC.options.hideGui = true;
            MC.getTutorial().setStep(TutorialSteps.NONE);
            server.execute(() -> {
                ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
                ArkTravel.bringAboard(p, ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow(), ApocArk.id("scenes"));
                ArkDimension.level(server).setDayTime(6000);
                server.overworld().setWeatherParameters(6000, 0, false, false);
                ArkVoyage.get(server).setFuel(74);
                HullModules.set(server, HullModule.POD_BAY, 57);
                HullModules.set(server, HullModule.INFIRMARY, 32);
                gun = ArkConfig.ship().hullCenter().offset(-22, 1, 22);
                if (!p.serverLevel().getBlockState(gun).is(Machinery.MAIN_GUN.get())) throw new IllegalStateException("no main gun");
                setup(p, 0);
            });
            stage = 0;
            ticks = 0;
            return;
        }
        if (gun == null) return;
        if (!ready) {
            server.execute(() -> ready = LandingArea.current(server).map(a -> LandingPregen.done(server, a)).orElse(false));
            if (ticks > 2400) throw new IllegalStateException("landing area timeout");
            return;
        }
        if (stage == 0 && ticks < 140) return;
        if (stage == 8) {
            if (ticks == 8) MC.options.keyRight.setDown(true);
            if (ticks == 24) MC.options.keyRight.setDown(false);
            if (ticks == 110) GunSight.fire();
        }
        if (stage == 11 && ticks == 5) {
            GunSight.fire();
            GunSight.toggle();
            MC.player.setXRot(24);
            MC.player.setYRot(144);
        }
        if (stage == 12) {
            MC.player.setYRot(22);
            MC.player.setXRot(32);
        }
        if (stage == 8 && ticks == 100) grab("acquired");
        if (stage == 9 || stage == 10) {
            if (!(MC.level.getBlockEntity(gun) instanceof MachineEntity machine)) return;
            if (ticks == 15 && stage == 9 && machine.elapsed() >= MachineEntity.CYCLE) GunSight.fire();
            if (stage == 9 && ticks < 100 && (machine.elapsed() < 34 || machine.elapsed() >= MachineEntity.CYCLE)) return;
            if (stage == 10 && (machine.elapsed() < MachineEntity.CYCLE || ticks < 70)) return;
        } else if (ticks < switch (stage) {
            case 7 -> 160;
            case 8 -> 115;
            case 11 -> 15;
            case 12 -> 43;
            case 13 -> 107;
            default -> 46;
        }) return;
        grab(SHOTS[stage]);
        if (++stage >= SHOTS.length) {
            MC.stop();
            return;
        }
        if (stage == 8 && MC.screen != null) MC.setScreen(null);
        MC.options.hideGui = stage < 7 || stage >= 13;
        int next = stage;
        server.execute(() -> setup(server.getPlayerList().getPlayers().getFirst(), next));
        ticks = 0;
    }

    private static void grab(String name) {
        Screenshot.grab(MC.gameDirectory, "ark-battery-" + name + ".png", MC.getMainRenderTarget(),
                m -> LOG.info("Battery {}: {}", name, m.getString()));
    }

    private static void setup(ServerPlayer player, int i) {
        BlockPos chair = ArkConfig.ship().hullCenter().offset(-24, 2, -28);
        switch (i) {
            case 0 -> look(player, -9.2, 5.15, -6.65, -1.85, 2.05, 0);
            case 1 -> look(player, 8, 3.25, 1.6, .2, 1.95, 0);
            case 2 -> look(player, 3.1, 2.25, 0, -.9, 1.42, 0);
            case 3 -> look(player, 44, 3.5, -2.6, 40, 1.45, 2);
            case 4 -> look(player, 41, 5, 14.5, 40, 1.35, 6.5);
            case 5 -> look(player, -2.45, 3.02, -48, -2, 1.85, -51);
            case 6 -> {
                player.teleportTo(player.serverLevel(), chair.getX() + .5, chair.getY(), chair.getZ() + .5, 180, 30);
                if (!WatchSeat.sit(player, chair)) throw new IllegalStateException("could not sit");
            }
            case 7 -> {
                BlockPos console = chair.north();
                player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                        new BlockHitResult(console.getCenter(), Direction.UP, console, false));
            }
            case 8 -> {
                player.stopRiding();
                look(player, 1.65, 2, 0, 0, .6, 0);
                if (!WatchSeat.sit(player, gun)) throw new IllegalStateException("could not man gun");
                // Only in this disposable scene, place three exposed targets in the sight's field.
                var surface = player.server.overworld();
                player.server.setDifficulty(Difficulty.NORMAL, true);
                LandingArea area = LandingArea.current(player.server).orElseThrow();
                int x = area.centerX() - 35, z = area.centerZ() - 50;
                var ticket = TicketType.create("ark_scene", Comparator.comparingLong(ChunkPos::toLong), 350);
                var chunk = new ChunkPos(new BlockPos(x, 0, z));
                surface.getChunkSource().addRegionTicket(ticket, chunk, 3, chunk);
                for (int n = -1; n <= 1; n++) {
                    int tx = x + n * 9, tz = z + n * 12;
                    var mob = EntityType.HUSK.create(surface);
                    mob.setPos(tx + .5, surface.getHeight(Heightmap.Types.MOTION_BLOCKING, tx, tz), tz + .5);
                    mob.setNoAi(true);
                    mob.setPersistenceRequired();
                    surface.addFreshEntity(mob);
                }
            }
            case 13 -> {
                player.stopRiding();
                ArkConfig.overrideVoyage(new ArkConfig.Voyage(1, 30, 460, 96));
                LandingArea here = LandingArea.current(player.server).orElseThrow();
                Voyages.start(player.server, here.centerX() + 980, here.centerZ() + 880, 12);
                setup(player, 6);
            }
            case 14 -> {
                player.stopRiding();
                look(player, 45, 4, 14, 40, 1.3, 7);
            }
            default -> {}
        }
    }

    private static void look(ServerPlayer p, double x, double y, double z, double tx, double ty, double tz) {
        Vec3 eye = Vec3.atBottomCenterOf(gun).add(x, y, z);
        Vec3 d = new Vec3(tx - x, ty - y, tz - z);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z,
                (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90, (float) -(Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG));
    }
}
