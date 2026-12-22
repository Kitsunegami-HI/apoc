package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.Collections;
import java.util.List;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;

/**
 * What someone wears in apoc-gear's slots beside vanilla's (eyes, face, chest rig, backpack) and what the rig and the
 * backpack hold. apoc-raid reads it for its rules about what a player has (intel, the corpse, difficulty, masks in the
 * ash), and shows the rig's and backpack's slots in its own menus ({@link #carrierSlot}). Provided by apoc-gear; without
 * it nobody wears anything there. On the server, but for {@link #carrierSlot}. Lib 1.18.0.
 */
public interface GearQuery {
    /** The worn slots, in this order: eyes, face, rig, backpack. */
    int EYES = 0, FACE = 1, RIG = 2, BACKPACK = 3, SLOTS = 4;
    /** The most slots a rig has, and a backpack. Lib 1.37.0. */
    int MAX_RIG = 12, MAX_BACKPACK = 36;

    /** What {@code wearer} has in each worn slot, {@link #SLOTS} stacks (empty for nothing). */
    List<ItemStack> worn(LivingEntity wearer);

    /**
     * Says that one of the stacks {@link #worn} gave was itself changed (a component put on it), so that whoever sees
     * {@code wearer} is sent it. Lib 1.44.0.
     */
    default void changed(LivingEntity wearer) {}

    /**
     * What the rig and the backpack worn hold, as one item handler over them as they are now, live: what is changed
     * through it, or on the stacks it gives, stays. Ask again after anything is put on or taken off.
     */
    IItemHandlerModifiable carried(LivingEntity wearer);

    /** Takes off everything worn in those slots, as death does, and returns it: {@link #SLOTS} stacks, empty for nothing. */
    List<ItemStack> takeOff(LivingEntity wearer);

    /** Puts {@code stack} on in worn slot {@code slot} if it is worn there, the slot is free and nothing covers it; returns what was not. */
    ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack);

    /**
     * A menu slot, its item at {@code x, y}, for slot {@code cell} of the rig ({@link #RIG}) or backpack ({@link #BACKPACK})
     * {@code wearer} has on, whichever that is as it is used: while none is worn there, or the one worn has fewer slots,
     * it is out of use (inactive, empty, taking nothing). What goes in or comes out goes into what is worn at once, under
     * its rules (nothing that holds things goes in). For a menu that shows a player's rig and backpack beside its own
     * slots: it has the same slots on both sides, {@link #MAX_RIG} and {@link #MAX_BACKPACK} of them; on a client they
     * show what the player was sent of their own. Without a provider it is always out of use. Lib 1.37.0.
     */
    default Slot carrierSlot(LivingEntity wearer, int carrier, int cell, int x, int y) {
        return new Slot(new SimpleContainer(0), cell, x, y) {
            @Override
            public boolean isActive() {
                return false;
            }

            @Override
            public ItemStack getItem() {
                return ItemStack.EMPTY;
            }

            @Override
            public void set(ItemStack stack) {}

            @Override
            public void setChanged() {}

            @Override
            public ItemStack remove(int amount) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public boolean mayPickup(Player player) {
                return false;
            }
        };
    }

    GearQuery ABSENT = new GearQuery() {
        @Override
        public List<ItemStack> worn(LivingEntity wearer) {
            return Collections.nCopies(SLOTS, ItemStack.EMPTY);
        }

        @Override
        public IItemHandlerModifiable carried(LivingEntity wearer) {
            return (IItemHandlerModifiable) EmptyItemHandler.INSTANCE;
        }

        @Override
        public List<ItemStack> takeOff(LivingEntity wearer) {
            return worn(wearer);
        }

        @Override
        public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
            return stack;
        }
    };
    ServiceKey<GearQuery> KEY = new ServiceKey<>(ApocLib.id("gear_query"), GearQuery.class, ABSENT);

    static GearQuery get() {
        return ApocServices.get(KEY);
    }
}
