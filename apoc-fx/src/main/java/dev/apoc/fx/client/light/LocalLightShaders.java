package dev.apoc.fx.client.light;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.apoc.fx.ApocFx;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/** The shader program that draws {@link LocalLights}. */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class LocalLightShaders {
    static @Nullable ShaderInstance lights, flashBurst;

    private LocalLightShaders() {}

    @SubscribeEvent
    static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("local_lights"), DefaultVertexFormat.POSITION),
                s -> lights = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("flash_burst"), DefaultVertexFormat.POSITION),
                s -> flashBurst = s);
    }
}
