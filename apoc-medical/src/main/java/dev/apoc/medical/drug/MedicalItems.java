package dev.apoc.medical.drug;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.miasma.MiasmaMeterItem;
import dev.apoc.medical.miasma.PurifyingLampBlock;
import dev.apoc.medical.miasma.PurifyingLampBlockEntity;
import dev.apoc.medical.miasma.PurifyingLampItem;
import dev.apoc.medical.radiation.GeigerCounterItem;
import dev.apoc.medical.radiation.HazmatItem;
import dev.apoc.medical.scan.ScannerItem;
import dev.apoc.medical.temperature.ThermometerItem;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * apoc-medical's items and blocks: the drugs (design: 医疗 药品与用药, the drug table), each a
 * {@link DrugItem} whose drug data says what it does, so a pack can retune any of them without code;
 * the surgery bed and the folding one carried into a raid; and the health scanner.
 */
public final class MedicalItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocMedical.MODID);

    public static final DeferredItem<DrugItem> BANDAGE = drug("bandage", 16);
    public static final DeferredItem<DrugItem> HERBAL_DRESSING = drug("herbal_dressing", 16);
    public static final DeferredItem<DrugItem> HERBAL_TEA = drug("herbal_tea", 8);
    public static final DeferredItem<DrugItem> TOURNIQUET = drug("tourniquet", 8);
    public static final DeferredItem<DrugItem> HEMOSTATIC_DRESSING = drug("hemostatic_dressing", 16);
    /** Four uses, faster than the dressing, potent tier. */
    public static final DeferredItem<DrugItem> HEMOSTATIC_GEL = ITEMS.registerItem("hemostatic_gel", DrugItem::new, new Item.Properties().durability(4));
    public static final DeferredItem<DrugItem> SPLINT = drug("splint", 8);
    public static final DeferredItem<DrugItem> WOODEN_SPLINT = drug("wooden_splint", 1);
    public static final DeferredItem<DrugItem> BURN_DRESSING = drug("burn_dressing", 16);
    /** First-aid kits across tiers. */
    public static final DeferredItem<DrugItem> CIVILIAN_KIT = ITEMS.registerItem("civilian_kit", DrugItem::new, new Item.Properties().durability(2));
    public static final DeferredItem<DrugItem> TACTICAL_KIT = ITEMS.registerItem("tactical_kit", DrugItem::new, new Item.Properties().durability(4));
    /** Has uses (four), rather than going in one. */
    public static final DeferredItem<DrugItem> FIELD_KIT = ITEMS.registerItem("field_kit", DrugItem::new, new Item.Properties().durability(4));
    public static final DeferredItem<DrugItem> MEDIC_BAG = ITEMS.registerItem("medic_bag", DrugItem::new, new Item.Properties().durability(10));
    public static final DeferredItem<DrugItem> FIRST_AID_CASE = ITEMS.registerItem("first_aid_case", DrugItem::new, new Item.Properties().durability(8));
    public static final DeferredItem<DrugItem> PAINKILLER = drug("painkiller", 16);
    public static final DeferredItem<DrugItem> ADRENALINE = drug("adrenaline", 4);
    public static final DeferredItem<DrugItem> STRONG_PAINKILLER = drug("strong_painkiller", 4);
    public static final DeferredItem<DrugItem> STIMULANT = drug("stimulant", 4);
    public static final DeferredItem<DrugItem> SEDATIVE = drug("sedative", 16);
    public static final DeferredItem<DrugItem> ANTIDOTE = drug("antidote", 8);
    public static final DeferredItem<DrugItem> DETOX_COURSE = drug("detox_course", 8);
    public static final DeferredItem<DrugItem> HEALING_MIXTURE = drug("healing_mixture", 8);
    public static final DeferredItem<DrugItem> BLEEDING_LOCK = drug("bleeding_lock", 4);
    public static final DeferredItem<DrugItem> LIFELINE = drug("lifeline", 4);
    /** Surgery kits: makeshift (1 use, slow), standard (4 uses), trauma (10 uses, fast). */
    public static final DeferredItem<DrugItem> SUTURE_KIT = drug("suture_kit", 1);
    public static final DeferredItem<DrugItem> SURGERY_KIT = ITEMS.registerItem("surgery_kit", DrugItem::new, new Item.Properties().durability(4));
    public static final DeferredItem<DrugItem> TRAUMA_KIT = ITEMS.registerItem("trauma_kit", DrugItem::new, new Item.Properties().durability(10));

    /** Sears the stump of a limb that came off shut; used again and again. */
    public static final DeferredItem<DrugItem> CAUTERY_IRON = ITEMS.registerItem("cautery_iron", DrugItem::new, new Item.Properties().durability(8));

    /** In the place of an arm or a leg that came off, either side; fitted on a surgery bed ({@link Surgery}). */
    public static final DeferredItem<DrugItem> MECHANICAL_ARM = drug("mechanical_arm", 1);
    public static final DeferredItem<DrugItem> MECHANICAL_LEG = drug("mechanical_leg", 1);

    public static final DeferredItem<DrugItem> COLD_MEDICINE = drug("cold_medicine", 16);
    public static final DeferredItem<DrugItem> STOMACH_MEDICINE = drug("stomach_medicine", 16);

    /** Against radiation: before, field kit, after, and IV on a surgery bed. */
    public static final DeferredItem<DrugItem> IODINE = drug("iodine_tablets", 16);
    public static final DeferredItem<DrugItem> RAD_KIT = ITEMS.registerItem("rad_kit", DrugItem::new, new Item.Properties().durability(2));
    public static final DeferredItem<DrugItem> RADIATION_MEDICINE = drug("radiation_medicine", 8);
    public static final DeferredItem<DrugItem> CHELATING_INJECTOR = drug("chelating_injector", 4);
    public static final DeferredItem<DrugItem> IV_BAG = drug("iv_bag", 4);
    /** Takes miasma breathed in out again. */
    public static final DeferredItem<DrugItem> MIASMA_MEDICINE = drug("miasma_medicine", 8);

    /** Against the infection (#187), each by its drug data's effect. They pass for used whether there was one or not. */
    public static final DeferredItem<DrugItem> DISINFECTANT = drug("disinfectant", 16);
    public static final DeferredItem<DrugItem> ANTIBIOTICS = drug("antibiotics", 16);
    public static final DeferredItem<DrugItem> INHIBITOR = drug("inhibitor", 8);
    public static final DeferredItem<DrugItem> PURIFYING_CORE = drug("purifying_core", 1);
    public static final DeferredItem<DrugItem> WARDING_CHARM = drug("warding_charm", 1);

    public static final List<DeferredItem<DrugItem>> ALL = List.of(BANDAGE, HERBAL_DRESSING, HERBAL_TEA, TOURNIQUET, HEMOSTATIC_DRESSING,
            HEMOSTATIC_GEL, SPLINT, WOODEN_SPLINT, BURN_DRESSING, CIVILIAN_KIT, TACTICAL_KIT, FIELD_KIT, MEDIC_BAG, FIRST_AID_CASE,
            PAINKILLER, ADRENALINE, STRONG_PAINKILLER, STIMULANT, SEDATIVE, ANTIDOTE, DETOX_COURSE, HEALING_MIXTURE, BLEEDING_LOCK, LIFELINE,
            SUTURE_KIT, SURGERY_KIT, TRAUMA_KIT, CAUTERY_IRON, MECHANICAL_ARM, MECHANICAL_LEG, COLD_MEDICINE, STOMACH_MEDICINE, IODINE, RAD_KIT,
            RADIATION_MEDICINE, CHELATING_INJECTOR, IV_BAG, MIASMA_MEDICINE, DISINFECTANT, ANTIBIOTICS, INHIBITOR, PURIFYING_CORE, WARDING_CHARM);

    /** The hazmat suit, head to foot. */
    public static final List<DeferredItem<HazmatItem>> HAZMAT = List.of(hazmat(ArmorItem.Type.HELMET), hazmat(ArmorItem.Type.CHESTPLATE),
            hazmat(ArmorItem.Type.LEGGINGS), hazmat(ArmorItem.Type.BOOTS));

    public static final DeferredItem<ScannerItem> HEALTH_SCANNER = ITEMS.registerItem("health_scanner", ScannerItem::new, new Item.Properties().stacksTo(1));
    /** Tells the core temperature, and how warm it feels. */
    public static final DeferredItem<ThermometerItem> THERMOMETER = ITEMS.registerItem("thermometer", ThermometerItem::new, new Item.Properties().stacksTo(1));
    /** Tells how foul the air is, and the dose of miasma breathed. */
    public static final DeferredItem<MiasmaMeterItem> MIASMA_METER = ITEMS.registerItem("miasma_meter", MiasmaMeterItem::new, new Item.Properties().stacksTo(1));
    /** Switched on, clicks where there is radiation, wherever on somebody it is. */
    public static final DeferredItem<GeigerCounterItem> GEIGER_COUNTER = ITEMS.registerItem("geiger_counter", GeigerCounterItem::new, new Item.Properties().stacksTo(1));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocMedical.MODID);
    /** Surgery on whoever uses it ({@link Surgery}). Placeholder looks. */
    public static final DeferredBlock<SurgeryBedBlock> SURGERY_BED = BLOCKS.registerBlock("surgery_bed", SurgeryBedBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.5f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion()
                    .pushReaction(PushReaction.DESTROY));
    public static final DeferredItem<BlockItem> SURGERY_BED_ITEM = ITEMS.registerSimpleBlockItem(SURGERY_BED);
    /**
     * The surgery bed one carries (decision 69): placed, lain on and operated on the same, and quick to take up again by
     * hand, dropping itself. One to a slot.
     */
    public static final DeferredBlock<SurgeryBedBlock> FOLDING_SURGERY_BED = BLOCKS.registerBlock("folding_surgery_bed", SurgeryBedBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(0.8f).sound(SoundType.WOOL).noOcclusion()
                    .pushReaction(PushReaction.DESTROY));
    public static final DeferredItem<BlockItem> FOLDING_SURGERY_BED_ITEM = ITEMS.registerItem("folding_surgery_bed",
            properties -> new BlockItem(FOLDING_SURGERY_BED.get(), properties), new Item.Properties().stacksTo(1));

    /** The purifying lamp ({@link PurifyingLampBlock}): its durability is what it has left to burn. */
    public static final DeferredBlock<PurifyingLampBlock> PURIFYING_LAMP = BLOCKS.registerBlock("purifying_lamp", PurifyingLampBlock::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(0.8f).sound(SoundType.LANTERN).noOcclusion().pushReaction(PushReaction.DESTROY)
                    .lightLevel(state -> state.getValue(PurifyingLampBlock.LIT) ? 12 : 0));
    public static final DeferredItem<BlockItem> PURIFYING_LAMP_ITEM = ITEMS.registerItem("purifying_lamp",
            properties -> new PurifyingLampItem(PURIFYING_LAMP.get(), properties), new Item.Properties().durability(PurifyingLampBlock.FULL).setNoRepair());
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocMedical.MODID);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PurifyingLampBlockEntity>> PURIFYING_LAMP_ENTITY = BLOCK_ENTITIES.register("purifying_lamp",
            () -> BlockEntityType.Builder.of(PurifyingLampBlockEntity::new, PURIFYING_LAMP.get()).build(null));

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocMedical.MODID);
    public static final DeferredHolder<EntityType<?>, EntityType<SurgeryBedSeat>> SURGERY_BED_SEAT = ENTITIES.register("surgery_bed_seat",
            () -> EntityType.Builder.<SurgeryBedSeat>of(SurgeryBedSeat::new, MobCategory.MISC).sized(0.1f, 0.1f).noSummon().fireImmune()
                    .clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).build("surgery_bed_seat"));

    private MedicalItems() {}

    private static DeferredItem<DrugItem> drug(String name, int stack) {
        return ITEMS.registerItem(name, DrugItem::new, new Item.Properties().stacksTo(stack));
    }

    private static DeferredItem<HazmatItem> hazmat(ArmorItem.Type type) {
        return ITEMS.registerItem("hazmat_" + type.getName(), properties -> new HazmatItem(type, properties));
    }

    public static void register(IEventBus modBus) {
        HazmatItem.register(modBus);
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(MedicalItems::creativeTab);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) ALL.forEach(event::accept);
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(HEALTH_SCANNER);
            event.accept(THERMOMETER);
            event.accept(MIASMA_METER);
            event.accept(GEIGER_COUNTER);
        }
        if (event.getTabKey() == CreativeModeTabs.COMBAT) HAZMAT.forEach(event::accept);
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
            event.accept(SURGERY_BED_ITEM);
            event.accept(FOLDING_SURGERY_BED_ITEM);
            event.accept(PURIFYING_LAMP_ITEM);
        }
    }
}
