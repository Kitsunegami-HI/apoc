package dev.apoc.instance.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.client.gametest.Script.Step;
import dev.apoc.instance.world.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Development only ({@code -PinstanceScenes=shallows}): the {@link dev.apoc.instance.world.Shallows} beside real water, by day
 * and by night; how fast one runs on stone, through them and through real water; and the dream they go on for ever in.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class ShallowsScenes {
    private static final boolean ON = System.getProperty("apoc.instance.scenes", "").equals("shallows");
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Runnable NOTHING = () -> {};
    private static final BooleanSupplier AT_ONCE = () -> true;
    private static final int X = 600, Z = 600, FLOOR = -61;

    private static final Script SCRIPT = new Script("shallows", steps(), server -> {});
    private static Vec3 from = Vec3.ZERO;
    private static int ran;

    private ShallowsScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        MC.options.hideGui = true;
        SCRIPT.tick();
    }

    private static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("away", p -> {
            run(p, "gamerule doDaylightCycle false");
            run(p, "gamerule commandModificationBlockLimit 1000000");
            run(p, "weather clear 100000");
            run(p, "time set 6000");
            p.setGameMode(GameType.SPECTATOR);
            see(p, X + 40, FLOOR + 6, Z + 32, X + 60, FLOOR, Z + 32);
        }, NOTHING, AT_ONCE, 240));
        steps.add(new Step("lanes", p -> {
            lane(p, 0, "apoc_instance:shallows[ground=sand]");
            run(p, "fill " + X + " " + (FLOOR - 1) + " " + (Z + 16) + " " + (X + 95) + " " + (FLOOR - 1) + " " + (Z + 31) + " sand");
            lane(p, 1, "water");
            lane(p, 2, "apoc_instance:shallows[ground=silt]");
            lane(p, 3, "apoc_instance:shallows[ground=paved]");
            run(p, "fill " + X + " " + FLOOR + " " + (Z + 64) + " " + (X + 95) + " " + FLOOR + " " + (Z + 71) + " stone");
            for (int l = 0; l < 4; l++) things(p, X, FLOOR + 1, Z + 16 * l);
            see(p, X + 2, FLOOR + 9, Z + 32, X + 40, FLOOR, Z + 32);
        }, NOTHING, AT_ONCE, 200));
        for (String[] hour : new String[][] {{"noon", "6000"}, {"dusk", "12700"}, {"night", "18000"}}) {
            steps.add(new Step(hour[0] + "_over", p -> {
                run(p, "time set " + hour[1]);
                see(p, X + 2, FLOOR + 9, Z + 32, X + 40, FLOOR, Z + 32);
            }, NOTHING, AT_ONCE, 120));
            steps.add(new Step(hour[0] + "_edge", p -> see(p, X + 6, FLOOR + 2.6, Z + 15.9, X + 22, FLOOR + 1, Z + 16.1), NOTHING, AT_ONCE, 60));
            steps.add(new Step(hour[0] + "_sand", p -> see(p, X + 6, FLOOR + 2.5, Z + 8, X + 22, FLOOR + 2, Z + 6), NOTHING, AT_ONCE, 60));
            steps.add(new Step(hour[0] + "_silt", p -> see(p, X + 6, FLOOR + 2.5, Z + 40, X + 22, FLOOR + 2, Z + 38), NOTHING, AT_ONCE, 60));
            steps.add(new Step(hour[0] + "_paved", p -> see(p, X + 6, FLOOR + 2.5, Z + 56, X + 22, FLOOR + 2, Z + 54), NOTHING, AT_ONCE, 60));
        }
        runs(steps, "stone", Z + 68);
        runs(steps, "shallows", Z + 2);
        runs(steps, "water", Z + 18);
        steps.add(new Step("dream", p -> {
            ServerLevel dream = Setting.DREAM.level(p.server);
            p.setGameMode(GameType.SPECTATOR);
            p.teleportTo(dream, 1000, 66, 1000, Set.of(), -90, 4);
        }, NOTHING, () -> MC.level != null && MC.level.dimension() == Setting.DREAM.dimension(), 200));
        steps.add(new Step("dream_things", p -> {
            things(p, 1000, 65, 1000);
            things(p, 1030, 65, 980);
            see(p, 996, 66.6, 1009, 1012, 66.4, 1005);
        }, NOTHING, AT_ONCE, 160));
        steps.add(new Step("dream_up", p -> see(p, 980, 74, 1000, 1030, 66, 1000), NOTHING, AT_ONCE, 80));
        steps.add(new Step("dream_back", p -> see(p, 1040, 66.6, 1010, 1000, 68, 1004), NOTHING, AT_ONCE, 80));
        return steps;
    }

    private static void runs(List<Step> steps, String on, int z) {
        steps.add(new Step("run_" + on, p -> {
            run(p, "time set 6000");
            p.setGameMode(GameType.SURVIVAL);
            p.teleportTo(p.serverLevel(), X + 14.5, FLOOR + 1, z + 0.5, Set.of(), -90, 10);
        }, () -> ran = 0, () -> {
            ran++;
            MC.options.keyUp.setDown(ran > 10 && ran < 80);
            MC.options.keySprint.setDown(ran > 10 && ran < 80);
            if (ran == 30) from = MC.player.position();
            if (ran != 70) return ran > 84;
            LogUtils.getLogger().info("SHALLOWS running on {}: {} blocks a second, sprinting {}, in water {}, at {}", on,
                    String.format("%.2f", MC.player.position().distanceTo(from) / 2), MC.player.isSprinting(), MC.player.isInWater(), String.format("%.4f", MC.player.getY()));
            return false;
        }, 4));
    }

    private static void lane(ServerPlayer p, int n, String block) {
        run(p, "fill " + X + " " + FLOOR + " " + (Z + 16 * n) + " " + (X + 95) + " " + FLOOR + " " + (Z + 16 * n + 15) + " " + block);
    }

    /** A rail, poles, a lamp, a wall, and somebody. */
    private static void things(ServerPlayer p, int x, int y, int z) {
        run(p, "fill " + x + " " + y + " " + (z + 4) + " " + (x + 60) + " " + y + " " + (z + 4) + " rail[shape=east_west]");
        for (int i = 14; i < 60; i += 12) {
            run(p, "fill " + (x + i) + " " + y + " " + (z + 7) + " " + (x + i) + " " + (y + 4) + " " + (z + 7) + " stripped_spruce_log");
            run(p, "fill " + (x + i + 4) + " " + y + " " + (z + 9) + " " + (x + i + 4) + " " + (y + 2) + " " + (z + 9) + " oak_fence");
            run(p, "setblock " + (x + i + 4) + " " + (y + 3) + " " + (z + 9) + " lantern");
        }
        run(p, "fill " + (x + 24) + " " + y + " " + (z + 11) + " " + (x + 32) + " " + (y + 5) + " " + (z + 14) + " bricks");
        run(p, "fill " + (x + 25) + " " + (y + 1) + " " + (z + 10) + " " + (x + 27) + " " + (y + 2) + " " + (z + 11) + " glowstone");
        run(p, "summon zombie " + (x + 16) + ".5 " + y + " " + (z + 5) + ".5 {NoAI:1b,PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:leather_helmet\",count:1}]}");
    }

    private static void see(ServerPlayer p, double x, double y, double z, double tx, double ty, double tz) {
        Vec3 eye = new Vec3(x, y, z), at = new Vec3(tx, ty, tz).subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-at.x, at.z)), pitch = (float) -Math.toDegrees(Math.atan2(at.y, at.horizontalDistance()));
        p.teleportTo(p.serverLevel(), eye.x, eye.y - p.getEyeHeight(), eye.z, Set.of(), yaw, pitch);
    }

    private static void run(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4).withSuppressedOutput(), command);
    }
}
