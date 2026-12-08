package dev.apoc.lib.event;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A player is about to do something a mod handles itself (a screen button, a key, a network packet) rather than through
 * a vanilla interaction. The mod posts this first and goes ahead only if nobody cancelled it. Whoever has a rule
 * decides: apoc-medical refuses what a downed player may not do (its whitelist), apoc-raid what a safe zone forbids. The
 * poster need not know which states exist.
 *
 * <p>Post on the server before acting; posting on the client too (same action id) lets the screen grey a button out,
 * but only the server's answer counts.
 */
public class PlayerActionEvent extends Event implements ICancellableEvent {
    private final Player player;
    private final ResourceLocation action;
    private @Nullable Component reason;

    /** @param action what the player is about to do (such as {@code apoc_raid:fire_signal}) */
    public PlayerActionEvent(Player player, ResourceLocation action) {
        this.player = player;
        this.action = action;
    }

    /** Posts the event and returns it: {@link #isCanceled()} if refused, with {@link #reason()} if one was given. */
    public static PlayerActionEvent check(Player player, ResourceLocation action) {
        return NeoForge.EVENT_BUS.post(new PlayerActionEvent(player, action));
    }

    public static boolean allowed(Player player, ResourceLocation action) {
        return !check(player, action).isCanceled();
    }

    public Player player() {
        return player;
    }

    public ResourceLocation action() {
        return action;
    }

    /** Refuses the action, with a line to show the player. */
    public void deny(Component reason) {
        this.reason = reason;
        setCanceled(true);
    }

    public @Nullable Component reason() {
        return reason;
    }
}
