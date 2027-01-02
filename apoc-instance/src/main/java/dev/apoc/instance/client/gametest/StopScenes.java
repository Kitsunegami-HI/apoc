package dev.apoc.instance.client.gametest;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.client.gametest.Script.Step;
import dev.apoc.instance.line.Stage;
import dev.apoc.instance.line.Stops;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Development only ({@code -PinstanceScenes=stops}, or {@code stops_<name>} for one; with apoc-ark and apoc-facility): the drawn stops of the last tram ({@link Stops}), each by day,
 * with its lamps on, and with the tram at its platform, from several places.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class StopScenes {
    private static final String SCENE = System.getProperty("apoc.instance.scenes", "");
    private static final boolean ON = SCENE.startsWith("stops");
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Runnable NOTHING = () -> {};
    /** Where the track's middle is, of the one that stands now. */
    private static BlockPos stop = BlockPos.ZERO;
    private static volatile boolean standing;

    private static final Script SCRIPT = new Script("stops", steps(), server -> standing = tram(Script.player(server)) instanceof dev.apoc.lib.service.Trams.Tram tram && tram.open(), 1600);

    private StopScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        MC.options.hideGui = true;
        SCRIPT.tick();
    }

    private static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        int n = 0;
        for (String name : Stops.NAMES) {
            if (SCENE.startsWith("stops_") && !SCENE.equals("stops_" + name)) continue;
            int at = 600 + 400 * n++;
            steps.add(new Step(name + "_away", p -> {
                Stage.hurry = 1;
                run(p, "gamerule doDaylightCycle false");
                run(p, "gamerule doMobSpawning false");
                run(p, "weather clear 100000");
                run(p, "time set 1500");
                p.setGameMode(GameType.CREATIVE);
                p.teleportTo(p.serverLevel(), at + 0.5, p.serverLevel().getMinBuildHeight() + 4, 600.5, Set.of(), -90, 0);
            }, NOTHING, () -> true, 60));
            steps.add(new Step(name + "_day", p -> {
                stop = Stops.build(p.serverLevel(), p.getBlockPosBelowThatAffectsMyMovement(), Direction.EAST, name).orElseThrow();
                p.setGameMode(GameType.SPECTATOR);
                see(p, -21, 3.2, 1.4, 0, 2.6, 1.6);
            }, NOTHING, () -> true, 160));
            steps.add(new Step(name + "_night", p -> {
                run(p, "time set 18000");
                p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPosition(Vec3.atCenterOf(stop)).withPermission(4), "apoc_instance stop now");
            }, NOTHING, () -> true, 500));
            steps.add(new Step(name + "_comes", p -> see(p, -6.6, 2.62, 4.6, 14, 2.1, 1.4), NOTHING, () -> standing, 30));
            steps.add(new Step(name + "_track", p -> see(p, -21, 3.2, 1.4, 0, 2.6, 1.6), NOTHING, () -> true, 60));
            steps.add(new Step(name + "_over", p -> see(p, -20, name.equals("backstreet") ? 25 : 13, -17, 0, 1.5, 2), NOTHING, () -> true, 60));
            steps.add(new Step(name + "_waits", p -> see(p, -0.6, 2.62, 5.2, 0.4, 2.1, -6), NOTHING, () -> true, 50));
            steps.add(new Step(name + "_face", p -> see(p, 12.2, 2.0, 2.6, 5.5, 2.0, 0.2), NOTHING, () -> true, 50));
            if (n == 1) {
                steps.add(new Step(name + "_in", p -> see(p, -4.9, 2.62, 0, 6, 2.15, 0), NOTHING, () -> true, 50));
                steps.add(new Step(name + "_bench", p -> see(p, 1.6, 2.62, 0.3, -1.8, 1.8, -2.2), NOTHING, () -> true, 50));
                steps.add(new Step(name + "_stand", p -> see(p, 3.4, 2.7, -0.4, 7, 2.0, 0), NOTHING, () -> true, 50));
            }
            steps.add(new Step(name + "_leaves", p -> {
                // It has stood long enough for the pictures.
                Stage.hurry = 20;
                see(p, 9, 2.62, 4.4, -10, 2.0, 1.0);
            }, NOTHING, () -> !standing, 70));
        }
        return steps;
    }

    /** From one place of the stop, looking at another: along the way the tram goes, up, and to the platform's side, from the middle of the track. */
    private static void see(ServerPlayer p, double x, double y, double z, double tx, double ty, double tz) {
        Vec3 o = Vec3.atBottomCenterOf(stop), eye = o.add(x, y, z), at = o.add(tx, ty, tz).subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-at.x, at.z)), pitch = (float) -Math.toDegrees(Math.atan2(at.y, at.horizontalDistance()));
        p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z, Set.of(), yaw, pitch);
    }

    private static void run(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), command);
    }

    private static Entity tram(ServerPlayer p) {
        return p.serverLevel().getEntities(p, p.getBoundingBox().inflate(70), e -> EntityType.getKey(e.getType()).toString().equals("apoc_ark:tram")).stream().findFirst().orElse(null);
    }
}
