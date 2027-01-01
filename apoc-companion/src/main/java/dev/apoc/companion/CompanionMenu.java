package dev.apoc.companion;

import static dev.apoc.gear.loadout.LoadoutMenu.PACK_COLUMNS;
import static dev.apoc.gear.loadout.LoadoutMenu.PACK_X;
import static dev.apoc.gear.loadout.LoadoutMenu.RIG_COLUMNS;
import static dev.apoc.gear.loadout.LoadoutMenu.RIG_X;
import static dev.apoc.gear.loadout.LoadoutMenu.SLOT;
import static dev.apoc.gear.loadout.LoadoutMenu.TOP;
import static dev.apoc.gear.loadout.LoadoutMenu.WORN_RIGHT_X;
import static dev.apoc.gear.loadout.LoadoutMenu.WORN_X;

import com.mojang.datafixers.util.Pair;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.brain.Weapons;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.loadout.CarrierSlot;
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
 * Her equipment, laid out as the player's own inventory screen lays out his (apoc-gear's {@code LoadoutMenu}): down the
 * left what she wears (head, eyes, face, chest, legs, feet), her figure, then her rig, backpack and two hands; her rig's
 * slots beside them, her backpack's to the right, and under her backpack the player's own inventory, to take from and put
 * to. What is in her rig and backpack is what she carries ({@link Carried}): her rounds and her medicine. Their slots are
 * apoc-gear's ({@link CarrierSlot}), so her owner's client is sent what is in them while he has this open.
 */
public final class CompanionMenu extends AbstractContainerMenu {
    /** Menu buttons from this one on: put an outfit on her, one button each ({@link #outfitButton}). */
    private static final int CHANGE_OUTFIT = 0;

    static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static final ResourceLocation[] WORN_ICONS = {InventoryMenu.EMPTY_ARMOR_SLOT_HELMET, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE,
            InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS, null, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD};
    /** Rows (of the left column) of her armour, head, chest, legs, feet; and of apoc-gear's, eyes, face, rig, backpack (these two on the right). */
    private static final int[] WORN_ROW = {0, 3, 4, 5}, GEAR_ROW = {1, 2, 0, 1};

    /** Where things are, in pixels from the top left as {@code LoadoutMenu} has them: under her backpack's four rows, the player's inventory, then his hotbar. */
    public static final int MINE_LABEL_Y = TOP + 4 * SLOT + 1, MINE_Y = MINE_LABEL_Y + 10, HOTBAR_Y = MINE_Y + 3 * SLOT + 4;
    /** Her figure, and the outfit button under it. */
    public static final int BODY_X = 19, BODY_W = 52, BUTTON_Y = TOP + 6 * SLOT + 6;
    public static final int WIDTH = PACK_X + PACK_COLUMNS * SLOT, HEIGHT = HOTBAR_Y + SLOT;

    /**
     * The slots, in order: her armour (head, chest, legs, feet), main hand, off hand; apoc-gear's ({@link GearSlot}); her
     * rig's {@link Carrier#MAX_RIG} and her backpack's {@link Carrier#MAX_BACKPACK}, as many as there could be, those not
     * in use inactive; and from {@link #HER} on the player's: his inventory's 27, then his hotbar.
     */
    public static final int GEAR = WORN.length, RIG = GEAR + GearSlot.values().length, PACK = RIG + Carrier.MAX_RIG, HER = PACK + Carrier.MAX_BACKPACK;
    private static final int PLAYER_END = HER + 36;

    private final @Nullable CompanionEntity companion;

