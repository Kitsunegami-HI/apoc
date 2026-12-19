package dev.apoc.raid.loot;

import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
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
 * Military goods (decided item 55): found in the ruins, to sell or to make attachments for guns of. What they are worth is
 * apoc-trade's to know, from {@code data/apoc_raid/apoc_trade/value/goods.json}.
 */
public final class MilitaryGoods {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final FoodProperties RATION_CAN_FOOD = new FoodProperties.Builder().nutrition(6).saturationModifier(0.6f).build();
    /** From the cheapest up. */
    public static final List<DeferredItem<Item>> ALL = new ArrayList<>();

    static {
        goods(Rarity.COMMON, "scrap_wiring", "screw_tin", "ration_can", "dry_batteries", "gun_oil", "dog_tags");
        goods(Rarity.UNCOMMON, "electronic_parts", "gas_filter", "radio_parts", "ballistic_fabric", "surgical_set", "field_phone", "military_powder");
        goods(Rarity.RARE, "optical_lens", "tool_set", "circuit_board", "plastic_explosive", "encrypted_drive", "night_vision_tube",
                "mercury_fulminate", "white_phosphorus", "tungsten_core");
        goods(Rarity.EPIC, "guidance_chip", "mana_crystal", "radar_module", "sealed_dossier", "reactor_core", "pathogen_sample");
    }

    private MilitaryGoods() {}

    private static void goods(Rarity rarity, String... names) {
        for (String name : names) {
            Item.Properties props = new Item.Properties().rarity(rarity);
            if ("ration_can".equals(name)) props.food(RATION_CAN_FOOD);
            ALL.add(ITEMS.registerItem(name, properties -> new Item(properties) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                    tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
                }
            }, props));
        }
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(MilitaryGoods::addToCreativeTab);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) ALL.forEach(item -> event.accept(item.get()));
    }
}
