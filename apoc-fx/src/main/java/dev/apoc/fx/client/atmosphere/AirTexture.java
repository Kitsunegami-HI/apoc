package dev.apoc.fx.client.atmosphere;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import dev.apoc.fx.atmosphere.AirNoise;
import java.nio.ShortBuffer;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.Util;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/** {@link AirNoise} on the graphics card. Made beside the game the first time it is asked for; until then there are no clouds and no mist. */
final class AirTexture {
    private static @Nullable CompletableFuture<short[]> making;
    private static int texture = -1;

    private AirTexture() {}

    /** Whether it can be drawn with; the first call has it made. */
    static boolean ready() {
        if (texture >= 0) return true;
        if (making == null) making = CompletableFuture.supplyAsync(AirNoise::make, Util.backgroundExecutor());
        if (!making.isDone()) return false;
        upload(making.join());
        making = null;
        return true;
    }

    /** The texture, or 0 as long as it is not there. */
    static int id() {
        return ready() ? texture : 0;
    }

    private static void upload(short[] texels) {
        texture = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(texture);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        plainUnpack();
        ShortBuffer data = MemoryUtil.memAllocShort(texels.length);
        try {
            data.put(texels).flip();
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA16, AirNoise.SIZE, AirNoise.SIZE, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_SHORT, data);
        } finally {
            MemoryUtil.memFree(data);
        }
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
    }

    /** The rows of an upload lie one after another in memory. */
    static void plainUnpack() {
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
    }

    static void release() {
        if (texture >= 0) TextureUtil.releaseTextureId(texture);
        texture = -1;
    }
}
