package dev.apoc.gear;

import dev.apoc.gear.ground.GroundBackpacks;
import dev.apoc.gear.loadout.LoadoutMenu;
import dev.apoc.gear.loadout.LoadoutPackets;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GearQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * apoc-gear (working name): the inventory laid out for raids (design doc: equipment slots and the inventory screen,
 * decision 80). Eye, face, chest rig and backpack slots beside vanilla's; a rig's and a backpack's own slots; the
 * inventory above the hotbar cut down to the rows the config leaves open. Of the other apoc mods it needs none but
 * apoc-lib and apoc-ui; apoc-raid's secure box it shows through the lib.
 */
@Mod(ApocGear.MODID)
public final class ApocGear {
    public static final String MODID = "apoc_gear";

    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MODID);
    /** On a chest rig or a backpack: what kind it is and how many slots it has ({@link Carrier}). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Carrier>> CARRIER = COMPONENTS.registerComponentType("carrier",
            type -> type.persistent(Carrier.CODEC).networkSynchronized(Carrier.STREAM_CODEC));

    /** On a face or eye piece: its pattern ({@link Pattern}). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> PATTERN = COMPONENTS.registerComponentType("pattern",
            type -> type.persistent(Pattern.CODEC).networkSynchronized(Pattern.STREAM_CODEC));
    /** Body armours too thick for the usual fit (6B45, IOTV, 6B43, apoc-guns' plate carriers with deep plates) that select the {@code _heavy} fit. */
    public static final TagKey<Item> HEAVY_CHEST_ARMOR = TagKey.create(Registries.ITEM, id("heavy_chest_armor"));
    /** Extra-bulky camouflage coats and ghillie jackets that select the {@code _bulky} fit. */
    public static final TagKey<Item> BULKY_CHEST_ARMOR = TagKey.create(Registries.ITEM, id("bulky_chest_armor"));

    /** Model suffix for worn body gear over {@code chest}: bare, standard armour, heavy plate armour, or bulky coat. */
    public static String rigFit(ItemStack chest) {
        if (chest.isEmpty()) return "";
        if (chest.is(BULKY_CHEST_ARMOR)) return "_bulky";
        if (chest.is(HEAVY_CHEST_ARMOR)) return "_heavy";
        return "_over";
    }

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    /** A cheap canvas rig, four pockets. */
    public static final DeferredItem<CarrierItem> TYPE56_RIG = rig("type56_rig", 4);
    /** Woven blue bag DIY rig, four pockets. */
    public static final DeferredItem<CarrierItem> IDEA_RIG = rig("idea_rig", 4);
    /** Low-profile black elastic chest rig, four pockets. */
    public static final DeferredItem<CarrierItem> BANK_ROBBER_RIG = rig("bank_robber_rig", 4);
    /** High-visibility neon vest with glowing reflective stripes, four pockets. */
    public static final DeferredItem<CarrierItem> HIGH_VIS_VEST = rig("high_vis_vest", 4);
    /** Weathered olive four-pocket fishing vest, six pockets. */
    public static final DeferredItem<CarrierItem> SCAV_VEST = rig("scav_vest", 6);
    /** Soviet canvas infantry chest bandolier, six pockets. */
    public static final DeferredItem<CarrierItem> LIFCHIK_RIG = rig("lifchik_rig", 6);
    /** Dark navy police duty tactical vest, six pockets. */
    public static final DeferredItem<CarrierItem> POLICE_RIG = rig("police_rig", 6);
    /** A modern modular one, eight. */
    public static final DeferredItem<CarrierItem> D3CRM_RIG = rig("d3crm_rig", 8);
    /** Woodland split-front tactical vest rig, eight pockets. */
    public static final DeferredItem<CarrierItem> TARZAN_RIG = rig("tarzan_rig", 8);
    /** Reconnaissance wide-bib chest rig, eight pockets. */
    public static final DeferredItem<CarrierItem> RRV_RIG = rig("rrv_rig", 8);
    /** Digital flora assault vest with rear buttpack, ten pockets. */
    public static final DeferredItem<CarrierItem> RIG_6SH117 = rig("6sh117_rig", 10);
    /** Split-front spec-ops chest rig with side radio pouches, ten pockets. */
    public static final DeferredItem<CarrierItem> LBT1961_RIG = rig("lbt1961_rig", 10);
    /** Heavy olive H-harness warbelt rig with rear field pack, twelve pockets. */
    public static final DeferredItem<CarrierItem> SMERSH_RIG = rig("smersh_rig", 12);
    /** Heavy assault double-stack chest rig, twelve pockets. */
    public static final DeferredItem<CarrierItem> ALPHA_RIG = rig("alpha_rig", 12);
    /** Cheap Soviet drawstring canvas haversack, six slots. */
    public static final DeferredItem<CarrierItem> VESHMESHOK_PACK = backpack("veshmeshok_pack", 6);
    /** Compact single-strap tactical sling pack, six slots. */
    public static final DeferredItem<CarrierItem> SLING_PACK = backpack("sling_pack", 6);
    /** A small daypack, one row. */
    public static final DeferredItem<CarrierItem> DAYPACK = backpack("daypack", 9);
    /** Cute 3D plush teddy-bear backpack clinging to the back, nine slots. */
    public static final DeferredItem<CarrierItem> PLUSH_BEAR_PACK = backpack("plush_bear_pack", 9);
    /** Low-profile hydration assault plate pack, twelve slots. */
    public static final DeferredItem<CarrierItem> MBSS_PACK = backpack("mbss_pack", 12);
    /** Anime clear-window ita-bag lined with character badges, twelve slots. Comes in patterns. */
    public static final DeferredItem<CarrierItem> ITA_BAG = backpack("ita_bag", 12);
    /** Japanese hard-leather elementary school Randoseru backpack, fifteen slots. Comes in patterns. */
    public static final DeferredItem<CarrierItem> RANDOSERU_PACK = backpack("randoseru_pack", 15);
    /** Wide clamshell combat medic trauma pack, fifteen slots. */
    public static final DeferredItem<CarrierItem> MED_ASSAULT_PACK = backpack("med_assault_pack", 15);
    /** Three-way Y-zipper special-operations assault pack, eighteen slots. Comes in patterns. */
    public static final DeferredItem<CarrierItem> TRIZIP_PACK = backpack("trizip_pack", 18);
    /** Rigid insulated food-delivery courier cube pack, eighteen slots. Comes in patterns. */
    public static final DeferredItem<CarrierItem> DELIVERY_PACK = backpack("delivery_pack", 18);
    /** Cozy retro canvas camping rucksack with rolled wool blanket and enamel mug, twenty-four slots. */
    public static final DeferredItem<CarrierItem> CAMPER_PACK = backpack("camper_pack", 24);
    /** A big hiking pack, three rows. */
    public static final DeferredItem<CarrierItem> HIKING_PACK = backpack("hiking_pack", 27);
    /** Bright blue-and-plum towering tourist rucksack, twenty-seven slots. */
    public static final DeferredItem<CarrierItem> PILGRIM_PACK = backpack("pilgrim_pack", 27);
    /** Massive 6Sh118 heavy expedition couch pack, full four rows (thirty-six slots). */
    public static final DeferredItem<CarrierItem> RAID_PACK = backpack("raid_pack", 36);
    /** Every rig and backpack, from the cheapest to the best. */
    public static final List<DeferredItem<CarrierItem>> CARRIERS = List.of(
            TYPE56_RIG, IDEA_RIG, BANK_ROBBER_RIG, HIGH_VIS_VEST,
            SCAV_VEST, LIFCHIK_RIG, POLICE_RIG,
            D3CRM_RIG, TARZAN_RIG, RRV_RIG,
            RIG_6SH117, LBT1961_RIG,
            SMERSH_RIG, ALPHA_RIG,
            VESHMESHOK_PACK, SLING_PACK, DAYPACK, PLUSH_BEAR_PACK,
            MBSS_PACK, ITA_BAG, RANDOSERU_PACK, MED_ASSAULT_PACK,
            TRIZIP_PACK, DELIVERY_PACK, CAMPER_PACK, HIKING_PACK, PILGRIM_PACK, RAID_PACK);
    /** Extra patterns per carrier item, in the exact order listed in {@code assets/apoc_gear/patterns/<item>.json}. */
    public static final Map<DeferredItem<CarrierItem>, List<String>> CARRIER_PATTERNS = Map.of(
            ITA_BAG, List.of("pink"),
            RANDOSERU_PACK, List.of("black", "pink", "sky", "yellow_cover"),
            TRIZIP_PACK, List.of("black", "camo"),
            DELIVERY_PACK, List.of("blue"));

    /** Every plain and patterned carrier item stack in deterministic display order. */
    public static List<ItemStack> allCarrierStacks() {
        List<ItemStack> stacks = new ArrayList<>();
        for (DeferredItem<CarrierItem> item : CARRIERS) {
            stacks.add(item.toStack());
            for (String pattern : CARRIER_PATTERNS.getOrDefault(item, List.of())) {
                stacks.add(Pattern.in(item.toStack(), pattern));
            }
        }
        return List.copyOf(stacks);
    }

    /** A cloth over mouth and nose: a little against the ash; goes under a visor. Comes in patterns. */
    public static final DeferredItem<WearableItem> FACE_CLOTH = worn("face_cloth", GearSlot.FACE);
    /** A knit balaclava hood over head and neck: warm and thin enough for a visor. Comes in patterns. */
    public static final DeferredItem<WearableItem> BALACLAVA = worn("balaclava", GearSlot.FACE);
    /** A woven keffiyeh neck-and-face wrap: guards against ash and wind under any helmet. */
    public static final DeferredItem<WearableItem> SHEMAGH = worn("shemagh", GearSlot.FACE);
    /** Contoured cold-weather neoprene lower-face mask; slips cleanly under visors. */
    public static final DeferredItem<WearableItem> NEOPRENE_MASK = worn("neoprene_mask", GearSlot.FACE);
    /** A rubber half mask with two filters: most of the ash, half the miasma. The numbers are filters' (see {@link #filtered}). */
    public static final DeferredItem<WearableItem> HALF_RESPIRATOR = filtered("half_respirator", 150);
    /** Compact front-filter tactical half respirator for spec-ops raids: three quarters of the miasma. */
    public static final DeferredItem<WearableItem> TACTICAL_RESPIRATOR = filtered("tactical_respirator", 200);
    /** Scav fibreglass or scrap-iron goalie mask: covers the eyes, light ash barrier. */
    public static final DeferredItem<WearableItem> HOCKEY_MASK = worn("hockey_mask", GearSlot.FACE);
    /** A full-face gas mask: all of the ash and the miasma; covers the eyes. */
    public static final DeferredItem<WearableItem> GAS_MASK = filtered("gas_mask", 300);
    /** Soviet GP-5 full-hood rubber gas mask with round crimped eyepieces; covers the eyes. A smaller filter. */
    public static final DeferredItem<WearableItem> GP5_GAS_MASK = filtered("gp5_gas_mask", 200);
    /** Spec-ops M50 gas mask with wide panoramic smoked visor and twin cheek filters; covers the eyes. The largest filter. */
    public static final DeferredItem<WearableItem> M50_GAS_MASK = filtered("m50_gas_mask", 450);
    /** Ballistic goggles. */
    public static final DeferredItem<WearableItem> TACTICAL_GOGGLES = worn("tactical_goggles", GearSlot.EYES);
    /** Heavy brass-cupped welding goggles over leather strap. */
    public static final DeferredItem<WearableItem> WELDING_GOGGLES = worn("welding_goggles", GearSlot.EYES);
    /** Shooting glasses: go under a visor or a gas mask. */
    public static final DeferredItem<WearableItem> SHOOTING_GLASSES = worn("shooting_glasses", GearSlot.EYES);
    /** Bold half-frame ballistic sunglasses; fit under a visor or a gas mask. */
    public static final DeferredItem<WearableItem> BALLISTIC_SUNGLASSES = worn("ballistic_sunglasses", GearSlot.EYES);
    /** Brass-frame double-bridge aviator sunglasses; thin enough for visors and gas masks. */
    public static final DeferredItem<WearableItem> AVIATOR_GLASSES = worn("aviator_glasses", GearSlot.EYES);
    /** Small wire-rimmed round sunglasses; thin enough for visors and gas masks. */
    public static final DeferredItem<WearableItem> ROUND_GLASSES = worn("round_glasses", GearSlot.EYES);
    /** A new filter for any of those that take one ({@link FilterItem}). */
    public static final DeferredItem<FilterItem> FILTER = ITEMS.registerItem("filter", FilterItem::new, new Item.Properties().stacksTo(16));
    /** Every face and eye piece, in display order. */
    public static final List<DeferredItem<WearableItem>> WEARABLES = List.of(
            FACE_CLOTH, BALACLAVA, SHEMAGH, NEOPRENE_MASK, HALF_RESPIRATOR, TACTICAL_RESPIRATOR, HOCKEY_MASK,
            GAS_MASK, GP5_GAS_MASK, M50_GAS_MASK,
            TACTICAL_GOGGLES, WELDING_GOGGLES, SHOOTING_GLASSES, BALLISTIC_SUNGLASSES, AVIATOR_GLASSES, ROUND_GLASSES);
    /** Extra patterns per wearable item, in the exact order listed in {@code assets/apoc_gear/patterns/<item>.json}. */
    public static final Map<DeferredItem<WearableItem>, List<String>> WEARABLE_PATTERNS = Map.of(
            FACE_CLOTH, List.of("skull", "olive", "camo"),
            BALACLAVA, List.of("olive", "snow", "ghost", "scav"),
            SHEMAGH, List.of("olive"),
            HOCKEY_MASK, List.of("rust"),
            GP5_GAS_MASK, List.of("black"),
            TACTICAL_GOGGLES, List.of("smoke", "clear"),
            BALLISTIC_SUNGLASSES, List.of("tan"));

    /** Every plain and patterned wearable item stack in deterministic display order. */
    public static List<ItemStack> allWearableStacks() {
        List<ItemStack> stacks = new ArrayList<>();
        for (DeferredItem<WearableItem> item : WEARABLES) {
            stacks.add(item.toStack());
            for (String pattern : WEARABLE_PATTERNS.getOrDefault(item, List.of())) {
                stacks.add(Pattern.in(item.toStack(), pattern));
            }
        }
        return List.copyOf(stacks);
    }

    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    static {
        TABS.register("gear", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.apoc_gear.gear"))
                .icon(() -> D3CRM_RIG.toStack())
                .displayItems((parameters, out) -> {
                    allCarrierStacks().forEach(out::accept);
                    allWearableStacks().forEach(out::accept);
                    out.accept(FILTER);
                })
                .build());
    }

    public ApocGear(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, GearConfig.SPEC);
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
        Gear.register(modBus);
        GroundBackpacks.register(modBus);
        Ordnance.register(modBus);
        Weapons.register(modBus);
        LoadoutMenu.register(modBus);
        LoadoutPackets.register(modBus);
        Reach.register(modBus);
        ApocServices.provide(GearQuery.KEY, GearQueries.INSTANCE, MODID);
    }

    private static DeferredItem<CarrierItem> rig(String name, int slots) {
        return ITEMS.registerItem(name, properties -> new CarrierItem(new Carrier(Carrier.Kind.RIG, slots), properties));
    }

    private static DeferredItem<CarrierItem> backpack(String name, int slots) {
        return ITEMS.registerItem(name, properties -> new CarrierItem(new Carrier(Carrier.Kind.BACKPACK, slots), properties));
    }

    private static DeferredItem<WearableItem> worn(String name, GearSlot slot) {
        return ITEMS.registerItem(name, properties -> new WearableItem(slot, properties));
    }

    /**
     * A face piece that takes filters ({@code #apoc_gear:takes_filters}): its durability, {@code filter} points, is the filter,
     * each point a point of miasma dose kept out (apoc-medical's {@code miasma_protection}).
     */
    private static DeferredItem<WearableItem> filtered(String name, int filter) {
        return ITEMS.registerItem(name, properties -> new WearableItem(GearSlot.FACE, properties.durability(filter)));
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
