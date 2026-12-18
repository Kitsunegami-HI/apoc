package dev.apoc.medical.client;

import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.downed.Downed;
import java.util.List;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Client side: while the local player is downed, keys outside the whitelist do nothing (the mixin on
 * {@link KeyMapping} asks here), so the client does not start what the server will refuse. Only a convenience: the
 * server decides. The whitelist is the client config {@code keysWhileDowned} ({@link MedicalClientConfig}) together with
 * what other mods list in the resource packs ({@link DownedKeyFiles}): key names or whole key categories; looking at
 * one's wounds always works. Out cold, only chat, commands and the player list. Keys vanilla reads by matching the raw
 * key (screenshot, fullscreen) are never held back.
 */
public final class DownedKeys {
    private DownedKeys() {}

    /** From the mixin: whether {@code key} is held back right now. */
    public static boolean holdsBack(KeyMapping key) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || key == MedicalKeys.OPEN) return false;
        boolean out = Downed.out(player);
        return (out || Downed.is(player))
                && !allowed(key.getName(), key.getCategory(), MedicalClientConfig.keysWhileDowned(), DownedKeyFiles.keys(), out);
    }

    static boolean allowed(String name, String category, List<? extends String> whitelist) {
        return allowed(name, category, whitelist, false);
    }

    static boolean allowed(String name, String category, List<? extends String> whitelist, boolean out) {
        return allowed(name, category, whitelist, Set.of(), out);
    }

    /**
     * Whether a key named {@code name}, in {@code category}, works for a player who is down: one the config's
     * {@code whitelist} or a mod's files ({@code listed}) name, by itself or by its category; out cold, only chat,
     * commands and the player list.
     */
    static boolean allowed(String name, String category, List<? extends String> whitelist, Set<String> listed, boolean out) {
        if (out) return name.equals("key.chat") || name.equals("key.command") || name.equals("key.playerlist");
        return whitelist.contains(name) || whitelist.contains(category) || listed.contains(name) || listed.contains(category);
    }
}
