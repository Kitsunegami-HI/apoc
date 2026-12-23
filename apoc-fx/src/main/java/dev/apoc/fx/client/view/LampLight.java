package dev.apoc.fx.client.view;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import java.nio.ByteBuffer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * How much light of lamps, torches and the like there is in each block round the camera, as the game has it, in a
 * texture. With the world drawn bright ({@link BrightWorld}) a lit room no longer stands out from the dark round it, and
 * what is outside a lamp's circle is to be dark only where nothing else lights it. The bare eye sees by it as well ({@link Darkness#lit()}).
 */
final class LampLight {
    /** Blocks each way, and up; in whole sections. */
    static final int SIDE = 128, HEIGHT = 64;
    private static final int EVERY_TICKS = 4;

    private int x, y, z, texture = -1;
    private long readAt = Long.MIN_VALUE;
    private ByteBuffer bytes;
    private boolean lit;

    /** Whether there is any, as last read. */
    boolean any() {
        return lit;
    }

    Vec3 origin() {
        return new Vec3(x, y, z);
    }

    /** Now and then, all of it. Most sections have no such light and cost nothing. */
    int texture(ClientLevel level, Vec3 eye) {
        long now = level.getGameTime();
        if (texture >= 0 && now >= readAt && now - readAt < EVERY_TICKS) return texture;
        readAt = now;
        x = SectionPos.blockToSectionCoord(eye.x + 8) * 16 - SIDE / 2;
        y = SectionPos.blockToSectionCoord(eye.y + 8) * 16 - HEIGHT / 2;
        z = SectionPos.blockToSectionCoord(eye.z + 8) * 16 - SIDE / 2;
        boolean first = texture < 0, before = lit;
        if (first) {
            texture = TextureUtil.generateTextureId();
            bytes = MemoryUtil.memAlloc(SIDE * SIDE * HEIGHT);
        }
        MemoryUtil.memSet(bytes, 0);
        lit = false;
        LayerLightEventListener light = level.getLightEngine().getLayerListener(LightLayer.BLOCK);
        for (int sy = 0; sy < HEIGHT; sy += 16) {
            for (int sz = 0; sz < SIDE; sz += 16) {
                for (int sx = 0; sx < SIDE; sx += 16) {
                    DataLayer section = light.getDataLayerData(SectionPos.of(x + sx >> 4, y + sy >> 4, z + sz >> 4));
                    if (section == null || section.isEmpty()) continue;
                    lit = true;
                    for (int i = 0; i < 4096; i++) {
                        int bx = i & 15, by = i >> 8, bz = i >> 4 & 15;
                        bytes.put(((sy + by) * SIDE + sz + bz) * SIDE + sx + bx, (byte) (section.get(bx, by, bz) * 17));
                    }
                }
            }
        }
        if (first || lit || before) upload(first);
        return texture;
    }

    /** {@link #SIDE} wide, one level after another from the lowest. */
    private void upload(boolean first) {
        GlStateManager._bindTexture(texture);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        if (!first) {
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, SIDE, SIDE * HEIGHT, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, bytes);
            return;
        }
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_R8, SIDE, SIDE * HEIGHT, 0, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, bytes);
    }
}
