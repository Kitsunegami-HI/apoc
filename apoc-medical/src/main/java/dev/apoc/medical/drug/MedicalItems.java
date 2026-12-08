package dev.apoc.medical.drug;

import dev.apoc.medical.ApocMedical;
import java.util.List;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * apoc-medical's items: the M1 drugs (design: 医疗 药品与用药, the drug table's M1 rows). Each is a {@link DrugItem}; what
 * it does is its drug data, so a pack can retune any of them without code. Placeholder textures.
 */
public final class MedicalItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocMedical.MODID);

    public static final DeferredItem<DrugItem> BANDAGE = drug("bandage", 16);
    public static final DeferredItem<DrugItem> HERBAL_DRESSING = drug("herbal_dressing", 16);
    public static final DeferredItem<DrugItem> HERBAL_TEA = drug("herbal_tea", 8);
    public static final DeferredItem<DrugItem> TOURNIQUET = drug("tourniquet", 8);
    public static final DeferredItem<DrugItem> HEMOSTATIC_DRESSING = drug("hemostatic_dressing", 16);
    public static final DeferredItem<DrugItem> SPLINT = drug("splint", 8);
    public static final DeferredItem<DrugItem> BURN_DRESSING = drug("burn_dressing", 16);
    /** Has uses (four), rather than going in one. */
    public static final DeferredItem<DrugItem> FIELD_KIT = ITEMS.registerItem("field_kit", DrugItem::new, new Item.Properties().durability(4));
    public static final DeferredItem<DrugItem> PAINKILLER = drug("painkiller", 16);

    public static final List<DeferredItem<DrugItem>> ALL = List.of(BANDAGE, HERBAL_DRESSING, HERBAL_TEA, TOURNIQUET, HEMOSTATIC_DRESSING,
            SPLINT, BURN_DRESSING, FIELD_KIT, PAINKILLER);

    private MedicalItems() {}

    private static DeferredItem<DrugItem> drug(String name, int stack) {
        return ITEMS.registerItem(name, DrugItem::new, new Item.Properties().stacksTo(stack));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(MedicalItems::creativeTab);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) ALL.forEach(event::accept);
    }
}
