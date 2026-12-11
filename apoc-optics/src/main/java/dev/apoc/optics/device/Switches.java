package dev.apoc.optics.device;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.optics.ApocOptics;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

/** Turning devices on and off, on the server. Those nearby hear it. */
public final class Switches {
    /** The player pressed the key for devices of that kind. */
    public record Payload(Kind kind) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ApocOptics.id("switch"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC =
                NeoForgeStreamCodecs.<RegistryFriendlyByteBuf, Kind>enumCodec(Kind.class).map(Payload::new, Payload::kind);

        @Override
        public Type<Payload> type() {
            return TYPE;
        }
    }

    private Switches() {}

    /** {@code player} pressed the key: the device of that kind they have on them, if any, goes on or off. */
    public static void pressed(Player player, Kind kind) {
        if (player.isSpectator() || !player.isAlive()) return;
        EquipmentSlot slot = Carried.slot(player, kind);
        if (slot != null && PlayerActionEvent.allowed(player, kind.action)) flip(player, player.getItemBySlot(slot));
    }

    /** The device that {@code stack} is, or has mounted on it, goes on or off; with a dead battery it does not go on. */
    static void flip(Player player, ItemStack stack) {
        ItemStack device = Devices.in(stack);
        boolean on = !Devices.on(device), goggles = device.getItem() instanceof DeviceItem item && item.kind() == Kind.GOGGLES;
        if (on && Devices.charge(device) <= 0) {
            sound(player, SoundEvents.DISPENSER_FAIL, 0.25F, 1.8F);
            return;
        }
        Devices.change(stack, d -> Devices.turn(d, on));
        if (goggles) sound(player, SoundEvents.SPYGLASS_USE, 0.6F, on ? 0.9F : 1.2F);
        else sound(player, SoundEvents.LEVER_CLICK, 0.3F, on ? 1.8F : 1.5F);
    }

    /** One of {@code player}'s runs out. */
    static void dies(Player player) {
        sound(player, SoundEvents.BEACON_DEACTIVATE, 0.4F, 2);
    }

    private static void sound(Player player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
