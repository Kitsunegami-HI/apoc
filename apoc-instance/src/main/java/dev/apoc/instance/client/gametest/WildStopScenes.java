package dev.apoc.instance.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.client.gametest.Script.Step;
import dev.apoc.instance.line.Stage;
import dev.apoc.instance.line.Stops;
import dev.apoc.instance.line.TramStops;
import dev.apoc.lib.service.Trams;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Development only ({@code -PinstanceScenes=wildstops:<name>[,<name>…]:<seed>}, with apoc-land, apoc-facility, apoc-city and the trip's mods): in an ordinary world of that seed, how many stops of
 * the last tram there are in sixteen landings; then the nearest of each of those named, as it stands in the land, by day and with the tram in it. {@code wildstops::<seed>} only counts.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class WildStopScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String SCENE = System.getProperty("apoc.instance.scenes", "");
    private static final boolean ON = SCENE.startsWith("wildstops");
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Runnable NOTHING = () -> {};
    /** How far each way round the spawn is counted, in blocks. */
    private static final int ROUND = 2048;
    /** The track of the one they stand at. */
    private static volatile Trams.Track track;
    private static volatile boolean counted, standing;

    private static final Script SCRIPT = ON ? new Script("stops", steps(), server -> {
        ServerPlayer p = Script.player(server);
        if (track == null) {
            track = TramStops.nearest(p.serverLevel(), p.blockPosition(), 128).map(TramStops.Clock::track).orElse(null);
            if (track != null) LOG.info("LINE {}", track);
        }
        standing = p.serverLevel().getEntities(p, p.getBoundingBox().inflate(70), e -> EntityType.getKey(e.getType()).toString().equals("apoc_ark:tram")).stream().anyMatch(e -> e instanceof Trams.Tram tram && tram.open());
    }, 12000, () -> world(Long.parseLong(SCENE.split(":")[2]))) : null;

    private WildStopScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        MC.options.hideGui = true;
        SCRIPT.tick();
    }

    private static void world(long seed) {
        InstanceScenes.quiet(MC);
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        LevelSettings settings = new LevelSettings("wild stops", GameType.SPECTATOR, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel("wild-" + System.currentTimeMillis(), settings, new WorldOptions(seed, true, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new TitleScreen());
    }

    private static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("counted", p -> {
            run(p, "weather clear 100000");
            run(p, "time set 1500");
            count(p.serverLevel());
            counted = true;
        }, NOTHING, () -> counted, 20));
        for (String name : SCENE.split(":")[1].split(",")) {
            if (name.isEmpty()) continue;
            if (!Stops.NAMES.contains(name)) throw new IllegalArgumentException("no stop " + name);
            steps.add(new Step(name + "_there", p -> {
                Stage.hurry = 1;
                run(p, "time set 1500");
                track = null;
                p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4), "apoc_land goto apoc_instance:stop_" + name);
            }, NOTHING, () -> track != null, 300));
            see(steps, name, "high", -34, 26, 34, 6, 0, -4);
            see(steps, name, "sea", 40, 20, -44, 0, 0, 2);
            see(steps, name, "track", -44, 3, 0.8, 0, 2, 1);
            see(steps, name, "waits", -3, 2.62, 5.2, 3, 1.6, -10);
            see(steps, name, "back", 6, 2.62, 3.4, -16, 3, 12);
            see(steps, name, "far", 30, 9, 70, 0, 2, 0);
            steps.add(new Step(name + "_night", p -> {
                run(p, "time set 18000");
                p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPosition(Vec3.atCenterOf(track.stop())).withPermission(4), "apoc_instance stop now");
                from(p, -14, 2.62, 5.4, 30, 4, -2);
            }, NOTHING, () -> standing, 40));
            see(steps, name, "lit", -40, 13, 26, 0, 1, 0);
            steps.add(new Step(name + "_gone", p -> Stage.hurry = 20, NOTHING, () -> !standing, 20));
        }
        return steps;
    }

    private static void see(List<Step> steps, String name, String view, double x, double y, double z, double tx, double ty, double tz) {
        steps.add(new Step(name + "_" + view, p -> from(p, x, y, z, tx, ty, tz), NOTHING, () -> true, view.equals("far") || view.equals("sea") ? 120 : 60));
    }

    /** From one place of the stop, looking at another: along the way the tram goes, up, and to the platform's side, from the middle of the track. */
    private static void from(ServerPlayer p, double x, double y, double z, double tx, double ty, double tz) {
        Direction way = track.way(), side = track.doors() == Trams.Side.RIGHT ? way.getClockWise() : way.getCounterClockWise();
        Vec3 o = Vec3.atBottomCenterOf(track.stop()), along = Vec3.atLowerCornerOf(way.getNormal()), out = Vec3.atLowerCornerOf(side.getNormal());
        Vec3 eye = o.add(along.scale(x)).add(out.scale(z)).add(0, y, 0), at = o.add(along.scale(tx)).add(out.scale(tz)).add(0, ty, 0).subtract(eye);
        p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z, Set.of(), (float) Math.toDegrees(Math.atan2(-at.x, at.z)), (float) -Math.toDegrees(Math.atan2(at.y, at.horizontalDistance())));
    }

    private static void run(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), command);
    }

    /** What apoc-land's plan has: asked by name, for this mod knows nothing of its classes. */
    private static void count(ServerLevel level) {
        try {
            Class<?> plan = Class.forName("dev.apoc.land.place.Plan"), sizes = Class.forName("dev.apoc.land.place.Place$Size");
            Object its = plan.getMethod("of", ServerLevel.class).invoke(null, level);
            for (Object size : sizes.getEnumConstants()) {
                if (size.toString().equals("SMALL")) continue;
                int cell = sizes.getField("cell").getInt(size), round = ROUND / cell;
                Map<String, Integer> all = new TreeMap<>(), first = new TreeMap<>();
                long from = System.nanoTime(), dearest = 0;
                for (int x = -round; x < round; x++) for (int z = -round; z < round; z++) {
                    long since = System.nanoTime();
                    ((Optional<?>) plan.getMethod("first", sizes, int.class, int.class).invoke(its, size, x, z)).ifPresent(id -> first.merge(id.toString(), 1, Integer::sum));
                    ((Optional<?>) plan.getMethod("in", sizes, int.class, int.class).invoke(its, size, x, z)).ifPresent(placed -> {
                        try {
                            String id = placed.getClass().getMethod("id").invoke(placed).toString();
                            all.merge(id, 1, Integer::sum);
                            if (id.startsWith(ApocInstance.MODID)) LOG.info("LINE {} at {}", id, placed.getClass().getMethod("box").invoke(placed));
                        } catch (ReflectiveOperationException e) {
                            throw new IllegalStateException(e);
                        }
                    });
                    dearest = Math.max(dearest, System.nanoTime() - since);
                }
                LOG.info("LINE {} {} cells of {} blocks: {}; tried first {}; {} ms, {} the dearest", 4 * round * round, size, cell, all, first, (System.nanoTime() - from) / 1000000, dearest / 1000000);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
