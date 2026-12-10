package dev.apoc.ark.warehouse;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * A player's own warehouse (decided item 50, #184). They open it at a warehouse cabinet, anywhere aboard the ark or in a
 * safehouse that is on ({@link #opensAt}), and fill it from afar with a delivery machine ({@link Delivery}). Death does
 * not touch it. Anything goes in but what holds things itself ({@link #holdsThings}), as in apoc-raid's secure box.
 *
 * <p>It is an attachment of the player's, saved in the same file as their inventory: whatever moves between the two is
 * never in both or neither, even if the server goes down.
 *
 * <p>It always has {@link #MAX_SLOTS} slots; how many of them the player may use is the config's {@code slots}. What
 * lies in the others stays there until the config gives them back.
 */
public final class Warehouse extends ItemStackHandler {
    public static final int MAX_SLOTS = 54;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocArk.MODID);
    /** On players: what is in their warehouse. Kept through death. */
    public static final Supplier<AttachmentType<Warehouse>> WAREHOUSE = ATTACHMENTS.register("warehouse",
            () -> AttachmentType.serializable(Warehouse::new).copyOnDeath().build());

    private static @Nullable SafehouseQuery testSafehouses;

    public Warehouse() {
        super(MAX_SLOTS);
    }

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static Warehouse of(Player player) {
        return player.getData(WAREHOUSE);
    }

    /** For the GameTests (there is no apoc-facility there): the safehouses to go by; null for the installed mod's. */
    public static void setTestSafehouses(@Nullable SafehouseQuery query) {
        testSafehouses = query;
    }

    /** Whether a warehouse opens at {@code pos}: anywhere aboard the ark, or in a safehouse that is on. */
    public static boolean opensAt(ServerLevel level, BlockPos pos) {
        SafehouseQuery safehouses = testSafehouses != null ? testSafehouses : SafehouseQuery.get();
        return ArkConfig.rules().isArk(level.dimension()) || safehouses.at(level, pos).isPresent();
    }

    /** Opens {@code player}'s own warehouse at the cabinet at {@code cabinet}, or tells them it does not open there. */
    public static void open(ServerPlayer player, BlockPos cabinet) {
        if (!opensAt(player.serverLevel(), cabinet)) {
            player.displayClientMessage(Component.translatable("apoc_ark.warehouse.closed"), true);
            return;
        }
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new WarehouseMenu(id, inventory, of(p), ContainerLevelAccess.create(p.level(), cabinet)),
                Component.translatable("apoc_ark.warehouse")));
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return slot < ArkConfig.storage().slots() && !holdsThings(stack);
    }

    /** What this would be with all of {@code stacks} put in; empty if they do not all fit. Changes nothing. */
    Optional<Warehouse> with(List<ItemStack> stacks) {
        Warehouse after = new Warehouse();
        after.become(this);
        for (ItemStack stack : stacks) {
            if (!ItemHandlerHelper.insertItemStacked(after, stack.copy(), false).isEmpty()) return Optional.empty();
        }
        return Optional.of(after);
    }

    /** Takes on what is in {@code other}. */
    void become(Warehouse other) {
        for (int i = 0; i < MAX_SLOTS; i++) setStackInSlot(i, other.getStackInSlot(i).copy());
    }

    /**
     * Whether {@code stack} holds things, or can: what may not go into a shulker box (shulker boxes, most backpacks),
     * bundles, whatever other mods give an inventory of its own, and a block with things still in it. The same as
     * apoc-raid's secure box refuses.
     */
    public static boolean holdsThings(ItemStack stack) {
        return !stack.canFitInsideContainerItems() || stack.has(DataComponents.BUNDLE_CONTENTS)
                || stack.getCapability(Capabilities.ItemHandler.ITEM) != null
                || stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems().iterator().hasNext();
    }
}
