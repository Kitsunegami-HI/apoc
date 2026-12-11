package dev.apoc.optics.client;

import dev.apoc.fx.client.view.Views;
import dev.apoc.optics.OpticsConfig;
import dev.apoc.optics.device.Carried;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;

/** What the player sees: by the device of theirs that is on, dazzled by their lamp, and in the dark. Apoc-fx is told of changes only. */
final class Sight {
    private static @Nullable ResourceLocation view;
    private static boolean lamp, dark;

    private Sight() {}

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player == null || mc.player.isSpectator() ? null : mc.player;
        ResourceLocation viewNow = player == null ? null : Carried.view(player);
        if (!Objects.equals(view, viewNow)) {
            view = viewNow;
            if (view == null) Views.hide();
            else Views.show(view);
        }
        boolean lampNow = player != null && Carried.lit(player);
        if (lamp != lampNow) {
            lamp = lampNow;
            Views.lamp(lamp);
        }
        boolean darkNow = mc.level != null && OpticsConfig.darkness();
        if (dark != darkNow) {
            dark = darkNow;
            Views.darkness(dark);
        }
    }
}
