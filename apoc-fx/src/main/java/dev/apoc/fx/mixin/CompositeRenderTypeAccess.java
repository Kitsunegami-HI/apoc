package dev.apoc.fx.mixin;

import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A render type's settings, to find the texture a dissolving model is drawn with. */
@Mixin(targets = "net.minecraft.client.renderer.RenderType$CompositeRenderType")
public interface CompositeRenderTypeAccess {
    @Accessor("state")
    RenderType.CompositeState apoc_fx$state();
}
