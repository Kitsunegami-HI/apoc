package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.Collections;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.EmptyItemHandler;

/**
 * What someone wears in apoc-gear's slots beside vanilla's (eyes, face, chest rig, backpack) and what the rig and the
 * backpack hold. apoc-raid reads it for its rules about what a player has (intel, the corpse, difficulty, masks in the
 * ash). Provided by apoc-gear; without it nobody wears anything there. On the server. Lib 1.18.0.
 */
public interface GearQuery {
    /** The worn slots, in this order: eyes, face, rig, backpack. */
    int EYES = 0, FACE = 1, RIG = 2, BACKPACK = 3, SLOTS = 4;

    /** What {@code wearer} has in each worn slot, {@link #SLOTS} stacks (empty for nothing). */
    List<ItemStack> worn(LivingEntity wearer);

    /**
     * What the rig and the backpack worn hold, as one item handler over them as they are now, live: what is changed
     * through it, or on the stacks it gives, stays. Ask again after anything is put on or taken off.
     */
    IItemHandlerModifiable carried(LivingEntity wearer);

    /** Takes off everything worn in those slots, as death does, and returns it: {@link #SLOTS} stacks, empty for nothing. */
    List<ItemStack> takeOff(LivingEntity wearer);

    /** Puts {@code stack} on in worn slot {@code slot} if it is worn there, the slot is free and nothing covers it; returns what was not. */
    ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack);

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
