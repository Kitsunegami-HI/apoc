package dev.apoc.meme.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.meme.ApocMeme;
import dev.apoc.meme.BathSeat;
import dev.apoc.meme.SkinBlend;
import dev.apoc.meme.SkinSample;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.PlayerSkin;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.opengl.GL11;

/** Read only the local bather's already-loaded skin on the client thread. No texture leaves the client. */
@EventBusSubscriber(modid = ApocMeme.MODID, value = Dist.CLIENT)
public final class SkinReader {
    private static BathSeat current;
    private static int ticks;
    private static boolean sent;

    private SkinReader() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.getVehicle() instanceof BathSeat seat)) {
            current = null;
            return;
        }
        if (current != seat) {
            current = seat;
            ticks = 0;
            sent = false;
        }
        // Allow a newly logged-in player's skin to load; retry a missing texture at most once a second.
        if (sent || ++ticks < 36 || (ticks - 36) % 20 != 0) return;
        int rgb = read(mc, mc.player.getSkin());
        if (rgb >= 0) {
            PacketDistributor.sendToServer(new SkinSample(seat.getId(), rgb));
            sent = true;
        }
    }

    private static int read(Minecraft mc, PlayerSkin skin) {
        int before = GlStateManager._getInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            var texture = mc.getTextureManager().getTexture(skin.texture());
            GlStateManager._bindTexture(texture.getId());
            int w = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int h = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (w != h || w < 64 || w > 4096) return -1;
            try (NativeImage image = new NativeImage(w, h, false)) {
                image.downloadTexture(0, false);
                return SkinBlend.mix((x, y) -> {
                    int pixel = image.getPixelRGBA((2 * x + 1) * w / 128, (2 * y + 1) * h / 128);
                    return (pixel & 0xff00ff00) | ((pixel & 255) << 16) | ((pixel >>> 16) & 255);
                }, skin.model() == PlayerSkin.Model.SLIM);
            }
        } catch (RuntimeException e) {
            LogUtils.getLogger().debug("Could not sample the bath skin", e);
            return -1;
        } finally {
            GlStateManager._bindTexture(before);
        }
    }
}
