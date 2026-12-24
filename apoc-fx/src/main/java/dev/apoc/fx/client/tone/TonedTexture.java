package dev.apoc.fx.client.tone;

import com.mojang.blaze3d.platform.NativeImage;
import dev.apoc.fx.tone.Tone;
import java.io.IOException;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** A texture that is in no atlas, toned as it is loaded. */
final class TonedTexture extends SimpleTexture {
    private final Tone tone;

    TonedTexture(ResourceLocation file, Tone tone) {
        super(file);
        this.tone = tone;
    }

    @Override
    protected TextureImage getTextureImage(ResourceManager resources) {
        TextureImage read = super.getTextureImage(resources);
        if (tone.isNone()) return read;
        try {
            NativeImage image = read.getImage();
            TonedSprites.tone(image, tone);
        } catch (IOException e) {
            // Not to be read: the caller says so.
        }
        return read;
    }
}
