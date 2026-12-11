package dev.apoc.fx.client;

import dev.apoc.fx.mixin.CompositeRenderTypeAccess;
import dev.apoc.fx.mixin.CompositeStateAccess;
import dev.apoc.fx.mixin.TextureStateAccess;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** Which texture a render type draws with. */
public final class RenderTypeTexture {
    private RenderTypeTexture() {}

    /** Null if it has none, or it cannot be told. */
    public static @Nullable ResourceLocation of(RenderType type) {
        if (!((Object) type instanceof CompositeRenderTypeAccess composite)) return null;
        Object state = composite.apoc_fx$state();
        Object shard = ((CompositeStateAccess) state).apoc_fx$texture();
        return ((TextureStateAccess) shard).apoc_fx$texture().orElse(null);
    }
}
