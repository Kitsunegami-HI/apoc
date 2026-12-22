package dev.apoc.fx.client.smoke;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.apoc.fx.ApocFx;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/** The shader programs that draw {@link SmokeClouds} and tall columns ({@link ColumnRenderer}). */
@EventBusSubscriber(modid = ApocFx.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
final class SmokeShaders {
    static @Nullable ShaderInstance cloud, column;

    private SmokeShaders() {}

    @SubscribeEvent
    static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("smoke_cloud"), DefaultVertexFormat.POSITION),
                s -> cloud = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocFx.id("smoke_column"), DefaultVertexFormat.POSITION),
                s -> column = s);
    }
}
