package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.fx.client.dissolve.Dissolves;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

/**
 * Development only: the block scenes of {@link FxScenes}, north of the player beyond the villagers of
 * {@link MobScenes} (who are gone by then). A mixed cube dissolves, a cobblestone wall turns mossy, and a block of 1024
 * dissolves in real time while the frame times are measured, before and during.
 */
final class BlockScenes {
    private static final Logger LOG = LogUtils.getLogger();
    /** A 4×4×4 cube: stone bricks, planks, glass and leaves, glowstone, grass (tinted) on top. */
    private static final BlockPos CUBE = new BlockPos(-2, -60, -16);
    /** A cobblestone wall 5 wide and 4 high. */
    private static final BlockPos WALL = new BlockPos(3, -60, -15);
    /** 32 wide, 8 high, 4 deep: 1024 blocks. */
    private static final BlockPos BIG = new BlockPos(-16, -60, -32);
    static final int TICKS = 40;
    /** The measured scene: the baseline from {@link #BASE_FROM}, the dissolve started at {@link #START}, a picture halfway. */
    static final int BASE_FROM = 20, START = 80, MANY_TICKS = 100, MID = START + MANY_TICKS / 2, END = START + MANY_TICKS;

    private static final FrameTimer TIMER = new FrameTimer(Dissolves::ghostCellsLastFrame);
    private static int ghostsAtStart;

    private BlockScenes() {}

    static void build(ServerLevel level) {
        for (BlockPos p : cube()) {
            int y = p.getY() - CUBE.getY();
            BlockState s = switch (y) {
                case 0 -> Blocks.STONE_BRICKS.defaultBlockState();
                case 1 -> Blocks.OAK_PLANKS.defaultBlockState();
                case 2 -> (p.getX() + p.getZ() & 1) == 0 ? Blocks.GLASS.defaultBlockState()
                        : Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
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

    private static void onServer(Runnable task) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) server.execute(task);
    }

    private static ServerLevel overworld() {
        return Minecraft.getInstance().getSingleplayerServer().overworld();
    }

    static void dissolveCube() {
        MobScenes.faceNorth();
        onServer(() -> Dissolving.blocks(overworld(), cube(), DissolveShape.noise(), TICKS, Dissolving.EMBER));
    }

    static void replaceWall() {
        MobScenes.faceNorth();
        onServer(() -> Dissolving.replace(overworld(), wall(), wall().stream().map(p -> Blocks.MOSSY_COBBLESTONE.defaultBlockState()).toList(),
                DissolveShape.sweep(1, 0, 0), TICKS, Dissolving.EMBER));
    }

    /** Each tick of the measured scene. */
    static void manyTick(int t) {
        Minecraft mc = Minecraft.getInstance();
        MobScenes.faceNorth();
        if (t == 1) {
            TIMER.begin();
        } else if (t == START) {
            onServer(() -> Dissolving.blocks(overworld(), big(), DissolveShape.noise(), MANY_TICKS, Dissolving.EMBER));
        } else if (t == START + 2) {
            ghostsAtStart = Dissolves.ghostBlocks();
        } else if (t == MID) {
            Screenshot.grab(mc.gameDirectory, "apoc-fx-dissolve_blocks_many.png", mc.getMainRenderTarget(),
                    m -> LOG.info("apoc-fx scene dissolve_blocks_timed: {}", m.getString()));
        } else if (t == END + 2) {
            LOG.info("apoc-fx scene dissolve_blocks_timed: {} blocks dissolving ({} drawn as ghosts): {}", big().size(), ghostsAtStart, TIMER.end());
        }
    }

    static void manyFrame(int t) {
        TIMER.frame(t >= BASE_FROM && t < START, t >= START + 2 && t < END);
    }
}
