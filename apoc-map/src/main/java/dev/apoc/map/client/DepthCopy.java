package dev.apoc.map.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.logging.LogUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

/**
 * A copy of a target's depth and nothing else: a framebuffer with only a depth texture (a {@code TextureTarget} would
 * carry a colour texture the far view never reads). A depth blit needs the same format on both sides, so the copy is made
 * in the format the target's depth texture actually has, read back once whenever the copy is (re)made, not assumed to be
 * vanilla's: a mod may have changed it. A format it does not know turns the copy off, logged once, rather than blitting
 * into a mismatch (which fails silently and leaves garbage). Every bind goes through {@link GlStateManager}, which Iris
 * tracks.
 */
final class DepthCopy {
    private static final Logger LOG = LogUtils.getLogger();
    private int framebuffer = -1, texture = -1, width, height, source = -1, format;
    private boolean unusable, warned;

    /**
     * Copies {@code from}'s depth (made to fit it first). Leaves the read and draw framebuffers bound to 0. False when the
     * target's depth format is one this cannot copy: then nothing was copied.
     */
    boolean copyFrom(RenderTarget from) {
        if (!fit(from)) return false;
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer);
        GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        return true;
    }

    int texture() {
        return texture;
    }

    private boolean fit(RenderTarget from) {
        int depth = from.getDepthTextureId();
        if (from.width == width && from.height == height && depth == source && (framebuffer != -1 || unusable)) return !unusable;
        close();
        width = from.width;
        height = from.height;
        source = depth;
        unusable = false;
        // The source's format, as the driver has it (sized): one read-back per (re)make, not per frame.
        GlStateManager._bindTexture(depth);
        format = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
        GlStateManager._bindTexture(0);
        Layout layout = depth > 0 ? Layout.of(format) : null;
        if (layout == null) {
            unusable = true;
            if (!warned) {
                warned = true;
                LOG.warn("apoc-map: the main target's depth (texture {}, format 0x{}) is not one the far view can copy; no far view while a shader pack is on",
                        depth, Integer.toHexString(format));
            }
            return false;
        }
        texture = TextureUtil.generateTextureId();
        GlStateManager._bindTexture(texture);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, 0);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL14.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL14.GL_CLAMP_TO_EDGE);
        GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0, layout.pixelFormat, layout.type, null);
        GlStateManager._bindTexture(0);
        framebuffer = GlStateManager.glGenFramebuffers();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, layout.attachment, GL11.GL_TEXTURE_2D, texture, 0);
        // No colour attachment: nothing to draw into or read from.
        GL11.glDrawBuffer(GL11.GL_NONE);
        GL11.glReadBuffer(GL11.GL_NONE);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        return true;
    }

    void close() {
        if (framebuffer != -1) GlStateManager._glDeleteFramebuffers(framebuffer);
        if (texture != -1) TextureUtil.releaseTextureId(texture);
        framebuffer = texture = -1;
        source = -1;
        unusable = false;
    }

    /** How to make a texture of a depth format and where to attach it. */
    record Layout(int attachment, int pixelFormat, int type) {
        static Layout of(int internalFormat) {
            return switch (internalFormat) {
                case GL11.GL_DEPTH_COMPONENT, GL14.GL_DEPTH_COMPONENT16, GL14.GL_DEPTH_COMPONENT24, GL14.GL_DEPTH_COMPONENT32,
                     GL30.GL_DEPTH_COMPONENT32F -> new Layout(GL30.GL_DEPTH_ATTACHMENT, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT);
                case GL30.GL_DEPTH_STENCIL, GL30.GL_DEPTH24_STENCIL8 ->
                        new Layout(GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL30.GL_DEPTH_STENCIL, GL30.GL_UNSIGNED_INT_24_8);
                case GL30.GL_DEPTH32F_STENCIL8 ->
                        new Layout(GL30.GL_DEPTH_STENCIL_ATTACHMENT, GL30.GL_DEPTH_STENCIL, GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV);
                default -> null;
            };
        }
    }
}
