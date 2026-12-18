package dev.apoc.companion;

import com.mojang.datafixers.util.Pair;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.tag.ApocTags;
import javax.annotation.Nullable;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * Her equipment, as a player's inventory screen lays out theirs: her four armour slots, her two hands, apoc-gear's
 * eyes, face, rig and backpack, and below them the player's own inventory to take from and put to.
 */
public final class CompanionMenu extends AbstractContainerMenu {
    /** Menu button: put her other outfit on. */
    public static final int CHANGE_OUTFIT = 0;

    static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static final ResourceLocation[] WORN_ICONS = {InventoryMenu.EMPTY_ARMOR_SLOT_HELMET, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
            InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS, null, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD};
    /** Her slots: the six worn, then the four of apoc-gear. */
    public static final int HER = WORN.length + GearSlot.values().length;
    private static final int PLAYER_END = HER + 36;

    private final @Nullable CompanionEntity companion;

    public CompanionMenu(int id, Inventory inventory, @Nullable CompanionEntity companion) {
        super(ApocCompanion.MENU.get(), id);
        this.companion = companion;
        Container worn = companion == null ? new SimpleContainer(WORN.length) : new Worn(companion);
        for (int i = 0; i < 4; i++) addSlot(new WornSlot(worn, i, 8, 8 + i * 18));
        addSlot(new WornSlot(worn, 4, 77, 62));
        addSlot(new WornSlot(worn, 5, 95, 62));
        IItemHandlerModifiable gear = companion == null ? new ItemStackHandler(GearSlot.values().length) : Gear.of(companion);
        for (GearSlot slot : GearSlot.values()) addSlot(new GearItemSlot(gear, slot, 77 + (slot.ordinal() % 2) * 18, 8 + (slot.ordinal() / 2) * 18));
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, 9 + row * 9 + col, 8 + col * 18, 84 + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 8 + col * 18, 142));
    }

    static CompanionMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        return new CompanionMenu(id, inventory, inventory.player.level().getEntity(buf.readVarInt()) instanceof CompanionEntity c ? c : null);
    }

    public @Nullable CompanionEntity companion() {
        return companion;
    }

    /** Open while she is near, up, and keeps no shop; someone's companion, only for him. */
    @Override
    public boolean stillValid(Player player) {
        if (companion == null || !companion.isAlive() || companion.downed() || companion.keepsShop()) return false;
        java.util.UUID owner = companion.getOwnerUUID();
        return (owner == null || owner.equals(player.getUUID())) && player.distanceToSqr(companion) < 8 * 8;
    }

    /** Her look (the outfit) is her owner's to choose: only he has her screen ({@link #stillValid}). */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id != CHANGE_OUTFIT || companion == null || !stillValid(player)) return false;
        companion.setOutfit(companion.outfit().next());
        companion.say(companion.outfit() == Outfit.SHOP ? Lines.OUTFIT_SHOP : Lines.OUTFIT_FIELD);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), was = stack.copy();
        if (index < HER) {
            if (!moveItemStackTo(stack, HER, PLAYER_END, true)) return ItemStack.EMPTY;
        } else if (!toHer(stack)) {
            boolean hotbar = index >= HER + 27;
            if (!moveItemStackTo(stack, hotbar ? HER : HER + 27, hotbar ? HER + 27 : PLAYER_END, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY, was);
        else slot.setChanged();
        if (stack.getCount() == was.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return was;
    }

    /** Puts {@code stack} on her where it goes, if that place is free: armour, then gear, then her main hand (her off hand only by hand). */
    private boolean toHer(ItemStack stack) {
        for (int i = 0; i < HER; i++) {
            Slot s = slots.get(i);
            if (i == 4 || i == 5) continue;
            if (!s.hasItem() && s.mayPlace(stack) && moveItemStackTo(stack, i, i + 1, false)) return true;
        }
        Slot hand = slots.get(4);
        return !hand.hasItem() && moveItemStackTo(stack, 4, 5, false);
    }

    /** Her equipment slots as a container: armour and hands. */
    private record Worn(CompanionEntity companion) implements Container {
        @Override
        public int getContainerSize() {
            return WORN.length;
        }

        @Override
        public boolean isEmpty() {
            for (EquipmentSlot s : WORN) if (!companion.getItemBySlot(s).isEmpty()) return false;
            return true;
        }

        @Override
        public ItemStack getItem(int slot) {
            return companion.getItemBySlot(WORN[slot]);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack stack = getItem(slot);
            ItemStack taken = stack.split(amount);
            setItem(slot, stack);
            return taken;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack stack = getItem(slot);
            setItem(slot, ItemStack.EMPTY);
            return stack;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            companion.setItemSlot(WORN[slot], stack);
        }

        @Override
        public void setChanged() {}

        @Override
        public boolean stillValid(Player player) {
            return companion.isAlive();
        }

        @Override
        public void clearContent() {
            for (int i = 0; i < WORN.length; i++) setItem(i, ItemStack.EMPTY);
        }
    }

    /** One of her armour slots or hands: what a player could put there on themself, by the same rules. */
    private final class WornSlot extends Slot {
        private final EquipmentSlot equipment;
        private final @Nullable ResourceLocation icon;

        WornSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
            this.equipment = WORN[index];
            this.icon = WORN_ICONS[index];
        }

        @Override
        public int getMaxStackSize() {
            return equipment.isArmor() ? 1 : super.getMaxStackSize();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (companion == null) return false;
            if (!equipment.isArmor()) return true;
            if (!stack.canEquip(equipment, companion)) return false;
            if (equipment != EquipmentSlot.HEAD) return true;
            Gear gear = Gear.of(companion);
            return !(stack.is(ApocTags.Items.COVERS_FACE) && under(gear.get(GearSlot.FACE)))
                    && !(stack.is(ApocTags.Items.COVERS_EYES) && under(gear.get(GearSlot.EYES)));
        }

        private static boolean under(ItemStack piece) {
            return !piece.isEmpty() && !piece.is(ApocTags.Items.FITS_UNDER_VISOR);
        }

        @Override
        public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
            return icon == null ? null : Pair.of(InventoryMenu.BLOCK_ATLAS, icon);
        }
    }

    /** One of apoc-gear's slots on her: what it accepts, not what something else she wears covers. */
    private final class GearItemSlot extends SlotItemHandler {
        private final GearSlot slot;

        GearItemSlot(IItemHandlerModifiable gear, GearSlot slot, int x, int y) {
            super(gear, slot.ordinal(), x, y);
            this.slot = slot;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return companion != null && slot.mayWear(companion, stack);
        }

        @Override
        public Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
            return Pair.of(InventoryMenu.BLOCK_ATLAS, slot.emptyIcon());
        }
    }
}
