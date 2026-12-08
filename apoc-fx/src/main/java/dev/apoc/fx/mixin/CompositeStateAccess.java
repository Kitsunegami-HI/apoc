package dev.apoc.fx.mixin;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderType.CompositeState.class)
public interface CompositeStateAccess {
    @Accessor("textureState")
    RenderStateShard.EmptyTextureStateShard apoc_fx$texture();
}
