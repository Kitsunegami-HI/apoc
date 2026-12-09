package dev.apoc.fx.client.gametest;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.ScreenState;
import dev.apoc.fx.client.Timed;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;

/**
 * Development only: the cover across a change of dimension (#55). A white cover fades in; once it is full the server
 * moves the player to the Nether. Its hold is short on purpose, shorter than the Nether takes to load, so the cover
 * must stand still while the "loading terrain" screen is up. What is checked is what was drawn: on every frame with
 * the loading screen up, pixels of the finished picture are read back, and they must be the cover's white. Pictures:
 * the first frame of the loading screen, and the fade-out on the far side.
 */
final class CrossingScene {
    private static final Logger LOG = LogUtils.getLogger();
    /** Full from tick 10 to tick 14: far shorter than a change of dimension takes. */
    static final ScreenCover COVER = ScreenCover.white(10, 4, 30);
    /** The tick the player is moved on: once the cover is full. */
    static final int MOVE_AT = 11;
    /** Ticks at least before the picture; it also waits for the fade-out to be halfway. */
    static final int MIN_WAIT = 30;
    private static final BlockPos ROOM = new BlockPos(0, 100, 0);
    /** A drawn pixel counts as the cover when each channel is at least this (the cover is white). */
    private static final int WHITE = 245;

    private static int loadingFrames, darkest = 255, crossedAt = -1;
    private static float weightAtOpen = -1, weightAtClose = -1;
    private static boolean loadingUp, grabbed;

    private CrossingScene() {}

    static void start() {
        loadingFrames = 0;
        darkest = 255;
        crossedAt = -1;
        weightAtOpen = weightAtClose = -1;
        loadingUp = grabbed = false;
        FxClient.cover(COVER);
    }

    static void tick(int t) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer server = mc.getSingleplayerServer();
        if (t == MOVE_AT && server != null) server.execute(() -> toNether(server));
        if (crossedAt < 0 && mc.level != null && mc.level.dimension() == Level.NETHER) crossedAt = t;
    }

    /** A lit pocket in the Nether's rock, made while the scene world is built so the move itself is quick. */
    static void netherRoom(MinecraftServer server) {
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) return;
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                nether.setBlockAndUpdate(ROOM.offset(x, -1, z), Blocks.GLOWSTONE.defaultBlockState());
                for (int y = 0; y < 4; y++) nether.setBlockAndUpdate(ROOM.offset(x, y, z), Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static void toNether(MinecraftServer server) {
        ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.teleportTo(nether, ROOM.getX() + 0.5, ROOM.getY(), ROOM.getZ() + 0.5, 0, 0);
        }
    }

    /** Back home, before quitting: quitting while the Nether is still being made can hang the integrated server. */
    static void backHome(MinecraftServer server, BlockPos home) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.level() != server.overworld()) p.teleportTo(server.overworld(), home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0, 0);
        }
    }

    /** Each frame, after it is drawn: what the loading screen frames looked like. */
    static void frame() {
        Minecraft mc = Minecraft.getInstance();
        Timed<ScreenCover> cover = ScreenState.cover();
        float weight = cover == null ? 0 : cover.weight();
        boolean loading = mc.screen instanceof ReceivingLevelScreen;
        if (loading) {
            if (!loadingUp) weightAtOpen = weight;
            loadingFrames++;
            darkest = Math.min(darkest, darkestSample(mc.getMainRenderTarget()));
            if (!grabbed) {
                grabbed = true;
                Screenshot.grab(mc.gameDirectory, "apoc-fx-cover_dimension_loading.png", mc.getMainRenderTarget(),
                        m -> LOG.info("apoc-fx scene cover_dimension: {}", m.getString()));
            }
        } else if (loadingUp) {
            weightAtClose = weight;
        }
        loadingUp = loading;
    }

    /** Whether the picture can be taken: halfway through the fade-out (or the cover is gone). */
    static boolean ready() {
        Timed<ScreenCover> cover = ScreenState.cover();
        return crossedAt >= 0 && !loadingUp && (cover == null || cover.age() >= COVER.timing().fullUntil() + COVER.timing().out() / 2f);
    }

    static void report() {
        Minecraft mc = Minecraft.getInstance();
        LOG.info("apoc-fx scene cover_dimension: moved on tick {}, in the Nether from tick {} (now in {}); the loading screen was up for {} frames, "
                        + "the cover at {} when it opened and {} when it closed; the darkest pixel read on those frames was {} of 255 "
                        + "(the cover counts from {}): {}",
                MOVE_AT, crossedAt, mc.level == null ? "no level" : mc.level.dimension().location(), loadingFrames, weightAtOpen, weightAtClose,
                darkest, WHITE, loadingFrames > 0 && darkest >= WHITE ? "covered" : loadingFrames == 0 ? "NOT SEEN" : "SHOWED THROUGH");
    }

    /** The darkest channel among nine pixels spread over the finished picture (the cover is white). */
    private static int darkestSample(RenderTarget main) {
        int before = GlStateManager._getInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        int darkest = 255;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer px = stack.malloc(4);
            for (int i = 1; i <= 3; i++) {
                for (int j = 1; j <= 3; j++) {
                    px.clear();
                    GL11.glReadPixels(main.width * i / 4, main.height * j / 4, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, px);
                    for (int c = 0; c < 3; c++) darkest = Math.min(darkest, px.get(c) & 0xFF);
                }
            }
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, before);
        }
        return darkest;
    }
}
