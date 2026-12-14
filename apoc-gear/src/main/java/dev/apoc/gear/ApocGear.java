package dev.apoc.gear;

import dev.apoc.gear.loadout.LoadoutMenu;
import dev.apoc.gear.loadout.LoadoutPackets;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GearQuery;
import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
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

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    /** A cheap canvas rig, four pockets. */
    public static final DeferredItem<CarrierItem> TYPE56_RIG = rig("type56_rig", 4);
    /** A modern modular one, eight. */
    public static final DeferredItem<CarrierItem> D3CRM_RIG = rig("d3crm_rig", 8);
    /** A small daypack, one row. */
    public static final DeferredItem<CarrierItem> DAYPACK = backpack("daypack", 9);
    /** A big hiking pack, three rows. */
    public static final DeferredItem<CarrierItem> HIKING_PACK = backpack("hiking_pack", 27);
    /** Every rig and backpack, from the cheapest to the best. */
    public static final List<DeferredItem<CarrierItem>> CARRIERS = List.of(TYPE56_RIG, D3CRM_RIG, DAYPACK, HIKING_PACK);

    /** A cloth over mouth and nose: a little against the ash; goes under a visor. Comes in patterns. */
    public static final DeferredItem<WearableItem> FACE_CLOTH = worn("face_cloth", GearSlot.FACE);
    /** A rubber half mask with two filters: most of the ash. */
    public static final DeferredItem<WearableItem> HALF_RESPIRATOR = worn("half_respirator", GearSlot.FACE);
    /** A full-face gas mask: all of it; covers the eyes. */
    public static final DeferredItem<WearableItem> GAS_MASK = worn("gas_mask", GearSlot.FACE);
    /** Ballistic goggles. */
    public static final DeferredItem<WearableItem> TACTICAL_GOGGLES = worn("tactical_goggles", GearSlot.EYES);
    /** Shooting glasses: go under a visor or a gas mask. */
    public static final DeferredItem<WearableItem> SHOOTING_GLASSES = worn("shooting_glasses", GearSlot.EYES);
    /** Every face and eye piece. */
    public static final List<DeferredItem<WearableItem>> WEARABLES = List.of(FACE_CLOTH, HALF_RESPIRATOR, GAS_MASK, TACTICAL_GOGGLES, SHOOTING_GLASSES);

    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    static {
        TABS.register("gear", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.apoc_gear.gear"))
                .icon(() -> D3CRM_RIG.toStack())
                .displayItems((parameters, out) -> {
                    CARRIERS.forEach(out::accept);
                    WEARABLES.forEach(out::accept);
                    out.accept(Pattern.in(FACE_CLOTH.toStack(), "skull"));
                })
                .build());
    }

    public ApocGear(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, GearConfig.SPEC);
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
        Gear.register(modBus);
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

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
