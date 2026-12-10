package dev.apoc.medical.drug;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.scan.ScannerItem;
import java.util.List;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * apoc-medical's items and blocks: the drugs (design: 医疗 药品与用药, the drug table), each a
 * {@link DrugItem} whose drug data says what it does, so a pack can retune any of them without code; and, as M1
 * placeholders (decision 30), a surgery kit and a surgery bed for the lethal wound; and the health scanner. Placeholder
 * textures.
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
    /** Placeholder for M1 (decision 30): stops the lethal wound draining. Fractures and the rest come with surgery in M2. */
    public static final DeferredItem<DrugItem> SURGERY_KIT = drug("surgery_kit", 4);

    /** Against the infection (#187), each by its drug data's effect. They pass for used whether there was one or not. */
    public static final DeferredItem<DrugItem> DISINFECTANT = drug("disinfectant", 16);
    public static final DeferredItem<DrugItem> ANTIBIOTICS = drug("antibiotics", 16);
    public static final DeferredItem<DrugItem> INHIBITOR = drug("inhibitor", 8);
    public static final DeferredItem<DrugItem> PURIFYING_CORE = drug("purifying_core", 1);
    public static final DeferredItem<DrugItem> WARDING_CHARM = drug("warding_charm", 1);

    public static final List<DeferredItem<DrugItem>> ALL = List.of(BANDAGE, HERBAL_DRESSING, HERBAL_TEA, TOURNIQUET, HEMOSTATIC_DRESSING,
            SPLINT, BURN_DRESSING, FIELD_KIT, PAINKILLER, SURGERY_KIT, DISINFECTANT, ANTIBIOTICS, INHIBITOR, PURIFYING_CORE, WARDING_CHARM);

    public static final DeferredItem<ScannerItem> HEALTH_SCANNER = ITEMS.registerItem("health_scanner", ScannerItem::new, new Item.Properties().stacksTo(1));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocMedical.MODID);
    /** Placeholder for M1 (decision 30): ends the lethal wound of whoever uses it. */
    public static final DeferredBlock<SurgeryBedBlock> SURGERY_BED = BLOCKS.registerBlock("surgery_bed", SurgeryBedBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.5f).sound(SoundType.METAL).requiresCorrectToolForDrops());
    public static final DeferredItem<BlockItem> SURGERY_BED_ITEM = ITEMS.registerSimpleBlockItem(SURGERY_BED);

    private MedicalItems() {}

    private static DeferredItem<DrugItem> drug(String name, int stack) {
        return ITEMS.registerItem(name, DrugItem::new, new Item.Properties().stacksTo(stack));
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(MedicalItems::creativeTab);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) ALL.forEach(event::accept);
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(HEALTH_SCANNER);
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(SURGERY_BED_ITEM);
    }
}
