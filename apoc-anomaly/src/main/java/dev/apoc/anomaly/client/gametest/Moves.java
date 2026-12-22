package dev.apoc.anomaly.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.anomaly.ApocAnomaly;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Has the player themselves walk, jump and crouch in a scene, and logs how they move, tick by tick: that is worked out by
 * their client and by nothing a GameTest has, and a picture does not show it.
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID, value = Dist.CLIENT)
final class Moves {
    private static final Logger LOG = LogUtils.getLogger();
    /** After so many ticks of one thing they are done, and as they were before {@link #begin}: the next group's pictures are taken by one in creative mode. */
    private static final int LAST = 120;
    private static String doing = "";
    private static int ticks;
    private static Vec3 from = Vec3.ZERO;

    private Moves() {}

    /** From here on they are a player like any other, and where they are is told from {@code from}. */
    static void begin(ServerLevel level, Vec3 from) {
        level.getServer().getPlayerList().getPlayers().forEach(p -> p.setGameMode(GameType.SURVIVAL));
        Moves.from = from;
    }

    /** Holds {@code keys} down and no others. */
    static void hold(String doing, KeyMapping... keys) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            Options options = mc.options;
            for (KeyMapping key : new KeyMapping[] {options.keyUp, options.keyShift, options.keyJump}) key.setDown(false);
            for (KeyMapping key : keys) key.setDown(true);
            Moves.doing = doing;
            ticks = 0;
        });
    }

    static void look(float turn, float down) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            mc.player.setYRot(turn);
            mc.player.setXRot(down);
        });
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (doing.isEmpty() || p == null) return;
        if (++ticks > LAST) {
            hold("");
            MinecraftServer server = mc.getSingleplayerServer();
            if (server != null) server.execute(() -> server.getPlayerList().getPlayers().forEach(one -> one.setGameMode(GameType.CREATIVE)));
            return;
        }
        LOG.info(String.format("moves, %s: %.3f %.3f %.3f, going %.3f %.3f %.3f; %s, health %.0f", doing, p.getX() - from.x, p.getY() - from.y, p.getZ() - from.z,
                p.getX() - p.xOld, p.getY() - p.yOld, p.getZ() - p.zOld, p.onGround() ? "on the ground" : "in the air", p.getHealth()));
    }
}
