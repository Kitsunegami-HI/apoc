package dev.apoc.raid.secure;

import dev.apoc.raid.ApocRaid;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The secure box (design doc: apoc-raid, secure box; #157): a few slots every player carries that death does not touch.
 * It is an attachment of the player's, so it is no part of what their corpse takes; it goes with them through death and
 * is saved in the same file as their inventory. Anything goes in but what holds things itself ({@link #holdsThings}).
 *
 * <p>It always has {@link #MAX_SLOTS} slots; how many of them the player may use is the config's {@code secureSlots}. What
 * lies in the others stays there until the config gives them back.
 */
public final class SecureBox extends ItemStackHandler {
    public static final int MAX_SLOTS = 9;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);
    /** On players: what is in their secure box. Kept through death. */
    public static final Supplier<AttachmentType<SecureBox>> BOX = ATTACHMENTS.register("secure_box",
            () -> AttachmentType.serializable(SecureBox::new).copyOnDeath().build());

    public SecureBox() {
        super(MAX_SLOTS);
    }

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static SecureBox of(Player player) {
        return player.getData(BOX);
    }

    /** A box saved by a version with fewer slots grows to this one's. */
    @Override
    public void setSize(int size) {
        super.setSize(Math.max(size, MAX_SLOTS));
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return !holdsThings(stack);
    }

    /**
     * Whether {@code stack} holds things, or can: what may not go into a shulker box (shulker boxes, most backpacks),
     * bundles, whatever other mods give an inventory of its own, and a block with things still in it.
     */
    public static boolean holdsThings(ItemStack stack) {
        return !stack.canFitInsideContainerItems() || stack.has(DataComponents.BUNDLE_CONTENTS)
                || stack.getCapability(Capabilities.ItemHandler.ITEM) != null
                || stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems().iterator().hasNext();
    }
}
