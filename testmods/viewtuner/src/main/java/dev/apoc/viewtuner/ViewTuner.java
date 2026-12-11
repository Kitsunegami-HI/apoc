package dev.apoc.viewtuner;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** For setting apoc-fx's views in the running game: {@link TunerScreen}. */
@Mod(value = ViewTuner.MODID, dist = Dist.CLIENT)
public final class ViewTuner {
    public static final String MODID = "apoc_viewtuner";
    static final KeyMapping PANEL = key("panel", GLFW.GLFW_KEY_F6), COMPARE = key("compare", GLFW.GLFW_KEY_F7);

    public ViewTuner(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(PANEL);
            event.register(COMPARE);
        });
        NeoForge.EVENT_BUS.addListener(ViewTuner::tick);
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.apoc_viewtuner." + name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, code, "key.categories.apoc_viewtuner");
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (PANEL.consumeClick()) {
            if (mc.screen == null && mc.level != null) mc.setScreen(new TunerScreen());
        }
        if (mc.screen == null) Tuning.comparing(COMPARE.isDown());
        Tuning.tick();
    }
}
