package dev.apoc.fx.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.FxConfig;
import dev.apoc.fx.client.SectionRedraw;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

/**
 * Development only: blocks changed just after a change of dimension (#150). From a lookout high over open ground,
 * looking straight down, the player goes to the Nether and back, {@link #ROUNDS} times. From the tick the client is
 * back, the server lays a magenta carpet in {@link #PER_TICK} more chunk sections every tick, one carpet a section
 * ({@link #PATCHES} in all; a carpet changes no light, so nothing else has the section rebuilt). Once
 * {@link SectionRedraw} has had its turn the picture is read where each carpet lies: one that does not show was missed.
 * After the last round every chunk is rebuilt and the picture read once more, and then all must show. Run with the
 * client setting off and on.
 */
final class RedrawScene {
    private static final Logger LOG = LogUtils.getLogger();
    /** Feet of the player, on a barrier (not drawn); the ground's top is at y −60. */
    private static final BlockPos LOOKOUT = new BlockPos(304, 41, 0);
    private static final double EYE = 1.62, GROUND = -60 + 1 / 16.0;
    /** 16 by 8 chunk columns round the lookout, a carpet 8 blocks wide in the middle of each one's ground section. */
    private static final int COLUMNS = 16, ROWS = 8, PATCHES = COLUMNS * ROWS, PER_TICK = 8, SIZE = 8;
    private static final int ROUNDS = 5, LEAVE_AT = 80, STAY = 20, PLACING = PATCHES / PER_TICK;
    private static final int CHECK = PLACING + SectionRedraw.NOTING + SectionRedraw.AFTER + 20, REBUILT = 100;
    static final int MIN_WAIT = LEAVE_AT;
    /** A patch is magenta when red and blue are, on average, this much over green. */
    private static final int MAGENTA = 20;

    private static int round, leaveAt, netherTicks, arrivedAt, checkedAt, missed;
    private static boolean sentHome, done;
    private static final StringBuilder REPORT = new StringBuilder();

    private RedrawScene() {}

    /** The least corner of patch {@code i}. */
    private static BlockPos patch(int i) {
        return new BlockPos(LOOKOUT.getX() + (i % COLUMNS - COLUMNS / 2) * 16 + 4, -60, LOOKOUT.getZ() + (i / COLUMNS - ROWS / 2) * 16 + 4);
    }

    /** The tick after the return at which patch {@code i} is laid: spread all over the ground. */
    private static int laidAt(int i) {
        return i * 37 % PATCHES / PER_TICK;
    }

    static void start(boolean on) {
        round = missed = 0;
        done = false;
        REPORT.setLength(0);
        round(LEAVE_AT);
        FxConfig.REDRAW_AFTER_LEVEL_CHANGE.set(on);
        Minecraft.getInstance().options.hideGui = true;
        onServer(server -> {
            ServerLevel home = server.overworld();
            home.setBlockAndUpdate(LOOKOUT.below(), Blocks.BARRIER.defaultBlockState());
            home.setDayTime(6000); // the carpets are told by their colour
            toLookout(server);
        });
    }

    /** Another trip there and back, setting out at tick {@code at}. */
    private static void round(int at) {
        round++;
        leaveAt = at;
        netherTicks = 0;
        arrivedAt = checkedAt = -1;
        sentHome = false;
    }

