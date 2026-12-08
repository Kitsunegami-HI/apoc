package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.ScreenState;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Development only: an effect is not carried into the next life. A long blur is showing when the server kills the
 * player; with immediate respawn on, they come back at once, and the blur must be gone.
 */
final class RespawnScene {
    private static final Logger LOG = LogUtils.getLogger();
    static final int KILL_AT = 5, WAIT = 40;
    private static @Nullable Object before;

    private RespawnScene() {}

    static void start() {
        before = Minecraft.getInstance().player;
        FxClient.blur(ScreenBlur.of(0.8f, 4, 4000, 4));
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> server.getGameRules().getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(true, server));
    }

    static void tick(int t) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (t == KILL_AT && server != null) server.execute(() -> server.getPlayerList().getPlayers().forEach(ServerPlayer::kill));
    }

    static void report() {
        Minecraft mc = Minecraft.getInstance();
        boolean respawned = mc.player != null && mc.player != before && !mc.player.isDeadOrDying();
        LOG.info("apoc-fx scene blur_after_death: respawned (a new player object, alive) {}, the blur after it: {}", respawned,
                ScreenState.blur() == null ? "gone" : "STILL SHOWING");
    }
}
