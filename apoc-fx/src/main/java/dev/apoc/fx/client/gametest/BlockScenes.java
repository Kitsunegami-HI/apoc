package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.fx.client.dissolve.Dissolves;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

/**
 * Development only: the block scenes of {@link FxScenes}, north of the player (they turn round to face them). A mixed
 * cube dissolves, a cobblestone wall turns mossy, and a block of 1024 dissolves in real time while the frame times are
 * measured, before and during, with vsync and the frame cap off.
 */
final class BlockScenes {
    private static final Logger LOG = LogUtils.getLogger();
    /** A 4×4×4 cube: stone bricks, planks, glass and leaves, glowstone, grass (tinted) on top. */
    private static final BlockPos CUBE = new BlockPos(-2, -60, -9);
    /** A cobblestone wall 5 wide and 4 high. */
    private static final BlockPos WALL = new BlockPos(3, -60, -8);
    /** 32 wide, 8 high, 4 deep: 1024 blocks. */
    private static final BlockPos BIG = new BlockPos(-16, -60, -24);
    static final int TICKS = 40;
    /** The measured scene: the baseline from {@link #BASE_FROM}, the dissolve started at {@link #START}, a picture halfway. */
    static final int BASE_FROM = 20, START = 80, MANY_TICKS = 100, MID = START + MANY_TICKS / 2, END = START + MANY_TICKS;

    private static final List<Long> BASE = new ArrayList<>(), DURING = new ArrayList<>();
    private static long lastFrame, cells, cellFrames;
    private static int peakCells, ghostsAtStart;
    private static boolean vsync;
    private static int frameCap;

    private BlockScenes() {}

    static void build(ServerLevel level) {
        for (BlockPos p : cube()) {
            int y = p.getY() - CUBE.getY();
            BlockState s = switch (y) {
                case 0 -> Blocks.STONE_BRICKS.defaultBlockState();
                case 1 -> Blocks.OAK_PLANKS.defaultBlockState();
                case 2 -> (p.getX() + p.getZ() & 1) == 0 ? Blocks.GLASS.defaultBlockState() : Blocks.OAK_LEAVES.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
                default -> (p.getX() + p.getZ() & 1) == 0 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.GLOWSTONE.defaultBlockState();
            };
            level.setBlockAndUpdate(p, s);
        }
        for (BlockPos p : wall()) level.setBlockAndUpdate(p, Blocks.COBBLESTONE.defaultBlockState());
        for (BlockPos p : big()) {
            level.setBlockAndUpdate(p, (p.getX() + p.getY() & 1) == 0 ? Blocks.STONE.defaultBlockState() : Blocks.SPRUCE_PLANKS.defaultBlockState());
        }
    }

    private static List<BlockPos> box(BlockPos min, int dx, int dy, int dz) {
        List<BlockPos> out = new ArrayList<>(dx * dy * dz);
        for (BlockPos p : BlockPos.betweenClosed(min, min.offset(dx - 1, dy - 1, dz - 1))) out.add(p.immutable());
        return out;
    }

    static List<BlockPos> cube() {
        return box(CUBE, 4, 4, 4);
    }

    static List<BlockPos> wall() {
        return box(WALL, 5, 4, 1);
    }

    static List<BlockPos> big() {
        return box(BIG, 32, 8, 4);
    }

    /** Turns the player to the block scenes. */
    static void faceNorth() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.setYRot(180);
        mc.player.yRotO = 180;
        mc.player.setYHeadRot(180);
        mc.player.setXRot(12);
        mc.player.xRotO = 12;
    }

    static void onServer(Runnable task) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(task);
    }

    static void dissolveCube() {
        onServer(() -> Dissolving.blocks(server().overworld(), cube(), DissolveShape.noise(), TICKS, Dissolving.EMBER));
    }

    static void replaceWall() {
        onServer(() -> Dissolving.replace(server().overworld(), wall(),
                wall().stream().map(p -> Blocks.MOSSY_COBBLESTONE.defaultBlockState()).toList(), DissolveShape.sweep(1, 0, 0), TICKS, Dissolving.EMBER));
    }

    private static MinecraftServer server() {
        return Minecraft.getInstance().getSingleplayerServer();
    }

    /** Each tick of the measured scene. */
    static void manyTick(int t) {
        Minecraft mc = Minecraft.getInstance();
        if (t == 1) {
            faceNorth();
            vsync = mc.options.enableVsync().get();
            frameCap = mc.options.framerateLimit().get();
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(260);
            BASE.clear();
            DURING.clear();
            cells = cellFrames = peakCells = 0;
        } else if (t == START) {
            onServer(() -> Dissolving.blocks(server().overworld(), big(), DissolveShape.noise(), MANY_TICKS, Dissolving.EMBER));
        } else if (t == START + 2) {
            ghostsAtStart = Dissolves.ghostBlocks();
        } else if (t == MID) {
            Screenshot.grab(mc.gameDirectory, "apoc-fx-dissolve_blocks_many.png", mc.getMainRenderTarget(),
                    m -> LOG.info("apoc-fx scene dissolve_blocks_many: {}", m.getString()));
        } else if (t == END + 2) {
            report();
            mc.options.enableVsync().set(vsync);
            mc.options.framerateLimit().set(frameCap);
        }
    }

    /** Each frame of the measured scene: the time since the last frame, before or during the dissolve. */
    static void manyFrame(int t) {
        long now = System.nanoTime();
        if (lastFrame != 0) {
            if (t >= BASE_FROM && t < START) BASE.add(now - lastFrame);
            else if (t >= START + 2 && t < END) {
                DURING.add(now - lastFrame);
                int c = Dissolves.ghostCellsLastFrame();
                cells += c;
                cellFrames++;
                peakCells = Math.max(peakCells, c);
            }
        }
        lastFrame = now;
    }

    private static void report() {
        LOG.info("apoc-fx scene dissolve_blocks_many: without the dissolve {}; dissolving {} blocks ({} drawn as ghosts) {}; cells drawn per frame {} on average, {} at most",
                stats(BASE), big().size(), ghostsAtStart, stats(DURING), cellFrames == 0 ? 0 : cells / cellFrames, peakCells);
    }

    private static String stats(List<Long> frames) {
        if (frames.isEmpty()) return "no frames";
        long[] f = frames.stream().mapToLong(Long::longValue).sorted().toArray();
        double avg = Arrays.stream(f).average().orElse(0) / 1e6;
        double p99 = f[Math.min(f.length - 1, (int) (f.length * 0.99))] / 1e6, max = f[f.length - 1] / 1e6;
        return String.format("%d frames, %.2f ms average, %.2f ms 99th percentile, %.2f ms slowest", f.length, avg, p99, max);
    }
}
