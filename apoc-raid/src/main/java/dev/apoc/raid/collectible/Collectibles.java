package dev.apoc.raid.collectible;

import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * All 22 placeable and playable collectibles (5 Epic, 11 Legendary, 6 Mythic Red including the BTX PRO 9000 BLACKOUT).
 */
public final class Collectibles {
    public static final ResourceLocation PLAY_ACTION = ApocRaid.id("collectible_play");
    public static final ResourceLocation PLACE_ACTION = ApocRaid.id("collectible_place");

    public record Entry(CollectibleSpec spec, DeferredBlock<CollectibleBlock> block, DeferredItem<CollectibleItem> item) {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocRaid.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    public static final List<Entry> ALL = new ArrayList<>();

    // Purple / EPIC (5)
    public static final Entry CHROME_LIGHTER = add(new CollectibleSpec("chrome_lighter", Rarity.EPIC, CollectibleSpec.FLAT, true, 0, 6, 8f, CollectibleSpec.lighter(8f)));
    public static final Entry BRASS_SPINNER = add(new CollectibleSpec("brass_spinner", Rarity.EPIC, CollectibleSpec.FLAT, false, 0, 8, 6f, CollectibleSpec.spinner(6f)));
    public static final Entry WINDUP_FROG = add(new CollectibleSpec("windup_frog", Rarity.EPIC, CollectibleSpec.FLAT, false, 0, 12, 12f, CollectibleSpec.windupFrog(12f)));
    public static final Entry IVORY_DICE = add(new CollectibleSpec("ivory_dice", Rarity.EPIC, CollectibleSpec.FLAT, false, 0, 10, 6f, CollectibleSpec.ivoryDice(6f)));
    public static final Entry STORM_GLASS = add(new CollectibleSpec("storm_glass", Rarity.EPIC, CollectibleSpec.MEDIUM, false, 40, 10, 0f, CollectibleSpec.stormGlass()));

    // Gold / LEGENDARY (11)
    public static final Entry GOLDEN_POCKET_WATCH = add(new CollectibleSpec("golden_pocket_watch", Rarity.EPIC, CollectibleSpec.FLAT, true, 0, 8, 6f, CollectibleSpec.pocketWatch(6f)));
    public static final Entry ARCANE_PUZZLE_CUBE = add(new CollectibleSpec("arcane_puzzle_cube", Rarity.EPIC, CollectibleSpec.MEDIUM, false, 20, 6, 8f, CollectibleSpec.puzzleCube(8f)));
    public static final Entry TOY_REVOLVER = add(new CollectibleSpec("toy_revolver", Rarity.EPIC, CollectibleSpec.MEDIUM, false, 0, 12, 24f, CollectibleSpec.toyRevolver(6f, 24f)));
    public static final Entry VELVET_MUSIC_BOX = add(new CollectibleSpec("velvet_music_box", Rarity.EPIC, CollectibleSpec.MEDIUM, false, 50, 20, 18f, CollectibleSpec.musicBox(18f)));
    public static final Entry VINTAGE_RADIO = add(new CollectibleSpec("vintage_radio", Rarity.EPIC, CollectibleSpec.MEDIUM, false, 40, 16, 14f, CollectibleSpec.vintageRadio(14f)));
    public static final Entry GOLD_COMMEMORATIVE_COIN = add(new CollectibleSpec("gold_commemorative_coin", Rarity.EPIC, CollectibleSpec.FLAT, false, 0, 10, 6f, CollectibleSpec.goldCoin(6f)));
    public static final Entry DIVINATION_ORB = add(new CollectibleSpec("divination_orb", Rarity.EPIC, CollectibleSpec.MEDIUM, false, 30, 12, 0f, CollectibleSpec.divinationOrb()));
    public static final Entry GILDED_ROOSTER = add(new CollectibleSpec("gilded_rooster", Rarity.EPIC, CollectibleSpec.TALL, false, 0, 12, 10f, CollectibleSpec.gildedRooster(10f)));
    public static final Entry SILVER_SAMOVAR = add(new CollectibleSpec("silver_samovar", Rarity.EPIC, CollectibleSpec.TALL, false, 0, 12, 6f, CollectibleSpec.silverSamovar(6f)));
    public static final Entry ARK_SNOWGLOBE = add(new CollectibleSpec("ark_snowglobe", Rarity.EPIC, CollectibleSpec.MEDIUM, false, 0, 12, 0f, CollectibleSpec.arkSnowglobe()));
    public static final Entry BRASS_ASTROLABE = add(new CollectibleSpec("brass_astrolabe", Rarity.EPIC, CollectibleSpec.TALL, false, 0, 12, 8f, CollectibleSpec.brassAstrolabe(8f)));

    // Red / MYTHIC (6)
    public static final Entry BTX_PRO_9000 = add(new CollectibleSpec("btx_pro_9000", Rarity.EPIC, CollectibleSpec.GPU, false, 60, 16, 8f, CollectibleSpec.gpuSpool(8f)));
    public static final Entry GOLDEN_PHONOGRAPH = add(new CollectibleSpec("golden_phonograph", Rarity.EPIC, CollectibleSpec.TALL, false, 60, 20, 20f, CollectibleSpec.goldenPhonograph(20f)));
    public static final Entry GOLDEN_LION_STATUE = add(new CollectibleSpec("golden_lion_statue", Rarity.EPIC, CollectibleSpec.TALL, false, 40, 12, 8f, CollectibleSpec.goldenLion(8f)));
    public static final Entry ARCANE_ORRERY = add(new CollectibleSpec("arcane_orrery", Rarity.EPIC, CollectibleSpec.TALL, false, 50, 14, 10f, CollectibleSpec.arcaneOrrery(10f)));
    public static final Entry JEWELED_MUSIC_EGG = add(new CollectibleSpec("jeweled_music_egg", Rarity.EPIC, CollectibleSpec.MEDIUM, false, 60, 20, 16f, CollectibleSpec.jeweledEgg(16f)));
    public static final Entry AMBER_RELIQUARY = add(new CollectibleSpec("amber_reliquary", Rarity.EPIC, CollectibleSpec.TALL, false, 50, 12, 0f, CollectibleSpec.amberReliquary()));

    private Collectibles() {}

    private static Entry add(CollectibleSpec spec) {
        DeferredBlock<CollectibleBlock> block = BLOCKS.register(spec.id(), () -> new CollectibleBlock(spec));
        DeferredItem<CollectibleItem> item = ITEMS.register(spec.id(),
                () -> new CollectibleItem(block.get(), new Item.Properties().rarity(spec.rarity()).stacksTo(1)));
        Entry entry = new Entry(spec, block, item);
        ALL.add(entry);
        return entry;
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(Collectibles::addToCreativeTab);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS || event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            ALL.forEach(entry -> event.accept(entry.item().get()));
        }
    }
}
