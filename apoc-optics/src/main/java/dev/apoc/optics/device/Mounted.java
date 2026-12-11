package dev.apoc.optics.device;

import com.mojang.serialization.Codec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * The device mounted on a helmet or a gun.
 *
 * @param device not to be changed, which what it is on would not know of: that goes by {@link Devices#change}
 */
public record Mounted(ItemStack device) {
    public static final Codec<Mounted> CODEC = ItemStack.SINGLE_ITEM_CODEC.xmap(Mounted::new, Mounted::device);
    public static final StreamCodec<RegistryFriendlyByteBuf, Mounted> STREAM_CODEC = ItemStack.STREAM_CODEC.map(Mounted::new, Mounted::device);

    @Override
    public boolean equals(Object o) {
        return o instanceof Mounted other && ItemStack.matches(device, other.device);
    }

    @Override
    public int hashCode() {
        return ItemStack.hashItemAndComponents(device);
    }
}
