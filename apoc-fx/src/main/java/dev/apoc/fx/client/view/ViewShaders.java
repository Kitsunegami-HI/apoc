package dev.apoc.fx.client.view;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.apoc.fx.ApocFx;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/** The shader programs that draw {@link Views}: the pass itself, and what picks out of the picture what dazzles. */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class ViewShaders {
    static @Nullable ShaderInstance view, bright;

    private ViewShaders() {}

    @SubscribeEvent
    static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("view"), DefaultVertexFormat.POSITION), s -> view = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("view_bright"), DefaultVertexFormat.POSITION), s -> bright = s);
    }
}
