package dev.apoc.facility;

import dev.apoc.facility.coastal.CoastalBlocks;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.interior.InteriorBlocks;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.manor.ManorBlocks;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.stop.StopBlocks;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.facility.wild.WildBlocks;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The creative mode tabs: everything the mod has is in one of them. A military block goes in by the section of
 * {@link MilitaryBlocks} it is registered in.
 */
public final class FacilityCreativeTabs {
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ApocFacility.MODID);

    /** Locked rooms: their walls and doors, the keys and the keycards. */
    public static final Supplier<CreativeModeTab> SECURITY = tab("security", () -> FacilityItems.BUNKER_RED_KEYCARD.get(), output -> {
        // Restricted-zone indestructible walls & doors
        output.accept(FacilityBlocks.REINFORCED_BUNKER_CONCRETE.get());
        output.accept(FacilityBlocks.REINFORCED_ARMOR_LINING.get());
        output.accept(FacilityBlocks.REINFORCED_FLOOR_PLATE.get());
        output.accept(FacilityBlocks.REINFORCED_CEILING_BEAM.get());
        output.accept(FacilityBlocks.REINFORCED_DOOR_FRAME.get());
        output.accept(FacilityBlocks.REINFORCED_VIEWPORT.get());
        output.accept(FacilityBlocks.REINFORCED_VENT_SEAL.get());
        output.accept(FacilityBlocks.REINFORCED_SECURITY_GLASS.get());
        output.accept(FacilityBlocks.REINFORCED_ARCHITECTURAL_WALL.get());
        output.accept(FacilityBlocks.REINFORCED_ARCHITECTURAL_PANEL.get());
        output.accept(FacilityBlocks.REINFORCED_ARCHITECTURAL_FLOOR.get());
        output.accept(FacilityBlocks.REINFORCED_ARCHITECTURAL_CEILING.get());
        output.accept(FacilityBlocks.ARMORY_GRATE_DOOR.get());
        output.accept(FacilityBlocks.VAULT_STEEL_DOOR.get());
        output.accept(FacilityBlocks.BLAST_AIRLOCK_DOOR.get());
        output.accept(FacilityBlocks.SECURITY_SHUTTER_TOP.get());
        output.accept(FacilityBlocks.SECURITY_SHUTTER.get());
        output.accept(FacilityBlocks.KEYCARD_READER.get());
        output.accept(FacilityBlocks.EMERGENCY_EXIT_BUTTON.get());

        // Keys & keycards
        output.accept(FacilityItems.STOREROOM_KEY.get());
        output.accept(FacilityItems.ARMORY_KEY.get());
        output.accept(FacilityItems.UNDERGROUND_WHITE_KEYCARD.get());
        output.accept(FacilityItems.MILITARY_GREEN_KEYCARD.get());
        output.accept(FacilityItems.HOSPITAL_YELLOW_KEYCARD.get());
        output.accept(FacilityItems.BASE_BLUE_KEYCARD.get());
        output.accept(FacilityItems.BUNKER_RED_KEYCARD.get());
        output.accept(FacilityItems.CONTAINMENT_PURPLE_KEYCARD.get());
        output.accept(FacilityItems.UNDERGROUND_BLACK_KEYCARD.get());
        output.accept(FacilityItems.INDUSTRIAL_WORKER_CARD.get());
        output.accept(FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get());
        output.accept(FacilityItems.INDUSTRIAL_MASTER_CARD.get());
    });
    /** Fortifications and fixed weapons. */
    public static final Supplier<CreativeModeTab> DEFENCES = tab("defences", () -> MilitaryBlocks.SANDBAG.get(), output -> {
        MilitaryBlocks.accept(output, MilitaryBlocks.SANDBAG, MilitaryBlocks.EQUIPMENT_CRATE);
        MilitaryBlocks.accept(output, MilitaryBlocks.HEAVY_MACHINE_GUN, MilitaryBlocks.AMMO_SHELF);
    });
    /** What buildings and camps are made of, power and lights, and the marks of ruin. */
    public static final Supplier<CreativeModeTab> BUILDING = tab("building", () -> MilitaryBlocks.WEATHERED_CONCRETE.get(), output -> {
        MilitaryBlocks.accept(output, MilitaryBlocks.CAMOUFLAGE_NET, MilitaryBlocks.TACTICAL_MAP_TABLE);
        output.accept(FacilityBlocks.SAFEHOUSE_GENERATOR.get());
        output.accept(FacilityBlocks.SAFEHOUSE_GATE.get());
        output.accept(FacilityBlocks.INFECTED_REPELLER.get());
        MilitaryBlocks.accept(output, MilitaryBlocks.FALLEN_DOOR, null);
    });
    /** Crates and cabinets, and what is in the rooms. */
    public static final Supplier<CreativeModeTab> FURNISHING = tab("furnishing", () -> MilitaryBlocks.EQUIPMENT_CRATE.get(), output -> {
        MilitaryBlocks.accept(output, MilitaryBlocks.EQUIPMENT_CRATE, MilitaryBlocks.CAMOUFLAGE_NET);
        MilitaryBlocks.accept(output, MilitaryBlocks.TACTICAL_MAP_TABLE, MilitaryBlocks.HEAVY_MACHINE_GUN);
        MilitaryBlocks.accept(output, MilitaryBlocks.AMMO_SHELF, MilitaryBlocks.FALLEN_DOOR);
    });
    /** Medical clinics, quarantine containment, and underground bio-laboratories. */
    public static final Supplier<CreativeModeTab> MEDICAL = tab("medical", () -> MedicalBlocks.BIO_SPECIMEN_TANK.get(),
            MedicalBlocks::acceptAll);
    /** Commercial hypermarket, parking garage, retail containers, and civilian vehicles. */
    public static final Supplier<CreativeModeTab> COMMERCIAL = tab("commercial", () -> CommercialBlocks.SUPERMARKET_SHELF.get(),
            CommercialBlocks::acceptAll);
    /** Coastal ports, fishing villages, shipping containers, industrial cargo, and reusable factory props; and what is out at sea. */
    public static final Supplier<CreativeModeTab> COASTAL = tab("coastal", () -> CoastalBlocks.SHIPPING_CONTAINER_RED.get(), output -> {
        CoastalBlocks.acceptAll(output);
        SeaBlocks.SEA.acceptAll(output);
    });
    /** A Japanese town in ruins, out of doors: houses, roads, signs, poles, vehicles, what has grown over it; and the stops of its last tram. */
    public static final Supplier<CreativeModeTab> STREET = tab("street", () -> TownBlocks.SHOP_SIGN_IZAKAYA.get(), output -> {
        TownBlocks.TOWN.acceptAll(output);
        StopBlocks.STOP.acceptAll(output);
    });
    /** The country between the towns: ash, mud, dry grass, dead trees. */
    public static final Supplier<CreativeModeTab> LAND = tab("land", () -> LandBlocks.TALL_DRY_GRASS.get(), LandBlocks.LAND::acceptAll);
    /** What people built and left out there: a shrine, a row of pylons; and old trees, rocks, slopes. */
    public static final Supplier<CreativeModeTab> WILD = tab("wild", () -> WildBlocks.STONE_LANTERN.get(), WildBlocks.WILD::acceptAll);
    /** Furnishings for offices, warehouses, homes, shops and ships, and the abandoned manor. */
    public static final Supplier<CreativeModeTab> INTERIOR = tab("interior", () -> InteriorBlocks.TANSU.get(), output -> {
        InteriorBlocks.INTERIOR.acceptAll(output);
        ManorBlocks.MANOR.acceptAll(output);
    });

    private static Supplier<CreativeModeTab> tab(String name, Supplier<ItemLike> icon, Consumer<CreativeModeTab.Output> items) {
        return TABS.register(name, () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.apoc_facility." + name))
                .icon(() -> new ItemStack(icon.get()))
                .displayItems((params, output) -> items.accept(output))
                .build());
    }

    private FacilityCreativeTabs() {}

    public static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
