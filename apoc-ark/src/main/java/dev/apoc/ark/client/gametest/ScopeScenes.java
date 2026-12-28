package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.battery.MachineEntity;
import dev.apoc.ark.battery.SurfaceCamera;
import dev.apoc.ark.battery.WatchSeat;
import dev.apoc.ark.client.GunSight;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.landing.LandingPregen;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/** Disposable overworld street to check actual models, moving subjects, a block change, aim and ticket release. */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class ScopeScenes {
    static final String MODE = "scope";
    static final String SALVO = "salvo";
    private static final boolean FIRE = SALVO.equals(System.getProperty("apoc.ark.scenes"));
    private static final boolean ON = FIRE || MODE.equals(System.getProperty("apoc.ark.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Logger LOG = LogUtils.getLogger();
    private static volatile int stage;
    private static int tick, wait;
    private static BlockPos gun, origin;
    private static Husk walker;

    private ScopeScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        if (++wait > 3600) throw new IllegalStateException("scope tour timeout " + stage);
        if (stage == 0) {
            if (MC.screen instanceof AccessibilityOnboardingScreen) {
                MC.options.onboardAccessibility = false;
                MC.setScreen(new TitleScreen());
            } else if (MC.screen instanceof TitleScreen) {
                MC.getWindow().setWindowed(1600, 960);
                MC.options.guiScale().set(2);
                MC.resizeDisplay();
                ArkConfig.overridePregen(new ArkConfig.Pregen(12, 0));
                PodScenes.createWorld(MC, "apoc-scope", true);
                stage = 1;
            }
            return;
        }
        MinecraftServer server = MC.getSingleplayerServer();
        if (server == null || MC.player == null || MC.level == null) return;
        if (stage == 1) {
            MC.options.pauseOnLostFocus = false;
            MC.options.hideGui = false;
            MC.getTutorial().setStep(TutorialSteps.NONE);
            stage = 2;
            server.execute(() -> {
                var p = server.getPlayerList().getPlayers().getFirst();
                ArkTravel.bringAboard(p, ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow(), ApocArk.id("scenes"));
                ArkDimension.level(server).setDayTime(6000);
                server.overworld().setDayTime(6000);
                server.overworld().setWeatherParameters(6000, 0, false, false);
                server.setDifficulty(Difficulty.NORMAL, true);
                gun = ArkConfig.ship().hullCenter().offset(-22, 1, 22);
            });
        }
        if (stage == 2) {
            server.execute(() -> {
                if (stage != 2) return;
                var area = LandingArea.current(server).orElseThrow();
                if (!LandingPregen.done(server, area)) return;
                var p = server.getPlayerList().getPlayers().getFirst();
                street(p, area);
                p.teleportTo(p.serverLevel(), gun.getX() + 1.8, gun.getY() + .3, gun.getZ() + .5, 90, 70);
                if (!WatchSeat.sit(p, gun)) throw new IllegalStateException("gun seat unavailable");
                stage = 3;
            });
            return;
        }
        if (FIRE) {
            SalvoScenes.run(server, gun, origin);
            return;
        }
        if (stage == 4) {
            if (++tick == 415) server.execute(() -> {
                if (SurfaceCamera.active(server.getPlayerList().getPlayers().getFirst()))
                    throw new IllegalStateException("abandoned camera");
                LOG.info("Dismounted, surface ticket released");
                stage = 5;
            });
            return;
        }
        if (stage == 5) {
            MC.stop();
            return;
        }
        if (stage != 3 || !(MC.player.getVehicle() instanceof WatchSeat)) return;
        if (++tick == 30) LOG.info("Scope connected = {}", GunSight.live());
        if (tick >= 100 && tick <= 190 && tick % 2 == 0 && "1".equals(System.getenv("APOC_SCOPE_REEL")))
            shot("sequence-" + tick);
        switch (tick) {
            case 85 -> {
                shot("street");
                if (!GunSight.live()) throw new IllegalStateException("missing live camera");
                MC.player.setXRot(57);
                GunSight.magnify(4);
            }
            case 106 -> {
                shot("track");
                server.execute(() -> {
                    server.overworld().setBlockAndUpdate(origin.offset(-5, 1, 3), Blocks.GOLD_BLOCK.defaultBlockState());
                    walker.getNavigation().moveTo(origin.getX() - 3.5, origin.getY() + 1, origin.getZ() + 6, 1.15);
                    LOG.info("Walker at {}", walker.position());
                    traffic(server);
                });
            }
            case 151 -> {
                shot("moved");
                server.execute(() -> {
                    LOG.info("Walker now at {}", walker.position());
                    traffic(server);
                });
                GunSight.fire();
            }
            case 160 -> shot("fire");
            case 187 -> {
                if (!(MC.level.getBlockEntity(gun) instanceof MachineEntity m) || m.elapsed() >= MachineEntity.CYCLE)
                    throw new IllegalStateException("no shot");
                shot("impact");
                GunSight.magnify(-10);
            }
            case 212 -> {
                shot("far");
                server.execute(() -> checkClosed(server));
                GunSight.magnify(8);
            }
            case 268 -> {
                if (!GunSight.live()) throw new IllegalStateException("scope did not reconnect");
                shot("return");
                GunSight.toggle();
                MC.player.setXRot(22);
            }
            case 290 -> {
                shot("cabin");
                server.execute(() -> checkClosed(server));
            }
            case 300 -> {
                GunSight.toggle();
                MC.player.setXRot(70);
                MC.options.keySprint.setDown(true);
                MC.options.keyRight.setDown(true);
            }
            case 316 -> {
                MC.options.keySprint.setDown(false);
                MC.options.keyRight.setDown(false);
                server.execute(() -> checkClosed(server));
            }
            case 404 -> {
                if (!GunSight.live()) throw new IllegalStateException("camera failed to move to a new window");
                shot("coast");
                server.execute(() -> {
                    traffic(server);
                    server.getPlayerList().getPlayers().getFirst().stopRiding();
                });
                stage = 4;
            }
            default -> {}
        }
    }

    private static void traffic(MinecraftServer server) {
        var t = SurfaceCamera.traffic(server.getPlayerList().getPlayers().getFirst());
        if (t.liveColumns() > 25 || t.sentColumns() > t.samples()) throw new IllegalStateException("camera budget exceeded");
        LOG.info("Scope telemetry {} avg {} us/tick", t, t.sampleNanos() / Math.max(1, t.samples()) / 1000);
    }

    private static void checkClosed(MinecraftServer server) {
        var p = server.getPlayerList().getPlayers().getFirst();
        if (SurfaceCamera.active(p) || !(p.getVehicle() instanceof WatchSeat) || p.level() != ArkDimension.level(server))
            throw new IllegalStateException("seat or camera window leaked");
        LOG.info("Surface camera released, still aboard");
    }

    private static void shot(String name) {
        Screenshot.grab(MC.gameDirectory, "ark-scope-" + name + ".png", MC.getMainRenderTarget(),
                m -> LOG.info("Scope {}: {}", name, m.getString()));
    }

    private static void street(ServerPlayer p, LandingArea area) {
        var surface = p.server.overworld();
        origin = new BlockPos(area.centerX() - 8, 88, area.centerZ());
        for (int x = -16; x <= 13; x++) for (int z = -22; z <= 22; z++) {
            var at = origin.offset(x, 0, z);
            var floor = x == 0 && Math.floorMod(z, 6) < 3 ? Blocks.YELLOW_CONCRETE : Math.abs(x) < 5 ? Blocks.GRAY_CONCRETE
                    : Math.abs(x) == 5 ? Blocks.SMOOTH_STONE : Blocks.STONE_BRICKS;
            if (Math.abs(x) == 4) floor = Blocks.WHITE_CONCRETE;
            surface.setBlock(at, floor.defaultBlockState(), 2);
            if (x >= -14 && x <= -7 && Math.abs(z) <= 17 && Math.abs(z) != 7) {
                int roof = Math.abs(z) <= 6 ? 7 : 5;
                for (int y = 1; y <= roof; y++) {
                    int post = Math.floorMod(z + 6, 4);
                    var wall = y == roof ? Blocks.DEEPSLATE_TILES : x == -7 && post != 0 && y % 3 != 1 ?
                            Blocks.LIGHT_BLUE_STAINED_GLASS : y % 3 == 1 ? Blocks.BRICKS : Blocks.SMOOTH_QUARTZ;
                    if (x == -14 || x == -7 || Math.abs(z) == 6 || Math.abs(z) == 17 || y == roof)
                        surface.setBlock(at.above(y), wall.defaultBlockState(), 2);
                }
            }
            if (x == -6 && Math.floorMod(z, 8) == 4) {
                for (int y = 1; y < 4; y++) surface.setBlock(at.above(y), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState(), 2);
                surface.setBlock(at.above(4), Blocks.SEA_LANTERN.defaultBlockState(), 2);
            }
        }
        for (int i = 0; i < 5; i++) {
            var monster = i >= 3 ? EntityType.CREEPER.create(surface) : EntityType.HUSK.create(surface);
            monster.setPos(origin.getX() + .5 + (i == 0 ? -4 : i * 1.65 - 4),
                    origin.getY() + 1, origin.getZ() + .5 + new int[]{-4, 0, 4, -7, 8}[i]);
            monster.setPersistenceRequired();
            if (i != 0) monster.setNoAi(true);
            else walker = (Husk) monster;
            surface.addFreshEntity(monster);
        }
    }
}
