package dev.apoc.raid.loot;

import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Expanded scavenging materials across five themed sorts (household, mechanical, electronics, medical goods and arcane
 * remnants): complements {@link MilitaryGoods} without altering its list or order.
 */
public final class LootMaterials {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    public static final List<DeferredItem<Item>> ALL = new ArrayList<>();

    static {
        // Household (10)
        materials(Rarity.COMMON, "nail_box", "duct_tape", "lighter_fluid", "super_glue", "bleach_bottle");
        materials(Rarity.UNCOMMON, "sewing_kit", "silicone_tube", "brass_valve", "gas_canister");
        materials(Rarity.RARE, "water_filter");

        // Mechanical (9)
        materials(Rarity.COMMON, "spark_plug", "drive_belt");
        materials(Rarity.UNCOMMON, "pipe_wrench", "hydraulic_oil", "copper_coil");
        materials(Rarity.RARE, "bearing_set", "pressure_gauge", "brushless_motor");
        materials(Rarity.EPIC, "gyroscope");

        // Electronics (9)
        materials(Rarity.UNCOMMON, "thermal_paste", "server_psu", "fiber_cable");
        materials(Rarity.RARE, "ssd_drive", "servo_motor");
        materials(Rarity.EPIC, "computing_card", "rugged_tablet", "laser_rangefinder", "flight_recorder");

        // Medical goods (6)
        materials(Rarity.COMMON, "syringe_pack", "medical_alcohol");
        materials(Rarity.UNCOMMON, "saline_bag", "latex_tubing");
        materials(Rarity.RARE, "blood_cooler");
        materials(Rarity.EPIC, "defib_module");

        // Arcane remnants (8)
        materials(Rarity.UNCOMMON, "mana_shards", "silver_ink", "blank_parchment");
        materials(Rarity.RARE, "etched_conduit", "sealed_mercury", "cracked_prism");
        materials(Rarity.EPIC, "arcane_capacitor", "dormant_core");
    }

    private LootMaterials() {}

    private static void materials(Rarity rarity, String... names) {
        for (String name : names) {
            ALL.add(ITEMS.registerItem(name, properties -> new Item(properties) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
                }
            }, new Item.Properties().rarity(rarity)));
        }
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(LootMaterials::addToCreativeTab);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) ALL.forEach(item -> event.accept(item.get()));
    }
}
