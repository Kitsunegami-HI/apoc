package dev.apoc.fx.client.light;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import java.nio.ByteBuffer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * Maintains a {@code 48x32x48} local solid-occluder voxel mask around the camera, packed into a {@code 48x1536}
 * {@code GL_R8} texture so the local lighting shader can block light bleeding through bunker walls.
 */
final class VoxelMask {
    static final int SIDE = 48;
    static final int HEIGHT = 32;
    private static final int MOVE_THRESHOLD = 4;
    private static final int REFRESH_TICKS = 20;

    private final byte[] voxels = new byte[SIDE * HEIGHT * SIDE];
    private int originX, originY, originZ;
    private long lastTick = Long.MIN_VALUE;
    private boolean valid, dirty;
    private int textureId = -1;

    static int texWidth() {
        return SIDE;
    }

    static int texHeight() {
        return SIDE * HEIGHT;
    }

    static int index(int lx, int ly, int lz) {
        return (ly * SIDE + lz) * SIDE + lx;
    }

    int originX() {
        return originX;
    }

    int originY() {
        return originY;
    }

    int originZ() {
        return originZ;
    }

    boolean isValid() {
        return valid;
    }

    void update(ClientLevel level, BlockPos cameraPos, long gameTime) {
        int cx = originX + SIDE / 2;
        int cy = originY + HEIGHT / 2;
        int cz = originZ + SIDE / 2;
        boolean moved = Math.abs(cameraPos.getX() - cx) >= MOVE_THRESHOLD
                || Math.abs(cameraPos.getY() - cy) >= MOVE_THRESHOLD
                || Math.abs(cameraPos.getZ() - cz) >= MOVE_THRESHOLD;
        boolean expired = gameTime - lastTick >= REFRESH_TICKS || gameTime < lastTick;
        if (valid && !moved && !expired) return;

        originX = cameraPos.getX() - SIDE / 2;
        originY = cameraPos.getY() - HEIGHT / 2;
        originZ = cameraPos.getZ() - SIDE / 2;
        lastTick = gameTime;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int ly = 0; ly < HEIGHT; ly++) {
            int wy = originY + ly;
            boolean outY = level.isOutsideBuildHeight(wy);
            for (int lz = 0; lz < SIDE; lz++) {
                int wz = originZ + lz;
                for (int lx = 0; lx < SIDE; lx++) {
                    int wx = originX + lx;
                    byte solid = 0;
                    if (!outY) {
                        cursor.set(wx, wy, wz);
                        BlockState state = level.getBlockState(cursor);
                        if (state.isSolidRender(level, cursor) || state.getLightBlock(level, cursor) >= 15) {
                            solid = (byte) 255;
                        }
                    }
                    voxels[index(lx, ly, lz)] = solid;
                }
            }
        }
        valid = true;
        dirty = true;
    }

    int upload() {
        if (textureId < 0) {
            textureId = TextureUtil.generateTextureId();
            GlStateManager._bindTexture(textureId);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL15.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL15.GL_CLAMP_TO_EDGE);
            dirty = true;
        }
        if (!dirty) return textureId;
        dirty = false;
        GlStateManager._bindTexture(textureId);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 1);
        ByteBuffer buf = MemoryUtil.memAlloc(voxels.length);
        try {
            buf.put(voxels).flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R8, texWidth(), texHeight(), 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, buf);
        } finally {
            MemoryUtil.memFree(buf);
        }
        return textureId;
    }

    void invalidate() {
        valid = false;
        lastTick = Long.MIN_VALUE;
    }

    void release() {
        if (textureId >= 0) {
            TextureUtil.releaseTextureId(textureId);
            textureId = -1;
        }
        invalidate();
    }
}
