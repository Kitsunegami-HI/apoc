package dev.apoc.medical.client;

import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.downed.Downed;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Client side: while the local player is downed, keys outside the whitelist do nothing (the mixin on
 * {@link KeyMapping} asks here), so the client does not start what the server will refuse. Only a convenience: the
 * server decides. The whitelist is the client config {@code keysWhileDowned} ({@link MedicalClientConfig}): key names or
 * whole key categories; looking at one's wounds always works. Keys vanilla reads by matching the raw key (screenshot, fullscreen) are never held back.
 */
public final class DownedKeys {
    private DownedKeys() {}

    /** From the mixin: whether {@code key} is held back right now. */
    public static boolean holdsBack(KeyMapping key) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && Downed.is(player) && key != MedicalKeys.OPEN && !allowed(key.getName(), key.getCategory(), MedicalClientConfig.keysWhileDowned());
    }

    static boolean allowed(String name, String category, List<? extends String> whitelist) {
        return whitelist.contains(name) || whitelist.contains(category);
    }
}
