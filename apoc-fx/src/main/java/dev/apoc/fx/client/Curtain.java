package dev.apoc.fx.client;

import dev.apoc.fx.ApocFx;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ToastAddEvent;

/**
 * Something plays over the whole screen that nothing should open over: whoever shows it holds the curtain down until it is
 * over, and what may wait (a summary, a greeting) asks {@link #down} before it opens. Toasts wait by themselves.
 */
@EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
public final class Curtain {
    private static final Set<ResourceLocation> HOLD = new HashSet<>();
    private static final List<Toast> WAITING = new ArrayList<>();

    private Curtain() {}

    public static boolean down() {
        return !HOLD.isEmpty();
    }

    /** {@code who} holds it down until {@link #raise}. */
    public static void lower(ResourceLocation who) {
        HOLD.add(who);
    }

    public static void raise(ResourceLocation who) {
        if (!HOLD.remove(who) || down()) return;
        List<Toast> toasts = List.copyOf(WAITING);
        WAITING.clear();
        toasts.forEach(Minecraft.getInstance().getToasts()::addToast);
    }

    @SubscribeEvent
    static void onToast(ToastAddEvent event) {
        if (!down()) return;
        WAITING.add(event.getToast());
        event.setCanceled(true);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        HOLD.clear();
        WAITING.clear();
    }
}
