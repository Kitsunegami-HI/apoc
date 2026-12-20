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
 * The programs, compiled with every resource reload (at start-up, so the first use does not stall). The full-screen ones
 * draw one quad over a target ({@code shaders/core/fullscreen.vsh}); {@code dissolve_glow} draws the glow and sparks of
 * things dissolving in world space, over the finished picture.
 */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FxShaders {
    static @Nullable ShaderInstance blur, composite, focus, grade, malaise, concussion, impactFlash, dissolveGlow;

    private FxShaders() {}

    @SubscribeEvent
    static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("blur"), DefaultVertexFormat.POSITION), s -> blur = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("composite"), DefaultVertexFormat.POSITION), s -> composite = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("focus"), DefaultVertexFormat.POSITION), s -> focus = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("grade"), DefaultVertexFormat.POSITION), s -> grade = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("malaise"), DefaultVertexFormat.POSITION), s -> malaise = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("concussion"), DefaultVertexFormat.POSITION), s -> concussion = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("impact_flash"), DefaultVertexFormat.POSITION), s -> impactFlash = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("dissolve_glow"), DefaultVertexFormat.POSITION_TEX_COLOR),
                s -> dissolveGlow = s);
    }
}
