package dev.apoc.fx.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.apoc.fx.ApocFx;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * The full-screen programs, compiled with every resource reload (at start-up, so the first use does not stall). Each
 * draws one quad over a target ({@code shaders/core/fullscreen.vsh}).
 */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FxShaders {
    static @Nullable ShaderInstance blur, composite, focus, grade;

    private FxShaders() {}

    @SubscribeEvent
    static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("blur"), DefaultVertexFormat.POSITION), s -> blur = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("composite"), DefaultVertexFormat.POSITION), s -> composite = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("focus"), DefaultVertexFormat.POSITION), s -> focus = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("grade"), DefaultVertexFormat.POSITION), s -> grade = s);
    }
}
