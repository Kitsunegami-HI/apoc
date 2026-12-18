package dev.apoc.companion.client.hub;

import com.mojang.blaze3d.platform.InputConstants;
import dev.apoc.companion.ApocCompanion;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * The integrated screen's key, K by default: nothing in vanilla, our mods or TaCZ takes it (TaCZ has R, Alt+R, Alt+T, G,
 * H, V, Z, C and O; apoc-medical J; apoc-optics N and Y; the squad key left Alt). Anywhere in the game, with no other
 * screen open; it opens {@link HubScreen}, which pauses nothing. A player who is down may still open it (apoc-medical's
 * downed keys, {@code assets/apoc_companion/apoc_medical/downed_keys/hub.json}); one out cold may not.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class HubKey {
    public static final KeyMapping KEY = new KeyMapping("key.apoc_companion.hub", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K, "key.categories.apoc_companion");

    private HubKey() {}

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        event.register(KEY);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (KEY.consumeClick()) {
            if (mc.screen == null && mc.player != null && HubClient.served()) mc.setScreen(new HubScreen());
        }
    }
}
