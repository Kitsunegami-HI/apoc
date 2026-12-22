package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.supply.Drop;
import dev.apoc.raid.supply.Supplies;
import dev.apoc.raid.supply.SupplyCrate;
import dev.apoc.raid.supply.SupplyDrops;
import dev.apoc.raid.supply.SupplyKit;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs supply crates: in the air, as their parachute falls, on the ground, open,
 * from far off by their smoke, and on water; and the ark's pods ({@code -PraidScenes=supply_pods}), one of each colour. Runs with
 * {@code ./gradlew :apoc-raid:runClient -PraidScenes=supply}; saves
 * {@code screenshots/apoc-raid-supply-<scene>.png} and quits.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SupplyScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean PODS = "supply_pods".equals(System.getProperty("apoc.raid.scenes"));
    private static final boolean ENABLED = PODS || "supply".equals(System.getProperty("apoc.raid.scenes"));
    /** Farther apart than smoke is seen. */
    private static final int GROUND = -60, APART = 1600;
    private static final int WARM_UP = 100, GIVE_UP = 1200;

    /**
     * @param camera where the camera is, from the crate's place on the ground
     * @param target where it looks
     * @param from   how high the crate is put
     * @param open   whether it is opened once down
     * @param after  how many ticks after {@code ready} the picture is taken
     * @param time   the time of day
     */
    private record Scene(String name, Vec3 camera, Vec3 target, double from, boolean open, Predicate<SupplyCrate> ready, int after, int time) {}

    private static final Predicate<SupplyCrate> DOWN = crate -> crate.state() != SupplyCrate.State.FALLING, OPEN = crate -> crate.state() == SupplyCrate.State.OPEN;
    /** The ark's: the scene's kit is by its turn. */
    private static final List<Scene> POD_SCENES = List.of(
            new Scene("pod_falling", new Vec3(4, 2, -7), new Vec3(0, 6.5, 0), 12, false, crate -> crate.getY() < GROUND + 6, 0, 5000),
            new Scene("pod_shut", new Vec3(1.9, 1.7, -2.6), new Vec3(-0.3, 0.7, 0), 2, false, DOWN, 270, 5000),
            new Scene("pod_open", new Vec3(1.6, 2.5, -2.1), new Vec3(-0.1, 0.7, 0), 2, true, OPEN, 60, 5000),
            new Scene("pod_near", new Vec3(9, 1.7, -26), new Vec3(0, 14, 0), 2, false, DOWN, 270, 5000),
            new Scene("pod_flare", new Vec3(9, 1.7, -20), new Vec3(0, 10, 0), 120, false, crate -> crate.getY() < GROUND + 90, 0, 5000),
            new Scene("pod_afloat", new Vec3(3.2, 2.2, -4.4), new Vec3(-0.2, 0.6, 0), 2, false, DOWN, 270, 5000));
    private static final List<ResourceLocation> KITS = List.of(ApocRaid.id("green"), ApocRaid.id("blue"), ApocRaid.id("gold"), ApocRaid.id("green"), ApocRaid.id("blue"), ApocRaid.id("gold"));
    private static final List<Scene> SCENES = PODS ? POD_SCENES : List.of(
            new Scene("falling", new Vec3(5, 2, -9), new Vec3(0, 11.5, 0), 20, false, crate -> crate.getY() < GROUND + 8, 0, 5000),
            new Scene("landing", new Vec3(4, 2.6, -8), new Vec3(-1, 2.2, 0), 3, false, crate -> DOWN.test(crate) && crate.settled(0) > 0.5f, 0, 5000),
            new Scene("shut", new Vec3(2.2, 1.9, -3), new Vec3(-0.6, 0.6, 0), 2, false, DOWN, 270, 5000),
            new Scene("shut_back", new Vec3(-3.4, 2.4, 3.4), new Vec3(0.4, 0.5, 0), 2, false, DOWN, 60, 5000),
            new Scene("open", new Vec3(1.6, 2.3, -2.4), new Vec3(-0.2, 0.6, 0), 2, true, OPEN, 40, 5000),
            new Scene("near", new Vec3(9, 1.7, -26), new Vec3(0, 14, 0), 2, false, DOWN, 270, 5000),
            new Scene("far", new Vec3(60, 1.7, -300), new Vec3(0, 30, 0), 2, false, DOWN, 270, 5000),
            new Scene("afloat", new Vec3(3.2, 2.2, -4.4), new Vec3(-0.2, 0.6, 0), 2, false, DOWN, 270, 5000));

    private static int step = -2, ticks, since;
    private static boolean shoot;
    private static volatile Drop drop;

    private SupplyScenes() {}

    /** On the server: the plane is there at once, the crate as high as the scene says. */
    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (!ENABLED || drop == null || step < 0 || step >= SCENES.size()) return;
        ServerLevel level = event.getServer().overworld();
        Scene scene = SCENES.get(step);
        if (drop.phase() == Drop.Phase.INBOUND && !scene.name().equals("pod_flare")) drop.backdate(Math.max(0, drop.until() - Regions.now(event.getServer())));
        drop.crate().map(level::getEntity).ifPresent(entity -> {
            if (drop.phase() == Drop.Phase.FALLING && entity.getY() > GROUND + scene.from()) entity.moveTo(entity.getX(), GROUND + scene.from(), entity.getZ(), 180, 0);
            if (scene.open() && drop.phase() == Drop.Phase.LANDED) Supplies.open((SupplyCrate) entity);
        });
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || shoot || step >= SCENES.size()) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (step == -2) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.options.onboardAccessibility = false;
                mc.options.save();
                mc.setScreen(new TitleScreen());
            } else if (mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                SummaryScenes.createWorld(mc);
                step = -1;
            }
        } else if (step == -1) {
            if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) ticks = 0;
            else if (ticks == 1) {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                SummaryScenes.window(mc, SummaryScenes.BIG);
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> {
                    Supplies.paused = true;
                    SummaryScenes.player(server).setGameMode(GameType.SPECTATOR);
                    server.overworld().setWeatherParameters(6000, 0, false, false);
                });
            } else if (ticks > WARM_UP) next(mc);
        } else {
            Scene scene = SCENES.get(step);
            // Too far off to be sent the crate, only its smoke is looked at.
            boolean there = scene.camera().length() > 100 ? drop != null && drop.phase() == Drop.Phase.LANDED
                    : crate(mc).filter(scene.ready()).isPresent();
            if (there) since++;
            if (since > scene.after() || ticks > GIVE_UP) {
                if (ticks > GIVE_UP) LOG.error("apoc-raid supply scene {}: gave up waiting", scene.name());
                mc.getToasts().clear();
                shoot = true;
            }
        }
    }

    private static Optional<SupplyCrate> crate(Minecraft mc) {
        for (var entity : mc.level.entitiesForRendering()) if (entity instanceof SupplyCrate crate && drop != null && drop.crate().filter(crate.getUUID()::equals).isPresent()) return Optional.of(crate);
        return Optional.empty();
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String file = "apoc-raid-supply-" + SCENES.get(step).name() + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-raid supply scene {}: {}", file, m.getString()));
        shoot = false;
        next(mc);
    }

    private static void next(Minecraft mc) {
        step++;
        ticks = since = 0;
        drop = null;
        if (step >= SCENES.size()) {
            LOG.info("apoc-raid supply scenes done");
            mc.stop();
            return;
        }
        Scene scene = SCENES.get(step);
        BlockPos at = new BlockPos(step * APART, GROUND, 8);
        Vec3 eye = scene.camera().add(Vec3.atBottomCenterOf(at)), way = scene.target().subtract(scene.camera());
        float yaw = (float) Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG, pitch = (float) -Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG;
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(scene.time());
            SupplyDrops all = SupplyDrops.of(server);
            for (Drop old : all.all()) Supplies.end(server, all, old);
            SummaryScenes.player(server).teleportTo(level, eye.x, eye.y - 1.62, eye.z, yaw, pitch);
            level.getChunk(at);
            if (scene.name().endsWith("afloat")) {
                for (BlockPos p : BlockPos.betweenClosed(at.offset(-7, -3, -7), at.offset(7, -1, 7))) level.setBlockAndUpdate(p, Blocks.WATER.defaultBlockState());
            }
            if (PODS) {
                ServerPlayer player = SummaryScenes.player(server);
                Drop pod = Supplies.callPod(player, KITS.get(step), SupplyKit.LOADER.entries().get(KITS.get(step)), RaidConfig.pods());
                Supplies.comeHere(level, pod, at, RaidConfig.supplies());
                if (scene.name().equals("pod_flare")) {
                    // The smoke of the flare, as the one who fired it has it: well up by the time the pod is seen.
                    SupplyKit kit = SupplyKit.LOADER.entries().get(KITS.get(step));
                    Supplies.markFlare(level, Vec3.atBottomCenterOf(at), kit, RaidConfig.pods());
                }
                drop = pod;
                return;
            }
            Drop one = Supplies.send(server, all, new Supplies.Area(level, at, 0), Optional.of(ApocRaid.id("weapons")), level.getRandom()).orElseThrow();
            Supplies.comeHere(level, one, at, RaidConfig.supplies());
            drop = one;
        });
    }
}
