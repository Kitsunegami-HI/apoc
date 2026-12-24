package dev.apoc.fx.client.atmosphere;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.apoc.fx.atmosphere.GroundMap;
import dev.apoc.fx.atmosphere.Indoors;
import java.nio.FloatBuffer;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/** {@link GroundMap} fed from the client's chunks, and as a texture. */
final class MistGround {
    /** How far under the top of a column the ground is looked for: the highest tree. */
    private static final int DEEP = 48;
    private static final GroundMap MAP = new GroundMap();
    private static @Nullable Level level;
    private static @Nullable LevelChunk chunk;
    private static int texture = -1;
    private static boolean dirty;

    private MistGround() {}

    /** A chunk of the client's level has come. */
    static void arrived(Level of, int x, int z) {
        if (of == level) MAP.arrived(x, z);
    }

    /** Each tick; {@code wanted}: whether anything is drawn by it. */
    static void tick(Minecraft mc, Camera camera, boolean wanted) {
        if (level != mc.level) forget();
        level = mc.level;
        if (!wanted || level == null) return;
        BlockPos at = camera.getBlockPosition();
        dirty |= MAP.tick(at.getX(), at.getZ(), MistGround::ground);
        chunk = null;
    }

    /** The first open height over the ground or the water of a column, the trees on it left out; NaN if its chunk is not there. */
    private static float ground(int x, int z) {
        if (chunk == null || chunk.getPos().x != x >> 4 || chunk.getPos().z != z >> 4) {
            chunk = level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false) instanceof LevelChunk c ? c : null;
            if (chunk == null) return Float.NaN;
        }
        int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), y = top;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, y, z);
        for (; y > top - DEEP && y > level.getMinBuildHeight(); y--) {
            BlockState state = chunk.getBlockState(at.setY(y));
            if (!state.is(Indoors.TREES) && Heightmap.Types.MOTION_BLOCKING.isOpaque().test(state)) break;
        }
        return y + 1;
    }

    static void forget() {
        MAP.clear();
        level = null;
        chunk = null;
    }

    /** The texture, the newest map in it. */
    static int id() {
        if (texture < 0) {
            texture = TextureUtil.generateTextureId();
            GlStateManager._bindTexture(texture);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
            dirty = true;
        }
        if (!dirty) return texture;
        dirty = false;
        GlStateManager._bindTexture(texture);
        AirTexture.plainUnpack();
        float[] texels = MAP.texels();
        FloatBuffer data = MemoryUtil.memAllocFloat(texels.length);
        try {
            data.put(texels).flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, GroundMap.CELLS, GroundMap.CELLS, 0, GL11.GL_RGBA, GL11.GL_FLOAT, data);
        } finally {
            MemoryUtil.memFree(data);
        }
        return texture;
    }

    static void release() {
        if (texture >= 0) TextureUtil.releaseTextureId(texture);
        texture = -1;
    }
}
