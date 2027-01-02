package dev.apoc.instance.client.gametest;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.client.gametest.Script.Step;
import dev.apoc.instance.world.Setting;
import dev.apoc.lib.service.Trams;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Development only ({@code -PinstanceScenes=dream}, or {@code dream:<name>[,<name>]}; with apoc-facility and apoc-fx): the drawn stations of the
 * last tram's dream, each from several places; {@code dream_film:<name>}: of somebody who runs through its water a picture every other tick.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class DreamScenes {
    private static final String SCENE = System.getProperty("apoc.instance.scenes", "");
    private static final boolean ON = SCENE.equals("dream") || SCENE.startsWith("dream:") || SCENE.startsWith("dream_film:"), FILM = SCENE.startsWith("dream_film:");
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Runnable NOTHING = () -> {};
    /** From where to where, from the marker at the gate: along the way the tram goes, up from the platform, and to the south. */
    private static final Map<String, double[][]> VIEWS = new java.util.LinkedHashMap<>();
    private static volatile Instance instance;
    /** How long somebody has been running. */
    private static int running = -1;

    static {
        VIEWS.put("sunken", new double[][] {{-34, 2.6, -10, 0, 2, 0}, {-6, 1.62, 2, 20, 3, -14}, {18, 1.62, 1, -10, 2.5, -20}, {-26, .6, -16, 0, 2, 2}, {30, 14, 26, -10, 0, -6}, {4, 1.62, 3, -12, 2, 24}});
        VIEWS.put("offing", new double[][] {{-34, 2.6, -10, 0, 2, 0}, {-8, 1.62, 1, 30, 5, 0}, {6, 1.62, 2, -20, 2, -20}, {-30, .6, 22, 10, 4, 0}, {-40, 16, -34, 10, 0, 4}, {12, 1.62, 1, 0, 2, 24}});
        VIEWS.put("hanging", new double[][] {{-34, 2.6, -10, 0, 7, 0}, {-8, 1.62, 1, 14, 16, -12}, {10, 1.62, 2, -12, 3, -16}, {-36, .6, 20, 0, 12, 0}, {-50, 18, -40, 10, 14, 4}, {0, 1.62, 2, -20, 30, 20}});
    }

    private static final Script SCRIPT = new Script("dream", steps(), server -> {}, 2400);

    private DreamScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        MC.options.hideGui = true;
        SCRIPT.tick();
        if (FILM && running >= 0 && running++ % 2 == 0) Screenshot.grab(MC.gameDirectory, String.format("film_%05d.png", running), MC.getMainRenderTarget(), said -> {});
    }

    private static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        List<String> wanted = SCENE.contains(":") ? List.of(SCENE.substring(SCENE.indexOf(':') + 1).split(",")) : List.copyOf(VIEWS.keySet());
        for (String name : wanted) {
            steps.add(new Step(name + "_opens", p -> {
                p.setGameMode(GameType.SPECTATOR);
                instance = Instances.of(p.server).open(ApocInstance.id("line_" + name), null).instance();
            }, NOTHING, () -> instance != null && instance.phase() == Instance.Phase.OPEN, 1));
            steps.add(new Step(name + "_tram", p -> {
                see(p, VIEWS.get(name)[0]);
                BlockPos gate = instance.place("gate").orElseThrow();
                // With apoc-ark there: one comes in, and stays.
                Trams.get().send(Setting.DREAM.level(p.server), new Trams.Track(gate.north(3).below(), Direction.EAST, Trams.Side.RIGHT, 100, 100), new Stays());
            }, NOTHING, () -> MC.level.dimension() == Setting.DREAM.dimension(), 1));
            int n = 0;
            for (double[] view : FILM ? new double[][] {VIEWS.get(name)[0]} : VIEWS.get(name)) steps.add(new Step(name + "_" + n++, p -> see(p, view), NOTHING, () -> MC.level.dimension() == Setting.DREAM.dimension(), n == 1 ? 160 : 50));
            // Somebody runs through the water, seen from behind, and up onto the platform.
            steps.add(new Step(name + "_runs", p -> {
                p.setGameMode(GameType.SURVIVAL);
                see(p, new double[] {-44, 1.0, -11, 0, 1.0, -9});
            }, () -> {
                MC.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
                MC.options.keyUp.setDown(true);
                MC.options.keySprint.setDown(true);
                running = 0;
            }, () -> true, FILM ? 170 : 45));
            steps.add(new Step(name + "_ran", p -> p.setGameMode(GameType.SPECTATOR), () -> {
                MC.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                MC.options.keyUp.setDown(false);
                MC.options.keySprint.setDown(false);
                running = -1;
            }, () -> true, 1));
        }
        return steps;
    }

    private static final class Stays implements Trams.Trip {
        @Override
        public Component board() {
            return Component.translatable("apoc_instance.line.board.on");
        }

        @Override
        public boolean goes(Trams.Tram tram) {
            return false;
        }

        @Override
        public Optional<Trams.Onward> onward(Trams.Tram tram) {
            return Optional.empty();
        }
    }

    private static void see(ServerPlayer p, double[] v) {
        BlockPos gate = instance.place("gate").orElseThrow();
        Vec3 o = Vec3.atBottomCenterOf(gate), eye = o.add(v[0], v[1], v[2]), at = o.add(v[3], v[4], v[5]).subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-at.x, at.z)), pitch = (float) -Math.toDegrees(Math.atan2(at.y, at.horizontalDistance()));
        // As one who came by the tram: who is not in it is not told what hour it is there.
        p.setData(dev.apoc.instance.Visits.IN, instance.id());
        p.teleportTo(Setting.DREAM.level(p.server), eye.x, eye.y - p.getEyeHeight(), eye.z, Set.of(), yaw, pitch);
    }
}
