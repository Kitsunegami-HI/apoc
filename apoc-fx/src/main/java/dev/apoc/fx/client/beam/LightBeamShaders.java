package dev.apoc.fx.client.beam;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.apoc.fx.ApocFx;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/** The program that draws {@link LightBeams}. */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class LightBeamShaders {
    static @Nullable ShaderInstance beam;

    private LightBeamShaders() {}

    @SubscribeEvent
    static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("light_beam"), DefaultVertexFormat.POSITION), s -> beam = s);
    }
}
