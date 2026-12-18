package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.compat.tacz.TaczGuns;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * What a companion is armed and supplied with, for the integrated screen: the kind of gun she holds, the rounds in it and
 * among what she carries for it, and the medicine she carries ({@link #MEDICINE}). Loose rounds and TaCZ's ammunition
 * boxes are counted; magazines (apoc-guns') are not.
 */
public final class Arms {
    /**
     * What she counts as medicine: {@code #apoc_companion:medicine}, which takes apoc-medical's
     * {@code #apoc_medical:medical_supplies} when it is there.
     */
    public static final TagKey<Item> MEDICINE = TagKey.create(Registries.ITEM, ApocCompanion.id("medicine"));
    private static final boolean TACZ = ModList.get() != null && ModList.get().isLoaded("tacz");

    private Arms() {}

    /** The kind of gun {@code held} is, TaCZ's types and {@code crossbow}; "" for none. */
    public static String gunClass(ItemStack held) {
        if (held.isEmpty()) return "";
        if (TACZ) {
            try {
                String type = TaczGuns.type(held);
                if (type != null) return type;
            } catch (LinkageError e) {
                return "";
            }
        }
        return held.getItem() instanceof CrossbowItem ? "crossbow" : "";
    }

    /** Rounds in the gun in her hand; -1 for none she has. */
    public static int loaded(CompanionEntity her) {
        ItemStack gun = her.getMainHandItem();
        if (TACZ) {
            try {
                int rounds = TaczGuns.loaded(gun);
                if (rounds >= 0) return rounds;
            } catch (LinkageError e) {
                return -1;
            }
        }
        return gun.getItem() instanceof CrossbowItem ? CrossbowItem.isCharged(gun) ? 1 : 0 : -1;
    }

    /** Rounds for the gun in her hand among what she carries; -1 for no gun. */
    public static int carried(CompanionEntity her) {
        ItemStack gun = her.getMainHandItem();
        IItemHandler carried = Carried.of(her);
        if (TACZ) {
            try {
                if (TaczGuns.type(gun) != null) return TaczGuns.carried(gun, carried);
            } catch (LinkageError e) {
                return -1;
            }
        }
        return gun.getItem() instanceof CrossbowItem ? Carried.count(her, new ItemStack(Items.ARROW)) : -1;
    }

    /** How many medical supplies she carries. */
    public static int medicine(CompanionEntity her) {
        IItemHandler carried = Carried.of(her);
        int n = 0;
        for (int i = 0; i < carried.getSlots(); i++) {
            ItemStack s = carried.getStackInSlot(i);
            if (s.is(MEDICINE)) n += s.getCount();
        }
        return n;
    }
}
