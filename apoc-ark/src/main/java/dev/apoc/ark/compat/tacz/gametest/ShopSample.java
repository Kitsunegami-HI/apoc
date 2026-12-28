package dev.apoc.ark.compat.tacz.gametest;

import com.tacz.guns.api.item.builder.GunItemBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** A real item from the default gun pack for the client tour. */
public final class ShopSample {
    private ShopSample() {}

    public static ItemStack rifle(ServerPlayer player) {
        return GunItemBuilder.create().setId(ResourceLocation.parse("tacz:m4a1")).build(player.registryAccess());
    }
}
