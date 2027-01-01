package dev.apoc.companion.shop;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * What 千两 keeps shop with (design doc: the trader): a submachine gun (TaCZ's MP5; a crossbow without TaCZ) and what she
 * treats herself and others with (apoc-medical's, those there are).
 */
public final class ShopGear {
    /** Her gun, by TaCZ's id. */
    public static final String GUN = "tacz:hk_mp5a5";
    /** Her supplies: item id, how many. */
    private static final List<Object[]> SUPPLIES = List.of(
            new Object[] {"apoc_medical:bandage", 4}, new Object[] {"apoc_medical:hemostatic_dressing", 1},
            new Object[] {"apoc_medical:tourniquet", 1}, new Object[] {"apoc_medical:splint", 1},
            new Object[] {"apoc_medical:painkiller", 2}, new Object[] {"apoc_medical:field_kit", 1});

    private ShopGear() {}

    /** Whether there are guns at all: TaCZ is there. */
    public static boolean armed() {
        return BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("tacz:modern_kinetic_gun"));
    }

    public static ItemStack gun() {
        return gun(GUN);
    }

    public static ItemStack gun(String type) {
        Item tacz = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("tacz:modern_kinetic_gun")).orElse(null);
        if (tacz == null) return new ItemStack(Items.CROSSBOW);
        ItemStack gun = new ItemStack(tacz);
        CustomData.update(DataComponents.CUSTOM_DATA, gun, t -> t.putString("GunId", type));
        return gun;
    }

    public static List<ItemStack> supplies() {
        List<ItemStack> out = new ArrayList<>();
        for (Object[] s : SUPPLIES) {
            BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse((String) s[0])).ifPresent(item -> out.add(new ItemStack(item, (Integer) s[1])));
        }
        return out;
    }
}
