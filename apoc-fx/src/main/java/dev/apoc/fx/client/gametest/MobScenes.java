package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.fx.client.dissolve.Dissolves;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import org.slf4j.Logger;

/**
 * Development only: twenty villagers, north of the player, dissolve at once through the server while the frame times
 * are measured (the size of a horde turning to ash). Villagers have an outer layer (the robe) like zombies, and the
 * world is peaceful, so they stand in for them.
 */
final class MobScenes {
    private static final Logger LOG = LogUtils.getLogger();
    static final int COUNT = 20;
    /** Measured from {@link #BASE_FROM}; the dissolve starts at {@link #START} and takes {@link #TICKS}. */
    static final int BASE_FROM = 20, START = 80, TICKS = 60, MID = START + TICKS / 2, END = START + TICKS;

    private static final List<Villager> SPAWNED = new ArrayList<>();
    private static final FrameTimer TIMER = new FrameTimer(Dissolves::cellsLastFrame);

    private MobScenes() {}

    /** Each tick of the scene. */
    static void tick(int t) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return;
        faceNorth();
        if (t == 1) {
            TIMER.begin();
            server.execute(() -> spawn(server.overworld()));
        } else if (t == START) {
            server.execute(() -> {
                for (Villager v : SPAWNED) Dissolving.entity(v, DissolveShape.noise(), TICKS, Dissolving.EMBER);
            });
        } else if (t == MID) {
            Screenshot.grab(mc.gameDirectory, "apoc-fx-dissolve_mobs_many.png", mc.getMainRenderTarget(),
                    m -> LOG.info("apoc-fx scene dissolve_mobs_timed: {}", m.getString()));
        } else if (t == END + 2) {
            LOG.info("apoc-fx scene dissolve_mobs_timed: {} villagers dissolving at once: {}", COUNT, TIMER.end());
        }
    }

    static void frame(int t) {
        TIMER.frame(t >= BASE_FROM && t < START, t >= START + 2 && t < END);
    }

    /** Five by four, 3 to 12 blocks away; still, so they stay in rows until they dissolve. */
    private static void spawn(ServerLevel level) {
        SPAWNED.clear();
        for (int i = 0; i < COUNT; i++) {
            Villager v = EntityType.VILLAGER.create(level);
            if (v == null) continue;
            v.moveTo(-4 + (i % 5) * 2 + 0.5, -60, -4 - (i / 5) * 2.5, 0, 0);
            v.setNoAi(true);
            level.addFreshEntity(v);
            SPAWNED.add(v);
        }
    }

    /**
     * Turns the player to the scenes north of them. The mouse is let go first: the run does not pause when another
     * window has the focus, so a real mouse moving over the window would otherwise turn the camera mid-scene.
     */
    static void faceNorth() {
        Minecraft mc = Minecraft.getInstance();
        mc.mouseHandler.releaseMouse();
        if (mc.player == null) return;
        mc.player.setYRot(180);
        mc.player.yRotO = 180;
        mc.player.setYHeadRot(180);
        mc.player.setXRot(12);
        mc.player.xRotO = 12;
    }
}