    static void tick(int t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        // The carpets are read where they lie seen straight down: a hand on the mouse must not turn the view.
        mc.mouseHandler.releaseMouse();
        mc.player.setYRot(0);
        mc.player.setXRot(90);
        boolean loading = mc.screen instanceof ReceivingLevelScreen;
        if (t == leaveAt) {
            onServer(server -> {
                CrossingScene.toNether(server);
                for (int i = 0; i < PATCHES; i++) lay(server.overworld(), i, Blocks.AIR.defaultBlockState());
            });
        }
        if (t <= leaveAt) return;
        if (!sentHome && !loading && mc.level.dimension() == Level.NETHER && ++netherTicks == STAY) {
            sentHome = true;
            onServer(RedrawScene::toLookout);
        }
        if (!sentHome || mc.level.dimension() != Level.OVERWORLD) return;
        if (arrivedAt < 0) arrivedAt = t;
        int since = t - arrivedAt;
        if (since < PLACING) {
            onServer(server -> {
                for (int i = 0; i < PATCHES; i++) if (laidAt(i) == since) lay(server.overworld(), i, Blocks.MAGENTA_CARPET.defaultBlockState());
            });
        }
        // Ground that has not come yet, or is still being built, says nothing about the carpets on it.
        if (checkedAt < 0 && since >= CHECK && groundDrawn(mc)) {
            checkedAt = t;
            int[] drawn = read();
            int now = 0;
            for (int i = 0; i < PATCHES; i++) {
                if (drawn[i] >= MAGENTA) continue;
                now++;
                REPORT.append(now == 1 ? " round " + round + ", laid at ticks" : "").append(' ').append(laidAt(i));
            }
            if (now > 0) REPORT.append(';');
            missed += now;
            if (now > 0 || round == ROUNDS) {
                Screenshot.grab(mc.gameDirectory, "apoc-fx-" + name() + "_round" + round + ".png", mc.getMainRenderTarget(),
                        m -> LOG.info("apoc-fx scene redraw: {}", m.getString()));
            }
            if (round < ROUNDS) round(t + 1);
            else mc.levelRenderer.allChanged();
        } else if (checkedAt >= 0 && t == checkedAt + REBUILT) {
            int hidden = 0;
            for (int v : read()) if (v < MAGENTA) hidden++;
            LOG.info("apoc-fx scene {}: {} of {} carpets missed in {} rounds ({} a round, view distance {}); still missing after every chunk was"
                            + " rebuilt (0, or the count above is no good): {};{}", name(), missed, PATCHES * ROUNDS, ROUNDS, PATCHES, mc.options.getEffectiveRenderDistance(), hidden, REPORT);
            FxConfig.REDRAW_AFTER_LEVEL_CHANGE.set(true);
            mc.options.hideGui = false;
            done = true;
        }
    }

    /** Whether the ground under every carpet has come and is built; a chunk is drawn only once its neighbours have come. */
    private static boolean groundDrawn(Minecraft mc) {
        for (int i = 0; i < PATCHES; i++) {
            BlockPos p = patch(i);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!mc.level.getChunkSource().hasChunk((p.getX() >> 4) + dx, (p.getZ() >> 4) + dz)) return false;
                }
            }
        }
        return mc.levelRenderer.hasRenderedAllSections();
    }

    private static String name() {
        return "redraw_" + (FxConfig.redrawAfterLevelChange() ? "on" : "off");
    }

    /** Whether the last picture, after the rebuild, can be taken. */
    static boolean ready() {
        return done;
    }

    /** How magenta the picture is in the middle of each patch. */
    private static int[] read() {
        Minecraft mc = Minecraft.getInstance();
        int[] out = new int[PATCHES];
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            int w = image.getWidth(), h = image.getHeight();
            double depth = LOOKOUT.getY() + EYE - GROUND;
            double blocks = h / 2.0 / (depth * Math.tan(Math.toRadians(mc.options.fov().get()) / 2)); // pixels a block
            for (int i = 0; i < PATCHES; i++) {
                BlockPos p = patch(i);
                // Looking straight down, facing south: up the screen is south, right is west.
                int px = (int) Math.round(w / 2.0 - (p.getX() + SIZE / 2.0 - LOOKOUT.getX() - 0.5) * blocks);
                int py = (int) Math.round(h / 2.0 - (p.getZ() + SIZE / 2.0 - LOOKOUT.getZ() - 0.5) * blocks);
                int sum = 0, n = 0;
                for (int y = py - 2; y <= py + 2; y++) {
                    for (int x = px - 2; x <= px + 2; x++) {
                        if (x < 0 || y < 0 || x >= w || y >= h) continue;
                        int abgr = image.getPixelRGBA(x, y);
                        sum += ((abgr & 255) + (abgr >> 16 & 255)) / 2 - (abgr >> 8 & 255);
                        n++;
                    }
                }
                out[i] = n == 0 ? Integer.MIN_VALUE : sum / n;
            }
        }
        return out;
    }

    private static void toLookout(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.teleportTo(server.overworld(), LOOKOUT.getX() + 0.5, LOOKOUT.getY(), LOOKOUT.getZ() + 0.5, 0, 90);
        }
    }

    private static void lay(ServerLevel level, int i, BlockState state) {
        BlockPos min = patch(i);
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) level.setBlockAndUpdate(min.offset(x, 0, z), state);
        }
    }

    private static void onServer(Consumer<MinecraftServer> action) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(() -> action.accept(server));
    }
}
