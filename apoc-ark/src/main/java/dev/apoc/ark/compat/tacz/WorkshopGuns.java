package dev.apoc.ark.compat.tacz;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.inventory.GunSmithTableMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;

/** Loaded only with TaCZ. Use the normal menu open event, including the pack's blueprint checks. */
public final class WorkshopGuns {
    private WorkshopGuns() {}

    public static boolean available(ResourceLocation id) {
        return TimelessAPI.getCommonAmmoIndex(id).isPresent();
    }

    public static ItemStack rounds(ResourceLocation id, int count) {
        return AmmoItemBuilder.create().setId(id).setCount(count).build();
    }

    public static void open(ServerPlayer player) {
        var table = ResourceLocation.parse("tacz:gun_smith_table");
        player.openMenu(new SimpleMenuProvider((id, inv, p) -> new GunSmithTableMenu(id, inv, table),
                Component.translatable("apoc_ark.workshop.assembly")), buffer -> buffer.writeResourceLocation(table));
    }
}
