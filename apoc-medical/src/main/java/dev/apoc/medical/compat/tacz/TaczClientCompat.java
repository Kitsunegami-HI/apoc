package dev.apoc.medical.compat.tacz;

import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import dev.apoc.medical.downed.Carry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * TaCZ on the client, loaded only with it: carrying someone on the shoulder ({@link Carry}), or with an arm off, a gun too
 * long to fire ({@link TaczCompat#tooLong}) is not aimed. TaCZ has no event to refuse an aim by; its own operator lets go of one, as TaCZ itself does when the gun is put
 * away. After TaCZ's own aim key each tick, so the aim never takes.
 */
public final class TaczClientCompat {
    private TaczClientCompat() {}

    public static void register() {
        NeoForge.EVENT_BUS.register(TaczClientCompat.class);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void noAim(ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !TaczCompat.tooLong(player, player.getMainHandItem())) return;
        IClientPlayerGunOperator operator = IClientPlayerGunOperator.fromLocalPlayer(player);
        if (operator.isAim()) operator.aim(false);
    }
}
