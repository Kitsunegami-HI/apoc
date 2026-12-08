package dev.apoc.fx.mixin;

import java.util.Optional;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(RenderStateShard.EmptyTextureStateShard.class)
public interface TextureStateAccess {
    /** The texture a cut-out test would read: the first one bound. */
    @Invoker("cutoutTexture")
    Optional<ResourceLocation> apoc_fx$texture();
}