    public CompanionMenu(int id, Inventory inventory, @Nullable CompanionEntity companion) {
        super(ApocCompanion.MENU.get(), id);
        this.companion = companion;
        Container worn = companion == null ? new SimpleContainer(WORN.length) : new Worn(companion);
        for (int i = 0; i < 4; i++) addSlot(new WornSlot(worn, i, at(WORN_X), at(TOP + WORN_ROW[i] * SLOT)));
        addSlot(new WornSlot(worn, 4, at(WORN_RIGHT_X), at(TOP + 2 * SLOT)));
        addSlot(new WornSlot(worn, 5, at(WORN_RIGHT_X), at(TOP + 3 * SLOT)));
        IItemHandlerModifiable gear = companion == null ? new ItemStackHandler(GearSlot.values().length) : Gear.of(companion);
        for (GearSlot slot : GearSlot.values()) {
            int x = slot == GearSlot.RIG || slot == GearSlot.BACKPACK ? WORN_RIGHT_X : WORN_X;
            addSlot(new GearItemSlot(gear, slot, at(x), at(TOP + GEAR_ROW[slot.ordinal()] * SLOT)));
        }
        for (int i = 0; i < Carrier.MAX_RIG; i++) addSlot(cell(Carrier.Kind.RIG, i, at(RIG_X + i % RIG_COLUMNS * SLOT), at(TOP + i / RIG_COLUMNS * SLOT)));
        for (int i = 0; i < Carrier.MAX_BACKPACK; i++) addSlot(cell(Carrier.Kind.BACKPACK, i, at(PACK_X + i % PACK_COLUMNS * SLOT), at(TOP + i / PACK_COLUMNS * SLOT)));
        for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, 9 + i, at(PACK_X + i % 9 * SLOT), at(MINE_Y + i / 9 * SLOT)));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, at(PACK_X + i * SLOT), at(HOTBAR_Y)));
    }

    /** One of her carrier's slots; with no her (a client that has not got her), one that is never in use. */
    private Slot cell(Carrier.Kind kind, int i, int x, int y) {
        if (companion != null) return new CarrierSlot(companion, kind, i, x, y);
        return new Slot(new SimpleContainer(1), 0, x, y) {
            @Override
            public boolean isActive() {
                return false;
            }
        };
    }

    /** Where the item of a slot whose frame is at {@code frame} sits. */
    private static int at(int frame) {
        return frame + 1;
    }

    static CompanionMenu client(int id, Inventory inventory, RegistryFriendlyByteBuf buf) {
        return new CompanionMenu(id, inventory, inventory.player.level().getEntity(buf.readVarInt()) instanceof CompanionEntity c ? c : null);
    }

    public @Nullable CompanionEntity companion() {
        return companion;
    }

    /** Equipment may be recovered from an incapacitated companion. No change to treatment or duty. */
    public static boolean accessible(Player player, CompanionEntity her) {
        if (her == null || her.isRemoved() || !her.isAlive() || her.keepsShop() || her.candidate()
                || !player.isAlive() || player.isSpectator() || player.level() != her.level()
                || player.distanceToSqr(her) >= 64) return false;
        if (her instanceof dev.apoc.companion.rescue.Fallen fallen) return fallen.accessibleBy(player);
        java.util.UUID owner = her.getOwnerUUID();
        return owner == null ? !her.downed() && !her.limp() : owner.equals(player.getUUID());
    }

    @Override
    public boolean stillValid(Player player) {
        return accessible(player, companion);
    }

    /** The menu button that puts {@code outfit} on her. */
    public static int outfitButton(Outfit outfit) {
        return CHANGE_OUTFIT + outfit.ordinal();
    }

    /** Her look (the outfit) is her owner's to choose: only he has her screen ({@link #stillValid}). */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        int outfit = id - CHANGE_OUTFIT;
        if (outfit < 0 || outfit >= Outfit.values().length || companion == null || !stillValid(player)) return false;
        if (companion instanceof dev.apoc.companion.rescue.Fallen || companion.limp() || companion.downed()
                || !dev.apoc.companion.hub.Duty.canAct(companion)) return false;
        Outfit chosen = Outfit.values()[outfit];
        if (!player.level().isClientSide() && !companion.persona().outfits().contains(chosen)) return false;
        chosen.putOn(companion);
        return true;
    }

    /**
     * Shift-click: from her (what she wears, holds or carries) into the player's inventory; from his, onto her where it
     * goes ({@link #toHer}), else between his inventory and his hotbar. Her backpack itself, full, goes nowhere but on
     * someone or the ground, as apoc-gear has it.
     */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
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

    /**
     * Puts {@code stack} on her where it goes: armour and gear where their place is free; a gun into her empty hand; the
     * rest into what she carries, her rig first, then her backpack; what is left, into her empty hand (her off hand only by
     * hand). Whether any of it moved.
     */
    private boolean toHer(ItemStack stack) {
        for (int i = 0; i < RIG; i++) {
            if (i == 4 || i == 5) continue;
            Slot s = slots.get(i);
            if (!s.hasItem() && s.mayPlace(stack) && moveItemStackTo(stack, i, i + 1, false)) return true;
        }
        Slot hand = slots.get(4);
        if (Weapons.of(stack) != WeaponClass.NONE && !hand.hasItem() && moveItemStackTo(stack, 4, 5, false)) return true;
        boolean moved = moveItemStackTo(stack, RIG, PACK, false);
        if (!stack.isEmpty()) moved |= moveItemStackTo(stack, PACK, HER, false);
        if (!stack.isEmpty() && !hand.hasItem()) moved |= moveItemStackTo(stack, 4, 5, false);
        return moved;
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

        /** Her player putting something in her hands, or taking it: the gun in her main hand is her primary from then on (副武器). */
        @Override
        public void setItem(int slot, ItemStack stack) {
            companion.setItemSlot(WORN[slot], stack);
            if (WORN[slot].getType() == EquipmentSlot.Type.HAND) companion.body().holster().forget();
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
