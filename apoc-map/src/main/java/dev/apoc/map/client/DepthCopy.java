package dev.apoc.map.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * A copy of a target's depth and nothing else: a framebuffer with only a depth texture (a {@code TextureTarget} would
 * carry a colour texture the far view never reads). The depth texture is made the way vanilla makes a target's, so a
 * blit between them is allowed: {@code GL_DEPTH_COMPONENT} as floats, or depth32f + stencil8 when the target has stencil.
 * Every bind goes through {@link GlStateManager}, which Iris tracks.
 */
final class DepthCopy {
    private int framebuffer = -1, texture = -1, width, height;
    private boolean stencil;

    /** Copies {@code from}'s depth (made to fit it first). Leaves the read and draw framebuffers bound to 0. */
    void copyFrom(RenderTarget from) {
        fit(from.width, from.height, from.isStencilEnabled());
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
        GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
    }

    int texture() {
        return texture;
    }

    private void fit(int w, int h, boolean withStencil) {
        if (framebuffer != -1 && w == width && h == height && withStencil == stencil) return;
        close();
        width = w;
        height = h;
        stencil = withStencil;
        texture = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(texture);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, 0);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL14.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL14.GL_CLAMP_TO_EDGE);
        if (stencil) {
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH32F_STENCIL8, w, h, 0, GL30.GL_DEPTH_STENCIL,
                    GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV, null);
        } else {
            GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_DEPTH_COMPONENT, w, h, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, null);
        }
        GlStateManager._bindTexture(0);
        framebuffer = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, stencil ? GL30.GL_DEPTH_STENCIL_ATTACHMENT : GL30.GL_DEPTH_ATTACHMENT,
                GL11.GL_TEXTURE_2D, texture, 0);
        // No colour attachment: nothing to draw into or read from.
        GL11.glDrawBuffer(GL11.GL_NONE);
        GL11.glReadBuffer(GL11.GL_NONE);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
    }

    void close() {
        if (framebuffer != -1) GlStateManager._glDeleteFramebuffers(framebuffer);
        if (texture != -1) TextureUtil.releaseTextureId(texture);
        framebuffer = texture = -1;
    }
}
