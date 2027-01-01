package dev.apoc.companion.compat.ark;

import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Optional Ark integration. Request the registered player attachment only through its item-handler interface.
 * The warehouse owns slot validation, capacity and serialization. Never edit the data tag or bypass a slot limit. */
public final class RecoveryStore {
    private static final ResourceLocation STORE = ResourceLocation.parse("apoc_ark:warehouse");

    private RecoveryStore() {}

    public static @Nullable IItemHandler warehouse(ServerPlayer player) {
        var type = NeoForgeRegistries.ATTACHMENT_TYPES.get(STORE);
        return type != null && player.getData(type) instanceof IItemHandler handler ? handler : null;
    }

    public static ItemStack insert(IItemHandler store, ItemStack stack) {
        return ItemHandlerHelper.insertItemStacked(store, stack, false);
    }
}
