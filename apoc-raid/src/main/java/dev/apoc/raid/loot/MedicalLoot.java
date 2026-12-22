package dev.apoc.raid.loot;

import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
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
 * What a hospital and a nest are searched for: instruments, and specimens of the infected. Trade goods, all of them; the
 * dearest three stand on a table and are in {@link dev.apoc.raid.collectible.MedicalCollectibles}.
 */
public final class MedicalLoot {
    /** The sort of the specimens ({@link LootPool#sort}): a nest's core holds it, and a budget buys it alone ({@link LootByValue#roll}). */
    public static final String BIOLOGICAL_SORT = "biological";

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    /** Specimens, cheapest first. The {@code pathogen_sample} of {@link MilitaryGoods} belongs with them. */
    public static final List<DeferredItem<Item>> BIOLOGICAL = new ArrayList<>();
    /** Instruments and supplies, cheapest first. */
    public static final List<DeferredItem<Item>> MEDICAL = new ArrayList<>();

    static {
        add(BIOLOGICAL, Rarity.COMMON, "contaminated_swab", "tissue_slide_box");
        add(BIOLOGICAL, Rarity.UNCOMMON, "infected_serum", "vein_culture_dish");
        add(BIOLOGICAL, Rarity.RARE, "gland_fluid_ampoule", "mutant_nerve_cord");
        add(BIOLOGICAL, Rarity.EPIC, "nest_stem_cells", "strain_cryotube", "patient_zero_csf");

        add(MEDICAL, Rarity.COMMON, "infusion_set", "glass_thermometers");
        add(MEDICAL, Rarity.UNCOMMON, "pulse_oximeter", "blood_pressure_monitor");
        add(MEDICAL, Rarity.RARE, "ophthalmoscope_set", "portable_centrifuge");
        add(MEDICAL, Rarity.EPIC, "infusion_pump", "portable_ultrasound", "portable_ventilator", "vein_finder");
    }

    /** Used up on a nest's living core, one a draw. */
    public static final DeferredItem<Item> SAMPLING_NEEDLE = item("sampling_needle", new Item.Properties().rarity(Rarity.UNCOMMON).stacksTo(16));
    /** What the needle draws. No container holds it. */
    public static final DeferredItem<Item> LIVING_SAMPLE = item("living_sample", new Item.Properties().rarity(Rarity.EPIC));

    private MedicalLoot() {}

    private static void add(List<DeferredItem<Item>> to, Rarity rarity, String... names) {
        for (String name : names) to.add(item(name, new Item.Properties().rarity(rarity)));
    }

    private static DeferredItem<Item> item(String name, Item.Properties of) {
        return ITEMS.registerItem(name, properties -> new Item(properties) {
            @Override
            public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
                tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
            }
        }, of);
    }

    /** Every item of this class. */
    public static Stream<DeferredItem<Item>> all() {
        return Stream.of(BIOLOGICAL, MEDICAL, List.of(SAMPLING_NEEDLE, LIVING_SAMPLE)).flatMap(List::stream);
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(MedicalLoot::addToCreativeTab);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) all().forEach(item -> event.accept(item.get()));
    }
}
