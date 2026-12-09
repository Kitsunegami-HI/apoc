package dev.apoc.fx.client.atmosphere;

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
 * The atmosphere's programs: {@code atmosphere_haze} and {@code atmosphere_grade} draw one quad over the picture;
 * {@code atmosphere_particles} draws the particles, one instance each. The haze's arithmetic is shared by the first two
 * through {@code shaders/include/haze.glsl}.
 */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class AtmosphereShaders {
    static @Nullable ShaderInstance haze, particles, grade;

    private AtmosphereShaders() {}

    @SubscribeEvent
    static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("atmosphere_haze"), DefaultVertexFormat.POSITION), s -> haze = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("atmosphere_particles"), DefaultVertexFormat.POSITION),
                s -> particles = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("atmosphere_grade"), DefaultVertexFormat.POSITION), s -> grade = s);
    }
}
